package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.block.context.BlockCreateContext;
import io.github.pylonmc.rebar.entity.packet.BlockTextureEntity;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;

/** Candidate packet renderer. CI registers this class; production does not yet. */
public final class RainbowShapeBlock extends RebarBlock {
    private final RainbowShapeFamily family;
    private volatile int phase;
    private volatile boolean textureInitialized;

    public RainbowShapeBlock(Block block, BlockCreateContext context) {
        super(block, context);
        family = RainbowShapeFamily.byKey(getKey());
    }

    public RainbowShapeBlock(Block block, PersistentDataContainer pdc) {
        super(block, pdc);
        family = RainbowShapeFamily.byKey(getKey());
    }

    public RainbowShapeFamily family() { return family; }

    @Override public ItemStack getBlockTextureItem() {
        // Preserve Rebar's display marker and state metadata. Unlike its default
        // air model, this candidate requires the matching prototype pack.
        ItemStack item = super.getBlockTextureItem();
        Key model = family.model(getBlock().getBlockData(), phase);
        item.setData(DataComponentTypes.ITEM_MODEL, model == null ? Key.key("minecraft:air") : model);
        return item;
    }

    @Override protected BlockTextureEntity setupBlockTexture(BlockTextureEntity entity) {
        // Do not invoke the superclass setup, which resets ITEM_MODEL to air.
        entity.setItemStack(getBlockTextureItem());
        entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
        entity.spawn();
        textureInitialized = true;
        return entity;
    }

    /**
     * On the main thread, update only the visual phase. Do not create a packet
     * entity just because an unseen block was visited by a future animation queue.
     * Rebar's own dirty-metadata transport is responsible for viewer delivery.
     */
    public boolean advanceColor(int newPhase) {
        if (!getBlock().getWorld().isChunkLoaded(getBlock().getX() >> 4, getBlock().getZ() >> 4))
            return false;
        Key model = family.model(getBlock().getBlockData(), newPhase);
        if (model != null) phase = family.phaseIndex(newPhase);
        if (textureInitialized) {
            // The geometry can change while the palette phase stays the same
            // (slab merge, stair corner/half change). Compare the actual packet
            // model rather than the phase, and clear a stale overlay on a
            // foreign carrier. Do not create textures for unseen blocks.
            Key desired = model == null ? Key.key("minecraft:air") : model;
            var entity = getBlockTextureEntity();
            if (entity != null && !desired.equals(entity.getItemStack().getData(DataComponentTypes.ITEM_MODEL)))
                refreshBlockTextureItem();
        }
        return model != null;
    }

    public boolean textureInitialized() { return textureInitialized; }
}
