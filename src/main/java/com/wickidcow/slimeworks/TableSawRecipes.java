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

    /** Lazy immutable catalog, discovered once from this server's material enum.
     * No list of species, per-click registry scans or speculative enum constants. */
    private static final class Catalog {
        private static final List<Recipe> RECIPES = discover();
    }

    public static List<Recipe> catalog() { return Catalog.RECIPES; }

    private static List<Recipe> discover() {
        var recipes = new ArrayList<Recipe>();
        var planks = java.util.Arrays.stream(Material.values())
                .filter(material -> !material.name().startsWith("LEGACY_") &&
                        material.name().endsWith("_PLANKS") && material.isItem() && material.isBlock())
                .sorted(java.util.Comparator.comparing(Material::name)).toList();
        for (Material plank : planks) {
            String prefix = plank.name().substring(0, plank.name().length() - "_PLANKS".length());
            String family = prefix.toLowerCase(Locale.ROOT);
            // Ordinary and Nether wood follow the same explicit naming contract.
            // Only existing, full-block raw inputs with a matching plank are admitted.
            for (String suffix : List.of("_LOG", "_WOOD", "_STEM", "_HYPHAE")) {
                for (String stripped : List.of("", "STRIPPED_")) {
                    addIfPresent(recipes, family, stripped + prefix + suffix, plank, 8);
                }
            }
            if (family.equals("bamboo")) {
                // Vanilla bamboo blocks yield two planks, not four like logs.
                // Keep the saw's twofold yield without overvaluing bamboo.
                addIfPresent(recipes, family, "BAMBOO_BLOCK", plank, 4);
                addIfPresent(recipes, family, "STRIPPED_BAMBOO_BLOCK", plank, 4);
                // One full mosaic is made from two half-plank slabs.
                addIfPresent(recipes, family, "BAMBOO_MOSAIC", Material.STICK, 4);
            }
            recipes.add(new Recipe(family, plank, Material.STICK, 4));
        }
        return List.copyOf(recipes);
    }

    private static void addIfPresent(List<Recipe> recipes, String family, String name,
                                     Material output, int count) {
        Material input = Material.getMaterial(name);
        if (input != null && input.isItem() && input.isBlock()) {
            recipes.add(new Recipe(family, input, output, count));
        }
    }

    public static String displayName(String key) {
        return java.util.Arrays.stream(key.split("_"))
                .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
                .collect(java.util.stream.Collectors.joining(" "));
    }
}
