package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyScheduler.Request;
import com.wickidcow.slimeworks.SlimeworksEnergyScheduler.Result;
import com.wickidcow.slimeworks.SlimeworksEnergyScheduler.Status;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergySchedulerTest {
    private static final UUID WORLD = new UUID(1, 1);
    private final SlimeworksEnergyIndex index = new SlimeworksEnergyIndex();
    private final ArrayDeque<Runnable> writes = new ArrayDeque<>();
    private final SlimeworksEnergyScheduler scheduler = new SlimeworksEnergyScheduler(index, writes::add);
    private final List<SlimeworksEnergyStore> stores = new ArrayList<>();
    @TempDir Path directory;

    @AfterEach void close() throws IOException {
        scheduler.close();
        for (var store : stores) store.close();
    }

    private static final class Pair implements SlimeworksEnergyFuel.Reader {
        final Thread owner = Thread.currentThread();
        final Node generator;
        final Node consumer;
        UUID epoch;
        boolean loaded = true;
        int probes;
        int fuelReads;
        Runnable duringProbe = () -> {};

        Pair(int id, int x) {
            epoch = new UUID(2, id);
            generator = new Node(new UUID(3, id), WORLD, x, 64, 0, Kind.GENERATOR, 10, 20, 0, 6, 0, 0);
            consumer = new Node(new UUID(4, id), WORLD, x + 1, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
        }

        SlimeworksEnergyFuel.Input input() {
            return new SlimeworksEnergyFuel.Input(epoch, generator.installation(), 0, 1, 2,
                    "ab".repeat(32), "slimeworks:test_fuel", 5);
        }

        @Override public SlimeworksEnergyFuel.Input fuel(UUID id) {
            assertSame(owner, Thread.currentThread());
            assertEquals(generator.installation(), id);
            fuelReads++;
            return input();
        }

        @Override public long revision() { return 7; }

        @Override public Probe probe(Position position) {
            assertSame(owner, Thread.currentThread());
            probes++;
            duringProbe.run();
            if (!loaded) return Probe.unknown();
            if (Position.of(generator).equals(position)) return Probe.node(generator);
            if (Position.of(consumer).equals(position)) return Probe.node(consumer);
            return Probe.empty();
        }
    }

    private Request request(Pair pair) throws IOException {
        var snapshot = SlimeworksEnergyTopology.discover(Position.of(pair.generator), pair);
        var state = SlimeworksEnergyTickJournal.initialize(pair.epoch, snapshot);
        var store = SlimeworksEnergyStore.create(directory, state);
        stores.add(store);
        pair.probes = 0;
        return new Request(state, pair, () -> pair.epoch, 8, store);
    }

    private static void runWorker(Runnable task) throws Exception {
        var future = new FutureTask<>(task, null);
        Thread.startVirtualThread(future);
        future.get(5, TimeUnit.SECONDS);
    }

    @Test void blockedReadersSpendTurnsAndResubmissionsGoBehindWaitingOwners() throws Exception {
        var pairs = new ArrayList<Pair>();
        var requests = new ArrayList<Request>();
        for (int i = 0; i < SlimeworksEnergyScheduler.MAX_COMPONENTS; i++) {
            var pair = new Pair(i, i * 4);
            var request = request(pair);
            pairs.add(pair);
            requests.add(request);
            pair.loaded = false;
            assertTrue(scheduler.offer(request));
            assertFalse(scheduler.offer(request));
        }
        var overflow = request(new Pair(100, 400));
        assertFalse(scheduler.offer(overflow));
        assertTrue(scheduler.tick(-1).isEmpty());
        assertEquals(0, pairs.stream().mapToInt(p -> p.probes).sum());
        for (int i = 0; i < requests.size(); i += SlimeworksEnergyScheduler.MAX_STARTS) {
            var results = scheduler.tick(100L * i);
            assertEquals(SlimeworksEnergyScheduler.MAX_STARTS, results.size());
            for (int j = 0; j < results.size(); j++) {
                assertEquals(Status.DEFERRED, results.get(j).status());
                assertEquals(requests.get(i + j).epoch(), results.get(j).epoch());
                assertTrue(scheduler.offer(requests.get(i + j)));
            }
            assertTrue(scheduler.tick(100L * i).isEmpty());
            assertTrue(scheduler.tick(100L * i - 1).isEmpty());
        }
        for (var pair : pairs) assertEquals(1, pair.probes);
        assertTrue(writes.isEmpty());
    }

    @Test void independentBudgetsBoundBurstsAndPreserveTheAdmissionTick() throws Exception {
        var requests = new ArrayList<Request>();
        for (int i = 0; i < 8; i++) {
            var request = request(new Pair(i, i * 4));
            requests.add(request);
            assertTrue(scheduler.offer(request));
        }
        assertTrue(scheduler.tick(10).isEmpty());
        assertEquals(4, writes.size());
        assertTrue(scheduler.tick(20).isEmpty());
        assertEquals(8, writes.size());
        // Both waves return at once, in reverse order. A duplicate worker delivery has no effect.
        while (!writes.isEmpty()) {
            var work = writes.removeLast();
            runWorker(work);
            runWorker(work);
        }
        assertTrue(scheduler.tick(21).isEmpty());
        assertEquals(4, writes.size());
        assertTrue(scheduler.tick(21).isEmpty());
        assertEquals(4, writes.size());
        assertTrue(scheduler.tick(22).isEmpty());
        assertEquals(8, writes.size());
        while (!writes.isEmpty()) runWorker(writes.removeFirst());
        var receipts = new ArrayList<Result>();
        for (int tick : List.of(23, 24)) {
            var batch = scheduler.tick(tick);
            assertEquals(SlimeworksEnergyScheduler.MAX_COMPLETIONS, batch.size());
            receipts.addAll(batch);
        }
        assertEquals(8, receipts.stream().map(Result::epoch).distinct().count());
        for (var result : receipts) {
            assertEquals(Status.SETTLED, result.status());
            var request = requests.get((int) result.epoch().getLeastSignificantBits());
            var receipt = result.receipt();
            assertEquals(request.before(), receipt.ticket().before());
            assertEquals(requests.indexOf(request) < 4 ? 10 : 20, receipt.after().lastSettledTick());
            assertEquals(5, receipt.ticket().pending().pending().consumedUnits());
            assertEquals(5, receipt.after().nodes().get(((Pair) request.reader()).generator.installation()).stored());
            request.store().close();
            try (var restored = SlimeworksEnergyStore.reopen(directory, result.epoch(), 2)) {
                assertEquals(receipt.after(), restored.snapshot());
            }
        }
        assertTrue(scheduler.tick(25).isEmpty());
    }

    @Test void delayedWriterDoesNotBlockOthersAndRetiredEpochStaysFenced() throws Exception {
        var slow = new Pair(1, 0);
        var first = request(slow);
        var second = request(new Pair(2, 4));
        assertTrue(scheduler.offer(first));
        assertTrue(scheduler.offer(second));
        scheduler.tick(1);
        var delayed = writes.removeFirst();
        runWorker(writes.removeFirst());
        scheduler.tick(2);
        runWorker(writes.removeFirst());
        assertEquals(Status.SETTLED, scheduler.tick(3).getFirst().status());
        runWorker(delayed);
        slow.epoch = new UUID(5, 1);
        var failed = scheduler.tick(4).getFirst();
        assertEquals(Status.FENCED, failed.status());
        assertNull(failed.receipt());
        assertFalse(scheduler.offer(first));
        assertFalse(scheduler.offer(request(new Pair(3, 0))));
        var moved = new Pair(1, 8);
        moved.epoch = new UUID(5, 2);
        assertFalse(scheduler.offer(request(moved)));
        assertTrue(writes.isEmpty());
        first.store().close();
        try (var restored = SlimeworksEnergyStore.reopen(directory, first.epoch(), 1)) {
            assertEquals(Phase.QUARANTINED, restored.snapshot().phase());
            assertEquals(first.before().nodes(), restored.snapshot().nodes());
        }
    }

    @Test void queuedBoundaryUnloadSurvivesReloadWithoutBlockingUnrelatedWork() throws Exception {
        var pair = new Pair(1, 0);
        var request = request(pair);
        var other = request(new Pair(2, 8));
        assertTrue(scheduler.offer(request));
        assertTrue(scheduler.offer(other));
        // The reader can see the exact same nodes and revision again after reload.
        index.chunkUnavailable(WORLD, -1, 0);
        var results = scheduler.tick(1);
        assertEquals(List.of(new Result(request.epoch(), Status.DEFERRED, null, null)), results);
        assertEquals(0, pair.probes);
        assertEquals(request.before(), request.store().snapshot());
        assertEquals(1, writes.size());
        runWorker(writes.removeFirst());
        assertEquals(Phase.PENDING, other.store().snapshot().phase());
        assertTrue(scheduler.offer(request));
        assertTrue(scheduler.tick(2).isEmpty());
        assertTrue(pair.probes > 0);
        assertEquals(2, writes.size());
    }

    @Test void changedSharedFaceDuringDiscoveryDefersBothQueuedOwners() throws Exception {
        var pair = new Pair(1, 0);
        var neighbor = new Pair(2, 3);
        var first = request(pair);
        var second = request(neighbor);
        assertTrue(scheduler.offer(first));
        assertTrue(scheduler.offer(second));
        pair.duringProbe = () -> index.blockChanged(new Position(WORLD, 2, 64, 0));
        assertEquals(List.of(new Result(first.epoch(), Status.DEFERRED, null, null),
                new Result(second.epoch(), Status.DEFERRED, null, null)), scheduler.tick(1));
        assertEquals(1, pair.probes);
        assertEquals(0, neighbor.probes);
        assertTrue(writes.isEmpty());
        assertEquals(first.before(), first.store().snapshot());
        assertEquals(second.before(), second.store().snapshot());
    }

    @Test void unloadInFinalEpochCallbackCannotSlipBetweenDiscoveryAndDispatch() throws Exception {
        var pair = new Pair(1, 0);
        var request = request(pair);
        assertTrue(scheduler.offer(new Request(request.before(), pair, () -> {
            if (pair.probes > 0) index.worldUnavailable(WORLD);
            return pair.epoch;
        }, 8, request.store())));
        assertEquals(List.of(new Result(pair.epoch, Status.DEFERRED, null, null)), scheduler.tick(1));
        assertTrue(writes.isEmpty());
        assertEquals(request.before(), request.store().snapshot());
        assertTrue(scheduler.offer(request));
        scheduler.tick(2);
        runWorker(writes.removeFirst());
        scheduler.tick(3);
        runWorker(writes.removeFirst());
        assertEquals(Status.SETTLED, scheduler.tick(4).getFirst().status());
        assertEquals(5, request.store().snapshot().nodes().get(pair.generator.installation()).stored());
    }

    @Test void invalidatedBacklogSpendsFifoTurnsWithoutReadingWorldOrWritingDisk() throws Exception {
        var requests = new ArrayList<Request>();
        for (int i = 0; i < SlimeworksEnergyScheduler.MAX_COMPONENTS; i++) {
            var request = request(new Pair(i, i * 4));
            assertTrue(scheduler.offer(request));
            requests.add(request);
        }
        index.worldUnavailable(WORLD);
        for (int i = 0; i < requests.size(); i += SlimeworksEnergyScheduler.MAX_STARTS) {
            var results = scheduler.tick(i + 1);
            assertEquals(SlimeworksEnergyScheduler.MAX_STARTS, results.size());
            for (int j = 0; j < results.size(); j++) {
                var request = requests.get(i + j);
                assertEquals(new Result(request.epoch(), Status.DEFERRED, null, null), results.get(j));
                assertEquals(0, ((Pair) request.reader()).probes);
                assertEquals(request.before(), request.store().snapshot());
                assertTrue(scheduler.offer(request));
            }
        }
        assertTrue(writes.isEmpty());
    }

    @Test void unloadDuringRecheckCannotReenterOrSubmitSettlement() throws Exception {
        var pair = new Pair(1, 0);
        var request = request(pair);
        assertTrue(scheduler.offer(request));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        int before = pair.probes;
        pair.duringProbe = () -> {
            assertTrue(scheduler.tick(500).isEmpty());
            index.chunkUnavailable(WORLD, -1, 0);
        };
        assertEquals(Status.FENCED, scheduler.tick(2).getFirst().status());
        assertEquals(before + 1, pair.probes);
        assertEquals(Phase.PENDING, request.store().snapshot().phase());
        assertTrue(writes.isEmpty());
        var other = request(new Pair(2, 8));
        assertTrue(scheduler.offer(other));
        scheduler.tick(3);
        assertEquals(1, writes.size());
    }

    @Test void lateNoticeKeepsDurableEvidenceWithoutPublishingAnOrdinarySuccess() throws Exception {
        var request = request(new Pair(1, 0));
        assertTrue(scheduler.offer(request));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        scheduler.tick(2);
        runWorker(writes.removeFirst());
        index.worldUnavailable(WORLD);
        var result = scheduler.tick(3).getFirst();
        assertEquals(Status.FENCED, result.status());
        assertEquals(request.store().snapshot(), result.receipt().after());
        assertFalse(scheduler.offer(request));
        assertTrue(scheduler.tick(4).isEmpty());
        assertTrue(writes.isEmpty());
    }

    @Test void inlineAndRejectedWorkersNeverWriteOrReplay() throws Exception {
        var request = request(new Pair(1, 0));
        for (boolean inline : List.of(true, false)) {
            try (var other = new SlimeworksEnergyScheduler(new SlimeworksEnergyIndex(), work -> {
                writes.add(work);
                if (inline) work.run();
                else throw new RejectedExecutionException();
            })) {
                assertTrue(other.offer(request));
                other.tick(1);
                var failed = other.tick(2).getFirst();
                assertEquals(Status.DEFERRED, failed.status());
                if (inline) assertInstanceOf(IllegalStateException.class, failed.failure());
                else assertInstanceOf(RejectedExecutionException.class, failed.failure());
                runWorker(writes.removeFirst());
                assertTrue(other.tick(3).isEmpty());
                assertEquals(request.before(), request.store().snapshot());
            }
        }
    }

    @Test void unloadBeforeWorkerEntryReleasesCapacityAndRequiresFreshDiscovery() throws Exception {
        var pair = new Pair(1, 0);
        var request = request(pair);
        assertTrue(scheduler.offer(request));
        scheduler.tick(1);
        index.chunkUnavailable(WORLD, -1, 0);
        assertFalse(scheduler.offer(request));
        runWorker(writes.removeFirst());
        assertEquals(Status.DEFERRED, scheduler.tick(2).getFirst().status());
        assertEquals(request.before(), request.store().snapshot());
        assertTrue(scheduler.offer(request));
        pair.loaded = false;
        assertEquals(Status.DEFERRED, scheduler.tick(3).getFirst().status());
        assertTrue(writes.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"original", "epoch", "installation", "position", "face"})
    void pendingTransferFencesFuelBeforeAnyLiveRead(String overlap) throws Exception {
        var original = new Pair(1, 0);
        var request = request(original);
        assertTrue(scheduler.offer(request));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        index.chunkUnavailable(WORLD, 0, 0);
        assertEquals(Status.FENCED, scheduler.tick(2).getFirst().status());
        assertEquals(Phase.PENDING, request.store().snapshot().phase());

        // Simulate reload with a stale ready image or a rebuilt component.
        var candidate = switch (overlap) {
            case "original" -> original;
            case "epoch" -> new Pair(2, 8);
            case "installation" -> new Pair(1, 8);
            case "position" -> new Pair(2, 0);
            case "face" -> new Pair(2, 2);
            default -> throw new AssertionError(overlap);
        };
        if (overlap.equals("epoch")) candidate.epoch = original.epoch;
        if (overlap.equals("installation")) candidate.epoch = new UUID(2, 2);
        var state = SlimeworksEnergyTickJournal.initialize(candidate.epoch,
                SlimeworksEnergyTopology.discover(Position.of(candidate.generator), candidate));
        candidate.probes = 0;
        assertTrue(index.prepareFuel(state, UUID.randomUUID(), 3, candidate.input(), candidate).isEmpty());
        assertEquals(0, candidate.fuelReads);
        assertEquals(0, candidate.probes);
        assertFalse(index.watchingFuel());

        // Sharing only an empty boundary with the fenced component is safe.
        var neighbor = new Pair(3, 3);
        var independent = request(neighbor);
        var fuel = index.prepareFuel(independent.before(), UUID.randomUUID(), 3, neighbor.input(), neighbor);
        assertTrue(index.cancelFuel(fuel.orElseThrow()));
        assertTrue(index.observe(request.before()).isEmpty());
    }

    private SlimeworksEnergyIndex recover(Map<UUID, Long> floors) throws Exception {
        var owner = Thread.currentThread();
        var job = new FutureTask<>(() -> {
            var restored = SlimeworksEnergyIndex.recoverQuarantined(directory, floors, owner);
            assertThrows(IllegalStateException.class, restored::requireOwner);
            return restored;
        });
        Thread.startVirtualThread(job);
        try {
            return job.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof IOException io) throw io;
            throw failed;
        }
    }

    @Test void restartBlocksRebuiltOwnersButAllowsASeparatedNeighbor() throws Exception {
        var original = request(new Pair(1, -16));
        assertTrue(scheduler.offer(original));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        scheduler.close();
        original.store().close();
        var image = directory.resolve(original.epoch() + ".swe");
        var pending = Files.readAllBytes(image);
        var floors = Map.of(original.epoch(), 1L);
        assertThrows(IllegalStateException.class, () ->
                SlimeworksEnergyIndex.recoverQuarantined(directory, floors, Thread.currentThread()));
        var restored = recover(floors);
        try (var next = new SlimeworksEnergyScheduler(restored, writes::add)) {
            restored.worldUnavailable(WORLD);
            assertFalse(next.offer(original));
            var moved = new Pair(1, 30);
            moved.epoch = new UUID(2, 4);
            var reusedEpoch = new Pair(5, 60);
            reusedEpoch.epoch = original.epoch();
            for (var pair : List.of(moved, reusedEpoch, new Pair(6, -16), new Pair(7, -18))) {
                var state = SlimeworksEnergyTickJournal.initialize(pair.epoch,
                        SlimeworksEnergyTopology.discover(Position.of(pair.generator), pair));
                pair.probes = 0;
                assertFalse(next.offer(new Request(state, pair, () -> pair.epoch, 8, original.store())));
                assertTrue(restored.prepareFuel(state, UUID.randomUUID(), 2, pair.input(), pair).isEmpty());
                assertEquals(0, pair.fuelReads);
                assertEquals(0, pair.probes);
            }
            assertTrue(restored.schedule(3, SlimeworksEnergyCheckpoint.canonical(original.before(), 3)).isEmpty());
            var neighbor = request(new Pair(8, -13)); // Shares only the empty x=-14 boundary.
            assertTrue(next.offer(neighbor));
            assertTrue(next.tick(4).isEmpty());
            runWorker(writes.removeFirst());
            assertTrue(next.tick(5).isEmpty());
            runWorker(writes.removeFirst());
            assertEquals(Status.SETTLED, next.tick(6).getFirst().status());
            assertArrayEquals(pending, Files.readAllBytes(image));
            assertTrue(writes.isEmpty());
        }
    }

    @Test void restartPreservesFuelHoldEvenAfterPendingEvidenceIsLost() throws Exception {
        var pair = new Pair(1, 0);
        var original = request(pair);
        var submission = index.prepareFuel(original.before(), UUID.randomUUID(), 1, pair.input(), pair).orElseThrow();
        original.store().reserveFuel(submission);
        original.store().close();
        scheduler.close();
        var marker = directory.resolve(original.epoch() + ".lock");
        var staging = directory.resolve(original.epoch() + ".pending");
        var bytes = Files.readAllBytes(marker);
        assertTrue(bytes.length > 0);
        assertArrayEquals(bytes, Files.readAllBytes(staging));
        for (boolean lost : List.of(false, true)) {
            if (lost) Files.delete(staging);
            pair.fuelReads = 0;
            try (var restored = recover(Map.of(original.epoch(), 0L))) {
                assertTrue(restored.prepareFuel(original.before(), UUID.randomUUID(), 2, pair.input(), pair).isEmpty());
                assertEquals(0, pair.fuelReads);
                assertTrue(restored.observe(original.before()).isEmpty());
                assertArrayEquals(bytes, Files.readAllBytes(marker));
                assertEquals(lost, Files.notExists(staging));
            }
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(directory, original.epoch(), 0));
        }
    }

    @Test void incompleteBusyOrDamagedInventoryCannotPublishAPartialIndex() throws Exception {
        var one = request(new Pair(1, 0));
        var two = request(new Pair(2, 4));
        one.store().close();
        var floors = Map.of(one.epoch(), 0L, two.epoch(), 0L);
        assertThrows(IOException.class, () -> recover(floors));
        two.store().close();
        assertThrows(IOException.class, () -> recover(Map.of()));
        assertThrows(IOException.class, () -> recover(Map.of(one.epoch(), -1L, two.epoch(), 0L)));
        assertThrows(IOException.class, () -> recover(Map.of(one.epoch(), 0L)));
        assertThrows(IOException.class, () -> recover(Map.of(one.epoch(), 0L, two.epoch(), 1L)));
        var path = directory.resolve(two.epoch() + ".swe");
        var bytes = Files.readAllBytes(path);
        Files.delete(path);
        assertThrows(IOException.class, () -> recover(floors));
        assertTrue(Files.notExists(path));
        Files.write(path, new byte[]{1, 2});
        assertThrows(IOException.class, () -> recover(floors));
        Files.write(path, bytes);
        var unexpected = directory.resolve("unexpected");
        Files.createDirectory(unexpected);
        assertThrows(IOException.class, () -> recover(floors));
        Files.delete(unexpected);
        try (var restored = recover(floors)) {
            // Even READY can represent a completed write whose owner acknowledgement was lost.
            assertTrue(restored.observe(one.before()).isEmpty());
            assertTrue(restored.observe(two.before()).isEmpty());
        }
        try (var reopened = SlimeworksEnergyStore.reopen(directory, two.epoch(), 0)) {
            assertEquals(two.before(), reopened.snapshot());
        }
    }

    @Test void recoveryRejectsTwoCheckpointsClaimingOneInstallation() throws Exception {
        var first = request(new Pair(1, 0));
        first.store().close();
        var moved = new Pair(1, 48);
        moved.epoch = new UUID(2, 2);
        var second = request(moved);
        second.store().close();
        assertThrows(IOException.class, () -> recover(Map.of(first.epoch(), 0L, second.epoch(), 0L)));
    }

    @Test void recoveredHoldsShareTheNormalWatchCapWithoutEviction() throws Exception {
        var floors = new HashMap<UUID, Long>();
        for (int i = 0; i < SlimeworksEnergyIndex.MAX_RESERVATIONS; i++) {
            var entry = request(new Pair(i, 4 * i));
            entry.store().close();
            floors.put(entry.epoch(), 0L);
        }
        var extra = new Pair(90, 400);
        var state = SlimeworksEnergyTickJournal.initialize(extra.epoch,
                SlimeworksEnergyTopology.discover(Position.of(extra.generator), extra));
        try (var full = recover(floors)) {
            assertTrue(full.observe(state).isEmpty());
        }
        request(extra).store().close();
        floors.put(extra.epoch, 0L);
        assertThrows(IOException.class, () -> recover(floors));
    }

    @Test void shutdownDuringFuelDiscoveryCannotDetachAClearedWatchTwice() throws Exception {
        var pair = new Pair(1, 0);
        var before = request(pair).before();
        pair.duringProbe = scheduler::close;
        assertTrue(index.prepareFuel(before, UUID.randomUUID(), 1, pair.input(), pair).isEmpty());
        assertEquals(1, pair.probes);
        assertEquals(1, pair.fuelReads);
        assertFalse(index.watchingFuel());
        assertTrue(index.observe(before).isEmpty());
        assertEquals(0, scheduler.drain().remaining());
    }

    @Test void rejectedSettlementAfterReservationKeepsOwnershipAndQuarantinesOnRestart() throws Exception {
        var request = request(new Pair(1, 0));
        var shared = new SlimeworksEnergyIndex();
        try (var other = new SlimeworksEnergyScheduler(shared, work -> {
            writes.add(work);
            if (writes.size() == 2) throw new RejectedExecutionException();
        })) {
            assertTrue(other.offer(request));
            other.tick(1);
            runWorker(writes.getFirst());
            assertTrue(other.tick(2).isEmpty());
            var result = other.tick(3).getFirst();
            assertEquals(Status.FENCED, result.status());
            assertInstanceOf(RejectedExecutionException.class, result.failure());
            assertFalse(other.offer(request));
            assertTrue(shared.observe(request.before()).isEmpty());
            runWorker(writes.getLast());
            assertEquals(Phase.PENDING, request.store().snapshot().phase());
        }
        request.store().close();
        try (var restored = SlimeworksEnergyStore.reopen(directory, request.epoch(), 1)) {
            assertEquals(Phase.QUARANTINED, restored.snapshot().phase());
        }
    }

    @Test void failedStoreComparisonCannotReleaseAnUncertainComponent() throws Exception {
        var request = request(new Pair(1, 0));
        var other = request(new Pair(2, 8));
        var stale = new Request(request.before(), request.reader(), request.liveEpoch(), 8, other.store());
        assertTrue(scheduler.offer(stale));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        var result = scheduler.tick(2).getFirst();
        assertEquals(Status.FENCED, result.status());
        assertInstanceOf(IOException.class, result.failure());
        assertEquals(other.before(), other.store().snapshot());
        assertFalse(scheduler.offer(request));
        assertTrue(index.observe(request.before()).isEmpty());
    }

    @Test void shutdownReclaimsDroppedJobsAndBoundsEveryDrainWithoutLiveReads() throws Exception {
        assertThrows(IllegalStateException.class, scheduler::drain);
        var requests = new ArrayList<Request>();
        for (int i = 0; i < SlimeworksEnergyScheduler.MAX_COMPONENTS; i++) {
            var request = request(new Pair(i, 4 * i));
            requests.add(request);
            assertTrue(scheduler.offer(request));
        }
        scheduler.tick(1);
        scheduler.tick(2);
        assertEquals(8, writes.size());
        for (var request : requests) ((Pair) request.reader()).duringProbe = () -> fail("Read after close");
        scheduler.close();
        runWorker(() -> assertThrows(IllegalStateException.class, scheduler::drain));
        var seen = new java.util.HashSet<UUID>();
        for (int remaining = requests.size(); remaining > 0;) {
            scheduler.close();
            var batch = scheduler.drain();
            assertEquals(SlimeworksEnergyScheduler.MAX_COMPLETIONS, batch.results().size());
            for (var result : batch.results()) {
                assertTrue(seen.add(result.epoch()));
                assertEquals(Status.DEFERRED, result.status());
                assertNull(result.receipt());
            }
            remaining -= batch.results().size();
            assertEquals(remaining, batch.remaining());
        }
        // Simulate an executor replaying tasks after reporting that it discarded them.
        while (!writes.isEmpty()) runWorker(writes.removeLast());
        for (var request : requests) {
            assertTrue(seen.contains(request.epoch()));
            assertEquals(request.before(), request.store().snapshot());
        }
        assertTrue(scheduler.drain().results().isEmpty());
    }

    @Test void shutdownDoesNotWaitForClaimedWriterOrDeclareItDrained() throws Exception {
        var request = request(new Pair(1, 0));
        assertTrue(scheduler.offer(request));
        scheduler.tick(1);
        var task = new FutureTask<>(writes.removeFirst(), null);
        synchronized (request.store()) {
            var worker = Thread.startVirtualThread(task);
            long start = System.nanoTime();
            while (worker.getState() != Thread.State.BLOCKED && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5))
                Thread.sleep(1);
            assertEquals(Thread.State.BLOCKED, worker.getState());
            scheduler.close();
            var batch = scheduler.drain();
            assertTrue(batch.results().isEmpty());
            assertEquals(1, batch.remaining());
        }
        task.get(5, TimeUnit.SECONDS);
        var done = scheduler.drain();
        assertEquals(0, done.remaining());
        assertEquals(Status.FENCED, done.results().getFirst().status());
        assertInstanceOf(IOException.class, done.results().getFirst().failure());
        assertEquals(request.before(), request.store().snapshot());
    }

    @Test void closingBeforeSettlementPreservesPendingForRestartEvenIfTaskIsReplayed() throws Exception {
        var first = request(new Pair(1, 0));
        var second = request(new Pair(2, 4));
        assertTrue(scheduler.offer(first));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        assertTrue(scheduler.offer(second));
        scheduler.tick(2);
        var settlement = writes.removeFirst();
        runWorker(writes.removeFirst());
        // One settlement queued, another reservation completed but not yet processed.
        scheduler.close();
        var batch = scheduler.drain();
        assertEquals(0, batch.remaining());
        assertEquals(2, batch.results().size());
        runWorker(settlement);
        for (var result : batch.results()) {
            assertEquals(Status.FENCED, result.status());
            assertNull(result.receipt());
        }
        for (var request : List.of(first, second)) {
            request.store().close();
            try (var reopened = SlimeworksEnergyStore.reopen(directory, request.epoch(), 1)) {
                assertEquals(Phase.QUARANTINED, reopened.snapshot().phase());
                assertEquals(request.before().nodes(), reopened.snapshot().nodes());
            }
        }
        assertTrue(scheduler.drain().results().isEmpty());
    }

    @Test void publishedReceiptSurvivesCloseAndRequiresExactTransferOnDisk() throws Exception {
        var request = request(new Pair(1, 0));
        assertTrue(scheduler.offer(request));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        scheduler.tick(2);
        runWorker(writes.removeFirst());
        scheduler.close();
        var batch = scheduler.drain();
        assertEquals(0, batch.remaining());
        var result = batch.results().getFirst();
        assertEquals(Status.FENCED, result.status());
        var receipt = result.receipt();
        assertEquals(request.store().snapshot(), receipt.after());
        assertEquals(5, receipt.ticket().pending().pending().consumedUnits());
        assertThrows(IOException.class, () ->
                SlimeworksEnergyStore.verifySettlement(directory, result.epoch(), 2, receipt));
        request.store().close();
        SlimeworksEnergyStore.verifySettlement(directory, result.epoch(), 2, receipt);
        assertThrows(IOException.class, () ->
                SlimeworksEnergyStore.verifySettlement(directory, result.epoch(), 3, receipt));
        assertThrows(IOException.class, () ->
                SlimeworksEnergyStore.verifySettlement(directory, UUID.randomUUID(), 2, receipt));
        // A canonical alternative history reaches exactly the same final state.
        var before = request.before();
        var alternative = new SlimeworksEnergyTickJournal.State(result.epoch(), 0, -1, 6,
                Phase.READY, before.nodes(), null);
        var ticket = SlimeworksEnergyCheckpoint.canonical(alternative, 1);
        assertEquals(receipt.after(), SlimeworksEnergyCheckpoint.settled(ticket, 8));
        var image = SlimeworksEnergyCheckpoint.transfer(ticket, 8);
        var file = directory.resolve(result.epoch() + ".swe");
        java.nio.file.Files.write(file, image);
        assertThrows(IOException.class, () ->
                SlimeworksEnergyStore.verifySettlement(directory, result.epoch(), 2, receipt));
        assertArrayEquals(image, java.nio.file.Files.readAllBytes(file));
        assertTrue(scheduler.drain().results().isEmpty());
    }

    @Test void closeInsideRecheckDoesNotLoseOrDoubleReportFrozenWave() throws Exception {
        var pair = new Pair(1, 0);
        var first = request(pair);
        var second = request(new Pair(2, 4));
        assertTrue(scheduler.offer(first));
        assertTrue(scheduler.offer(second));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        runWorker(writes.removeFirst());
        pair.duringProbe = () -> {
            scheduler.close();
            assertThrows(IllegalStateException.class, scheduler::drain);
        };
        assertEquals(List.of(new Result(first.epoch(), Status.FENCED, null, null)), scheduler.tick(2));
        var batch = scheduler.drain();
        assertEquals(List.of(new Result(second.epoch(), Status.FENCED, null, null)), batch.results());
        assertEquals(0, batch.remaining());
        assertTrue(writes.isEmpty());
        assertTrue(scheduler.tick(3).isEmpty());
        assertTrue(scheduler.drain().results().isEmpty());
    }

    @Test void closingFromDiscoveryReturnsCurrentTurnAndDrainsOnlyTheBacklog() throws Exception {
        var pair = new Pair(1, 0);
        var first = request(pair);
        var second = request(new Pair(2, 4));
        assertTrue(scheduler.offer(first));
        assertTrue(scheduler.offer(second));
        pair.duringProbe = scheduler::close;
        assertEquals(List.of(new Result(first.epoch(), Status.DEFERRED, null, null)), scheduler.tick(1));
        assertEquals(1, pair.probes);
        var batch = scheduler.drain();
        assertEquals(List.of(new Result(second.epoch(), Status.DEFERRED, null, null)), batch.results());
        assertEquals(0, batch.remaining());
        assertTrue(writes.isEmpty());
    }

    @Test void executorClosingAndRejectingDuringSubmissionCannotDuplicateAnOutcome() throws Exception {
        var request = request(new Pair(1, 0));
        var reference = new java.util.concurrent.atomic.AtomicReference<SlimeworksEnergyScheduler>();
        try (var other = new SlimeworksEnergyScheduler(new SlimeworksEnergyIndex(), work -> {
            writes.add(work);
            reference.get().close();
            throw new RejectedExecutionException();
        })) {
            reference.set(other);
            assertTrue(other.offer(request));
            assertTrue(other.tick(1).isEmpty());
            var batch = other.drain();
            assertEquals(List.of(new Result(request.epoch(), Status.DEFERRED, null, null)), batch.results());
            assertEquals(0, batch.remaining());
            runWorker(writes.removeFirst());
            assertTrue(other.drain().results().isEmpty());
            assertEquals(request.before(), request.store().snapshot());
        }
    }

    @Test void wrongThreadAndShutdownCannotSubmitOrReviveQueuedWork() throws Exception {
        var request = request(new Pair(1, 0));
        assertTrue(scheduler.offer(request));
        runWorker(() -> {
            assertThrows(IllegalStateException.class, () -> new SlimeworksEnergyScheduler(index, writes::add));
            assertThrows(IllegalStateException.class, () -> scheduler.tick(1));
        });
        scheduler.tick(1);
        scheduler.close();
        runWorker(writes.removeFirst());
        assertEquals(request.before(), request.store().snapshot());
        assertFalse(scheduler.offer(request));
        assertTrue(scheduler.tick(2).isEmpty());
    }
}
