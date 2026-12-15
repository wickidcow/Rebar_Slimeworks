package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.persistence.PersistentDataContainer;

import java.util.List;

/**
 * Inactive safety adapter for a future powered-machine lifecycle.
 *
 * NOT registered with Bukkit until the powered-machine lifecycle and
 * reconciliation path are approved. It never creates, clears, decodes or
 * migrates a claim. The existence of EITHER marker (even with unknown type
 * or malformed value) blocks destructive/mutating paths; a stale or partial
 * claim is not an invitation to treat the inventory as vanilla.
 *
 * Event handlers are synchronous and inspect only already-loaded blocks.
 * No world scans, chunk loads, scheduler, power nodes or retained state.
 */
final class PoweredMachineLifecycleGuard implements Listener {
    private static final NamespacedKey INSTALLATION =
            new NamespacedKey("slimeworks", "powered_installation_v1");
    private static final NamespacedKey CLAIM =
            new NamespacedKey("slimeworks", "powered_intake_claim_v1");

    enum Disposition { ORDINARY, PROTECTED, UNAVAILABLE }

    static Disposition inspect(Block block) {
        if (block == null || !Bukkit.isPrimaryThread()) return Disposition.UNAVAILABLE;
        var world = block.getWorld();
        if (!world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4))
            return Disposition.UNAVAILABLE;
        return inspectState(block.getState());
    }

    /** Accept a snapshot from BlockPlaceEvent before the old PDC is erased. */
    private static Disposition inspectState(BlockState state) {
        if (!(state instanceof TileState tile)) return Disposition.ORDINARY;
        PersistentDataContainer pdc = tile.getPersistentDataContainer();
        return pdc.has(INSTALLATION) || pdc.has(CLAIM)
                ? Disposition.PROTECTED : Disposition.ORDINARY;
    }

    /**
     * Shared live-gameplay boundary: never treat a reserved powered tile as a
     * plain manual crafting/processing Dispenser. Even unknown/wrong-typed
     * PDC data must stop the manual recipe before any inventory mutation.
     * Verify again immediately before writing; no chunk load or scan.
     */
    static boolean permitsManualDispenser(Block block) {
        if (block == null || !Bukkit.isPrimaryThread() ||
                !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) ||
                block.getType() != Material.DISPENSER) return false;
        return inspectState(block.getState()) == Disposition.ORDINARY;
    }

    private static boolean guarded(Block block) {
        return inspect(block) != Disposition.ORDINARY;
    }

    private static boolean guarded(Inventory inventory) {
        if (inventory == null || !Bukkit.isPrimaryThread()) return true;
        // Do not inspect or traverse other inventories, or any unloaded chunk.
        try {
            return inventory.getHolder(false) instanceof BlockInventoryHolder holder &&
                    guarded(holder.getBlock());
        } catch (RuntimeException invalidHolder) {
            return true;
        }
    }

    /** Future active powered machines must refuse any ordinary item drop. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (guarded(event.getBlock())) {
            event.setDropItems(false);
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        // A plugin might propose replacing an occupied tile. Check the old
        // state, not just the newly placed block which may have no marker.
        if (inspectState(event.getBlockReplacedState()) != Disposition.ORDINARY ||
                guarded(event.getBlockPlaced())) event.setCancelled(true);
    }

    /** Redstone must not dispense reserved or unfinished inputs. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
    }

    /** A player may not open and edit an unfinished escrow through vanilla UI. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction().isRightClick() && event.getClickedBlock() != null &&
                guarded(event.getClickedBlock())) {
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (guarded(event.getView().getTopInventory())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (guarded(event.getView().getTopInventory())) event.setCancelled(true);
    }

    /** Both hopper extraction and insertion are refused for owned tiles. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(InventoryMoveItemEvent event) {
        if (guarded(event.getSource()) || guarded(event.getDestination()))
            event.setCancelled(true);
    }

    /** Remove reserved tiles from explosion block lists before drops spawn. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
        else event.blockList().removeIf(PoweredMachineLifecycleGuard::guarded);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        event.blockList().removeIf(PoweredMachineLifecycleGuard::guarded);
    }

    /** A piston must not relocate the tile without its installation owner. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (blockedMovement(event.getBlocks())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (blockedMovement(event.getBlocks())) event.setCancelled(true);
    }

    private static boolean blockedMovement(List<Block> blocks) {
        for (Block block : blocks) if (guarded(block)) return true;
        return false;
    }
}
