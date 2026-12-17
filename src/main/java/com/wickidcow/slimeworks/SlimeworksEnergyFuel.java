package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Inactive single-item fuel intents and owner debit evidence. No spendable energy. */
final class SlimeworksEnergyFuel {
    private static final int V1 = 0x53574601; // Original pending file only
    private static final int V2 = 0x53574602; // Requires an identical forced lock marker
    static final int MAX_BYTES = 512;

    private SlimeworksEnergyFuel() {}

    /**
     * Trusted owner supplies an exact per-unit native image digest (including metadata),
     * a monotonic slot revision and a server-side fuel rule. No client-provided yields.
     */
    record Input(UUID epoch, UUID generator, int slot, long revision, int count,
                 String unitSha256, String rule, long units) {
        Input {
            Objects.requireNonNull(epoch);
            Objects.requireNonNull(generator);
            if (slot < 0 || slot >= 9 || revision < 0 || revision == Long.MAX_VALUE ||
                    count < 1 || count > 64 || units < 1 || units > SlimeworksEnergyNetwork.MAX_UNITS ||
                    unitSha256.length() != 64 || !unitSha256.matches("[0-9a-f]{64}") ||
                    rule.length() > 96 || !rule.matches("slimeworks:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("Invalid generator fuel input");
        }
    }

    interface Reader extends SlimeworksEnergyTopology.Reader {
        // Check ownership and loaded status before reading any slot. Never load a chunk.
        // Return null on missing authority, unknown fuel, unload or busy inventory.
        Input fuel(UUID generator);
    }

    /**
     * Trusted slot owner only. Compare the complete input, loaded installation and authority
     * in the same non-yielding operation as removing one item. Verify the result under
     * ownership. No disk I/O here. A missing or uncertain result must never trigger a retry.
     */
    interface Owner extends Reader {
        Debit compareAndDebit(SlimeworksEnergyStore.DebitPermit permit);
    }

    /**
     * Owner thread, read only. Return the independently saved operation only if the
     * exact live slot (including an explicit empty result) still matches it under
     * exclusive ownership. No blocking loads or saves. Unknown or busy means null.
     */
    interface SavedOwner extends SlimeworksEnergyTopology.Reader {
        Debit savedDebit(UUID generator, int slot);
    }

    /** Historical evidence only. None of these values can resume an interrupted reservation. */
    sealed interface Evidence permits Plan, Debit, Credit {}

    /** The operation belongs to the plan. An empty slot is explicit, never an unavailable read. */
    record Debit(Plan plan, long revision, int remaining, String unitSha256) implements Evidence {
        Debit {
            if (revision != plan.input().revision() + 1 || remaining != plan.remainingItems() ||
                    !(remaining == 0 ? "" : plan.input().unitSha256()).equals(unitSha256))
                throw new IllegalArgumentException("Inconsistent fuel debit");
        }
    }

    /** Isolated, quarantined generator credit. Never a spendable component balance. */
    record Credit(Debit debit, long before, long units, long after) implements Evidence {
        Credit {
            var plan = debit.plan();
            if (before != plan.storedBefore() || units != plan.input().units() || after != plan.proposedAfter())
                throw new IllegalArgumentException("Wrong generator credit");
        }

        static Credit forDebit(Debit debit) {
            var plan = debit.plan();
            return new Credit(debit, plan.storedBefore(), plan.input().units(), plan.proposedAfter());
        }
    }

    record Plan(State before, UUID operation, long tick, Input input) implements Evidence {
        Plan {
            Objects.requireNonNull(operation);
            var node = before.nodes().get(input.generator());
            if (before.phase() != Phase.READY || !before.componentEpoch().equals(input.epoch()) ||
                    tick <= before.lastSettledTick() || before.storeRevision() > Long.MAX_VALUE - 2 ||
                    before.topologyRevision() == Long.MAX_VALUE || node == null || node.kind() != Kind.GENERATOR ||
                    input.units() > node.capacity() - node.stored())
                throw new IllegalArgumentException("Unusable fuel owner, tick or buffer");
        }

        long storedBefore() { return before.nodes().get(input.generator()).stored(); }
        long proposedAfter() { return storedBefore() + input.units(); }
        int remainingItems() { return input.count() - 1; }

        boolean current(Reader reader) {
            return current(reader, () -> input.equals(reader.fuel(input.generator())));
        }

        boolean matchesSaved(Debit recorded, SlimeworksEnergyTopology.Reader guarded,
                             SavedOwner owner, java.util.function.BooleanSupplier valid) {
            return equals(recorded.plan()) && current(guarded, () -> valid.getAsBoolean() &&
                    recorded.equals(owner.savedDebit(input.generator(), input.slot()))) && valid.getAsBoolean();
        }

        private boolean current(SlimeworksEnergyTopology.Reader reader, java.util.function.BooleanSupplier matches) {
            try {
                if (reader.revision() != before.topologyRevision() || !matches.getAsBoolean()) return false;
                var seed = Position.of(before.nodes().get(input.generator()));
                var observed = SlimeworksEnergyTopology.discover(seed, reader);
                return observed.status() == SlimeworksEnergyTopology.Status.COMPLETE &&
                        observed.revision() == before.topologyRevision() &&
                        observed.nodes().size() == before.nodes().size() &&
                        observed.nodes().stream().allMatch(n -> n.equals(before.nodes().get(n.installation()))) &&
                        matches.getAsBoolean() && reader.revision() == before.topologyRevision();
            } catch (RuntimeException unavailable) {
                return false;
            }
        }
    }

    /** Only a successful live observation can issue a submission. Inspection never does. */
    static final class Prepared {
        private final Plan plan;
        private final Object ownerKey;
        private enum Gate { FRESH, CANCELLED_BEFORE_WRITE, SUBMITTED, CHECKING, AUTHORIZING, DEBITING, CHECKING_SAVE, SAVED, CLOSED }
        private final AtomicReference<Gate> gate = new AtomicReference<>(Gate.FRESH);

        private Prepared(Plan plan, Object ownerKey) {
            this.plan = plan;
            this.ownerKey = ownerKey;
        }

        Plan plan() { return plan; }
        // Cancellation must never erase evidence that the worker won the claim race.
        void invalidate() {
            gate.updateAndGet(previous -> switch (previous) {
                case FRESH, CANCELLED_BEFORE_WRITE -> Gate.CANCELLED_BEFORE_WRITE;
                default -> Gate.CLOSED;
            });
        }
        boolean cancelledBeforeWrite() { return gate.get() == Gate.CANCELLED_BEFORE_WRITE; }
        boolean claim() { return gate.compareAndSet(Gate.FRESH, Gate.SUBMITTED); }
        boolean beginCheck(Object key) {
            return key == ownerKey && gate.compareAndSet(Gate.SUBMITTED, Gate.CHECKING);
        }
        boolean finishCheck(boolean debit) {
            return gate.compareAndSet(Gate.CHECKING, debit ? Gate.AUTHORIZING : Gate.CLOSED);
        }
        boolean claimDebit() { return gate.compareAndSet(Gate.AUTHORIZING, Gate.DEBITING); }
        void abandonDebit() { gate.compareAndSet(Gate.AUTHORIZING, Gate.CLOSED); }
        void abandonCheck() { gate.compareAndSet(Gate.CHECKING, Gate.CLOSED); }

        boolean confirmSave(Object key, Debit recorded, SlimeworksEnergyTopology.Reader guarded, SavedOwner owner) {
            if (key == null || key != ownerKey || recorded == null || !plan.equals(recorded.plan()) ||
                    !gate.compareAndSet(Gate.DEBITING, Gate.CHECKING_SAVE)) return false;
            try {
                return plan.matchesSaved(recorded, guarded, owner, () -> gate.get() == Gate.CHECKING_SAVE) &&
                        gate.compareAndSet(Gate.CHECKING_SAVE, Gate.SAVED);
            } finally {
                gate.compareAndSet(Gate.CHECKING_SAVE, Gate.CLOSED);
            }
        }

        boolean claimCredit() { return gate.compareAndSet(Gate.SAVED, Gate.CLOSED); }
    }

    static Optional<Prepared> prepare(State before, UUID operation, long tick, Input input, Reader live) {
        return prepare(before, operation, tick, input, live, null);
    }

    static Optional<Prepared> prepare(State before, UUID operation, long tick, Input input, Reader live,
                                      Object ownerKey) {
        if (before == null || operation == null || input == null || live == null) return Optional.empty();
        try {
            var plan = new Plan(before, operation, tick, input);
            return plan.current(live) ? Optional.of(new Prepared(plan, ownerKey)) : Optional.empty();
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    // Bind the intent to the entire preceding file, including its last payment history.
    static byte[] encode(Plan plan, byte[] checkpoint) throws IOException {
        return encode(plan, checkpoint, V2);
    }

    private static byte[] encode(Plan plan, byte[] checkpoint, int format) throws IOException {
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        writePlan(out, plan, format);
        out.write(digest(checkpoint));
        out.write(digest(bytes.toByteArray()));
        if (bytes.size() > MAX_BYTES) throw new IOException("Oversized fuel intent");
        return bytes.toByteArray();
    }

    // Fixed-size tile witness. Bind the same fields as SWF plus the physical
    // owner and ledger generation. A digest is not authorization or a save receipt.
    static byte[] slotMarker(Debit debit) throws IOException {
        var plan = debit.plan();
        var before = plan.before();
        var node = before.nodes().get(plan.input().generator());
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeInt(0x53574d01); // SWM v1
        writePlan(out, plan, V1); // Preserve existing world markers across file format changes.
        writeId(out, node.world());
        out.writeInt(node.x());
        out.writeInt(node.y());
        out.writeInt(node.z());
        out.writeLong(before.storeRevision());
        out.writeLong(before.topologyRevision());
        out.writeLong(debit.revision());
        return digest(bytes.toByteArray());
    }

    private static void writePlan(DataOutputStream out, Plan plan, int format) throws IOException {
        var fuel = plan.input();
        out.writeInt(format);
        writeId(out, plan.operation());
        out.writeLong(plan.tick());
        writeId(out, fuel.epoch());
        writeId(out, fuel.generator());
        out.writeInt(fuel.slot());
        out.writeLong(fuel.revision());
        out.writeInt(fuel.count());
        out.writeUTF(fuel.unitSha256());
        out.writeUTF(fuel.rule());
        out.writeLong(fuel.units());
        out.writeInt(plan.remainingItems());
        out.writeLong(plan.storedBefore());
        out.writeLong(plan.proposedAfter());
    }

    static boolean legacyIntent(byte[] bytes) {
        return bytes.length >= Integer.BYTES && java.nio.ByteBuffer.wrap(bytes).getInt() == V1;
    }

    // Decode the canonical prefix once. A torn or unknown suffix must never fall
    // back to a shorter, otherwise valid record.
    static Evidence inspectEvidence(byte[] bytes, State before, byte[] checkpoint) throws IOException {
        if (bytes.length > MAX_WITH_CREDIT) throw new IOException("Oversized fuel evidence");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int format = in.readInt();
            if (format != V1 && format != V2) throw new IOException("Not a fuel intent");
            UUID operation = readId(in);
            long tick = in.readLong();
            var input = new Input(readId(in), readId(in), in.readInt(), in.readLong(), in.readInt(),
                    in.readUTF(), in.readUTF(), in.readLong());
            var plan = new Plan(before, operation, tick, input);
            byte[] intent = encode(plan, checkpoint, format);
            int split = intent.length;
            if (bytes.length < split || !Arrays.equals(bytes, 0, split, intent, 0, split))
                throw new IOException("Inconsistent fuel intent");
            if (bytes.length == split) return plan;

            int end = split + DEBIT_BYTES;
            if (bytes.length != end && bytes.length != end + CREDIT_BYTES)
                throw new IOException("Incomplete or unexpected fuel evidence");
            var debit = new Debit(plan, input.revision() + 1, plan.remainingItems(),
                    plan.remainingItems() == 0 ? "" : input.unitSha256());
            if (!Arrays.equals(Arrays.copyOfRange(bytes, split, end), debitTrailer(debit, intent)))
                throw new IOException("Fuel debit does not match its intent");
            if (bytes.length == end) return debit;

            var credit = Credit.forDebit(debit);
            if (!Arrays.equals(Arrays.copyOfRange(bytes, end, bytes.length),
                    creditTrailer(credit, Arrays.copyOf(bytes, end))))
                throw new IOException("Fuel credit does not match its debit");
            return credit;
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid fuel intent", invalid);
        }
    }

    static Plan inspect(byte[] bytes, State before, byte[] checkpoint) throws IOException {
        if (inspectEvidence(bytes, before, checkpoint) instanceof Plan plan) return plan;
        throw new IOException("Expected only a fuel intent");
    }

    // SWD v1 follows the intact SWF intent. Every field is determined by the
    // exact one-item transition. No truncated suffix constitutes a receipt.
    private static final int DEBIT_BYTES = Integer.BYTES + Long.BYTES + Integer.BYTES + 32 + 32;
    static final int MAX_WITH_DEBIT = MAX_BYTES + DEBIT_BYTES;

    static byte[] debitTrailer(Debit debit, byte[] intent) throws IOException {
        var bytes = new ByteArrayOutputStream(DEBIT_BYTES);
        var out = new DataOutputStream(bytes);
        out.writeInt(0x53574401);
        out.writeLong(debit.revision());
        out.writeInt(debit.remaining());
        out.write(debit.remaining() == 0 ? new byte[32] : HexFormat.of().parseHex(debit.unitSha256()));
        out.write(digest(intent));
        return bytes.toByteArray();
    }

    static Debit inspectDebit(byte[] bytes, State before, byte[] checkpoint) throws IOException {
        if (inspectEvidence(bytes, before, checkpoint) instanceof Debit result) return result;
        throw new IOException("Expected a fuel debit receipt");
    }

    // SWC v1 commits the generator-only amount to the entire SWF + SWD prefix.
    private static final int CREDIT_BYTES = Integer.BYTES + 3 * Long.BYTES + 32;
    static final int MAX_WITH_CREDIT = MAX_WITH_DEBIT + CREDIT_BYTES;

    static byte[] creditTrailer(Credit credit, byte[] prefix) throws IOException {
        var bytes = new ByteArrayOutputStream(CREDIT_BYTES);
        var out = new DataOutputStream(bytes);
        out.writeInt(0x53574301);
        out.writeLong(credit.before());
        out.writeLong(credit.units());
        out.writeLong(credit.after());
        out.write(digest(prefix));
        return bytes.toByteArray();
    }

    static Credit inspectCredit(byte[] bytes, State before, byte[] checkpoint) throws IOException {
        if (inspectEvidence(bytes, before, checkpoint) instanceof Credit result) return result;
        throw new IOException("Expected a fuel credit receipt");
    }

    static String unitDigest(byte[] image) throws IOException {
        return HexFormat.of().formatHex(digest(image));
    }

    private static byte[] digest(byte[] bytes) throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException missing) {
            throw new IOException(missing);
        }
    }

    private static void writeId(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private static UUID readId(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }
}
