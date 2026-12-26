package com.wickidcow.slimeworks;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import java.util.ArrayList;
import java.util.List;

/** Original shaped armor catalog; source for the registry, crafting and guide. */
public final class ArmorForgeRecipes {
    private ArmorForgeRecipes() {}

    public enum Piece {
        HELMET(5, 0, 1, 2, 3, 5),
        CHESTPLATE(8, 0, 2, 3, 4, 5, 6, 7, 8),
        LEGGINGS(7, 0, 1, 2, 3, 5, 6, 8),
        BOOTS(4, 0, 2, 3, 5);
        private final int count;
        private final int[] cells;
        Piece(int count, int... cells) { this.count = count; this.cells = cells; }
        public int count() { return count; }
        public int[] cells() { return cells.clone(); }
        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
        public String title() { return TableSawRecipes.displayName(id()); }
    }

    public enum Family {
        DAMASCUS("damascus_steel", "Damascus Steel", "IRON", 5, 5, 0),
        REINFORCED("reinforced_alloy", "Reinforced", "IRON", 9, 9, 0),
        CACTUS("cactus", "Cactus", "LEATHER", 0, 6, 3),
        GILDED("gilded_iron", "Gilded Iron", "GOLDEN", 8, 6, 0),
        GOLD("gold_12k", "12-Carat Gold", "GOLDEN", 0, 10, 0),
        CHAIN("chain", "Chainmail", "CHAINMAIL", 0, 0, 0);

        private final String id, title, base;
        private final int protection, unbreaking, thorns;
        Family(String id, String title, String base, int protection, int unbreaking, int thorns) {
            this.id = id; this.title = title; this.base = base;
            this.protection = protection; this.unbreaking = unbreaking; this.thorns = thorns;
        }
        public String id() { return id; }
        public String title() { return title; }
        public String itemId(Piece piece) { return id + "_" + piece.id(); }
        public Material material(Piece piece) { return Material.valueOf(base + "_" + piece.name()); }
        public String itemTitle(Piece piece) {
            return this == GOLD ? "Golden " + piece.title() + " (12-Carat)" : title + " " + piece.title();
        }
        public int protection() { return protection; }
        public int unbreaking() { return unbreaking; }
        public int thorns() { return thorns; }
        public String enchantmentDescription() {
            if (this == CHAIN) return "Ordinary chainmail protection; no built-in enchantments";
            return (protection > 0 ? "Protection " + protection + "; " : "") +
                    (thorns > 0 ? "Thorns " + thorns + "; " : "") + "Unbreaking " + unbreaking;
        }
        void applyEnchantments(ItemStack template) {
            template.editMeta(meta -> {
                if (protection > 0) meta.addEnchant(Enchantment.PROTECTION, protection, true);
                if (unbreaking > 0) meta.addEnchant(Enchantment.UNBREAKING, unbreaking, true);
                if (thorns > 0) meta.addEnchant(Enchantment.THORNS, thorns, true);
                if (this == CACTUS && meta instanceof LeatherArmorMeta leather) {
                    leather.setColor(Color.fromRGB(0x5E7C16));
                }
            });
        }

        private TechnicalCraftingRecipes.Ingredient ingredient(SlimeworksItems items) {
            return switch (this) {
                case DAMASCUS -> new TechnicalCraftingRecipes.Ingredient("slimeworks:damascus_steel_ingot", items.damascusSteel());
                case REINFORCED -> new TechnicalCraftingRecipes.Ingredient("slimeworks:reinforced_alloy_ingot", items.reinforcedAlloy());
                case CACTUS -> new TechnicalCraftingRecipes.Ingredient("minecraft:cactus", ItemStack.of(Material.CACTUS));
                case GILDED -> new TechnicalCraftingRecipes.Ingredient("slimeworks:gilded_iron", items.gildedIron());
                case GOLD -> new TechnicalCraftingRecipes.Ingredient("slimeworks:gold_12k", items.gold(12));
                case CHAIN -> new TechnicalCraftingRecipes.Ingredient("slimeworks:chain", items.chain());
            };
        }
    }

    public record Entry(Family family, Piece piece, TechnicalCraftingRecipes.Recipe recipe) {}

    public static List<Entry> catalog(SlimeworksItems items) {
        var entries = new ArrayList<Entry>();
        for (Family family : Family.values()) {
            var ingredient = family.ingredient(items);
            for (Piece piece : Piece.values()) {
                var grid = new TechnicalCraftingRecipes.Ingredient[9];
                for (int cell : piece.cells()) grid[cell] = ingredient;
                entries.add(new Entry(family, piece, new TechnicalCraftingRecipes.Recipe(
                        "forge_" + family.itemId(piece), family.itemTitle(piece), grid, items.armor(family, piece))));
            }
        }
        return List.copyOf(entries);
    }
}
