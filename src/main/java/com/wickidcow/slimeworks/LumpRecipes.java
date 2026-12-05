package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;

/** Original gameplay catalog for the two core three-tier lump families. */
public final class LumpRecipes {
    private LumpRecipes() {}

    public enum Family {
        MAGICAL(false, "magic_lump_", "Magical Lump", Material.NETHER_WART),
        ENDER(true, "ender_lump_", "Ender Lump", Material.ENDER_EYE);

        private final boolean ender;
        private final String prefix;
        private final String title;
        private final Material raw;
        Family(boolean ender, String prefix, String title, Material raw) {
            this.ender = ender; this.prefix = prefix; this.title = title; this.raw = raw;
        }
        public String id(int tier) { return prefix + tier; }
        public String title(int tier) { return title + " — Tier " + tier; }
        public ItemStack item(SlimeworksItems items, int tier) { return items.lump(ender, tier); }
        public String obtainId() { return "grind_" + id(1); }
        public String upgradeId(int tier) { return "craft_" + id(tier); }
        public String recycleId(int tier) { return "recycle_" + id(tier); }
    }

    public static List<TechnicalCraftingRecipes.Recipe> upgrades(SlimeworksItems items) {
        var recipes = new ArrayList<TechnicalCraftingRecipes.Recipe>();
        for (Family family : Family.values()) {
            for (int tier = 2; tier <= 3; tier++) {
                var lower = new TechnicalCraftingRecipes.Ingredient("slimeworks:" + family.id(tier - 1),
                        family.item(items, tier - 1));
                var grid = new TechnicalCraftingRecipes.Ingredient[]{
                        lower, lower, null,
                        lower, lower, null,
                        null, null, null
                };
                recipes.add(new TechnicalCraftingRecipes.Recipe(family.upgradeId(tier),
                        family.title(tier), grid, family.item(items, tier)));
            }
        }
        return List.copyOf(recipes);
    }

    public static List<GrindStoneRecipes.Recipe> grinding(SlimeworksItems items) {
        var recipes = new ArrayList<GrindStoneRecipes.Recipe>();
        for (Family family : Family.values()) {
            ItemStack starter = family.item(items, 1);
            starter.setAmount(2);
            recipes.add(new GrindStoneRecipes.Recipe(family.obtainId(), family.title(1),
                    GrindStoneRecipes.Group.LUMPS, ItemStack.of(family.raw), starter));
            for (int tier = 2; tier <= 3; tier++) {
                ItemStack lower = family.item(items, tier - 1);
                lower.setAmount(4);
                recipes.add(new GrindStoneRecipes.Recipe(family.recycleId(tier),
                        "Recycle " + family.title(tier), GrindStoneRecipes.Group.LUMPS,
                        family.item(items, tier), lower));
            }
        }
        return List.copyOf(recipes);
    }
}
