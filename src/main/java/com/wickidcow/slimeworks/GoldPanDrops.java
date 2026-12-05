package com.wickidcow.slimeworks;

/**
 * Pure 0..99 roll mapping for the public Slimefun4 Gold Pan drop probabilities.
 * Keeping the mapping independent of Bukkit makes boundaries exhaustively testable.
 */
public final class GoldPanDrops {
    private GoldPanDrops() {}

    public enum Outcome { FLINT, SIFTED_ORE, CLAY_BALL, IRON_NUGGET }

    public static Outcome fromRoll(int roll) {
        if (roll < 0 || roll > 99) {
            throw new IllegalArgumentException("Gold Pan roll must be in [0, 99]");
        }
        if (roll < 40) return Outcome.FLINT;
        if (roll < 75) return Outcome.SIFTED_ORE;
        if (roll < 95) return Outcome.CLAY_BALL;
        return Outcome.IRON_NUGGET;
    }
}
