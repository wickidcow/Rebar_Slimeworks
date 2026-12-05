package com.wickidcow.slimeworks;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * Stable 6-row x 9-column contract shared by all Slimeworks recipe previews.
 *
 * This presentation schema does NOT register gameplay recipes. Shaped,
 * shapeless, multiblock and machine-processing recipes can reuse the grid
 * without creating different navigation rules or output locations.
 *
 * B = Rebar Back, Q = Rebar Search, G = green frame.
 * a..i = input grid, O = primary result, U/V = optional secondary results.
 * A = crafting arrow, S = station page, L/H/I = explanatory icons.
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
            "B . L . . . . H Q",
            "G G G G G . . . .",
            "G a b c G . . U .",
            "G d e f G . A O .",
            "G g h i G . S V .",
            "G G G G G . I . ."
    };

    private static final char[] INPUTS = {'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i'};
    private static final char[] OUTPUTS = {'O', 'U', 'V'};

    static {
        assertValidStructure();
    }

    public static String[] structure() {
        return STRUCTURE.clone();
    }

    public static char inputAt(int index) {
        if (index < 0 || index >= INPUTS.length) throw new IndexOutOfBoundsException(index);
        return INPUTS[index];
    }

    public static char outputAt(int index) {
        if (index < 0 || index >= OUTPUTS.length) throw new IndexOutOfBoundsException(index);
        return OUTPUTS[index];
    }

    public static void validate(Style style, int ingredientSlots, int outputs) {
        if (style == null) throw new IllegalArgumentException("Recipe style is required");
        if (ingredientSlots < 1 || ingredientSlots > 9) {
            throw new IllegalArgumentException("A recipe preview needs 1..9 inputs");
        }
        if (outputs < 1 || outputs > 3) {
            throw new IllegalArgumentException("A recipe preview needs 1..3 results");
        }
    }

    /**
     * Prevent accidental GUI structure regressions while adapting new recipes.
     * Never place a fixed navigation/action in a recipe matrix or output cell.
     */
    public static void assertValidStructure() {
        Set<Character> foundInputs = new HashSet<>();
        Set<Character> foundOutputs = new HashSet<>();
        for (int row = 0; row < STRUCTURE.length; row++) {
            String[] cells = STRUCTURE[row].split(" ");
            if (cells.length != 9) throw new IllegalStateException("Invalid recipe row " + row);
            for (int col = 0; col < cells.length; col++) {
                char ch = cells[col].charAt(0);
                if (ch >= 'a' && ch <= 'i') {
                    if (!foundInputs.add(ch)) throw new IllegalStateException("Duplicate input " + ch);
                }
                if (ch == 'O' || ch == 'U' || ch == 'V') {
                    if (!foundOutputs.add(ch)) throw new IllegalStateException("Duplicate output " + ch);
                }
            }
        }
        if (STRUCTURE.length != 6 || !STRUCTURE[0].startsWith("B ") ||
                !STRUCTURE[0].endsWith(" Q")) {
            throw new IllegalStateException("Back and Search must be in the top row");
        }
        if (foundInputs.size() != 9 || foundOutputs.size() != 3) {
            throw new IllegalStateException("Recipe input/output display capacity changed");
        }
        String[] borderRows = STRUCTURE[1].split(" ");
        String[] bottom = STRUCTURE[5].split(" ");
        for (int col = 0; col < 5; col++) {
            if (!borderRows[col].equals("G") || !bottom[col].equals("G")) {
                throw new IllegalStateException("Green frame is not closed");
            }
        }
        for (int row = 2; row <= 4; row++) {
            String[] cells = STRUCTURE[row].split(" ");
            if (!cells[0].equals("G") || !cells[4].equals("G")) {
                throw new IllegalStateException("Green frame side missing");
            }
            for (int col = 1; col <= 3; col++) {
                if (cells[col].charAt(0) != INPUTS[(row - 2) * 3 + col - 1]) {
                    throw new IllegalStateException("3x3 input index moved");
                }
            }
        }
    }
}
