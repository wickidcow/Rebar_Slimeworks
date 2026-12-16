package com.wickidcow.slimeworks.nativetest;

import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import static com.wickidcow.slimeworks.nativetest.ProductionInternals.*;

/** Synthetic SW-EU balances on real, freshly authenticated dispenser tiles. No disk or item writes. */
final class EnergyTileNativeChecks {
    private static final Class<?> NODE = type("SlimeworksEnergyNetwork$Node");
    private static final Class<?> KIND = type("SlimeworksEnergyNetwork$Kind");
    private static final Class<?> POSITION = type("SlimeworksEnergyTopology$Position");
    private static final Class<?> READER = type("SlimeworksEnergyTopology$Reader");
    private static final Class<?> JOURNAL = type("SlimeworksEnergyTickJournal");
    private static final Class<?> STATE = type("SlimeworksEnergyTickJournal$State");
    private static final Class<?> PHASE = type("SlimeworksEnergyTickJournal$Phase");
    private static final Class<?> TICKET = type("SlimeworksEnergyTickJournal$Ticket");

    private EnergyTileNativeChecks() {}

    static BooleanSupplier verify(Block source, UUID sourceId, Block load, UUID loadId) {
        UUID epoch = UUID.randomUUID();
        var nodes = Map.of(sourceId, node(source, sourceId, true), loadId, node(load, loadId, false));
        Object state = construct(STATE, new Class<?>[]{UUID.class, long.class, long.class, long.class,
                        PHASE, Map.class, type("SlimeworksEnergyTickJournal$Intent")},
                epoch, 0L, -1L, 7L, constant(PHASE, "READY"), nodes, null);
        var allowed = new AtomicBoolean(true);
        var version = new AtomicLong(7);
        BiPredicate<UUID, Object> permits = (id, node) ->
                allowed.get() && epoch.equals(id) && nodes.containsValue(node);
        Object reader = construct(type("SlimeworksEnergyTileReader"),
                new Class<?>[]{World.class, STATE, LongSupplier.class, BiPredicate.class},
                source.getWorld(), state, (LongSupplier) version::get, permits);
        Object seed = invokeStatic(POSITION, "of", new Class<?>[]{NODE}, nodes.get(sourceId));
        Object proposal = invokeStatic(type("SlimeworksEnergyPreflight"), "propose",
                new Class<?>[]{POSITION, READER, long.class}, seed, reader, 1L);
        Object candidate = invoke(proposal, "candidate", new Class<?>[0]);
        if (candidate == null) throw new AssertionError("Loaded energy pair refused: " + proposal);
        var prepared = (Optional<?>) invokeStatic(JOURNAL, "prepare",
                new Class<?>[]{STATE, candidate.getClass(), READER}, state, candidate, reader);
        Object ticket = prepared.orElseThrow(() -> new AssertionError("No idle-tile proposal"));
        Object pending = invoke(ticket, "pending", new Class<?>[0]);
        BooleanSupplier current = () -> (boolean) invokeStatic(JOURNAL, "stillCurrent",
                new Class<?>[]{STATE, TICKET, READER}, pending, ticket, reader);
        if (!current.getAsBoolean()) throw new AssertionError("Idle energy pair changed");
        allowed.set(false);
        if (current.getAsBoolean()) throw new AssertionError("Revoked owner accepted");
        allowed.set(true);
        version.incrementAndGet();
        if (current.getAsBoolean()) throw new AssertionError("Stale topology accepted");
        // A separate reader with the original generation tests physical replacement
        // independently of the generation guard.
        Object physical = construct(type("SlimeworksEnergyTileReader"),
                new Class<?>[]{World.class, STATE, LongSupplier.class, BiPredicate.class},
                source.getWorld(), pending, (LongSupplier) () -> 7L, permits);
        BooleanSupplier unchanged = () -> (boolean) invokeStatic(JOURNAL, "stillCurrent",
                new Class<?>[]{STATE, TICKET, READER}, pending, ticket, physical);
        if (!unchanged.getAsBoolean()) throw new AssertionError("Pending tile pair lost its owner");

        // Probe an ungenerated, distant chunk directly. Never create it for the test.
        var world = source.getWorld();
        int x = -1_000_001, z = 1_000_001;
        if (world.isChunkLoaded(x >> 4, z >> 4)) throw new AssertionError("Expected unloaded probe");
        Object far = construct(POSITION, new Class<?>[]{UUID.class, int.class, int.class, int.class},
                world.getUID(), x, source.getY(), z);
        Object probe = invoke(physical, "probe", new Class<?>[]{POSITION}, far);
        if (!"UNKNOWN".equals(invoke(probe, "presence", new Class<?>[0]).toString()) ||
                world.isChunkLoaded(x >> 4, z >> 4)) throw new AssertionError("Unloaded energy probe was unsafe");
        return unchanged;
    }

    private static Object node(Block block, UUID id, boolean generator) {
        return construct(NODE, new Class<?>[]{UUID.class, UUID.class, int.class, int.class, int.class,
                        KIND, long.class, long.class, long.class, long.class, long.class, int.class},
                id, block.getWorld().getUID(), block.getX(), block.getY(), block.getZ(),
                constant(KIND, generator ? "GENERATOR" : "CONSUMER"),
                generator ? 10L : 0L, generator ? 20L : 0L, 0L, generator ? 6L : 0L, generator ? 0L : 5L, 0);
    }

    private static Object constant(Class<?> type, String name) {
        for (Object value : type.getEnumConstants()) if (name.equals(value.toString())) return value;
        throw new AssertionError("Missing enum member " + name);
    }
}
