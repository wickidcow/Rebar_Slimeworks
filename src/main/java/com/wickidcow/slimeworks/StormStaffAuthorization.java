package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Monster;
import org.bukkit.plugin.RegisteredServiceProvider;
import java.util.logging.Logger;

/** Fail-closed, primary-thread-only area preflight. Never creates lightning or debits a staff. */
public final class StormStaffAuthorization {
    public static final String PERMISSION = "slimeworks.staff.storm.use";
    private static boolean active;
    private StormStaffAuthorization() {}

    public static boolean allows(Player player, Location expectedTarget, Logger logger) {
        return authorize(player, null, expectedTarget, logger);
    }

    public static boolean allowsDamage(Player player, Monster victim, Location expectedTarget, Logger logger) {
        if (victim == null) return false;
        return authorize(player, victim, expectedTarget, logger);
    }

    private static boolean authorize(Player player, Monster victim, Location expectedTarget, Logger logger) {
        if (!Bukkit.isPrimaryThread() || active || player == null || expectedTarget == null) return false;
        active = true;
        try {
            if (!eligible(player)) return false;
            Location position = player.getLocation().clone();
            Location eye = player.getEyeLocation().clone();
            Location target = expectedTarget.clone();
            var mode = player.getGameMode();
            if (!player.hasPermission(PERMISSION) || !stable(player, position, eye, mode)) return false;
            var impact = resolve(eye, target);
            if (impact == null) return false;
            Location victimAt = victim == null ? null : victim.getLocation().clone();
            if (victim != null && !StormStaffDamage.eligible(victim, target)) return false;
            var provider = uniqueLiveProvider();
            if (provider == null || !provider.getProvider().canStrike(player, impact)) return false;
            if (victim != null) {
                if (!stable(player, position, eye, mode) || !player.hasPermission(PERMISSION) ||
                        uniqueLiveProvider() != provider || !victimAt.equals(victim.getLocation()) ||
                        !StormStaffDamage.eligible(victim, target) ||
                        !impact.equals(resolve(player.getEyeLocation(), target)) ||
                        !provider.getProvider().canDamage(player, impact, victim)) return false;
            }
            return player.hasPermission(PERMISSION) && stable(player, position, eye, mode) &&
                    (victim == null || (victimAt.equals(victim.getLocation()) && StormStaffDamage.eligible(victim, target))) &&
                    target.equals(expectedTarget) && impact.equals(resolve(player.getEyeLocation(), target)) &&
                    uniqueLiveProvider() == provider;
        } catch (RuntimeException failure) {
            logger.warning("Storm Staff protection preflight failed: " + failure);
            return false;
        } finally {
            active = false;
        }
    }

    private static StormStaffImpact resolve(Location eye, Location target) {
        Location actual = StormStaffTarget.resolve(eye, eye.getDirection());
        if (actual == null || !actual.equals(target)) return null;
        return StormStaffImpact.capture(actual);
    }

    private static boolean eligible(Player player) {
        var mode = player.getGameMode();
        return player.isOnline() && !player.isDead() && !player.isInsideVehicle() &&
                (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE);
    }

    private static boolean stable(Player player, Location position, Location eye, GameMode mode) {
        return eligible(player) && player.getGameMode() == mode &&
                position.equals(player.getLocation()) && eye.equals(player.getEyeLocation()) &&
                player.getWorld().equals(eye.getWorld());
    }

    static RegisteredServiceProvider<StormStaffProtection> uniqueLiveProvider() {
        var registrations = Bukkit.getServicesManager().getRegistrations(StormStaffProtection.class);
        if (registrations.size() != 1) return null;
        var only = registrations.iterator().next();
        return only.getPlugin().isEnabled() ? only : null;
    }
}
