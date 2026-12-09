package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;

/** Persistent finite-use charge, not a strike authorization or listener. Not crash-atomic. */
public final class StormStaffCharge {
    public static final int MAX_USES = 8;
    public static final NamespacedKey ID = new NamespacedKey("slimeworks", "staff_elemental_storm");
    private static final NamespacedKey USES = new NamespacedKey("slimeworks", "storm_staff_uses_remaining");
    private static final NamespacedKey SCHEMA = new NamespacedKey("slimeworks", "item_schema_version");
    private static boolean active; // Paper primary thread; shared across instances.
    private final ItemStack canonical;
    private final Logger logger;

    public enum Status { SPENT, INVALID, DENIED, CHANGED, DEBIT_FAILED, RECONCILIATION_REQUIRED }

    /** Only the fresh-template construction path may initialize uses. */
    static ItemStack fresh(ItemStack template) {
        template.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
        writeUses(template, MAX_USES);
        return template;
    }

    public StormStaffCharge(ItemStack template, Logger logger) {
        if (rawUses(template) != MAX_USES)
            throw new IllegalArgumentException("Expected an authenticated full-charge Storm Staff");
        this.canonical = template.clone();
        this.logger = Objects.requireNonNull(logger);
    }

    private static void writeUses(ItemStack item, int uses) {
        item.editMeta(meta -> meta.getPersistentDataContainer().set(USES, PersistentDataType.INTEGER, uses));
    }

    private static int rawUses(ItemStack item) {
        if (item == null || item.getType() != Material.STICK || item.getAmount() != 1 ||
                item.getMaxStackSize() != 1 || item.hasData(DataComponentTypes.MAX_DAMAGE) ||
                !RebarItem.isRebarItem(item, ID)) return -1;
        var pdc = item.getPersistentDataContainer();
        if (!pdc.has(SCHEMA, PersistentDataType.INTEGER) ||
                !Integer.valueOf(1).equals(pdc.get(SCHEMA, PersistentDataType.INTEGER)) ||
                !pdc.has(USES, PersistentDataType.INTEGER)) return -1;
        Integer uses = pdc.get(USES, PersistentDataType.INTEGER);
        return uses != null && uses >= 1 && uses <= MAX_USES ? uses : -1;
    }

    /** Protect even malformed charge markers and invalid carriers. */
    public static boolean reserved(ItemStack item) {
        return item != null && !item.getType().isAir() &&
                (item.getPersistentDataContainer().has(USES) ||
                 (item.getType() == Material.STICK && RebarItem.isRebarItem(item, ID)));
    }

    public static boolean blocksTransformation(ItemStack... items) {
        for (ItemStack item : items) if (reserved(item)) return true;
        return false;
    }

    /** Invalid state is never treated as fresh or automatically migrated. */
    public int remaining(ItemStack item) {
        int uses = rawUses(item);
        if (uses < 1) return -1;
        var normalized = item.clone();
        writeUses(normalized, MAX_USES);
        return canonical.isSimilar(normalized) ? uses : -1;
    }

    /** Caller must authorize the player and target first. Final use removes the staff. */
    public Status debit(PlayerInventory inventory, int slot, ItemStack expected) {
        return debitThen(inventory, slot, expected, () -> true, () -> {});
    }

    /** Hold the reentry guard through reauthorization and effect dispatch. */
    Status debitThen(PlayerInventory inventory, int slot, ItemStack expected,
                     BooleanSupplier confirm, Runnable effect) {
        if (!Bukkit.isPrimaryThread() || inventory == null || slot < 0 || slot > 8)
            return Status.INVALID;
        if (active) return Status.CHANGED;
        active = true;
        ItemStack before = null, after = null;
        boolean attempted = false, effectStarted = false;
        try {
            int uses = remaining(expected);
            if (uses < 1) return Status.INVALID;
            before = expected.clone();
            if (inventory.getHeldItemSlot() != slot || !same(before, inventory.getItem(slot)))
                return Status.CHANGED;
            if (uses > 1) {
                after = before.clone();
                writeUses(after, uses - 1);
                if (remaining(after) != uses - 1) return Status.INVALID;
            }
            attempted = true;
            inventory.setItem(slot, copy(after));
            if (inventory.getHeldItemSlot() != slot || !same(after, inventory.getItem(slot)))
                return restore(inventory, slot, before, after, Status.CHANGED);
            if (!confirm.getAsBoolean() || inventory.getHeldItemSlot() != slot || !same(after, inventory.getItem(slot)))
                return restore(inventory, slot, before, after, Status.CHANGED);
            effectStarted = true;
            effect.run();
            if (!same(after, inventory.getItem(slot))) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Storm Staff): debit changed after effect; refund withheld");
                return Status.RECONCILIATION_REQUIRED;
            }
            return Status.SPENT;
        } catch (RuntimeException failure) {
            logger.warning("Slimeworks Storm Staff charge debit failed: " + failure);
            if (effectStarted) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Storm Staff): effect may be partial; refund withheld");
                return Status.RECONCILIATION_REQUIRED;
            }
            return attempted ? restore(inventory, slot, before, after, Status.DEBIT_FAILED) : Status.DEBIT_FAILED;
        } finally {
            active = false;
        }
    }

    /** Before effect execution only. Never overwrite an unrelated slot edit. */
    private Status restore(PlayerInventory inventory, int slot, ItemStack before, ItemStack after, Status cleanFailure) {
        try {
            var observed = inventory.getItem(slot);
            if (same(before, observed)) return cleanFailure;
            if (same(after, observed)) {
                try { inventory.setItem(slot, before.clone()); }
                catch (RuntimeException failure) { logger.warning("Storm Staff refund write failed: " + failure); }
                if (same(before, inventory.getItem(slot))) return cleanFailure;
            }
        } catch (RuntimeException failure) {
            logger.warning("Storm Staff refund read failed: " + failure);
        }
        logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Storm Staff): slot " + slot +
                " changed or refund unverified; do not grant another staff automatically");
        return Status.RECONCILIATION_REQUIRED;
    }

    private static ItemStack copy(ItemStack item) { return item == null ? null : item.clone(); }
    private static boolean same(ItemStack expected, ItemStack observed) {
        return expected == null ? observed == null || observed.getType().isAir() : expected.equals(observed);
    }
}
