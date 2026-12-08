package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * Read-only, fail-closed authorization preflight for a future Rune transaction.
 * Not a listener, not a cached permission, and not an item debit. The caller
 * must still check native item identity, research, live hand, event ownership
 * and transaction invariants before changing anything. Paper primary thread
 * only until the complete interaction is verified on region-threaded servers.
 */
public final class VillagerRuneAuthorization {
    public static final String PERMISSION = "slimeworks.runes.villagers.use";
    private static boolean authorizing;

    private VillagerRuneAuthorization() {}

    public static boolean allows(PlayerInteractEntityEvent event, Logger logger) {
        if (!Bukkit.isPrimaryThread() || authorizing || event == null ||
                event.isCancelled() || event.getHand() != EquipmentSlot.HAND ||
                !(event.getRightClicked() instanceof Villager villager)) return false;

        authorizing = true;
        try {
            Player player = event.getPlayer();
            if (!eligible(event, player, villager)) return false;
            Location playerAt = player.getLocation().clone();
            Location targetAt = villager.getLocation().clone();
            if (!player.hasPermission(PERMISSION) ||
                    !unchanged(event, player, villager, playerAt, targetAt)) return false;

            var registration = uniqueLiveProvider();
            if (registration == null || !registration.getProvider().canReset(player, villager))
                return false;
            // Permission and service callbacks are plugin boundaries. Recheck
            // both policy identity and live admission after those callbacks.
            return player.hasPermission(PERMISSION) &&
                    unchanged(event, player, villager, playerAt, targetAt) &&
                    uniqueLiveProvider() == registration;
        } catch (RuntimeException failure) {
            Objects.requireNonNull(logger).warning("Slimeworks Villagers Rune protection check failed: " + failure);
            return false;
        } finally {
            authorizing = false;
        }
    }

    private static boolean eligible(PlayerInteractEntityEvent event, Player player, Villager villager) {
        if (event.isCancelled() || !player.isOnline() || player.isDead() ||
                VillagerCareerReset.inspect(villager) != VillagerCareerReset.Status.ELIGIBLE)
            return false;
        GameMode mode = player.getGameMode();
        return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) &&
                player.getWorld().equals(villager.getWorld());
    }

    private static boolean unchanged(PlayerInteractEntityEvent event, Player player, Villager villager,
                                     Location playerAt, Location targetAt) {
        return eligible(event, player, villager) && playerAt.equals(player.getLocation()) &&
                targetAt.equals(villager.getLocation());
    }

    private static RegisteredServiceProvider<VillagerRuneProtection> uniqueLiveProvider() {
        var registrations = Bukkit.getServicesManager().getRegistrations(VillagerRuneProtection.class);
        if (registrations.size() != 1) return null;
        var only = registrations.iterator().next();
        return only.getPlugin().isEnabled() ? only : null;
    }
}
