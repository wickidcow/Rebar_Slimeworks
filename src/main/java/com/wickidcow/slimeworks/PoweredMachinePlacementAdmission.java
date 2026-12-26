package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;

/**
 * A deliberately dormant preflight for an eventual registered machine item.
 * No powered machine item is presently registered, and no live listener calls
 * this policy. The future caller must supply a server-owned machine template,
 * check permissions/protection, and only then consider provisioning the tile.
 *
 * This method does not register a machine, consume an item, write tile PDC,
 * open an inventory, schedule a task or trigger a network update.
 */
final class PoweredMachinePlacementAdmission {
    private PoweredMachinePlacementAdmission() {}

    static boolean eligible(BlockPlaceEvent placement, NamespacedKey machineKey,
                            ItemStack canonicalMachine) {
        return placement != null && canonicalMachine != null &&
                canonicalMachine.getType() == Material.DISPENSER &&
                NativePlacementIdentity.matches(placement.getItemInHand(),
                        machineKey, canonicalMachine) &&
                emptyUnclaimedCarrier(placement);
    }

    /**
     * Physical eligibility is not placement authorization. A permitted
     * machine needs BOTH this and authenticated registered item identity.
     * Kept separately testable without registering an unfinished machine.
     */
    static boolean emptyUnclaimedCarrier(BlockPlaceEvent placement) {
        if (placement == null || placement.isCancelled() || !placement.canBuild()) return false;
        // Never overwrite a preexisting tile (even with malformed old data).
        // A conservative powered carrier replaces only ordinary air.
        if (!placement.getBlockReplacedState().getType().isAir()) return false;
        Block placed = placement.getBlockPlaced();
        if (!Bukkit.isPrimaryThread() || placed.getType() != Material.DISPENSER ||
                !placed.getWorld().isChunkLoaded(placed.getX() >> 4, placed.getZ() >> 4))
            return false;
        if (!(placed.getState() instanceof Dispenser tile) ||
                !tile.getPersistentDataContainer().getKeys().isEmpty())
            return false;
        for (ItemStack input : tile.getInventory().getContents()) {
            if (input != null && !input.getType().isAir()) return false;
        }
        return true;
    }
}
