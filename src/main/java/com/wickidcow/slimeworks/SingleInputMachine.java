package com.wickidcow.slimeworks;

import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Bounded shapeless transaction planner/commit for manual machines:
 * Ore Washer, Smeltery, and subsequent dust/ingot processing stations.
 *
 * The machine takes declared positive quantities of matching ingredients and inserts one result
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
        return process(dispenserBlock, matchesInput, 1, result, outputChests, logger);
    }

    /** A bounded quantity of an ingredient, matched against exact item identity by the caller. */
    public record Requirement(Predicate<ItemStack> matches, int amount) {
        public Requirement {
            Objects.requireNonNull(matches, "matches");
            if (amount < 1 || amount > 9 * 64) throw new IllegalArgumentException("Invalid ingredient quantity");
        }
    }

    /**
     * Read-only quantity reservation over a nine-slot snapshot. Predicates
     * identify items, not stack amounts, and must not mutate them.
     * Counts are reserved separately so incomplete recipes clone no stacks.
     */
    public static boolean hasIngredients(ItemStack[] snapshot, List<Requirement> ingredients) {
        return reserve(snapshot, ingredients) != null;
    }

    private static int[] reserve(ItemStack[] snapshot, List<Requirement> ingredients) {
        if (snapshot.length != 9 || ingredients.isEmpty() || ingredients.size() > 9) return null;
        int[] remainingBySlot = new int[9];
        for (int i = 0; i < 9; i++) {
            ItemStack stack = snapshot[i];
            if (stack != null && !stack.getType().isAir()) remainingBySlot[i] = stack.getAmount();
        }
        for (Requirement ingredient : ingredients) {
            if (ingredient == null) return null;
            int remaining = ingredient.amount();
            for (int i = 0; i < 9 && remaining > 0; i++) {
                if (remainingBySlot[i] <= 0 || !ingredient.matches().test(snapshot[i])) continue;
                int consumed = Math.min(remaining, remainingBySlot[i]);
                remainingBySlot[i] -= consumed;
                remaining -= consumed;
            }
            if (remaining != 0) return null;
        }
        return remainingBySlot;
    }

    /** One shapeless recipe with distinct ingredients; all must fit before any write. */
    public static Status processIngredients(Block dispenserBlock, List<Requirement> ingredients,
                                            ItemStack result, OutputChestSupport outputChests, Logger logger) {
        return processRequirements(dispenserBlock, ingredients, List.of(result), () -> 0, outputChests, logger);
    }

    /** Consume a bounded quantity of one ingredient across slots, in slot order. */
    public static Status process(Block dispenserBlock, Predicate<ItemStack> matchesInput,
                                 int inputAmount, ItemStack result,
                                 OutputChestSupport outputChests, Logger logger) {
        return processRandom(dispenserBlock, matchesInput, inputAmount, List.of(result),
                () -> 0, outputChests, logger);
    }

    /**
     * Require capacity for EVERY possible result before drawing a random
     * outcome. Otherwise a full inventory with room only for Lead Dust lets
     * players repeatedly click until they obtain Lead, defeating the odds.
     * The capacity checks share snapshots and do not mutate live inventories.
     */
    public static Status processRandom(Block dispenserBlock, Predicate<ItemStack> matchesInput,
                                       List<ItemStack> results, IntSupplier roll,
                                       OutputChestSupport outputChests, Logger logger) {
        return processRandom(dispenserBlock, matchesInput, 1, results, roll, outputChests, logger);
    }

    private static Status processRandom(Block dispenserBlock, Predicate<ItemStack> matchesInput,
                                        int inputAmount, List<ItemStack> results, IntSupplier roll,
                                        OutputChestSupport outputChests, Logger logger) {
        if (inputAmount < 1 || inputAmount > 9 * 64) return Status.INVALID_INVENTORY;
        return processRequirements(dispenserBlock, List.of(new Requirement(matchesInput, inputAmount)),
                results, roll, outputChests, logger);
    }

    private static Status processRequirements(Block dispenserBlock, List<Requirement> ingredients,
                                              List<ItemStack> results, IntSupplier roll,
                                              OutputChestSupport outputChests, Logger logger) {
        Objects.requireNonNull(dispenserBlock, "dispenserBlock");
        Objects.requireNonNull(ingredients, "ingredients");
        if (ingredients.isEmpty() || ingredients.size() > 9) return Status.INVALID_INVENTORY;
        Objects.requireNonNull(results, "results");
        Objects.requireNonNull(roll, "roll");
        Objects.requireNonNull(logger, "logger");
        if (!(dispenserBlock.getState() instanceof Dispenser dispenser)) {
            return Status.INVALID_INVENTORY;
        }
        if (results.isEmpty() || results.size() > 9) return Status.INVALID_INVENTORY;
        for (ItemStack candidate : results) {
            if (candidate == null || candidate.getType().isAir() || candidate.getAmount() < 1 ||
                    candidate.getAmount() > candidate.getMaxStackSize()) {
                return Status.INVALID_INVENTORY;
            }
        }

        Inventory sourceInventory = dispenser.getInventory();
        ItemStack[] sourceBefore = copy(sourceInventory.getContents());
        if (sourceBefore.length != 9 || !valid(sourceBefore, sourceInventory.getMaxStackSize())) {
            return Status.INVALID_INVENTORY;
        }
        // Reserve quantities without cloning a second snapshot for rejected recipes.
        if (ingredients.stream().anyMatch(Objects::isNull)) return Status.INVALID_INVENTORY;
        int[] remainingBySlot = reserve(sourceBefore, ingredients);
        if (remainingBySlot == null) return Status.INPUT_MISSING;
        ItemStack[] sourceAfter = copy(sourceBefore);
        for (int i = 0; i < sourceAfter.length; i++) {
            if (remainingBySlot[i] == 0) sourceAfter[i] = null;
            else sourceAfter[i].setAmount(remainingBySlot[i]);
        }

        Chest chest = outputChests == null ? null : outputChests.findNearby(dispenserBlock);
        Inventory destination = chest == null ? sourceInventory : chest.getInventory();
        ItemStack[] capacitySnapshot = chest == null ? sourceAfter : copy(destination.getContents());
        int limit = destination.getMaxStackSize();
        if (!valid(capacitySnapshot, limit)) return Status.OUTPUT_BLOCKED;
        for (ItemStack candidate : results) {
            if (!canInsert(capacitySnapshot, candidate, limit)) return Status.OUTPUT_BLOCKED;
        }

        int selected = roll.getAsInt();
        if (selected < 0 || selected >= results.size()) return Status.INVALID_INVENTORY;
        ItemStack result = results.get(selected);
        if (chest != null) {
            OutputChestSupport.Delivery delivery =
                    OutputChestSupport.previewInsertion(destination, result);
            if (delivery == null) return Status.OUTPUT_BLOCKED;
            if (!Arrays.equals(sourceBefore, sourceInventory.getContents()) ||
                    !Arrays.equals(capacitySnapshot, delivery.before()) ||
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

    private static boolean canInsert(ItemStack[] snapshot, ItemStack result, int limit) {
        if (result.getAmount() > limit) return false;
        for (ItemStack stack : snapshot) {
            if (stack == null || stack.getType().isAir()) return true;
            if (stack.isSimilar(result) &&
                    (long) stack.getAmount() + result.getAmount() <=
                            Math.min(Math.min(stack.getMaxStackSize(), result.getMaxStackSize()), limit)) {
                return true;
            }
        }
        return false;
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
