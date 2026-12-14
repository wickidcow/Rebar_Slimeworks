package com.wickidcow.slimeworks;

import java.util.Arrays;

/**
 * Exact 3x3 shaped recipe with per-slot ingredient quantities.
 * Null ingredient and quantity zero mean the slot MUST be empty.
 * This pure value object has no dependency on a running Minecraft server.
 */
public final class GridPattern {
    private final String[] slots;
    private final int[] requiredAmounts;

    /** Convenience constructor for recipes requiring one of each nonempty ingredient. */
    public GridPattern(String... slots) {
        this(slots, oneOfEach(slots));
    }

    /**
     * Creates a shaped recipe with explicit counts. A nonempty slot requires a
     * positive count; an empty slot requires zero. Physical stack-size limits
     * are verified by the transaction planner, never assumed here.
     */
    public GridPattern(String[] slots, int[] requiredAmounts) {
        if (slots == null || slots.length != 9 || requiredAmounts == null || requiredAmounts.length != 9) {
            throw new IllegalArgumentException("A shaped dispenser pattern must contain nine ingredients and counts");
        }
        boolean hasIngredient = false;
        for (int i = 0; i < slots.length; i++) {
            String id = slots[i];
            int count = requiredAmounts[i];
            if (id == null) {
                if (count != 0) {
                    throw new IllegalArgumentException("Empty recipe slot " + i + " must require zero items");
                }
            } else {
                if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                    throw new IllegalArgumentException("Invalid ingredient ID: " + id);
                }
                if (count < 1) {
                    throw new IllegalArgumentException("Ingredient slot " + i + " must require at least one item");
                }
                hasIngredient = true;
            }
        }
        if (!hasIngredient) {
            throw new IllegalArgumentException("A shaped recipe cannot have zero ingredients");
        }
        this.slots = slots.clone();
        this.requiredAmounts = requiredAmounts.clone();
    }

    private static int[] oneOfEach(String[] slots) {
        if (slots == null) {
            throw new IllegalArgumentException("A shaped dispenser pattern must contain nine slots");
        }
        int[] counts = new int[slots.length];
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != null) counts[i] = 1;
        }
        return counts;
    }

    public boolean matches(String[] candidate) {
        return candidate != null && candidate.length == 9 && Arrays.equals(slots, candidate);
    }

    /**
     * Cheap necessary condition for the transactional planner. A single
     * occupied required-empty cell might contain an authentic prior result;
     * only the caller's full metadata comparison can establish that.
     * Counts, output identity and capacity are deliberately not decided here.
     */
    public boolean mayMatchWithOneExtra(String[] candidate) {
        if (candidate == null || candidate.length != 9) return false;
        boolean extra = false;
        for (int i = 0; i < 9; i++) {
            if (slots[i] != null) {
                if (!slots[i].equals(candidate[i])) return false;
            } else if (candidate[i] != null) {
                if (extra) return false;
                extra = true;
            }
        }
        return true;
    }

    public String at(int slot) {
        if (slot < 0 || slot >= 9) throw new IndexOutOfBoundsException(slot);
        return slots[slot];
    }

    public int requiredAmountAt(int slot) {
        if (slot < 0 || slot >= 9) throw new IndexOutOfBoundsException(slot);
        return requiredAmounts[slot];
    }
}
