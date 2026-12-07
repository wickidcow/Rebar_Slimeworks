package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Independently authored core ingredient catalog for food and medical progression. */
public final class DairyAndCanRecipes {
    private DairyAndCanRecipes() {}
    public static List<Recipe> catalog(SlimeworksItems items) {
        var tin = nativeItem("tin_ingot", items.ingot(MetalResource.TIN));
        var salt = nativeItem("salt", items.salt());
        var cream = nativeItem("heavy_cream", items.heavyCream());
        var milk = new Ingredient("minecraft:milk_bucket", ItemStack.of(Material.MILK_BUCKET));
        return List.of(
                new Recipe("craft_can", "Tin Can",
                        new Ingredient[]{tin,tin,tin,tin,null,tin,tin,tin,tin},
                        items.tinCan().asQuantity(8)),
                new Recipe("craft_heavy_cream", "Heavy Cream",
                        new Ingredient[]{milk,null,null,null,null,null,null,null,null},
                        items.heavyCream().asQuantity(2)),
                new Recipe("craft_cheese", "Cheese",
                        new Ingredient[]{milk,salt,null,null,null,null,null,null,null},
                        items.cheese()),
                new Recipe("craft_butter", "Butter",
                        new Ingredient[]{cream,salt,null,null,null,null,null,null,null},
                        items.butter()));
    }

    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
}
