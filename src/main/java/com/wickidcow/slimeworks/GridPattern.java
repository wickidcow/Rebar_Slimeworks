package com.wickidcow.slimeworks;

import java.util.Arrays;

/**
 * Exact 3x3 shaped recipe. Null means the slot must be empty.
 * Pure Java so matching can be tested without a running Minecraft server.
 */
public final class GridPattern {
    private final String[] slots;

    public GridPattern(String... slots) {
        if (slots == null || slots.length != 9) {
            throw new IllegalArgumentException("A shaped dispenser pattern must contain nine slots");
        }
        boolean hasIngredient = false;
        for (String slot : slots) {
            if (slot != null) hasIngredient = true;
            if (slot != null && !slot.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                throw new IllegalArgumentException("Invalid ingredient ID: " + slot);
            }
        }
        if (!hasIngredient) {
            throw new IllegalArgumentException("A shaped recipe cannot have zero ingredients");
        }
        this.slots = slots.clone();
    }

    public boolean matches(String[] candidate) {
        return candidate != null && candidate.length == 9 && Arrays.equals(slots, candidate);
    }

    public String at(int slot) {
        if (slot < 0 || slot >= 9) throw new IndexOutOfBoundsException(slot);
        return slots[slot];
    }
}
