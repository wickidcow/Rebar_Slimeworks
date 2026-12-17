package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/** Original candidate recipes; no ordinary listener or guide registers these yet. */
public final class RainbowShapeRecipes {
    private RainbowShapeRecipes() {}

    public static List<TechnicalCraftingRecipes.Recipe> catalog(SlimeworksItems items) {
        var result = new ArrayList<TechnicalCraftingRecipes.Recipe>();
        for (var family : RainbowShapeFamily.values()) {
            // Refuse an incomplete or mismatched registry rather than produce
            // an item that cannot be placed or safely recovered.
            var schema = RebarRegistry.ITEMS.get(family.key());
            var block = RebarRegistry.BLOCKS.get(family.key());
            if (schema == null || block == null || !schema.isType(RainbowShapeItem.class) ||
                    !family.key().equals(schema.getRebarBlockKey()) ||
                    block.getMaterial() != family.carrier() ||
                    block.getBlockClass() != RainbowShapeBlock.class ||
                    !schema.getOriginalTemplate().isSimilar(items.rainbowShape(family)))
                throw new IllegalStateException("Shape registry is not ready: " + family.key());
            // A shape recipe must consume an actual registered native concrete,
            // not just a locally constructed item template with a matching key.
            var concrete = family.concrete();
            var concreteSchema = RebarRegistry.ITEMS.get(concrete.key());
            var concreteBlock = RebarRegistry.BLOCKS.get(concrete.key());
            if (concreteSchema == null || concreteBlock == null ||
                    !concrete.key().equals(concreteSchema.getRebarBlockKey()) ||
                    concreteBlock.getMaterial() != concrete.base() ||
                    concreteBlock.getBlockClass() != RainbowBlock.class ||
                    !concreteSchema.getOriginalTemplate().isSimilar(items.rainbowBlock(concrete)))
                throw new IllegalStateException("Shape ingredient registry is not ready: " + concrete.key());
            var input = new TechnicalCraftingRecipes.Ingredient(
                    concrete.key().toString(), concreteSchema.createNewItemStack());
            var output = schema.createNewItemStack(family.carrier() == Material.STONE_SLAB ? 6 : 4);
            String id = "craft_" + family.key().getKey();
            String title = family.carrier() == Material.STONE_SLAB ? "Rainbow Slab" : "Rainbow Stairs";
            if (family.concrete().season() != RainbowFamily.Season.NORMAL)
                title += " (" + switch (family.concrete().season()) {
                    case CHRISTMAS -> "Christmas";
                    case VALENTINE -> "Valentine's Day";
                    case HALLOWEEN -> "Halloween";
                    default -> throw new IllegalStateException("Unexpected season");
                } + ")";
            if (family.carrier() == Material.STONE_SLAB) {
                // Allow any one complete horizontal row, as in ordinary crafting.
                for (int row = 0; row < 3; row++) {
                    var grid = new TechnicalCraftingRecipes.Ingredient[9];
                    for (int col = 0; col < 3; col++) grid[3*row+col] = input;
                    result.add(new TechnicalCraftingRecipes.Recipe(id + "_row_" + (row+1), title, grid, output));
                }
            } else {
                for (boolean mirror : new boolean[]{false, true}) {
                    var grid = new TechnicalCraftingRecipes.Ingredient[9];
                    for (int row = 0; row < 3; row++)
                        for (int col = 0; col <= row; col++)
                            grid[3*row + (mirror ? 2-col : col)] = input;
                    result.add(new TechnicalCraftingRecipes.Recipe(id + (mirror ? "_right" : "_left"),
                            title, grid, output));
                }
            }
        }
        return List.copyOf(result);
    }
}
