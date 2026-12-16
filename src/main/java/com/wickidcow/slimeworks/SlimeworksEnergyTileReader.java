package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.LongSupplier;

/**
 * Read-only Paper adapter for provisioned, idle dispenser carriers. Inactive.
 * The owner must supply a trusted immutable ledger snapshot and a nonblocking
 * epoch/installation authorization check. Neither a marker nor a matching
 * material by itself confers ownership. No store I/O on the server thread.
 */
final class SlimeworksEnergyTileReader implements SlimeworksEnergyTopology.Reader {
    private final World world;
    private final State ledger;
    private final LongSupplier generation;
    private final BiPredicate<UUID, Node> authorized;
    private final Map<Position, Node> indexed = new HashMap<>();

    SlimeworksEnergyTileReader(World world, State ledger, LongSupplier generation,
                              BiPredicate<UUID, Node> authorized) {
        this.world = Objects.requireNonNull(world);
        this.ledger = Objects.requireNonNull(ledger);
        this.generation = Objects.requireNonNull(generation);
        this.authorized = Objects.requireNonNull(authorized);
        for (Node node : ledger.nodes().values()) indexed.put(Position.of(node), node);
    }

    @Override public long revision() {
        if (!Bukkit.isPrimaryThread() || ledger.phase() == Phase.QUARANTINED ||
                Bukkit.getWorld(world.getUID()) != world) return -1;
        long observed = generation.getAsLong();
        return observed == ledger.topologyRevision() ? observed : -1;
    }

    @Override public Probe probe(Position pos) {
        if (!Bukkit.isPrimaryThread() || ledger.phase() == Phase.QUARANTINED ||
                !world.getUID().equals(pos.world()) || Bukkit.getWorld(pos.world()) != world)
            return Probe.unknown();
        Node expected = indexed.get(pos);
        if (pos.y() < world.getMinHeight() || pos.y() >= world.getMaxHeight())
            return expected == null ? Probe.empty() : Probe.unknown();

        int cx = pos.x() >> 4, cz = pos.z() >> 4;
        if (!accessible(cx, cz)) return Probe.unknown();
        // Check access again after the owner's callback, before fetching any block.
        if (expected != null && (!authorized.test(ledger.componentEpoch(), expected) ||
                !accessible(cx, cz))) return Probe.unknown();
        var block = world.getBlockAt(pos.x(), pos.y(), pos.z());
        if (block.getType() != Material.DISPENSER)
            return expected == null ? Probe.empty() : Probe.unknown();
        // Never silently truncate a component at an unindexed dispenser.
        if (expected == null || !PoweredTileOwnershipStore.matchesIdleInstallation(block, expected.installation()))
            return Probe.unknown();
        return Probe.node(expected);
    }

    private boolean accessible(int cx, int cz) {
        return Bukkit.getWorld(world.getUID()) == world && Bukkit.isOwnedByCurrentRegion(world, cx, cz)
                && world.isChunkLoaded(cx, cz);
    }
}
