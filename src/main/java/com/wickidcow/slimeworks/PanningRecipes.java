package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import java.util.Objects;

/** Original immutable weighted reward tables, shared by the guide and runtime. */
public final class PanningRecipes {
    private PanningRecipes() {}

    public record Outcome(ItemStack item, int percent) {
        public Outcome {
            item = Objects.requireNonNull(item).clone();
            if (item.getType().isAir() || item.getAmount() != 1 || percent < 1 || percent > 100)
                throw new IllegalArgumentException("Invalid panning outcome");
        }
        @Override public ItemStack item() { return item.clone(); }
    }

    public static List<Outcome> outcomes(SlimeworksItems items, Material input) {
        return switch (input) {
            case GRAVEL -> List.of(new Outcome(ItemStack.of(Material.FLINT), 40),
                    new Outcome(items.siftedOre(), 35),
                    new Outcome(ItemStack.of(Material.CLAY_BALL), 20),
                    new Outcome(ItemStack.of(Material.IRON_NUGGET), 5));
            case SOUL_SAND -> List.of(new Outcome(ItemStack.of(Material.QUARTZ), 50),
                    new Outcome(ItemStack.of(Material.GOLD_NUGGET), 25),
                    new Outcome(ItemStack.of(Material.NETHER_WART), 10),
                    new Outcome(ItemStack.of(Material.BLAZE_POWDER), 8),
                    new Outcome(ItemStack.of(Material.GLOWSTONE_DUST), 5),
                    new Outcome(ItemStack.of(Material.GHAST_TEAR), 2));
            default -> List.of();
        };
    }

    /** Documented exact grid, with five Nether Brick items and a native Gold Pan. */
    public static TechnicalCraftingRecipes.Recipe netherUpgrade(SlimeworksItems items) {
        var brick = new TechnicalCraftingRecipes.Ingredient("minecraft:nether_brick", ItemStack.of(Material.NETHER_BRICK));
        var pan = new TechnicalCraftingRecipes.Ingredient("slimeworks:gold_pan", items.goldPan());
        return new TechnicalCraftingRecipes.Recipe("nether_gold_pan_recipe", "Nether Gold Pan",
                new TechnicalCraftingRecipes.Ingredient[]{
                        brick, pan, brick,
                        brick, brick, brick,
                        null, null, null
                }, items.netherGoldPan());
    }

    public static int indexForRoll(List<Outcome> outcomes, int roll) {
        if (roll < 0 || roll >= 100) throw new IllegalArgumentException("Expected a 0..99 roll");
        int total = 0;
        for (Outcome outcome : outcomes) total += outcome.percent();
        if (total != 100) throw new IllegalArgumentException("Panning weights must total 100");
        int end = 0;
        for (int i = 0; i < outcomes.size(); i++) {
            end += outcomes.get(i).percent();
            if (roll < end) return i;
        }
        throw new IllegalStateException("Unreachable panning outcome");
    }
}
