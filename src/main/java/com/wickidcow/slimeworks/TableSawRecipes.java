package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Original shared Table Saw catalog; one plain input per click. */
public final class TableSawRecipes {
    private TableSawRecipes() {}

    public record Recipe(String family, Material inputMaterial, Material outputMaterial, int count) {
        public Recipe {
            Objects.requireNonNull(family);
            Objects.requireNonNull(inputMaterial);
            Objects.requireNonNull(outputMaterial);
            if (!inputMaterial.isItem() || !outputMaterial.isItem() || count < 1 || count > 64) {
                throw new IllegalArgumentException("Invalid Table Saw recipe");
            }
        }
        public String id() { return "saw_" + inputMaterial.getKey().getKey(); }
        public String title() { return "Saw " + displayName(inputMaterial.getKey().getKey()); }
        public ItemStack input() { return ItemStack.of(inputMaterial); }
        public ItemStack output() { return ItemStack.of(outputMaterial, count); }
    }

    public static List<Recipe> catalog() {
        var recipes = new ArrayList<Recipe>();
        for (String family : List.of("oak", "spruce", "birch", "jungle", "acacia",
                "dark_oak", "mangrove", "cherry", "pale_oak", "poplar", "crimson", "warped")) {
            String prefix = family.toUpperCase(Locale.ROOT);
            // Poplar is present in some modern material registries. No fake
            // Material or guessed alias is created on an older target.
            if (family.equals("poplar") && Material.getMaterial("POPLAR_PLANKS") == null) continue;
            Material planks = Material.valueOf(prefix + "_PLANKS");
            boolean nether = family.equals("crimson") || family.equals("warped");
            String log = prefix + (nether ? "_STEM" : "_LOG");
            String wood = prefix + (nether ? "_HYPHAE" : "_WOOD");
            for (String type : List.of(log, wood, "STRIPPED_" + log, "STRIPPED_" + wood)) {
                recipes.add(new Recipe(family, Material.valueOf(type), planks, 8));
            }
            recipes.add(new Recipe(family, planks, Material.STICK, 4));
        }
        recipes.add(new Recipe("bamboo", Material.BAMBOO_PLANKS, Material.STICK, 4));
        return List.copyOf(recipes);
    }

    public static String displayName(String key) {
        return java.util.Arrays.stream(key.split("_"))
                .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
                .collect(java.util.stream.Collectors.joining(" "));
    }
}
