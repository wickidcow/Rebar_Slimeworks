package com.wickidcow.slimeworks;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CoexistencePolicyTest {
    private final UUID id = UUID.randomUUID();
    private final CoexistencePolicy policy = new CoexistencePolicy("Slimeworks_Test", id);

    @Test void rejectsBeforeConsultingLegacy() {
        assertFalse(policy.admits("survival", id, true, ignored -> fail()));
        assertFalse(policy.admits("Slimeworks_Test", UUID.randomUUID(), true, ignored -> fail()));
        assertFalse(policy.admits("Slimeworks_Test", id, false, ignored -> fail()));
        assertThrows(IllegalArgumentException.class, () -> new CoexistencePolicy("", id));
        assertThrows(IllegalArgumentException.class, () -> new CoexistencePolicy("test", null));
    }

    @Test void rechecksLegacyEveryTime() {
        assertFalse(policy.admits("Slimeworks_Test", id, true, ignored -> false));
        assertTrue(policy.admits("Slimeworks_Test", id, true, id::equals));
        assertFalse(policy.admits("Slimeworks_Test", id, true, ignored -> false));
    }

    @Test void repeatedPreviewsPreserveInputAndRejectForeignStacks() {
        var slots = new CraftingTransaction.Slot[9];
        for (int i = 0; i < 9; i++) {
            String type = i >= 6 ? null : i == 1 ? "minecraft:bowl" : "minecraft:stone";
            slots[i] = new CraftingTransaction.Slot(type, type == null ? 0 : 2, 64, false);
        }
        var original = slots.clone();
        for (int i = 0; i < 1000; i++)
            assertEquals(CraftingTransaction.Status.READY, CoexistencePolicy.preview(slots));
        assertArrayEquals(original, slots);
        slots[1] = new CraftingTransaction.Slot("foreign", 1, 64, false);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH, CoexistencePolicy.preview(slots));
    }
}
