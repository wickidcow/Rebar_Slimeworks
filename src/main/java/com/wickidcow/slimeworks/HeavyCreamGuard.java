package com.wickidcow.slimeworks;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/** Heavy Cream is an ingredient despite its snowball carrier. */
public final class HeavyCreamGuard implements Listener {
    private static final NamespacedKey CREAM = new NamespacedKey("slimeworks", "heavy_cream");

    private static boolean cream(ItemStack stack) {
        return stack != null && stack.getType() == Material.SNOWBALL &&
                RebarItem.isRebarItem(stack, CREAM);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (cream(event.getItem())) event.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onLaunch(PlayerLaunchProjectileEvent event) {
        if (cream(event.getItemStack())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDispense(BlockDispenseEvent event) {
        if (event.getBlock().getType() == Material.DISPENSER && cream(event.getItem()))
            event.setCancelled(true);
    }
}
