package com.wickidcow.slimeworks;

import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.Dispenser;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;

import static com.wickidcow.slimeworks.GridWorkshop.carriesCharge;

/** Keep charge on one save owner even after disarming, disconnecting or restarting. */
final class ChargedCapacitorGuard implements Listener {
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
        for (int i = 0; i < 9; i++) {
            if (carriesCharge(inventory.getItem(i))) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        var top = event.getView().getTopInventory();
        if (!dispenser(top)) return;
        var bag = event.getWhoClicked().getInventory();
        if (carriesCharge(event.getCurrentItem()) || carriesCharge(event.getCursor())
                || (event.getHotbarButton() >= 0 && carriesCharge(bag.getItem(event.getHotbarButton())))
                || (event.getClick() == ClickType.SWAP_OFFHAND && carriesCharge(bag.getItemInOffHand()))
                || (event.getAction() == InventoryAction.COLLECT_TO_CURSOR && containsCharge(top))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        var top = event.getView().getTopInventory();
        if (!dispenser(top)) return;
        for (int i = 0; i < 9; i++) {
            if (event.getRawSlots().contains(i) && (carriesCharge(event.getOldCursor())
                    || carriesCharge(top.getItem(i)) || carriesCharge(event.getNewItems().get(i)))) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(InventoryMoveItemEvent event) {
        if ((dispenser(event.getSource()) || dispenser(event.getDestination())) && carriesCharge(event.getItem()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dispense(BlockDispenseEvent event) {
        var block = event.getBlock();
        if (block.getType() == Material.DISPENSER && world.equals(block.getWorld().getUID())
                && carriesCharge(event.getItem())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakDispenser(BlockBreakEvent event) {
        var block = event.getBlock();
        if (block.getType() == Material.DISPENSER && world.equals(block.getWorld().getUID())
                && block.getState(false) instanceof Dispenser tile && tile.getLootTable() == null
                && containsCharge(tile.getInventory())) event.setCancelled(true);
    }
}
