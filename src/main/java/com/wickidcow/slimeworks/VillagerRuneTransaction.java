package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * Unregistered synchronous Rune transaction. No player-facing listener or
 * recipe yet. A verified canonical template and research check will be
 * required at the eventual registration boundary. Not crash-atomic.
 */
public final class VillagerRuneTransaction {
    private static final NamespacedKey ID = new NamespacedKey("slimeworks", "ancient_rune_villagers");
    private static final NamespacedKey SCHEMA = new NamespacedKey("slimeworks", "item_schema_version");
    private static boolean active;
    private final ItemStack canonical;
    private final Logger logger;

    public enum Status { IGNORED, DENIED, CHANGED, RESET, DEBIT_FAILED, RECONCILIATION_REQUIRED }

    public VillagerRuneTransaction(ItemStack template, Logger logger) {
        if (!currentIdentity(template) || template.getAmount() != 1)
            throw new IllegalArgumentException("Expected one native current-schema Villagers Rune");
        this.canonical = template.clone();
        this.logger = Objects.requireNonNull(logger);
    }

    private static boolean currentIdentity(ItemStack stack) {
        if (stack == null || stack.getType() != Material.FIREWORK_STAR ||
                !RebarItem.isRebarItem(stack, ID)) return false;
        var pdc = stack.getPersistentDataContainer();
        return pdc.has(SCHEMA, PersistentDataType.INTEGER) &&
                Integer.valueOf(1).equals(pdc.get(SCHEMA, PersistentDataType.INTEGER));
    }

    private boolean exactRune(ItemStack stack) {
        return currentIdentity(stack) && stack.getAmount() > 0 &&
                stack.getAmount() <= stack.getMaxStackSize() && canonical.isSimilar(stack);
    }

    public Status attempt(PlayerInteractEntityEvent event) {
        if (!Bukkit.isPrimaryThread() || event == null || event.isCancelled() ||
                event.getHand() != EquipmentSlot.HAND ||
                !(event.getRightClicked() instanceof Villager target)) return Status.IGNORED;
        if (active) return Status.DENIED;
        active = true;
        try {
            Player player = event.getPlayer();
            PlayerInventory inventory = player.getInventory();
            int slot = inventory.getHeldItemSlot();
            if (slot < 0 || slot > 8) return Status.IGNORED;
            ItemStack before = copy(inventory.getItem(slot));
            if (!exactRune(before) || before.getAmount() > inventory.getMaxStackSize())
                return Status.IGNORED;
            try {
                Location playerAt = player.getLocation().clone();
                Location targetAt = target.getLocation().clone();
                GameMode mode = player.getGameMode();
                if (!VillagerRuneAuthorization.allows(event, logger)) return Status.DENIED;
                if (!stable(event, player, target, inventory, slot, mode, playerAt, targetAt) ||
                        !same(before, inventory.getItem(slot))) return Status.CHANGED;

                ItemStack after = before.getAmount() == 1 ? null : before.clone();
                if (after != null) after.setAmount(before.getAmount() - 1);
                boolean resetStarted = false;
                try {
                    // Debit first. No reset is attempted unless the exact
                    // selected-slot debit can be read back successfully.
                    inventory.setItem(slot, copy(after));
                    if (!same(after, inventory.getItem(slot)) ||
                            !stable(event, player, target, inventory, slot, mode, playerAt, targetAt))
                        return refund(inventory, slot, before, after, Status.CHANGED);
                    resetStarted = true;
                    var result = VillagerCareerReset.reset(target);
                    if (result != VillagerCareerReset.Status.RESET)
                        return refund(inventory, slot, before, after, Status.CHANGED);
                    if (!same(after, inventory.getItem(slot)))
                        return reconciliation("career reset returned success but debit changed");
                    return Status.RESET;
                } catch (RuntimeException failure) {
                    logger.severe("SLIMEWORKS Villagers Rune transaction failed: " + failure);
                    // Public villager setters may throw after partial mutation.
                    // Never manufacture a refund when the effect is uncertain.
                    if (resetStarted) return reconciliation("career reset may be partial; refund withheld");
                    return refund(inventory, slot, before, after, Status.DEBIT_FAILED);
                }
            } finally {
                // Authentic candidate never falls through to a vanilla trade.
                event.setCancelled(true);
            }
        } catch (RuntimeException failure) {
            logger.warning("SLIMEWORKS Villagers Rune preflight failed: " + failure);
            return Status.DENIED;
        } finally {
            active = false;
        }
    }

    private static boolean stable(PlayerInteractEntityEvent event, Player player, Villager target,
                                  PlayerInventory inventory, int slot, GameMode mode,
                                  Location playerAt, Location targetAt) {
        return !event.isCancelled() && player.isOnline() && !player.isDead() &&
                (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) &&
                player.getGameMode() == mode && player.getInventory() == inventory &&
                inventory.getHeldItemSlot() == slot &&
                player.getWorld().equals(target.getWorld()) &&
                playerAt.equals(player.getLocation()) && targetAt.equals(target.getLocation()) &&
                VillagerCareerReset.inspect(target) == VillagerCareerReset.Status.ELIGIBLE;
    }

    private Status refund(PlayerInventory inventory, int slot, ItemStack before, ItemStack after,
                          Status cleanFailure) {
        try {
            ItemStack observed = inventory.getItem(slot);
            if (same(before, observed)) return cleanFailure;
            if (!same(after, observed)) return reconciliation("unexpected selected-slot contents; refund withheld");
            try { inventory.setItem(slot, before.clone()); }
            catch (RuntimeException failure) { logger.severe("Villagers Rune refund write failed: " + failure); }
            if (same(before, inventory.getItem(slot))) return cleanFailure;
        } catch (RuntimeException failure) {
            logger.severe("Villagers Rune refund verification failed: " + failure);
        }
        return reconciliation("selected-slot refund could not be verified");
    }

    private Status reconciliation(String reason) {
        logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Villagers Rune): " + reason +
                "; inspect career, offers and inventory before any manual correction.");
        return Status.RECONCILIATION_REQUIRED;
    }

    private static ItemStack copy(ItemStack stack) {
        return stack == null || stack.getType().isAir() ? null : stack.clone();
    }

    private static boolean same(ItemStack expected, ItemStack observed) {
        if (expected == null) return observed == null || observed.getType().isAir();
        return expected.equals(observed);
    }
}
