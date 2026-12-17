package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.Inventory;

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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        // The source may already be air and absent from the affected list.
        Position source = position(event.getBlock());
        index.blockChanged(source);
        index.explosion(source.world(), event.blockList(), SlimeworksEnergyLifecycle::position);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        index.explosion(event.getLocation().getWorld().getUID(), event.blockList(), SlimeworksEnergyLifecycle::position);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    @SuppressWarnings("deprecation")
    public void onExtend(BlockPistonExtendEvent event) {
        Position base = position(event.getBlock());
        // Length-only events can build the entire list in getBlocks(). Bound that path first.
        int length = event.getLength();
        if (length < 0 || length > SlimeworksEnergyIndex.MAX_PISTON_BLOCKS) {
            index.worldUnavailable(base.world());
            return;
        }
        var step = event.getDirection();
        index.piston(base, false, step.getModX(), step.getModY(), step.getModZ(),
                event.getBlocks(), SlimeworksEnergyLifecycle::position);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) {
        var step = event.getDirection();
        index.piston(position(event.getBlock()), true, step.getModX(), step.getModY(), step.getModZ(),
                event.getBlocks(), SlimeworksEnergyLifecycle::position);
    }

    // These notifications veto a proposal even if the same stack reappears.
    // They neither cancel vanilla actions nor infer how many items moved.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTransfer(InventoryMoveItemEvent event) {
        if (!index.watchingInventories()) return;
        touched(event.getSource());
        touched(event.getDestination());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (index.watchingInventories()) touched(event.getInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (!index.watchingInventories()) return;
        index.inventoryChanged(position(event.getBlock()));
    }

    private void touched(Inventory inventory) {
        if (inventory.getType() != InventoryType.DISPENSER) return;
        var location = inventory.getLocation();
        if (location != null && location.isWorldLoaded())
            index.inventoryChanged(new Position(location.getWorld().getUID(),
                    location.getBlockX(), location.getBlockY(), location.getBlockZ()));
    }

    private void changed(Block block) {
        index.blockChanged(position(block));
    }

    private static Position position(Block block) {
        return new Position(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }
}
