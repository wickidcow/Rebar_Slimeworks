package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.block.context.BlockCreateContext;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Bukkit;
import org.bukkit.block.data.type.Slab;
import org.bukkit.inventory.ItemStack;

/**
 * Candidate item admission for ordinary single-block player placement.
 * Never let vanilla slab merging convert one authentic item plus a vanilla
 * slab into a two-item native double. Direct merges require the separate
 * authorized transaction; this hook deliberately does not perform them.
 */
public final class RainbowShapeItem extends RebarItem {
    public RainbowShapeItem(ItemStack stack) { super(stack); }

    @Override public boolean prePlace(BlockCreateContext context) {
        return admits(context) && super.prePlace(context);
    }

    @Override public RebarBlock place(BlockCreateContext context) {
        // Rebar performs prePlace at LOWEST and place at MONITOR. Recheck
        // state/authenticity without redispatching the permission event.
        return admits(context) ? super.place(context) : null;
    }

    private boolean admits(BlockCreateContext context) {
        if (!Bukkit.isPrimaryThread() ||
                !(context instanceof BlockCreateContext.PlayerPlace playerPlace)) return false;
        var event = playerPlace.getEvent();
        if (event.isCancelled() || !event.canBuild()) return false;
        ItemStack actual = getStack();
        var schema = RebarRegistry.ITEMS.get(getKey());
        var blockSchema = RebarRegistry.BLOCKS.get(getKey());
        if (schema == null || blockSchema == null ||
                !schema.isType(RainbowShapeItem.class) ||
                !getKey().equals(schema.getRebarBlockKey()) ||
                actual.getAmount() < 1 || actual.getAmount() > actual.getMaxStackSize() ||
                !actual.isSimilar(schema.getOriginalTemplate()) ||
                !actual.equals(context.getItem()) || !actual.equals(event.getItemInHand()))
            return false;
        var family = RainbowShapeFamily.byKey(getKey());
        if (blockSchema.getMaterial() != family.carrier() ||
                blockSchema.getBlockClass() != RainbowShapeBlock.class) return false;
        var block = context.getBlock();
        if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) ||
                BlockStorage.get(block) != null) return false;
        var current = block.getBlockData();
        if (family.model(current, 0) == null) return false;
        // The event contains the state before the vanilla placement. Both
        // the previous slab and the resulting DOUBLE are independently denied.
        if (family.carrier() == org.bukkit.Material.STONE_SLAB) {
            if (event.getBlockReplacedState().getBlockData() instanceof Slab ||
                    !(current instanceof Slab slab) || slab.getType() == Slab.Type.DOUBLE)
                return false;
        }
        return true;
    }
}
