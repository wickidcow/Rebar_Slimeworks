package com.wickidcow.slimeworks;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Hopper;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;

import static com.wickidcow.slimeworks.GridWorkshop.carriesCharge;

/** Keep charge on one save owner even after disarming, disconnecting or restarting. */
final class ChargedCapacitorGuard implements Listener {
    private static final int MAX_BLAST_BLOCKS = 4096;
    private static final int MAX_BLAST_DISPENSERS = 64;
    private final UUID world;

    ChargedCapacitorGuard(UUID world) {
        this.world = world;
    }

    private boolean dispenser(Inventory inventory) {
        if (inventory.getType() != InventoryType.DISPENSER) return false;
        var location = inventory.getLocation();
        return location != null && location.getWorld() != null && world.equals(location.getWorld().getUID());
    }

    private static boolean containsCharge(Inventory inventory) {
        int size = inventory.getSize();
        if (size > 9) return true; // Unexpected replacement for a five- or nine-slot container.
        if (inventory.isEmpty()) return false;
        for (int i = 0; i < size; i++) {
            if (carriesCharge(inventory.getItem(i))) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        var top = event.getView().getTopInventory();
        if (!dispenser(top)) return;
        // A charged batch and its ordinary output have the same save owner.
        // A second viewer must not change it. A sole viewer may still supply ingredients.
        if (containsCharge(top)) {
            boolean topSlot = event.getRawSlot() >= 0 && event.getRawSlot() < top.getSize();
            boolean deposit = switch (event.getAction()) {
                case PLACE_ALL, PLACE_ONE, PLACE_SOME -> true;
                default -> false;
            };
            if ((topSlot && !deposit) || event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                    || (top.getViewers().size() > 1 && (topSlot
                    || event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY))) {
                event.setCancelled(true);
                return;
            }
        }
        var bag = event.getWhoClicked().getInventory();
        if (carriesCharge(event.getCurrentItem()) || carriesCharge(event.getCursor())
                || (event.getHotbarButton() >= 0 && carriesCharge(bag.getItem(event.getHotbarButton())))
                || (event.getClick() == ClickType.SWAP_OFFHAND && carriesCharge(bag.getItemInOffHand()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        var top = event.getView().getTopInventory();
        if (!dispenser(top)) return;
        for (int i = 0; i < 9; i++) {
            if (event.getRawSlots().contains(i) && ((top.getViewers().size() > 1 && containsCharge(top))
                    || carriesCharge(event.getOldCursor())
                    || carriesCharge(top.getItem(i)) || carriesCharge(event.getNewItems().get(i)))) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // Paper may skip InventoryMoveItemEvent. A search cannot deny an individual
    // slot, so keep the whole charged dispenser out of both lookup directions.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void search(HopperInventorySearchEvent event) {
        var candidate = event.getInventory();
        if (candidate == null || candidate.getType() != InventoryType.DISPENSER) return;
        var location = candidate.getLocation();
        if (location == null || location.getWorld() == null || !world.equals(location.getWorld().getUID())) return;
        if (!location.isChunkLoaded()) {
            event.setInventory(null);
            return;
        }
        if (!(candidate.getHolder(false) instanceof Dispenser tile) || tile.getLootTable() != null) return;
        if (containsCharge(candidate)) {
            event.setInventory(null);
            return;
        }
        if (event.getContainerType() != HopperInventorySearchEvent.ContainerType.DESTINATION) return;
        // A previously displaced charge must not enter a second dispenser.
        var block = event.getBlock();
        if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                || (block.getState(false) instanceof Hopper hopper && hopper.getLootTable() == null
                && containsCharge(hopper.getInventory()))) event.setInventory(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(InventoryMoveItemEvent event) {
        if ((dispenser(event.getSource()) && (containsCharge(event.getSource()) || carriesCharge(event.getItem())))
                || (dispenser(event.getDestination()) && carriesCharge(event.getItem())))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dispense(BlockDispenseEvent event) {
        var block = event.getBlock();
        if (block.getType() == Material.DISPENSER && world.equals(block.getWorld().getUID())
                && (carriesCharge(event.getItem()) || holdsCharge(block))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakDispenser(BlockBreakEvent event) {
        var block = event.getBlock();
        if (world.equals(block.getWorld().getUID()) && block.getType() == Material.DISPENSER
                && holdsCharge(block)) event.setCancelled(true);
    }

    private static boolean holdsCharge(Block block) {
        return block.getState(false) instanceof Dispenser tile && tile.getLootTable() == null
                && containsCharge(tile.getInventory());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void blockExplosion(BlockExplodeEvent event) {
        if (!world.equals(event.getBlock().getWorld().getUID())) return;
        event.setCancelled(true);
        if (protect(event.blockList())) event.setCancelled(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void entityExplosion(EntityExplodeEvent event) {
        if (!world.equals(event.getLocation().getWorld().getUID())) return;
        event.setCancelled(true);
        if (protect(event.blockList())) event.setCancelled(false);
    }

    // Paper drops container contents without a player break. Examine only the
    // supplied targets and never leave a partially reviewed blast enabled.
    private boolean protect(List<Block> targets) {
        if (targets.size() > MAX_BLAST_BLOCKS) return false;
        int dispensers = 0;
        var keep = new HashSet<Block>();
        for (Block block : targets) {
            var level = block.getWorld();
            if (!world.equals(level.getUID()) || !level.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4))
                return false;
            if (block.getType() != Material.DISPENSER) continue;
            if (++dispensers > MAX_BLAST_DISPENSERS) return false;
            if (holdsCharge(block)) keep.add(block);
        }
        if (!keep.isEmpty()) targets.removeIf(keep::contains);
        return true;
    }
}
