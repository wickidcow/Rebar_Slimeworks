package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Original shared, immutable Grind Stone recipe catalog. */
public final class GrindStoneRecipes {
    private GrindStoneRecipes() {}

    public enum Group {
        ORIGINAL("Original Grinding Recipes", Material.GRAVEL),
        STONE_VARIANTS("Full Stone Variants", Material.POLISHED_TUFF),
        SANDSTONE_VARIANTS("Sandstone Variants", Material.CUT_RED_SANDSTONE),
        MINERAL_VARIANTS("Mineral Variants", Material.QUARTZ_PILLAR),
        LUMPS("Magical and Ender Lumps", Material.GOLD_NUGGET);

        private final String title;
        private final Material icon;
        Group(String title, Material icon) { this.title = title; this.icon = icon; }
        public String title() { return title; }
        public Material icon() { return icon; }
    }

    public record Recipe(String id, String title, Group group, ItemStack input, ItemStack output) {
        public Recipe {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            Objects.requireNonNull(group);
            input = Objects.requireNonNull(input).clone();
            output = Objects.requireNonNull(output).clone();
            if (input.getAmount() < 1 || output.getAmount() < 1 ||
                    input.getAmount() > input.getMaxStackSize() || output.getAmount() > output.getMaxStackSize())
                throw new IllegalArgumentException("Invalid grinding recipe quantity: " + id);
        }
        @Override public ItemStack input() { return input.clone(); }
        @Override public ItemStack output() { return output.clone(); }
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        var recipes = new ArrayList<Recipe>();
        vanilla(recipes, Material.BLAZE_ROD, 1, ItemStack.of(Material.BLAZE_POWDER, 4));
        vanilla(recipes, Material.BONE, 1, ItemStack.of(Material.BONE_MEAL, 4));
        vanilla(recipes, Material.BONE_BLOCK, 1, ItemStack.of(Material.BONE_MEAL, 9));
        for (Material input : List.of(Material.COBBLESTONE, Material.ANDESITE, Material.BLACKSTONE,
                Material.DIORITE, Material.GRANITE, Material.COBBLED_DEEPSLATE)) {
            vanilla(recipes, input, 1, ItemStack.of(Material.GRAVEL));
        }
        vanilla(recipes, Material.DIRT, 1, items.stoneChunk());
        vanilla(recipes, Material.SANDSTONE, 1, ItemStack.of(Material.SAND, 4));
        vanilla(recipes, Material.RED_SANDSTONE, 1, ItemStack.of(Material.RED_SAND, 4));
        vanilla(recipes, Material.PRISMARINE_BRICKS, 1, ItemStack.of(Material.PRISMARINE, 2));
        vanilla(recipes, Material.PRISMARINE, 1, ItemStack.of(Material.PRISMARINE_SHARD, 4));
        vanilla(recipes, Material.NETHER_WART_BLOCK, 1, ItemStack.of(Material.NETHER_WART, 9));
        vanilla(recipes, Material.QUARTZ_BLOCK, 1, ItemStack.of(Material.QUARTZ, 4));
        vanilla(recipes, Material.BASALT, 2, ItemStack.of(Material.BLACKSTONE));
        vanilla(recipes, Material.AMETHYST_BLOCK, 1, ItemStack.of(Material.AMETHYST_SHARD, 4));
        ItemStack carbon = items.carbon();
        carbon.setAmount(4);
        vanilla(recipes, Material.DIAMOND, 1, carbon);
        vanilla(recipes, Material.WHEAT, 1, items.wheatFlour());

        // Add equivalent FULL blocks only. No stairs, slabs, infested blocks
        // or ore-bearing materials inherit a whole-block recipe by suffix.
        var existing = recipes.stream().map(recipe -> recipe.input().getType())
                .collect(java.util.stream.Collectors.toSet());
        for (Material input : FullBlockFamilies.stones()) {
            if (existing.add(input)) add(recipes, Group.STONE_VARIANTS, input, 1, ItemStack.of(Material.GRAVEL));
        }
        for (Material input : FullBlockFamilies.SANDSTONE) {
            if (existing.add(input)) add(recipes, Group.SANDSTONE_VARIANTS, input, 1, ItemStack.of(Material.SAND, 4));
        }
        for (Material input : FullBlockFamilies.RED_SANDSTONE) {
            if (existing.add(input)) add(recipes, Group.SANDSTONE_VARIANTS, input, 1, ItemStack.of(Material.RED_SAND, 4));
        }
        for (Material input : FullBlockFamilies.QUARTZ) {
            if (existing.add(input)) add(recipes, Group.MINERAL_VARIANTS, input, 1, ItemStack.of(Material.QUARTZ, 4));
        }
        for (Material input : List.of(Material.SMOOTH_BASALT, Material.POLISHED_BASALT)) {
            add(recipes, Group.MINERAL_VARIANTS, input, 2, ItemStack.of(Material.BLACKSTONE));
        }
        // Eight shards are used to craft one dark prismarine block.
        add(recipes, Group.MINERAL_VARIANTS, Material.DARK_PRISMARINE, 1, ItemStack.of(Material.PRISMARINE_SHARD, 8));
        recipes.addAll(LumpRecipes.grinding(items));
        return List.copyOf(recipes);
    }

    private static void vanilla(List<Recipe> recipes, Material input, int count, ItemStack output) {
        add(recipes, Group.ORIGINAL, input, count, output);
    }

    private static void add(List<Recipe> recipes, Group group, Material input, int count, ItemStack output) {
        String key = input.getKey().getKey();
        String title = java.util.Arrays.stream(key.split("_")).map(word ->
                word.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + word.substring(1))
                .collect(java.util.stream.Collectors.joining(" "));
        recipes.add(new Recipe("grind_" + key, "Grind " + title, group, ItemStack.of(input, count), output));
    }
}
