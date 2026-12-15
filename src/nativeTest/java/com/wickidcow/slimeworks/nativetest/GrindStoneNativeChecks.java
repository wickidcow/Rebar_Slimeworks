package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.GrindStoneListener;
import com.wickidcow.slimeworks.GrindStoneRecipes;
import com.wickidcow.slimeworks.CompressorListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SingleInputMachine.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.List;
import java.util.HashSet;
import java.util.logging.Logger;

final class GrindStoneNativeChecks {
    private GrindStoneNativeChecks() {}

    static void buildGrindStone(Block fence) {
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        dispenser.setType(Material.DISPENSER, false);
        face(dispenser, BlockFace.UP);
        fence.setType(Material.OAK_FENCE, false);
    }

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var chests = new OutputChestSupport(addon, items);
        testGrinding(world, items, chests, logger);
        testCompression(world, items, chests, logger);
        testSplitOutput(world, items, chests, logger);
        logger.info("SLIMEWORKS_NATIVE_GRIND_STONE_PASS (65 grinding recipes, 2 compression recipes, aggregate output capacity)");
    }

    private static void testGrinding(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block fence = world.getBlockAt(62, world.getMinHeight() + 45, 62);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        buildGrindStone(fence);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var grinder = new GrindStoneListener(items, null, logger);
        try {
            check(GrindStoneListener.hasStructure(fence), "Grind Stone not recognized");
            PoweredManualIsolationNativeChecks.expectEarlyOwnedRefusal(dispenser,
                    () -> grinder.grind(fence), "Grind Stone");
            face(dispenser, BlockFace.NORTH);
            check(grinder.grind(fence) == Status.INVALID_INVENTORY, "Wrong dispenser facing accepted");
            face(dispenser, BlockFace.UP);
            fence.setType(Material.NETHER_BRICK_FENCE, false);
            check(grinder.grind(fence) == Status.INVALID_INVENTORY, "Nether brick fence accepted");
            fence.setType(Material.SPRUCE_FENCE, false);
            check(GrindStoneListener.hasStructure(fence), "Alternate wooden fence rejected");

            var catalog = GrindStoneRecipes.catalog(items);
            check(catalog.size() == 65, "Expected 59 earlier recipes and six lump recipes");
            check(catalog.stream().noneMatch(recipe -> recipe.input().getType().name().endsWith("_SLAB") ||
                    recipe.input().getType().name().endsWith("_STAIRS") ||
                    recipe.input().getType().name().startsWith("INFESTED_")), "Partial or infested block recipe");
            check(catalog.stream().anyMatch(recipe -> recipe.input().getType() == Material.SMOOTH_RED_SANDSTONE &&
                    recipe.output().equals(ItemStack.of(Material.RED_SAND, 4))), "Red sandstone variant yield missing");
            check(catalog.stream().anyMatch(recipe -> recipe.input().getType() == Material.CHISELED_TUFF_BRICKS &&
                    recipe.output().equals(ItemStack.of(Material.GRAVEL))), "Tuff family variant missing");
            check(catalog.stream().anyMatch(recipe -> recipe.input().getType() == Material.QUARTZ_PILLAR &&
                    recipe.output().equals(ItemStack.of(Material.QUARTZ, 4))), "Quartz variant yield missing");
            var ids = new HashSet<String>();
            for (var recipe : catalog) {
                check(ids.add(recipe.id()), "Duplicate grinding recipe");
                inv.clear();
                ItemStack input = recipe.input(), output = recipe.output();
                inv.setItem(4, amount(input, 2 * input.getAmount()));
                check(grinder.grind(fence) == Status.CRAFTED && inv.getItem(0).equals(output) &&
                        inv.getItem(4).equals(input), "Incorrect recipe: " + recipe.id());
                // Results such as Prismarine can themselves be a grinding input.
                // Collect first output to exercise the same recipe repeatedly.
                inv.setItem(0, null);
                check(grinder.grind(fence) == Status.CRAFTED && inv.getItem(0).equals(output) &&
                        inv.getItem(4) == null, "Repeated recipe failed: " + recipe.id());
            }

            inv.clear();
            inv.setItem(1, ItemStack.of(Material.BASALT));
            var before = snapshot(inv);
            check(grinder.grind(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Single basalt accepted");
            inv.setItem(8, ItemStack.of(Material.BASALT, 3));
            check(grinder.grind(fence) == Status.CRAFTED && inv.getItem(0).equals(ItemStack.of(Material.BLACKSTONE)) &&
                    inv.getItem(1) == null && inv.getItem(8).getAmount() == 2, "Basalt split-stack reservation failed");
            inv.setItem(0, null);
            check(grinder.grind(fence) == Status.CRAFTED && inv.getItem(0).equals(ItemStack.of(Material.BLACKSTONE)) &&
                    inv.getItem(8) == null, "Second basalt pair failed");

            inv.clear();
            inv.setItem(0, items.syntheticDiamond());
            before = snapshot(inv);
            check(grinder.grind(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Native Synthetic Diamond substituted for vanilla Diamond");
            inv.clear();
            for (int i = 0; i < 9; i++) inv.setItem(i, ItemStack.of(Material.DIRT, 64));
            inv.setItem(0, ItemStack.of(Material.WHEAT, 2));
            inv.setItem(1, ItemStack.of(Material.BONE));
            before = snapshot(inv);
            check(grinder.grind(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "Blocked Wheat Flour fell through to a later material");

            // Routed output preserves quantities and authentic resource identities.
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark grinder Output Chest");
                var routed = new GrindStoneListener(items, chests, logger);
                inv.clear();
                inv.setItem(4, ItemStack.of(Material.WHEAT));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.COBBLESTONE, 64));
                before = snapshot(inv);
                var destBefore = snapshot(output);
                check(routed.grind(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Blocked flour mutated inventories");
                output.clear();
                check(routed.grind(fence) == Status.CRAFTED && inv.isEmpty() &&
                        output.getItem(0).equals(items.wheatFlour()) &&
                        RebarItem.isRebarItem(output.getItem(0), new NamespacedKey("slimeworks", "wheat_flour")),
                        "Wheat Flour did not route with native identity");
                output.clear();
                inv.setItem(4, ItemStack.of(Material.DIRT, 4));
                for (int i = 0; i < 4; i++) check(routed.grind(fence) == Status.CRAFTED, "Dirt grinding failed");
                check(inv.isEmpty() && output.getItem(0).equals(amount(items.stoneChunk(), 4)) &&
                        RebarItem.isRebarItem(output.getItem(0), new NamespacedKey("slimeworks", "stone_chunk")),
                        "Stone Chunk conservation or identity failed");
                check(routed.grind(fence) == Status.INPUT_MISSING, "Empty source duplicated Stone Chunk");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            fence.setType(Material.AIR, false);
            dispenser.setType(Material.AIR, false);
        }
    }

    private static void testSplitOutput(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block fence = world.getBlockAt(62, world.getMinHeight() + 45, 62);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        buildGrindStone(fence);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var grinder = new GrindStoneListener(items, null, logger);
        try {
            // One rod produces four powder; consuming one of two rods frees no slot.
            // Two partial output stacks have only three spaces combined.
            for (int i = 0; i < 9; i++) inv.setItem(i, ItemStack.of(Material.STICK, 64));
            inv.setItem(0, ItemStack.of(Material.BLAZE_ROD, 2));
            inv.setItem(1, ItemStack.of(Material.BLAZE_POWDER, 62));
            inv.setItem(2, ItemStack.of(Material.BLAZE_POWDER, 63));
            ItemStack counterfeit = ItemStack.of(Material.BLAZE_POWDER, 60);
            var meta = counterfeit.getItemMeta();
            meta.displayName(net.kyori.adventure.text.Component.text("Different powder"));
            counterfeit.setItemMeta(meta);
            inv.setItem(3, counterfeit);
            var before = snapshot(inv);
            check(grinder.grind(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "Insufficient aggregate space or counterfeit stack accepted");
            inv.setItem(2, ItemStack.of(Material.BLAZE_POWDER, 62));
            check(grinder.grind(fence) == Status.CRAFTED &&
                    inv.getItem(0).equals(ItemStack.of(Material.BLAZE_ROD)) &&
                    inv.getItem(1).equals(ItemStack.of(Material.BLAZE_POWDER, 64)) &&
                    inv.getItem(2).equals(ItemStack.of(Material.BLAZE_POWDER, 64)) &&
                    inv.getItem(3).equals(counterfeit), "Local split output lost or duplicated items");
            before = snapshot(inv);
            check(grinder.grind(fence) == Status.CRAFTED &&
                    inv.getItem(0).equals(ItemStack.of(Material.BLAZE_POWDER, 4)) &&
                    inv.getItem(1).equals(before[1]) && inv.getItem(2).equals(before[2]) &&
                    inv.getItem(3).equals(counterfeit), "Freed source slot should still accept the full result");

            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark split-output chest");
                var routed = new GrindStoneListener(items, chests, logger);
                inv.clear();
                inv.setItem(4, ItemStack.of(Material.BLAZE_ROD, 2));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.STICK, 64));
                output.setItem(1, ItemStack.of(Material.BLAZE_POWDER, 62));
                output.setItem(2, ItemStack.of(Material.BLAZE_POWDER, 63));
                output.setItem(3, counterfeit);
                before = snapshot(inv);
                var destBefore = snapshot(output);
                check(routed.grind(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Blocked aggregate chest modified inventory");
                output.setItem(2, ItemStack.of(Material.BLAZE_POWDER, 62));
                check(routed.grind(fence) == Status.CRAFTED &&
                        inv.getItem(4).equals(ItemStack.of(Material.BLAZE_ROD)) &&
                        output.getItem(1).equals(ItemStack.of(Material.BLAZE_POWDER, 64)) &&
                        output.getItem(2).equals(ItemStack.of(Material.BLAZE_POWDER, 64)) &&
                        output.getItem(3).equals(counterfeit), "Routed split output lost or duplicated items");
                before = snapshot(inv);
                destBefore = snapshot(output);
                check(routed.grind(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Full routed replay consumed another rod");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            fence.setType(Material.AIR, false);
            dispenser.setType(Material.AIR, false);
        }
    }

    private static void testCompression(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block fence = world.getBlockAt(60, world.getMinHeight() + 46, 56);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block east = dispenser.getRelative(BlockFace.EAST);
        Block west = dispenser.getRelative(BlockFace.WEST);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        dispenser.setType(Material.DISPENSER, false);
        face(dispenser, BlockFace.UP);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        east.setType(Material.PISTON, false);
        west.setType(Material.PISTON, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var compressor = new CompressorListener(items, null, logger);
        try {
            inv.setItem(1, amount(items.stoneChunk(), 3));
            inv.setItem(2, ItemStack.of(Material.PLAYER_HEAD));
            var before = snapshot(inv);
            check(compressor.compress(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Three Stone Chunks and unrelated head must not compress");
            inv.setItem(8, amount(items.stoneChunk(), 5));
            check(compressor.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(ItemStack.of(Material.COBBLESTONE)) &&
                    inv.getItem(1) == null && inv.getItem(8).equals(amount(items.stoneChunk(), 4)),
                    "Stone Chunk quantity reservation failed");
            check(compressor.compress(fence) == Status.CRAFTED &&
                    inv.getItem(0).equals(ItemStack.of(Material.COBBLESTONE, 2)) &&
                    compressor.compress(fence) == Status.INPUT_MISSING, "Stone Chunk replay failed");
            inv.clear();
            inv.setItem(1, ItemStack.of(Material.FLINT, 7));
            before = snapshot(inv);
            check(compressor.compress(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Seven Flint compressed");
            inv.setItem(8, ItemStack.of(Material.FLINT, 9));
            check(compressor.compress(fence) == Status.CRAFTED && inv.getItem(8).getAmount() == 8 &&
                    inv.getItem(0).equals(ItemStack.of(Material.COBBLESTONE)), "Flint split stacks failed");
            check(compressor.compress(fence) == Status.CRAFTED &&
                    inv.getItem(0).equals(ItemStack.of(Material.COBBLESTONE, 2)), "Flint replay failed");
            inv.clear();
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark compressor Output Chest");
                var routed = new CompressorListener(items, chests, logger);
                inv.setItem(4, amount(items.stoneChunk(), 4));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inv);
                var destBefore = snapshot(output);
                check(routed.compress(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Blocked Stone Chunk compression consumed input");
                output.clear();
                check(routed.compress(fence) == Status.CRAFTED && inv.isEmpty() &&
                        output.getItem(0).equals(ItemStack.of(Material.COBBLESTONE)), "Stone Chunk routing failed");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            for (Block b : List.of(fence, dispenser, east, west)) b.setType(Material.AIR, false);
        }
    }

    private static void face(Block dispenser, BlockFace face) {
        Directional data = (Directional) dispenser.getBlockData();
        data.setFacing(face);
        dispenser.setBlockData(data, false);
    }

    private static ItemStack amount(ItemStack item, int count) {
        ItemStack copy = item.clone();
        copy.setAmount(count);
        return copy;
    }

    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
