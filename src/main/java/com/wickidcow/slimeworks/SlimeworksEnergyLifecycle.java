package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;

import java.util.Objects;

/**
 * Inactive shared Paper adapter. Only the native fixture registers it.
 * Observe event coordinates without reading tiles, fetching chunks or waiting on disk.
 * A live owner still needs continuous generation tracking and explicit invalidation
 * before non-event mutations.
 */
final class SlimeworksEnergyLifecycle implements Listener {
    private static final int MAX_PLACEMENTS = 16;
    private final SlimeworksEnergyIndex index;

    SlimeworksEnergyLifecycle(SlimeworksEnergyIndex index) {
        this.index = Objects.requireNonNull(index);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUnload(WorldUnloadEvent event) {
        index.worldUnavailable(event.getWorld().getUID());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        var chunk = event.getChunk();
        index.chunkUnavailable(event.getWorld().getUID(), chunk.getX(), chunk.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        changed(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!event.canBuild()) return;
        changed(event.getBlockPlaced());
        if (event instanceof BlockMultiPlaceEvent multi) {
            var states = multi.getReplacedBlockStates();
            if (states.size() > MAX_PLACEMENTS) {
                // Never accept a truncated event or walk an arbitrarily large list.
                index.worldUnavailable(event.getBlockPlaced().getWorld().getUID());
                return;
            }
            for (var state : states) {
                index.blockChanged(new Position(state.getWorld().getUID(),
                        state.getX(), state.getY(), state.getZ()));
            }
        }
    }

    private void changed(Block block) {
        index.blockChanged(new Position(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ()));
    }
}
