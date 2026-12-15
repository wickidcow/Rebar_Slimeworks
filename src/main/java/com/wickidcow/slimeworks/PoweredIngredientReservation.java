package com.wickidcow.slimeworks;

import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * Bounded, read-only intake preflight for a future powered machine.
 *
 * The future owning-thread adapter must first durably bind these exact stacks
 * and the work reservation ID to a machine before debiting anything. This
 * class does not write inventories, allocate energy, create output, schedule
 * work, or claim crash-durable storage.
 */
final class PoweredIngredientReservation {
    private static final int SLOTS = 9;

    private PoweredIngredientReservation() {}

    static final class Plan {
        private final PoweredWorkJournal.State work;
        private final String reservationId;
        private final String recipeId;
        private final ItemStack[] before;
        private final ItemStack[] after;
        private final ItemStack[] consumed;
        private final ItemStack output;

        private Plan(PoweredWorkJournal.State state, ItemStack[] before,
                     ItemStack[] after, ItemStack[] consumed, ItemStack output) {
            this.work = state;
            this.reservationId = state.reservationId();
            this.recipeId = state.recipeId();
            this.before = copy(before);
            this.after = copy(after);
            this.consumed = copy(consumed);
            this.output = output.clone();
        }

        String reservationId() { return reservationId; }
        String recipeId() { return recipeId; }

        /** Deep defensive copies; no caller can rewrite the planned debit. */
        ItemStack[] before() { return copy(before); }
        ItemStack[] after() { return copy(after); }
        ItemStack[] consumed() { return copy(consumed); }
        ItemStack output() { return output.clone(); }

        boolean matchesBefore(ItemStack[] live) {
            return live != null && live.length == SLOTS && Arrays.equals(before, live);
        }

        boolean matchesAfter(ItemStack[] live) {
            return live != null && live.length == SLOTS && Arrays.equals(after, live);
        }

        boolean matchesWork(PoweredWorkJournal.State state) {
            return work.equals(state);
        }
    }

    /**
     * Only an unstarted work order may claim the exact canonical shaped recipe
     * supplied by the caller. Extra items in normally empty cells are refused,
     * including otherwise authentic output stacks.
     *
     * The caller must use its registered canonical recipe catalog, NOT a recipe
     * synthesized from a player's supplied item IDs or item-model appearance.
     * Exact isSimilar() compares all Bukkit material/meta/PDC state, not names.
     */
    static Optional<Plan> prepare(PoweredWorkJournal.State state,
                                  TechnicalCraftingRecipes.Recipe recipe,
                                  ItemStack[] live, int inventoryStackLimit) {
        Objects.requireNonNull(state, "work");
        Objects.requireNonNull(recipe, "recipe");
        if (state.phase() != PoweredWorkJournal.Phase.ACTIVE ||
                state.revision() != 0 || state.cycle().completedSteps() != 0 ||
                !state.recipeId().equals("slimeworks:" + recipe.id()) ||
                live == null || live.length != SLOTS || inventoryStackLimit < 1)
            return Optional.empty();

        ItemStack output = recipe.output();
        // The actual output destination has its own independent limit and
        // must be capacity-preflighted by the eventual inventory adapter.
        if (!valid(output, output.getMaxStackSize())) return Optional.empty();

        ItemStack[] required = recipe.inputs();
        if (required.length != SLOTS) return Optional.empty();
        ItemStack[] before = new ItemStack[SLOTS];
        ItemStack[] after = new ItemStack[SLOTS];
        ItemStack[] consumed = new ItemStack[SLOTS];
        boolean anyInput = false;
        for (int slot = 0; slot < SLOTS; slot++) {
            ItemStack expected = required[slot], actual = live[slot];
            if (expected == null) {
                if (actual != null) return Optional.empty();
                continue;
            }
            if (!valid(expected, inventoryStackLimit) ||
                    !valid(actual, inventoryStackLimit) ||
                    expected.getType() != actual.getType() ||
                    expected.getMaxStackSize() != actual.getMaxStackSize() ||
                    !actual.isSimilar(expected) ||
                    actual.getAmount() < expected.getAmount())
                return Optional.empty();
            anyInput = true;
            before[slot] = actual.clone();
            consumed[slot] = expected.clone();
            int remaining = actual.getAmount() - expected.getAmount();
            if (remaining > 0) {
                after[slot] = actual.clone();
                after[slot].setAmount(remaining);
            }
        }
        if (!anyInput) return Optional.empty();

        return Optional.of(new Plan(state, before, after, consumed, output));
    }

    private static boolean valid(ItemStack item, int limit) {
        return item != null && !item.getType().isAir() &&
                item.getMaxStackSize() > 0 && item.getAmount() > 0 &&
                item.getAmount() <= Math.min(item.getMaxStackSize(), limit);
    }

    private static ItemStack[] copy(ItemStack[] original) {
        return Arrays.stream(original).map(item -> item == null ? null : item.clone())
                .toArray(ItemStack[]::new);
    }
}
