package com.wickidcow.slimeworks;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Inactive, pure data-only protocol for ONE future Cargo transfer.
 *
 * The two owner installation UUIDs MUST come from separately authorized,
 * freshly provisioned native tiles. A caller-supplied fingerprint MUST bind
 * exact item PDC bytes, both entire before/after inventories, and limits.
 * Neither requirement is fulfilled by this class: it never discovers a tile,
 * moves an item, opens a chunk, schedules a task or persists a transaction.
 *
 * Future integration MUST durably compare-and-swap PREPARED -> IN_FLIGHT
 * before its first inventory write. After an uncertain debit or credit, do
 * NOT retry, credit, refund, break the installation or invent replacements.
 * A checksum detects corruption; it is NOT authentication or proof of fsync.
 */
final class CargoIntentJournal {
    private static final int MAGIC = 0x5357434a; // SWCJ
    static final int SCHEMA = 1;
    private static final int SHA_BYTES = 32;
    private static final int MAX_RECORD_BYTES = 512;

    private CargoIntentJournal() {}

    enum Phase { PREPARED, IN_FLIGHT, DELIVERED, ABORTED, QUARANTINED }

    record Owner(UUID world, int x, int y, int z, UUID installation) {
        Owner {
            Objects.requireNonNull(world, "owner world");
            Objects.requireNonNull(installation, "installation");
        }

        boolean samePosition(Owner other) {
            return world.equals(other.world) && x == other.x && y == other.y && z == other.z;
        }
    }

    record State(int schema, UUID transaction, Owner source, Owner destination,
                 String planSha256, int amount, long revision, Phase phase) {
        State {
            if (schema != SCHEMA || transaction == null || source == null ||
                    destination == null || phase == null || amount < 1 || amount > 64 ||
                    planSha256 == null || !planSha256.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Invalid Cargo transaction state");
            if (!source.world().equals(destination.world()) ||
                    source.samePosition(destination) ||
                    source.installation().equals(destination.installation()))
                throw new IllegalArgumentException("Cargo endpoints must be distinct, in one world");
            long reachable = switch (phase) {
                case PREPARED -> 0L;
                case IN_FLIGHT, QUARANTINED, ABORTED -> 1L;
                case DELIVERED -> 2L;
            };
            if (revision != reachable)
                throw new IllegalArgumentException("Unreachable Cargo phase revision");
        }
    }

    record Ticket(State before, State pending) {
        Ticket {
            Objects.requireNonNull(before);
            Objects.requireNonNull(pending);
            if (before.phase() != Phase.PREPARED ||
                    !pending.equals(withPhase(before, Phase.IN_FLIGHT)))
                throw new IllegalArgumentException("Invalid Cargo write ticket");
        }
    }

    /**
     * Future trusted transaction adapter must independently observe exact
     * source debit, output credit, installed owners and both full snapshots.
     * These caller-supplied values alone are NOT a durable write receipt.
     */
    record Observation(UUID transaction, UUID sourceInstallation, UUID destinationInstallation,
                       String planSha256, int amount, boolean exactSourceDebit,
                       boolean exactDestinationCredit, boolean ownershipAndSnapshotsStillMatch) {
        Observation {
            Objects.requireNonNull(transaction);
            Objects.requireNonNull(sourceInstallation);
            Objects.requireNonNull(destinationInstallation);
            Objects.requireNonNull(planSha256);
        }
    }

    static State prepare(UUID transaction, Owner source, Owner destination, byte[] planFingerprint,
                         int amount) {
        if (planFingerprint == null || planFingerprint.length != SHA_BYTES)
            throw new IllegalArgumentException("Cargo evidence must be one SHA-256 digest");
        return new State(SCHEMA, transaction, source, destination,
                HexFormat.of().formatHex(planFingerprint.clone()), amount, 0, Phase.PREPARED);
    }

    /** Pure intent projection. Persist ticket.pending() DURABLY before any write. */
    static Ticket begin(State prepared) {
        Objects.requireNonNull(prepared);
        if (prepared.phase() != Phase.PREPARED)
            throw new IllegalStateException("Only an unused prepared Cargo intent can begin");
        return new Ticket(prepared, withPhase(prepared, Phase.IN_FLIGHT));
    }

    /** Pure no-write cancellation; only safe before any external write attempt. */
    static State abortUnstarted(State prepared) {
        Objects.requireNonNull(prepared);
        if (prepared.phase() != Phase.PREPARED)
            throw new IllegalStateException("Cannot abort Cargo after a write may have started");
        return withPhase(prepared, Phase.ABORTED);
    }

    /**
     * Pure projection. The future durable owner must CAS against the actual
     * persisted pending record AND independently authenticate an observation.
     * Reusing the same pending/ticket projects the same result: this method
     * DOES NOT enforce exactly-once delivery on its own.
     */
    static State settle(State persistedPending, Ticket ticket, Observation actual) {
        Objects.requireNonNull(persistedPending);
        Objects.requireNonNull(ticket);
        Objects.requireNonNull(actual);
        if (!persistedPending.equals(ticket.pending()) ||
                persistedPending.phase() != Phase.IN_FLIGHT ||
                !persistedPending.transaction().equals(actual.transaction()) ||
                !persistedPending.source().installation().equals(actual.sourceInstallation()) ||
                !persistedPending.destination().installation().equals(actual.destinationInstallation()) ||
                !persistedPending.planSha256().equals(actual.planSha256()) ||
                persistedPending.amount() != actual.amount())
            throw new IllegalStateException("Cargo observation does not belong to the pending intent");
        return withPhase(persistedPending, actual.exactSourceDebit() &&
                actual.exactDestinationCredit() && actual.ownershipAndSnapshotsStillMatch()
                ? Phase.DELIVERED : Phase.QUARANTINED);
    }

    /** Missing/ambiguous confirmation cannot release items or retry a credit. */
    static State quarantine(State pending) {
        Objects.requireNonNull(pending);
        if (pending.phase() != Phase.IN_FLIGHT)
            throw new IllegalStateException("Only in-flight Cargo may be quarantined");
        return withPhase(pending, Phase.QUARANTINED);
    }

    private static State withPhase(State state, Phase phase) {
        return new State(state.schema(), state.transaction(), state.source(), state.destination(),
                state.planSha256(), state.amount(), phase == Phase.DELIVERED ? 2L : 1L, phase);
    }

    /**
     * Bounded, primitive-only byte evidence for a future persistent store.
     * Does not serialize ItemStacks or grant any inventory access.
     */
    static byte[] encode(State state) {
        Objects.requireNonNull(state);
        try {
            var buffer = new ByteArrayOutputStream(200);
            var out = new DataOutputStream(buffer);
            out.writeInt(MAGIC);
            out.writeInt(SCHEMA);
            writeUuid(out, state.transaction());
            writeOwner(out, state.source());
            writeOwner(out, state.destination());
            out.write(HexFormat.of().parseHex(state.planSha256()));
            out.writeInt(state.amount());
            out.writeLong(state.revision());
            out.writeUTF(state.phase().name());
            out.flush();
            byte[] body = buffer.toByteArray();
            if (body.length > MAX_RECORD_BYTES - SHA_BYTES)
                throw new IllegalArgumentException("Cargo intent record exceeds size limit");
            out.write(sha256(body));
            out.flush();
            return buffer.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException("Cannot encode in-memory Cargo intent", impossible);
        }
    }

    /**
     * Read STOPPED evidence only; never rewrite the saved record implicitly.
     * IN_FLIGHT becomes QUARANTINED regardless of whether a source or output
     * appears complete. Keep the original bytes for manual reconciliation.
     */
    static State readStopped(byte[] encoded, Owner expectedSource, Owner expectedDestination) {
        Objects.requireNonNull(expectedSource, "source owner");
        Objects.requireNonNull(expectedDestination, "destination owner");
        if (encoded == null || encoded.length <= SHA_BYTES || encoded.length > MAX_RECORD_BYTES)
            throw new IllegalArgumentException("Invalid Cargo intent record size");
        byte[] snapshot = encoded.clone();
        byte[] body = Arrays.copyOf(snapshot, snapshot.length - SHA_BYTES);
        byte[] checksum = Arrays.copyOfRange(snapshot, body.length, snapshot.length);
        if (!MessageDigest.isEqual(sha256(body), checksum))
            throw new IllegalArgumentException("Cargo intent checksum mismatch");
        try {
            var in = new DataInputStream(new ByteArrayInputStream(body));
            if (in.readInt() != MAGIC || in.readInt() != SCHEMA)
                throw new IllegalArgumentException("Unknown Cargo intent schema");
            UUID transaction = readUuid(in);
            Owner source = readOwner(in), destination = readOwner(in);
            if (!expectedSource.equals(source) || !expectedDestination.equals(destination))
                throw new IllegalArgumentException("Cargo installation or location changed");
            byte[] digest = new byte[SHA_BYTES];
            in.readFully(digest);
            int amount = in.readInt();
            long revision = in.readLong();
            Phase phase;
            try {
                phase = Phase.valueOf(in.readUTF());
            } catch (IllegalArgumentException malformed) {
                throw new IllegalArgumentException("Unknown Cargo intent phase", malformed);
            }
            if (in.read() != -1) throw new IllegalArgumentException("Trailing Cargo intent bytes");
            var state = new State(SCHEMA, transaction, source, destination,
                    HexFormat.of().formatHex(digest), amount, revision, phase);
            return phase == Phase.IN_FLIGHT ? quarantine(state) : state;
        } catch (IOException malformed) {
            throw new IllegalArgumentException("Truncated Cargo intent record", malformed);
        }
    }

    private static void writeUuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    private static void writeOwner(DataOutputStream out, Owner owner) throws IOException {
        writeUuid(out, owner.world());
        out.writeInt(owner.x());
        out.writeInt(owner.y());
        out.writeInt(owner.z());
        writeUuid(out, owner.installation());
    }

    private static Owner readOwner(DataInputStream in) throws IOException {
        UUID world = readUuid(in);
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        return new Owner(world, x, y, z, readUuid(in));
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("JVM missing SHA-256", impossible);
        }
    }
}
