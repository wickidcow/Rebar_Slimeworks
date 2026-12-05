package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Original declarative crusher catalog shared by guide and runtime. */
public final class OreCrusherRecipes {
    private OreCrusherRecipes() {}

    public enum Group {
        ORES("Ores and Raw Metals", Material.IRON_ORE),
        MATERIALS("Materials and Recycling", Material.COBBLESTONE),
        GOLD("Gold Recycling", Material.GOLD_INGOT),
        REFINEMENT("Ore Refinement", Material.GUNPOWDER),
        STONE_VARIANTS("Full Stone Variants", Material.POLISHED_TUFF);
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
                throw new IllegalArgumentException("Invalid crusher recipe quantity: " + id);
        }
        @Override public ItemStack input() { return input.clone(); }
        @Override public ItemStack output() { return output.clone(); }
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        var recipes = new ArrayList<Recipe>();
        // Pair the ordinary and deepslate versions without accepting metadata-modified vanilla items.
        orePair(recipes, "coal", Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE, ItemStack.of(Material.COAL, 2));
        orePair(recipes, "lapis", Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE, ItemStack.of(Material.LAPIS_LAZULI, 14));
        orePair(recipes, "redstone", Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE, ItemStack.of(Material.REDSTONE, 8));
        orePair(recipes, "diamond", Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, ItemStack.of(Material.DIAMOND, 2));
        orePair(recipes, "emerald", Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE, ItemStack.of(Material.EMERALD, 2));
        orePair(recipes, "iron", Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE, amount(items.dust(MetalResource.IRON), 2));
        orePair(recipes, "gold", Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE, amount(items.dust(MetalResource.GOLD), 2));
        orePair(recipes, "copper", Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE, amount(items.dust(MetalResource.COPPER), 2));
        vanilla(recipes, Group.ORES, Material.RAW_IRON, 1, items.dust(MetalResource.IRON));
        vanilla(recipes, Group.ORES, Material.RAW_COPPER, 1, items.dust(MetalResource.COPPER));
        vanilla(recipes, Group.ORES, Material.RAW_GOLD, 1, items.dust(MetalResource.GOLD));
        // A raw-metal storage block represents nine raw pieces, not an ore block.
        vanilla(recipes, Group.ORES, Material.RAW_IRON_BLOCK, 1, amount(items.dust(MetalResource.IRON), 9));
        vanilla(recipes, Group.ORES, Material.RAW_COPPER_BLOCK, 1, amount(items.dust(MetalResource.COPPER), 9));
        vanilla(recipes, Group.ORES, Material.RAW_GOLD_BLOCK, 1, amount(items.dust(MetalResource.GOLD), 9));
        vanilla(recipes, Group.ORES, Material.NETHER_QUARTZ_ORE, 1, ItemStack.of(Material.QUARTZ, 2));
        vanilla(recipes, Group.ORES, Material.NETHER_GOLD_ORE, 1, ItemStack.of(Material.GOLD_NUGGET, 8));
        vanilla(recipes, Group.ORES, Material.GILDED_BLACKSTONE, 1, ItemStack.of(Material.GOLD_NUGGET, 8));
        vanilla(recipes, Group.MATERIALS, Material.BLACKSTONE, 8, ItemStack.of(Material.RED_SAND));
        vanilla(recipes, Group.MATERIALS, Material.COBBLESTONE, 8, ItemStack.of(Material.SAND));
        vanilla(recipes, Group.MATERIALS, Material.COBBLED_DEEPSLATE, 8, ItemStack.of(Material.SAND));
        vanilla(recipes, Group.MATERIALS, Material.GRAVEL, 1, ItemStack.of(Material.SAND));
        vanilla(recipes, Group.MATERIALS, Material.MAGMA_BLOCK, 1, items.sulfate());
        vanilla(recipes, Group.MATERIALS, Material.NETHERRACK, 16, items.sulfate());
        recipes.add(new Recipe("crush_carbon", "Carbon to Coal", Group.MATERIALS, items.carbon(), ItemStack.of(Material.COAL, 8)));
        recipes.add(new Recipe("crush_compressed_carbon", "Compressed Carbon to Carbon", Group.MATERIALS,
                items.compressedCarbon(), amount(items.carbon(), 4)));
        for (int carat = 4; carat <= 24; carat += 2) {
            recipes.add(new Recipe("crush_gold_" + carat + "k", carat + "-Carat Gold Recycling", Group.GOLD,
                    items.gold(carat), amount(items.dust(MetalResource.GOLD), (carat + 2) / 4)));
        }
        recipes.add(new Recipe("crush_sifted_ore", "Sifted Ore to Crushed Ore", Group.REFINEMENT,
                items.siftedOre(), items.crushedOre()));
        recipes.add(new Recipe("crush_crushed_ore", "Crushed Ore to Pulverized Ore", Group.REFINEMENT,
                items.crushedOre(), items.pulverizedOre()));
        recipes.add(new Recipe("crush_pure_ore_cluster", "Pure Ore Cluster to Tiny Pile of Uranium", Group.REFINEMENT,
                items.pureOreCluster(), items.tinyUranium()));
        // Keep the original recipes and yields, extend the same aggregate
        // conversion to equivalent full-block variants (not partial geometry).
        var existing = recipes.stream().map(recipe -> recipe.input().getType())
                .collect(java.util.stream.Collectors.toSet());
        for (Material input : FullBlockFamilies.SAND_STONE) {
            if (existing.add(input)) vanilla(recipes, Group.STONE_VARIANTS, input, 8, ItemStack.of(Material.SAND));
        }
        for (Material input : FullBlockFamilies.BLACKSTONE) {
            if (existing.add(input)) vanilla(recipes, Group.STONE_VARIANTS, input, 8, ItemStack.of(Material.RED_SAND));
        }
        return List.copyOf(recipes);
    }

    private static void orePair(List<Recipe> recipes, String metal, Material normal, Material deep, ItemStack output) {
        vanilla(recipes, Group.ORES, normal, 1, output);
        vanilla(recipes, Group.ORES, deep, 1, output);
    }

    private static void vanilla(List<Recipe> recipes, Group group, Material input, int count, ItemStack output) {
        String key = input.getKey().getKey();
        String title = java.util.Arrays.stream(key.split("_")).map(word ->
                word.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + word.substring(1))
                .collect(java.util.stream.Collectors.joining(" "));
        recipes.add(new Recipe("crush_" + key, "Crush " + title, group, ItemStack.of(input, count), output));
    }

    private static ItemStack amount(ItemStack item, int count) {
        ItemStack copy = item.clone();
        copy.setAmount(count);
        return copy;
    }
}
