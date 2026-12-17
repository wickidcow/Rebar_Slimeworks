package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.CompressorListener;
import com.wickidcow.slimeworks.MetalResource;
import com.wickidcow.slimeworks.OutputChestSupport;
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
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/** Real Paper inventories for the full gold and advanced alloy chain. */
final class AdvancedAlloyNativeChecks {
    private AdvancedAlloyNativeChecks() {}
    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var chests = new OutputChestSupport(addon, items);
        testSmeltery(world, items, chests, logger);
        testPlate(world, items, chests, logger);
        logger.info("SLIMEWORKS_NATIVE_ADVANCED_ALLOYS_PASS (gold tiers, hardened, reinforced and plates)");
    }

    private static void testSmeltery(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block fence = world.getBlockAt(50, world.getMinHeight() + 43, 50);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block east = dispenser.getRelative(BlockFace.EAST);
        Block west = dispenser.getRelative(BlockFace.WEST);
        Block fire = dispenser.getRelative(BlockFace.DOWN);
        Block base = fire.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        base.setType(Material.NETHERRACK, false);
        fire.setType(Material.FIRE, false);
        dispenser.setType(Material.DISPENSER, false);
        east.setType(Material.NETHER_BRICKS, false);
        west.setType(Material.NETHER_BRICKS, false);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var machine = new SmelteryListener(items, null, logger);
        try {
            inv.setItem(0, amount(items.dust(MetalResource.GOLD), 11));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(1).equals(items.gold(4)),
                    "Initial 4-carat gold failed");
            for (int carat = 6; carat <= 24; carat += 2) {
                check(machine.smelt(fence) == Status.CRAFTED, "Gold tier failed: " + carat);
                ItemStack[] expected = new ItemStack[9];
                if (carat < 24) {
                    expected[0] = amount(items.dust(MetalResource.GOLD), (24 - carat) / 2);
                    expected[1] = items.gold(carat);
                } else expected[0] = items.gold(24);
                check(Arrays.equals(expected, snapshot(inv)), "Gold ingredient conservation failed: " + carat);
                check(RebarItem.isRebarItem(inv.getItem(carat < 24 ? 1 : 0),
                        new NamespacedKey("slimeworks", "gold_" + carat + "k")), "Wrong gold purity ID");
            }
            check(machine.smelt(fence) == Status.INPUT_MISSING, "Gold duplicated output");
            inv.setItem(4, items.dust(MetalResource.GOLD));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(items.gold(24)) &&
                    inv.getItem(1).equals(items.gold(4)), "24-carat gold refined past maximum");
            inv.clear();
            ItemStack fake = ItemStack.of(Material.GOLD_INGOT);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:gold_4k"));
            inv.setItem(0, fake);
            inv.setItem(1, items.dust(MetalResource.GOLD));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(fake) &&
                    inv.getItem(1).equals(items.gold(4)), "Model-only gold refined");

            assertLocal(inv, machine, fence, new ItemStack[]{items.damascusSteel(), items.duralumin(),
                    items.compressedCarbon(), items.aluminumBronze()}, items.hardenedMetal(), "hardened_metal_ingot");
            ItemStack[] reinforced = {items.damascusSteel(), items.hardenedMetal(), items.corinthianBronze(),
                    items.solder(), items.billon(), items.gold(24)};
            assertLocal(inv, machine, fence, reinforced, items.reinforcedAlloy(), "reinforced_alloy_ingot");
            inv.clear();
            for (int i = 0; i < reinforced.length; i++) inv.setItem(i, reinforced[i].clone());
            ItemStack fake24 = ItemStack.of(Material.GOLD_INGOT);
            fake24.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:gold_24k"));
            for (ItemStack bad : List.of(items.gold(22), ItemStack.of(Material.GOLD_INGOT), fake24)) {
                inv.setItem(5, bad);
                var before = snapshot(inv);
                check(machine.smelt(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                        "Unqualified gold substituted for authentic 24-carat gold");
            }
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark advanced alloy Output Chest");
                var routed = new SmelteryListener(items, chests, logger);
                inv.setItem(5, items.gold(24));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                var before = snapshot(inv);
                var destBefore = snapshot(output);
                check(routed.smelt(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Blocked Reinforced Alloy consumed inputs");
                output.clear();
                check(routed.smelt(fence) == Status.CRAFTED && inv.isEmpty() &&
                        output.getItem(0).equals(items.reinforcedAlloy()), "Reinforced Alloy routing failed");
                output.clear();
                inv.setItem(0, items.gold(20));
                inv.setItem(3, items.dust(MetalResource.GOLD));
                check(routed.smelt(fence) == Status.CRAFTED && inv.isEmpty() &&
                        output.getItem(0).equals(items.gold(22)), "Gold refinement routing failed");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            for (Block b : List.of(fence, dispenser, east, west, fire, base)) b.setType(Material.AIR, false);
        }
    }

    private static void assertLocal(Inventory inv, SmelteryListener machine, Block fence,
                                    ItemStack[] ingredients, ItemStack result, String id) {
        inv.clear();
        for (int i = 0; i < ingredients.length; i++) inv.setItem(i + 1, amount(ingredients[i], 2));
        check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(result), "Wrong alloy: " + id);
        for (int i = 0; i < ingredients.length; i++)
            check(inv.getItem(i + 1).equals(ingredients[i]), "Wrong consumed quantity: " + id);
        check(RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", id)), "Wrong native ID: " + id);
        check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(amount(result, 2)),
                "Repeated alloy did not stack: " + id);
        check(machine.smelt(fence) == Status.INPUT_MISSING, "Alloy duplicated: " + id);
    }

    private static void testPlate(World world, SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Block fence = world.getBlockAt(54, world.getMinHeight() + 43, 54);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block east = dispenser.getRelative(BlockFace.EAST);
        Block west = dispenser.getRelative(BlockFace.WEST);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        dispenser.setType(Material.DISPENSER, false);
        Directional direction = (Directional) dispenser.getBlockData();
        direction.setFacing(BlockFace.UP);
        dispenser.setBlockData(direction, false);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        east.setType(Material.PISTON, false);
        west.setType(Material.PISTON, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var machine = new CompressorListener(items, null, logger);
        try {
            inv.setItem(1, amount(items.reinforcedAlloy(), 7));
            inv.setItem(2, ItemStack.of(Material.IRON_INGOT));
            var before = snapshot(inv);
            check(machine.compress(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Seven reinforced ingots and ordinary iron must not make a plate");
            inv.setItem(8, amount(items.reinforcedAlloy(), 9));
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(items.reinforcedPlate()) &&
                    inv.getItem(8).equals(amount(items.reinforcedAlloy(), 8)), "Plate split-stack consumption failed");
            check(machine.compress(fence) == Status.CRAFTED &&
                    inv.getItem(0).equals(amount(items.reinforcedPlate(), 2)) &&
                    machine.compress(fence) == Status.INPUT_MISSING, "Plate stacking failed");
            check(RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "reinforced_plate")),
                    "Reinforced Plate native ID missing");
            inv.clear();
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark plate Output Chest");
                var routed = new CompressorListener(items, chests, logger);
                inv.setItem(5, amount(items.reinforcedAlloy(), 8));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inv);
                var destBefore = snapshot(output);
                check(routed.compress(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Blocked plate consumed ingredients");
                output.clear();
                check(routed.compress(fence) == Status.CRAFTED && inv.isEmpty() &&
                        output.getItem(0).equals(items.reinforcedPlate()), "Reinforced Plate routing failed");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            for (Block block : List.of(fence, dispenser, east, west)) block.setType(Material.AIR, false);
        }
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
