package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Input;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Plan;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergyFuelTest {
    private static final UUID EPOCH = new UUID(1, 1), WORLD = new UUID(2, 2);
    private static final UUID GEN = new UUID(3, 3), LOAD = new UUID(4, 4), OP = new UUID(5, 5);
    private static final String DIGEST = "ab".repeat(32);
    @TempDir Path dir;

    private static Input input(int count, long revision, long units) {
        return new Input(EPOCH, GEN, 0, revision, count, DIGEST, "slimeworks:test_fuel", units);
    }

    private static Node generator(long stored) {
        return new Node(GEN, WORLD, -16, 64, 0, Kind.GENERATOR, stored, 20, 0, 5, 0, 0);
    }

    private static final class Live implements SlimeworksEnergyFuel.Reader {
        final Thread owner = Thread.currentThread();
        Node consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
        Node generator = generator(10);
        Input slot = input(1, 7, 10);
        long revision = 17;
        int probes;
        boolean loaded = true;
        Runnable during = () -> {};

        @Override public long revision() { assertSame(owner, Thread.currentThread()); return revision; }

        @Override public Input fuel(UUID id) {
            assertSame(owner, Thread.currentThread());
            assertEquals(GEN, id);
            return slot;
        }

        @Override public Probe probe(Position p) {
            assertSame(owner, Thread.currentThread());
            probes++;
            during.run();
            if (!loaded && p.x() < -16) return Probe.unknown();
            if (p.equals(Position.of(generator))) return Probe.node(generator);
            if (p.equals(Position.of(consumer))) return Probe.node(consumer);
            return Probe.empty();
        }

        State start() {
            return SlimeworksEnergyTickJournal.initialize(EPOCH,
                    SlimeworksEnergyTopology.discover(Position.of(generator), this));
        }

        SlimeworksEnergyFuel.Prepared prepare(State before) {
            return SlimeworksEnergyFuel.prepare(before, OP, 8, slot, this).orElseThrow();
        }
    }

    @Test void fuelWatchCoversDiscoveryAndBoundaryUntilPreWriteCancellation() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        live.probes = 0;
        live.during = () -> index.fuelChanged(Position.of(live.generator));
        assertTrue(index.prepareFuel(before, OP, 8, live.slot, live).isEmpty());
        assertEquals(1, live.probes);
        assertFalse(index.watchingFuel());

        live.during = () -> {};
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        index.fuelChanged(Position.of(live.consumer));
        assertFalse(prepared.cancelledBeforeWrite());
        index.chunkUnavailable(WORLD, -2, 0); // empty face at x = -17
        assertTrue(prepared.cancelledBeforeWrite());
        assertTrue(index.cancelFuel(prepared));
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertTrue(Files.notExists(dir.resolve(EPOCH + ".pending")));
            assertEquals(before, store.snapshot());
        }
        var next = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        assertFalse(index.cancelFuel(prepared));
        assertTrue(index.watchingFuel());
        index.close();
        assertTrue(next.cancelledBeforeWrite());
        assertFalse(index.watchingFuel());
    }

    @Test void transfersAndFuelShareComponentOwnershipAndTickBudget() throws IOException {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var transfer = SlimeworksEnergyCheckpoint.canonical(before, 8);
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        assertTrue(index.schedule(8, transfer).isEmpty());
        assertTrue(prepared.cancelledBeforeWrite());
        assertTrue(index.cancelFuel(prepared));

        var payment = index.schedule(8, transfer).orElseThrow();
        live.probes = 0;
        assertTrue(index.prepareFuel(before, OP, 8, live.slot, live).isEmpty());
        assertTrue(index.cancel(payment));
        assertTrue(index.prepareFuel(before, OP, 8, live.slot, live).isEmpty());
        assertEquals(0, live.probes);
        assertTrue(index.cancelFuel(index.prepareFuel(before, OP, 9, live.slot, live).orElseThrow()));
    }

    @Test void onlySchedulingIndexCanRecheckAndNoRecheckCanReleasePendingFuel() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var worker = new FutureTask<>(() -> store.reserveFuel(prepared));
            Thread.startVirtualThread(worker);
            var hold = worker.get(5, TimeUnit.SECONDS);
            assertFalse(hold.revalidate(live));
            assertFalse(new SlimeworksEnergyIndex().recheckFuel(hold, live));
            assertTrue(index.recheckFuel(hold, live));
            assertFalse(index.recheckFuel(hold, live));
            assertFalse(index.cancelFuel(prepared));
            assertTrue(index.watchingFuel());
            assertTrue(index.observe(before).isEmpty());
        }
        index.close();
        assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
    }

    @Test void withdrawalEvenWithAnIdenticalReplacementVetoesWorkerResult() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var hold = store.reserveFuel(prepared);
            live.probes = 0;
            live.during = () -> index.fuelChanged(Position.of(live.generator));
            assertFalse(index.recheckFuel(hold, live));
            assertEquals(1, live.probes);
            live.during = () -> {};
            assertFalse(index.recheckFuel(hold, live));
            assertFalse(index.cancelFuel(prepared));
            assertTrue(index.watchingFuel());
        }
        assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
    }

    @Test void failedWorkerClaimedWriteRemainsFenced() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        var stage = dir.resolve(EPOCH + ".pending");
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            Files.writeString(stage, "interrupted");
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            index.worldUnavailable(WORLD);
            assertFalse(index.cancelFuel(prepared));
            assertFalse(prepared.cancelledBeforeWrite());
            assertTrue(index.observe(before).isEmpty());
            assertEquals("interrupted", Files.readString(stage));
        }
    }

    @Test void oneItemFitsExactlyWithoutChangingTheSourceOrAllocatingEnergy() throws Exception {
        var live = new Live();
        var before = live.start();
        var prepared = live.prepare(before);
        var plan = prepared.plan();
        assertEquals(10, plan.storedBefore());
        assertEquals(20, plan.proposedAfter());
        assertEquals(0, plan.remainingItems());
        var file = dir.resolve(EPOCH + ".swe");
        byte[] initial;
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            initial = Files.readAllBytes(file);
            var worker = new FutureTask<>(() -> store.reserveFuel(prepared));
            Thread.startVirtualThread(worker);
            var hold = worker.get(5, TimeUnit.SECONDS);
            assertArrayEquals(initial, Files.readAllBytes(file));
            assertTrue(Files.size(dir.resolve(EPOCH + ".pending")) <= SlimeworksEnergyFuel.MAX_BYTES);
            assertThrows(IllegalStateException.class, store::snapshot);
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertThrows(IllegalStateException.class, () -> store.reserveFuel(live.prepare(before)));
            var transfer = SlimeworksEnergyCheckpoint.canonical(before, 8);
            assertThrows(IllegalStateException.class, () -> store.reserve(transfer));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
            assertTrue(hold.revalidate(live));
            assertFalse(hold.revalidate(live));
            assertEquals(1, live.slot.count());
            assertEquals(10, live.generator.stored());
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        assertEquals(plan, SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 1));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        assertArrayEquals(initial, Files.readAllBytes(file));
    }

    @Test void refusesOverfillWrongRoleAndUncertainBoundaryBeforeWriting() {
        var live = new Live();
        var before = live.start();
        assertThrows(IllegalArgumentException.class, () -> input(0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> input(65, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> input(1, Long.MAX_VALUE, 1));
        assertThrows(IllegalArgumentException.class, () -> input(1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> input(1, 1, Long.MAX_VALUE));
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, input(1, 7, 11), live).isEmpty());
        var wrong = new Input(EPOCH, LOAD, 0, 7, 1, DIGEST, "slimeworks:test_fuel", 10);
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, wrong, live).isEmpty());
        live.generator = generator(20);
        assertTrue(SlimeworksEnergyFuel.prepare(live.start(), OP, 8, live.slot, live).isEmpty());
        live.generator = generator(10);
        live.loaded = false;
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, live.slot, live).isEmpty());
        live.loaded = true;
        live.during = () -> live.slot = input(1, 8, 10);
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, live.slot, live).isEmpty());
    }

    @Test void recheckIsRevocableSingleUseAndBounded() throws Exception {
        for (String fault : new String[]{"slot", "digest", "yield", "count", "epoch", "replacement", "balance",
                "unload", "veto", "early-veto", "closed", "revision", "error"}) {
            var live = new Live();
            var before = live.start();
            var prepared = live.prepare(before);
            var plan = prepared.plan();
            var root = Files.createDirectory(dir.resolve(fault));
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                live.probes = 0;
                switch (fault) {
                    case "slot" -> live.slot = input(1, 8, 10);
                    case "digest" -> live.slot = new Input(EPOCH, GEN, 0, 7, 1, "cd".repeat(32), live.slot.rule(), 10);
                    case "yield" -> live.slot = input(1, 7, 9);
                    case "count" -> live.slot = input(2, 7, 10);
                    case "epoch" -> live.slot = new Input(OP, GEN, 0, 7, 1, DIGEST, live.slot.rule(), 10);
                    case "replacement" -> live.generator = new Node(OP, WORLD, -16, 64, 0, Kind.GENERATOR, 10, 20, 0, 5, 0, 0);
                    case "balance" -> live.generator = generator(9);
                    case "unload" -> live.loaded = false;
                    case "veto" -> live.during = hold::invalidate;
                    case "early-veto" -> prepared.invalidate();
                    case "closed" -> store.close();
                    case "revision" -> live.during = () -> live.revision++;
                    case "error" -> live.during = () -> { throw new IllegalStateException(); };
                    default -> fail(fault);
                }
                assertFalse(hold.revalidate(live), fault);
                assertTrue(live.probes <= SlimeworksEnergyTopology.MAX_PROBES);
                assertFalse(hold.revalidate(new Live()));
            }
            assertEquals(plan, SlimeworksEnergyStore.inspectFuel(root, EPOCH, 0));
        }
    }

    @Test void sourceMustRemainTheSameThroughoutTheOwnerRecheck() throws Exception {
        var coal = new Input(EPOCH, GEN, 4, 11, 4, DIGEST, "slimeworks:coal", 10);
        for (String change : new String[]{"moved", "rule", "denied", "reinserted"}) {
            var live = new Live();
            live.slot = coal;
            var before = live.start();
            var prepared = live.prepare(before);
            var root = Files.createDirectory(dir.resolve(change));
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                live.during = () -> live.slot = switch (change) {
                    case "moved" -> new Input(EPOCH, GEN, 5, 11, 4, DIGEST, coal.rule(), 10);
                    case "rule" -> new Input(EPOCH, GEN, 4, 11, 4, DIGEST, "slimeworks:other", 10);
                    case "denied" -> null;
                    case "reinserted" -> new Input(EPOCH, GEN, 4, 12, 4, DIGEST, coal.rule(), 10);
                    default -> throw new AssertionError(change);
                };
                assertFalse(hold.revalidate(live), change);
                live.during = () -> {};
                live.slot = coal;
                assertFalse(hold.revalidate(live), "Cannot retry after a slot change");
            }
            assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
        }
    }

    @Test void vetoBeforeWorkerEntryLeavesNoEvidenceOrBalanceChange() throws Exception {
        var live = new Live();
        var before = live.start();
        var prepared = live.prepare(before);
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            prepared.invalidate();
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertTrue(Files.notExists(dir.resolve(EPOCH + ".pending")));
            assertEquals(before, store.snapshot());
        }
        try (var reopened = SlimeworksEnergyStore.reopen(dir, EPOCH, 0)) {
            assertEquals(before, reopened.snapshot());
        }
    }

    @Test void competingStagingFileIsNeverReplaced() throws Exception {
        var live = new Live();
        var before = live.start();
        var stage = dir.resolve(EPOCH + ".pending");
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            Files.writeString(stage, "interrupted");
            assertThrows(IOException.class, () -> store.reserveFuel(live.prepare(before)));
            assertThrows(IllegalStateException.class, store::snapshot);
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertEquals("interrupted", Files.readString(stage));
    }

    @Test void staleFuelCannotOverwritePowerTransferOrSpendTheSameTick() throws Exception {
        var live = new Live();
        var before = live.start();
        var prepared = live.prepare(before);
        var stale = live.prepare(before);
        var transfer = SlimeworksEnergyCheckpoint.canonical(before, 8);
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var reservation = store.reserve(transfer);
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertTrue(reservation.revalidate(EPOCH, live));
            var after = store.settle(transfer, 18).after();
            assertThrows(IOException.class, () -> store.reserveFuel(stale));
            assertThrows(IllegalArgumentException.class, () -> new Plan(after, OP, 8, live.slot));
            assertEquals(after, store.snapshot());
            assertEquals(1, after.completedTransfers());
        }
    }

    @Test void corruptOversizedOrMismatchedImagesNeverClearTheFence() throws Exception {
        var live = new Live();
        live.slot = input(64, 7, 5);
        var before = live.start();
        var prepared = live.prepare(before);
        var plan = prepared.plan();
        assertEquals(63, plan.remainingItems());
        try (var store = SlimeworksEnergyStore.create(dir, before)) { store.reserveFuel(prepared); }
        var pending = dir.resolve(EPOCH + ".pending");
        var bytes = Files.readAllBytes(pending);
        var corrupt = bytes.clone();
        corrupt[corrupt.length - 1] ^= 1;
        for (var invalid : new byte[][]{corrupt, new byte[3], new byte[SlimeworksEnergyFuel.MAX_BYTES + 1]}) {
            Files.write(pending, invalid);
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
            assertArrayEquals(invalid, Files.readAllBytes(pending));
        }
        Files.write(pending, bytes);
        // A different, valid component image with identical generator, epoch and
        // revisions must fail even though the proposed fuel arithmetic still fits.
        live.consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 4, 0);
        var replaced = live.start();
        assertEquals(plan.proposedAfter(), live.prepare(replaced).plan().proposedAfter());
        Files.write(dir.resolve(EPOCH + ".swe"), SlimeworksEnergyCheckpoint.initial(replaced));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        assertArrayEquals(bytes, Files.readAllBytes(pending));
    }
}
