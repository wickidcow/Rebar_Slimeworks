package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CargoIntentJournalTest {
    private static final UUID WORLD = UUID.fromString("ebaf05d8-e6ca-4c98-bf41-d382dbd37901");
    private static final UUID SOURCE_INSTALL = UUID.fromString("389b14ba-1d39-4704-8b95-eeb71115303c");
    private static final UUID DEST_INSTALL = UUID.fromString("78a43be3-5c58-4415-b6f4-1e986dfd1fca");
    private static final UUID TRANSACTION = UUID.fromString("578176d1-b481-4453-84a5-d5d6131c45bd");
    private static final CargoIntentJournal.Owner SOURCE =
            new CargoIntentJournal.Owner(WORLD, 12, 72, 13, SOURCE_INSTALL);
    private static final CargoIntentJournal.Owner DEST =
            new CargoIntentJournal.Owner(WORLD, 13, 72, 13, DEST_INSTALL);

    private static byte[] fingerprint() {
        byte[] hash = new byte[32];
        Arrays.fill(hash, (byte) 0x63);
        return hash;
    }

    private static CargoIntentJournal.State prepared() {
        return CargoIntentJournal.prepare(TRANSACTION, SOURCE, DEST, fingerprint(), 3);
    }

    private static CargoIntentJournal.Observation observation(boolean debit, boolean credit, boolean owner) {
        var p = prepared();
        return new CargoIntentJournal.Observation(TRANSACTION, SOURCE.installation(),
                DEST.installation(), p.planSha256(), p.amount(), debit, credit, owner);
    }

    @Test
    void stagingIsPureAndRequiresPendingBeforeAnyExternalWrite() {
        var prepared = prepared();
        assertEquals(0, prepared.revision());
        assertEquals(CargoIntentJournal.Phase.PREPARED, prepared.phase());
        var ticket = CargoIntentJournal.begin(prepared);
        assertEquals(1, ticket.pending().revision());
        assertEquals(CargoIntentJournal.Phase.IN_FLIGHT, ticket.pending().phase());
        assertEquals(CargoIntentJournal.Phase.PREPARED, ticket.before().phase());
        assertThrows(IllegalStateException.class, () -> CargoIntentJournal.begin(ticket.pending()));
        assertThrows(IllegalStateException.class, () -> CargoIntentJournal.abortUnstarted(ticket.pending()));
        assertThrows(IllegalStateException.class, () -> CargoIntentJournal.quarantine(prepared));
    }

    @Test
    void completeRequiresMatchingPendingTicketAndExactExternalObservation() {
        var ticket = CargoIntentJournal.begin(prepared());
        var receipt = observation(true, true, true);
        assertThrows(IllegalStateException.class, () -> CargoIntentJournal.settle(ticket.before(), ticket, receipt));
        var delivered = CargoIntentJournal.settle(ticket.pending(), ticket, receipt);
        assertEquals(CargoIntentJournal.Phase.DELIVERED, delivered.phase());
        assertEquals(2, delivered.revision());
        assertEquals(ticket.pending().transaction(), delivered.transaction());
        assertThrows(IllegalStateException.class, () -> CargoIntentJournal.settle(delivered, ticket, receipt));
        assertThrows(IllegalStateException.class, () -> CargoIntentJournal.begin(delivered));
        assertEquals(delivered, CargoIntentJournal.readStopped(
                CargoIntentJournal.encode(delivered), SOURCE, DEST));
    }

    @Test
    void partialOrUnverifiableTransferCannotReleaseItemsOrRetry() {
        for (boolean debit : new boolean[]{false, true})
            for (boolean credit : new boolean[]{false, true})
                for (boolean owner : new boolean[]{false, true}) {
                    var ticket = CargoIntentJournal.begin(prepared());
                    var result = CargoIntentJournal.settle(ticket.pending(), ticket, observation(debit, credit, owner));
                    assertEquals(debit && credit && owner
                            ? CargoIntentJournal.Phase.DELIVERED : CargoIntentJournal.Phase.QUARANTINED,
                            result.phase());
                    assertThrows(IllegalStateException.class, () -> CargoIntentJournal.begin(result));
                }
        var ticket = CargoIntentJournal.begin(prepared());
        assertEquals(CargoIntentJournal.Phase.QUARANTINED, CargoIntentJournal.quarantine(ticket.pending()).phase());
        assertThrows(IllegalStateException.class, () -> CargoIntentJournal.quarantine(
                CargoIntentJournal.quarantine(ticket.pending())));
    }

    @Test
    void restartAlwaysQuarantinesInFlightAndPreservesTerminalStates() {
        var ready = prepared();
        var ticket = CargoIntentJournal.begin(ready);
        var abandoned = CargoIntentJournal.abortUnstarted(ready);
        var completed = CargoIntentJournal.settle(ticket.pending(), ticket, observation(true, true, true));
        var stopped = CargoIntentJournal.quarantine(ticket.pending());
        for (var state : new CargoIntentJournal.State[]{ready, ticket.pending(), abandoned, completed, stopped}) {
            var expected = state.phase() == CargoIntentJournal.Phase.IN_FLIGHT ? stopped : state;
            var actual = CargoIntentJournal.readStopped(CargoIntentJournal.encode(state), SOURCE, DEST);
            assertEquals(expected, actual);
            assertEquals(actual, CargoIntentJournal.readStopped(CargoIntentJournal.encode(actual), SOURCE, DEST));
        }
    }

    @Test
    void corruptionWrongOwnerAndTruncationNeverGuessRecovery() {
        byte[] encoded = CargoIntentJournal.encode(CargoIntentJournal.begin(prepared()).pending());
        byte[] changed = encoded.clone();
        changed[12] ^= 0x41;
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(changed, SOURCE, DEST));
        byte[] missing = Arrays.copyOf(encoded, encoded.length - 1);
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(missing, SOURCE, DEST));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(new byte[513], SOURCE, DEST));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(null, SOURCE, DEST));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(encoded,
                        new CargoIntentJournal.Owner(WORLD, SOURCE.x() + 1, SOURCE.y(), SOURCE.z(), SOURCE_INSTALL), DEST));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(encoded, SOURCE,
                        new CargoIntentJournal.Owner(WORLD, DEST.x(), DEST.y(), DEST.z(), UUID.randomUUID())));
    }

    @Test
    void invalidPhaseRevisionAndEndpointAreRejected() {
        var p = prepared();
        assertThrows(IllegalArgumentException.class, () -> new CargoIntentJournal.State(
                2, p.transaction(), SOURCE, DEST, p.planSha256(), 3, 0, CargoIntentJournal.Phase.PREPARED));
        assertThrows(IllegalArgumentException.class, () -> new CargoIntentJournal.State(
                1, p.transaction(), SOURCE, DEST, p.planSha256(), 3, 1, CargoIntentJournal.Phase.PREPARED));
        assertThrows(IllegalArgumentException.class, () -> new CargoIntentJournal.State(
                1, p.transaction(), SOURCE, DEST, p.planSha256(), 3, 2, CargoIntentJournal.Phase.QUARANTINED));
        assertThrows(IllegalArgumentException.class, () -> new CargoIntentJournal.State(
                1, p.transaction(), SOURCE, DEST, "ABCDEFG", 3, 0, CargoIntentJournal.Phase.PREPARED));
        assertThrows(IllegalArgumentException.class, () -> CargoIntentJournal.prepare(
                TRANSACTION, SOURCE, SOURCE, fingerprint(), 1));
        assertThrows(IllegalArgumentException.class, () -> CargoIntentJournal.prepare(
                TRANSACTION, SOURCE, new CargoIntentJournal.Owner(WORLD, 21, 72, 13, SOURCE_INSTALL),
                fingerprint(), 1));
        assertThrows(IllegalArgumentException.class, () -> CargoIntentJournal.prepare(
                TRANSACTION, SOURCE, new CargoIntentJournal.Owner(UUID.randomUUID(), 21, 72, 13, UUID.randomUUID()),
                fingerprint(), 1));
        assertThrows(IllegalArgumentException.class, () -> CargoIntentJournal.prepare(
                TRANSACTION, SOURCE, DEST, new byte[31], 1));
        assertThrows(IllegalArgumentException.class, () -> CargoIntentJournal.prepare(
                TRANSACTION, SOURCE, DEST, fingerprint(), 0));
        assertThrows(IllegalArgumentException.class, () -> CargoIntentJournal.prepare(
                TRANSACTION, SOURCE, DEST, fingerprint(), 65));
        assertEquals(CargoIntentJournal.Phase.ABORTED, CargoIntentJournal.abortUnstarted(p).phase());
    }

    @Test
    void foreignReceiptsAndDuplicatePureProjectionCannotBecomeStorageCAS() {
        var ticket = CargoIntentJournal.begin(prepared());
        var good = observation(true, true, true);
        var wrongFingerprint = new CargoIntentJournal.Observation(good.transaction(),
                good.sourceInstallation(), good.destinationInstallation(), "f".repeat(64),
                good.amount(), true, true, true);
        var wrongSource = new CargoIntentJournal.Observation(good.transaction(), UUID.randomUUID(),
                good.destinationInstallation(), good.planSha256(), good.amount(), true, true, true);
        var wrongCount = new CargoIntentJournal.Observation(good.transaction(),
                good.sourceInstallation(), good.destinationInstallation(), good.planSha256(), 2,
                true, true, true);
        for (var bad : new CargoIntentJournal.Observation[]{wrongFingerprint, wrongSource, wrongCount}) {
            assertThrows(IllegalStateException.class, () -> CargoIntentJournal.settle(ticket.pending(), ticket, bad));
        }
        // These pure projections repeat by design. A future authoritative store
        // MUST CAS the entire saved pending record and refuse a second receipt.
        assertEquals(CargoIntentJournal.settle(ticket.pending(), ticket, good),
                CargoIntentJournal.settle(ticket.pending(), ticket, good));
    }

    @Test
    void checksumValidUnknownSchemaAndPhaseStillFailClosed() throws Exception {
        byte[] saved = CargoIntentJournal.encode(prepared());
        byte[] version = saved.clone();
        version[7] = 2; // Same-length, recomputed checksum, unsupported schema.
        rehash(version);
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(version, SOURCE, DEST));

        byte[] phase = saved.clone();
        byte[] before = "PREPARED".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] unknown = "INVALIDX".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        int position = -1;
        for (int i = 0; i <= phase.length - 32 - before.length; i++) {
            if (Arrays.equals(phase, i, i + before.length, before, 0, before.length)) {
                position = i;
                break;
            }
        }
        assertTrue(position >= 0);
        System.arraycopy(unknown, 0, phase, position, unknown.length);
        rehash(phase);
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(phase, SOURCE, DEST));
    }

    private static void rehash(byte[] bytes) throws Exception {
        int checksumStart = bytes.length - 32;
        byte[] sha = java.security.MessageDigest.getInstance("SHA-256")
                .digest(Arrays.copyOf(bytes, checksumStart));
        System.arraycopy(sha, 0, bytes, checksumStart, sha.length);
    }

    @Test
    void fingerprintAndEncodedBytesAreDetachedFromCallerMutation() {
        byte[] digest = fingerprint();
        var state = CargoIntentJournal.prepare(TRANSACTION, SOURCE, DEST, digest, 64);
        String originalHash = state.planSha256();
        digest[0] ^= 0x3d;
        assertEquals(originalHash, state.planSha256());
        byte[] first = CargoIntentJournal.encode(state);
        byte[] second = CargoIntentJournal.encode(state);
        first[0] ^= 0x42;
        assertEquals(state, CargoIntentJournal.readStopped(second, SOURCE, DEST));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentJournal.readStopped(first, SOURCE, DEST));
    }
}
