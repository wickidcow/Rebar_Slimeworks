package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation;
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
 * Inactive single-reservation Paper adapter. Only the native fixture registers it.
 * Observe event coordinates without reading tiles, fetching chunks or waiting on disk.
 * A live owner still needs continuous generation tracking and explicit invalidation
 * before non-event mutations. Do not register one listener per live component.
 */
final class SlimeworksEnergyLifecycle implements Listener {
    private static final int MAX_PLACEMENTS = 16;
    private final Reservation reservation;

    SlimeworksEnergyLifecycle(Reservation reservation) {
        this.reservation = Objects.requireNonNull(reservation);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUnload(WorldUnloadEvent event) {
        reservation.worldUnavailable(event.getWorld().getUID());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        var chunk = event.getChunk();
        reservation.chunkUnavailable(event.getWorld().getUID(), chunk.getX(), chunk.getZ());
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
                reservation.worldUnavailable(event.getBlockPlaced().getWorld().getUID());
                return;
            }
            for (var state : states) {
                reservation.blockChanged(new Position(state.getWorld().getUID(),
                        state.getX(), state.getY(), state.getZ()));
            }
        }
    }

    private void changed(Block block) {
        reservation.blockChanged(new Position(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ()));
    }
}
