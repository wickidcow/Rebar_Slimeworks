package com.wickidcow.slimeworks;

import java.util.Objects;

/**
 * Immutable, server-independent 3x3 craft planner. No inventory is mutated here.
 * The caller supplies exact item IDs and compatibility (including all metadata)
 * and commits the returned plan on the owning server thread.
 */
public final class CraftingTransaction {
    private CraftingTransaction() {}

    public enum Status { READY, PATTERN_MISMATCH, INSUFFICIENT_INPUT, INVALID_STACK, OUTPUT_BLOCKED }

    /**
     * Represents one input slot. Null id is an empty slot; nonempty slots must have
     * a positive quantity no greater than their real maximum stack size.
     * The caller must calculate mergesWithOutput from complete item similarity,
     * not from display name, base material or lore.
     */
    public record Slot(String id, int amount, int maxStackSize, boolean mergesWithOutput) {}

    public static final class Plan {
        private final Status status;
        private final int[] remaining;
        private final int outputSlot;
        private final boolean mergeWithExisting;

        private Plan(Status status, int[] remaining, int outputSlot, boolean mergeWithExisting) {
            this.status = status;
            this.remaining = remaining == null ? null : remaining.clone();
            this.outputSlot = outputSlot;
            this.mergeWithExisting = mergeWithExisting;
        }

        public Status status() {
            return status;
        }

        /** Returns ingredient quantities AFTER consumption, BEFORE output insertion. */
        public int remainingAt(int index) {
            if (status != Status.READY) throw new IllegalStateException("No craft plan is available");
            if (index < 0 || index >= 9) throw new IndexOutOfBoundsException(index);
            return remaining[index];
        }

        public int outputSlot() {
            if (status != Status.READY || outputSlot < 0) {
                throw new IllegalStateException("This plan has no local output slot");
            }
            return outputSlot;
        }

        public boolean mergeWithExisting() {
            if (status != Status.READY) throw new IllegalStateException("No craft plan is available");
            return mergeWithExisting;
        }
    }

    /**
     * Works for exact shaped recipes, including future recipes occupying all 9 slots.
     * One already-crafted result in a recipe-required empty slot may be merged
     * if the caller verified complete metadata similarity; all foreign items fail.
     * Uses long arithmetic for capacity checks and fails closed on malformed inventories.
     */
    public static Plan plan(GridPattern recipe, Slot[] slots, int outputAmount, int outputMaxStackSize) {
        return plan(recipe, slots, outputAmount, outputMaxStackSize, 0);
    }

    /** The low nine bits reserve consumed input cells for container remainders.
     * Reserved cells must be fully emptied by this recipe and may not receive
     * the main output. The Bukkit caller writes the remainder into those cells. */
    public static Plan plan(GridPattern recipe, Slot[] slots, int outputAmount,
                            int outputMaxStackSize, int remainderMask) {
        Objects.requireNonNull(recipe, "recipe");
        if ((remainderMask & ~0x1ff) != 0) return failed(Status.INVALID_STACK);
        if (slots == null || slots.length != 9) {
            return failed(Status.INVALID_STACK);
        }
        if (outputAmount < 1 || outputMaxStackSize < 1 || outputAmount > outputMaxStackSize) {
            return failed(Status.INVALID_STACK);
        }

        String[] actualIds = new String[9];
        int existingOutputSlot = -1;
        for (int i = 0; i < 9; i++) {
            Slot slot = slots[i];
            if (slot == null || slot.amount() < 0) return failed(Status.INVALID_STACK);
            if (slot.id() == null) {
                if (slot.amount() != 0 || slot.mergesWithOutput()) return failed(Status.INVALID_STACK);
            } else {
                if (slot.amount() < 1 || slot.maxStackSize() < 1 ||
                        slot.amount() > slot.maxStackSize()) {
                    return failed(Status.INVALID_STACK);
                }
            }
            // A finished output may occupy ONE recipe-required empty slot.
            // Only exact result similarity (set by the Bukkit caller) permits it;
            // a renamed bowl, foreign addon item, or wrong slot still fails closed.
            if (recipe.at(i) == null && slot.id() != null && slot.mergesWithOutput()) {
                if (existingOutputSlot >= 0) return failed(Status.PATTERN_MISMATCH);
                existingOutputSlot = i;
                actualIds[i] = null; // Only for matching; physical item is preserved.
            } else {
                actualIds[i] = slot.id();
            }
        }
        if (!recipe.matches(actualIds)) return failed(Status.PATTERN_MISMATCH);

        int[] remaining = new int[9];
        for (int i = 0; i < 9; i++) {
            int consume = recipe.requiredAmountAt(i);
            if (slots[i].amount() < consume) return failed(Status.INSUFFICIENT_INPUT);
            remaining[i] = slots[i].amount() - consume;
            if ((remainderMask & (1 << i)) != 0 &&
                    (consume == 0 || remaining[i] != 0))
                return failed(Status.INVALID_STACK);
        }

        // The existing authentic result gets first claim on output capacity.
        // If that stack is full, stop rather than consuming any ingredients or
        // silently scattering outputs into other empty dispenser cells.
        if (existingOutputSlot >= 0) {
            Slot current = slots[existingOutputSlot];
            if ((long) remaining[existingOutputSlot] + outputAmount <=
                    Math.min(current.maxStackSize(), outputMaxStackSize)) {
                return new Plan(Status.READY, remaining, existingOutputSlot, true);
            }
            return failed(Status.OUTPUT_BLOCKED);
        }

        // Prefer compatible stacks to avoid fragmentation. Respect BOTH the output
        // item's cap and the existing item's effective stack cap.
        for (int i = 0; i < 9; i++) {
            Slot slot = slots[i];
            if ((remainderMask & (1 << i)) == 0 && remaining[i] > 0 && slot.mergesWithOutput() &&
                    (long) remaining[i] + outputAmount <=
                            Math.min(slot.maxStackSize(), outputMaxStackSize)) {
                return new Plan(Status.READY, remaining, i, true);
            }
        }

        // A freshly emptied ingredient slot can receive the result as well.
        for (int i = 0; i < 9; i++) {
            if (remaining[i] == 0 && (remainderMask & (1 << i)) == 0)
                return new Plan(Status.READY, remaining, i, false);
        }

        return failed(Status.OUTPUT_BLOCKED);
    }

    /**
     * Preflight an external machine output. Inputs must match EXACTLY, but the
     * result will be routed into a separate, already capacity-checked container.
     * This never mutates the input array and never offers a dispenser output
     * slot. The caller must complete both inventories synchronously and roll
     * back if an API commit throws.
     */
    public static Plan planForExternalOutput(GridPattern recipe, Slot[] slots) {
        Objects.requireNonNull(recipe, "recipe");
        if (slots == null || slots.length != 9) return failed(Status.INVALID_STACK);
        String[] actualIds = new String[9];
        int existingOutputSlot = -1;
        for (int i = 0; i < slots.length; i++) {
            Slot slot = slots[i];
            if (slot == null || slot.amount() < 0) return failed(Status.INVALID_STACK);
            if (slot.id() == null) {
                if (slot.amount() != 0 || slot.mergesWithOutput()) return failed(Status.INVALID_STACK);
            } else if (slot.amount() < 1 || slot.maxStackSize() < 1 ||
                    slot.amount() > slot.maxStackSize()) {
                return failed(Status.INVALID_STACK);
            }
            if (recipe.at(i) == null && slot.id() != null && slot.mergesWithOutput()) {
                if (existingOutputSlot != -1) return failed(Status.PATTERN_MISMATCH);
                existingOutputSlot = i;
                actualIds[i] = null;
            } else {
                actualIds[i] = slot.id();
            }
        }
        if (!recipe.matches(actualIds)) return failed(Status.PATTERN_MISMATCH);
        int[] remaining = new int[9];
        for (int i = 0; i < 9; i++) {
            int needed = recipe.requiredAmountAt(i);
            if (slots[i].amount() < needed) return failed(Status.INSUFFICIENT_INPUT);
            remaining[i] = slots[i].amount() - needed;
        }
        // -1 makes outputSlot() unusable for an external-output plan.
        return new Plan(Status.READY, remaining, -1, false);
    }

    /** True only when the validated result belongs to another inventory. */
    public static boolean hasExternalDestination(Plan plan) {
        return plan.status == Status.READY && plan.outputSlot < 0;
    }

    private static Plan failed(Status status) {
        return new Plan(status, null, -1, false);
    }
}
