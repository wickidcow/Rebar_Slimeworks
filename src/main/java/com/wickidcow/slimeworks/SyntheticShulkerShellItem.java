package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.interfaces.VanillaCraftingIngredientItem;
import org.bukkit.inventory.ItemStack;

/** A native shell with explicit Rebar opt-in to its corresponding vanilla recipes. */
public final class SyntheticShulkerShellItem extends RebarItem implements VanillaCraftingIngredientItem {
    public SyntheticShulkerShellItem(ItemStack stack) {
        super(stack);
    }
}
