package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RecipeViewLayoutTest {
    @Test
    void oneReusableLayoutAlwaysKeepsNavigationAtTop() {
        for (RecipeViewLayout.Style style : RecipeViewLayout.Style.values()) {
            RecipeViewLayout.validate(style, 1, 1);
            RecipeViewLayout.validate(style, 9, 3);
        }
        assertEquals(6, RecipeViewLayout.structure().length);
        var top = RecipeViewLayout.structure()[0].split(" ");
        assertEquals("B", top[0]);
        assertEquals("Q", top[8]);
        assertEquals("B . L . . . . H Q", RecipeViewLayout.structure()[0]);
    }

    @Test
    void ingredientMatrixIsOneRowLowerAndFramed() {
        String[][] cells = Arrays.stream(RecipeViewLayout.structure())
                .map(row -> row.split(" ")).toArray(String[][]::new);
        for (int c = 0; c < 5; c++) {
            assertEquals("G", cells[1][c]);
            assertEquals("G", cells[5][c]);
        }
        for (int row = 2; row <= 4; row++) {
            assertEquals("G", cells[row][0]);
            assertEquals("G", cells[row][4]);
            for (int col = 1; col <= 3; col++) {
                assertEquals(Character.toString(RecipeViewLayout.inputAt((row - 2) * 3 + col - 1)),
                        cells[row][col]);
            }
        }
        RecipeViewLayout.assertValidStructure();
    }

    @Test
    void outputsAreSeparateAndEverySlotIsUnique() {
        var keys = new HashSet<Character>();
        for (int i = 0; i < 9; i++) {
            assertTrue(keys.add(RecipeViewLayout.inputAt(i)));
        }
        for (int i = 0; i < 3; i++) {
            assertTrue(keys.add(RecipeViewLayout.outputAt(i)));
        }
        assertEquals(12, keys.size());
        assertThrows(IndexOutOfBoundsException.class, () -> RecipeViewLayout.outputAt(3));
        assertThrows(IndexOutOfBoundsException.class, () -> RecipeViewLayout.inputAt(-1));
        assertNotEquals(RecipeViewLayout.inputAt(0), RecipeViewLayout.outputAt(0));
    }

    @Test
    void invalidFutureRecipePageSpecificationsFailClosed() {
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.SHAPED, 0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.MACHINE_PROCESSING, 10, 1));
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.MULTIBLOCK, 1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.SHAPELESS, 1, 4));
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(null, 1, 1));
        assertEquals(5, RecipeViewLayout.Style.values().length);
    }

    @Test
    void returnedStructureIsDefensivelyCopied() {
        String[] copy = RecipeViewLayout.structure();
        copy[0] = "INVALID";
        assertEquals("B . L . . . . H Q", RecipeViewLayout.structure()[0]);
    }
}
