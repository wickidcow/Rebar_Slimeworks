package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class RitualGuideNotesTest {
    @Test
    void everyCurrentRitualFitsTheRecipePreviewLimit() {
        var yields = Map.ofEntries(
                Map.entry("blank_rune", 1),
                Map.entry("ancient_rune_air", 4),
                Map.entry("ancient_rune_earth", 4),
                Map.entry("ancient_rune_fire", 4),
                Map.entry("ancient_rune_water", 4),
                Map.entry("ancient_rune_ender", 6),
                Map.entry("ancient_rune_lightning", 4),
                Map.entry("ancient_rune_rainbow", 1),
                Map.entry("essence_of_afterlife", 1),
                Map.entry("ancient_rune_soulbound", 1),
                Map.entry("ancient_rune_enchantment", 1),
                Map.entry("synthetic_shulker_shell", 1),
                Map.entry("infernal_bonemeal", 8),
                Map.entry("elytra_scale", 1),
                Map.entry("elytra", 1),
                Map.entry("infused_elytra", 1),
                Map.entry("soulbound_elytra", 1),
                Map.entry("totem_of_undying", 1),
                Map.entry("trident", 1),
                Map.entry("ancient_rune_villagers", 3),
                Map.entry("staff_elemental_storm", 1),
                Map.entry("rainbow_wool", 8),
                Map.entry("rainbow_glass", 8),
                Map.entry("rainbow_glass_pane", 8),
                Map.entry("rainbow_clay", 8),
                Map.entry("rainbow_concrete", 8),
                Map.entry("rainbow_glazed_terracotta", 8),
                Map.entry("rainbow_wool_xmas", 2),
                Map.entry("rainbow_glass_xmas", 2),
                Map.entry("rainbow_glass_pane_xmas", 2),
                Map.entry("rainbow_clay_xmas", 2),
                Map.entry("rainbow_concrete_xmas", 2),
                Map.entry("rainbow_glazed_terracotta_xmas", 2),
                Map.entry("rainbow_wool_valentine", 2),
                Map.entry("rainbow_glass_valentine", 2),
                Map.entry("rainbow_glass_pane_valentine", 2),
                Map.entry("rainbow_clay_valentine", 2),
                Map.entry("rainbow_concrete_valentine", 2),
                Map.entry("rainbow_glazed_terracotta_valentine", 2),
                Map.entry("rainbow_wool_halloween", 2),
                Map.entry("rainbow_glass_halloween", 2),
                Map.entry("rainbow_glass_pane_halloween", 2),
                Map.entry("rainbow_clay_halloween", 2),
                Map.entry("rainbow_concrete_halloween", 2),
                Map.entry("rainbow_glazed_terracotta_halloween", 2));
        yields.forEach((id, count) -> {
            var notes = RitualGuideNotes.forRecipe("ritual_" + id, count);
            assertTrue(notes.size() <= RecipeViewDefinition.MAX_NOTES, id);
            assertFalse(notes.stream().anyMatch(String::isBlank), id);
            assertTrue(notes.stream().anyMatch(s -> s.contains("produces " + count)), id);
            assertTrue(notes.stream().anyMatch(s -> s.contains("clockwise")), id);
            assertTrue(notes.stream().anyMatch(s -> s.contains("slot 1") && s.contains("by hand")), id);
        });
    }

    @Test
    void bothAdvancedRunesKeepTheirDistinctApplicationInstructions() {
        var bound = RitualGuideNotes.forRecipe("ritual_ancient_rune_soulbound", 1);
        var enchant = RitualGuideNotes.forRecipe("ritual_ancient_rune_enchantment", 1);
        assertEquals(10, bound.size());
        assertEquals(10, enchant.size());
        for (var notes : java.util.List.of(bound, enchant)) {
            assertTrue(notes.stream().anyMatch(s -> s.contains("offhand")));
            assertTrue(notes.stream().anyMatch(s -> s.contains("Sneak + Swap Hands")));
            assertThrows(UnsupportedOperationException.class, () -> notes.add("Overflow"));
        }
        assertTrue(bound.stream().anyMatch(s -> s.contains("on death")));
        assertTrue(bound.stream().anyMatch(s -> s.contains("Vanishing")));
        assertTrue(enchant.stream().anyMatch(s -> s.contains("gains a level")));
        assertTrue(enchant.stream().anyMatch(s -> s.contains("conflicts")));
    }

    @Test
    void stormStaffKeepsActivationAndConservationInstructionsWithinLimit() {
        var notes = RitualGuideNotes.forRecipe("ritual_staff_elemental_storm", 1);
        assertEquals(RecipeViewDefinition.MAX_NOTES, notes.size());
        var text = String.join(" ", notes);
        for (String required : java.util.List.of("Eight uses", "no vanilla recharge",
                "Main-hand right-click", "24 blocks", "solid face", "nominal 5 health points",
                "no lightning entity", "PvP", "passive targets", "Explicit permission",
                "Rebar research", "area/victim protection provider", "cancelled damage can spend a charge")) {
            assertTrue(text.contains(required), required);
        }
    }

    @Test
    void christmasPaletteAndAvailabilityAreDescribedAccurately() {
        var notes = RitualGuideNotes.forRecipe("ritual_rainbow_wool_xmas", 2);
        assertTrue(notes.stream().anyMatch(s -> s.contains("white, red and green") && s.contains("year-round")));
        assertFalse(notes.stream().anyMatch(s -> s.contains("sixteen")));
    }

    @Test
    void remainingHolidayPalettesAreDescribedAccurately() {
        for (var example : Map.of("valentine", "pink and magenta", "halloween", "orange and black").entrySet()) {
            var notes = RitualGuideNotes.forRecipe("ritual_rainbow_wool_" + example.getKey(), 2);
            assertTrue(notes.stream().anyMatch(s -> s.contains(example.getValue()) && s.contains("year-round")));
            assertFalse(notes.stream().anyMatch(s -> s.contains("sixteen")));
        }
    }

    @Test
    void rejectsInvalidYield() {
        assertThrows(IllegalArgumentException.class, () -> RitualGuideNotes.forRecipe("ritual_blank_rune", 0));
    }
}
