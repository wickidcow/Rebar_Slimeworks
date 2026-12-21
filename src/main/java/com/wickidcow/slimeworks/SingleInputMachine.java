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

    /**
     * Bounded allocation for overlapping ingredient predicates. A greedy
     * first-match scan can spend the only IRON on "IRON or GOLD" and then
     * incorrectly reject a later IRON-only requirement even with GOLD left.
     *
     * The fixed 9-slot/9-requirement residual graph reallocates those prior
     * choices rather than changing the recipe's interpretation. Predicate
     * checks occur ONCE per eligible slot pair (at most 81), and each
     * augmenting path moves a positive integer amount. The common one-
     * ingredient case retains the original no-graph fast path for TPS.
     */
    static int[] reserve(ItemStack[] snapshot, List<Requirement> ingredients) {
        if (snapshot == null || snapshot.length != 9 || ingredients == null ||
                ingredients.isEmpty() || ingredients.size() > 9) return null;
        int[] available = new int[9];
        int supply = 0, demand = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = snapshot[i];
            if (stack == null || stack.getType().isAir()) continue;
            int amount = stack.getAmount();
            if (amount < 1 || amount > stack.getMaxStackSize()) return null;
            available[i] = amount;
            supply += amount;
        }
        for (Requirement requirement : ingredients) {
            if (requirement == null) return null;
            demand += requirement.amount();
        }
        if (supply < demand) return null;

        if (ingredients.size() == 1) {
            Requirement req = ingredients.getFirst();
            int needed = req.amount();
            for (int slot = 0; slot < 9 && needed > 0; slot++) {
                if (available[slot] == 0 || !req.matches().test(snapshot[slot])) continue;
                int used = Math.min(available[slot], needed);
                available[slot] -= used;
                needed -= used;
            }
            return needed == 0 ? available : null;
        }

        int requirements = ingredients.size();
        // Classify each eligible slot once. Most ordinary recipes have
        // disjoint predicates: no residual graph is needed if each slot can
        // satisfy at most one requirement. Keep exact predicate identity and
        // original slot order, including split stacks.
        int[] matching = new int[9];
        boolean overlap = false;
        for (int r = 0; r < requirements; r++) {
            Requirement req = ingredients.get(r);
            int bit = 1 << r, matchingSupply = 0;
            for (int slot = 0; slot < 9; slot++) {
                if (available[slot] == 0 || !req.matches().test(snapshot[slot])) continue;
                overlap |= matching[slot] != 0;
                matching[slot] |= bit;
                matchingSupply += available[slot];
            }
            if (matchingSupply < req.amount()) return null;
        }
        int unionSupply = 0;
        for (int slot = 0; slot < 9; slot++)
            if (matching[slot] != 0) unionSupply += available[slot];
        if (unionSupply < demand) return null;

        if (!overlap) {
            int[] needed = new int[requirements];
            for (int r = 0; r < requirements; r++) needed[r] = ingredients.get(r).amount();
            for (int slot = 0; slot < 9; slot++) {
                if (matching[slot] == 0) continue;
                int r = Integer.numberOfTrailingZeros(matching[slot]);
                int used = Math.min(available[slot], needed[r]);
                available[slot] -= used;
                needed[r] -= used;
            }
            return available; // individual supply was verified above
        }

        int slotsStart = requirements + 1;
        int sink = slotsStart + 9;
        int nodes = sink + 1; // <= 20: source, <= 9 requirements, nine slots, sink
        int[][] residual = new int[nodes][nodes];
        for (int slot = 0; slot < 9; slot++) {
            residual[slotsStart + slot][sink] = available[slot];
        }
        for (int r = 0; r < requirements; r++) {
            Requirement req = ingredients.get(r);
            int required = req.amount(), node = r + 1;
            residual[0][node] = required;
            for (int slot = 0; slot < 9; slot++) {
                if ((matching[slot] & (1 << r)) == 0) continue;
                // Neither a single ingredient nor a single slot may exceed
                // its declared amount, and all quantities are integral.
                residual[node][slotsStart + slot] = Math.min(required, available[slot]);
            }
        }

        int unassigned = demand;
        int[] parent = new int[nodes], queue = new int[nodes];
        while (unassigned > 0) {
            Arrays.fill(parent, -1);
            parent[0] = 0;
            int front = 0, end = 1;
            queue[0] = 0;
            while (front < end && parent[sink] == -1) {
                int from = queue[front++];
                for (int to = 1; to < nodes; to++) {
                    if (parent[to] != -1 || residual[from][to] <= 0) continue;
                    parent[to] = from;
                    queue[end++] = to;
                    if (to == sink) break;
                }
            }
            if (parent[sink] == -1) return null;
            int moved = unassigned;
            for (int node = sink; node != 0; node = parent[node])
                moved = Math.min(moved, residual[parent[node]][node]);
            for (int node = sink; node != 0; node = parent[node]) {
                residual[parent[node]][node] -= moved;
                residual[node][parent[node]] += moved;
            }
            unassigned -= moved;
        }
        int[] remaining = available.clone();
        for (int slot = 0; slot < 9; slot++) {
            int used = 0;
            for (int r = 0; r < requirements; r++)
                used += residual[slotsStart + slot][r + 1];
            remaining[slot] -= used;
            if (remaining[slot] < 0) throw new IllegalStateException("Reservation exceeded input slot");
        }
        return remaining;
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
        if (WorldItems.blocked(dispenserBlock.getWorld(), sourceBefore)
                || results.stream().anyMatch(r -> WorldItems.blocked(dispenserBlock.getWorld(), r)))
            return Status.OUTPUT_BLOCKED;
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
                    delivery, logger, "Manual machine at " + dispenserBlock.getLocation(),
                    () -> PoweredMachineLifecycleGuard.permitsManualDispenser(dispenserBlock),
                    () -> outputChests.routeStillMatches(dispenserBlock, route))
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
                logger, "Manual machine at " + dispenserBlock.getLocation(),
                () -> PoweredMachineLifecycleGuard.permitsManualDispenser(dispenserBlock))
                ? Status.CRAFTED : Status.COMMIT_FAILED;
    }

    static ItemStack[] copy(ItemStack[] stacks) {
        ItemStack[] result = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) {
            result[i] = stacks[i] == null ? null : stacks[i].clone();
        }
        return result;
    }

    static boolean valid(ItemStack[] stacks, int inventoryLimit) {
        for (ItemStack stack : stacks) {
            if (stack == null || stack.getType().isAir()) continue;
            if (stack.getAmount() < 1 || stack.getAmount() >
                    Math.min(stack.getMaxStackSize(), inventoryLimit)) return false;
        }
        return true;
    }

}
