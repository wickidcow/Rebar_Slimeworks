package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RainbowShapeBlock;
import com.wickidcow.slimeworks.RainbowShapeFamily;
import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.ItemDisplay;

import java.util.ArrayList;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * Test-only registration exercises actual Rebar packet texture objects, not
 * connected clients. No fixture IDs are registered in the production plugin.
 */
final class RainbowShapeTextureNativeChecks {
    private RainbowShapeTextureNativeChecks() {}

    static void run(World world, Logger logger) {
        var registered = new ArrayList<RainbowShapeFamily>();
        var position = world.getBlockAt(45, world.getMinHeight() + 86, 45);
        try {
            for (var family : RainbowShapeFamily.values()) {
                check(!RebarRegistry.BLOCKS.getKeys().contains(family.key()) &&
                        !RebarRegistry.ITEMS.getKeys().contains(family.key()),
                        "Prototype unexpectedly enabled for production: " + family);
                RebarBlock.register(family.key(), family.carrier(), RainbowShapeBlock.class);
                registered.add(family);
                var placed = BlockStorage.placeBlock(position, family.key());
                check(placed instanceof RainbowShapeBlock, "Native shape creation failed");
                var shape = (RainbowShapeBlock) placed;
                check(shape.family() == family && position.getType() == family.carrier(),
                        "Wrong native shape carrier");
                check(family.stateCount() == (family.carrier() == Material.STONE_SLAB ? 3 : 40),
                        "Incorrect cached state count");

                // A phase advance before first view must not initialize an entity.
                check(!shape.textureInitialized() && shape.advanceColor(1) && !shape.textureInitialized(),
                        "Unseen shape eagerly created a texture entity");
                var texture = shape.getBlockTextureEntity();
                check(texture != null && texture.isSpawned() && shape.textureInitialized() &&
                        texture.getItemDisplayTransform() == ItemDisplay.ItemDisplayTransform.FIXED,
                        "Rebar packet texture candidate was not initialized");
                check(texture.getViewers().isEmpty(), "Unexpected viewer in isolated CI world");

                if (family.carrier() == Material.STONE_SLAB) {
                    for (var type : Slab.Type.values()) {
                        var slab = (Slab) family.carrier().createBlockData();
                        slab.setType(type);
                        slab.setWaterlogged(type != Slab.Type.DOUBLE);
                        position.setBlockData(slab, false);
                        verify(shape, "slab", lower(type));
                    }
                } else {
                    for (var half : Bisected.Half.values())
                        for (var facing : java.util.List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST))
                            for (var corner : Stairs.Shape.values()) {
                                var stairs = (Stairs) family.carrier().createBlockData();
                                stairs.setHalf(half); stairs.setFacing(facing); stairs.setShape(corner);
                                stairs.setWaterlogged(true);
                                position.setBlockData(stairs, false);
                                verify(shape, "stairs", lower(half) + "/" + lower(facing) + "/" + lower(corner));
                            }
                }
                position.setType(Material.DIRT, false);
                check(!shape.advanceColor(2) && position.getType() == Material.DIRT &&
                        Key.key("minecraft:air").equals(shape.getBlockTextureItem().getData(DataComponentTypes.ITEM_MODEL)) &&
                        Key.key("minecraft:air").equals(texture.getItemStack().getData(DataComponentTypes.ITEM_MODEL)),
                        "Foreign block overwritten or retained a stale packet overlay");
                // Recovery on the same palette phase must restore the model,
                // without rewriting the replacement carrier's native state.
                position.setBlockData(family.carrier().createBlockData(), false);
                String restored = position.getBlockData().getAsString();
                check(shape.advanceColor(0) &&
                        family.model(position.getBlockData(), 0).equals(texture.getItemStack().getData(DataComponentTypes.ITEM_MODEL)) &&
                        restored.equals(position.getBlockData().getAsString()),
                        "Same-phase carrier recovery did not restore the packet model");
                BlockStorage.breakBlock(position, new BlockBreakContext.PluginBreak(position, false, true));
            }
        } finally {
            if (BlockStorage.get(position) != null)
                BlockStorage.breakBlock(position, new BlockBreakContext.PluginBreak(position, false, true));
            position.setType(Material.AIR, false);
            for (var family : registered) RebarRegistry.BLOCKS.unregister(family.key());
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPE_TEXTURE_PASS (eight schemas, cached state models, same-phase geometry refresh, foreign overlay cleanup)");
    }

    private static void verify(RainbowShapeBlock shape, String kind, String suffix) {
        var position = shape.getBlock();
        var before = position.getBlockData().getAsString();
        var palette = shape.family().concrete();
        // Do not manually refresh after changing the native geometry. Each
        // preceding loop finishes at phase zero, so the next state's first
        // update must repair the overlay even if the phase has not changed.
        for (int phase = 0; phase <= palette.colorCount(); phase++) {
            String color = palette.color(phase).getKey().getKey().replaceFirst("_concrete$", "");
            Key expected = Key.key("slimeworks:prototype/rainbow_shapes/" + kind + "/" + color + "/" + suffix);
            check(shape.advanceColor(phase) &&
                    expected.equals(shape.getBlockTextureItem().getData(DataComponentTypes.ITEM_MODEL)) &&
                    expected.equals(shape.getBlockTextureEntity().getItemStack().getData(DataComponentTypes.ITEM_MODEL)),
                    "Packet model did not update: " + expected);
            check(before.equals(position.getBlockData().getAsString()), "Color update modified collision/state");
        }
    }

    private static String lower(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
