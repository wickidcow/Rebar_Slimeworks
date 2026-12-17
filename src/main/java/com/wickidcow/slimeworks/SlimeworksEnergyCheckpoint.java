package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Intent;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Versioned single-component SW-EU image. Reconstruct the retained transfers
 * from one starting state and preserve the most recent allocation in full.
 * A change to allocation policy or the binary layout requires a new version.
 */
final class SlimeworksEnergyCheckpoint {
    private static final int V1 = 0x53574501; // Rotation by admission tick, read only
    private static final int V2 = 0x53574502; // Rotation by completed transfers
    private static final int V3 = 0x53574503; // V2 rotation with a bounded replay window
    static final int MAX_TRANSFERS = 8;
    // 256 nodes, 8192 flows (40 bytes each), 256 admissions, header and 7 prior turns.
    static final int MAX_BYTES = 384 * 1024;

    private SlimeworksEnergyCheckpoint() {}

    static byte[] initial(State state) throws IOException {
        return initial(state, V2);
    }

    private static byte[] initial(State state, int format) throws IOException {
        if (state.phase() != Phase.READY || state.storeRevision() != 0 || state.lastSettledTick() != -1)
            throw new IOException("Not a fresh component");
        var plan = SlimeworksEnergyNetwork.propose(List.copyOf(state.nodes().values()), 0, true);
        if (!SlimeworksEnergyAudit.accepts(List.copyOf(state.nodes().values()), plan))
            throw new IOException("Unusable initial topology");
        return encode(format, state, null, -1, List.of());
    }

    // A constructed ticket is not authority. Recompute the exact deterministic
    // allocation from the stored owner image, including priority and versioned peer rotation.
    static Ticket canonical(State before, long tick) throws IOException {
        return canonical(before, tick, V2);
    }

    private static Ticket canonical(State before, long tick, int format) throws IOException {
        if (before.phase() != Phase.READY || tick <= before.lastSettledTick() ||
                before.storeRevision() > Long.MAX_VALUE - 2 || before.topologyRevision() == Long.MAX_VALUE)
            throw new IOException("Stale or exhausted energy component");
        var nodes = List.copyOf(before.nodes().values());
        long turn = format == V1 ? tick : before.completedTransfers();
        var plan = SlimeworksEnergyNetwork.propose(nodes, turn, true);
        if (plan.status() != SlimeworksEnergyNetwork.Status.PLANNED ||
                !SlimeworksEnergyAudit.accepts(nodes, plan))
            throw new IOException("Unpayable energy allocation");
        var intent = new Intent(tick, before.storeRevision(), before.topologyRevision(),
                plan.before(), plan.after(), plan.proposedFlows(), plan.admittedConsumers(), plan.consumedUnits());
        return new Ticket(before, new State(before.componentEpoch(), before.storeRevision() + 1,
                before.lastSettledTick(), before.topologyRevision(), Phase.PENDING, before.nodes(), intent));
    }

    static State settled(Ticket ticket, long revision) throws IOException {
        var pending = ticket.pending();
        var intent = pending.pending();
        var evidence = new SlimeworksEnergyTickJournal.SettlementEvidence(pending.componentEpoch(),
                pending.storeRevision(), intent.tick(), revision, intent.before(), intent.after(), intent.consumedUnits());
        return SlimeworksEnergyTickJournal.projectAcknowledged(pending, ticket, evidence)
                .orElseThrow(() -> new IOException("Invalid energy settlement"));
    }

    static byte[] transfer(Ticket ticket, long revision) throws IOException {
        return transfer(ticket, revision, List.of());
    }

    // Only the oldest starting state is serialized. Keeping the bounded starting
    // snapshots here lets the writer slide the window without running old plans.
    record Step(State before, int policy, long tick, long topologyAfter) {}

    static List<Step> extend(List<Step> prior, Ticket ticket, long topologyAfter) {
        return extend(prior, ticket, topologyAfter, V2);
    }

    private static List<Step> extend(List<Step> prior, Ticket ticket, long topologyAfter, int policy) {
        var steps = new ArrayList<>(prior);
        if (steps.size() == MAX_TRANSFERS - 1) steps.removeFirst();
        steps.add(new Step(ticket.before(), policy, ticket.pending().pending().tick(), topologyAfter));
        return List.copyOf(steps);
    }

    static byte[] transfer(Ticket ticket, long revision, List<Step> prior) throws IOException {
        return encode(prior.isEmpty() ? V2 : V3, ticket.before(), ticket.pending().pending(), revision, prior);
    }

    private static byte[] encode(int format, State latest, Intent intent, long revision, List<Step> prior)
            throws IOException {
        if (prior.size() >= MAX_TRANSFERS) throw new IOException("Oversized transfer history");
        State before = prior.isEmpty() ? latest : prior.getFirst().before();
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeInt(format);
        uuid(out, before.componentEpoch());
        out.writeLong(before.storeRevision());
        out.writeLong(before.lastSettledTick());
        out.writeLong(before.topologyRevision());
        out.writeLong(intent == null ? -1 : intent.tick());
        out.writeLong(revision); // -1 until settled
        out.writeInt(before.nodes().size());
        if (format == V3) {
            out.writeByte(prior.size());
            for (var step : prior) {
                out.writeInt(step.policy());
                out.writeLong(step.tick());
                out.writeLong(step.topologyAfter());
            }
        }
        for (var node : new TreeMap<>(before.nodes()).values()) {
            uuid(out, node.installation());
            uuid(out, node.world());
            out.writeInt(node.x()); out.writeInt(node.y()); out.writeInt(node.z());
            out.writeUTF(node.kind().name());
            out.writeLong(node.stored()); out.writeLong(node.capacity());
            out.writeLong(node.maxInput()); out.writeLong(node.maxOutput());
            out.writeLong(node.demand()); out.writeInt(node.priority());
        }
        if (intent != null) writeAllocation(out, intent);
        try {
            out.write(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
        } catch (NoSuchAlgorithmException missing) {
            throw new IOException(missing);
        }
        if (bytes.size() > MAX_BYTES) throw new IOException("Oversized component");
        return bytes.toByteArray();
    }

    // Shared by SWE v1/v2/v3 and SWR v2. Balances follow installation UUID order.
    static void writeAllocation(DataOutputStream out, Intent intent) throws IOException {
        for (long balance : new TreeMap<>(intent.after()).values()) out.writeLong(balance);
        out.writeLong(intent.consumedUnits());
        out.writeInt(intent.movements().size());
        for (var move : intent.movements()) {
            uuid(out, move.fromInstallation());
            uuid(out, move.toInstallation());
            out.writeLong(move.energyUnits());
        }
        out.writeInt(intent.consumers().size());
        for (var payment : intent.consumers()) {
            uuid(out, payment.consumerInstallation());
            out.writeLong(payment.cost());
        }
    }

    // Only for images just encoded or fully validated by decode. A copied
    // trailer alone cannot establish that the payload is authentic.
    static byte[] digestOfValidatedImage(byte[] image) {
        return Arrays.copyOfRange(image, image.length - 32, image.length);
    }

    static State restore(byte[] image, UUID epoch) throws IOException {
        return decode(image, epoch).current();
    }

    // Initial and quarantined images cannot contribute a new completed turn.
    record Decoded(State current, Ticket transfer, int policy, List<Step> prior) {
        List<Step> completed() {
            if (transfer == null || current.phase() != Phase.READY) return prior;
            return extend(prior, transfer, current.topologyRevision(), policy);
        }

        State atRevision(long floor) throws IOException {
            if (current.storeRevision() == floor) return current;
            if (transfer != null) {
                if (transfer.before().storeRevision() == floor) return transfer.before();
                if (transfer.pending().storeRevision() == floor) return transfer.pending();
            }
            for (var step : prior) {
                if (step.before().storeRevision() == floor) return step.before();
                if (step.before().storeRevision() + 1 == floor)
                    return canonical(step.before(), step.tick(), step.policy()).pending();
            }
            throw new IOException("Pinned revision predates retained transfer history");
        }
    }

    private record Turn(int policy, long tick, long topologyAfter) {}

    private static List<Turn> readTurns(DataInputStream in) throws IOException {
        int count = in.readUnsignedByte();
        if (count == 0 || count >= MAX_TRANSFERS) throw new IOException("Invalid transfer history length");
        var turns = new ArrayList<Turn>(count);
        for (int i = 0; i < count; i++) {
            int policy = in.readInt();
            // Only the first retained turn can come from a v1 file.
            if (policy != V2 && !(i == 0 && policy == V1)) throw new IOException("Unknown allocation policy");
            turns.add(new Turn(policy, in.readLong(), in.readLong()));
        }
        return turns;
    }

    static Decoded decode(byte[] image, UUID epoch) throws IOException {
        if (image.length > MAX_BYTES) throw new IOException("Oversized checkpoint");
        try (var in = new DataInputStream(new ByteArrayInputStream(image))) {
            int format = in.readInt();
            if ((format != V1 && format != V2 && format != V3) || !epoch.equals(uuid(in)))
                throw new IOException("Wrong format or epoch");
            long store = in.readLong(), last = in.readLong(), topology = in.readLong();
            long tick = in.readLong(), revision = in.readLong();
            int count = in.readInt();
            if (count < 1 || count > SlimeworksEnergyNetwork.MAX_COMPONENT_NODES)
                throw new IOException("Invalid component size");
            if (format == V3 && tick == -1) throw new IOException("Missing current transfer");
            List<Turn> turns = format == V3 ? readTurns(in) : List.of();
            var nodes = new HashMap<UUID, Node>();
            for (int i = 0; i < count; i++) {
                UUID id = uuid(in);
                var node = new Node(id, uuid(in), in.readInt(), in.readInt(), in.readInt(),
                        Kind.valueOf(in.readUTF()), in.readLong(), in.readLong(), in.readLong(),
                        in.readLong(), in.readLong(), in.readInt());
                if (nodes.put(id, node) != null) throw new IOException("Duplicate installation");
            }
            var before = new State(epoch, store, last, topology, Phase.READY, nodes, null);
            // Replay in memory only. Each next balance, revision and rotation
            // follows from the previous canonical settlement, never a supplied delta.
            var prior = new ArrayList<Step>(turns.size());
            for (var turn : turns) {
                var past = canonical(before, turn.tick(), turn.policy());
                prior.add(new Step(before, turn.policy(), turn.tick(), turn.topologyAfter()));
                before = settled(past, turn.topologyAfter());
            }
            int policy = format == V1 ? V1 : V2;
            byte[] expected;
            State result;
            Ticket ticket = null;
            if (tick == -1) {
                expected = initial(before, format);
                result = before;
            } else {
                ticket = canonical(before, tick, policy);
                expected = encode(format, before, ticket.pending().pending(), revision, prior);
                result = revision == -1 ? SlimeworksEnergyTickJournal.onRestart(ticket.pending())
                        : settled(ticket, revision);
            }
            // Never allocate from untrusted flow counts. Compare every byte of
            // the canonical plan, balances and digest before returning a state.
            if (!Arrays.equals(image, expected)) throw new IOException("Inconsistent energy checkpoint");
            return new Decoded(result, ticket, policy, List.copyOf(prior));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid energy checkpoint", invalid);
        }
    }

    private static void uuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private static UUID uuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }
}
