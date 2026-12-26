package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Shared native textile/component recipes. No active machine repair behavior. */
public final class TextileRecipes {
    private TextileRecipes() {}

    public static List<Recipe> catalog(SlimeworksItems items) {
        var wool = vanilla(Material.WHITE_WOOL);
        var cloth = nativeItem("cloth", items.cloth());
        var lead = nativeItem("lead_ingot", items.ingot(MetalResource.LEAD));
        var dust = nativeItem("aluminum_dust", items.dust(MetalResource.ALUMINUM));
        var slime = vanilla(Material.SLIME_BALL);
        var paper = vanilla(Material.PAPER);
        return List.of(
                recipe("cloth", "Cloth", items.cloth().asQuantity(8),
                        wool, null, null,
                        null, null, null,
                        null, null, null),
                recipe("reinforced_cloth", "Reinforced Cloth", items.reinforcedCloth().asQuantity(2),
                        null, cloth, null,
                        cloth, lead, cloth,
                        null, cloth, null),
                recipe("duct_tape", "Duct Tape", items.ductTape().asQuantity(2),
                        dust, dust, dust,
                        slime, wool, slime,
                        paper, paper, paper));
    }

    private static Recipe recipe(String id, String title, ItemStack result, Ingredient... grid) {
        return new Recipe("craft_" + id, title, grid, result);
    }
    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
}
