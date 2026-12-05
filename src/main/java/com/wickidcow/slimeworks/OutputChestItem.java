package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.interfaces.VanillaBlockItem;
import org.bukkit.inventory.ItemStack;

/**
 * A native Slimeworks item permitted by Rebar to place its vanilla CHEST block.
 *
 * RebarItemSchema.prePlace rejects generic RebarItems without rebarBlockKey.
 * VanillaBlockItem is the upstream opt-in for a vanilla block placement.
 * Our tile-state marker and output routing are managed by OutputChestSupport.
 */
public final class OutputChestItem extends RebarItem implements VanillaBlockItem {
    public OutputChestItem(ItemStack stack) {
        super(stack);
    }
}
