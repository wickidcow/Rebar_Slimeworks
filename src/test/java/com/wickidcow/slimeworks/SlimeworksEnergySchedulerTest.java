package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyScheduler.Request;
import com.wickidcow.slimeworks.SlimeworksEnergyScheduler.Result;
import com.wickidcow.slimeworks.SlimeworksEnergyScheduler.Status;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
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
    @TempDir Path inventories;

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
        long generation = 7;
        Node observedConsumer;
        int probes;
        int fuelReads;
        Runnable duringProbe = () -> {};

        Pair(int id, int x) {
            epoch = new UUID(2, id);
            generator = new Node(new UUID(3, id), WORLD, x, 64, 0, Kind.GENERATOR, 10, 20, 0, 6, 0, 0);
            consumer = new Node(new UUID(4, id), WORLD, x + 1, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
            observedConsumer = consumer;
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

        @Override public long revision() { return generation; }

        @Override public Probe probe(Position position) {
            assertSame(owner, Thread.currentThread());
            probes++;
            duringProbe.run();
            if (!loaded) return Probe.unknown();
            if (Position.of(generator).equals(position)) return Probe.node(generator);
            if (Position.of(consumer).equals(position)) return Probe.node(observedConsumer);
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
        for (var request : requests) ((Pair) request.reader()).probes = 0;
        for (int tick : List.of(23, 24)) {
            var batch = scheduler.tick(tick);
            // A two-node pair has ten distinct empty faces. Only this wave may read them.
            for (var request : requests) {
                var pair = (Pair) request.reader();
                boolean returned = batch.stream().anyMatch(r -> r.epoch().equals(pair.epoch));
                assertEquals(returned ? 12 : 0, pair.probes);
                pair.probes = 0;
            }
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

    @ParameterizedTest
    @ValueSource(strings = {"unavailable", "new generation", "replacement", "changed during read",
            "retired during read", "notice during read", "reader failure"})
    void lateOwnerChangeKeepsPublishedReceiptAndFencesTheFootprint(String change) throws Exception {
        var pair = new Pair(1, 0);
        var request = request(pair);
        assertTrue(scheduler.offer(request));
        scheduler.tick(1);
        runWorker(writes.removeFirst());
        scheduler.tick(2);
        runWorker(writes.removeFirst());
        var published = request.store().snapshot();
        int before = pair.probes;
        switch (change) {
            case "unavailable" -> pair.loaded = false;
            case "new generation" -> pair.generation++;
            case "replacement" -> pair.observedConsumer = new Pair(2, 0).consumer;
            case "changed during read" -> pair.duringProbe = () -> pair.generation++;
            case "retired during read" -> pair.duringProbe = () -> pair.epoch = new UUID(5, 1);
            case "notice during read" -> pair.duringProbe = () -> index.chunkUnavailable(WORLD, -1, 0);
            case "reader failure" -> pair.duringProbe = () -> { throw new IllegalStateException("denied"); };
            default -> fail(change);
        }
        var result = scheduler.tick(3).getFirst();
        assertEquals(Status.FENCED, result.status());
        assertEquals(published, result.receipt().after());
        assertEquals(5, published.nodes().get(pair.generator.installation()).stored());
        assertTrue(pair.probes - before <= SlimeworksEnergyTopology.MAX_PROBES);
        if (change.equals("notice during read")) assertEquals(before + 1, pair.probes);
        assertFalse(scheduler.offer(request));
        var neighbor = new Pair(3, 2);
        var adjacent = request(neighbor);
        assertTrue(index.prepareFuel(adjacent.before(), UUID.randomUUID(), 4, neighbor.input(), neighbor).isEmpty());
        assertEquals(0, neighbor.probes);
        assertTrue(writes.isEmpty());
        assertTrue(scheduler.tick(4).isEmpty());
        request.store().close();
        SlimeworksEnergyStore.verifySettlement(directory, result.epoch(), 2, result.receipt());
    }

    @Test void closeInsideReceiptReadRetainsBothPublishedResultsExactlyOnce() throws Exception {
        var pair = new Pair(1, 0);
        var first = request(pair);
        var second = request(new Pair(2, 4));
        assertTrue(scheduler.offer(first));
        assertTrue(scheduler.offer(second));
        scheduler.tick(1);
        while (!writes.isEmpty()) runWorker(writes.removeFirst());
        scheduler.tick(2);
        while (!writes.isEmpty()) runWorker(writes.removeFirst());
        int before = pair.probes;
        pair.duringProbe = scheduler::close;
        var results = new ArrayList<>(scheduler.tick(3));
        assertEquals(before + 1, pair.probes);
        assertEquals(1, results.size());
        var drain = scheduler.drain();
        assertEquals(0, drain.remaining());
        results.addAll(drain.results());
        assertEquals(List.of(first.epoch(), second.epoch()), results.stream().map(Result::epoch).toList());
        for (var result : results) {
            assertEquals(Status.FENCED, result.status());
            assertEquals(result.epoch(), result.receipt().after().componentEpoch());
        }
        assertTrue(scheduler.drain().results().isEmpty());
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

    private SlimeworksEnergyRoster roster(State... owners) throws IOException {
        return SlimeworksEnergyRoster.create(inventories.resolve(UUID.randomUUID() + ".swr"), List.of(owners));
    }

    private SlimeworksEnergyIndex recover(SlimeworksEnergyRoster pin) throws Exception {
        var owner = Thread.currentThread();
        return onWorker(() -> {
            var restored = SlimeworksEnergyIndex.recoverQuarantined(directory, pin, owner);
            assertThrows(IllegalStateException.class, restored::requireOwner);
            return restored;
        });
    }

    private static <T> T onWorker(Callable<T> action) throws Exception {
        var job = new FutureTask<>(action);
        Thread.startVirtualThread(job);
        try {
            return job.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof IOException io) throw io;
            throw failed;
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"balance", "topology", "pendingTick", "settledTick"})
    void aValidCheckpointCannotSubstituteAnotherStateAtThePinnedRevision(String difference) throws Exception {
        var pair = new Pair(1, 0);
        var original = request(pair);
        var before = original.before();
        original.store().close();
        var expected = before;
        byte[] substitute;
        if (difference.equals("balance") || difference.equals("topology")) {
            var g = pair.generator;
            var changed = new Node(g.installation(), g.world(), g.x(), g.y(), g.z(), g.kind(),
                    difference.equals("balance") ? 20 : g.stored(), g.capacity(), g.maxInput(), g.maxOutput(), 0, 0);
            var nodes = Map.of(g.installation(), changed, pair.consumer.installation(), pair.consumer);
            substitute = SlimeworksEnergyCheckpoint.initial(new State(pair.epoch, 0, -1,
                    difference.equals("topology") ? 8 : 7, Phase.READY, nodes, null));
        } else {
            var ticket = SlimeworksEnergyCheckpoint.canonical(before, 1);
            boolean pending = difference.equals("pendingTick");
            expected = pending ? ticket.pending() : SlimeworksEnergyCheckpoint.settled(ticket, 8);
            substitute = SlimeworksEnergyCheckpoint.transfer(
                    SlimeworksEnergyCheckpoint.canonical(before, 2), pending ? -1 : 8);
        }
        var pin = roster(expected);
        var path = directory.resolve(pair.epoch + ".swe");
        Files.write(path, substitute);
        try (var reopened = SlimeworksEnergyStore.reopen(directory, pair.epoch, expected.storeRevision())) {
            assertEquals(expected.storeRevision(), reopened.snapshot().storeRevision());
            assertNotEquals(SlimeworksEnergyTickJournal.onRestart(expected), reopened.snapshot());
        }
        assertThrows(IOException.class, () -> recover(pin));
        assertArrayEquals(substitute, Files.readAllBytes(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"reservation", "settlement", "differentTick"})
    void aNewerTransferMustMatchItsPinnedPredecessor(String scenario) throws Exception {
        var pair = new Pair(1, 0);
        var original = request(pair);
        original.store().close();
        var before = original.before();
        var ticket = SlimeworksEnergyCheckpoint.canonical(before, 1);
        boolean pinnedPending = scenario.equals("differentTick");
        var pin = roster(pinnedPending ? ticket.pending() : before);
        var g = pair.generator;
        var inflated = new Node(g.installation(), g.world(), g.x(), g.y(), g.z(), g.kind(),
                20, g.capacity(), g.maxInput(), g.maxOutput(), 0, 0);
        var fork = new State(pair.epoch, 0, -1, before.topologyRevision(), Phase.READY,
                Map.of(g.installation(), inflated, pair.consumer.installation(), pair.consumer), null);
        var alternate = pinnedPending ? SlimeworksEnergyCheckpoint.canonical(before, 2)
                : SlimeworksEnergyCheckpoint.canonical(fork, 1);
        long revision = scenario.equals("reservation") ? -1 : 8;
        var bytes = SlimeworksEnergyCheckpoint.transfer(alternate, revision);
        var file = Files.write(directory.resolve(pair.epoch + ".swe"), bytes);
        // Valid in isolation, with the same installation identities and a higher revision.
        var entry = pin.read().getFirst();
        var current = SlimeworksEnergyCheckpoint.restore(bytes, pair.epoch);
        assertTrue(current.storeRevision() > entry.floor());
        entry.verify(current);
        assertThrows(IOException.class, () -> recover(pin));
        assertArrayEquals(bytes, Files.readAllBytes(file));

        Files.write(file, SlimeworksEnergyCheckpoint.transfer(ticket, revision));
        try (var restored = recover(pin)) {
            assertTrue(restored.observe(before).isEmpty());
        }
    }

    private byte[] twoTurns(State before, long firstTick) throws IOException {
        var first = SlimeworksEnergyCheckpoint.canonical(before, firstTick);
        var second = SlimeworksEnergyCheckpoint.canonical(SlimeworksEnergyCheckpoint.settled(first, 8), 3);
        return SlimeworksEnergyCheckpoint.transfer(second, 9,
                SlimeworksEnergyCheckpoint.extend(List.of(), first, 8));
    }

    @Test void pinAdvanceCannotBlessAConflictingHistoryWithTheSameFinalState() throws Exception {
        var original = request(new Pair(1, 0));
        original.store().close();
        var before = original.before();
        var pending = SlimeworksEnergyCheckpoint.canonical(before, 1).pending();
        var pins = new SlimeworksEnergyPins(inventories.resolve("authority"), Thread.currentThread());
        var first = onWorker(() -> pins.provision(List.of(pending)));
        var good = twoTurns(before, 1);
        var fork = twoTurns(before, 2);
        var latest = SlimeworksEnergyCheckpoint.restore(good, original.epoch());
        assertEquals(latest, SlimeworksEnergyCheckpoint.restore(fork, original.epoch()));
        var file = Files.write(directory.resolve(original.epoch() + ".swe"), fork);
        assertThrows(IOException.class, () -> onWorker(() -> pins.recover(directory)));
        assertThrows(IOException.class, () -> onWorker(() -> pins.advance(first, directory, List.of(latest))));
        assertEquals(first, onWorker(pins::current));
        assertArrayEquals(fork, Files.readAllBytes(file));

        // The final transfer alone reaches the same balance but drops the pinned tick.
        var initial = SlimeworksEnergyCheckpoint.canonical(before, 1);
        var last = SlimeworksEnergyCheckpoint.canonical(SlimeworksEnergyCheckpoint.settled(initial, 8), 3);
        Files.write(file, SlimeworksEnergyCheckpoint.transfer(last, 9));
        assertThrows(IOException.class, () -> onWorker(() -> pins.advance(first, directory, List.of(latest))));
        assertEquals(first, onWorker(pins::current));

        Files.write(file, good);
        var advanced = onWorker(() -> pins.advance(first, directory, List.of(latest)));
        assertEquals(4, advanced.read().getFirst().floor());
        try (var restored = onWorker(() -> pins.recover(directory))) {
            assertTrue(restored.observe(latest).isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"busy", "pending", "witness", "unknown", "mismatch", "missing"})
    void oneUnverifiedOwnerBlocksTheWholePinAdvance(String fault) throws Exception {
        var a = request(new Pair(1, 0));
        var b = request(new Pair(2, 16));
        var pins = new SlimeworksEnergyPins(inventories.resolve("authority"), Thread.currentThread());
        var first = onWorker(() -> pins.provision(List.of(a.before(), b.before())));
        var next = SlimeworksEnergyCheckpoint.canonical(a.before(), 1);
        a.store().reserve(next);
        a.store().close();
        if (!fault.equals("busy")) b.store().close();
        var file = directory.resolve(b.epoch() + ".swe");
        switch (fault) {
            case "busy" -> { }
            case "pending" -> Files.createFile(directory.resolve(b.epoch() + ".pending"));
            case "witness" -> Files.write(directory.resolve(b.epoch() + ".lock"), new byte[]{1});
            case "unknown" -> Files.createFile(directory.resolve("unexpected"));
            case "mismatch" -> Files.write(file, twoTurns(b.before(), 1));
            case "missing" -> Files.delete(file);
            default -> fail(fault);
        }
        var proposal = List.of(b.before(), next.pending());
        assertThrows(IOException.class, () -> onWorker(() -> pins.advance(first, directory, proposal)));
        assertEquals(first, onWorker(pins::current));
        assertFalse(Files.exists(pins.directory().resolve("next.pin")));
        assertFalse(Files.exists(pins.directory().resolve("next.swr")));
        // A refusal on the second epoch must leave the first lock reusable.
        try (var reopened = SlimeworksEnergyStore.reopen(directory, a.epoch(), 1)) {
            assertEquals(Phase.QUARANTINED, reopened.snapshot().phase());
        }
    }

    @Test void publicationHoldsEveryCheckpointLockAndReleasesThemOnFailure() throws Exception {
        var a = closedOwner(1, 0);
        var b = closedOwner(2, 16);
        var pin = roster(a, b);
        writeReservation(a);
        var next = SlimeworksEnergyCheckpoint.canonical(a, 1).pending();
        var failure = new IOException("publication interrupted");
        assertSame(failure, assertThrows(IOException.class, () -> onWorker(() ->
                SlimeworksEnergyStore.advancePinnedOwners(directory, pin, List.of(next, b), () -> {
                    for (var state : List.of(a, b))
                        assertThrows(IOException.class, () ->
                                SlimeworksEnergyStore.reopen(directory, state.componentEpoch(), 0));
                    throw failure;
                }))));
        try (var restored = recover(pin)) {
            assertTrue(restored.observe(a).isEmpty());
            assertTrue(restored.observe(b).isEmpty());
        }
    }

    private State closedOwner(int id, int x) throws IOException {
        var original = request(new Pair(id, x));
        original.store().close();
        return original.before();
    }

    private void writeReservation(State before) throws IOException {
        var ticket = SlimeworksEnergyCheckpoint.canonical(before, 1);
        Files.write(directory.resolve(before.componentEpoch() + ".swe"),
                SlimeworksEnergyCheckpoint.transfer(ticket, -1));
    }

    @Test void advancingAnotherOwnerCannotReplaceAnUnchangedPendingTransfer() throws Exception {
        var a = closedOwner(1, 0);
        var b = closedOwner(2, 16);
        var pending = SlimeworksEnergyCheckpoint.canonical(a, 1).pending();
        var alternate = SlimeworksEnergyCheckpoint.canonical(a, 2).pending();
        var next = SlimeworksEnergyCheckpoint.canonical(b, 1).pending();
        var pins = new SlimeworksEnergyPins(inventories.resolve("authority"), Thread.currentThread());
        writeReservation(a);
        writeReservation(b);
        var first = onWorker(() -> pins.provision(List.of(pending, b)));
        assertThrows(IOException.class, () -> onWorker(() -> pins.advance(first, directory, List.of(alternate, next))));
        assertEquals(first, onWorker(pins::current));
        var restarted = SlimeworksEnergyTickJournal.onRestart(pending);
        assertNotEquals(first, onWorker(() -> pins.advance(first, directory, List.of(restarted, next))));
    }

    @Test void inconsistentIntentCannotBePinnedAsAnExactBalance() throws Exception {
        var pending = SlimeworksEnergyCheckpoint.canonical(request(new Pair(1, 0)).before(), 1).pending();
        var intent = pending.pending();
        var wrong = new SlimeworksEnergyTickJournal.Intent(intent.tick(), intent.storeRevision(),
                intent.topologyRevision(), intent.after(), intent.after(), intent.movements(),
                intent.consumers(), intent.consumedUnits());
        var invalid = new State(pending.componentEpoch(), pending.storeRevision(), pending.lastSettledTick(),
                pending.topologyRevision(), pending.phase(), pending.nodes(), wrong);
        var path = inventories.resolve("invalid.swr");
        assertThrows(IOException.class, () -> SlimeworksEnergyRoster.create(path, List.of(invalid)));
        assertFalse(Files.exists(path));
    }

    @Test void versionOnePinRemainsReadableUntilAnExplicitAdvance() throws Exception {
        var original = request(new Pair(1, 0));
        original.store().close();
        var root = Files.createDirectory(inventories.resolve("authority"));
        Files.createFile(root.resolve("owners.lock"));
        // One-owner roster produced by 84aea4ca for the original Pair(1, 0).
        var image = HexFormat.of().parseHex(
                "5357520100000001000000000000000200000000000000010000000000000000" +
                "947391b946079e503189008fc2d9f6f47bb7e40373b3049eaebd37614ec328cb");
        var digest = HexFormat.of().parseHex("23a59bc66d3f138662e655bef38eddb4e4d4b303e0283d04cedb583827f99d3e");
        var file = Files.write(root.resolve("owners.swr"), image);
        var pin = Files.write(root.resolve("active.pin"), digest);
        var pins = new SlimeworksEnergyPins(root, Thread.currentThread());
        var legacy = onWorker(pins::current);
        try (var restored = onWorker(() -> pins.recover(directory))) {
            assertTrue(restored.observe(original.before()).isEmpty());
        }
        assertArrayEquals(image, Files.readAllBytes(file));
        assertArrayEquals(digest, Files.readAllBytes(pin));
        var ticket = SlimeworksEnergyCheckpoint.canonical(original.before(), 1);
        Files.write(directory.resolve(original.epoch() + ".swe"), SlimeworksEnergyCheckpoint.transfer(ticket, -1));
        var advanced = onWorker(() -> pins.advance(legacy, directory, List.of(ticket.pending())));
        assertEquals(0x53575202, ByteBuffer.wrap(Files.readAllBytes(file)).getInt());
        assertEquals(advanced, onWorker(pins::current));
        try (var restored = onWorker(() -> pins.recover(directory))) {
            assertTrue(restored.observe(original.before()).isEmpty());
        }
    }

    @Test void persistedPinSurvivesReopenAndRejectsCheckpointRollback() throws Exception {
        var pair = new Pair(1, 0);
        var original = request(pair);
        var before = original.before();
        var root = inventories.resolve("authority");
        var pins = new SlimeworksEnergyPins(root, Thread.currentThread());
        assertThrows(IllegalStateException.class, () -> pins.provision(List.of(before)));
        assertFalse(Files.exists(root));
        assertThrows(IOException.class, () -> onWorker(pins::current));
        var first = onWorker(() -> pins.provision(List.of(before)));
        assertThrows(IOException.class, () -> onWorker(() -> pins.provision(List.of(before))));
        var ticket = SlimeworksEnergyCheckpoint.canonical(before, 1);
        assertTrue(original.store().reserve(ticket).revalidate(original.epoch(), pair));
        var settled = original.store().settle(ticket, 8).after();
        original.store().close();
        var latest = onWorker(() -> pins.advance(first, directory, List.of(settled)));
        assertNotEquals(first, latest);
        var restarted = new SlimeworksEnergyPins(root, Thread.currentThread());
        assertEquals(latest, onWorker(restarted::current));
        assertThrows(IllegalStateException.class, () -> restarted.recover(directory));
        try (var restored = onWorker(() -> restarted.recover(directory))) {
            assertTrue(restored.observe(settled).isEmpty());
        }
        Files.write(directory.resolve(original.epoch() + ".swe"), SlimeworksEnergyCheckpoint.initial(before));
        assertThrows(IOException.class, () -> onWorker(() -> restarted.recover(directory)));
        assertEquals(latest, onWorker(restarted::current));
    }

    private static SlimeworksEnergyRoster stageAdvance(Path root, List<State> proposal, boolean moved)
            throws IOException {
        var staged = SlimeworksEnergyRoster.create(root.resolve("next.swr"), proposal);
        Files.write(root.resolve("next.pin"), HexFormat.of().parseHex(staged.sha256()));
        var installed = root.resolve("owners.swr");
        if (moved) Files.move(staged.file(), installed, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        return new SlimeworksEnergyRoster(installed, staged.sha256());
    }

    private static Map<String, String> images(Path root) throws IOException {
        var files = new java.util.TreeMap<String, String>();
        try (var stream = Files.newDirectoryStream(root)) {
            for (var file : stream)
                files.put(file.getFileName().toString(), HexFormat.of().formatHex(Files.readAllBytes(file)));
        }
        return files;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void oneWorkerFinishesAnInterruptedAdvanceAndAllOwnersStayHeld(boolean moved) throws Exception {
        var owners = new ArrayList<State>();
        for (int i = 1; i <= SlimeworksEnergyIndex.MAX_RESERVATIONS; i++)
            owners.add(closedOwner(i, 16 * i));
        var root = inventories.resolve("authority");
        var pins = new SlimeworksEnergyPins(root, Thread.currentThread());
        var first = onWorker(() -> pins.provision(owners));
        var backup = Files.readAllBytes(first.file());
        var proposal = new ArrayList<>(owners);
        var a = owners.getFirst();
        writeReservation(a);
        proposal.set(0, SlimeworksEnergyCheckpoint.canonical(a, 1).pending());
        var target = stageAdvance(root, proposal, moved);
        var original = images(directory);
        assertThrows(IOException.class, () -> onWorker(() -> pins.recover(directory)));
        assertThrows(IllegalStateException.class, () ->
                pins.finishInterruptedAdvance(first, directory, proposal, backup));
        var start = new CyclicBarrier(2);
        Callable<Boolean> finish = () -> {
            start.await(5, TimeUnit.SECONDS);
            try {
                assertEquals(target, pins.finishInterruptedAdvance(first, directory, proposal.reversed(), backup));
                return true;
            } catch (IOException refused) {
                return false;
            }
        };
        var one = new FutureTask<>(finish);
        var two = new FutureTask<>(finish);
        Thread.startVirtualThread(one);
        Thread.startVirtualThread(two);
        assertNotEquals(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
        assertEquals(target, onWorker(pins::current));
        assertThrows(IOException.class, () -> onWorker(() ->
                pins.finishInterruptedAdvance(first, directory, proposal, backup)));
        try (var restored = onWorker(() -> pins.recover(directory))) {
            for (var state : proposal) assertTrue(restored.observe(state).isEmpty());
        }
        assertEquals(original, images(directory));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completionMustCheckTheOldPinnedTransferEvenWithIdenticalFinalBalances(boolean moved) throws Exception {
        var before = closedOwner(1, 0);
        var pending = SlimeworksEnergyCheckpoint.canonical(before, 1).pending();
        var pins = new SlimeworksEnergyPins(inventories.resolve("authority"), Thread.currentThread());
        var first = onWorker(() -> pins.provision(List.of(pending)));
        var backup = Files.readAllBytes(first.file());
        var good = twoTurns(before, 1);
        var fork = twoTurns(before, 2);
        var latest = SlimeworksEnergyCheckpoint.restore(good, before.componentEpoch());
        assertEquals(latest, SlimeworksEnergyCheckpoint.restore(fork, before.componentEpoch()));
        var file = Files.write(directory.resolve(before.componentEpoch() + ".swe"), fork);
        var proposal = List.of(latest);
        var target = stageAdvance(pins.directory(), proposal, moved);
        var authority = images(pins.directory());
        assertThrows(IOException.class, () -> onWorker(() ->
                pins.finishInterruptedAdvance(first, directory, proposal, backup)));
        assertEquals(authority, images(pins.directory()));
        assertArrayEquals(fork, Files.readAllBytes(file));
        Files.write(file, good);
        assertEquals(target, onWorker(() -> pins.finishInterruptedAdvance(first, directory, proposal, backup)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"backup", "oversize", "missing", "partialPin", "wrongPin", "oldRoster",
            "damagedStage", "unrelatedStage", "unchanged", "ownerMissing", "busy", "pending", "witness",
            "checkpoint", "unchangedOwner", "stale"})
    void refusedAdvanceCompletionPreservesBothDirectories(String fault) throws Exception {
        var a = closedOwner(1, 0);
        var b = request(new Pair(2, 16));
        if (!fault.equals("busy")) b.store().close();
        var root = inventories.resolve("authority");
        var pins = new SlimeworksEnergyPins(root, Thread.currentThread());
        var first = onWorker(() -> pins.provision(List.of(a, b.before())));
        var backup = Files.readAllBytes(first.file());
        var next = SlimeworksEnergyCheckpoint.canonical(a, 1).pending();
        if (!fault.equals("unchanged") && !fault.equals("checkpoint")) writeReservation(a);
        var proposal = List.of(fault.equals("unchanged") ? a : next, b.before());
        var staged = fault.equals("unrelatedStage")
                ? List.of(SlimeworksEnergyCheckpoint.canonical(a, 2).pending(), b.before()) : proposal;
        var target = stageAdvance(root, staged, false);
        switch (fault) {
            case "backup" -> backup[9] ^= 1;
            case "partialPin" -> Files.write(root.resolve("next.pin"), new byte[13]);
            case "wrongPin" -> Files.write(root.resolve("next.pin"), new byte[32]);
            case "oldRoster" -> Files.write(first.file(), new byte[8]);
            case "damagedStage" -> Files.write(root.resolve("next.swr"), new byte[8]);
            case "pending" -> Files.createFile(directory.resolve(b.epoch() + ".pending"));
            case "witness" -> Files.write(directory.resolve(b.epoch() + ".lock"), new byte[]{1});
            case "unchangedOwner" -> writeReservation(b.before());
            case "oversize", "missing", "unrelatedStage", "unchanged", "ownerMissing",
                    "busy", "checkpoint", "stale" -> { }
            default -> fail(fault);
        }
        byte[] proof = switch (fault) {
            case "missing" -> null;
            case "oversize" -> new byte[5417];
            default -> backup;
        };
        var authority = images(root);
        var checkpoints = images(directory);
        assertThrows(IOException.class, () -> onWorker(() -> pins.finishInterruptedAdvance(
                fault.equals("stale") ? target : first, directory,
                fault.equals("ownerMissing") ? List.of(next) : proposal, proof)));
        assertEquals(authority, images(root));
        assertEquals(checkpoints, images(directory));
    }

    @Test void activePinRequiresEveryOwnerAndMonotoneFloorsBeforeStaging() throws Exception {
        var a = closedOwner(1, 0);
        var b = closedOwner(2, 16);
        var nextA = SlimeworksEnergyCheckpoint.canonical(a, 1).pending();
        var nextB = SlimeworksEnergyCheckpoint.canonical(b, 1).pending();
        var moved = new Pair(2, 32);
        var replacement = SlimeworksEnergyTickJournal.initialize(b.componentEpoch(),
                SlimeworksEnergyTopology.discover(Position.of(moved.generator), moved));
        var pins = new SlimeworksEnergyPins(inventories.resolve("authority"), Thread.currentThread());
        var first = onWorker(() -> pins.provision(List.of(b, a)));
        writeReservation(a);
        var active = onWorker(() -> pins.advance(first, directory, List.of(b, nextA)));
        writeReservation(b);
        assertThrows(IOException.class, () -> onWorker(() -> pins.advance(first, directory, List.of(nextA, nextB))));
        for (var rejected : List.of(List.of(nextB), List.of(nextA, b), List.of(a, nextB),
                List.of(nextA, nextA), List.of(nextA, SlimeworksEnergyCheckpoint.canonical(replacement, 1).pending()))) {
            assertThrows(IOException.class, () -> onWorker(() -> pins.advance(active, directory, rejected)));
            assertEquals(active, onWorker(pins::current));
        }
        assertNotEquals(active, onWorker(() -> pins.advance(active, directory, List.of(nextA, nextB))));
    }

    @Test void onlyOneCompetingPinWriterCanCommit() throws Exception {
        var before = closedOwner(1, 0);
        var next = SlimeworksEnergyCheckpoint.canonical(before, 1).pending();
        var pins = new SlimeworksEnergyPins(inventories.resolve("authority"), Thread.currentThread());
        var first = onWorker(() -> pins.provision(List.of(before)));
        writeReservation(before);
        var start = new CyclicBarrier(2);
        Callable<Boolean> writer = () -> {
            start.await(5, TimeUnit.SECONDS);
            try {
                pins.advance(first, directory, List.of(next));
                return true;
            } catch (IOException refused) {
                return false;
            }
        };
        var one = new FutureTask<>(writer);
        var two = new FutureTask<>(writer);
        Thread.startVirtualThread(one);
        Thread.startVirtualThread(two);
        assertNotEquals(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
        assertEquals(next.storeRevision(), onWorker(pins::current).read().getFirst().floor());
    }

    @ParameterizedTest
    @ValueSource(strings = {"next.swr", "next.pin", "betweenMoves", "missing", "short", "long",
            "symlink", "noLock", "damaged", "oldPin"})
    void uncertainPinNeverFallsBackOrReprovisions(String fault) throws Exception {
        var original = request(new Pair(1, 0));
        original.store().close();
        var before = original.before();
        var next = SlimeworksEnergyCheckpoint.canonical(before, 1).pending();
        var root = inventories.resolve("authority");
        var pins = new SlimeworksEnergyPins(root, Thread.currentThread());
        var first = onWorker(() -> pins.provision(List.of(before)));
        var active = root.resolve("active.pin");
        var bytes = Files.readAllBytes(active);
        switch (fault) {
            case "next.swr", "next.pin" -> Files.createFile(root.resolve(fault));
            case "betweenMoves" -> {
                var staged = roster(next);
                Files.write(root.resolve("next.pin"), HexFormat.of().parseHex(staged.sha256()));
                Files.write(first.file(), Files.readAllBytes(staged.file()));
            }
            case "missing" -> Files.delete(active);
            case "short" -> Files.write(active, Arrays.copyOf(bytes, 31));
            case "long" -> Files.write(active, Arrays.copyOf(bytes, 33));
            case "symlink" -> Files.createSymbolicLink(active, Files.move(active, root.resolve("saved")));
            case "noLock" -> Files.delete(root.resolve("owners.lock"));
            case "damaged" -> Files.write(active, new byte[32]);
            case "oldPin" -> {
                writeReservation(before);
                onWorker(() -> pins.advance(first, directory, List.of(next)));
                Files.write(active, bytes);
            }
            default -> fail(fault);
        }
        assertThrows(IOException.class, () -> onWorker(pins::current));
        assertThrows(IOException.class, () -> onWorker(() -> pins.recover(directory)));
        assertThrows(IOException.class, () -> onWorker(() -> pins.advance(first, directory, List.of(next))));
        assertThrows(IOException.class, () -> onWorker(() -> pins.provision(List.of(before))));
        if (fault.startsWith("next.")) assertEquals(0, Files.size(root.resolve(fault)));
    }

    @Test void provisionedOwnersSurviveSettlementButRejectAnOlderGeneration() throws Exception {
        var pair = new Pair(1, 0);
        var original = request(pair);
        var before = original.before();
        var pin = roster(before);
        byte[] first = Files.readAllBytes(pin.file());
        assertThrows(IOException.class, () -> SlimeworksEnergyRoster.create(pin.file(), List.of(before)));
        assertArrayEquals(first, Files.readAllBytes(pin.file()));
        var ticket = SlimeworksEnergyCheckpoint.canonical(before, 1);
        assertTrue(original.store().reserve(ticket).revalidate(original.epoch(), pair));
        var settled = original.store().settle(ticket, 8).after();
        original.store().close();
        assertNotEquals(before.nodes(), settled.nodes());
        var latest = roster(settled);
        assertNotEquals(pin.sha256(), latest.sha256());
        try (var restored = recover(new SlimeworksEnergyRoster(pin.file(), pin.sha256()))) {
            assertTrue(restored.observe(settled).isEmpty());
        }
        // A complete older roster must not substitute for the externally pinned generation.
        Files.write(latest.file(), first);
        assertThrows(IOException.class, () -> recover(latest));
        Files.write(directory.resolve(original.epoch() + ".swe"), SlimeworksEnergyCheckpoint.initial(before));
        assertThrows(IOException.class, () -> recover(roster(settled)));
    }

    @Test void missingOrDamagedRosterCannotSilentlyDropAnOwner() throws Exception {
        var first = request(new Pair(1, 0));
        var second = request(new Pair(2, 16));
        first.store().close();
        second.store().close();
        var pin = roster(second.before(), first.before());
        assertEquals(pin.sha256(), roster(first.before(), second.before()).sha256());
        var path = pin.file();
        var image = Files.readAllBytes(path);
        for (var damaged : List.of(new byte[0], Arrays.copyOf(image, image.length - 1),
                Arrays.copyOf(image, image.length + 1), new byte[8192])) {
            Files.write(path, damaged);
            assertThrows(IOException.class, () -> recover(pin));
            assertArrayEquals(damaged, Files.readAllBytes(path));
        }
        Files.delete(path);
        assertThrows(IOException.class, () -> recover(pin));
        assertTrue(Files.notExists(path));
        Files.write(path, image);
        Files.delete(directory.resolve(second.epoch() + ".swe"));
        Files.delete(directory.resolve(second.epoch() + ".lock"));
        assertThrows(IOException.class, () -> recover(pin));
    }

    @Test void matchingDigestCannotExcuseMalformedRosterRows() throws Exception {
        var one = request(new Pair(1, 0));
        var two = request(new Pair(2, 4));
        one.store().close();
        two.store().close();
        var pin = roster(one.before(), two.before());
        byte[] image = Files.readAllBytes(pin.file());
        for (int field : List.of(0, 4, 24, 96)) {
            var broken = ByteBuffer.wrap(image.clone());
            switch (field) {
                case 0 -> broken.putInt(0, 0); // Version
                case 4 -> broken.putInt(4, Integer.MAX_VALUE);
                case 24 -> broken.putLong(24, -1); // First revision floor
                case 96 -> System.arraycopy(image, 8, broken.array(), 96, 16); // Duplicate epoch
            }
            Files.write(pin.file(), broken.array());
            var digest = MessageDigest.getInstance("SHA-256").digest(broken.array());
            var invalid = new SlimeworksEnergyRoster(pin.file(), HexFormat.of().formatHex(digest));
            assertThrows(IOException.class, () -> recover(invalid));
        }
        try (var reopened = SlimeworksEnergyStore.reopen(directory, one.epoch(), 0)) {
            assertEquals(one.before(), reopened.snapshot());
        }
    }

    @Test void validCheckpointWithReusedEpochCannotRedirectQuarantine() throws Exception {
        var original = request(new Pair(1, 0));
        original.store().close();
        var image = directory.resolve(original.epoch() + ".swe");
        var saved = Files.readAllBytes(image);
        var pin = roster(original.before());
        for (var substitute : List.of(new Pair(1, 48), new Pair(2, 0))) {
            var replacement = SlimeworksEnergyTickJournal.initialize(original.epoch(),
                    SlimeworksEnergyTopology.discover(Position.of(substitute.generator), substitute));
            Files.write(image, SlimeworksEnergyCheckpoint.initial(replacement));
            try (var reopened = SlimeworksEnergyStore.reopen(directory, original.epoch(), 0)) {
                assertEquals(replacement, reopened.snapshot());
            }
            assertThrows(IOException.class, () -> recover(pin));
        }
        Files.write(image, saved);
        try (var restored = recover(pin)) {
            assertTrue(restored.observe(original.before()).isEmpty());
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
        var pin = roster(SlimeworksEnergyCheckpoint.canonical(original.before(), 1).pending());
        assertThrows(IllegalStateException.class, () ->
                SlimeworksEnergyIndex.recoverQuarantined(directory, pin, Thread.currentThread()));
        var restored = recover(pin);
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
        var pin = roster(original.before());
        for (boolean lost : List.of(false, true)) {
            if (lost) Files.delete(staging);
            pair.fuelReads = 0;
            try (var restored = recover(pin)) {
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
        var pin = roster(one.before(), two.before());
        assertThrows(IOException.class, () -> recover(pin));
        two.store().close();
        assertThrows(IOException.class, () -> roster());
        assertThrows(IOException.class, () -> roster(one.before(), one.before()));
        assertThrows(IOException.class, () -> recover(roster(one.before())));
        assertThrows(IOException.class, () -> recover(roster(one.before(),
                SlimeworksEnergyCheckpoint.canonical(two.before(), 1).pending())));
        var path = directory.resolve(two.epoch() + ".swe");
        var bytes = Files.readAllBytes(path);
        Files.delete(path);
        assertThrows(IOException.class, () -> recover(pin));
        assertTrue(Files.notExists(path));
        Files.write(path, new byte[]{1, 2});
        assertThrows(IOException.class, () -> recover(pin));
        Files.write(path, bytes);
        var unexpected = directory.resolve("unexpected");
        Files.createDirectory(unexpected);
        assertThrows(IOException.class, () -> recover(pin));
        Files.delete(unexpected);
        try (var restored = recover(pin)) {
            // Even READY can represent a completed write whose owner acknowledgement was lost.
            assertTrue(restored.observe(one.before()).isEmpty());
            assertTrue(restored.observe(two.before()).isEmpty());
        }
        try (var reopened = SlimeworksEnergyStore.reopen(directory, two.epoch(), 0)) {
            assertEquals(two.before(), reopened.snapshot());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"installation", "position", "face"})
    void conflictingOwnersCannotCreateAnAuthority(String conflict) throws Exception {
        var first = closedOwner(1, 0);
        var pair = switch (conflict) {
            case "installation" -> new Pair(1, 48);
            case "position" -> new Pair(2, 1);
            case "face" -> new Pair(2, 2);
            default -> throw new AssertionError(conflict);
        };
        pair.epoch = new UUID(2, 2);
        var other = request(pair);
        other.store().close();
        var second = other.before();
        var owners = List.of(second, first);
        var root = inventories.resolve("authority");
        var pins = new SlimeworksEnergyPins(root, Thread.currentThread());
        assertThrows(IOException.class, () -> onWorker(() -> pins.provision(owners)));
        assertTrue(Files.notExists(root));
        var path = inventories.resolve("conflict.swr");
        assertThrows(IOException.class, () -> SlimeworksEnergyRoster.create(path, owners));
        assertTrue(Files.notExists(path));
    }

    // Assemble valid individual v2 rows as an older writer could, bypassing current admission.
    private SlimeworksEnergyRoster historicalPair(State first, State second) throws Exception {
        byte[] a = Files.readAllBytes(roster(first).file());
        byte[] b = Files.readAllBytes(roster(second).file());
        byte[] bytes = ByteBuffer.allocate(a.length + b.length - 8)
                .put(a).putInt(4, 2).put(b, 8, b.length - 8).array();
        var root = Files.createDirectory(inventories.resolve("authority"));
        Files.createFile(root.resolve("owners.lock"));
        var file = Files.write(root.resolve("owners.swr"), bytes);
        var hash = MessageDigest.getInstance("SHA-256").digest(bytes);
        Files.write(root.resolve("active.pin"), hash);
        return new SlimeworksEnergyRoster(file, HexFormat.of().formatHex(hash));
    }

    @ParameterizedTest
    @ValueSource(strings = {"advance", "seal"})
    void oldConflictingRosterCannotAdvanceOrSealFuel(String operation) throws Exception {
        var first = closedOwner(1, 0);
        var moved = new Pair(1, 48);
        moved.epoch = new UUID(2, 2);
        var other = request(moved);
        var second = other.before();
        var pin = historicalPair(first, second);
        var pins = new SlimeworksEnergyPins(pin.file().getParent(), Thread.currentThread());
        other.store().close();
        assertThrows(IOException.class, () -> recover(pin));
        writeReservation(first);
        var pending = SlimeworksEnergyCheckpoint.canonical(first, 1).pending();
        if (operation.equals("advance")) {
            assertThrows(IOException.class, () -> onWorker(() ->
                    pins.advance(pin, directory, List.of(pending, second))));
            assertEquals(pin, onWorker(pins::current));
            return;
        }

        var plan = new SlimeworksEnergyFuel.Plan(second, new UUID(8, 1), 8, moved.input());
        var debit = new SlimeworksEnergyFuel.Debit(plan, 2, 1, moved.input().unitSha256());
        var intent = SlimeworksEnergyFuel.encode(plan, Files.readAllBytes(directory.resolve(moved.epoch + ".swe")));
        var trailer = SlimeworksEnergyFuel.debitTrailer(debit, intent);
        var receipt = ByteBuffer.allocate(intent.length + trailer.length).put(intent).put(trailer).array();
        Files.write(directory.resolve(moved.epoch + ".lock"), receipt);
        Files.write(directory.resolve(moved.epoch + ".pending"), receipt);
        assertEquals(debit, SlimeworksEnergyStore.inspectFuelDebit(directory, moved.epoch, 0));
        assertThrows(IOException.class, () -> onWorker(() -> pins.sealFuel(pin, directory, List.of(debit))));
        assertEquals(pin, onWorker(pins::current));
        assertEquals(debit, SlimeworksEnergyStore.inspectFuelDebit(directory, moved.epoch, 0));
    }

    @Test void ownersMayShareAnEmptyBoundaryAcrossProvisionAndRestart() throws Exception {
        var a = closedOwner(1, 0);
        var b = closedOwner(2, 3);
        var pins = new SlimeworksEnergyPins(inventories.resolve("authority"), Thread.currentThread());
        var original = onWorker(() -> pins.provision(List.of(b, a)));
        writeReservation(a);
        var pending = SlimeworksEnergyCheckpoint.canonical(a, 1).pending();
        var advanced = onWorker(() -> pins.advance(original, directory, List.of(b, pending)));
        assertEquals(advanced, onWorker(pins::current));
        try (var held = onWorker(() -> pins.recover(directory))) {
            assertTrue(held.observe(a).isEmpty());
            assertTrue(held.observe(b).isEmpty());
        }
    }

    @Test void recoveredHoldsShareTheNormalWatchCapWithoutEviction() throws Exception {
        var owners = new ArrayList<State>();
        for (int i = 0; i < SlimeworksEnergyIndex.MAX_RESERVATIONS; i++) {
            var entry = request(new Pair(i, 4 * i));
            entry.store().close();
            owners.add(entry.before());
        }
        var extra = new Pair(90, 400);
        var state = SlimeworksEnergyTickJournal.initialize(extra.epoch,
                SlimeworksEnergyTopology.discover(Position.of(extra.generator), extra));
        try (var full = recover(roster(owners.toArray(State[]::new)))) {
            assertTrue(full.observe(state).isEmpty());
        }
        request(extra).store().close();
        owners.add(state);
        assertThrows(IOException.class, () -> roster(owners.toArray(State[]::new)));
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
