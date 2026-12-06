package com.wickidcow.slimeworks;

import org.bukkit.GameMode;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Opens the player's existing native Ender Chest, never a copied inventory. */
public final class EnderBackpackListener implements Listener {
    private final ItemStack template;

    public EnderBackpackListener(SlimeworksItems items) {
        this.template = items.enderBackpack();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        // Air-only use intentionally does not override a block interaction,
        // another machine's handler, or a protected block placement.
        if (event.getAction() != Action.RIGHT_CLICK_AIR || event.getHand() != EquipmentSlot.HAND ||
                event.useItemInHand() == Event.Result.DENY) return;
        ItemStack held = event.getItem();
        if (held == null || !template.isSimilar(held) || held.getAmount() < 1 ||
                held.getAmount() > held.getMaxStackSize()) return;
        var player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR ||
                !player.hasPermission("slimeworks.enderbackpack.use") ||
                !held.equals(player.getInventory().getItemInMainHand())) return;
        event.setCancelled(true);
        // InventoryOpenEvent remains under ordinary server/plugin control.
        player.openInventory(player.getEnderChest());
    }
}
