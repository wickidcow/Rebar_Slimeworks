package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

class GoldPanDropsTest {
    @Test
    void exactPublicBaselineProbabilitiesCoverEveryRoll() {
        EnumMap<GoldPanDrops.Outcome, Integer> counts =
                new EnumMap<>(GoldPanDrops.Outcome.class);
        for (int roll = 0; roll < 100; roll++) {
            counts.merge(GoldPanDrops.fromRoll(roll), 1, Integer::sum);
        }
        assertEquals(40, counts.get(GoldPanDrops.Outcome.FLINT));
        assertEquals(35, counts.get(GoldPanDrops.Outcome.SIFTED_ORE));
        assertEquals(20, counts.get(GoldPanDrops.Outcome.CLAY_BALL));
        assertEquals(5, counts.get(GoldPanDrops.Outcome.IRON_NUGGET));
    }

    @Test
    void boundaryValuesAndOutOfRangeValuesAreValidated() {
        assertEquals(GoldPanDrops.Outcome.FLINT, GoldPanDrops.fromRoll(0));
        assertEquals(GoldPanDrops.Outcome.FLINT, GoldPanDrops.fromRoll(39));
        assertEquals(GoldPanDrops.Outcome.SIFTED_ORE, GoldPanDrops.fromRoll(40));
        assertEquals(GoldPanDrops.Outcome.SIFTED_ORE, GoldPanDrops.fromRoll(74));
        assertEquals(GoldPanDrops.Outcome.CLAY_BALL, GoldPanDrops.fromRoll(75));
        assertEquals(GoldPanDrops.Outcome.CLAY_BALL, GoldPanDrops.fromRoll(94));
        assertEquals(GoldPanDrops.Outcome.IRON_NUGGET, GoldPanDrops.fromRoll(95));
        assertEquals(GoldPanDrops.Outcome.IRON_NUGGET, GoldPanDrops.fromRoll(99));
        assertThrows(IllegalArgumentException.class, () -> GoldPanDrops.fromRoll(-1));
        assertThrows(IllegalArgumentException.class, () -> GoldPanDrops.fromRoll(100));
    }
}
