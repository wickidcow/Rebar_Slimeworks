package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.Objects;

/**
 * Candidate Sword of Beheading crafting recipe, intentionally UNREGISTERED.
 *
 * Public gameplay sources establish two Emeralds, two Magical Lump II and one
 * Blaze Rod at the Enhanced Crafting Table, but not their exact 3x3 positions.
 * This independently selected layout is for disposable testing only.
 * The normal Enhanced Crafting Table never adds this recipe.
 */
public final class BeheadingCraftingRecipe {
    private BeheadingCraftingRecipe() {}

    public static TechnicalCraftingRecipes.Recipe candidate(SlimeworksItems items,
                                                             ItemStack testOnlySword) {
        Objects.requireNonNull(items, "items");
        var schema = RebarRegistry.ITEMS.get(BeheadingWeaponSnapshot.ID);
        if (schema == null || testOnlySword == null ||
                testOnlySword.getType() != Material.IRON_SWORD ||
                testOnlySword.getAmount() != 1 || testOnlySword.getMaxStackSize() != 1 ||
                !RebarItem.isRebarItem(testOnlySword, BeheadingWeaponSnapshot.ID) ||
                !schema.getOriginalTemplate().isSimilar(testOnlySword)) {
            throw new IllegalArgumentException("A registered pristine native test sword is required");
        }

        var emerald = new TechnicalCraftingRecipes.Ingredient(
                "minecraft:emerald", ItemStack.of(Material.EMERALD));
        var lump = new TechnicalCraftingRecipes.Ingredient(
                "slimeworks:magic_lump_2", items.lump(false, 2));
        var blaze = new TechnicalCraftingRecipes.Ingredient(
                "minecraft:blaze_rod", ItemStack.of(Material.BLAZE_ROD));

        // Provisional symmetric grid: Emeralds at corners, Lumps beside
        // the center, Blaze Rod below. Do not promise legacy shape parity.
        return new TechnicalCraftingRecipes.Recipe("craft_sword_of_beheading",
                "Sword of Beheading", new TechnicalCraftingRecipes.Ingredient[]{
                        emerald, null, emerald,
                        lump, null, lump,
                        null, blaze, null
                }, testOnlySword);
    }
}
