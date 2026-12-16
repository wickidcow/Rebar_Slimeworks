package com.wickidcow.slimeworks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Inactive, bounded discovery contract for the original Slimeworks energy network. */
final class SlimeworksEnergyTopology {
    static final int MAX_PROBES = 1 + 6 * SlimeworksEnergyNetwork.MAX_COMPONENT_NODES;
    enum Status { COMPLETE, EMPTY, UNKNOWN, INVALID, TOO_LARGE, STALE }
    enum Presence { EMPTY, NODE, UNKNOWN }

    record Position(UUID world, int x, int y, int z) {
        Position { Objects.requireNonNull(world); }
        static Position of(SlimeworksEnergyNetwork.Node node) {
            return new Position(node.world(), node.x(), node.y(), node.z());
        }
        private List<Position> neighbors() {
            return List.of(new Position(world, x+1, y, z), new Position(world, x-1, y, z),
                    new Position(world, x, y+1, z), new Position(world, x, y-1, z),
                    new Position(world, x, y, z+1), new Position(world, x, y, z-1));
        }
        private boolean validSeed() {
            return x >= -30_000_000 && x <= 30_000_000 &&
                    z >= -30_000_000 && z <= 30_000_000 && y >= -4096 && y <= 4096;
        }
    }

    record Probe(Presence presence, SlimeworksEnergyNetwork.Node node) {
        Probe {
            Objects.requireNonNull(presence);
            if ((presence == Presence.NODE) != (node != null))
                throw new IllegalArgumentException("Inconsistent topology observation");
        }
        static Probe empty() { return new Probe(Presence.EMPTY, null); }
        static Probe unknown() { return new Probe(Presence.UNKNOWN, null); }
        static Probe node(SlimeworksEnergyNetwork.Node node) { return new Probe(Presence.NODE, node); }
    }

    /**
     * Future owner-thread reader MUST check loaded status before touching a
     * world position, never force-load, authenticate installation IDs, and
     * return UNKNOWN for unloaded, denied or ambiguous observations.
     * EMPTY means positively known absence, including out-of-world positions.
     * Revision must monotonically change on relevant topology, availability,
     * ownership and balance mutations; no ABA reset on unload.
     */
    interface Reader {
        long revision();
        Probe probe(Position position);
    }

    record Snapshot(Status status, long revision, List<SlimeworksEnergyNetwork.Node> nodes, int probes) {
        Snapshot {
            Objects.requireNonNull(status);
            nodes = List.copyOf(nodes);
            if (probes < 0 || probes > MAX_PROBES ||
                    nodes.size() > SlimeworksEnergyNetwork.MAX_COMPONENT_NODES ||
                    (status == Status.COMPLETE ? nodes.isEmpty() || revision < 0 :
                            !nodes.isEmpty() || revision != -1))
                throw new IllegalArgumentException("Invalid topology snapshot");
        }
    }

    private SlimeworksEnergyTopology() {}

    /** No partial component on uncertain boundary; COMPLETE still needs commit-time CAS. */
    static Snapshot discover(Position seed, Reader reader) {
        if (seed == null || reader == null || !seed.validSeed()) return reject(Status.INVALID, 0);
        int probes = 0;
        try {
            long revision = reader.revision();
            if (revision < 0) return reject(Status.UNKNOWN, 0);
            var queue = new ArrayDeque<Position>();
            var visited = new HashSet<Position>();
            var installations = new HashSet<UUID>();
            var nodes = new ArrayList<SlimeworksEnergyNetwork.Node>();
            queue.add(seed);
            visited.add(seed);
            while (!queue.isEmpty()) {
                var position = queue.removeFirst();
                if (probes == MAX_PROBES) return reject(Status.TOO_LARGE, probes);
                probes++;
                var observed = reader.probe(position);
                if (observed == null || observed.presence() == Presence.UNKNOWN)
                    return reject(Status.UNKNOWN, probes);
                if (observed.presence() == Presence.EMPTY) continue;
                var node = observed.node();
                if (!position.equals(Position.of(node)) || !installations.add(node.installation()))
                    return reject(Status.INVALID, probes);
                if (nodes.size() == SlimeworksEnergyNetwork.MAX_COMPONENT_NODES)
                    return reject(Status.TOO_LARGE, probes);
                nodes.add(node);
                for (var neighbor : position.neighbors()) {
                    if (visited.add(neighbor)) queue.addLast(neighbor);
                }
            }
            if (reader.revision() != revision) return reject(Status.STALE, probes);
            if (nodes.isEmpty()) return reject(Status.EMPTY, probes);
            return new Snapshot(Status.COMPLETE, revision, nodes, probes);
        } catch (RuntimeException unavailable) {
            return reject(Status.UNKNOWN, probes);
        }
    }

    private static Snapshot reject(Status status, int probes) {
        return new Snapshot(status, -1, List.of(), probes);
    }
}
