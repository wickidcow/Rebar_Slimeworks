package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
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
        if (!Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_AIR ||
                event.getHand() != EquipmentSlot.HAND ||
                event.useItemInHand() == Event.Result.DENY) return;
        ItemStack held = event.getItem();
        if (held == null || !template.isSimilar(held) || held.getAmount() < 1 ||
                held.getAmount() > held.getMaxStackSize()) return;
        event.setCancelled(true);
        if (!NativeMenuGuard.tryEnter()) return;
        try {
            ItemStack expected = held.clone();
            var player = event.getPlayer();
            if (!player.isOnline() || player.getGameMode() == GameMode.SPECTATOR ||
                    !player.hasPermission("slimeworks.enderbackpack.use") ||
                    !Research.canPlayerUse(player, new NamespacedKey("slimeworks", "ender_backpack"), false)) return;
            var ender = player.getEnderChest();
            if (!player.isOnline() || player.getGameMode() == GameMode.SPECTATOR ||
                    !expected.equals(player.getInventory().getItemInMainHand())) return;
            // InventoryOpenEvent remains under ordinary server/plugin control.
            // No inventory contents are copied or written by this addon.
            player.openInventory(ender);
        } finally {
            NativeMenuGuard.leave();
            event.setCancelled(true);
        }
    }
}
