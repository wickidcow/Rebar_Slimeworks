package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Native Magic Workbench starter weapon with independent chosen layout. */
public final class VampireBladeRecipes {
    private VampireBladeRecipes() {}
    public static TechnicalCraftingRecipes.Recipe recipe(SlimeworksItems items) {
        var skull = new TechnicalCraftingRecipes.Ingredient(
                "minecraft:wither_skeleton_skull",ItemStack.of(Material.WITHER_SKELETON_SKULL));
        var rod = new TechnicalCraftingRecipes.Ingredient(
                "minecraft:blaze_rod",ItemStack.of(Material.BLAZE_ROD));
        return new TechnicalCraftingRecipes.Recipe("craft_blade_of_vampires",
                "Blade of Vampires",new TechnicalCraftingRecipes.Ingredient[]{
                        skull,null,skull,
                        null,rod,null,
                        null,null,null
                },items.bladeOfVampires());
    }
}
