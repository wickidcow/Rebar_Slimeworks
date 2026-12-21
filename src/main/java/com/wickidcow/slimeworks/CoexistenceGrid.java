package com.wickidcow.slimeworks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;

/** Horizontal bus. One shared inventory at the source, no remote inventory writes or saved credits. */
record CoexistenceGrid(Point source, Map<Point, Part> parts, int loads) {
    static final int MAX_PARTS = 24;
    static final int MAX_LOADS = 4;
    enum Part {
        EMPTY, SOURCE, CABLE, LOAD, CRUSHER, GRINDER, SAW, PRESS, COMPRESSOR, WASHER, JUICER, SMELTERY, PANNING;
        boolean load() { return this != EMPTY && this != SOURCE && this != CABLE; }
    }

    Part machine() {
        return parts.values().stream().filter(Part::load).findFirst().orElseThrow();
    }

    boolean touches(int x, int z) {
        for (Point p : parts.keySet()) if (p.x >> 4 == x && p.z >> 4 == z) return true;
        return false;
    }
    record Point(int x, int y, int z) {
        boolean sameChunk(Point other) { return x >> 4 == other.x >> 4 && z >> 4 == other.z >> 4; }
    }

    CoexistenceGrid {
        parts = Map.copyOf(parts);
    }

    static CoexistenceGrid trace(Point start, Function<Point, Part> read) {
        if (read.apply(start) != Part.SOURCE) return null;
        var seen = new HashMap<Point, Part>();
        var queue = new ArrayDeque<Point>();
        seen.put(start, Part.SOURCE);
        queue.add(start);
        int loads = 0;
        Part machine = null;
        while (!queue.isEmpty()) {
            Point p = queue.remove();
            for (int i = 0; i < 4; i++) {
                Point next = new Point(p.x + (i == 0 ? 1 : i == 1 ? -1 : 0), p.y,
                        p.z + (i == 2 ? 1 : i == 3 ? -1 : 0));
                // Unknown neighbours cannot be assumed to be empty.
                if (seen.containsKey(next)) continue;
                Part part = read.apply(next);
                if (part == Part.EMPTY) continue;
                if (part == null || part == Part.SOURCE || seen.size() >= MAX_PARTS) return null;
                if (part.load()) {
                    if (machine != null && machine != part) return null;
                    machine = part;
                    if (p.equals(start) || ++loads > MAX_LOADS) return null;
                } else queue.add(next);
                seen.put(next, part);
            }
        }
        return loads == 0 ? null : new CoexistenceGrid(start, seen, loads);
    }

    /** A proposal only. Fuel is charged in the same local commit as ingredients and results. */
    boolean funded(UUID world) {
        long cost = ElectricFurnace.COST * CoexistencePower.BATCH;
        if (cost != ElectricFurnace.COAL_UNITS || loads < 1 || loads > MAX_LOADS) return false;
        long total = loads * cost;
        List<Node> nodes = new ArrayList<>();
        UUID generator = new UUID(0, 1);
        nodes.add(new Node(generator, world, source.x, source.y, source.z,
                Kind.GENERATOR, total, total, 0, total, 0, 0));
        for (var entry : parts.entrySet()) {
            Point p = entry.getKey();
            if (p.equals(source)) continue;
            boolean load = entry.getValue().load();
            nodes.add(new Node(new UUID(0, nodes.size() + 1), world, p.x, p.y, p.z,
                    load ? Kind.CONSUMER : Kind.CABLE, 0, 0, 0, 0, load ? cost : 0, 0));
        }
        var plan = SlimeworksEnergyNetwork.propose(nodes, 0, true);
        return plan.status() == SlimeworksEnergyNetwork.Status.PLANNED && plan.consumedUnits() == total
                && plan.admittedConsumers().size() == loads && plan.after().get(generator) == 0L;
    }
}
