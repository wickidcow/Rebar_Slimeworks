package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** The first documented altar recipe; preview cells map to fixed pedestal positions. */
public final class AncientAltarRecipes {
    private AncientAltarRecipes() {}
    public static ItemStack[] blankRuneGrid(SlimeworksItems items) {
        ItemStack stone = ItemStack.of(Material.STONE);
        ItemStack lump = items.lump(false, 1);
        return new ItemStack[]{stone.clone(), lump.clone(), stone.clone(),
                lump.clone(), ItemStack.of(Material.OBSIDIAN), lump.clone(),
                stone.clone(), lump.clone(), stone.clone()};
    }
}
