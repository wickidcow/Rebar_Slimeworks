package com.wickidcow.slimeworks;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Original Slimeworks SW-EU tick settlement protocol (INACTIVE).
 *
 * The independent allocator and topology reader only plan energy movements.
 * This class binds those proposed movements to one server-owned component
 * epoch, a monotonically increasing store revision and an exact tick. Every
 * operation is a PURE projection, not a write, verified receipt or live power.
 *
 * The future durable owner store must persist PENDING before any debit and
 * durably CAS the entire resulting component before publishing READY. It must
 * authenticate inventory/source changes itself, not trust supplied evidence.
 * Never call blocking storage from a Paper or Folia tick/region thread.
 */
final class SlimeworksEnergyTickJournal {
    enum Phase { READY, PENDING, QUARANTINED }

    /** All node values, including installation UUID, location and limits,
     * are kept until a new authenticated observation replaces them. */
    record State(UUID componentEpoch, long storeRevision, long lastSettledTick,
                 long topologyRevision, Phase phase,
                 Map<UUID, SlimeworksEnergyNetwork.Node> nodes,
                 Intent pending) {
        // READY -> PENDING -> READY costs two durable revisions. A pending
        // reservation, a deferred attempt or a gap in server ticks earns no turn.
        long completedTransfers() { return storeRevision / 2; }

        State {
            Objects.requireNonNull(componentEpoch);
            Objects.requireNonNull(phase);
            Objects.requireNonNull(nodes);
            nodes = Map.copyOf(nodes);
            if (nodes.isEmpty() || nodes.size() > SlimeworksEnergyNetwork.MAX_COMPONENT_NODES ||
                    storeRevision < 0 || lastSettledTick < -1 || topologyRevision < 0 ||
                    ((phase == Phase.READY) != (pending == null)) ||
                    (phase == Phase.READY ? storeRevision % 2 != 0 : storeRevision % 2 != 1))
                throw new IllegalArgumentException("Invalid Slimeworks energy journal state");
            UUID world = null;
            var locations = new HashSet<String>();
            for (var e : nodes.entrySet()) {
                var node = Objects.requireNonNull(e.getValue());
                if (!e.getKey().equals(node.installation()) ||
                        (world != null && !world.equals(node.world())) ||
                        !locations.add(node.x() + ":" + node.y() + ":" + node.z()))
                    throw new IllegalArgumentException("Corrupt component ownership");
                world = node.world();
            }
            if (pending != null && (pending.storeRevision() != storeRevision - 1 ||
                    pending.tick() <= lastSettledTick ||
                    pending.topologyRevision() != topologyRevision ||
                    !pending.before().keySet().equals(nodes.keySet())))
                throw new IllegalArgumentException("Unreachable energy pending state");
        }
    }

    /**
     * The pending record preserves the complete immutable energy proposal.
     * It is *not* an authoritative debit receipt and cannot itself start work.
     */
    record Intent(long tick, long storeRevision, long topologyRevision,
                  Map<UUID, Long> before, Map<UUID, Long> after,
                  List<SlimeworksEnergyNetwork.Flow> movements,
                  List<SlimeworksEnergyNetwork.Admission> consumers,
                  long consumedUnits) {
        Intent {
            before = Map.copyOf(before);
            after = Map.copyOf(after);
            movements = List.copyOf(movements);
            consumers = List.copyOf(consumers);
            if (tick < 0 || storeRevision < 0 || topologyRevision < 0 ||
                    before.isEmpty() || before.size() > SlimeworksEnergyNetwork.MAX_COMPONENT_NODES ||
                    !before.keySet().equals(after.keySet()) ||
                    movements.isEmpty() ||
                    movements.size() > SlimeworksEnergyNetwork.MAX_OPERATIONS ||
                    consumers.size() > SlimeworksEnergyNetwork.MAX_COMPONENT_NODES ||
                    consumedUnits < 0)
                throw new IllegalArgumentException("Invalid proposed energy tick");
        }
    }

    /** One state change must be persisted with a full-store CAS before any
     * planned physical debit. This returned ticket mutates nothing. */
    record Ticket(State before, State pending) {
        Ticket {
            Objects.requireNonNull(before);
            Objects.requireNonNull(pending);
            if (before.phase() != Phase.READY || pending.phase() != Phase.PENDING ||
                    !before.componentEpoch().equals(pending.componentEpoch()) ||
                    pending.storeRevision() != before.storeRevision() + 1 ||
                    pending.lastSettledTick() != before.lastSettledTick() ||
                    !before.nodes().equals(pending.nodes()))
                throw new IllegalArgumentException("Inconsistent energy tick ticket");
        }
    }

    /**
     * A future owning implementation must obtain these exact facts from an
     * authenticated, durable settlement. A caller-constructed Evidence is
     * NEVER proof of durability or authority on its own.
     */
    record SettlementEvidence(UUID componentEpoch, long ticketRevision,
                              long tick, long newTopologyRevision,
                              Map<UUID, Long> actualBefore,
                              Map<UUID, Long> actualAfter, long actualConsumption) {
        SettlementEvidence {
            Objects.requireNonNull(componentEpoch);
            actualBefore = Map.copyOf(actualBefore);
            actualAfter = Map.copyOf(actualAfter);
        }
    }

    private SlimeworksEnergyTickJournal() {}

    /** Create only for a truly new, fully authenticated loaded component. */
    static State initialize(UUID freshComponentEpoch,
                            SlimeworksEnergyTopology.Snapshot initial) {
        Objects.requireNonNull(freshComponentEpoch);
        Objects.requireNonNull(initial);
        if (initial.status() != SlimeworksEnergyTopology.Status.COMPLETE)
            throw new IllegalArgumentException("Incomplete energy component cannot be owned");
        var nodes = index(initial.nodes());
        if (nodes.size() != initial.nodes().size())
            throw new IllegalArgumentException("Duplicate installation identity");
        return new State(freshComponentEpoch, 0, -1, initial.revision(),
                Phase.READY, nodes, null);
    }

    /**
     * Requires an independent preflight AND an exact fresh second observation.
     * An older tick, changed installation, stale buffer, unknown chunk, size
     * budget refusal or disallowed phase produces no ticket and no debit.
     */
    static Optional<Ticket> prepare(State current,
                                    SlimeworksEnergyPreflight.Candidate candidate,
                                    SlimeworksEnergyTopology.Reader liveReader) {
        if (current == null || candidate == null || liveReader == null ||
                current.phase() != Phase.READY ||
                current.storeRevision() > Long.MAX_VALUE - 2 ||
                current.topologyRevision() != candidate.snapshot().revision() ||
                candidate.tick() <= current.lastSettledTick() ||
                candidate.plan().status() != SlimeworksEnergyNetwork.Status.PLANNED ||
                SlimeworksEnergyPreflight.revalidate(candidate, liveReader) !=
                        SlimeworksEnergyPreflight.Freshness.CURRENT)
            return Optional.empty();

        try {
            var observed = index(candidate.snapshot().nodes());
            if (!current.nodes().equals(observed) ||
                    !SlimeworksEnergyAudit.accepts(candidate.snapshot().nodes(), candidate.plan()))
                return Optional.empty();
            var plan = candidate.plan();
            var intent = new Intent(candidate.tick(), current.storeRevision(),
                    candidate.snapshot().revision(), plan.before(), plan.after(),
                    plan.proposedFlows(), plan.admittedConsumers(), plan.consumedUnits());
            var pending = new State(current.componentEpoch(), current.storeRevision() + 1,
                    current.lastSettledTick(), current.topologyRevision(),
                    Phase.PENDING, current.nodes(), intent);
            return Optional.of(new Ticket(current, pending));
        } catch (RuntimeException invalid) {
            return Optional.empty();
        }
    }

    /**
     * PURE model of a successful authoritative settlement. Does not perform
     * the settlement, issue receipts, verify filesystem durability or CAS the
     * store. A persisted pending ticket and independent owner-authenticated
     * after-state evidence are prerequisites; absent/mismatched facts deny.
     */
    static Optional<State> projectAcknowledged(State persistedPending,
                                               Ticket ticket,
                                               SettlementEvidence evidence) {
        if (persistedPending == null || ticket == null || evidence == null ||
                !ticket.pending().equals(persistedPending) ||
                persistedPending.phase() != Phase.PENDING)
            return Optional.empty();
        try {
            var intent = persistedPending.pending();
            if (!persistedPending.componentEpoch().equals(evidence.componentEpoch()) ||
                    evidence.ticketRevision() != persistedPending.storeRevision() ||
                    intent.tick() != evidence.tick() ||
                    evidence.newTopologyRevision() <= persistedPending.topologyRevision() ||
                    !intent.before().equals(evidence.actualBefore()) ||
                    !intent.after().equals(evidence.actualAfter()) ||
                    intent.consumedUnits() != evidence.actualConsumption())
                return Optional.empty();

            var projected = new HashMap<UUID, SlimeworksEnergyNetwork.Node>();
            for (var entry : persistedPending.nodes().entrySet()) {
                var previous = entry.getValue();
                Long balance = evidence.actualAfter().get(entry.getKey());
                if (balance == null) return Optional.empty();
                var next = new SlimeworksEnergyNetwork.Node(previous.installation(),
                        previous.world(), previous.x(), previous.y(), previous.z(),
                        previous.kind(), balance, previous.capacity(),
                        previous.maxInput(), previous.maxOutput(),
                        previous.demand(), previous.priority());
                projected.put(entry.getKey(), next);
            }
            return Optional.of(new State(persistedPending.componentEpoch(),
                    persistedPending.storeRevision() + 1, intent.tick(),
                    evidence.newTopologyRevision(), Phase.READY, projected, null));
        } catch (RuntimeException invalid) {
            return Optional.empty();
        }
    }

    /**
     * Re-observe the entire component on its owner thread after the disk worker
     * reserved the transfer. This check can veto settlement, never authorize
     * physical work or replace the writer's own CAS.
     */
    static boolean stillCurrent(State reserved, Ticket ticket, SlimeworksEnergyTopology.Reader live) {
        if (reserved == null || ticket == null || live == null || reserved != ticket.pending() ||
                reserved.phase() != Phase.PENDING) return false;
        var seed = SlimeworksEnergyTopology.Position.of(reserved.nodes().values().iterator().next());
        var observed = SlimeworksEnergyTopology.discover(seed, live);
        return observed.status() == SlimeworksEnergyTopology.Status.COMPLETE &&
                observed.revision() == reserved.topologyRevision() &&
                observed.nodes().size() == reserved.nodes().size() &&
                observed.nodes().stream().allMatch(node -> node.equals(reserved.nodes().get(node.installation())));
    }

    /** Any uncertain or interrupted physical debit remains stopped. */
    static State onRestart(State state) {
        Objects.requireNonNull(state);
        if (state.phase() != Phase.PENDING) return state;
        return new State(state.componentEpoch(), state.storeRevision(),
                state.lastSettledTick(), state.topologyRevision(),
                Phase.QUARANTINED, state.nodes(), state.pending());
    }

    private static Map<UUID, SlimeworksEnergyNetwork.Node> index(
            List<SlimeworksEnergyNetwork.Node> nodes) {
        var indexed = new HashMap<UUID, SlimeworksEnergyNetwork.Node>();
        for (var node : nodes) {
            Objects.requireNonNull(node);
            if (indexed.putIfAbsent(node.installation(), node) != null)
                throw new IllegalArgumentException("Copied energy installation");
        }
        return indexed;
    }
}
