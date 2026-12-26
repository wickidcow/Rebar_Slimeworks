package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.block.context.BlockCreateContext;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;

/** Rebar owns native block identity and persistence. */
public final class RainbowBlock extends RebarBlock {
    private final RainbowFamily family;

    public RainbowBlock(Block block, BlockCreateContext context) {
        super(block, context);
        family = RainbowFamily.byKey(getKey());
        setDisableBlockTextureEntity(true);
    }
    public RainbowBlock(Block block, PersistentDataContainer pdc) {
        super(block, pdc);
        family = RainbowFamily.byKey(getKey());
        setDisableBlockTextureEntity(true);
    }

    public RainbowFamily family() { return family; }

    public boolean updateColor(int phase) {
        Block block = getBlock();
        if (!family.owns(block.getType())) return false;
        Material next = family.color(phase);
        if (block.getType() == next) return true;
        BlockData before = block.getBlockData(), after = next.createBlockData();
        if (before instanceof Directional from && after instanceof Directional to &&
                to.getFaces().contains(from.getFacing())) to.setFacing(from.getFacing());
        if (before instanceof MultipleFacing from && after instanceof MultipleFacing to)
            for (var face : to.getAllowedFaces()) to.setFace(face, from.hasFace(face));
        if (before instanceof Waterlogged from && after instanceof Waterlogged to)
            to.setWaterlogged(from.isWaterlogged());
        block.setBlockData(after, false);
        return block.getType() == next;
    }

    @Override public ItemStack getDropItem(BlockBreakContext context) {
        if (!family.owns(getBlock().getType()) || !context.normallyDrops()) return null;
        return RebarRegistry.ITEMS.getOrThrow(getKey()).createNewItemStack();
    }
}
