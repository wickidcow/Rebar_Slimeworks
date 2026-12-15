package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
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
 * the shared external commit verifies debit and credit and refunds ingredients
 * only after confirming the output rollback. Uncertain failures require manual
 * reconciliation. Do not claim this is DB-atomic.
 */
public final class SingleInputMachine {
    private SingleInputMachine() {}

    /** Paper-only admission: never inspect an unloaded block or access it off-thread. */
    static boolean available(Block block) {
        return Bukkit.isPrimaryThread() && block != null &&
                block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    /**
     * An unavailable horizontal support is unknown, not a mismatch. Used only
     * to rule out competing structures; positive recognition still requires
     * loaded matching supports. Call after admitting the dispenser anchor.
     */
    static boolean couldHaveSupportPair(Block dispenser, org.bukkit.Material material) {
        return (couldMatchSupport(dispenser.getRelative(org.bukkit.block.BlockFace.EAST), material) &&
                couldMatchSupport(dispenser.getRelative(org.bukkit.block.BlockFace.WEST), material)) ||
               (couldMatchSupport(dispenser.getRelative(org.bukkit.block.BlockFace.NORTH), material) &&
                couldMatchSupport(dispenser.getRelative(org.bukkit.block.BlockFace.SOUTH), material));
    }

    private static boolean couldMatchSupport(Block block, org.bukkit.Material material) {
        return !available(block) || block.getType() == material;
    }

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
        if (!available(dispenserBlock) ||
                !PoweredMachineLifecycleGuard.permitsManualDispenser(dispenserBlock))
            return Status.INVALID_INVENTORY;
        Objects.requireNonNull(ingredients, "ingredients");
        if (ingredients.isEmpty() || ingredients.size() > 9) return Status.INVALID_INVENTORY;
        Objects.requireNonNull(results, "results");
        Objects.requireNonNull(roll, "roll");
        Objects.requireNonNull(logger, "logger");
        if (!(dispenserBlock.getState() instanceof Dispenser dispenser) || AncientAltarSupport.isPedestal(dispenser)) {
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
        int sourceLimit = sourceInventory.getMaxStackSize();
        ItemStack[] sourceBefore = copy(sourceInventory.getContents());
        if (sourceLimit < 1 || sourceBefore.length != 9 || !valid(sourceBefore, sourceLimit)) {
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

        var route = outputChests == null ? new OutputChestSupport.Route(true, null)
                : outputChests.resolveNearby(dispenserBlock);
        if (!route.resolved()) return Status.CHANGED;
        Chest chest = route.chest();
        Inventory destination = chest == null ? sourceInventory : chest.getInventory();
        ItemStack[] capacitySnapshot = chest == null ? sourceAfter : copy(destination.getContents());
        int limit = destination.getMaxStackSize();
        if (limit < 1 || !valid(capacitySnapshot, limit)) return Status.OUTPUT_BLOCKED;
        for (ItemStack candidate : results) {
            if (!OutputChestSupport.insertResult(capacitySnapshot, candidate, limit, false)) return Status.OUTPUT_BLOCKED;
        }

        // The random choice must not proceed against a stale capacity or source.
        // In particular, local output capacity is also the source's capacity.
        if ((outputChests != null && !outputChests.routeStillMatches(dispenserBlock, route)) ||
                !PoweredMachineLifecycleGuard.permitsManualDispenser(dispenserBlock) ||
                sourceInventory.getMaxStackSize() != sourceLimit ||
                destination.getMaxStackSize() != limit ||
                !Arrays.equals(sourceBefore, sourceInventory.getContents()) ||
                (chest != null && !Arrays.equals(capacitySnapshot, destination.getContents())))
            return Status.CHANGED;
        int selected = roll.getAsInt();
        if (selected < 0 || selected >= results.size()) return Status.INVALID_INVENTORY;
        ItemStack result = results.get(selected);
        if (!available(dispenserBlock) ||
                !PoweredMachineLifecycleGuard.permitsManualDispenser(dispenserBlock) ||
                (outputChests != null && !outputChests.routeStillMatches(dispenserBlock, route)) ||
                sourceInventory.getMaxStackSize() != sourceLimit ||
                destination.getMaxStackSize() != limit)
            return Status.CHANGED;
        if (chest != null) {
            OutputChestSupport.Delivery delivery =
                    OutputChestSupport.previewInsertion(destination, result);
            if (delivery == null) return Status.OUTPUT_BLOCKED;
            if (!PoweredMachineLifecycleGuard.permitsManualDispenser(dispenserBlock) ||
                    !outputChests.routeStillMatches(dispenserBlock, route) ||
                    sourceInventory.getMaxStackSize() != sourceLimit ||
                    destination.getMaxStackSize() != limit ||
                    !Arrays.equals(sourceBefore, sourceInventory.getContents()) ||
                    !Arrays.equals(capacitySnapshot, delivery.before()) ||
                    !OutputChestSupport.stillMatches(delivery)) {
                return Status.CHANGED;
            }
            return ExternalInventoryCommit.commit(sourceInventory, sourceBefore, sourceAfter,
                    delivery, logger, "Manual machine at " + dispenserBlock.getLocation())
                    ? Status.CRAFTED : Status.COMMIT_FAILED;
        }

        // Use the same capacity rules for local and routed output.
        if (!OutputChestSupport.insertResult(sourceAfter, result, limit, true)) {
            return Status.OUTPUT_BLOCKED;
        }
        if (!PoweredMachineLifecycleGuard.permitsManualDispenser(dispenserBlock) ||
                sourceInventory.getMaxStackSize() != sourceLimit ||
                !Arrays.equals(sourceBefore, sourceInventory.getContents())) {
            return Status.CHANGED;
        }
        return ExternalInventoryCommit.commitLocal(sourceInventory, sourceBefore, sourceAfter,
                logger, "Manual machine at " + dispenserBlock.getLocation())
                ? Status.CRAFTED : Status.COMMIT_FAILED;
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

}
