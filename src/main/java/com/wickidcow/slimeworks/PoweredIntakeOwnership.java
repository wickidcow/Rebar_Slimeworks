package com.wickidcow.slimeworks;

import org.bukkit.inventory.ItemStack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * Bounded, original machine-owned input transaction evidence (NOT a runnable
 * powered machine). The embedded recovery record is tied to one installation,
 * original recipe, exact inputs, output and a revision-zero work order.
 *
 * No input write, energy debit, output delivery or disk durability is provided.
 * An in-flight debit is never automatically replayed after a restart.
 */
final class PoweredIntakeOwnership {
    private static final int MAGIC = 0x5357494C; // SWIL
    private static final int VERSION = 1;
    private static final int DIGEST_BYTES = 32;
    private static final int MAX_RECOVERY_BYTES = 1024 * 1024;
    private static final int MAX_WIRE_BYTES = MAX_RECOVERY_BYTES + 128;

    private PoweredIntakeOwnership() {}

    enum Phase { PREPARED, DEBIT_PENDING, ESCROWED, QUARANTINED }

    static final class Claim {
        private final PoweredRecoveryRecord evidence;
        private final byte[] recoveryBytes;
        private final Phase phase;
        private final int revision;

        private Claim(PoweredRecoveryRecord evidence, byte[] bytes, Phase phase, int revision) {
            this.evidence = Objects.requireNonNull(evidence, "evidence");
            this.recoveryBytes = Objects.requireNonNull(bytes, "bytes").clone();
            this.phase = Objects.requireNonNull(phase, "phase");
            this.revision = revision;
            if (recoveryBytes.length < 1 || recoveryBytes.length > MAX_RECOVERY_BYTES ||
                    evidence.work().phase() != PoweredWorkJournal.Phase.ACTIVE ||
                    evidence.work().revision() != 0 ||
                    evidence.work().cycle().completedSteps() != 0 ||
                    !(switch (phase) {
                        case PREPARED -> revision == 0;
                        case DEBIT_PENDING -> revision == 1;
                        case ESCROWED -> revision == 2;
                        case QUARANTINED -> revision >= 0 && revision <= 2;
                    })) throw new IllegalArgumentException("Invalid input ownership claim");
        }

        PoweredRecoveryRecord.Owner owner() { return evidence.owner(); }
        String reservationId() { return evidence.work().reservationId(); }
        /** Saved real source-inventory limit; output capacity is separate. */
        int sourceStackLimit() { return evidence.sourceStackLimit(); }
        Phase phase() { return phase; }
        int revision() { return revision; }
        ItemStack[] sourceBefore() { return evidence.before(); }
        ItemStack[] sourceAfter() { return evidence.after(); }
        ItemStack[] reservedIngredients() { return evidence.consumed(); }
        ItemStack output() { return evidence.output(); }
        byte[] recoveryEvidence() { return recoveryBytes.clone(); }

        /**
         * Recovery is stopped evidence; never write this normalization
         * automatically. Even a saved PREPARED claim must not be re-admitted
         * just because the same source slots happen to match after restart:
         * the inventory and tile journal have no shared durable commit.
         */
        Claim onRestart() {
            return phase == Phase.QUARANTINED ? this
                    : new Claim(evidence, recoveryBytes, Phase.QUARANTINED, revision);
        }

        /** Read-only preflight. Only a new, unclaimed intake may begin. */
        Optional<Claim> begin(ItemStack[] live) {
            if (phase != Phase.PREPARED || !Arrays.equals(evidence.before(), live))
                return Optional.empty();
            return Optional.of(new Claim(evidence, recoveryBytes, Phase.DEBIT_PENDING, 1));
        }

        /**
         * Only after an authoritative synchronous inventory commit returned
         * success AND a fresh source read matches the exact reserved debit.
         * This is not a crash-durable receipt or a permission to spend energy.
         */
        Optional<Claim> acknowledgeDebit(boolean committed, ItemStack[] live) {
            if (phase != Phase.DEBIT_PENDING || !committed ||
                    !Arrays.equals(evidence.after(), live)) return Optional.empty();
            return Optional.of(new Claim(evidence, recoveryBytes, Phase.ESCROWED, 2));
        }

        /** No auto-refunds, no output, and no resumption of ambiguous work. */
        Claim quarantine() {
            if (phase != Phase.DEBIT_PENDING && phase != Phase.ESCROWED)
                throw new IllegalStateException("Only uncertain input ownership can be quarantined");
            return new Claim(evidence, recoveryBytes, Phase.QUARANTINED, revision);
        }

        byte[] encode() {
            try {
                var buffer = new ByteArrayOutputStream(recoveryBytes.length + 64);
                var out = new DataOutputStream(buffer);
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.writeByte(phase.ordinal());
                out.writeInt(revision);
                out.writeInt(recoveryBytes.length);
                out.write(recoveryBytes);
                out.flush();
                byte[] body = buffer.toByteArray();
                if (body.length + DIGEST_BYTES > MAX_WIRE_BYTES)
                    throw new IllegalArgumentException("Input ownership record is too large");
                out.write(hash(body));
                return buffer.toByteArray();
            } catch (IOException impossible) {
                throw new IllegalStateException("Could not encode input ownership", impossible);
            }
        }

        /** Exact owner and canonical recipe must match before any item is created. */
        static Claim decode(byte[] serialized, PoweredRecoveryRecord.Owner owner,
                            TechnicalCraftingRecipes.Recipe canonical) {
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(canonical, "canonical");
            if (serialized == null || serialized.length < DIGEST_BYTES + 18 ||
                    serialized.length > MAX_WIRE_BYTES)
                throw new IllegalArgumentException("Invalid input ownership record size");
            byte[] copy = serialized.clone();
            int bodySize = copy.length - DIGEST_BYTES;
            byte[] body = Arrays.copyOf(copy, bodySize);
            if (!MessageDigest.isEqual(hash(body),
                    Arrays.copyOfRange(copy, bodySize, copy.length)))
                throw new IllegalArgumentException("Input ownership checksum mismatch");
            try {
                var in = new DataInputStream(new ByteArrayInputStream(body));
                if (in.readInt() != MAGIC || in.readInt() != VERSION)
                    throw new IllegalArgumentException("Unknown input ownership format");
                int kind = in.readUnsignedByte();
                if (kind >= Phase.values().length)
                    throw new IllegalArgumentException("Unknown input ownership phase");
                int revision = in.readInt();
                int size = in.readInt();
                if (size < 1 || size > MAX_RECOVERY_BYTES || size != in.available())
                    throw new IllegalArgumentException("Malformed input ownership evidence size");
                byte[] nested = in.readNBytes(size);
                var record = PoweredRecoveryRecord.decode(nested, owner, canonical);
                // The embedded record must be the exact initial work order.
                // No later energy progress or previously quarantined work
                // can be rebound as a fresh source reservation.
                if (!Arrays.equals(nested, record.encode()))
                    throw new IllegalArgumentException("Noncanonical input ownership evidence");
                return new Claim(record, nested, Phase.values()[kind], revision);
            } catch (IOException invalid) {
                throw new IllegalArgumentException("Truncated input ownership record", invalid);
            }
        }

        /** Only these forward transitions are valid; the claim payload never changes. */
        boolean advancesTo(Claim next) {
            if (next == null || !owner().equals(next.owner()) ||
                    !reservationId().equals(next.reservationId()) ||
                    !Arrays.equals(recoveryBytes, next.recoveryBytes)) return false;
            return switch (phase) {
                case PREPARED -> revision == 0 &&
                        (next.phase == Phase.DEBIT_PENDING && next.revision == 1 ||
                                next.phase == Phase.QUARANTINED && next.revision == 0);
                case DEBIT_PENDING -> revision == 1 &&
                        (next.phase == Phase.ESCROWED && next.revision == 2 ||
                                next.phase == Phase.QUARANTINED && next.revision == 1);
                case ESCROWED -> revision == 2 && next.phase == Phase.QUARANTINED && next.revision == 2;
                case QUARANTINED -> false;
            };
        }
    }

    static Claim prepare(PoweredRecoveryRecord record) {
        Objects.requireNonNull(record, "record");
        byte[] bytes = record.encode();
        return new Claim(record, bytes, Phase.PREPARED, 0);
    }

    private static byte[] hash(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
