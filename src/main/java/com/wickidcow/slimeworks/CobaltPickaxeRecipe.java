package com.wickidcow.slimeworks;

import org.bukkit.inventory.ItemStack;

/** Core Tools: native high-enchant iron pickaxe, no mining event handler. */
public final class CobaltPickaxeRecipe {
    private CobaltPickaxeRecipe() {}
    public static TechnicalCraftingRecipes.Recipe recipe(SlimeworksItems items) {
        var cobalt = new TechnicalCraftingRecipes.Ingredient("slimeworks:cobalt_ingot",items.cobalt());
        var nickel = new TechnicalCraftingRecipes.Ingredient("slimeworks:nickel_ingot",items.nickel());
        // Conventional pickaxe shape; historical cell positions require live verification.
        return new TechnicalCraftingRecipes.Recipe("craft_cobalt_pickaxe","Cobalt Pickaxe",
                new TechnicalCraftingRecipes.Ingredient[]{
                        cobalt,cobalt,cobalt,
                        null,nickel,null,
                        null,nickel,null
                },items.cobaltPickaxe());
    }
}
