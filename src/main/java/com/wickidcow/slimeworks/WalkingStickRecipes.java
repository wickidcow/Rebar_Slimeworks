package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;

/** Original, independently authored two-recipe starter weapons catalog. */
public final class WalkingStickRecipes {
    private WalkingStickRecipes() {}

    public static List<TechnicalCraftingRecipes.Recipe> catalog(SlimeworksItems items) {
        var log = new TechnicalCraftingRecipes.Ingredient("minecraft:oak_log", ItemStack.of(Material.OAK_LOG));
        var leather = new TechnicalCraftingRecipes.Ingredient("minecraft:leather", ItemStack.of(Material.LEATHER));
        return List.of(
                new TechnicalCraftingRecipes.Recipe("craft_grandmas_walking_stick",
                        "Grandma's Walking Stick", new TechnicalCraftingRecipes.Ingredient[] {
                                null, log, null,
                                null, log, null,
                                null, log, null
                        }, items.grandmasWalkingStick()),
                new TechnicalCraftingRecipes.Recipe("craft_grandpas_walking_stick",
                        "Grandpa's Walking Stick", new TechnicalCraftingRecipes.Ingredient[] {
                                leather, log, leather,
                                null, log, null,
                                null, log, null
                        }, items.grandpasWalkingStick()));
    }
}
