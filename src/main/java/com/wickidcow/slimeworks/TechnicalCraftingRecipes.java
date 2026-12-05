package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Objects;

/** Original shared shaped recipes; guide templates and exact planner IDs cannot diverge. */
public final class TechnicalCraftingRecipes {
    private TechnicalCraftingRecipes() {}

    public record Ingredient(String id, ItemStack stack) {
        public Ingredient {
            Objects.requireNonNull(id);
            stack = Objects.requireNonNull(stack).clone();
            if (stack.getType().isAir() || stack.getAmount() < 1 ||
                    stack.getAmount() > stack.getMaxStackSize()) {
                throw new IllegalArgumentException("Invalid technical ingredient: " + id);
            }
        }
        @Override public ItemStack stack() { return stack.clone(); }
    }

    public record Recipe(String id, String title, Ingredient[] grid, ItemStack output) {
        public Recipe {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            if (grid == null || grid.length != 9) throw new IllegalArgumentException("Expected nine cells");
            grid = grid.clone();
            output = Objects.requireNonNull(output).clone();
            if (output.getType().isAir() || output.getAmount() < 1 ||
                    output.getAmount() > output.getMaxStackSize()) {
                throw new IllegalArgumentException("Invalid technical output: " + id);
            }
            patternOf(grid);
        }
        @Override public Ingredient[] grid() { return grid.clone(); }
        @Override public ItemStack output() { return output.clone(); }
        public GridPattern pattern() { return patternOf(grid); }
        public ItemStack[] inputs() {
            ItemStack[] result = new ItemStack[9];
            for (int i = 0; i < 9; i++) if (grid[i] != null) result[i] = grid[i].stack();
            return result;
        }
        private static GridPattern patternOf(Ingredient[] grid) {
            String[] ids = new String[9];
            int[] quantities = new int[9];
            for (int i = 0; i < 9; i++) {
                if (grid[i] != null) {
                    ids[i] = grid[i].id();
                    quantities[i] = grid[i].stack().getAmount();
                }
            }
            return new GridPattern(ids, quantities);
        }
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        Ingredient lapis = vanilla(Material.LAPIS_BLOCK);
        Ingredient redstoneBlock = vanilla(Material.REDSTONE_BLOCK);
        Ingredient redstone = vanilla(Material.REDSTONE);
        Ingredient board = nativeItem("basic_circuit_board", items.basicCircuitBoard());
        Ingredient sapphire = nativeItem("synthetic_sapphire", items.syntheticSapphire());
        Ingredient diamond = nativeItem("synthetic_diamond", items.syntheticDiamond());
        Ingredient glass = vanilla(Material.GLASS);
        Ingredient silicon = nativeItem("silicon", items.silicon());
        Ingredient ferrosilicon = nativeItem("ferrosilicon", items.ferrosilicon());
        return List.of(
                new Recipe("craft_advanced_circuit_board", "Advanced Circuit Board",
                        new Ingredient[]{
                                lapis, lapis, lapis,
                                redstoneBlock, board, redstoneBlock,
                                lapis, lapis, lapis
                        }, items.advancedCircuitBoard()),
                new Recipe("craft_power_crystal", "Power Crystal",
                        new Ingredient[]{
                                redstone, sapphire, redstone,
                                sapphire, diamond, sapphire,
                                redstone, sapphire, redstone
                        }, items.powerCrystal()),
                new Recipe("craft_solar_panel", "Photovoltaic Cell",
                        new Ingredient[]{
                                glass, glass, glass,
                                silicon, silicon, silicon,
                                ferrosilicon, ferrosilicon, ferrosilicon
                        }, items.photovoltaicCell()));
    }

    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
}
