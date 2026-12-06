package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.interfaces.VanillaBlockItem;
import org.bukkit.inventory.ItemStack;

/** Native ritual item allowed to place its mapped vanilla tile. */
public final class RitualBlockItem extends RebarItem implements VanillaBlockItem {
    public RitualBlockItem(ItemStack stack) { super(stack); }
}
