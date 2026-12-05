package com.wickidcow.slimeworks;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import java.util.Arrays;
import java.util.logging.Logger;

/** Bounded synchronous two-inventory commit; not crash-durable.
 * Callers preflight and recheck both snapshots on the owning server thread. */
public final class ExternalInventoryCommit {
    private ExternalInventoryCommit() {}

    public static boolean commit(Inventory source, ItemStack[] sourceBefore,
                                 ItemStack[] sourceAfter, OutputChestSupport.Delivery delivery,
                                 Logger logger, String context) {
        Inventory destination = delivery.inventory();
        boolean creditAttempted = false;
        try {
            source.setContents(copy(sourceAfter));
            if (!Arrays.equals(sourceAfter, source.getContents())) {
                throw new IllegalStateException("Input debit did not match the planned snapshot");
            }
            creditAttempted = true;
            destination.setContents(copy(delivery.after()));
            if (!Arrays.equals(delivery.after(), destination.getContents())) {
                throw new IllegalStateException("Output credit did not match the planned snapshot");
            }
            return true;
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS external inventory commit failed (" + context + "): " + failure);
            // A setter can throw AFTER applying a write. Never refund inputs
            // while the corresponding output may still be in the destination.
            if (creditAttempted && !restoreAndVerify(destination, delivery.before(), logger,
                    context + " / Output Chest")) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): output rollback unconfirmed; input refund withheld to avoid duplication. "
                        + "Inspect both inventories before any manual correction.");
                return false;
            }
            if (!restoreAndVerify(source, sourceBefore, logger, context + " / Dispenser")) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): input rollback unconfirmed; inspect both inventories.");
            }
            return false;
        }
    }

    private static boolean restoreAndVerify(Inventory inventory, ItemStack[] before,
                                            Logger logger, String context) {
        if (matches(inventory, before, logger, context)) return true;
        try {
            inventory.setContents(copy(before));
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS rollback write failed (" + context + "): " + failure);
        }
        return matches(inventory, before, logger, context);
    }

    private static boolean matches(Inventory inventory, ItemStack[] expected,
                                   Logger logger, String context) {
        try {
            return Arrays.equals(expected, inventory.getContents());
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS rollback verification failed (" + context + "): " + failure);
            return false;
        }
    }

    private static ItemStack[] copy(ItemStack[] stacks) {
        ItemStack[] result = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) {
            result[i] = stacks[i] == null ? null : stacks[i].clone();
        }
        return result;
    }
}
