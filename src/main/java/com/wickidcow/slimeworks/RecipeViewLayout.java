package com.wickidcow.slimeworks;

import java.util.HashSet;
import java.util.Set;

/**
 * Shared six-row, nine-column GUI contract for Slimeworks recipe previews.
 *
 * The green frame surrounds the 3x3 input grid at (columns 1..3, rows 2..4).
 * The 3x3 possible-output grid occupies columns 6..8, rows 2..4. The first
 * actual result is always in the CENTER of that grid; remaining result slots
 * are filled in a deterministic order. Empty output cells are display-only
 * placeholders, never registered or dropped as items.
 *
 * A = processing arrow, S = clickable station, I = instructions.
 * B = Rebar Back (slot 2), Q = Rebar Search (slot 8), F = neutral header glass.
 */
public final class RecipeViewLayout {
    private RecipeViewLayout() {}

    public enum Style {
        SHAPED,
        SHAPELESS,
        MULTIBLOCK,
        MACHINE_PROCESSING,
        SPECIAL
    }

    private static final String[] STRUCTURE = {
            "F B L F F F H Q F",
            "G G G G G . . . .",
            "G a b c G . 1 2 3",
            "G d e f G A 4 5 6",
            "G g h i G . 7 8 9",
            "G G G G G . . S I"
    };

    /** Neutral Rebar header with Back in slot 2 and Search in slot 8. */
    private static final String DETAIL_HEADER = "F B F F F F F Q F";

    public static String detailHeader() {
        return DETAIL_HEADER;
    }

    private static final char[] INPUTS = {'a','b','c','d','e','f','g','h','i'};

    // Primary output in the center, additional outputs in symmetric positions.
    // The nine physical display positions are the digits 1..9, row-major.
    private static final char[] OUTPUT_PRIORITY = {'5','2','4','6','8','1','3','7','9'};

    static { assertValidStructure(); }

    public static String[] structure() {
        return STRUCTURE.clone();
    }

    /** Input symbol at a 0-based row-major dispenser grid position. */
    public static char inputAt(int index) {
        if (index < 0 || index >= INPUTS.length) throw new IndexOutOfBoundsException(index);
        return INPUTS[index];
    }

    /** GUI symbol for a result's 0-based index (0 is the centered primary). */
    public static char outputAt(int resultIndex) {
        if (resultIndex < 0 || resultIndex >= OUTPUT_PRIORITY.length) {
            throw new IndexOutOfBoundsException(resultIndex);
        }
        return OUTPUT_PRIORITY[resultIndex];
    }

    /** GUI symbol for a 0-based physical position in the 3x3 output area. */
    public static char outputGridCellAt(int gridIndex) {
        if (gridIndex < 0 || gridIndex >= 9) throw new IndexOutOfBoundsException(gridIndex);
        return (char) ('1' + gridIndex);
    }

    /** Which result index occupies a 0-based physical output-grid position? */
    public static int resultIndexAtOutputCell(int gridIndex) {
        char marker = outputGridCellAt(gridIndex);
        for (int resultIndex = 0; resultIndex < OUTPUT_PRIORITY.length; resultIndex++) {
            if (OUTPUT_PRIORITY[resultIndex] == marker) return resultIndex;
        }
        throw new IllegalStateException("No result index assigned to " + marker);
    }

    public static void validate(Style style, int ingredientSlots, int outputs) {
        if (style == null) throw new IllegalArgumentException("Recipe style is required");
        if (ingredientSlots < 1 || ingredientSlots > 9) {
            throw new IllegalArgumentException("A recipe preview needs 1..9 inputs");
        }
        if (outputs < 1 || outputs > 9) {
            throw new IllegalArgumentException("A recipe preview needs 1..9 results");
        }
    }

    /**
     * Rebar's normal non-root header places Back at zero-based 1 and Search
     * at zero-based 7. Keep empty/paging corners visually neutral.
     */
    private static boolean standardHeader(String header) {
        String[] cells = header.split(" ");
        return cells.length == 9
                && "F".equals(cells[0])
                && "B".equals(cells[1])
                && "Q".equals(cells[7])
                && "F".equals(cells[8]);
    }

    /** Detect layout regressions before the in-game Rebar guide is opened. */
    public static void assertValidStructure() {
        if (STRUCTURE.length != 6) throw new IllegalStateException("Recipe GUI must have 6 rows");
        Set<Character> foundInputs = new HashSet<>();
        Set<Character> foundOutputs = new HashSet<>();
        int[] counts = new int[128];

        for (int row = 0; row < STRUCTURE.length; row++) {
            String[] cells = STRUCTURE[row].split(" ");
            if (cells.length != 9) throw new IllegalStateException("Recipe GUI row width is not 9: " + row);
            for (String cell : cells) {
                if (cell.length() != 1 || cell.charAt(0) >= counts.length) {
                    throw new IllegalStateException("Invalid GUI marker: " + cell);
                }
                char ch = cell.charAt(0);
                counts[ch]++;
                if (ch >= 'a' && ch <= 'i' && !foundInputs.add(ch)) {
                    throw new IllegalStateException("Duplicate input marker: " + ch);
                }
                if (ch >= '1' && ch <= '9' && !foundOutputs.add(ch)) {
                    throw new IllegalStateException("Duplicate output marker: " + ch);
                }
            }
        }

        if (counts['B'] != 1 || counts['Q'] != 1 ||
                !standardHeader(STRUCTURE[0]) || !standardHeader(DETAIL_HEADER)) {
            throw new IllegalStateException("Back and Search must occupy Rebar slots 2 and 8");
        }
        for (char marker : new char[]{'L','H','A','S','I'}) {
            if (counts[marker] != 1) throw new IllegalStateException("Missing or duplicate marker: " + marker);
        }
        if (foundInputs.size() != 9 || foundOutputs.size() != 9) {
            throw new IllegalStateException("Input and output areas must each be 3x3");
        }

        String[][] cell = new String[6][];
        for (int row = 0; row < 6; row++) cell[row] = STRUCTURE[row].split(" ");
        for (int col = 0; col < 5; col++) {
            if (!"G".equals(cell[1][col]) || !"G".equals(cell[5][col])) {
                throw new IllegalStateException("Green frame top/bottom is incomplete");
            }
        }
        for (int row = 2; row <= 4; row++) {
            if (!"G".equals(cell[row][0]) || !"G".equals(cell[row][4])) {
                throw new IllegalStateException("Green frame side is incomplete");
            }
            for (int col = 1; col <= 3; col++) {
                int index = (row - 2) * 3 + col - 1;
                if (cell[row][col].charAt(0) != inputAt(index)) {
                    throw new IllegalStateException("Input grid was displaced at position " + index);
                }
            }
            for (int col = 6; col <= 8; col++) {
                int index = (row - 2) * 3 + col - 6;
                if (cell[row][col].charAt(0) != outputGridCellAt(index)) {
                    throw new IllegalStateException("Output grid was displaced at position " + index);
                }
            }
        }
        if (!"A".equals(cell[3][5]) || !"S".equals(cell[5][7]) ||
                !"I".equals(cell[5][8]) || outputAt(0) != '5') {
            throw new IllegalStateException("Arrow, station, instructions or central output moved");
        }
        if (new HashSet<Character>() {{ for (char marker : OUTPUT_PRIORITY) add(marker); }}.size() != 9) {
            throw new IllegalStateException("Output positions repeat or are missing");
        }
    }
}
