package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import java.util.Arrays;
import java.util.logging.Logger;
import java.util.function.Supplier;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/** Bounded synchronous local and two-inventory commits; not crash-durable.
 * Callers preflight and recheck snapshots on the owning server thread. */
public final class ExternalInventoryCommit {
    private ExternalInventoryCommit() {}

    // Primary-thread only. Also owned by AncientAltarSupport for its full
    // multi-inventory ritual; neither transaction family may enter the other.
    private static boolean commitInProgress;

    static boolean tryEnter() {
        if (!Bukkit.isPrimaryThread() || commitInProgress) return false;
        commitInProgress = true;
        return true;
    }

    static void leave() {
        commitInProgress = false;
    }

    private static boolean guarded(BooleanSupplier operation) {
        if (!tryEnter()) return false;
        try {
            return operation.getAsBoolean();
        } finally {
            leave();
        }
    }

    public static boolean commit(Inventory source, ItemStack[] sourceBefore,
                                 ItemStack[] sourceAfter, OutputChestSupport.Delivery delivery,
                                 Logger logger, String context) {
        return commit(source, sourceBefore, sourceAfter, delivery, logger, context, () -> true, () -> true);
    }

    /**
     * Routed output requires a fresh source-ownership and destination-route
     * check *inside* the debit/credit transaction, not only at recipe preflight.
     * The guards must be synchronous, read-only and bounded; a false/throwing
     * guard refuses the transfer and can withhold unsafe rollback.
     */
    public static boolean commit(Inventory source, ItemStack[] sourceBefore,
                                 ItemStack[] sourceAfter, OutputChestSupport.Delivery delivery,
                                 Logger logger, String context, BooleanSupplier sourceWritable,
                                 BooleanSupplier destinationWritable) {
        return guarded(() -> {
            Inventory destination = delivery.inventory();
            if (!distinctBlockInventories(source, destination, logger, context)) return false;
            return commitSource(source::getContents, source::setContents, source::getMaxStackSize,
                    sourceBefore, sourceAfter, delivery, logger, context,
                    sourceWritable, destinationWritable);
        });
    }

    /** Only storage slots are debited; armor, offhand and cursor are never written. */
    public static boolean commitStorage(PlayerInventory source, ItemStack[] sourceBefore,
                                        ItemStack[] sourceAfter, OutputChestSupport.Delivery delivery,
                                        Logger logger, String context) {
        return commitStorage(source, sourceBefore, sourceAfter, delivery, logger, context,
                () -> true, () -> true);
    }

    public static boolean commitStorage(PlayerInventory source, ItemStack[] sourceBefore,
                                        ItemStack[] sourceAfter, OutputChestSupport.Delivery delivery,
                                        Logger logger, String context, BooleanSupplier sourceWritable,
                                        BooleanSupplier destinationWritable) {
        return guarded(() -> {
            if (source == delivery.inventory() || delivery.inventory() instanceof DoubleChestInventory) return false;
            return commitSource(source::getStorageContents, source::setStorageContents, source::getMaxStackSize,
                    sourceBefore, sourceAfter, delivery, logger, context,
                    sourceWritable, destinationWritable);
        });
    }

    /**
     * The same placed container can produce multiple Bukkit Inventory wrappers.
     * Compare live block holders before writes. Combined chest inventories are
     * deliberately unsupported: a half could overlap a separate wrapper.
     * Holderless inventories are still supported, but only object identity is
     * available for them. This is not general external-wrapper alias detection.
     */
    private static boolean distinctBlockInventories(Inventory source, Inventory destination,
                                                    Logger logger, String context) {
        if (source == destination || source instanceof DoubleChestInventory ||
                destination instanceof DoubleChestInventory) return false;
        try {
            if (source.getHolder(false) instanceof BlockInventoryHolder a &&
                    destination.getHolder(false) instanceof BlockInventoryHolder b) {
                Block first = a.getBlock();
                Block second = b.getBlock();
                return !first.getWorld().getUID().equals(second.getWorld().getUID()) ||
                        first.getX() != second.getX() || first.getY() != second.getY() ||
                        first.getZ() != second.getZ();
            }
            return true;
        } catch (RuntimeException failure) {
            logger.warning("SLIMEWORKS inventory holder preflight failed (" + context + "): " + failure);
            return false;
        }
    }

    private static boolean commitSource(Supplier<ItemStack[]> read, Consumer<ItemStack[]> write,
                                        IntSupplier sourceCapacity,
                                        ItemStack[] sourceBefore, ItemStack[] sourceAfter,
                                        OutputChestSupport.Delivery delivery, Logger logger, String context,
                                        BooleanSupplier sourceWritable, BooleanSupplier destinationWritable) {
        // Caller-owned arrays and their ItemStacks are mutable. Freeze the
        // debit and refund plans before inventory callbacks can alter them.
        if (!sameShape(sourceBefore, sourceAfter)) return false;
        sourceBefore = copy(sourceBefore);
        sourceAfter = copy(sourceAfter);
        Inventory destination = delivery.inventory();
        ItemStack[] outputBefore = delivery.before();
        ItemStack[] outputAfter = delivery.after();
        IntSupplier outputCapacity = destination::getMaxStackSize;
        int sourceLimit = capacity(sourceCapacity), outputLimit = capacity(outputCapacity);
        if (!fits(sourceBefore, sourceLimit) || !fits(sourceAfter, sourceLimit) ||
                !fits(outputBefore, outputLimit) || !fits(outputAfter, outputLimit)) return false;
        // Refuse stale plans without writing or restoring either inventory.
        if (!matches(read, sourceBefore, logger, context + " / source preflight") ||
                !matches(destination::getContents, outputBefore, logger, context + " / output preflight") ||
                capacity(sourceCapacity) != sourceLimit || capacity(outputCapacity) != outputLimit ||
                !stillAllowed(sourceWritable, logger, context + " / source admission") ||
                !stillAllowed(destinationWritable, logger, context + " / destination admission"))
            return false;
        boolean creditAttempted = false;
        try {
            write.accept(copy(sourceAfter));
            if (!Arrays.equals(sourceAfter, read.get())) {
                throw new IllegalStateException("Input debit did not match the planned snapshot");
            }
            // A synchronous callback during debit may have changed the destination.
            // Do not overwrite it or roll it back if we have not attempted credit.
            if (!Arrays.equals(outputBefore, destination.getContents()) ||
                    capacity(sourceCapacity) != sourceLimit || capacity(outputCapacity) != outputLimit)
                throw new IllegalStateException("Output inventory changed during input debit");
            // A setter may synchronously introduce a powered claim or replace
            // the Output Chest without altering any inventory slot.
            if (!stillAllowed(sourceWritable, logger, context + " / post-debit source") ||
                    !stillAllowed(destinationWritable, logger, context + " / post-debit destination"))
                throw new IllegalStateException("Source ownership or output route changed after debit");
            creditAttempted = true;
            destination.setContents(copy(outputAfter));
            if (!Arrays.equals(outputAfter, destination.getContents())) {
                throw new IllegalStateException("Output credit did not match the planned snapshot");
            }
            // Credit callbacks may have changed the source after its debit was verified.
            // Do not report a successful craft unless the debit still holds.
            if (!Arrays.equals(sourceAfter, read.get()) ||
                    capacity(sourceCapacity) != sourceLimit || capacity(outputCapacity) != outputLimit ||
                    !stillAllowed(sourceWritable, logger, context + " / post-credit source") ||
                    !stillAllowed(destinationWritable, logger, context + " / post-credit destination")) {
                throw new IllegalStateException("Input inventory, ownership, route or capacity changed during output credit");
            }
            return true;
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS external inventory commit failed (" + context + "): " + failure);
            // If credit was attempted but the route is no longer ours, do
            // not edit the possibly newly owned destination or refund inputs.
            if (creditAttempted &&
                    !stillAllowed(destinationWritable, logger, context + " / output rollback ownership")) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): destination ownership/route changed after credit; "
                        + "both automatic refunds withheld.");
                return false;
            }
            // A setter can throw AFTER applying a write. Never refund inputs
            // while the corresponding output may still be in the destination.
            if (creditAttempted && !restoreAndVerify(destination::getContents,
                    destination::setContents, outputCapacity, outputBefore, outputAfter, logger, context + " / Output Chest")) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): output rollback unconfirmed; input refund withheld to avoid duplication. "
                        + "Inspect both inventories before any manual correction.");
                return false;
            }
            // Once credit was attempted, an unexpected source snapshot may contain
            // unrelated edits (including during output rollback). Do not overwrite
            // those edits with a stale refund; require explicit reconciliation.
            if (creditAttempted && !matches(read, sourceAfter, logger, context + " / refund preflight")) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): source changed after debit; input refund withheld. "
                        + "Inspect both inventories before any manual correction.");
                return false;
            }
            if (!stillAllowed(sourceWritable, logger, context + " / source rollback ownership")) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): source became protected; input refund withheld.");
                return false;
            }
            if (!restoreAndVerify(read, write, sourceCapacity, sourceBefore, sourceAfter, logger, context + " / source inventory")) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): input rollback unconfirmed; inspect both inventories.");
            }
            return false;
        }
    }

    private static boolean stillAllowed(BooleanSupplier guard, Logger logger, String context) {
        try {
            return guard != null && guard.getAsBoolean();
        } catch (RuntimeException failed) {
            logger.severe("SLIMEWORKS inventory ownership verification failed (" + context + "): " + failed);
            return false;
        }
    }

    /** Commit a single storage snapshot; never write equipment or offhand slots. */
    public static boolean commitStorageOnly(PlayerInventory source, ItemStack[] before, ItemStack[] after,
                                            Logger logger, String context) {
        return guarded(() -> commitSingle(source::getStorageContents, source::setStorageContents, source::getMaxStackSize,
                before, after, logger, context, () -> true));
    }

    /** Commit a single dispenser snapshot, including both input debit and output. */
    public static boolean commitLocal(Inventory inventory, ItemStack[] before, ItemStack[] after,
                                      Logger logger, String context) {
        return commitLocal(inventory, before, after, logger, context, () -> true);
    }

    /** A live manual dispenser must retain write admission through commit and rollback. */
    public static boolean commitLocal(Inventory inventory, ItemStack[] before, ItemStack[] after,
                                      Logger logger, String context, BooleanSupplier writable) {
        return guarded(() -> commitSingle(inventory::getContents, inventory::setContents, inventory::getMaxStackSize,
                before, after, logger, context, writable));
    }

    private static boolean commitSingle(Supplier<ItemStack[]> read, Consumer<ItemStack[]> write,
                                        IntSupplier inventoryCapacity,
                                        ItemStack[] before, ItemStack[] after, Logger logger, String context,
                                        BooleanSupplier writable) {
        if (!sameShape(before, after) ||
                !stillAllowed(writable, logger, context + " / local admission")) return false;
        before = copy(before);
        after = copy(after);
        int limit = capacity(inventoryCapacity);
        if (!fits(before, limit) || !fits(after, limit) ||
                !matches(read, before, logger, context + " / local preflight") ||
                capacity(inventoryCapacity) != limit ||
                !stillAllowed(writable, logger, context + " / local write admission")) return false;
        try {
            write.accept(copy(after));
            if (stillAllowed(writable, logger, context + " / local post-write ownership") &&
                    Arrays.equals(after, read.get()) && capacity(inventoryCapacity) == limit &&
                    stillAllowed(writable, logger, context + " / local final ownership")) return true;
            throw new IllegalStateException("Local write did not match the planned snapshot");
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS local inventory commit failed (" + context + "): " + failure);
            if (!restoreAndVerify(read, write, inventoryCapacity, before, after, logger, context, writable)) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (" + context
                        + "): local rollback unconfirmed; inspect inventory before any manual correction.");
            }
            return false;
        }
    }

    private static boolean restoreAndVerify(Supplier<ItemStack[]> read, Consumer<ItemStack[]> write,
                                            IntSupplier inventoryCapacity,
                                            ItemStack[] before, ItemStack[] after,
                                            Logger logger, String context) {
        return restoreAndVerify(read, write, inventoryCapacity, before, after, logger, context, () -> true);
    }

    private static boolean restoreAndVerify(Supplier<ItemStack[]> read, Consumer<ItemStack[]> write,
                                            IntSupplier inventoryCapacity,
                                            ItemStack[] before, ItemStack[] after,
                                            Logger logger, String context, BooleanSupplier writable) {
        if (!stillAllowed(writable, logger, context + " / rollback admission")) return false;
        // A failed setter may have applied some slots, or a synchronous
        // callback may have edited the inventory. Only restore a snapshot
        // whose slots are all explainable by this transaction's two plans.
        // Unrelated edits are never overwritten by a stale full refund.
        ItemStack[] observed;
        try {
            observed = read.get();
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS rollback preflight failed (" + context + "): " + failure);
            return false;
        }
        if (Arrays.equals(before, observed))
            return stillAllowed(writable, logger, context + " / unchanged rollback ownership");
        if (!sameShape(before, observed) || !sameShape(before, after)) return false;
        for (int i = 0; i < before.length; i++) {
            if (!java.util.Objects.equals(observed[i], before[i]) &&
                    !java.util.Objects.equals(observed[i], after[i])) {
                logger.severe("SLIMEWORKS rollback refused unexpected slot " + i + " (" + context + ")");
                return false;
            }
        }
        // Never force a saved stack into a container whose current limit cannot hold it.
        if (!fits(before, capacity(inventoryCapacity))) {
            logger.severe("SLIMEWORKS rollback refused changed capacity (" + context + ")");
            return false;
        }
        if (!stillAllowed(writable, logger, context + " / rollback write admission")) return false;
        try {
            write.accept(copy(before));
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS rollback write failed (" + context + "): " + failure);
        }
        return stillAllowed(writable, logger, context + " / rollback post-write ownership") &&
                matches(read, before, logger, context) &&
                stillAllowed(writable, logger, context + " / rollback final ownership");
    }

    private static boolean matches(Supplier<ItemStack[]> read, ItemStack[] expected,
                                   Logger logger, String context) {
        try {
            return Arrays.equals(expected, read.get());
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS rollback verification failed (" + context + "): " + failure);
            return false;
        }
    }

    private static int capacity(IntSupplier limit) {
        try { return limit.getAsInt(); }
        catch (RuntimeException failure) { return 0; }
    }

    private static boolean fits(ItemStack[] snapshot, int limit) {
        if (limit < 1 || snapshot == null) return false;
        for (ItemStack stack : snapshot) {
            if (stack == null || stack.getType().isAir()) continue;
            if (stack.getAmount() < 1 || stack.getAmount() > Math.min(limit, stack.getMaxStackSize()))
                return false;
        }
        return true;
    }

    private static boolean sameShape(ItemStack[] before, ItemStack[] after) {
        return before != null && after != null && before.length == after.length;
    }

    private static ItemStack[] copy(ItemStack[] stacks) {
        ItemStack[] result = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) {
            result[i] = stacks[i] == null ? null : stacks[i].clone();
        }
        return result;
    }
}
