package com.wickidcow.slimeworks;

import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/**
 * Integrator-supplied policy for an eventual native powered machine placement.
 *
 * Exactly one ENABLED Bukkit ServicesManager implementation must approve the
 * actual player, destination and supporting block. Consult all applicable
 * claim, region, residence, build and ownership policies; a vanilla
 * BlockPlaceEvent.canBuild() alone does not authorize machine data ownership.
 *
 * This callback must be synchronous, read-only and bounded. Do not alter
 * blocks, inventory, player permissions, event state, or dispatch a synthetic
 * placement event; never force-load chunks. Return false when a relevant
 * policy is missing or unavailable. Slimeworks bundles NO default provider.
 *
 * No powered machine items or live placement listeners use this API yet.
 */
@FunctionalInterface
public interface PoweredMachinePlacementProtection {
    boolean canInstall(Player player, Block destination, Block against,
                       NamespacedKey machineKey);
}
