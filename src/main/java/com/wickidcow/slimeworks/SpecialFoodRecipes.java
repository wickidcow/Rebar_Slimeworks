package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Original specialty food recipes, shared by station and guide. */
public final class SpecialFoodRecipes {
    private SpecialFoodRecipes() {}

    private static Ingredient plain(Material type) {
        return new Ingredient(type.getKey().toString(), ItemStack.of(type));
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        var kelp = plain(Material.DRIED_KELP);
        var sugar = plain(Material.SUGAR);
        var salt = new Ingredient("slimeworks:salt", items.salt());
        return List.of(
                new Recipe("craft_kelp_cookie", "Kelp Cookie",
                        new Ingredient[]{kelp,null,kelp,null,sugar,null,kelp,null,kelp},
                        items.kelpCookie().asQuantity(2)),
                new Recipe("craft_monster_jerky", "Monster Jerky",
                        new Ingredient[]{salt,plain(Material.ROTTEN_FLESH),null,null,null,null,null,null,null},
                        items.monsterJerky()),
                new Recipe("craft_fortune_cookie", "Fortune Cookie",
                        new Ingredient[]{plain(Material.PAPER),plain(Material.COOKIE),null,null,null,null,null,null,null},
                        items.fortuneCookie()));
    }
}
