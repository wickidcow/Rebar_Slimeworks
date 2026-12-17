package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.context.BlockCreateContext;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.inventory.ItemStack;

public final class RainbowBlockItem extends RebarItem {
    public RainbowBlockItem(ItemStack stack) { super(stack); }

    @Override public boolean prePlace(BlockCreateContext context) {
        ItemStack actual = getStack();
        ItemStack expected = RebarRegistry.ITEMS.getOrThrow(getKey()).getOriginalTemplate();
        return actual.getAmount() > 0 && actual.getAmount() <= actual.getMaxStackSize() &&
                actual.isSimilar(expected) && super.prePlace(context);
    }
}
