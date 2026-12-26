package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Original shared recipe data; exact observable 3x3 pattern. */
public final class PortableCrafterRecipe {
    private PortableCrafterRecipe() {}

    public static TechnicalCraftingRecipes.Recipe recipe(SlimeworksItems items) {
        var book = new TechnicalCraftingRecipes.Ingredient("minecraft:book", ItemStack.of(Material.BOOK));
        var table = new TechnicalCraftingRecipes.Ingredient("minecraft:crafting_table", ItemStack.of(Material.CRAFTING_TABLE));
        return new TechnicalCraftingRecipes.Recipe("craft_portable_crafter", "Portable Crafter",
                new TechnicalCraftingRecipes.Ingredient[]{
                        book, table, null,
                        null, null, null,
                        null, null, null
                }, items.portableCrafter());
    }
}
