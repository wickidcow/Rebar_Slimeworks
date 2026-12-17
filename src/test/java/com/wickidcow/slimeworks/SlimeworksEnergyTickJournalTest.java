package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation.Notice;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.InflaterInputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Tick, epoch, owner and restart safety; pure projections and isolated disk checkpoints, no Bukkit. */
class SlimeworksEnergyTickJournalTest {
    private static final UUID WORLD = new UUID(3, 99);
    private static final UUID EPOCH = new UUID(10, 20);
    private static SlimeworksEnergyTopology.Position at(int x) {
        return new SlimeworksEnergyTopology.Position(WORLD, x, 72, 0);
    }
    private static UUID id(int x) { return new UUID(7, x + 100); }
    private static SlimeworksEnergyNetwork.Node generator(int x, long stored) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 72, 0,
                SlimeworksEnergyNetwork.Kind.GENERATOR, stored, 20, 0, 6, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node capacitor(int x, long stored) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 72, 0,
                SlimeworksEnergyNetwork.Kind.CAPACITOR, stored, 20, 4, 3, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node load(int x, long demand) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 72, 0,
                SlimeworksEnergyNetwork.Kind.CONSUMER, 0, 0, 0, 0, demand, 0);
    }
    private static class Fixture implements SlimeworksEnergyTopology.Reader {
        long version = 7;
        final Map<SlimeworksEnergyTopology.Position, SlimeworksEnergyTopology.Probe> cells = new HashMap<>();
        public long revision() { return version; }
        public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position pos) {
            return cells.getOrDefault(pos, SlimeworksEnergyTopology.Probe.empty());
        }
        void put(SlimeworksEnergyNetwork.Node node) {
            cells.put(SlimeworksEnergyTopology.Position.of(node), SlimeworksEnergyTopology.Probe.node(node));
        }
        void seeded() { put(generator(0, 10)); put(load(1, 5)); }
        SlimeworksEnergyPreflight.Candidate plan(long tick) {
            var result = SlimeworksEnergyPreflight.propose(at(0), this, tick);
            assertEquals(SlimeworksEnergyPreflight.Status.PLANNED, result.status());
            return result.candidate();
        }
        SlimeworksEnergyTickJournal.State start() {
            return SlimeworksEnergyTickJournal.initialize(EPOCH,
                    SlimeworksEnergyTopology.discover(at(0), this));
        }
    }

    private static SlimeworksEnergyTickJournal.SettlementEvidence proof(
            SlimeworksEnergyTickJournal.Ticket ticket, long version) {
        var i = ticket.pending().pending();
        return new SlimeworksEnergyTickJournal.SettlementEvidence(
                ticket.pending().componentEpoch(), ticket.pending().storeRevision(),
                i.tick(), version, i.before(), i.after(), i.consumedUnits());
    }

    @Test void fixedTickGapsRotateEqualPeersAcrossDeferralsAndReopens(@TempDir Path dir) throws Exception {
        var f = new Fixture();
        f.put(generator(0, 20));
        for (int x = 1; x <= 3; x++) f.put(load(x, 5));
        var before = f.start();
        for (int turn = 0; turn < 4; turn++) {
            long tick = 12L + 6L * turn;
            var jobs = new ArrayDeque<Runnable>();
            try (var store = turn == 0 ? SlimeworksEnergyStore.create(dir, before)
                                       : SlimeworksEnergyStore.reopen(dir, EPOCH, before.storeRevision());
                 var scheduler = new SlimeworksEnergyScheduler(new SlimeworksEnergyIndex(), jobs::add)) {
                assertEquals(before, store.snapshot());
                var request = new SlimeworksEnergyScheduler.Request(
                        store.snapshot(), f, () -> EPOCH, f.version + 1, store);
                // A failed discovery must not spend the next peer's turn.
                f.cells.put(at(-1), SlimeworksEnergyTopology.Probe.unknown());
                assertTrue(scheduler.offer(request));
                assertEquals(SlimeworksEnergyScheduler.Status.DEFERRED, scheduler.tick(tick - 1).getFirst().status());
                f.cells.remove(at(-1));
                assertTrue(scheduler.offer(request));
                for (int step = 0; step < 2; step++) {
                    assertTrue(scheduler.tick(tick + step).isEmpty());
                    var work = new FutureTask<Void>(jobs.removeFirst(), null);
                    Thread.startVirtualThread(work);
                    work.get(5, TimeUnit.SECONDS);
                }
                var result = scheduler.tick(tick + 2).getFirst();
                assertEquals(SlimeworksEnergyScheduler.Status.SETTLED, result.status());
                var intent = result.receipt().ticket().pending().pending();
                assertEquals(tick, intent.tick());
                assertEquals(1, intent.consumers().size());
                assertEquals(id(1 + turn % 3), intent.consumers().getFirst().consumerInstallation());
                before = result.receipt().after();
                assertEquals(tick, before.lastSettledTick());
                assertEquals(15 - turn * 5, before.nodes().get(id(0)).stored());
                f.version = before.topologyRevision();
                f.put(before.nodes().get(id(0)));
            }
        }
    }

    private static SlimeworksEnergyStore.Receipt settleTurn(SlimeworksEnergyStore store, long tick)
            throws IOException {
        var state = store.snapshot();
        var world = new Fixture();
        world.version = state.topologyRevision();
        state.nodes().values().forEach(world::put);
        var ticket = SlimeworksEnergyCheckpoint.canonical(state, tick);
        assertTrue(store.reserve(ticket).revalidate(EPOCH, world));
        return store.settle(ticket, world.version + 1);
    }

    @Test void laterTransfersCannotHideAnEarlierConflictingReservation(@TempDir Path root) throws Exception {
        var f = new Fixture();
        f.put(generator(0, 20));
        f.put(load(1, 1));
        var start = f.start();
        var pin = SlimeworksEnergyRoster.create(root.resolve("owners.swr"),
                List.of(SlimeworksEnergyCheckpoint.canonical(start, 1).pending()));
        for (long first : List.of(1L, 2L)) {
            var dir = Files.createDirectory(root.resolve("branch-" + first));
            try (var store = SlimeworksEnergyStore.create(dir, start)) {
                settleTurn(store, first);
                settleTurn(store, 3);
            }
            try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 4)) {
                settleTurn(store, 4);
            }
            var file = dir.resolve(EPOCH + ".swe");
            var image = Files.readAllBytes(file);
            if (first == 1) assertEquals(1, SlimeworksEnergyStore.quarantineComponents(dir, pin).size());
            else assertThrows(IOException.class, () -> SlimeworksEnergyStore.quarantineComponents(dir, pin));
            assertArrayEquals(image, Files.readAllBytes(file));
        }
    }

    @Test void readbackDistinguishesHistoriesWithIdenticalLastTickets(@TempDir Path root) throws Exception {
        var f = new Fixture();
        f.put(generator(0, 20));
        f.put(load(1, 1));
        var a = Files.createDirectory(root.resolve("a"));
        var b = Files.createDirectory(root.resolve("b"));
        SlimeworksEnergyStore.Receipt receipt;
        try (var left = SlimeworksEnergyStore.create(a, f.start());
             var right = SlimeworksEnergyStore.create(b, f.start())) {
            settleTurn(left, 1);
            settleTurn(right, 2);
            settleTurn(left, 3);
            settleTurn(right, 3);
            receipt = settleTurn(left, 4);
            var other = settleTurn(right, 4);
            assertEquals(receipt.ticket(), other.ticket());
            assertEquals(receipt.after(), other.after());
        }
        SlimeworksEnergyStore.verifySettlement(a, EPOCH, 6, receipt);
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.verifySettlement(b, EPOCH, 6, receipt));
    }

    @Test void historySlidesAcrossReopensAndRejectsMissingProof(@TempDir Path root) throws Exception {
        var f = new Fixture();
        f.put(generator(0, 20));
        f.put(load(1, 1));
        var start = f.start();
        var dir = Files.createDirectory(root.resolve("data"));
        var file = dir.resolve(EPOCH + ".swe");
        var first = SlimeworksEnergyRoster.create(root.resolve("start.swr"), List.of(start));
        SlimeworksEnergyStore.Receipt one;
        try (var store = SlimeworksEnergyStore.create(dir, start)) {
            one = settleTurn(store, 1);
            assertArrayEquals(SlimeworksEnergyCheckpoint.transfer(one.ticket(), 8), Files.readAllBytes(file));
        }
        var next = SlimeworksEnergyRoster.create(root.resolve("next.swr"), List.of(one.after()));
        int limit = SlimeworksEnergyCheckpoint.MAX_TRANSFERS;
        for (int turn = 2; turn <= limit; turn++) {
            try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 2L * (turn - 1))) {
                settleTurn(store, turn);
            }
            assertEquals(1, SlimeworksEnergyStore.quarantineComponents(dir, first).size());
        }
        byte[] full = Files.readAllBytes(file);
        SlimeworksEnergyStore.Receipt latest;
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 2L * limit)) {
            latest = settleTurn(store, limit + 1);
        }
        assertEquals(20 - limit - 1, latest.after().nodes().get(id(0)).stored());
        assertEquals(full.length, Files.size(file));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.quarantineComponents(dir, first));
        assertEquals(1, SlimeworksEnergyStore.quarantineComponents(dir, next).size());
        SlimeworksEnergyStore.verifySettlement(dir, EPOCH, 2L * (limit + 1), latest);

        // A standalone v2 image is valid but cannot bridge the pinned gap.
        var shortImage = SlimeworksEnergyCheckpoint.transfer(latest.ticket(), latest.after().topologyRevision());
        assertEquals(latest.after(), SlimeworksEnergyCheckpoint.restore(shortImage, EPOCH));
        Files.write(file, shortImage);
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.quarantineComponents(dir, next));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.verifySettlement(dir, EPOCH, 0, latest));
        assertArrayEquals(shortImage, Files.readAllBytes(file));
    }

    @Test void malformedHistoryRejectedEvenWithRecomputedDigest(@TempDir Path dir) throws Exception {
        var f = new Fixture();
        f.put(generator(0, 20));
        f.put(load(1, 1));
        try (var store = SlimeworksEnergyStore.create(dir, f.start())) {
            for (int tick = 1; tick <= 3; tick++) settleTurn(store, tick);
        }
        var original = Files.readAllBytes(dir.resolve(EPOCH + ".swe"));
        // The v3 header has a count at 64, then 20 bytes per completed turn.
        assertEquals(2, original[64]);
        for (int offset : List.of(64, 65, 69, 77, 85, 89, 97)) {
            var broken = original.clone();
            var data = java.nio.ByteBuffer.wrap(broken);
            switch (offset) {
                case 64 -> data.put(offset, (byte) 255);
                case 65 -> data.putInt(offset, 0);
                case 85 -> data.putInt(offset, 0x53574501); // Historical policy in the middle
                case 69, 89 -> data.putLong(offset, offset == 69 ? 2 : 1); // Repeated tick
                default -> data.putLong(offset, 7); // Non-advancing topology
            }
            int payload = broken.length - 32;
            var hash = java.security.MessageDigest.getInstance("SHA-256");
            hash.update(broken, 0, payload);
            data.put(payload, hash.digest());
            assertThrows(IOException.class, () -> SlimeworksEnergyCheckpoint.restore(broken, EPOCH),
                    "accepted invalid history at " + offset);
        }
    }

    // Zlib-compressed checkpoint images written by 87e9ce6d. At tick 9, V1
    // selects the second peer, whereas the first V2 turn selects the first.
    private static byte[] historical(String encoded) throws IOException {
        try (var input = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(encoded)))) {
            return input.readAllBytes();
        }
    }

    private static byte[] historicalPending() throws IOException {
        return historical(
                "eJwLDndlZIAALigtAqUZ/kMBlMsOpTmRxJnR5FKgNEw8GUp7QHS6u/q5BjmG+AfhshIK2BgwAcyKVCxWMMKt4H"
                + "D29wsO9XUNYiAOsGKxIQ2LDUxUsYEVjxpYNKAHJbqrsKmFy2msSDD9/f5P9KfdN9S25rpPk90zbavAx+nh/asu"
                + "sfb8Ly8EAHV8L2o=");
    }

    @Test void previousPendingImageKeepsItsOriginalPayeeInQuarantine(@TempDir Path dir, @TempDir Path owners) throws Exception {
        var bytes = historicalPending();
        var file = Files.write(dir.resolve(EPOCH + ".swe"), bytes);
        Files.createFile(dir.resolve(EPOCH + ".lock"));
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 1)) {
            var state = store.snapshot();
            assertEquals(SlimeworksEnergyTickJournal.Phase.QUARANTINED, state.phase());
            assertEquals(0, state.completedTransfers());
            assertEquals(10, state.nodes().get(id(0)).stored());
            assertEquals(9, state.pending().tick());
            assertEquals(id(2), state.pending().consumers().getFirst().consumerInstallation());

            // Same tick, balance, epoch, topology and revision, different paid consumer.
            var before = new SlimeworksEnergyTickJournal.State(EPOCH, 0, -1, state.topologyRevision(),
                    SlimeworksEnergyTickJournal.Phase.READY, state.nodes(), null);
            var alternate = SlimeworksEnergyCheckpoint.canonical(before, 9).pending();
            assertEquals(id(1), alternate.pending().consumers().getFirst().consumerInstallation());
            var entry = SlimeworksEnergyRoster.create(owners.resolve("historical.swr"), List.of(state)).read().getFirst();
            entry.verify(state);
            assertThrows(IOException.class, () -> entry.verify(alternate));
        }
        assertArrayEquals(bytes, Files.readAllBytes(file));
    }

    private static byte[] historicalSettlement() throws IOException {
        return historical(
                "eJwLDndlZIAALigtAqUZ/kMBlMsOpTmhNAcQM6PJpUBpmHgylPaA6HR39XMNcgzxD8JlJRSwMWACmBWpWKxghF"
                + "vB4ezvFxzq6xrEQBxgxWJDGhYbmKhiAyseNbBoQA9KdFdhUwuXu37q6YsT4v8rfoX8a9/KnnrXdipbbufJ5KVH"
                + "eCVtWCIKfwAA6fomsw==");
    }

    @Test void settledImageMustHonorThePinnedHistoricalPayee(@TempDir Path dir, @TempDir Path owners) throws Exception {
        var pending = SlimeworksEnergyCheckpoint.restore(historicalPending(), EPOCH);
        var pin = SlimeworksEnergyRoster.create(owners.resolve("historical.swr"), List.of(pending));
        var file = Files.write(dir.resolve(EPOCH + ".swe"), historicalSettlement());
        Files.createFile(dir.resolve(EPOCH + ".lock"));
        assertEquals(1, SlimeworksEnergyStore.quarantineComponents(dir, pin).size());

        // Both versions reach exactly the same state, but pay different consumers at tick 9.
        var before = new SlimeworksEnergyTickJournal.State(EPOCH, 0, -1, pending.topologyRevision(),
                SlimeworksEnergyTickJournal.Phase.READY, pending.nodes(), null);
        var alternate = SlimeworksEnergyCheckpoint.transfer(SlimeworksEnergyCheckpoint.canonical(before, 9), 8);
        assertEquals(SlimeworksEnergyCheckpoint.restore(historicalSettlement(), EPOCH),
                SlimeworksEnergyCheckpoint.restore(alternate, EPOCH));
        Files.write(file, alternate);
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.quarantineComponents(dir, pin));
        assertArrayEquals(alternate, Files.readAllBytes(file));
    }

    @Test void previousSettlementAdvancesOnlyOnFreshReservation(@TempDir Path dir, @TempDir Path owners) throws Exception {
        var bytes = historicalSettlement();
        var file = Files.write(dir.resolve(EPOCH + ".swe"), bytes);
        Files.createFile(dir.resolve(EPOCH + ".lock"));
        SlimeworksEnergyStore.Receipt receipt;
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 2)) {
            var state = store.snapshot();
            assertArrayEquals(bytes, Files.readAllBytes(file));
            assertEquals(9, state.lastSettledTick());
            assertEquals(5, state.nodes().get(id(0)).stored());
            assertEquals(1, state.completedTransfers());
            var f = new Fixture();
            f.version = state.topologyRevision();
            state.nodes().values().forEach(f::put);
            var next = SlimeworksEnergyCheckpoint.canonical(state, 12);
            assertEquals(id(2), next.pending().pending().consumers().getFirst().consumerInstallation());
            assertTrue(store.reserve(next).revalidate(EPOCH, f));
            var pending = Files.readAllBytes(file);
            assertEquals(3, pending[3]);
            var old = SlimeworksEnergyCheckpoint.restore(historicalPending(), EPOCH);
            assertEquals(old, SlimeworksEnergyTickJournal.onRestart(
                    SlimeworksEnergyCheckpoint.decode(pending, EPOCH).atRevision(1)));
            assertEquals(SlimeworksEnergyTickJournal.onRestart(next.pending()),
                    SlimeworksEnergyCheckpoint.restore(pending, EPOCH));
            receipt = store.settle(next, 9);
            assertEquals(0, receipt.after().nodes().get(id(0)).stored());
        }
        assertEquals(3, Files.readAllBytes(file)[3]);
        var pin = SlimeworksEnergyRoster.create(owners.resolve("v1.swr"),
                List.of(SlimeworksEnergyCheckpoint.restore(historicalPending(), EPOCH)));
        assertEquals(1, SlimeworksEnergyStore.quarantineComponents(dir, pin).size());
        SlimeworksEnergyStore.verifySettlement(dir, EPOCH, 4, receipt);
    }

    @Test void currentWriterRejectsOldTickOrderEvenWithValidDigest(@TempDir Path dir) throws Exception {
        var bytes = historical(
                "eJwLDndlZIAALigtAqUZ/kMBlMv+Hw0AxZhhclA6BUrDxJOhtAeY5HR39XMNcgzxD8JlJRSwMWACmBWpWKxghF"
                + "vB4ezvFxzq6xrEQBxgxWJDGhYbmCizQWu+81PjT+pHY3bEWXzzUpP895uTb9qxE0KzORVevS0PDwEAILwzRg==");
        var file = Files.write(dir.resolve(EPOCH + ".swe"), bytes);
        Files.createFile(dir.resolve(EPOCH + ".lock"));
        var f = new Fixture();
        f.seeded();
        f.put(load(2, 5));
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 0)) {
            assertEquals(f.start(), store.snapshot());
            var old = SlimeworksEnergyTickJournal.prepare(store.snapshot(), f.plan(9), f).orElseThrow();
            assertEquals(id(2), old.pending().pending().consumers().getFirst().consumerInstallation());
            assertThrows(IOException.class, () -> store.reserve(old));
            assertArrayEquals(bytes, Files.readAllBytes(file));
            for (long revision : new long[]{-1, 8}) {
                var inconsistent = SlimeworksEnergyCheckpoint.transfer(old, revision);
                assertThrows(IOException.class, () -> SlimeworksEnergyCheckpoint.restore(inconsistent, EPOCH));
            }
            var valid = SlimeworksEnergyCheckpoint.canonical(store.snapshot(), 9);
            assertEquals(id(1), valid.pending().pending().consumers().getFirst().consumerInstallation());
            assertTrue(store.reserve(valid).revalidate(EPOCH, f));
        }
    }

    @Test void successfulProjectionUsesExactTickAndRejectsReplay() {
        var f = new Fixture();
        f.seeded();
        var original = f.start();
        var proposal = f.plan(23);
        var ticket = SlimeworksEnergyTickJournal.prepare(original, proposal, f).orElseThrow();
        assertEquals(SlimeworksEnergyTickJournal.Phase.PENDING, ticket.pending().phase());
        assertEquals(0, ticket.before().storeRevision());
        assertEquals(1, ticket.pending().storeRevision());
        assertEquals(10, original.nodes().get(id(0)).stored());
        var acknowledged = SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, proof(ticket, 8)).orElseThrow();
        assertEquals(SlimeworksEnergyTickJournal.Phase.READY, acknowledged.phase());
        assertEquals(2, acknowledged.storeRevision());
        assertEquals(23, acknowledged.lastSettledTick());
        assertEquals(5, acknowledged.nodes().get(id(0)).stored());
        assertTrue(SlimeworksEnergyTickJournal.prepare(acknowledged, proposal, f).isEmpty());
        assertEquals(10, original.nodes().get(id(0)).stored());
    }

    @Test void secondTickCannotUseStaleBalancesEvenWithMatchingNodeIds() {
        var f = new Fixture();
        f.seeded();
        var before = f.start();
        var first = SlimeworksEnergyTickJournal.prepare(before, f.plan(23), f).orElseThrow();
        var committed = SlimeworksEnergyTickJournal.projectAcknowledged(
                first.pending(), first, proof(first, 8)).orElseThrow();
        f.version = 8;
        f.put(generator(0, 5));
        assertTrue(SlimeworksEnergyTickJournal.prepare(committed, f.plan(24), f).isPresent());
        f.put(generator(0, 10));
        assertTrue(SlimeworksEnergyTickJournal.prepare(committed, f.plan(25), f).isEmpty());
    }

    @Test void pendingTicketStopsOnRestartWithoutRefundOrReplay() {
        var f = new Fixture(); f.seeded();
        var original = f.start();
        var ticket = SlimeworksEnergyTickJournal.prepare(original, f.plan(1), f).orElseThrow();
        var stopped = SlimeworksEnergyTickJournal.onRestart(ticket.pending());
        assertEquals(SlimeworksEnergyTickJournal.Phase.QUARANTINED, stopped.phase());
        assertEquals(ticket.pending().pending(), stopped.pending());
        assertEquals(10, stopped.nodes().get(id(0)).stored());
        assertTrue(SlimeworksEnergyTickJournal.prepare(stopped, f.plan(2), f).isEmpty());
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                stopped, ticket, proof(ticket, 8)).isEmpty());
        assertEquals(stopped, SlimeworksEnergyTickJournal.onRestart(stopped));
    }

    @Test void changedOwnerOrUnknownChunkDeniesBeforeTick() {
        var f = new Fixture(); f.seeded();
        var state = f.start(); var candidate = f.plan(5);
        f.put(new SlimeworksEnergyNetwork.Node(new UUID(55, 77), WORLD, 0, 72, 0,
                SlimeworksEnergyNetwork.Kind.GENERATOR, 10, 20, 0, 6, 0, 0));
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate, f).isEmpty());
        f.seeded();
        f.cells.put(at(2), SlimeworksEnergyTopology.Probe.unknown());
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate, f).isEmpty());
    }

    @Test void mutatedTopologyRevisionOrEpochNeverAdoptsPending() {
        var f = new Fixture(); f.seeded();
        var state = f.start(); var candidate = f.plan(8);
        f.version++;
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate, f).isEmpty());
        f.version--;
        var ticket = SlimeworksEnergyTickJournal.prepare(state, candidate, f).orElseThrow();
        var genuine = proof(ticket, 8);
        var impostor = new SlimeworksEnergyTickJournal.SettlementEvidence(
                UUID.randomUUID(), genuine.ticketRevision(), genuine.tick(),
                genuine.newTopologyRevision(), genuine.actualBefore(),
                genuine.actualAfter(), genuine.actualConsumption());
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, impostor).isEmpty());
        var sameRevision = new SlimeworksEnergyTickJournal.SettlementEvidence(
                EPOCH, genuine.ticketRevision(), genuine.tick(), 7,
                genuine.actualBefore(), genuine.actualAfter(), genuine.actualConsumption());
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, sameRevision).isEmpty());
    }

    @Test void fabricatedOrPartialEvidenceCannotConfirmEnergy() {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(9), f).orElseThrow();
        var expected = proof(ticket, 8);
        var wrongAfter = new HashMap<>(expected.actualAfter());
        wrongAfter.put(id(0), wrongAfter.get(id(0)) + 1);
        var incorrect = new SlimeworksEnergyTickJournal.SettlementEvidence(EPOCH, 1, 9, 8,
                expected.actualBefore(), wrongAfter, 5);
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, incorrect).isEmpty());
        var wrongTotal = new SlimeworksEnergyTickJournal.SettlementEvidence(EPOCH, 1, 9, 8,
                expected.actualBefore(), expected.actualAfter(), 4);
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, wrongTotal).isEmpty());
        assertEquals(10, ticket.pending().nodes().get(id(0)).stored());
    }

    @Test void chargingCapacitorDoesNotCountAsConsumedPower() {
        var f = new Fixture(); f.put(generator(0, 10)); f.put(capacitor(1, 0));
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(12), f).orElseThrow();
        assertEquals(0, ticket.pending().pending().consumedUnits());
        var next = SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, proof(ticket, 8)).orElseThrow();
        assertEquals(6, next.nodes().get(id(0)).stored());
        assertEquals(4, next.nodes().get(id(1)).stored());
        assertEquals(10, next.nodes().get(id(0)).stored() + next.nodes().get(id(1)).stored());
    }

    @Test void noSupplyHasNoTicketAndNeverMutatesOwner() {
        var f = new Fixture(); f.put(generator(0, 0)); f.put(load(1, 5));
        var candidate = SlimeworksEnergyPreflight.propose(at(0), f, 13);
        assertEquals(SlimeworksEnergyPreflight.Status.NO_WORK, candidate.status());
        var state = f.start();
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate.candidate(), f).isEmpty());
        assertEquals(state, SlimeworksEnergyTickJournal.onRestart(state));
    }

    @Test void immutableOwnedStateRejectsCorruptRestartOrDuplicateOwners() {
        var f = new Fixture(); f.seeded();
        var state = f.start();
        assertThrows(UnsupportedOperationException.class, () -> state.nodes().clear());
        f.put(new SlimeworksEnergyNetwork.Node(id(0), WORLD, 2, 72, 0,
                SlimeworksEnergyNetwork.Kind.CABLE, 0, 0, 0, 0, 0, 0));
        // The extra tile copies the owner's installation at a distinct block.
        assertThrows(IllegalArgumentException.class, f::start);
        var empty = new Fixture();
        assertThrows(IllegalArgumentException.class, empty::start);
        assertThrows(IllegalArgumentException.class, () ->
                new SlimeworksEnergyTickJournal.State(EPOCH, 1, -1, 7,
                        SlimeworksEnergyTickJournal.Phase.READY, state.nodes(), null));
    }

    @Test void durableEnergyDebitSurvivesReopenAndRejectsReplay(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(23), f).orElseThrow();
        SlimeworksEnergyStore.Receipt receipt;
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            var reservation = store.reserve(ticket);
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertTrue(reservation.revalidate(EPOCH, f));
            assertFalse(reservation.revalidate(EPOCH, f));
            assertThrows(IOException.class, () -> store.reserve(ticket));
            var copy = new SlimeworksEnergyTickJournal.Ticket(ticket.before(), ticket.pending());
            assertThrows(IOException.class, () -> store.settle(copy, 8));
            assertThrows(IOException.class, () -> store.settle(ticket, 7));
            receipt = store.settle(ticket, 8);
            assertEquals(5, receipt.ticket().pending().pending().consumedUnits());
            assertEquals(5, receipt.after().nodes().get(id(0)).stored());
            assertThrows(IOException.class, () -> store.settle(ticket, 9));
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 3));
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 2)) {
            assertEquals(receipt.after(), store.snapshot());
            assertThrows(IOException.class, () -> store.reserve(ticket));
            f.version = 8;
            f.put(generator(0, 5));
            var next = SlimeworksEnergyTickJournal.prepare(store.snapshot(), f.plan(24), f).orElseThrow();
            assertTrue(store.reserve(next).revalidate(EPOCH, f));
            assertEquals(0, store.settle(next, 9).after().nodes().get(id(0)).stored());
        }
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 4)) {
            assertEquals(24, store.snapshot().lastSettledTick());
            assertEquals(0, store.snapshot().nodes().get(id(0)).stored());
        }
    }

    @Test void pendingDiskImageQuarantinesWithoutRefund(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(9), f).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            store.reserve(ticket);
        }
        var file = dir.resolve(EPOCH + ".swe");
        var bytes = Files.readAllBytes(file);
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 1)) {
            assertEquals(SlimeworksEnergyTickJournal.onRestart(ticket.pending()), store.snapshot());
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertThrows(IOException.class, () -> store.reserve(ticket));
        }
        assertArrayEquals(bytes, Files.readAllBytes(file));
    }

    @Test void capacitorCreditAndSourceDebitReopenTogether(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.put(generator(0, 10)); f.put(capacitor(1, 0));
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(12), f).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            assertTrue(store.reserve(ticket).revalidate(EPOCH, f));
            var paid = store.settle(ticket, 8);
            assertEquals(0, paid.ticket().pending().pending().consumedUnits());
        }
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 2)) {
            assertEquals(6, store.snapshot().nodes().get(id(0)).stored());
            assertEquals(4, store.snapshot().nodes().get(id(1)).stored());
        }
    }

    @Test void uncertainWriteNeverReturnsReceiptOrOverwritesStaging(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(12), f).orElseThrow();
        var staging = dir.resolve(EPOCH + ".pending");
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            assertTrue(store.reserve(ticket).revalidate(EPOCH, f));
            Files.writeString(staging, "interrupted");
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertThrows(IllegalStateException.class, store::snapshot);
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 1));
        assertEquals("interrupted", Files.readString(staging));
    }

    @Test void alteredOrMissingCheckpointNeverReseedsEnergy(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(12), f).orElseThrow();
        var file = dir.resolve(EPOCH + ".swe");
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            var bytes = Files.readAllBytes(file);
            bytes[bytes.length - 1] ^= 1;
            Files.write(file, bytes);
            assertThrows(IOException.class, () -> store.reserve(ticket));
            assertArrayEquals(bytes, Files.readAllBytes(file));
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        Files.write(file, new byte[3]);
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        Files.delete(file);
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.create(dir, ticket.before()));
        assertTrue(Files.notExists(file));
    }

    @Test void forgedAfterBalanceCannotMintEnergy(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(9), f).orElseThrow();
        var state = ticket.pending();
        var plan = state.pending();
        var forged = new SlimeworksEnergyTickJournal.Intent(plan.tick(), plan.storeRevision(),
                plan.topologyRevision(), plan.before(), plan.before(), plan.movements(),
                plan.consumers(), plan.consumedUnits());
        var fake = new SlimeworksEnergyTickJournal.State(EPOCH, state.storeRevision(), state.lastSettledTick(),
                state.topologyRevision(), state.phase(), state.nodes(), forged);
        var bad = new SlimeworksEnergyTickJournal.Ticket(ticket.before(), fake);
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            assertThrows(IOException.class, () -> store.reserve(bad));
            assertEquals(ticket.before(), store.snapshot());
            assertTrue(store.reserve(ticket).revalidate(EPOCH, f));
            assertEquals(5, store.settle(ticket, 8).after().nodes().get(id(0)).stored());
        }
        // Even a correctly checksummed file must pass an independent reconstruction.
        var malformed = SlimeworksEnergyCheckpoint.transfer(bad, 8);
        assertThrows(IOException.class, () -> SlimeworksEnergyCheckpoint.restore(malformed, EPOCH));
    }

    @Test void staleObservationAfterDiskHandoffCannotBeRetried(@TempDir Path root) throws Exception {
        for (String fault : new String[]{"epoch", "revision", "unload", "balance", "remove", "attach", "replace"}) {
            var f = new Fixture(); f.seeded();
            var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(23), f).orElseThrow();
            var dir = Files.createDirectory(root.resolve(fault));
            try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
                var reservation = store.reserve(ticket);
                var path = dir.resolve(EPOCH + ".swe");
                var pending = Files.readAllBytes(path);
                UUID epoch = EPOCH;
                switch (fault) {
                    case "epoch" -> epoch = UUID.randomUUID();
                    case "revision" -> f.version++;
                    case "unload" -> f.cells.put(at(2), SlimeworksEnergyTopology.Probe.unknown());
                    case "balance" -> f.put(generator(0, 9));
                    case "remove" -> f.cells.remove(at(1));
                    case "attach" -> f.put(capacitor(2, 0));
                    case "replace" -> f.put(new SlimeworksEnergyNetwork.Node(UUID.randomUUID(), WORLD,
                            0, 72, 0, SlimeworksEnergyNetwork.Kind.GENERATOR, 10, 20, 0, 6, 0, 0));
                }
                assertFalse(reservation.revalidate(epoch, f), fault);
                var restored = new Fixture(); restored.seeded();
                assertFalse(reservation.revalidate(EPOCH, restored), fault);
                assertThrows(IOException.class, () -> store.settle(ticket, 8), fault);
                assertArrayEquals(pending, Files.readAllBytes(path), fault);
            }
            try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 1)) {
                assertEquals(SlimeworksEnergyTickJournal.onRestart(ticket.pending()), store.snapshot(), fault);
            }
        }
    }

    @Test void unloadOfNodeOrEmptyFaceChunkQuarantinesOriginalBalances(@TempDir Path root) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        // Nodes at (0,72,0) and (1,72,0) require empty faces in both negative chunks.
        for (var chunk : new int[][]{{0, 0}, {-1, 0}, {0, -1}}) {
            Path dir = Files.createDirectory(root.resolve(chunk[0] + "_" + chunk[1]));
            try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
                var reservation = store.reserve(ticket);
                assertTrue(reservation.revalidate(EPOCH, f));
                reservation.chunkUnavailable(WORLD, chunk[0], chunk[1]);
                assertEquals(Notice.REVOKED, reservation.notice());
                assertThrows(IOException.class, () -> store.settle(ticket, 8));
            }
            try (var recovered = SlimeworksEnergyStore.reopen(dir, EPOCH, 1)) {
                assertEquals(SlimeworksEnergyTickJournal.Phase.QUARANTINED, recovered.snapshot().phase());
                assertEquals(ticket.before().nodes(), recovered.snapshot().nodes());
            }
        }
    }

    @Test void changesAtEitherNodeOrItsBoundaryCannotBeUndoneByRestoringBlocks(@TempDir Path root)
            throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        int i = 0;
        for (var pos : new Position[]{at(0), at(1), at(-1), at(2), new Position(WORLD, 1, 71, 0),
                new Position(WORLD, 0, 73, 0), new Position(WORLD, 1, 72, 1), new Position(WORLD, 0, 72, -1)}) {
            var dir = Files.createDirectory(root.resolve("change" + i++));
            try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
                var reservation = store.reserve(ticket);
                reservation.blockChanged(pos);
                reservation.blockChanged(pos);
                assertEquals(Notice.REVOKED, reservation.notice());
                assertFalse(reservation.revalidate(EPOCH, f));
                assertThrows(IOException.class, () -> store.settle(ticket, 8));
            }
        }
    }

    @Test void worldUnloadAfterStagingPreservesBothImages(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.put(generator(0, 10)); f.put(capacitor(1, 0));
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            var reservation = store.reserve(ticket);
            assertTrue(reservation.revalidate(EPOCH, f));
            var staged = store.stageSettlement(ticket, 8);
            var original = Files.readAllBytes(dir.resolve(EPOCH + ".swe"));
            var proposed = Files.readAllBytes(dir.resolve(EPOCH + ".pending"));
            reservation.worldUnavailable(WORLD);
            assertEquals(Notice.REVOKED, reservation.notice());
            assertThrows(IOException.class, () -> store.commitSettlement(staged));
            assertArrayEquals(original, Files.readAllBytes(dir.resolve(EPOCH + ".swe")));
            assertArrayEquals(proposed, Files.readAllBytes(dir.resolve(EPOCH + ".pending")));
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 1));
    }

    @Test void unrelatedNoticesAllowOneDebitAndLateUnloadCannotRefundIt(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            var reservation = store.reserve(ticket);
            assertTrue(reservation.revalidate(EPOCH, f));
            UUID other = new UUID(3, 100);
            reservation.worldUnavailable(other);
            reservation.chunkUnavailable(other, 0, 0);
            reservation.blockChanged(new Position(other, 0, 72, 0));
            reservation.chunkUnavailable(WORLD, -1, -1);
            reservation.blockChanged(new Position(WORLD, 1, 73, 1));
            reservation.blockChanged(at(3));
            assertEquals(Notice.NONE, reservation.notice());
            var paid = store.settle(ticket, 8);
            reservation.chunkUnavailable(WORLD, 0, 0);
            reservation.blockChanged(at(0));
            assertEquals(Notice.PUBLICATION_CLAIMED, reservation.notice());
            assertEquals(paid.after(), store.snapshot());
            assertThrows(IOException.class, () -> store.settle(ticket, 9));
        }
        try (var recovered = SlimeworksEnergyStore.reopen(dir, EPOCH, 2)) {
            assertEquals(5, recovered.snapshot().nodes().get(id(0)).stored());
        }
    }

    @Test void invalidationDuringObservationCannotBeOverwrittenBySuccess(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            var reservation = store.reserve(ticket);
            var entered = new CountDownLatch(1);
            var resume = new CountDownLatch(1);
            var reader = new Fixture() {
                @Override public long revision() {
                    entered.countDown();
                    try {
                        if (!resume.await(5, TimeUnit.SECONDS)) throw new AssertionError("Owner stalled");
                    } catch (InterruptedException interrupted) {
                        throw new AssertionError(interrupted);
                    }
                    return version;
                }
            };
            reader.seeded();
            var check = new FutureTask<>(() -> reservation.revalidate(EPOCH, reader));
            Thread.startVirtualThread(check);
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                assertTrue(reservation.invalidate());
            } finally {
                resume.countDown();
            }
            assertFalse(check.get(5, TimeUnit.SECONDS));
            assertFalse(reservation.revalidate(EPOCH, f));
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertEquals(ticket.pending(), store.snapshot());
        }
    }

    @Test void invalidationAfterObservationKeepsOriginalPendingDebit(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            var reservation = store.reserve(ticket);
            assertTrue(reservation.revalidate(EPOCH, f));
            assertTrue(reservation.invalidate());
            assertTrue(reservation.invalidate());
            assertFalse(reservation.revalidate(EPOCH, f));
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertTrue(Files.notExists(dir.resolve(EPOCH + ".pending")));
        }
        try (var store = SlimeworksEnergyStore.reopen(dir, EPOCH, 1)) {
            assertEquals(SlimeworksEnergyTickJournal.onRestart(ticket.pending()), store.snapshot());
        }
    }

    @Test void revocationAfterForceBlocksBufferCreditAndPreservesEvidence(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.put(generator(0, 10)); f.put(capacitor(1, 0));
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        var file = dir.resolve(EPOCH + ".swe");
        var stage = dir.resolve(EPOCH + ".pending");
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            var reservation = store.reserve(ticket);
            assertTrue(reservation.revalidate(EPOCH, f));
            var pending = Files.readAllBytes(file);
            var transfer = store.stageSettlement(ticket, 8);
            var staged = Files.readAllBytes(stage);
            assertTrue(reservation.invalidate());
            assertThrows(IOException.class, () -> store.commitSettlement(transfer));
            assertThrows(IOException.class, () -> store.commitSettlement(transfer));
            assertThrows(IllegalStateException.class, store::snapshot);
            assertArrayEquals(pending, Files.readAllBytes(file));
            assertArrayEquals(staged, Files.readAllBytes(stage));
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 1));
    }

    @Test void modifiedCheckpointOrStagingBlocksPublicationEvenAfterRestoration(@TempDir Path root) throws Exception {
        for (var suffix : new String[]{".swe", ".pending"}) {
            var dir = Files.createDirectory(root.resolve(suffix));
            var f = new Fixture(); f.seeded();
            var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
            try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
                assertTrue(store.reserve(ticket).revalidate(EPOCH, f));
                var transfer = store.stageSettlement(ticket, 8);
                var path = dir.resolve(EPOCH + suffix);
                var original = Files.readAllBytes(path);
                Files.writeString(path, "other image");
                assertThrows(IOException.class, () -> store.commitSettlement(transfer));
                assertEquals("other image", Files.readString(path));
                Files.write(path, original);
                assertThrows(IOException.class, () -> store.commitSettlement(transfer));
                assertThrows(IllegalStateException.class, store::snapshot);
            }
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 1));
        }
    }

    @Test void stagedHandlesAreWriterSpecificAndLateInvalidationCannotRefund(@TempDir Path root) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        var first = Files.createDirectory(root.resolve("first"));
        var second = Files.createDirectory(root.resolve("second"));
        try (var a = SlimeworksEnergyStore.create(first, ticket.before());
             var b = SlimeworksEnergyStore.create(second, ticket.before())) {
            var owner = a.reserve(ticket);
            assertTrue(owner.revalidate(EPOCH, f));
            assertTrue(b.reserve(ticket).revalidate(EPOCH, f));
            var staged = a.stageSettlement(ticket, 8);
            var other = b.stageSettlement(ticket, 8);
            assertThrows(IOException.class, () -> a.commitSettlement(other));
            var paid = a.commitSettlement(staged);
            assertFalse(owner.invalidate());
            assertThrows(IOException.class, () -> a.commitSettlement(staged));
            assertEquals(5, paid.after().nodes().get(id(0)).stored());
            assertEquals(paid.after(), a.snapshot());
        }
        try (var a = SlimeworksEnergyStore.reopen(first, EPOCH, 2)) {
            assertEquals(5, a.snapshot().nodes().get(id(0)).stored());
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(second, EPOCH, 1));
    }

    @Test void concurrentInvalidationAndCommitHaveExactlyOneWinner(@TempDir Path dir) throws Exception {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(1), f).orElseThrow();
        boolean revoked;
        try (var store = SlimeworksEnergyStore.create(dir, ticket.before())) {
            var owner = store.reserve(ticket);
            assertTrue(owner.revalidate(EPOCH, f));
            var staged = store.stageSettlement(ticket, 8);
            var start = new CountDownLatch(1);
            var invalidation = new FutureTask<>(() -> {
                start.await();
                return owner.invalidate();
            });
            Thread.startVirtualThread(invalidation);
            start.countDown();
            SlimeworksEnergyStore.Receipt receipt = null;
            try {
                receipt = store.commitSettlement(staged);
            } catch (IOException denied) {
                assertEquals("Energy reservation revoked", denied.getMessage());
            }
            revoked = invalidation.get(5, TimeUnit.SECONDS);
            assertEquals(revoked, receipt == null);
            assertEquals(revoked, owner.invalidate());
            assertThrows(IOException.class, () -> store.commitSettlement(staged));
        }
        var disk = SlimeworksEnergyCheckpoint.restore(Files.readAllBytes(dir.resolve(EPOCH + ".swe")), EPOCH);
        if (revoked) {
            assertEquals(SlimeworksEnergyTickJournal.onRestart(ticket.pending()), disk);
            assertTrue(Files.exists(dir.resolve(EPOCH + ".pending")));
        } else {
            assertEquals(SlimeworksEnergyCheckpoint.settled(ticket, 8), disk);
            assertTrue(Files.notExists(dir.resolve(EPOCH + ".pending")));
        }
    }
}
