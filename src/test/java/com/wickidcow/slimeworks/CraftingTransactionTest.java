package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CraftingTransactionTest {
    private static final String STONE = "minecraft:stone";
    private static final String BOWL = "minecraft:bowl";
    private static final String OUT = "slimeworks:gold_pan";

    private static final GridPattern GOLD_PAN = new GridPattern(
            STONE, BOWL, STONE,
            STONE, STONE, STONE,
            null, null, null
    );

    private static CraftingTransaction.Slot item(String id, int amount, int max) {
        return new CraftingTransaction.Slot(id, amount, max, false);
    }

    private static CraftingTransaction.Slot[] emptyInventory() {
        var slots = new CraftingTransaction.Slot[9];
        for (int i = 0; i < 9; i++) slots[i] = item(null, 0, 0);
        return slots;
    }

    private static CraftingTransaction.Slot[] goldPanInventory(int amount) {
        var slots = emptyInventory();
        slots[0] = item(STONE, amount, 64);
        slots[1] = item(BOWL, amount, 64);
        slots[2] = item(STONE, amount, 64);
        slots[3] = item(STONE, amount, 64);
        slots[4] = item(STONE, amount, 64);
        slots[5] = item(STONE, amount, 64);
        return slots;
    }

    @Test
    void exactRecipeConsumesOneEachAndReusesClearedSlot() {
        var before = goldPanInventory(1);
        var result = CraftingTransaction.plan(GOLD_PAN, before, 1, 64);
        assertEquals(CraftingTransaction.Status.READY, result.status());
        for (int i = 0; i < 9; i++) assertEquals(0, result.remainingAt(i));
        assertEquals(0, result.outputSlot());
        assertFalse(result.mergeWithExisting());
        assertEquals(1, before[0].amount(), "The planner cannot consume actual inventory state");
    }

    @Test
    void stackedIngredientsDoNotMutateAndOutputUsesFreeSlot() {
        var before = goldPanInventory(64);
        var result = CraftingTransaction.plan(GOLD_PAN, before, 1, 64);
        assertEquals(CraftingTransaction.Status.READY, result.status());
        for (int i = 0; i < 6; i++) assertEquals(63, result.remainingAt(i));
        assertEquals(6, result.outputSlot());
        assertFalse(result.mergeWithExisting());
        assertEquals(64, before[0].amount());
    }

    @Test
    void fullNineSlotRecipeFailsWithoutOutputSpace() {
        var ids = new String[9];
        var slots = new CraftingTransaction.Slot[9];
        for (int i = 0; i < 9; i++) {
            ids[i] = STONE;
            slots[i] = item(STONE, 64, 64);
        }
        var result = CraftingTransaction.plan(new GridPattern(ids), slots, 1, 64);
        assertEquals(CraftingTransaction.Status.OUTPUT_BLOCKED, result.status());
        assertThrows(IllegalStateException.class, result::outputSlot);
        assertEquals(64, slots[0].amount());
    }

    @Test
    void fullNineSlotRecipeCanMergeIntoCompatibleExistingOutput() {
        var ids = new String[9];
        var slots = new CraftingTransaction.Slot[9];
        for (int i = 0; i < 9; i++) {
            ids[i] = OUT;
            slots[i] = new CraftingTransaction.Slot(OUT, 63, 64, true);
        }
        var result = CraftingTransaction.plan(new GridPattern(ids), slots, 1, 64);
        assertEquals(CraftingTransaction.Status.READY, result.status());
        assertTrue(result.mergeWithExisting());
        assertEquals(0, result.outputSlot());
        assertEquals(62, result.remainingAt(0));
    }

    @Test
    void respectsEffectiveStackSizeAndAllowsEmptyAfterConsume() {
        var slots = emptyInventory();
        var ids = new String[9];
        for (int i = 0; i < 9; i++) {
            ids[i] = OUT;
            slots[i] = item(OUT, 1, 1);
        }
        var result = CraftingTransaction.plan(new GridPattern(ids), slots, 1, 1);
        assertEquals(CraftingTransaction.Status.READY, result.status());
        assertFalse(result.mergeWithExisting());
        assertEquals(0, result.outputSlot());
    }

    @Test
    void modifiedOrUnexpectedIngredientsNeverConsumeInputs() {
        var slots = goldPanInventory(1);
        slots[1] = item("invalid:custom_ingredient", 1, 64);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                CraftingTransaction.plan(GOLD_PAN, slots, 1, 64).status());
        slots[1] = item(BOWL, 1, 64);
        slots[8] = item(STONE, 1, 64);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                CraftingTransaction.plan(GOLD_PAN, slots, 1, 64).status());
    }

    @Test
    void corruptedStackAndInvalidOutputFailClosed() {
        var slots = goldPanInventory(1);
        slots[0] = item(STONE, 65, 64);
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.plan(GOLD_PAN, slots, 1, 64).status());
        slots = goldPanInventory(1);
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.plan(GOLD_PAN, slots, 65, 64).status());
        slots[3] = item(null, 1, 64);
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.plan(GOLD_PAN, slots, 1, 64).status());
    }

    @Test
    void recipeConsumesExplicitQuantitiesWithoutTouchingInputSnapshot() {
        String[] ids = {STONE, BOWL, STONE, STONE, STONE, STONE, null, null, null};
        GridPattern quantities = new GridPattern(ids,
                new int[]{3, 2, 4, 1, 5, 1, 0, 0, 0});
        var before = goldPanInventory(16);
        var plan = CraftingTransaction.plan(quantities, before, 2, 64);
        assertEquals(CraftingTransaction.Status.READY, plan.status());
        assertEquals(13, plan.remainingAt(0));
        assertEquals(14, plan.remainingAt(1));
        assertEquals(12, plan.remainingAt(2));
        assertEquals(15, plan.remainingAt(3));
        assertEquals(11, plan.remainingAt(4));
        assertEquals(15, plan.remainingAt(5));
        assertEquals(6, plan.outputSlot());
        assertEquals(16, before[0].amount());
        assertEquals(16, before[4].amount());
    }

    @Test
    void insufficientCountNeverConsumesOtherIngredientsOrCreatesAnOutputPlan() {
        String[] ids = {STONE, BOWL, STONE, STONE, STONE, STONE, null, null, null};
        var quantities = new GridPattern(ids, new int[]{3, 2, 4, 1, 5, 1, 0, 0, 0});
        var before = goldPanInventory(8);
        before[4] = item(STONE, 4, 64);
        var plan = CraftingTransaction.plan(quantities, before, 1, 64);
        assertEquals(CraftingTransaction.Status.INSUFFICIENT_INPUT, plan.status());
        assertThrows(IllegalStateException.class, plan::outputSlot);
        assertThrows(IllegalStateException.class, () -> plan.remainingAt(0));
        assertEquals(8, before[0].amount());
        assertEquals(4, before[4].amount());
        assertEquals(8, before[5].amount());
    }

    @Test
    void exactRequiredAmountCanFreeSlotForResult() {
        String[] ids = {STONE, BOWL, STONE, STONE, STONE, STONE, null, null, null};
        GridPattern quantities = new GridPattern(ids,
                new int[]{3, 2, 4, 1, 5, 1, 0, 0, 0});
        var before = goldPanInventory(8);
        before[4] = item(STONE, 5, 64);
        var plan = CraftingTransaction.plan(quantities, before, 1, 64);
        assertEquals(CraftingTransaction.Status.READY, plan.status());
        assertEquals(0, plan.remainingAt(4));
        assertEquals(4, plan.outputSlot());
        assertFalse(plan.mergeWithExisting());
    }

    @Test
    void existingFinishedGoldPanInEmptySlotCanStackAgainSafely() {
        var slots = goldPanInventory(63);
        // Native Gold Pan can have metadata and so an invalid vanilla ingredient
        // identifier. Output similarity, not this string, authenticates the item.
        slots[6] = new CraftingTransaction.Slot("invalid:custom_ingredient", 1, 64, true);
        var plan = CraftingTransaction.plan(GOLD_PAN, slots, 1, 64);
        assertEquals(CraftingTransaction.Status.READY, plan.status());
        for (int i = 0; i < 6; i++) assertEquals(62, plan.remainingAt(i));
        assertEquals(1, plan.remainingAt(6));
        assertEquals(6, plan.outputSlot());
        assertTrue(plan.mergeWithExisting());
        assertEquals(63, slots[0].amount(), "Planning must never mutate actual input");
        assertEquals(1, slots[6].amount(), "Planning must never mutate prior output");
    }

    @Test
    void existingOutputAtAnySingleEmptySlotCanBeMerged() {
        var slots = goldPanInventory(7);
        slots[8] = new CraftingTransaction.Slot(OUT, 4, 64, true);
        var plan = CraftingTransaction.plan(GOLD_PAN, slots, 1, 64);
        assertEquals(CraftingTransaction.Status.READY, plan.status());
        assertEquals(8, plan.outputSlot());
        assertTrue(plan.mergeWithExisting());
        assertEquals(6, plan.remainingAt(0));
    }

    @Test
    void filledOutputStackBlocksCraftAndPreservesAllIngredients() {
        var slots = goldPanInventory(64);
        slots[6] = new CraftingTransaction.Slot(OUT, 64, 64, true);
        var plan = CraftingTransaction.plan(GOLD_PAN, slots, 1, 64);
        assertEquals(CraftingTransaction.Status.OUTPUT_BLOCKED, plan.status());
        assertThrows(IllegalStateException.class, plan::outputSlot);
        assertEquals(64, slots[0].amount());
        assertEquals(64, slots[6].amount());
    }

    @Test
    void lookalikeOrTwoOutputsCannotBypassEmptyRecipeSlots() {
        var slots = goldPanInventory(64);
        // Cosmetic models or IDs alone are not trusted: Bukkit's full isSimilar
        // must match the native template before mergesWithOutput can be true.
        slots[6] = new CraftingTransaction.Slot(OUT, 1, 64, false);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                CraftingTransaction.plan(GOLD_PAN, slots, 1, 64).status());
        slots[6] = new CraftingTransaction.Slot(OUT, 1, 64, true);
        slots[7] = new CraftingTransaction.Slot(OUT, 2, 64, true);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                CraftingTransaction.plan(GOLD_PAN, slots, 1, 64).status());
        slots[7] = item(null, 0, 0);
        slots[0] = new CraftingTransaction.Slot(OUT, 1, 64, true);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                CraftingTransaction.plan(GOLD_PAN, slots, 1, 64).status());
    }

    @Test
    void externalOutputPlanConsumesInputsButNeedsNoDispenserOutputSpace() {
        var grid = goldPanInventory(5);
        grid[6] = new CraftingTransaction.Slot(OUT, 64, 64, true);
        var plan = CraftingTransaction.planForExternalOutput(GOLD_PAN, grid);
        assertEquals(CraftingTransaction.Status.READY, plan.status());
        assertTrue(CraftingTransaction.hasExternalDestination(plan));
        assertThrows(IllegalStateException.class, plan::outputSlot);
        for (int i = 0; i < 6; i++) assertEquals(4, plan.remainingAt(i));
        assertEquals(64, plan.remainingAt(6), "Prior output must remain untouched");
        assertEquals(5, grid[0].amount(), "Planning never mutates inventory");
        assertEquals(64, grid[6].amount(), "Planning never transfers old outputs");
        assertEquals(CraftingTransaction.Status.OUTPUT_BLOCKED,
                CraftingTransaction.plan(GOLD_PAN, grid, 1, 64).status(),
                "Local output must remain blocked if its stack is full");
    }

    @Test
    void externalPlanRejectsFakeOutputsInvalidInputsAndMultipleResultStacks() {
        var grid = goldPanInventory(5);
        grid[6] = new CraftingTransaction.Slot(OUT, 1, 64, false);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                CraftingTransaction.planForExternalOutput(GOLD_PAN, grid).status());
        grid[6] = new CraftingTransaction.Slot(OUT, 1, 64, true);
        grid[8] = new CraftingTransaction.Slot(OUT, 2, 64, true);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH,
                CraftingTransaction.planForExternalOutput(GOLD_PAN, grid).status());
        grid[8] = item(null, 0, 0);
        grid[0] = item(STONE, 0, 64);
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.planForExternalOutput(GOLD_PAN, grid).status());
    }

    @Test
    void invalidGridAndZeroOutputFailClosed() {
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.plan(GOLD_PAN, null, 1, 64).status());
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.plan(GOLD_PAN, goldPanInventory(1), 0, 64).status());
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.plan(GOLD_PAN, new CraftingTransaction.Slot[4], 1, 64).status());
    }

    @Test
    void reserveMilkRemainderCellBeforeSelectingLocalOutput() {
        var slots = emptyInventory();
        slots[0] = item("minecraft:milk_bucket", 1, 1);
        GridPattern recipe = new GridPattern("minecraft:milk_bucket",
                null, null, null, null, null, null, null, null);
        var plan = CraftingTransaction.plan(recipe, slots, 2, 16, 1);
        assertEquals(CraftingTransaction.Status.READY, plan.status());
        assertEquals(0, plan.remainingAt(0));
        assertEquals(1, plan.outputSlot());
        assertEquals(1, slots[0].amount());
        assertEquals(CraftingTransaction.Status.INVALID_STACK,
                CraftingTransaction.plan(recipe, slots, 2, 16, 2).status());
    }

    @Test
    void noSpaceOutsideReservedBucketCellFailsClosed() {
        var slots = emptyInventory();
        String[] ids = new String[9];
        ids[0] = "minecraft:milk_bucket";
        slots[0] = item(ids[0], 1, 1);
        for (int i=1; i<9; i++) {
            ids[i] = STONE;
            slots[i] = item(STONE, 64, 64);
        }
        var recipe = new GridPattern(ids);
        assertEquals(CraftingTransaction.Status.OUTPUT_BLOCKED,
                CraftingTransaction.plan(recipe, slots, 2, 16, 1).status());
        assertEquals(CraftingTransaction.Status.READY,
                CraftingTransaction.planForExternalOutput(recipe, slots).status());
        assertEquals(1, slots[0].amount());
        assertEquals(64, slots[1].amount());
    }
}
