package com.wickidcow.slimeworks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * ORIGINAL Slimeworks Core energy allocation policy, independent of Rebar's
 * ElectricityManager and of all Slimefun classes. One bounded, already-loaded
 * connected component is supplied by a future authenticated world adapter.
 *
 * Units are exact integer Slimeworks energy units per admitted server tick.
 * Generators offer previously produced, owned BUFFER ENERGY, never unlimited
 * free watts; fuel generation and persistence require separate receipts.
 * Proposals perform no Bukkit calls, world search, power creation, inventory
 * write, ticket grant, scheduler work or state mutation. A future durable
 * owner/CAS must validate each proposal before any physical energy transfer.
 * No AC/DC conversions or external power interoperability are active.
 */
final class SlimeworksEnergyNetwork {
    static final int MAX_COMPONENT_NODES = 256;
    static final int MAX_OPERATIONS = 8192;
    static final long MAX_UNITS = 1_000_000_000_000_000L;

    enum Kind { CABLE, GENERATOR, CAPACITOR, CONSUMER }
    enum Status { PLANNED, NO_WORK, UNKNOWN_TOPOLOGY, INVALID_TOPOLOGY, TOO_LARGE, BUDGET_EXCEEDED }

    /** A stable installation identifier is mandatory. Positions alone are not
     * ownership: equal-material replacement must get a new installation UUID.
     * maxInput/maxOutput are per tick, NOT energy per second (no rate mixing).
     * Generator stored is energy already produced by a separate committed step.
     */
    record Node(UUID installation, UUID world, int x, int y, int z, Kind kind,
                long stored, long capacity, long maxInput, long maxOutput,
                long demand, int priority) {
        Node {
            Objects.requireNonNull(installation, "installation");
            Objects.requireNonNull(world, "world");
            Objects.requireNonNull(kind, "kind");
            if (x < -30_000_000 || x > 30_000_000 || z < -30_000_000 || z > 30_000_000 ||
                    y < -4096 || y > 4096 || priority < 0 || priority > 1000 ||
                    stored < 0 || stored > MAX_UNITS || capacity < 0 || capacity > MAX_UNITS ||
                    maxInput < 0 || maxInput > MAX_UNITS || maxOutput < 0 || maxOutput > MAX_UNITS ||
                    demand < 0 || demand > MAX_UNITS || stored > capacity)
                throw new IllegalArgumentException("Invalid Slimeworks energy node bounds");
            boolean valid = switch (kind) {
                case CABLE -> stored == 0 && capacity == 0 && maxInput == 0 && maxOutput == 0 && demand == 0;
                case GENERATOR -> capacity > 0 && maxInput == 0 && maxOutput > 0 && demand == 0;
                case CAPACITOR -> capacity > 0 && maxInput > 0 && maxOutput > 0 && demand == 0;
                case CONSUMER -> stored == 0 && capacity == 0 && maxInput == 0 &&
                        maxOutput == 0 && demand > 0;
            };
            if (!valid) throw new IllegalArgumentException("Invalid role-specific energy state");
        }
    }

    record Flow(UUID fromInstallation, UUID toInstallation, long energyUnits) {
        Flow {
            Objects.requireNonNull(fromInstallation);
            Objects.requireNonNull(toInstallation);
            if (fromInstallation.equals(toInstallation) || energyUnits <= 0)
                throw new IllegalArgumentException("Invalid proposed energy movement");
        }
    }

    /** Admission is a read-only *proposal*, NOT an energy debit receipt. */
    record Admission(UUID consumerInstallation, long cost) {
        Admission {
            Objects.requireNonNull(consumerInstallation);
            if (cost <= 0) throw new IllegalArgumentException("Invalid machine demand");
        }
    }

    record Plan(Status status, Map<UUID, Long> before, Map<UUID, Long> after,
                List<Flow> proposedFlows, List<Admission> admittedConsumers,
                long consumedUnits, int examinedNodes) {
        Plan {
            Objects.requireNonNull(status);
            before = Map.copyOf(before);
            after = Map.copyOf(after);
            proposedFlows = List.copyOf(proposedFlows);
            admittedConsumers = List.copyOf(admittedConsumers);
            if (consumedUnits < 0 || examinedNodes < 0 || examinedNodes > MAX_COMPONENT_NODES)
                throw new IllegalArgumentException("Invalid energy proposal totals");
        }
    }

    private record Position(int x, int y, int z) {}
    private static final Comparator<Node> ID_ORDER = Comparator.comparing(n -> n.installation().toString());
    private SlimeworksEnergyNetwork() {}

    /**
     * Caller is responsible for an authenticated, already-loaded topology
     * snapshot and strictly monotonic tick. A false completeness flag, stale
     * owner, or oversize/fragmented snapshot cannot authorize any transfer.
     * Only face-connected cables/nodes participate; no world/chunk access.
     */
    static Plan propose(List<Node> nodes, long tick, boolean completeLoadedSnapshot) {
        if (!completeLoadedSnapshot) return refused(Status.UNKNOWN_TOPOLOGY, 0);
        if (nodes == null || tick < 0) return refused(Status.INVALID_TOPOLOGY, 0);
        if (nodes.size() > MAX_COMPONENT_NODES) return refused(Status.TOO_LARGE, 0);
        if (nodes.isEmpty()) return refused(Status.NO_WORK, 0);

        var positions = new HashMap<Position, Node>(nodes.size() * 2);
        var installations = new HashSet<UUID>(nodes.size() * 2);
        UUID world = null;
        for (Node node : nodes) {
            if (node == null || (world != null && !world.equals(node.world())) ||
                    !installations.add(node.installation()) ||
                    positions.putIfAbsent(new Position(node.x(), node.y(), node.z()), node) != null)
                return refused(Status.INVALID_TOPOLOGY, nodes.size());
            world = node.world();
        }
        if (!oneConnectedComponent(nodes.get(0), positions))
            return refused(Status.INVALID_TOPOLOGY, nodes.size());

        var generators = new ArrayList<Node>();
        var capacitors = new ArrayList<Node>();
        var consumers = new ArrayList<Node>();
        var balances = new LinkedHashMap<UUID, Long>();
        for (Node node : nodes) {
            balances.put(node.installation(), node.stored());
            switch (node.kind()) {
                case GENERATOR -> generators.add(node);
                case CAPACITOR -> capacitors.add(node);
                case CONSUMER -> consumers.add(node);
                case CABLE -> { }
            }
        }
        generators.sort(ID_ORDER);
        capacitors.sort(ID_ORDER);
        consumers.sort(Comparator.comparingInt(Node::priority).thenComparing(ID_ORDER));
        var ordered = rotatedWithinPriority(consumers, tick);
        var after = new LinkedHashMap<>(balances);
        var spentOutput = new HashMap<UUID, Long>();
        var dischargedCapacitors = new HashSet<UUID>();
        var moves = new ArrayList<Flow>();
        var funded = new ArrayList<Admission>();
        long consumed = 0;
        int examined = 0;

        // Fully funded consumers may debit multiple sources. A failed trial
        // must leave ALL producer/capacitor balances untouched.
        var supply = new ArrayList<Node>(generators.size() + capacitors.size());
        supply.addAll(generators);
        supply.addAll(capacitors);
        for (Node consumer : ordered) {
            long remaining = consumer.demand();
            var trialBalances = new LinkedHashMap<>(after);
            var trialOutput = new HashMap<>(spentOutput);
            var trialMoves = new ArrayList<Flow>();
            var trialDischarged = new HashSet<UUID>();
            for (Node source : supply) {
                if (++examined > MAX_OPERATIONS) return refused(Status.BUDGET_EXCEEDED, nodes.size());
                long used = trialOutput.getOrDefault(source.installation(), 0L);
                long outputRoom = source.maxOutput() - used;
                long fromStorage = trialBalances.get(source.installation());
                long taken = Math.min(remaining, Math.min(outputRoom, fromStorage));
                if (taken <= 0) continue;
                trialBalances.put(source.installation(), fromStorage - taken);
                trialOutput.put(source.installation(), used + taken);
                trialMoves.add(new Flow(source.installation(), consumer.installation(), taken));
                if (source.kind() == Kind.CAPACITOR) trialDischarged.add(source.installation());
                remaining -= taken;
                if (remaining == 0) break;
            }
            if (remaining != 0) continue;
            after = trialBalances;
            spentOutput = trialOutput;
            moves.addAll(trialMoves);
            dischargedCapacitors.addAll(trialDischarged);
            funded.add(new Admission(consumer.installation(), consumer.demand()));
            consumed += consumer.demand(); // <= 256 * MAX_UNITS, cannot overflow long
        }

        // ONLY previously buffered generator energy charges capacitors. A
        // capacitor discharged in this cycle cannot be recharged in it;
        // this disallows same-cycle feedback and double-use of energy.
        for (Node capacitor : capacitors) {
            if (dischargedCapacitors.contains(capacitor.installation())) continue;
            long room = Math.min(capacitor.capacity() - after.get(capacitor.installation()),
                    capacitor.maxInput());
            for (Node generator : generators) {
                if (++examined > MAX_OPERATIONS) return refused(Status.BUDGET_EXCEEDED, nodes.size());
                if (room == 0) break;
                long outputRoom = generator.maxOutput() - spentOutput.getOrDefault(generator.installation(), 0L);
                long offered = Math.min(room, Math.min(outputRoom, after.get(generator.installation())));
                if (offered <= 0) continue;
                after.put(generator.installation(), after.get(generator.installation()) - offered);
                after.put(capacitor.installation(), after.get(capacitor.installation()) + offered);
                spentOutput.put(generator.installation(), spentOutput.getOrDefault(generator.installation(), 0L) + offered);
                moves.add(new Flow(generator.installation(), capacitor.installation(), offered));
                room -= offered;
            }
        }
        if (moves.isEmpty()) return new Plan(Status.NO_WORK, balances, balances, List.of(), List.of(), 0, nodes.size());
        long beforeTotal = 0, afterTotal = 0;
        for (Node node : nodes) {
            beforeTotal += balances.get(node.installation());
            afterTotal += after.get(node.installation());
        }
        if (beforeTotal - afterTotal != consumed)
            throw new IllegalStateException("Internal energy conservation invariant broken");
        return new Plan(Status.PLANNED, balances, after, moves, funded, consumed, nodes.size());
    }

    private static Plan refused(Status status, int inspected) {
        return new Plan(status, Map.of(), Map.of(), List.of(), List.of(), 0, inspected);
    }

    private static boolean oneConnectedComponent(Node start, Map<Position, Node> nodes) {
        var seen = new HashSet<Position>();
        var queue = new ArrayDeque<Position>();
        Position first = new Position(start.x(), start.y(), start.z());
        seen.add(first);
        queue.add(first);
        while (!queue.isEmpty()) {
            var p = queue.removeFirst();
            Position[] neighbors = {new Position(p.x() + 1, p.y(), p.z()),
                    new Position(p.x() - 1, p.y(), p.z()), new Position(p.x(), p.y() + 1, p.z()),
                    new Position(p.x(), p.y() - 1, p.z()), new Position(p.x(), p.y(), p.z() + 1),
                    new Position(p.x(), p.y(), p.z() - 1)};
            for (Position pos : neighbors) {
                if (nodes.containsKey(pos) && seen.add(pos)) queue.add(pos);
            }
        }
        return seen.size() == nodes.size();
    }

    /** Rotate *only* equal-priority peers; stable ID ordering within each tier
     * plus a caller-owned tick prevents a permanently starved first item. */
    private static List<Node> rotatedWithinPriority(List<Node> sorted, long tick) {
        var result = new ArrayList<Node>(sorted.size());
        for (int begin = 0; begin < sorted.size();) {
            int end = begin + 1;
            while (end < sorted.size() && sorted.get(end).priority() == sorted.get(begin).priority()) end++;
            int length = end - begin;
            int offset = (int) (tick % length);
            for (int i = 0; i < length; i++) result.add(sorted.get(begin + (offset + i) % length));
            begin = end;
        }
        return result;
    }
}
