package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RecipeViewLayoutTest {
    @Test
    void allRecipeStylesUseOneHeaderAndCanHaveNineResultSlots() {
        for (RecipeViewLayout.Style style : RecipeViewLayout.Style.values()) {
            RecipeViewLayout.validate(style, 1, 1);
            RecipeViewLayout.validate(style, 9, 9);
        }
        assertEquals(6, RecipeViewLayout.structure().length);
        String[] top = RecipeViewLayout.structure()[0].split(" ");
        assertEquals("F", top[0]);
        assertEquals("B", top[1], "Back is one slot in from the left");
        assertEquals("Q", top[7], "Search is one slot in from the right");
        assertEquals("F", top[8]);
        assertEquals("F B L F F F H Q F", RecipeViewLayout.structure()[0]);
    }

    @Test
    void stationPageAndRecipePageUseIdenticalNativeRebarNavigationSlots() {
        String[] recipe = RecipeViewLayout.structure()[0].split(" ");
        String[] station = RecipeViewLayout.detailHeader().split(" ");
        assertEquals(9, recipe.length);
        assertEquals(9, station.length);
        assertEquals("F B F F F F F Q F", RecipeViewLayout.detailHeader());
        for (int position : new int[]{0, 1, 7, 8}) {
            assertEquals(recipe[position], station[position],
                    "Station and recipe Back/Search layout differs at slot " + (position + 1));
        }
        assertEquals("B", station[1]);
        assertEquals("Q", station[7]);
    }

    @Test
    void inputGridRemainsLoweredInsideGreenGlassFrame() {
        String[][] cells = Arrays.stream(RecipeViewLayout.structure())
                .map(row -> row.split(" ")).toArray(String[][]::new);
        for (int col = 0; col < 5; col++) {
            assertEquals("G", cells[1][col]);
            assertEquals("G", cells[5][col]);
        }
        for (int row = 2; row <= 4; row++) {
            assertEquals("G", cells[row][0]);
            assertEquals("G", cells[row][4]);
            for (int col = 1; col <= 3; col++) {
                int inputIndex = (row - 2) * 3 + col - 1;
                assertEquals(Character.toString(RecipeViewLayout.inputAt(inputIndex)),
                        cells[row][col]);
            }
        }
    }

    @Test
    void reservedOutputAreaHasNineSeparatePlacesAndCenterPrimary() {
        String[][] cells = Arrays.stream(RecipeViewLayout.structure())
                .map(row -> row.split(" ")).toArray(String[][]::new);
        var symbols = new HashSet<Character>();
        for (int row = 2; row <= 4; row++) {
            for (int col = 6; col <= 8; col++) {
                int physicalIndex = (row - 2) * 3 + col - 6;
                char marker = RecipeViewLayout.outputGridCellAt(physicalIndex);
                assertEquals(Character.toString(marker), cells[row][col]);
                assertTrue(symbols.add(marker), "Output grid markers must be unique");
            }
        }
        assertEquals(9, symbols.size());
        assertEquals('5', RecipeViewLayout.outputAt(0), "Primary result must be centered");
        assertEquals('2', RecipeViewLayout.outputAt(1), "Additional results begin above center");
        assertEquals(0, RecipeViewLayout.resultIndexAtOutputCell(4));
        assertEquals(1, RecipeViewLayout.resultIndexAtOutputCell(1));
        for (int i = 0; i < 9; i++) {
            assertEquals(i, RecipeViewLayout.resultIndexAtOutputCell(
                    RecipeViewLayout.outputAt(i) - '1'));
        }
        assertThrows(IndexOutOfBoundsException.class, () -> RecipeViewLayout.outputAt(9));
        assertThrows(IndexOutOfBoundsException.class, () -> RecipeViewLayout.outputGridCellAt(-1));
    }

    @Test
    void processingArrowAndBottomCornerInstructionsArePinned() {
        String[][] cells = Arrays.stream(RecipeViewLayout.structure())
                .map(row -> row.split(" ")).toArray(String[][]::new);
        assertEquals("A", cells[3][5], "Arrow moves one cell LEFT of the output area");
        assertEquals("5", cells[3][7], "Primary output is in center of 3x3");
        assertEquals("S", cells[5][7], "Station immediately left of instructions");
        assertEquals("I", cells[5][8], "Instructions at bottom-right");
        RecipeViewLayout.assertValidStructure();
    }

    @Test
    void inputOutputAndNavigationSlotsNeverOverlap() {
        Set<Character> keys = new HashSet<>();
        for (int i = 0; i < 9; i++) assertTrue(keys.add(RecipeViewLayout.inputAt(i)));
        for (int i = 0; i < 9; i++) assertTrue(keys.add(RecipeViewLayout.outputAt(i)));
        assertEquals(18, keys.size());
        assertFalse(keys.contains('A'));
        assertFalse(keys.contains('S'));
        assertFalse(keys.contains('I'));
        assertFalse(keys.contains('B'));
        assertFalse(keys.contains('Q'));
    }

    @Test
    void invalidRecipePreviewSizesStillFailClosed() {
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.SHAPED, 0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.SHAPELESS, 10, 1));
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.MULTIBLOCK, 1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> RecipeViewLayout.validate(RecipeViewLayout.Style.SPECIAL, 1, 10));
        assertThrows(IllegalArgumentException.class, () -> RecipeViewLayout.validate(null, 1, 1));
        assertEquals(5, RecipeViewLayout.Style.values().length);
    }

    @Test
    void returnedStructureIsDefensivelyCopied() {
        String[] result = RecipeViewLayout.structure();
        result[0] = "INVALID";
        assertEquals("F B L F F F H Q F", RecipeViewLayout.structure()[0]);
    }
}
