package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.MetalResource;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SingleInputMachine.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.SmelteryListener;
import com.wickidcow.slimeworks.SupplementalSmelteryRecipes;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.logging.Logger;

final class SupplementalSmelteryNativeChecks {
    private SupplementalSmelteryNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        Block fence = world.getBlockAt(52, world.getMinHeight() + 47, 52);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block east = dispenser.getRelative(BlockFace.EAST), west = dispenser.getRelative(BlockFace.WEST);
        Block fire = dispenser.getRelative(BlockFace.DOWN), base = fire.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        base.setType(Material.NETHERRACK, false);
        fire.setType(Material.FIRE, false);
        dispenser.setType(Material.DISPENSER, false);
        east.setType(Material.NETHER_BRICKS, false);
        west.setType(Material.NETHER_BRICKS, false);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var machine = new SmelteryListener(items, null, logger);
        var chests = new OutputChestSupport(addon, items);
        try {
            var catalog = SupplementalSmelteryRecipes.catalog(items);
            check(catalog.size() == 9, "Expected nine supplemental Smeltery recipes");
            var ids = new HashSet<String>();
            for (var recipe : catalog) {
                check(ids.add(recipe.id()), "Duplicate supplemental recipe: " + recipe.id());
                inv.clear();
                var inputs = recipe.inputs();
                ItemStack expected = recipe.output();
                for (int i = 0; i < inputs.size(); i++) inv.setItem(i + 1, amount(inputs.get(i), 2));
                check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(expected),
                        "Incorrect result: " + recipe.id());
                for (int i = 0; i < inputs.size(); i++)
                    check(inv.getItem(i + 1).equals(inputs.get(i)), "Incorrect ingredient consumption: " + recipe.id());
                // Collect outputs before repeating: Nickel and Sapphire may
                // themselves be ingredients in a later complete recipe.
                inv.setItem(0, null);
                check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(expected) &&
                        machine.smelt(fence) == Status.INPUT_MISSING, "Repeated recipe mismatch: " + recipe.id());

                inv.clear();
                for (int i = 0; i < 9; i++) inv.setItem(i, ItemStack.of(Material.DIRT, 64));
                for (int i = 0; i < inputs.size(); i++) inv.setItem(i, amount(inputs.get(i), 2));
                var before = snapshot(inv);
                check(machine.smelt(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                        "Blocked recipe consumed inputs: " + recipe.id());
            }

            // Independent end-to-end checks exercise exact documented input sets.
            inv.clear();
            inv.setItem(0, ItemStack.of(Material.QUARTZ_BLOCK));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(items.silicon()),
                    "Quartz Block did not yield native Silicon");
            inv.setItem(1, ItemStack.of(Material.IRON_INGOT));
            inv.setItem(2, items.dust(MetalResource.IRON));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(items.ferrosilicon()),
                    "Actual Silicon output did not alloy into Ferrosilicon");
            inv.setItem(1, ItemStack.of(Material.REDSTONE));
            inv.setItem(2, ItemStack.of(Material.REDSTONE_BLOCK));
            inv.setItem(3, items.hardenedMetal());
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(items.redstoneAlloy()) &&
                    RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "redstone_alloy")),
                    "Actual Ferrosilicon output did not alloy into Redstone Alloy");

            inv.clear();
            inv.setItem(0, ItemStack.of(Material.IRON_INGOT));
            inv.setItem(1, amount(items.dust(MetalResource.IRON), 2));
            inv.setItem(2, amount(items.dust(MetalResource.COPPER), 2));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(items.nickel()),
                    "Nickel chain first step failed");
            inv.setItem(3, ItemStack.of(Material.IRON_INGOT));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(items.cobalt()) &&
                    inv.getItem(3).equals(ItemStack.of(Material.IRON_INGOT)),
                    "Cobalt must precede Nickel and leave plain Iron Ingot intact");
            inv.clear();
            ItemStack fakeSilicon = ItemStack.of(Material.FIREWORK_STAR);
            fakeSilicon.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:silicon"));
            inv.setItem(0, fakeSilicon);
            inv.setItem(1, ItemStack.of(Material.IRON_INGOT));
            inv.setItem(2, items.dust(MetalResource.IRON));
            check(machine.smelt(fence) == Status.CRAFTED && inv.getItem(0).equals(fakeSilicon) &&
                    inv.getItem(1).equals(ItemStack.of(Material.IRON_INGOT, 2)),
                    "Model-only Silicon must not satisfy Ferrosilicon");

            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark supplemental output chest");
                var routed = new SmelteryListener(items, chests, logger);
                for (var recipe : catalog) {
                    inv.clear();
                    output.clear();
                    var inputs = recipe.inputs();
                    for (int i = 0; i < inputs.size(); i++) inv.setItem(i, inputs.get(i));
                    for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                    var before = snapshot(inv);
                    var destBefore = snapshot(output);
                    check(routed.smelt(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                            Arrays.equals(destBefore, snapshot(output)), "Blocked external recipe mutated inventories");
                    output.clear();
                    check(routed.smelt(fence) == Status.CRAFTED && inv.isEmpty() &&
                            output.getItem(0).equals(recipe.output()), "External result mismatch: " + recipe.id());
                    check(routed.smelt(fence) == Status.INPUT_MISSING, "External recipe duplicated output");
                }
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            for (Block b : List.of(fence, dispenser, east, west, fire, base)) b.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_SUPPLEMENTAL_SMELTERY_PASS (9 recipes, 17 core alloys and Magnet, native identity and capacity)");
    }

    private static ItemStack amount(ItemStack item, int n) {
        ItemStack copy = item.clone();
        copy.setAmount(n);
        return copy;
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
