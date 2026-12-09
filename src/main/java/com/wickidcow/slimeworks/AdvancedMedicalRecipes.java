package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Independently authored shared Vitamins and Medicine crafting catalog. */
public final class AdvancedMedicalRecipes {
    private AdvancedMedicalRecipes() {}
    public static List<Recipe> catalog(SlimeworksItems items) {
        var can = nativeItem("can", items.tinCan());
        var vitamins = nativeItem("vitamins", items.vitamins());
        var cream = nativeItem("heavy_cream", items.heavyCream());
        return List.of(
                new Recipe("craft_vitamins", "Vitamins",
                        new Ingredient[]{can,vanilla(Material.APPLE),vanilla(Material.RED_MUSHROOM),
                                vanilla(Material.SUGAR),null,null,null,null,null}, items.vitamins()),
                new Recipe("craft_medicine", "Medicine",
                        new Ingredient[]{vitamins,vanilla(Material.GLASS_BOTTLE),cream,
                                null,null,null,null,null,null}, items.medicine()));
    }
    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
}
