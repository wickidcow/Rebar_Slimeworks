package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicesManager;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * Candidate event listener. Not installed by the ordinary plugin yet.
 * A merge needs explicit permission, Rebar item-use approval AND a live
 * protection service. No default-allow path, including for operators.
 */
public final class RainbowSlabMergeListener implements Listener {
    public static final String PERMISSION = "slimeworks.rainbow.merge";
    private final Logger logger;

    public RainbowSlabMergeListener(Logger logger) {
        this.logger = Objects.requireNonNull(logger);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        attempt(event);
    }

    public RainbowSlabMergeInteraction.Result attempt(PlayerInteractEvent event) {
        return RainbowSlabMergeInteraction.attempt(event, (player, block, before, after) -> {
            if (!(BlockStorage.get(block) instanceof RainbowShapeBlock shape) ||
                    shape.family().carrier() != Material.STONE_SLAB ||
                    !player.hasPermission(PERMISSION) ||
                    !Research.canPlayerUse(player, shape.getKey(), false)) return false;

            ServicesManager services = Bukkit.getServicesManager();
            var registration = uniqueLiveProvider(services);
            if (registration == null) return false;
            boolean allowed = registration.getProvider().canMerge(player, block, before, after);
            if (!allowed) return false;

            // Do not act on approval from a removed, replaced or disabled
            // provider. No priority-based fallback can hide a second policy.
            var current = uniqueLiveProvider(services);
            return current == registration && player.hasPermission(PERMISSION) &&
                    Research.canPlayerUse(player, shape.getKey(), false);
        }, logger);
    }

    private static RegisteredServiceProvider<RainbowSlabMergeProtection> uniqueLiveProvider(
            ServicesManager services) {
        var registrations = services.getRegistrations(RainbowSlabMergeProtection.class);
        if (registrations.size() != 1) return null;
        var only = registrations.iterator().next();
        return only.getPlugin().isEnabled() ? only : null;
    }
}
