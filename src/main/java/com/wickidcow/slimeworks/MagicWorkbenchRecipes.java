package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Original shaped component data shared by gameplay and guide. */
public final class MagicWorkbenchRecipes {
    private MagicWorkbenchRecipes() {}

    /** Magical Book Cover belongs at the Enhanced Crafting Table. */
    public static List<Recipe> enhanced(SlimeworksItems items) {
        Ingredient lump = nativeItem("magic_lump_2", items.lump(false, 2));
        return List.of(recipe("magical_book_cover", "Magical Book Cover", items.magicalBookCover(),
                null, lump, null,
                lump, vanilla(Material.BOOK), lump,
                null, lump, null));
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        Ingredient lump2 = nativeItem("magic_lump_2", items.lump(false, 2));
        Ingredient lump3 = nativeItem("magic_lump_3", items.lump(false, 3));
        Ingredient gold8 = nativeItem("gold_8k", items.gold(8));
        return List.of(
                recipe("common_talisman", "Common Talisman", items.commonTalisman(),
                        lump2, gold8, lump2,
                        null, vanilla(Material.EMERALD), null,
                        lump2, gold8, lump2),
                recipe("necrotic_skull", "Necrotic Skull", items.necroticSkull(),
                        lump3, null, lump3,
                        null, vanilla(Material.WITHER_SKELETON_SKULL), null,
                        lump3, null, lump3));
    }

    private static Recipe recipe(String id, String title, ItemStack output, Ingredient... grid) {
        return new Recipe("craft_" + id, title, grid, output);
    }
    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
}
