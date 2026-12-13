package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import java.util.logging.Logger;

/** Explicitly enabled, fail-closed main-hand interaction boundary. */
public final class StormStaffListener implements Listener {
    private final StormStaffCharge charge;
    private final StormStaffDamage damage;

    public StormStaffListener(SlimeworksItems items, Logger logger) {
        if (!items.stormStaffEnabled()) throw new IllegalArgumentException("Storm Staff disabled");
        charge = new StormStaffCharge(items.stormStaffTemplate(), logger);
        damage = new StormStaffDamage(charge, logger);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getHand() != EquipmentSlot.HAND ||
                event.useItemInHand() == Event.Result.DENY ||
                (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK))
            return;
        var item = event.getItem();
        if (!StormStaffCharge.reserved(item)) return;
        // Do not hijack a denied interaction, interactive block, or foreign event item.
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK &&
                (event.useInteractedBlock() == Event.Result.DENY ||
                 event.getClickedBlock() == null || !StaffTerrain.allowed(event.getClickedBlock().getType()))) return;
        event.setCancelled(true);
        try {
            if (charge.remaining(item) < 1 ||
                    !item.equals(event.getPlayer().getInventory().getItemInMainHand())) return;
            damage.attemptAimed(event.getPlayer());
        } finally {
            event.setCancelled(true);
        }
    }
}
