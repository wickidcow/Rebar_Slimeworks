package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.PressureChamberListener;
import com.wickidcow.slimeworks.SingleInputMachine.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.SmelteryListener;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/** Actual native Paper inventories, not a claim of connected-client verification. */
final class CarbonadoNativeChecks {
    private CarbonadoNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        OutputChestSupport chests = new OutputChestSupport(addon, items);
        testChunk(world, items, chests, logger);
        testPressure(world, items, chests, logger);
        testRaw(world, items, chests, logger);
        logger.info("SLIMEWORKS_NATIVE_CARBONADO_PASS (shaped Carbon Chunk, pressure, raw and final Carbonado)");
    }

    private static void testChunk(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block table = world.getBlockAt(42, world.getMinHeight() + 42, 42);
        Block dispenser = table.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        dispenser.setType(Material.DISPENSER, false);
        table.setType(Material.CRAFTING_TABLE, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        try {
            var local = new EnhancedCraftingListener(items, logger);
            fillGrid(inv, items, 1);
            check(local.craft(table) == Outcome.CRAFTED && inv.getItem(0).equals(items.carbonChunk()),
                    "Exact Carbon Chunk shape failed");
            check(RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "carbon_chunk")),
                    "Missing Carbon Chunk ID");
            check(local.craft(table) == Outcome.PATTERN_MISMATCH, "Crafted Chunk was consumed again");

            fillGrid(inv, items, 1);
            inv.setItem(4, items.compressedCarbon());
            inv.setItem(0, ItemStack.of(Material.FLINT));
            var before = snapshot(inv);
            check(local.craft(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                    "Misplaced Flint accepted");
            fillGrid(inv, items, 1);
            ItemStack fake = ItemStack.of(Material.PLAYER_HEAD);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:compressed_carbon"));
            inv.setItem(8, fake);
            before = snapshot(inv);
            check(local.craft(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                    "Model-only Carbon accepted");

            fillGrid(inv, items, 2);
            before = snapshot(inv);
            check(local.craft(table) == Outcome.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "Full nine-slot stacked grid must not lose ingredients");
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark test Output Chest");
                var routed = new EnhancedCraftingListener(items, logger, chests);
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                var destBefore = snapshot(output);
                check(routed.craft(table) == Outcome.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv))
                        && Arrays.equals(destBefore, snapshot(output)), "Blocked external chunk craft mutated inventory");
                output.clear();
                check(routed.craft(table) == Outcome.CRAFTED && output.getItem(0).equals(items.carbonChunk()),
                        "First external Chunk failed");
                for (int i = 0; i < 9; i++) check(inv.getItem(i).getAmount() == 1, "One recipe per click");
                check(routed.craft(table) == Outcome.CRAFTED && inv.isEmpty()
                        && output.getItem(0).equals(amount(items.carbonChunk(), 2)),
                        "Second external Chunk failed to stack");
                check(routed.craft(table) == Outcome.PATTERN_MISMATCH, "Empty grid produced extra Chunk");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            table.setType(Material.AIR, false);
            dispenser.setType(Material.AIR, false);
        }
    }

    static List<Block> buildPressure(Block bottom, BlockFace a, BlockFace b) {
        List<Block> blocks = new ArrayList<>();
        Block middle = bottom.getRelative(BlockFace.UP);
        Block top = bottom.getRelative(BlockFace.UP, 2);
        place(blocks, bottom, Material.CAULDRON);
        place(blocks, middle, Material.GLASS);
        place(blocks, top, Material.DISPENSER);
        var direction = (Directional) top.getBlockData();
        direction.setFacing(BlockFace.DOWN);
        top.setBlockData(direction, false);
        for (BlockFace side : List.of(a, b)) {
            place(blocks, bottom.getRelative(side), Material.PISTON);
            place(blocks, middle.getRelative(side), Material.PISTON);
            place(blocks, top.getRelative(side), Material.SMOOTH_STONE_SLAB);
        }
        return blocks;
    }

    private static void place(List<Block> blocks, Block block, Material material) {
        block.setType(material, false);
        blocks.add(block);
    }

    private static void testPressure(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block bottom = world.getBlockAt(44, world.getMinHeight() + 42, 44);
        List<Block> structure = buildPressure(bottom, BlockFace.EAST, BlockFace.WEST);
        Block top = bottom.getRelative(BlockFace.UP, 2);
        Block chest = top.getRelative(BlockFace.NORTH);
        Inventory inv = ((Dispenser) top.getState()).getInventory();
        var machine = new PressureChamberListener(items, null, logger);
        try {
            check(PressureChamberListener.hasStructure(bottom), "E/W pressure structure invalid");
            PoweredManualIsolationNativeChecks.expectEarlyOwnedRefusal(top,
                    () -> machine.press(bottom), "Pressure Chamber");
            inv.setItem(5, amount(items.carbonChunk(), 2));
            var before = snapshot(inv);
            var direction = (Directional) top.getBlockData();
            direction.setFacing(BlockFace.UP);
            top.setBlockData(direction, false);
            check(machine.press(bottom) == Status.INVALID_INVENTORY && Arrays.equals(before, snapshot(inv)),
                    "Wrong dispenser facing accepted");
            direction.setFacing(BlockFace.DOWN);
            top.setBlockData(direction, false);
            Block side = bottom.getRelative(BlockFace.EAST);
            side.setType(Material.AIR, false);
            check(machine.press(bottom) == Status.INVALID_INVENTORY && Arrays.equals(before, snapshot(inv)),
                    "Missing lower piston accepted");
            side.setType(Material.PISTON, false);
            check(machine.press(bottom) == Status.CRAFTED && inv.getItem(0).equals(items.syntheticDiamond())
                    && inv.getItem(5).equals(items.carbonChunk()), "Native Diamond processing failed");
            check(machine.press(bottom) == Status.CRAFTED && inv.getItem(0).equals(amount(items.syntheticDiamond(), 2))
                    && machine.press(bottom) == Status.INPUT_MISSING, "Diamond stacking or replay failed");
            check(RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "synthetic_diamond")),
                    "Synthetic Diamond has no native ID");

            inv.clear();
            ItemStack fake = ItemStack.of(Material.PLAYER_HEAD);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:raw_carbonado"));
            inv.setItem(0, fake);
            before = snapshot(inv);
            check(machine.press(bottom) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Counterfeit Raw Carbonado accepted");
            for (int i = 0; i < 9; i++) inv.setItem(i, ItemStack.of(Material.DIRT, 64));
            inv.setItem(2, amount(items.rawCarbonado(), 2));
            before = snapshot(inv);
            check(machine.press(bottom) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "Blocked pressure result lost ingredients");
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark pressure output");
                var routed = new PressureChamberListener(items, chests, logger);
                inv.clear();
                inv.setItem(4, amount(items.rawCarbonado(), 2));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inv);
                var destBefore = snapshot(output);
                check(routed.press(bottom) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv))
                        && Arrays.equals(destBefore, snapshot(output)), "Blocked external pressure mutated inventories");
                output.clear();
                check(routed.press(bottom) == Status.CRAFTED && routed.press(bottom) == Status.CRAFTED &&
                        inv.isEmpty() && output.getItem(0).equals(amount(items.carbonado(), 2)),
                        "Carbonado output routing/stacking failed");
                check(RebarItem.isRebarItem(output.getItem(0), new NamespacedKey("slimeworks", "carbonado")),
                        "Carbonado native ID missing");
                check(routed.press(bottom) == Status.INPUT_MISSING, "Pressure output duplicated");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
            inv.clear();
            for (Block block : structure) block.setType(Material.AIR, false);
            structure = buildPressure(bottom, BlockFace.NORTH, BlockFace.SOUTH);
            check(PressureChamberListener.hasStructure(bottom), "N/S pressure structure invalid");
            Inventory rotated = ((Dispenser) top.getState()).getInventory();
            rotated.setItem(0, items.carbonChunk());
            check(machine.press(bottom) == Status.CRAFTED && rotated.getItem(0).equals(items.syntheticDiamond()),
                    "Rotated Pressure Chamber did not process");
            rotated.clear();
        } finally {
            if (top.getState() instanceof Dispenser dispenser) dispenser.getInventory().clear();
            for (Block block : structure) block.setType(Material.AIR, false);
        }
    }

    private static void testRaw(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block fence = world.getBlockAt(46, world.getMinHeight() + 42, 46);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block east = dispenser.getRelative(BlockFace.EAST);
        Block west = dispenser.getRelative(BlockFace.WEST);
        Block fire = dispenser.getRelative(BlockFace.DOWN);
        Block base = fire.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        List<Block> structure = new ArrayList<>();
        place(structure, base, Material.NETHERRACK);
        place(structure, fire, Material.FIRE);
        place(structure, dispenser, Material.DISPENSER);
        place(structure, fence, Material.NETHER_BRICK_FENCE);
        place(structure, east, Material.NETHER_BRICKS);
        place(structure, west, Material.NETHER_BRICKS);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var machine = new SmelteryListener(items, null, logger);
        try {
            inv.setItem(1, ItemStack.of(Material.DIAMOND));
            inv.setItem(4, items.carbonChunk());
            inv.setItem(8, ItemStack.of(Material.GLASS_PANE));
            var before = snapshot(inv);
            check(machine.smelt(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Vanilla Diamond substituted for Synthetic Diamond");
            inv.setItem(1, amount(items.syntheticDiamond(), 2));
            inv.setItem(4, amount(items.carbonChunk(), 2));
            inv.setItem(8, ItemStack.of(Material.GLASS_PANE, 2));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(items.rawCarbonado())
                    && inv.getItem(1).getAmount() == 1 && inv.getItem(4).getAmount() == 1
                    && inv.getItem(8).getAmount() == 1, "Raw Carbonado exact ingredients not consumed");
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(amount(items.rawCarbonado(), 2)),
                    "Raw Carbonado stacking failed");
            check(RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "raw_carbonado")),
                    "Raw Carbonado missing native ID");
            check(machine.smelt(fence) == Status.INPUT_MISSING, "Raw Carbonado duplicated");
            inv.clear();
            inv.setItem(1, items.syntheticDiamond());
            inv.setItem(4, items.carbonChunk());
            inv.setItem(8, ItemStack.of(Material.GLASS_PANE));
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark raw output");
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inv);
                var destBefore = snapshot(output);
                var routed = new SmelteryListener(items, chests, logger);
                check(routed.smelt(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Blocked Raw Carbonado lost inputs");
                output.clear();
                check(routed.smelt(fence) == Status.CRAFTED && inv.isEmpty()
                        && output.getItem(0).equals(items.rawCarbonado()), "Raw Carbonado did not route");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            for (Block block : structure) block.setType(Material.AIR, false);
        }
    }

    private static void fillGrid(Inventory inv, SlimeworksItems items, int count) {
        inv.clear();
        for (int i = 0; i < 9; i++) inv.setItem(i, i == 4 ? ItemStack.of(Material.FLINT, count)
                : amount(items.compressedCarbon(), count));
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
