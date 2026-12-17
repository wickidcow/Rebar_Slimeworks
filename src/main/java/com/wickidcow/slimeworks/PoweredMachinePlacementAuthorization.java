package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * Dormant, fail-closed protection authorization for future powered machine
 * installation. Never registers a listener or consumes, moves, or creates an
 * item. No powered machine item currently exists in production registration.
 *
 * A positive policy decision is NOT a placement transaction, a proof of
 * server-side item debit, or a durable tile/inventory write.
 */
final class PoweredMachinePlacementAuthorization {
    static final String PERMISSION = "slimeworks.machine.place";
    private static boolean checking;

    private PoweredMachinePlacementAuthorization() {}

    /**
     * The ONLY prospective production entry point: exact registered native
     * dispenser item AND physically clean placement AND operator policy.
     * Do not bypass PoweredMachinePlacementAdmission.eligible().
     */
    static boolean allows(BlockPlaceEvent event, NamespacedKey key,
                          ItemStack canonicalMachine, Logger logger) {
        if (!PoweredMachinePlacementAdmission.eligible(event, key, canonicalMachine))
            return false;
        return policyAllowsAuthenticatedCandidate(event, key, logger);
    }

    /**
     * Policy characterization kept private and test-accessible only through
     * the separate native Paper test plugin's reflection bridge. It requires
     * a physically valid carrier but intentionally does NOT establish item
     * identity: external code must never call it to provision a machine.
     */
    private static boolean policyAllowsAuthenticatedCandidate(BlockPlaceEvent event,
                                                               NamespacedKey machineKey, Logger logger) {
        Objects.requireNonNull(logger, "logger");
        if (machineKey == null || !"slimeworks".equals(machineKey.getNamespace()) ||
                !Bukkit.isPrimaryThread() || checking || event == null ||
                event.getHand() != EquipmentSlot.HAND ||
                !PoweredMachinePlacementAdmission.emptyUnclaimedCarrier(event))
            return false;
        checking = true;
        try {
            Player player = event.getPlayer();
            Block placed = event.getBlockPlaced();
            Block against = event.getBlockAgainst();
            if (!eligiblePlayer(player, placed)) return false;
            ItemStack held = player.getInventory().getItemInMainHand();
            ItemStack fromEvent = event.getItemInHand();
            if (held == null || fromEvent == null ||
                    !held.equals(fromEvent) || held.getAmount() < 1) return false;
            ItemStack originallyHeld = held.clone();
            Location playerAt = player.getLocation().clone();
            GameMode mode = player.getGameMode();
            String blockData = placed.getBlockData().getAsString();
            Material supportType = against.getType();

            var provider = uniqueLiveProvider();
            if (provider == null || !provider.getProvider().canInstall(player, placed, against, machineKey))
                return false;
            // No permission/provider callback result can be treated as a
            // durable token. Recheck physical and player state afterward.
            return uniqueLiveProvider() == provider && eligiblePlayer(player, placed) &&
                    player.getGameMode() == mode && playerAt.equals(player.getLocation()) &&
                    originallyHeld.equals(player.getInventory().getItemInMainHand()) &&
                    originallyHeld.equals(event.getItemInHand()) &&
                    placed.getBlockData().getAsString().equals(blockData) &&
                    against.getType() == supportType &&
                    !event.isCancelled() &&
                    PoweredMachinePlacementAdmission.emptyUnclaimedCarrier(event);
        } catch (RuntimeException refused) {
            logger.warning("Slimeworks powered placement authorization rejected: " + refused);
            return false;
        } finally {
            checking = false;
        }
    }

    private static boolean eligiblePlayer(Player player, Block block) {
        if (player == null || block == null || !player.isOnline() || player.isDead() ||
                !player.hasPermission(PERMISSION) || !player.getWorld().equals(block.getWorld()))
            return false;
        GameMode mode = player.getGameMode();
        return mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE;
    }

    static RegisteredServiceProvider<PoweredMachinePlacementProtection> uniqueLiveProvider() {
        var registrations = Bukkit.getServicesManager()
                .getRegistrations(PoweredMachinePlacementProtection.class);
        if (registrations.size() != 1) return null;
        var provider = registrations.iterator().next();
        return provider.getPlugin().isEnabled() ? provider : null;
    }
}
