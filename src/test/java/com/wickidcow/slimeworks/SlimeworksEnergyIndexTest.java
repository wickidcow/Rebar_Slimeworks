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
        SlimeworksEnergyStore.Receipt settle() throws IOException { return store.settle(ticket, 8); }
    }

    private Transfer transfer(UUID world, int x, int installation, int epoch) throws IOException {
        var pair = new Pair(new Node(new UUID(20, installation), world, x, 64, 0,
                Kind.GENERATOR, 10, 20, 0, 6, 0, 0),
                new Node(new UUID(21, installation), world, x + 1, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0));
        var seed = Position.of(pair.generator);
        var state = SlimeworksEnergyTickJournal.initialize(new UUID(30, epoch),
                SlimeworksEnergyTopology.discover(seed, pair));
        var plan = SlimeworksEnergyPreflight.propose(seed, pair, 1).candidate();
        var ticket = SlimeworksEnergyTickJournal.prepare(state, plan, pair).orElseThrow();
        var store = SlimeworksEnergyStore.create(Files.createTempDirectory(root, "component"), state);
        stores.add(store);
        return new Transfer(store, ticket, pair, store.reserve(ticket));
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
        assertTrue(index.complete(distant.settle()));
        assertTrue(index.complete(other.settle()));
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
        assertTrue(index.complete(other.settle()));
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
        assertTrue(index.complete(paid));
        var next = transfer(WORLD, 0, 1, 1);
        assertEquals(paid.ticket(), next.ticket);
        assertTrue(next.admit(index));
        assertFalse(index.complete(paid));
        assertFalse(index.cancel(first.watch));
        index.blockChanged(new Position(WORLD, 1, 64, 0));
        assertThrows(IOException.class, next::settle);
    }

    @Test void lateUnloadCannotBeClearedByAReceiptOrReissueEnergy() throws Exception {
        var first = transfer(WORLD, 0, 1, 1);
        assertTrue(first.admit(index));
        var paid = first.settle();
        index.chunkUnavailable(WORLD, 0, 0);
        assertEquals(Notice.PUBLICATION_CLAIMED, first.watch.notice());
        assertFalse(index.cancel(first.watch));
        assertFalse(index.complete(paid));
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
        assertTrue(index.complete(active.removeFirst().settle()));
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
        assertTrue(index.complete(first.settle()));
    }
}
