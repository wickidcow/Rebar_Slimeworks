package com.wickidcow.slimeworks;

import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Bounded transaction planner/commit for one-input machines:
 * Ore Washer, Smeltery, and subsequent dust/ingot processing stations.
 *
 * The machine takes exactly ONE matching item and inserts exactly ONE result
 * (or one declared stack) either in its dispenser or in an adjacent native
 * Output Chest. No async work, timers, tick scans, or chunk tickets.
 *
 * Bukkit does not expose a durable atomic commit spanning two inventories.
 * Both inventories are preflighted and rechecked on the owning server thread;
 * on API failures both snapshots are restored on a best-effort basis and any
 * rollback failure is logged. Do not claim this is DB-atomic.
 */
public final class SingleInputMachine {
    private SingleInputMachine() {}

    public enum Status {
        CRAFTED, INPUT_MISSING, OUTPUT_BLOCKED, INVALID_INVENTORY, CHANGED, COMMIT_FAILED
    }

    public static Status process(Block dispenserBlock, Predicate<ItemStack> matchesInput,
                                 ItemStack result, OutputChestSupport outputChests, Logger logger) {
        Objects.requireNonNull(dispenserBlock, "dispenserBlock");
        Objects.requireNonNull(matchesInput, "matchesInput");
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(logger, "logger");
        if (!(dispenserBlock.getState() instanceof Dispenser dispenser)) {
            return Status.INVALID_INVENTORY;
        }
        if (result.getType().isAir() || result.getAmount() < 1 ||
                result.getAmount() > result.getMaxStackSize()) {
            return Status.INVALID_INVENTORY;
        }

        Inventory sourceInventory = dispenser.getInventory();
        ItemStack[] sourceBefore = copy(sourceInventory.getContents());
        if (sourceBefore.length != 9 || !valid(sourceBefore, sourceInventory.getMaxStackSize())) {
            return Status.INVALID_INVENTORY;
        }
        int inputSlot = -1;
        for (int i = 0; i < sourceBefore.length; i++) {
            ItemStack stack = sourceBefore[i];
            if (stack != null && !stack.getType().isAir() && matchesInput.test(stack)) {
                inputSlot = i;
                break;
            }
        }
        if (inputSlot < 0) return Status.INPUT_MISSING;

        ItemStack[] sourceAfter = copy(sourceBefore);
        if (sourceAfter[inputSlot].getAmount() == 1) {
            sourceAfter[inputSlot] = null;
        } else {
            sourceAfter[inputSlot].setAmount(sourceAfter[inputSlot].getAmount() - 1);
        }

        Chest chest = outputChests == null ? null : outputChests.findNearby(dispenserBlock);
        if (chest != null) {
            OutputChestSupport.Delivery delivery =
                    OutputChestSupport.previewInsertion(chest.getInventory(), result);
            if (delivery == null) return Status.OUTPUT_BLOCKED;
            if (!Arrays.equals(sourceBefore, sourceInventory.getContents()) ||
                    !OutputChestSupport.stillMatches(delivery) ||
                    !outputChests.isNativeChest(chest.getBlock().getState())) {
                return Status.CHANGED;
            }
            try {
                // Consume input first; never credit output before consuming it.
                sourceInventory.setContents(sourceAfter);
                delivery.inventory().setContents(delivery.after());
                return Status.CRAFTED;
            } catch (RuntimeException exception) {
                logger.severe("Slimeworks external machine output commit failed at "
                        + dispenserBlock.getLocation() + ": " + exception);
                restore(delivery.inventory(), delivery.before(), logger, "Output Chest");
                restore(sourceInventory, sourceBefore, logger, "input Dispenser");
                return Status.COMMIT_FAILED;
            }
        }

        // No valid Output Chest: ordinary dispenser result insertion.
        int mergeSlot = -1;
        int freeSlot = -1;
        for (int i = 0; i < sourceAfter.length; i++) {
            ItemStack stack = sourceAfter[i];
            if (stack == null || stack.getType().isAir()) {
                if (freeSlot < 0) freeSlot = i;
                continue;
            }
            if (mergeSlot < 0 && stack.isSimilar(result) &&
                    (long) stack.getAmount() + result.getAmount() <=
                            Math.min(Math.min(stack.getMaxStackSize(),
                                    result.getMaxStackSize()), sourceInventory.getMaxStackSize())) {
                mergeSlot = i;
            }
        }
        int resultSlot = mergeSlot >= 0 ? mergeSlot : freeSlot;
        if (resultSlot < 0) return Status.OUTPUT_BLOCKED;
        if (mergeSlot >= 0) {
            sourceAfter[resultSlot].setAmount(
                    sourceAfter[resultSlot].getAmount() + result.getAmount());
        } else {
            sourceAfter[resultSlot] = result.clone();
        }
        if (!Arrays.equals(sourceBefore, sourceInventory.getContents())) {
            return Status.CHANGED;
        }
        try {
            sourceInventory.setContents(sourceAfter);
            return Status.CRAFTED;
        } catch (RuntimeException exception) {
            logger.severe("Slimeworks machine output commit failed at "
                    + dispenserBlock.getLocation() + ": " + exception);
            restore(sourceInventory, sourceBefore, logger, "input/output Dispenser");
            return Status.COMMIT_FAILED;
        }
    }

    private static ItemStack[] copy(ItemStack[] stacks) {
        ItemStack[] result = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) {
            result[i] = stacks[i] == null ? null : stacks[i].clone();
        }
        return result;
    }

    private static boolean valid(ItemStack[] stacks, int inventoryLimit) {
        for (ItemStack stack : stacks) {
            if (stack == null || stack.getType().isAir()) continue;
            if (stack.getAmount() < 1 || stack.getAmount() >
                    Math.min(stack.getMaxStackSize(), inventoryLimit)) return false;
        }
        return true;
    }

    private static void restore(Inventory inventory, ItemStack[] before,
                                Logger logger, String target) {
        try {
            inventory.setContents(before);
        } catch (RuntimeException rollback) {
            logger.severe("SLIMEWORKS ROLLBACK FAILED for " + target + ": " + rollback);
        }
    }
}
