package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RainbowShapeBlock;
import com.wickidcow.slimeworks.RainbowShapeFamily;
import com.wickidcow.slimeworks.RainbowShapeItem;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Test-only schemas in a remote chunk, registered before that chunk is
 * loaded on each boot. Production schemas, guide and assets stay untouched.
 * Color phase is deliberately transient; geometry and item identity persist.
 */
final class RainbowShapeRestartNativeChecks {
    private RainbowShapeRestartNativeChecks() {}

    private static final int CX = 64, CZ = 64;
    private static final int X = CX*16, Z = CZ*16;

    private record Saved(RainbowShapeFamily family, BlockData data, int count) {}

    private static List<Saved> fixtures() {
        var result = new ArrayList<Saved>();
        for (var family : RainbowShapeFamily.values()) {
            if (family.carrier() == Material.STONE_SLAB) {
                for (var type : Slab.Type.values()) {
                    var slab = (Slab) family.carrier().createBlockData();
                    slab.setType(type);
                    // Test a wet single, dry single and dry merged double.
                    slab.setWaterlogged(type == Slab.Type.TOP);
                    result.add(new Saved(family, slab, type == Slab.Type.DOUBLE ? 2 : 1));
                }
            } else {
                for (var half : Bisected.Half.values()) {
                    var stairs = (Stairs) family.carrier().createBlockData();
                    stairs.setHalf(half);
                    stairs.setFacing(half == Bisected.Half.TOP ? BlockFace.WEST : BlockFace.NORTH);
                    stairs.setShape(Stairs.Shape.STRAIGHT);
                    stairs.setWaterlogged(half == Bisected.Half.TOP);
                    result.add(new Saved(family, stairs, 1));
                }
            }
        }
        return List.copyOf(result);
    }

    private static Block position(World world, int index) {
        // Five columns and four rows, with two full blocks between fixtures.
        return world.getBlockAt(X+2+(index%5)*3, world.getMinHeight()+91, Z+2+(index/5)*3);
    }

    private static Block ordinary(World world) {
        return world.getBlockAt(X+2, world.getMinHeight()+91, Z+14);
    }

    private static void register(World world, SlimeworksItems items) {
        // Register only before loading this remote chunk, otherwise Rebar
        // could correctly reconstruct an unregistered schema as a phantom.
        check(!world.isChunkLoaded(CX, CZ), "Remote shape fixture chunk already loaded");
        for (var family : RainbowShapeFamily.values()) {
            check(RebarRegistry.ITEMS.get(family.key()) == null &&
                    RebarRegistry.BLOCKS.get(family.key()) == null,
                    "Unexpected production shape registration: " + family);
            RebarItem.register(RainbowShapeItem.class, items.rainbowShape(family)).withBlock(family.key());
            RebarBlock.register(RainbowShapeBlock.class, family.carrier(), family.key());
        }
    }

    static void stage(World world, SlimeworksItems items, Logger logger) {
        stage(world, items, logger, false);
    }

    static void stage(World world, SlimeworksItems items, Logger logger, boolean livePreview) {
        if (!livePreview) register(world, items);
        for (var family : RainbowShapeFamily.values()) {
            var schema = RebarRegistry.ITEMS.get(family.key());
            check(schema != null && family.key().equals(schema.getRebarBlockKey()),
                    "Shape Rebar item-to-block registration missing: " + family.key());
        }
        world.getChunkAt(CX, CZ);
        var cases = fixtures();
        check(cases.size() == 20, "Expected twenty shape fixtures");
        var hand = Bukkit.createInventory(null, 9);
        try {
            for (int i=0; i<cases.size(); i++) {
                var saved = cases.get(i);
                Block block = position(world, i);
                var placed = BlockStorage.placeBlock(block, saved.family().key());
                check(placed instanceof RainbowShapeBlock, "Could not stage shape " + i);
                var shape = (RainbowShapeBlock) placed;
                if (saved.count() == 2) {
                    // Do not forge a double by writing DOUBLE in the fixture.
                    // Create it by consuming a second authentic native slab.
                    var single = (Slab) saved.family().carrier().createBlockData();
                    single.setType(Slab.Type.BOTTOM);
                    single.setWaterlogged(false);
                    block.setBlockData(single, false);
                    hand.setItem(0, items.rainbowShape(saved.family()));
                    var plan = shape.prepareDryDirectMerge(hand.getItem(0), BlockFace.UP, false);
                    check(plan != null && plan.commitAuthorized(hand, 0, () -> false, logger) &&
                            (hand.getItem(0) == null || hand.getItem(0).getType().isAir()),
                            "Staged double did not debit its second slab");
                } else {
                    block.setBlockData(saved.data().clone(), false);
                }
                check(saved.data().equals(block.getBlockData()) && shape.advanceColor(1),
                        "Could not stage exact shape geometry " + i);
                check(items.rainbowShape(saved.family()).asQuantity(saved.count())
                                .equals(shape.getDropItem(new BlockBreakContext.PluginBreak(block))),
                        "Staged shape has wrong native quantity " + i);
            }
        } finally {
            hand.clear();
        }
        var plain = (Slab) Material.STONE_SLAB.createBlockData();
        plain.setType(Slab.Type.DOUBLE);
        ordinary(world).setBlockData(plain, false);
        check(BlockStorage.get(ordinary(world)) == null, "Ordinary double gained identity");
        // Leave the actual blocks to Rebar's normal save/unload/shutdown path.
        // Do not unregister schemas while saved native blocks are still live.
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPES_STAGED (20 shapes including four paid doubles)");
    }

    static void verify(World world, SlimeworksItems items, Logger logger) {
        verify(world, items, logger, false);
    }

    static void verify(World world, SlimeworksItems items, Logger logger, boolean livePreview) {
        if (!livePreview) register(world, items);
        world.getChunkAt(CX, CZ);
        var cases = fixtures();
        try {
            for (int i=0; i<cases.size(); i++) {
                var saved = cases.get(i);
                Block block = position(world, i);
                var restored = BlockStorage.get(block);
                check(restored instanceof RainbowShapeBlock, "Shape identity lost on restart " + i);
                var shape = (RainbowShapeBlock) restored;
                check(shape.family() == saved.family() && saved.family().key().equals(shape.getKey()) &&
                        saved.data().equals(block.getBlockData()), "Restored shape geometry or ID differs " + i);
                check(shape.advanceColor(3) && RainbowShapeTextureNativeChecks.routeMatches(
                                shape.getBlockTextureItem(), saved.family().model(saved.data(), 3), saved.family()),
                        "Restored shape cannot animate " + i);
                check(saved.data().equals(block.getBlockData()), "Animation altered restored collision " + i);
                var expected = items.rainbowShape(saved.family()).asQuantity(saved.count());
                var drops = BlockStorage.breakBlock(block, new BlockBreakContext.PluginBreak(block, true, true));
                check(drops != null && drops.size() == 1 && expected.equals(drops.getFirst().getItemStack()) &&
                        RebarItem.isRebarItem(drops.getFirst().getItemStack(), saved.family().key()) &&
                        BlockStorage.get(block) == null,
                        "Restored block did not return its exact native quantity " + i);
                for (var drop : drops) drop.remove();
            }
            var plain = ordinary(world);
            check(BlockStorage.get(plain) == null && plain.getBlockData() instanceof Slab slab &&
                    slab.getType() == Slab.Type.DOUBLE && slab.getMaterial() == Material.STONE_SLAB,
                    "Ordinary double changed across restart");
        } finally {
            for (int i=0; i<cases.size(); i++) {
                Block block = position(world, i);
                if (BlockStorage.get(block) instanceof RainbowShapeBlock)
                    BlockStorage.breakBlock(block, new BlockBreakContext.PluginBreak(block, false, true));
            }
            ordinary(world).setType(Material.AIR, false);
            if (!livePreview) for (var family : RainbowShapeFamily.values()) {
                RebarRegistry.BLOCKS.unregister(family.key());
                RebarRegistry.ITEMS.unregister(family.key());
            }
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPES_RESTART_PASS (native IDs, geometry, waterlogging, exact break drops)");
    }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
