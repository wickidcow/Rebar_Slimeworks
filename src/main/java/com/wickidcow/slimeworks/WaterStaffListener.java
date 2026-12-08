package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Reusable self-extinguishing staff; no scans, tick tasks or inventory writes. */
public final class WaterStaffListener implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("slimeworks", "staff_elemental_water");
    // Paper primary-thread only; across listener instances.
    private static boolean active;
    private final ItemStack template;

    public WaterStaffListener(SlimeworksItems items) {
        template = items.waterStaff();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getHand() != EquipmentSlot.HAND ||
                event.useItemInHand() == Event.Result.DENY) return;
        StaffTerrain surface = null;
        if (event.getAction() != Action.RIGHT_CLICK_AIR) {
            if (event.getAction() != Action.RIGHT_CLICK_BLOCK ||
                    event.useInteractedBlock() == Event.Result.DENY) return;
            surface = StaffTerrain.capture(event.getClickedBlock());
            if (surface == null) return;
        }
        ItemStack held = event.getItem();
        if (held == null || held.getAmount() < 1 || held.getAmount() > held.getMaxStackSize() ||
                !template.isSimilar(held)) return;
        event.setCancelled(true);
        if (active) return;
        active = true;
        try {
            ItemStack expected = held.clone();
            Player player = event.getPlayer();
            if (!eligible(player) || !expected.equals(player.getInventory().getItemInMainHand()) ||
                    !StaffTerrain.current(surface, player) ||
                    !player.hasPermission("slimeworks.staff.water.use") ||
                    !Research.canPlayerUse(player, ID, false)) return;
            if (!eligible(player) || !expected.equals(player.getInventory().getItemInMainHand()) ||
                    !StaffTerrain.current(surface, player)) return;
            if (player.getFireTicks() > 0) player.setFireTicks(0);
        } finally {
            active = false;
            event.setCancelled(true);
        }
    }

    private static boolean eligible(Player player) {
        var mode = player.getGameMode();
        return player.isOnline() && !player.isDead() &&
                (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE);
    }
}
