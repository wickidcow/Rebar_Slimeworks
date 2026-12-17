package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation.Notice;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Reader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergyIndexTest {
    private static final UUID WORLD = new UUID(10, 0);
    private static final UUID OTHER = new UUID(10, 1);
    private final SlimeworksEnergyIndex index = new SlimeworksEnergyIndex();
    private final List<SlimeworksEnergyStore> stores = new ArrayList<>();
    @TempDir Path root;

    @AfterEach void close() throws IOException {
        index.close();
        for (var store : stores) store.close();
    }

    private record Pair(Node generator, Node load) implements Reader {
        @Override public long revision() { return 7; }
        @Override public Probe probe(Position position) {
            if (Position.of(generator).equals(position)) return Probe.node(generator);
            if (Position.of(load).equals(position)) return Probe.node(load);
            return Probe.empty();
        }
    }

    private record Transfer(SlimeworksEnergyStore store, Ticket ticket, Pair pair, Reservation watch) {
        UUID epoch() { return ticket.before().componentEpoch(); }
        boolean admit(SlimeworksEnergyIndex index) { return index.admit(watch, epoch(), pair); }
        boolean settleAndComplete(SlimeworksEnergyIndex index) throws IOException {
            return index.complete(settle(), this::epoch, pair);
        }
        SlimeworksEnergyStore.Receipt settle() throws IOException { return store.settle(ticket, 8); }
    }

    private Transfer transfer(UUID world, int x, int installation, int epoch) throws IOException {
        var ticket = proposal(world, x, installation, epoch, 1);
        var store = SlimeworksEnergyStore.create(Files.createTempDirectory(root, "component"), ticket.before());
        stores.add(store);
        return new Transfer(store, ticket, pairFor(ticket), store.reserve(ticket));
    }

    private static Pair pairFor(Ticket ticket) {
        var nodes = ticket.before().nodes().values();
        return new Pair(nodes.stream().filter(n -> n.kind() == Kind.GENERATOR).findFirst().orElseThrow(),
                nodes.stream().filter(n -> n.kind() == Kind.CONSUMER).findFirst().orElseThrow());
    }

    private static Ticket proposal(UUID world, int x, int installation, int epoch, long tick) {
        var pair = new Pair(new Node(new UUID(20, installation), world, x, 64, 0,
                Kind.GENERATOR, 10, 20, 0, 6, 0, 0),
                new Node(new UUID(21, installation), world, x + 1, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0));
        var seed = Position.of(pair.generator);
        var state = SlimeworksEnergyTickJournal.initialize(new UUID(30, epoch),
                SlimeworksEnergyTopology.discover(seed, pair));
        var plan = SlimeworksEnergyPreflight.propose(seed, pair, tick).candidate();
        return SlimeworksEnergyTickJournal.prepare(state, plan, pair).orElseThrow();
    }

    @Test void inventoryNoticesFollowExactMembersFromQueueThroughReservation() {
        var ticket = proposal(WORLD, 0, 1, 1, 10);
        var nearby = proposal(WORLD, 3, 2, 2, 10);
        var pair = pairFor(ticket);
        assertFalse(index.watchingInventories());
        var first = index.observe(ticket.before()).orElseThrow();
        var neighbor = index.observe(nearby.before()).orElseThrow();
        assertFalse(index.watchingFuel());
        assertTrue(index.watchingInventories());
        index.inventoryChanged(new Position(WORLD, 2, 64, 0)); // shared empty face
        index.inventoryChanged(new Position(OTHER, 1, 64, 0));
        assertFalse(first.revoked());
        index.inventoryChanged(Position.of(pair.load));
        assertTrue(first.revoked());
        assertTrue(index.schedule(10, ticket, first).isEmpty());
        index.discard(first);

        var next = index.schedule(10, ticket).orElseThrow();
        index.discard(first);
        index.inventoryChanged(Position.of(pair.generator));
        assertEquals(Notice.REVOKED, next.notice());
        assertTrue(index.cancel(next));
        assertFalse(neighbor.revoked());
        index.discard(neighbor);
        assertFalse(index.watchingInventories());
        assertTrue(index.observe(ticket.before()).isPresent());
        index.close();
        assertFalse(index.watchingInventories());
    }

    @Test void onlyOriginalLiveWatchCanPromoteAndDiscardCannotDetachItsSuccessor() {
        var ticket = proposal(WORLD, 0, 1, 1, 10);
        var equivalent = proposal(WORLD, 0, 1, 1, 10);
        assertEquals(ticket.before(), equivalent.before());
        var stale = index.observe(ticket.before()).orElseThrow();
        index.discard(stale);
        var watch = index.observe(ticket.before()).orElseThrow();
        index.discard(stale);
        assertTrue(index.schedule(10, ticket, stale).isEmpty());
        assertTrue(index.schedule(10, equivalent, watch).isEmpty());
        try (var other = new SlimeworksEnergyIndex()) {
            other.discard(watch);
            assertTrue(other.schedule(10, ticket, watch).isEmpty());
        }
        assertTrue(index.schedule(9, ticket, watch).isEmpty());
        var active = index.schedule(10, ticket, watch).orElseThrow();
        assertTrue(index.schedule(10, ticket, watch).isEmpty());
        index.discard(watch);
        index.blockChanged(new Position(WORLD, 2, 64, 0));
        assertEquals(Notice.REVOKED, active.notice());
        assertTrue(index.cancel(active));
    }

    @Test void queuedAndActiveWatchesShareCapacityAndTickBudget() {
        var ticket = proposal(WORLD, 0, 1, 1, 20);
        var watch = index.observe(ticket.before()).orElseThrow();
        for (int i = 1; i < SlimeworksEnergyIndex.MAX_RESERVATIONS; i++) {
            var other = proposal(WORLD, 4 * i, i + 1, i + 1, 20);
            if (i <= SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK)
                assertTrue(index.schedule(20, other).isPresent());
            else assertTrue(index.observe(other.before()).isPresent());
        }
        assertTrue(index.observe(proposal(WORLD, 200, 100, 100, 20).before()).isEmpty());
        assertTrue(index.schedule(20, ticket, watch).isEmpty());
        assertFalse(watch.revoked());
        index.close();
        assertTrue(watch.revoked());
        assertTrue(index.observe(ticket.before()).isEmpty());
    }

    @Test void fullIndexRefusesBeforeDiskAndNeverEvictsAnIndependentWatch() throws Exception {
        var watches = new ArrayList<Reservation>();
        for (int i = 0; i < SlimeworksEnergyIndex.MAX_RESERVATIONS; i++) {
            long tick = i + 1;
            watches.add(index.schedule(tick, proposal(WORLD, i * 4, i, i, tick)).orElseThrow());
        }
        var extra = proposal(WORLD, 200, 100, 100, 100);
        try (var store = SlimeworksEnergyStore.create(root, extra.before())) {
            assertTrue(index.schedule(100, extra).isEmpty());
            for (var watch : watches) assertEquals(Notice.NONE, watch.notice());
            assertTrue(index.cancel(watches.getFirst()));
            var waiting = index.schedule(100, extra).orElseThrow();
            index.close();
            assertFalse(store.reserveScheduled(waiting));
            assertTrue(index.schedule(100, extra).isEmpty());
        }
        try (var store = SlimeworksEnergyStore.reopen(root, extra.before().componentEpoch(), 0)) {
            assertEquals(extra.before(), store.snapshot());
        }
    }

    @Test void conflictsAndCancellationsConsumeBudgetWithoutCatchUpOrClockRollback() {
        var one = proposal(WORLD, 0, 1, 1, 1);
        var two = proposal(WORLD, 2, 2, 2, 1);
        var first = index.schedule(1, one).orElseThrow();
        assertTrue(index.schedule(1, two).isEmpty());
        assertEquals(Notice.REVOKED, first.notice());
        assertTrue(index.cancel(first));
        for (int i = 2; i < SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK; i++)
            assertTrue(index.cancel(index.schedule(1, one).orElseThrow()));
        assertTrue(index.schedule(1, one).isEmpty());
        assertTrue(index.schedule(100, one).isEmpty());
        assertTrue(index.schedule(2, proposal(WORLD, 0, 1, 1, 2)).isEmpty());
        var later = proposal(WORLD, 0, 1, 1, 100);
        for (int i = 0; i < SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK; i++)
            assertTrue(index.cancel(index.schedule(100, later).orElseThrow()));
        assertTrue(index.schedule(100, later).isEmpty());
    }

    @Test void fencedWatchCannotBeCancelledOrReplacedByALateCallback() {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var stale = index.schedule(1, ticket).orElseThrow();
        assertTrue(index.cancel(stale));
        var current = index.schedule(1, ticket).orElseThrow();
        index.fence(stale);
        assertEquals(Notice.NONE, current.notice());
        index.fence(current);
        assertEquals(Notice.REVOKED, current.notice());
        index.worldUnavailable(WORLD);
        assertFalse(index.cancel(current));
        assertTrue(index.schedule(1, ticket).isEmpty());
        assertTrue(index.observe(ticket.before()).isEmpty());
    }

    @Test void boundaryUnloadBeforeWorkerClaimLeavesCheckpointReady() throws Exception {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var epoch = ticket.before().componentEpoch();
        try (var store = SlimeworksEnergyStore.create(root, ticket.before())) {
            var watch = index.schedule(1, ticket).orElseThrow();
            index.chunkUnavailable(WORLD, -1, 0);
            assertEquals(Notice.REVOKED, watch.notice());
            assertFalse(store.reserveScheduled(watch));
            assertTrue(index.cancel(watch));
            assertFalse(store.reserveScheduled(watch));
        }
        try (var store = SlimeworksEnergyStore.reopen(root, epoch, 0)) {
            assertEquals(ticket.before(), store.snapshot());
        }
    }

    @Test void cancellationKeepsTheSlotUntilAClaimedWriterReturns() throws Exception {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var watch = index.schedule(1, ticket).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(root, ticket.before())) {
            var task = new FutureTask<>(() -> store.reserveScheduled(watch));
            // Hold the disk monitor so the worker can claim the ticket but cannot write.
            synchronized (store) {
                Thread.startVirtualThread(task);
                long start = System.nanoTime();
                while (!watch.writingPending() && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5))
                    Thread.sleep(1);
                assertTrue(watch.writingPending());
                assertFalse(index.cancel(watch));
                index.worldUnavailable(WORLD);
                assertEquals(Notice.REVOKED, watch.notice());
                assertTrue(index.schedule(1, ticket).isEmpty());
                assertFalse(index.cancel(watch));
            }
            assertFalse(task.get(5, TimeUnit.SECONDS));
            assertEquals(ticket.before(), store.snapshot());
            assertTrue(index.cancel(watch));
            assertTrue(index.schedule(1, ticket).isPresent());
        }
    }

    @Test void durableReservationRequiresTheSchedulingOwnerAndFreshObservation() throws Exception {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var epoch = ticket.before().componentEpoch();
        var pair = pairFor(ticket);
        try (var store = SlimeworksEnergyStore.create(root, ticket.before());
             var other = new SlimeworksEnergyIndex()) {
            var watch = index.schedule(1, ticket).orElseThrow();
            assertFalse(index.recheck(watch, epoch, pair));
            var task = new FutureTask<>(() -> store.reserveScheduled(watch));
            Thread.startVirtualThread(task);
            assertTrue(task.get(5, TimeUnit.SECONDS));
            assertSame(ticket.pending(), store.snapshot());
            assertFalse(store.reserveScheduled(watch));
            assertFalse(other.admit(watch, epoch, pair));
            assertFalse(other.recheck(watch, epoch, pair));
            assertFalse(watch.revalidate(epoch, pair));
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertTrue(index.recheck(watch, epoch, pair));
            assertFalse(index.recheck(watch, epoch, pair));
            var receipt = store.settle(ticket, 8);
            assertSame(watch, receipt.reservation());
            assertTrue(index.complete(receipt, () -> epoch, pair));
            assertFalse(index.complete(receipt, () -> epoch, pair));
            assertEquals(5, receipt.after().nodes().get(pair.generator.installation()).stored());
        }
    }

    @Test void failedWorkerClaimCannotBeReplayedOnTheCorrectStore() throws Exception {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var other = proposal(OTHER, 0, 1, 1, 1);
        var watch = index.schedule(1, ticket).orElseThrow();
        try (var wrong = SlimeworksEnergyStore.create(Files.createDirectory(root.resolve("other")), other.before());
             var right = SlimeworksEnergyStore.create(root, ticket.before())) {
            assertThrows(IOException.class, () -> wrong.reserveScheduled(watch));
            assertFalse(watch.writingPending());
            assertFalse(right.reserveScheduled(watch));
            assertEquals(other.before(), wrong.snapshot());
            assertEquals(ticket.before(), right.snapshot());
            assertTrue(index.cancel(watch));
        }
    }

    @Test void unloadAfterPendingWriteQuarantinesOnRestart() throws Exception {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var epoch = ticket.before().componentEpoch();
        try (var store = SlimeworksEnergyStore.create(root, ticket.before())) {
            var watch = index.schedule(1, ticket).orElseThrow();
            assertTrue(store.reserveScheduled(watch));
            index.worldUnavailable(WORLD);
            assertFalse(index.recheck(watch, epoch, pairFor(ticket)));
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertTrue(index.cancel(watch));
        }
        try (var store = SlimeworksEnergyStore.reopen(root, epoch, 1)) {
            assertEquals(SlimeworksEnergyTickJournal.onRestart(ticket.pending()), store.snapshot());
        }
    }

    @Test void pistonDestinationAcrossChunkBoundaryVetoesPublicationAfterPendingWrite() throws IOException {
        var ticket = proposal(WORLD, 17, 1, 1, 1);
        var epoch = ticket.before().componentEpoch();
        try (var store = SlimeworksEnergyStore.create(root, ticket.before())) {
            var waiting = index.schedule(1, ticket).orElseThrow();
            assertTrue(store.reserveScheduled(waiting));
            assertTrue(index.recheck(waiting, epoch, pairFor(ticket)));
            // The piston and stone are in chunk zero. Only the destination at 16 touches the component.
            index.piston(new Position(WORLD, 14, 64, 0), false, 1, 0, 0,
                    List.of(new Position(WORLD, 15, 64, 0)), p -> p);
            assertEquals(Notice.REVOKED, waiting.notice());
            assertThrows(IOException.class, () -> store.settle(ticket, 8));
            assertTrue(index.cancel(waiting));
        }
        try (var store = SlimeworksEnergyStore.reopen(root, epoch, 1)) {
            assertEquals(SlimeworksEnergyTickJournal.onRestart(ticket.pending()), store.snapshot());
        }
    }

    @Test void stickyPullChecksOffAxisOriginsAndDestinationsWithoutRevokingDistantWork() {
        var first = index.observe(proposal(WORLD, 0, 1, 1, 1).before()).orElseThrow();
        var second = index.observe(proposal(WORLD, 4, 2, 2, 1).before()).orElseThrow();
        var distant = index.observe(proposal(WORLD, 10, 3, 3, 1).before()).orElseThrow();
        var other = index.observe(proposal(OTHER, 0, 4, 4, 1).before()).orElseThrow();
        var base = new Position(WORLD, 1, 65, 1);
        // The last attachment moves from x=3 to x=2 between separate networks.
        index.piston(base, true, -1, 0, 0, List.of(new Position(WORLD, 3, 65, 1),
                new Position(WORLD, 3, 64, 1), new Position(WORLD, 3, 64, 0)), p -> p);
        assertTrue(first.revoked());
        assertTrue(second.revoked());
        assertFalse(distant.revoked());
        assertFalse(other.revoked());
    }

    @Test void emptyPistonHeadMotionRevokesQueuedWorkButUnrelatedMotionDoesNot() {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        for (boolean retract : List.of(false, true)) {
            var queued = index.observe(ticket.before()).orElseThrow();
            var base = new Position(WORLD, 0, 66, 0);
            index.piston(base, retract, 0, 0, 1, List.<Position>of(), p -> p);
            assertFalse(queued.revoked());
            index.piston(base, retract, 0, -1, 0, List.<Position>of(), p -> p);
            assertTrue(queued.revoked());
            assertTrue(index.schedule(1, ticket, queued).isEmpty());
            index.discard(queued);
        }
    }

    @Test void oversizedOrMalformedPistonsFailClosedOnlyInTheirWorld() {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var remote = index.observe(proposal(OTHER, 0, 2, 2, 1).before()).orElseThrow();
        var base = new Position(WORLD, 100, 64, 0);
        var watch = index.observe(ticket.before()).orElseThrow();
        index.piston(base, false, 1, 0, 0, java.util.Collections.nCopies(16, base), p -> p);
        assertFalse(watch.revoked());
        index.piston(base, true, 1, 0, 0, java.util.Collections.nCopies(17, base),
                ignored -> fail("Oversized list was traversed"));
        assertTrue(watch.revoked());
        index.discard(watch);
        watch = index.observe(ticket.before()).orElseThrow();
        index.piston(base, false, 1, 1, 0, List.of(base), p -> p);
        assertTrue(watch.revoked());
        index.discard(watch);
        watch = index.observe(ticket.before()).orElseThrow();
        index.piston(base, false, 1, 0, 0, List.of(new Position(OTHER, 0, 64, 0)), p -> p);
        assertTrue(watch.revoked());
        assertFalse(remote.revoked());
    }

    @Test void lastBlastTargetAtLimitVetoesStagedSettlementAndKeepsRestartFenced() throws IOException {
        var ticket = proposal(WORLD, 0, 1, 1, 1);
        var epoch = ticket.before().componentEpoch();
        var distant = transfer(WORLD, 12, 2, 2);
        assertTrue(distant.admit(index));
        var directory = Files.createDirectory(root.resolve("blast"));
        var ledger = directory.resolve(epoch + ".swe");
        byte[] pending;
        try (var store = SlimeworksEnergyStore.create(directory, ticket.before())) {
            var watch = store.reserve(ticket);
            assertTrue(index.admit(watch, epoch, pairFor(ticket)));
            pending = Files.readAllBytes(ledger);
            var staged = store.stageSettlement(ticket, 8);
            var targets = new ArrayList<Position>();
            for (int i = 1; i < SlimeworksEnergyIndex.MAX_EXPLOSION_BLOCKS; i++)
                targets.add(new Position(WORLD, i, 90, 0));
            targets.add(new Position(WORLD, -1, 64, 0)); // Empty face across the chunk boundary.
            index.explosion(WORLD, List.copyOf(targets), p -> p);
            assertEquals(Notice.REVOKED, watch.notice());
            assertThrows(IOException.class, () -> store.commitSettlement(staged));
            assertTrue(distant.settleAndComplete(index));
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(directory, epoch, 1));
        assertTrue(Files.exists(directory.resolve(epoch + ".pending")));
        assertArrayEquals(pending, Files.readAllBytes(ledger));
    }

    @Test void oversizedBlastSkipsTraversalAndRevokesOnlyItsWorld() {
        var queued = index.observe(proposal(WORLD, 0, 1, 1, 1).before()).orElseThrow();
        var waiting = index.schedule(1, proposal(WORLD, 100, 2, 2, 1)).orElseThrow();
        var other = index.observe(proposal(OTHER, 0, 3, 3, 1).before()).orElseThrow();
        var huge = java.util.Collections.nCopies(Integer.MAX_VALUE, 1);
        index.explosion(WORLD, huge, ignored -> fail("Oversized list was traversed"));
        assertTrue(queued.revoked());
        assertEquals(Notice.REVOKED, waiting.notice());
        assertFalse(other.revoked());
    }

    @Test void malformedBlastCannotLeaveTheOriginWorldApproved() {
        var local = index.observe(proposal(WORLD, 0, 1, 1, 1).before()).orElseThrow();
        var other = index.observe(proposal(OTHER, 0, 2, 2, 1).before()).orElseThrow();
        index.explosion(WORLD, List.of(new Position(OTHER, 0, 64, 0)), p -> p);
        assertTrue(local.revoked());
        assertFalse(other.revoked());
    }

    @Test void sharedEmptyFaceRevokesBothNeighborsWithoutAffectingOtherComponents() throws Exception {
        var left = transfer(WORLD, 0, 1, 1);
        var right = transfer(WORLD, 3, 2, 2);
        var distant = transfer(WORLD, 8, 3, 3);
        var other = transfer(OTHER, 0, 4, 4);
        for (var transfer : List.of(left, right, distant, other)) assertTrue(transfer.admit(index));
        var staged = left.store.stageSettlement(left.ticket, 8);
        index.blockChanged(new Position(WORLD, 2, 64, 0));
        assertEquals(Notice.REVOKED, left.watch.notice());
        assertEquals(Notice.REVOKED, right.watch.notice());
        assertThrows(IOException.class, () -> left.store.commitSettlement(staged));
        assertThrows(IOException.class, right::settle);
        assertTrue(distant.settleAndComplete(index));
        assertTrue(other.settleAndComplete(index));
    }

    @Test void unloadingNegativeBoundaryChunkSelectsOnlyDependentWatches() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        var second = transfer(WORLD, 4, 2, 2);
        var other = transfer(OTHER, 0, 3, 3);
        for (var transfer : List.of(first, second, other)) assertTrue(transfer.admit(index));
        index.chunkUnavailable(WORLD, -1, 0);
        assertEquals(Notice.REVOKED, first.watch.notice());
        assertEquals(Notice.NONE, second.watch.notice());
        assertTrue(index.cancel(first.watch));
        index.worldUnavailable(WORLD);
        assertEquals(Notice.REVOKED, second.watch.notice());
        assertTrue(other.settleAndComplete(index));
    }

    @Test void conflictingEpochInstallationPositionOrAdjacentNodeFencesBothSides() throws Exception {
        for (var conflict : List.of(transfer(WORLD, 20, 2, 1), transfer(OTHER, 20, 1, 2),
                transfer(WORLD, 0, 2, 2), transfer(WORLD, 2, 2, 2))) {
            var first = transfer(WORLD, 0, 1, 1);
            assertTrue(first.admit(index));
            assertFalse(conflict.admit(index));
            assertFalse(conflict.watch.revalidate(conflict.epoch(), conflict.pair));
            assertThrows(IOException.class, first::settle);
            assertThrows(IOException.class, conflict::settle);
            assertFalse(index.cancel(conflict.watch));
            assertTrue(index.cancel(first.watch));
        }
    }

    @Test void unloadDuringFirstObservationIsAlreadyRoutedAndFailedAdmissionDoesNotLeak() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        Reader reader = new Reader() {
            public long revision() {
                index.worldUnavailable(WORLD);
                return 7;
            }
            public Probe probe(Position position) { return first.pair.probe(position); }
        };
        assertFalse(index.admit(first.watch, first.epoch(), reader));
        assertEquals(Notice.REVOKED, first.watch.notice());
        assertThrows(IOException.class, first::settle);
        assertTrue(transfer(WORLD, 0, 1, 1).admit(index));
    }

    @Test void staleReceiptAndCancellationCannotDetachASuccessor() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        assertTrue(first.admit(index));
        assertFalse(first.admit(index));
        var paid = first.settle();
        assertFalse(index.cancel(first.watch));
        assertTrue(index.complete(paid, first::epoch, first.pair));
        var next = transfer(WORLD, 0, 1, 1);
        assertEquals(paid.ticket(), next.ticket);
        assertTrue(next.admit(index));
        assertFalse(index.complete(paid, first::epoch, first.pair));
        assertFalse(index.cancel(first.watch));
        index.blockChanged(new Position(WORLD, 1, 64, 0));
        assertThrows(IOException.class, next::settle);
    }

    @Test void failedFinalObservationCannotBeRetriedWithRestoredTiles() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        assertTrue(first.admit(index));
        var paid = first.settle();
        var changed = transfer(OTHER, 4, 2, 2);
        assertFalse(index.complete(paid, first::epoch, changed.pair));
        assertEquals(Notice.PUBLICATION_CLAIMED, first.watch.notice());
        assertFalse(index.complete(paid, first::epoch, first.pair));
        assertFalse(transfer(WORLD, 0, 1, 1).admit(index));
        assertTrue(changed.admit(index));
        assertTrue(changed.settleAndComplete(index));
    }

    @Test void failingEpochLookupCannotReleaseOrRetryAPublishedReceipt() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        assertTrue(first.admit(index));
        var paid = first.settle();
        assertThrows(IllegalStateException.class, () -> index.complete(paid, () -> {
            throw new IllegalStateException("owner unavailable");
        }, first.pair));
        assertEquals(Notice.PUBLICATION_CLAIMED, first.watch.notice());
        assertFalse(index.complete(paid, first::epoch, first.pair));
    }

    @Test void recursiveReleaseAndLastEpochNoticeCannotBypassTheWatch() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        assertTrue(first.admit(index));
        var paid = first.settle();
        int[] calls = {0};
        assertFalse(index.complete(paid, () -> {
            assertFalse(index.complete(paid, first::epoch, first.pair));
            if (++calls[0] == 2) index.inventoryChanged(Position.of(first.pair.load));
            return first.epoch();
        }, first.pair));
        assertEquals(2, calls[0]);
        assertEquals(Notice.PUBLICATION_CLAIMED, first.watch.notice());
        assertFalse(index.complete(paid, first::epoch, first.pair));
    }

    @Test void lateUnloadCannotBeClearedByAReceiptOrReissueEnergy() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        assertTrue(first.admit(index));
        var paid = first.settle();
        index.chunkUnavailable(WORLD, 0, 0);
        assertEquals(Notice.PUBLICATION_CLAIMED, first.watch.notice());
        assertFalse(index.cancel(first.watch));
        assertFalse(index.complete(paid, first::epoch, first.pair));
        assertFalse(transfer(WORLD, 0, 1, 1).admit(index));
        assertEquals(5, first.store.snapshot().nodes().get(first.pair.generator.installation()).stored());
        assertThrows(IOException.class, first::settle);
    }

    @Test void fullIndexRejectsWithoutEvictionAndShutdownRevokesAll() throws Exception {
        var active = new ArrayList<Transfer>();
        for (int i = 0; i < SlimeworksEnergyIndex.MAX_RESERVATIONS; i++) {
            var transfer = transfer(WORLD, i * 4, i, i);
            assertTrue(transfer.admit(index));
            active.add(transfer);
        }
        var excess = transfer(WORLD, 200, 100, 100);
        assertFalse(excess.admit(index));
        assertFalse(excess.watch.revalidate(excess.epoch(), excess.pair));
        assertTrue(active.removeFirst().settleAndComplete(index));
        assertFalse(excess.admit(index));
        assertTrue(transfer(WORLD, 200, 100, 100).admit(index));
        index.close();
        for (var transfer : active) {
            assertEquals(Notice.REVOKED, transfer.watch.notice());
            assertThrows(IOException.class, transfer::settle);
        }
        assertFalse(transfer(WORLD, 400, 200, 200).admit(index));
    }

    @Test void workerCannotMutateOwnerIndex() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        assertTrue(first.admit(index));
        var task = new FutureTask<>(() -> index.cancel(first.watch));
        Thread.startVirtualThread(task);
        var failure = assertThrows(ExecutionException.class, () -> task.get(5, TimeUnit.SECONDS));
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertTrue(first.settleAndComplete(index));
    }
}
