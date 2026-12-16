package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Inactive single-item fuel intent. Neither a fuel debit nor spendable energy. */
final class SlimeworksEnergyFuel {
    private static final int MAGIC = 0x53574601; // SWF v1, never an installable SWE checkpoint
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

    record Plan(State before, UUID operation, long tick, Input input) {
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
            try {
                if (reader.revision() != before.topologyRevision() ||
                        !input.equals(reader.fuel(input.generator()))) return false;
                var seed = Position.of(before.nodes().get(input.generator()));
                var observed = SlimeworksEnergyTopology.discover(seed, reader);
                return observed.status() == SlimeworksEnergyTopology.Status.COMPLETE &&
                        observed.revision() == before.topologyRevision() &&
                        observed.nodes().size() == before.nodes().size() &&
                        observed.nodes().stream().allMatch(n -> n.equals(before.nodes().get(n.installation()))) &&
                        input.equals(reader.fuel(input.generator())) && reader.revision() == before.topologyRevision();
            } catch (RuntimeException unavailable) {
                return false;
            }
        }
    }

    /** Only a successful live observation can issue a submission. Inspection never does. */
    static final class Prepared {
        private final Plan plan;
        private final Object ownerKey;
        private enum Gate { FRESH, CANCELLED_BEFORE_WRITE, SUBMITTED, CHECKING, CLOSED }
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
        boolean finishCheck() { return gate.compareAndSet(Gate.CHECKING, Gate.CLOSED); }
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
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        var fuel = plan.input();
        out.writeInt(MAGIC);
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
        out.write(digest(checkpoint));
        out.write(digest(bytes.toByteArray()));
        if (bytes.size() > MAX_BYTES) throw new IOException("Oversized fuel intent");
        return bytes.toByteArray();
    }

    static Plan inspect(byte[] bytes, State before, byte[] checkpoint) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("Oversized fuel intent");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != MAGIC) throw new IOException("Not a fuel intent");
            UUID operation = readId(in);
            long tick = in.readLong();
            var input = new Input(readId(in), readId(in), in.readInt(), in.readLong(), in.readInt(),
                    in.readUTF(), in.readUTF(), in.readLong());
            var plan = new Plan(before, operation, tick, input);
            if (!Arrays.equals(bytes, encode(plan, checkpoint))) throw new IOException("Inconsistent fuel intent");
            return plan;
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid fuel intent", invalid);
        }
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
