package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Original shared medical crafting catalog. */
public final class MedicalRecipes {
    private MedicalRecipes() {}
    public static List<Recipe> catalog(SlimeworksItems items) {
        var cloth = nativeItem("cloth", items.cloth());
        var rag = nativeItem("rag", items.rag());
        var string = vanilla(Material.STRING);
        var iron = vanilla(Material.IRON_INGOT);
        var stick = vanilla(Material.STICK);
        return List.of(
                new Recipe("craft_rag", "Rag",
                        new Ingredient[]{cloth, cloth, cloth, string, null, string, cloth, cloth, cloth},
                        items.rag().asQuantity(2)),
                new Recipe("craft_bandage", "Bandage",
                        new Ingredient[]{rag, string, rag, null, null, null, null, null, null},
                        items.bandage().asQuantity(4)),
                new Recipe("craft_splint", "Splint",
                        new Ingredient[]{null, iron, null, stick, stick, stick, null, iron, null},
                        items.splint().asQuantity(4)));
    }
    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
}
