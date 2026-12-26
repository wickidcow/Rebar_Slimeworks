package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GridPatternTest {
    private static final String S = "minecraft:stone";
    private static final String B = "minecraft:bowl";

    @Test
    void goldPanPatternMatchesOnlyItsExactThreeByThreeShape() {
        GridPattern p = new GridPattern(S, B, S, S, S, S, null, null, null);
        assertTrue(p.matches(new String[]{S, B, S, S, S, S, null, null, null}));
        assertFalse(p.matches(new String[]{S, B, S, S, S, S, S, null, null}));
        assertFalse(p.matches(new String[]{B, S, S, S, S, S, null, null, null}));
        assertFalse(p.matches(new String[]{S, B, S, S, S, S}));
        assertFalse(p.matches(null));
    }

    @Test
    void shapePrefilterNeverAuthorizesThePossibleExtraCell() {
        GridPattern p = new GridPattern(S, B, S, S, S, S, null, null, null);
        String output = "slimeworks:gold_pan";
        assertTrue(p.mayMatchWithOneExtra(new String[]{S, B, S, S, S, S, null, null, null}));
        for (int i = 6; i < 9; i++) {
            String[] actual = {S, B, S, S, S, S, null, null, null};
            actual[i] = output;
            assertTrue(p.mayMatchWithOneExtra(actual));
            actual[i] = "invalid:custom_ingredient";
            assertTrue(p.mayMatchWithOneExtra(actual), "Only full planner may reject counterfeit output");
        }
        assertFalse(p.mayMatchWithOneExtra(new String[]{S, B, S, S, S, S, output, output, null}));
        assertFalse(p.mayMatchWithOneExtra(new String[]{S, B, S, S, S, output, null, null, null}));
        assertFalse(p.mayMatchWithOneExtra(new String[]{S, null, S, S, S, S, output, null, null}));
        assertFalse(p.mayMatchWithOneExtra(null));
        assertFalse(p.mayMatchWithOneExtra(new String[8]));
        assertFalse(new GridPattern(S,S,S,S,S,S,S,S,S)
                .mayMatchWithOneExtra(new String[]{S,S,S,S,S,S,S,S,output}));
    }

    @Test
    void shapePrefilterAgreesWithBothFullPlannersForValidStackSnapshots() {
        GridPattern p = new GridPattern(S, B, S, S, S, S, null, null, null);
        String output = "slimeworks:gold_pan";
        // Enumerate all 4^9 grids of plain stone, bowl, exact result and empty.
        // Valid quantities are intentional: malformed snapshots are checked
        // separately before production prefiltering.
        String[] alphabet = {null, S, B, output};
        String[] actual = new String[9];
        CraftingTransaction.Slot[] slots = new CraftingTransaction.Slot[9];
        for (int encoded = 0; encoded < (1 << 18); encoded++) {
            for (int i = 0; i < 9; i++) {
                String id = alphabet[(encoded >> (2 * i)) & 3];
                actual[i] = id;
                slots[i] = new CraftingTransaction.Slot(id, id == null ? 0 : 1, 64, output.equals(id));
            }
            if (!p.mayMatchWithOneExtra(actual)) {
                assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                        CraftingTransaction.plan(p, slots, 1, 64).status());
                assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                        CraftingTransaction.planForExternalOutput(p, slots).status());
            }
        }
    }

    @Test
    void emptyIngredientPatternCannotProduceFreeItems() {
        assertThrows(IllegalArgumentException.class, () ->
                new GridPattern(null, null, null, null, null, null, null, null, null));
    }

    @Test
    void explicitCountsMustAgreeWithOccupiedSlotsAndCannotBeChangedLater() {
        String[] ids = {S, B, S, S, S, S, null, null, null};
        int[] counts = {3, 2, 1, 1, 4, 1, 0, 0, 0};
        GridPattern pattern = new GridPattern(ids, counts);
        assertEquals(3, pattern.requiredAmountAt(0));
        assertEquals(2, pattern.requiredAmountAt(1));
        assertEquals(4, pattern.requiredAmountAt(4));
        assertEquals(0, pattern.requiredAmountAt(6));
        ids[0] = "minecraft:dirt";
        counts[0] = 99;
        assertEquals(S, pattern.at(0));
        assertEquals(3, pattern.requiredAmountAt(0));
        assertThrows(IndexOutOfBoundsException.class, () -> pattern.requiredAmountAt(9));
        assertThrows(IndexOutOfBoundsException.class, () -> pattern.requiredAmountAt(-1));
    }

    @Test
    void rejectsZeroNegativeAndImpossibleEmptySlotQuantities() {
        String[] ids = {S, B, S, S, S, S, null, null, null};
        assertThrows(IllegalArgumentException.class, () -> new GridPattern(ids,
                new int[]{0, 1, 1, 1, 1, 1, 0, 0, 0}));
        assertThrows(IllegalArgumentException.class, () -> new GridPattern(ids,
                new int[]{1, -1, 1, 1, 1, 1, 0, 0, 0}));
        assertThrows(IllegalArgumentException.class, () -> new GridPattern(ids,
                new int[]{1, 1, 1, 1, 1, 1, 1, 0, 0}));
        assertThrows(IllegalArgumentException.class, () -> new GridPattern(ids,
                new int[]{1, 1, 1}));
        assertThrows(IllegalArgumentException.class, () -> new GridPattern((String[]) null));
    }

    @Test
    void patternIsDefensivelyCopiedAndInvalidIdsRejected() {
        String[] input = {S, B, S, S, S, S, null, null, null};
        GridPattern p = new GridPattern(input);
        input[0] = "minecraft:dirt";
        assertEquals(S, p.at(0));
        assertThrows(IllegalArgumentException.class, () -> new GridPattern(S));
        assertThrows(IllegalArgumentException.class, () -> new GridPattern("legacy unnamespaced", null, null, null, null, null, null, null, null));
    }
}
