package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import static com.wickidcow.slimeworks.CargoIntentLedger.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class CargoIntentCheckpointStoreTest {
    @TempDir Path directory;

    private final UUID world = UUID.fromString("772b67c5-4034-4dd4-b70b-72645a0e4541");

    private CargoIntentJournal.Owner owner(int x) {
        return new CargoIntentJournal.Owner(world, x, 72, 0,
                UUID.nameUUIDFromBytes(("slimeworks-fixture-" + x).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private CargoIntentJournal.State plan(int source, int destination, int salt) {
        byte[] hash = new byte[32];
        Arrays.fill(hash, (byte) salt);
        return CargoIntentJournal.prepare(
                UUID.nameUUIDFromBytes(("transaction-" + salt).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                owner(source), owner(destination), hash, 1);
    }

    private CargoIntentJournal.Observation observation(CargoIntentJournal.State state, boolean exact) {
        return new CargoIntentJournal.Observation(state.transaction(),
                state.source().installation(), state.destination().installation(),
                state.planSha256(), state.amount(), exact, exact, exact);
    }

    private Path checkpoint() { return directory.resolve("cargo.checkpoint"); }

    @Test
    void durableReservationAndAbortSurviveOpenCloseWithoutLosingTombstones() throws Exception {
        var first = plan(1, 2, 1);
        var next = plan(2, 1, 2);
        try (var store = CargoIntentCheckpointStore.open(checkpoint(), 3)) {
            assertEquals(APPLIED, store.reserve(first));
            assertEquals(first, store.inspect(first.transaction()));
            assertFalse(store.needsReview());
            assertEquals(CONFLICT, store.reserve(next));
            assertEquals(APPLIED, store.abort(first));
            assertEquals(CargoIntentJournal.Phase.ABORTED, store.inspect(first.transaction()).phase());
            assertEquals(APPLIED, store.reserve(next));
            assertEquals(APPLIED, store.abort(next));
            assertTrue(Files.size(checkpoint()) > 32);
            assertFalse(Files.exists(directory.resolve("cargo.checkpoint.staging")));
        }
        byte[] before = Files.readAllBytes(checkpoint());
        try (var restored = CargoIntentCheckpointStore.open(checkpoint(), 3)) {
            assertEquals(CargoIntentJournal.Phase.ABORTED, restored.inspect(first.transaction()).phase());
            assertEquals(CargoIntentJournal.Phase.ABORTED, restored.inspect(next.transaction()).phase());
            assertEquals(CONFLICT, restored.reserve(first));
            assertEquals(APPLIED, restored.reserve(plan(1, 2, 3)));
        }
        assertFalse(Arrays.equals(before, Files.readAllBytes(checkpoint())));
        try (var full = CargoIntentCheckpointStore.open(checkpoint(), 3)) {
            assertEquals(CAPACITY, full.reserve(plan(3, 4, 4)));
            assertEquals(3, full.snapshot().size());
        }
    }

    @Test
    void committedInFlightRecoversOnlyAsQuarantineAndOriginalBytesAreKept() throws Exception {
        var original = plan(4, 5, 8);
        var ticket = CargoIntentJournal.begin(original);
        try (var store = CargoIntentCheckpointStore.open(checkpoint(), 4)) {
            assertEquals(APPLIED, store.reserve(original));
            assertEquals(APPLIED, store.begin(original));
            assertEquals(ticket.pending(), store.inspect(original.transaction()));
        }
        byte[] savedPending = Files.readAllBytes(checkpoint());
        try (var restart = CargoIntentCheckpointStore.open(checkpoint(), 4)) {
            assertTrue(restart.needsReview());
            assertEquals(CargoIntentJournal.Phase.QUARANTINED,
                    restart.inspect(original.transaction()).phase());
            assertThrows(IllegalStateException.class, () -> restart.reserve(plan(5, 6, 9)));
            assertThrows(IllegalStateException.class,
                    () -> restart.quarantine(ticket.pending()));
            assertEquals(1, restart.snapshot().size());
        }
        assertArrayEquals(savedPending, Files.readAllBytes(checkpoint()),
                "Recovery must not silently rewrite the source forensic record");
    }

    @Test
    void completedReceiptModelIsPersistedAsTombstoneAndRefusesReplay() throws Exception {
        var initial = plan(11, 12, 11);
        var ticket = CargoIntentJournal.begin(initial);
        var other = plan(12, 11, 12);
        try (var store = CargoIntentCheckpointStore.open(checkpoint(), 4)) {
            assertEquals(APPLIED, store.reserve(initial));
            assertEquals(APPLIED, store.begin(initial));
            // A non-IN_FLIGHT settle request is malformed, not merely a
            // stale compare-and-swap. Never silently authorize a receipt.
            assertEquals(INVALID, store.settle(initial, ticket, observation(initial, true)));
            assertEquals(APPLIED,
                    store.settle(ticket.pending(), ticket, observation(initial, true)));
            assertEquals(STALE,
                    store.settle(ticket.pending(), ticket, observation(initial, true)));
            assertEquals(APPLIED, store.reserve(other));
            assertEquals(APPLIED, store.abort(other));
        }
        try (var restart = CargoIntentCheckpointStore.open(checkpoint(), 4)) {
            assertFalse(restart.needsReview());
            assertEquals(CargoIntentJournal.Phase.DELIVERED, restart.inspect(initial.transaction()).phase());
            assertEquals(CargoIntentJournal.Phase.ABORTED, restart.inspect(other.transaction()).phase());
            assertEquals(CONFLICT, restart.reserve(initial));
        }
    }

    @Test
    void distinctActiveClaimsPersistAndRejectOpposingRoutesAfterRestart() throws Exception {
        var first = plan(20, 21, 20);
        var unrelated = plan(22, 23, 21);
        try (var store = CargoIntentCheckpointStore.open(checkpoint(), 4)) {
            assertEquals(APPLIED, store.reserve(first));
            assertEquals(APPLIED, store.reserve(unrelated));
        }
        try (var restart = CargoIntentCheckpointStore.open(checkpoint(), 4)) {
            assertEquals(CONFLICT, restart.reserve(plan(21, 22, 22)));
            assertEquals(CONFLICT, restart.reserve(plan(23, 20, 23)));
            assertEquals(first, restart.inspect(first.transaction()));
            assertEquals(unrelated, restart.inspect(unrelated.transaction()));
        }
    }

    @Test
    void checksumAndConfigurationMismatchRefuseOpeningWithoutRewritingEvidence() throws Exception {
        var transaction = plan(31, 32, 31);
        try (var store = CargoIntentCheckpointStore.open(checkpoint(), 2)) {
            assertEquals(APPLIED, store.reserve(transaction));
        }
        byte[] intact = Files.readAllBytes(checkpoint());
        assertThrows(IOException.class, () -> CargoIntentCheckpointStore.open(checkpoint(), 3));
        assertArrayEquals(intact, Files.readAllBytes(checkpoint()));

        byte[] corrupted = intact.clone();
        corrupted[corrupted.length / 2] ^= 0x27;
        Files.write(checkpoint(), corrupted);
        assertThrows(IOException.class, () -> CargoIntentCheckpointStore.open(checkpoint(), 2));
        assertArrayEquals(corrupted, Files.readAllBytes(checkpoint()));
        Files.write(checkpoint(), Arrays.copyOf(intact, intact.length - 8));
        assertThrows(IOException.class, () -> CargoIntentCheckpointStore.open(checkpoint(), 2));
    }

    @Test
    void unexpectedStagingFilePreservesEvidenceAndDisablesNewWrites() throws Exception {
        var first = plan(40, 41, 40);
        var second = plan(42, 43, 41);
        Path pending = directory.resolve("cargo.checkpoint.staging");
        try (var store = CargoIntentCheckpointStore.open(checkpoint(), 3)) {
            assertEquals(APPLIED, store.reserve(first));
            byte[] original = Files.readAllBytes(checkpoint());
            Files.write(pending, new byte[]{1, 2, 3, 4});
            assertThrows(IOException.class, () -> store.reserve(second));
            assertTrue(store.needsReview());
            assertNull(store.inspect(second.transaction()));
            assertArrayEquals(original, Files.readAllBytes(checkpoint()));
            assertThrows(IllegalStateException.class, () -> store.reserve(second));
        }
        assertThrows(IOException.class, () -> CargoIntentCheckpointStore.open(checkpoint(), 3));
        assertArrayEquals(new byte[]{1,2,3,4}, Files.readAllBytes(pending));
        // Explicit test-only administrator reconciliation, not automatic cleanup.
        Files.delete(pending);
        try (var recovered = CargoIntentCheckpointStore.open(checkpoint(), 3)) {
            assertEquals(first, recovered.inspect(first.transaction()));
            assertEquals(APPLIED, recovered.reserve(second));
        }
    }

    @Test
    void secondWriterMustNotOpenWhileFirstHoldsFilesystemLock() throws Exception {
        try (var original = CargoIntentCheckpointStore.open(checkpoint(), 2)) {
            assertThrows(IOException.class,
                    () -> CargoIntentCheckpointStore.open(checkpoint(), 2));
            assertEquals(APPLIED, original.reserve(plan(55, 56, 55)));
        }
        try (var next = CargoIntentCheckpointStore.open(checkpoint(), 2)) {
            assertEquals(1, next.snapshot().size());
        }
    }

    @Test
    void snapshotOrderingAndStaleMutationsNeverAlterDurableCheckpoint() throws Exception {
        var a = plan(63, 64, 63);
        var b = plan(61, 62, 61);
        try (var store = CargoIntentCheckpointStore.open(checkpoint(), 4)) {
            assertEquals(APPLIED, store.reserve(a));
            assertEquals(APPLIED, store.reserve(b));
            var ordered = store.snapshot();
            assertTrue(ordered.get(0).transaction().toString()
                    .compareTo(ordered.get(1).transaction().toString()) < 0);
            assertThrows(UnsupportedOperationException.class, () -> ordered.clear());
            byte[] saved = Files.readAllBytes(checkpoint());
            var differentAmount = CargoIntentJournal.prepare(
                    a.transaction(), a.source(), a.destination(), new byte[32], 2);
            assertEquals(STALE, store.begin(differentAmount));
            assertEquals(STALE, store.abort(differentAmount));
            assertArrayEquals(saved, Files.readAllBytes(checkpoint()));
            assertEquals(a, store.inspect(a.transaction()));
        }
    }
}
