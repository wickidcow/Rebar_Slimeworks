package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.block.context.BlockCreateContext;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.block.data.type.Slab;
import io.github.pylonmc.rebar.entity.packet.BlockTextureEntity;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import io.github.pylonmc.rebar.block.BlockStorage;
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

    /**
     * Drop native identity rather than the carrier. Double slabs represent two
     * units; production registration must remain gated on safe slab merging.
     */
    @Override public ItemStack getDropItem(BlockBreakContext context) {
        if (!context.normallyDrops()) return null;
        Block block = getBlock();
        if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4))
            return null;
        var data = block.getBlockData();
        if (data.getMaterial() != family.carrier()) return null;
        ItemStack result = RebarRegistry.ITEMS.getOrThrow(getKey()).createNewItemStack();
        result.setAmount(data instanceof Slab slab && slab.getType() == Slab.Type.DOUBLE ? 2 : 1);
        return result;
    }

    /**
     * Preview a direct click on the exposed half of a native single slab.
     * No inventory, world or registry mutation. A later event adapter must
     * revalidate this proposal, check protection and entity collisions, and
     * commit exactly one authentic item debit (except in creative mode).
     * Side-click/adjacent merges are deliberately not authorized by this path.
     */
    public Slab previewDirectMerge(ItemStack held, BlockFace clickedFace) {
        if (!Bukkit.isPrimaryThread() || family.carrier() != org.bukkit.Material.STONE_SLAB ||
                held == null || held.getAmount() < 1 || held.getAmount() > held.getMaxStackSize())
            return null;
        Block block = getBlock();
        if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) ||
                BlockStorage.get(block) != this) return null;
        if (!(block.getBlockData() instanceof Slab slab) || slab.getMaterial() != family.carrier())
            return null;
        if (!((slab.getType() == Slab.Type.BOTTOM && clickedFace == BlockFace.UP) ||
                (slab.getType() == Slab.Type.TOP && clickedFace == BlockFace.DOWN))) return null;
        if (!held.isSimilar(RebarRegistry.ITEMS.getOrThrow(getKey()).getOriginalTemplate()))
            return null;
        // A double slab has no waterlogged state; only the detached proposal changes.
        Slab result = (Slab) slab.clone();
        result.setWaterlogged(false);
        result.setType(Slab.Type.DOUBLE);
        return result;
    }

    /**
     * Prepare an exact, detached hand debit for a dry direct merge. This is
     * still read-only: a future event adapter must obtain protection approval
     * and revalidate the plan immediately before any debit or world write.
     * Waterlogged slabs are deliberately deferred until fluid handling exists.
     */
    public DryMergePlan prepareDryDirectMerge(ItemStack held, BlockFace face, boolean creative) {
        Slab result = previewDirectMerge(held, face);
        if (result == null) return null;
        Block block = getBlock();
        if (!(block.getBlockData() instanceof Slab before) || before.isWaterlogged()) return null;
        // Test only the newly occupied half, not the already solid half.
        double y = block.getY();
        double low = y + (before.getType() == Slab.Type.BOTTOM ? 0.5 : 0.0);
        var added = new org.bukkit.util.BoundingBox(block.getX(), low, block.getZ(),
                block.getX() + 1.0, low + 0.5, block.getZ() + 1.0);
        // Paper's collision check includes hard entities, blocks and world border,
        // but not every living entity. Conservatively refuse any nearby entity
        // overlapping the new half, including items and non-solid entities.
        if (block.getWorld().hasCollisionsIn(added) ||
                !block.getWorld().getNearbyEntities(added,
                        entity -> entity.getBoundingBox().overlaps(added)).isEmpty()) return null;
        return new DryMergePlan(this, before, result, held, face, creative);
    }

    /** Short-lived, main-thread-only proposal; not a durable reservation. */
    public static final class DryMergePlan {
        private final RainbowShapeBlock owner;
        private final Slab before;
        private final Slab after;
        private final ItemStack original;
        private final BlockFace face;
        private final boolean creative;

        private DryMergePlan(RainbowShapeBlock owner, Slab before, Slab after,
                             ItemStack original, BlockFace face, boolean creative) {
            this.owner = owner;
            this.before = (Slab) before.clone();
            this.after = (Slab) after.clone();
            this.original = original.clone();
            this.face = face;
            this.creative = creative;
        }

        public Slab before() { return (Slab) before.clone(); }
        public Slab after() { return (Slab) after.clone(); }
        public ItemStack original() { return original.clone(); }
        public ItemStack remainder() {
            if (!creative && original.getAmount() == 1) return null;
            ItemStack result = original.clone();
            if (!creative) result.setAmount(result.getAmount() - 1);
            return result;
        }

        /** Recheck identity, exact hand quantity, game mode, geometry and collision. */
        public boolean isCurrent(ItemStack held, boolean nowCreative) {
            if (!Bukkit.isPrimaryThread() || nowCreative != creative || !original.equals(held))
                return false;
            DryMergePlan current = owner.prepareDryDirectMerge(held, face, nowCreative);
            return current != null && before.equals(current.before) && after.equals(current.after);
        }
    }

    public boolean textureInitialized() { return textureInitialized; }
}
