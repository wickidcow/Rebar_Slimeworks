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
    void emptyIngredientPatternCannotProduceFreeItems() {
        assertThrows(IllegalArgumentException.class, () ->
                new GridPattern(null, null, null, null, null, null, null, null, null));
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
