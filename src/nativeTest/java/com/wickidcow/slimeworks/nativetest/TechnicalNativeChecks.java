package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.BasicCircuitBoardDrops;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes;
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
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

final class TechnicalNativeChecks {
    private TechnicalNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        testDrops(items);
        StrangeNetherGooNativeChecks.run(items);
        testShaped(world, items, addon, logger);
        logger.info("SLIMEWORKS_NATIVE_TECHNICAL_PASS (board and barter drop boundaries, three exact grids and routing)");
    }

    private static void testDrops(SlimeworksItems items) {
        AtomicInteger calls = new AtomicInteger();
        var listener = new BasicCircuitBoardDrops(items, 75, calls::getAndIncrement);
        List<ItemStack> drops = new ArrayList<>();
        check(!listener.appendDrop(EntityType.ZOMBIE, true, drops), "Wrong mob produced a board");
        check(!listener.appendDrop(EntityType.IRON_GOLEM, false, drops), "Uncredited death produced a board");
        check(calls.get() == 0 && drops.isEmpty(), "Ineligible death consumed a roll");
        for (int i = 0; i < 100; i++) {
            check(listener.appendDrop(EntityType.IRON_GOLEM, true, drops) == (i < 75),
                    "Wrong 75% drop boundary at " + i);
        }
        check(drops.size() == 75 && calls.get() == 100, "Expected exactly 75 successes out of 100 injected rolls");
        for (ItemStack board : drops) {
            check(board.equals(items.basicCircuitBoard()) &&
                    RebarItem.isRebarItem(board, new NamespacedKey("slimeworks", "basic_circuit_board")),
                    "Basic Circuit Board drop lacks native identity");
        }
        drops.getFirst().setAmount(2);
        check(drops.get(1).getAmount() == 1 && items.basicCircuitBoard().getAmount() == 1,
                "Board drop mutated another drop or the template");
        var zero = new BasicCircuitBoardDrops(items, -10, () -> { throw new AssertionError("0% rolled RNG"); });
        var full = new BasicCircuitBoardDrops(items, 110, () -> { throw new AssertionError("100% rolled RNG"); });
        drops.clear();
        check(!zero.appendDrop(EntityType.IRON_GOLEM, true, drops) && drops.isEmpty(), "Zero chance not honored");
        check(full.appendDrop(EntityType.IRON_GOLEM, true, drops) && drops.size() == 1, "Full chance not honored");
    }

    private static void testShaped(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        Block table = world.getBlockAt(56, world.getMinHeight() + 49, 56);
        Block dispenser = table.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        table.setType(Material.CRAFTING_TABLE, false);
        dispenser.setType(Material.DISPENSER, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var local = new EnhancedCraftingListener(items, logger);
        try {
            var recipes = TechnicalCraftingRecipes.catalog(items);
            check(recipes.size() == 3, "Expected three technical shaped recipes");
            // Independent documented grid fixture, not derived from the catalog.
            var solar = recipes.stream().filter(recipe -> recipe.id().equals("craft_solar_panel"))
                    .findFirst().orElseThrow();
            ItemStack[] solarGrid = {
                    ItemStack.of(Material.GLASS), ItemStack.of(Material.GLASS), ItemStack.of(Material.GLASS),
                    items.silicon(), items.silicon(), items.silicon(),
                    items.ferrosilicon(), items.ferrosilicon(), items.ferrosilicon()
            };
            check(Arrays.equals(solar.inputs(), solarGrid), "Photovoltaic Cell row order or input quantities");
            ItemStack cell = solar.output();
            check(cell.getType() == Material.DAYLIGHT_DETECTOR && cell.getAmount() == 1 &&
                    RebarItem.isRebarItem(cell, new NamespacedKey("slimeworks", "solar_panel")) &&
                    cell.isSimilar(items.photovoltaicCell()), "Incorrect mapped native Photovoltaic Cell");
            inv.setContents(solarGrid);
            ItemStack fakeFerrosilicon = ItemStack.of(items.ferrosilicon().getType());
            fakeFerrosilicon.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:ferrosilicon"));
            inv.setItem(8, fakeFerrosilicon);
            var solarBefore = snapshot(inv);
            check(local.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(solarBefore, snapshot(inv)), "Counterfeit Ferrosilicon accepted");
            for (var recipe : recipes) {
                ItemStack expected = recipe.output();
                ItemStack[] grid = recipe.inputs();
                inv.setContents(grid);
                check(local.craft(table) == EnhancedCraftingListener.Outcome.CRAFTED &&
                        inv.getItem(0).equals(expected), "Local technical craft failed: " + recipe.id());
                for (int i = 1; i < 9; i++) check(inv.getItem(i) == null, "Input not consumed exactly");
                check(local.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH,
                        "Technical output duplicated");

                // Move the center native component to an incorrect cell.
                inv.setContents(recipe.inputs());
                ItemStack center = inv.getItem(4).clone();
                inv.setItem(4, inv.getItem(0).clone());
                inv.setItem(0, center);
                var before = snapshot(inv);
                check(local.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Wrong shaped grid accepted");

                // A model-only lookalike of the exact native center cannot substitute.
                inv.setContents(recipe.inputs());
                ItemStack fake = ItemStack.of(grid[4].getType());
                String centerId = recipe.grid()[4].id();
                fake.setData(DataComponentTypes.ITEM_MODEL, Key.key(centerId));
                inv.setItem(4, fake);
                before = snapshot(inv);
                check(local.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Counterfeit center ingredient accepted");

                inv.setContents(doubled(recipe.inputs()));
                before = snapshot(inv);
                check(local.craft(table) == EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(inv)), "Blocked full-grid craft consumed ingredients");
            }
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark technical Output Chest");
                var routed = new EnhancedCraftingListener(items, logger, chests);
                for (var recipe : recipes) {
                    inv.setContents(doubled(recipe.inputs()));
                    for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                    var before = snapshot(inv);
                    var destBefore = snapshot(output);
                    check(routed.craft(table) == EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inv)) && Arrays.equals(destBefore, snapshot(output)),
                            "Blocked routed technical craft modified either inventory");
                    output.clear();
                    check(routed.craft(table) == EnhancedCraftingListener.Outcome.CRAFTED &&
                            Arrays.equals(recipe.inputs(), snapshot(inv)) &&
                            output.getItem(0).equals(recipe.output()), "First routed technical craft failed");
                    check(routed.craft(table) == EnhancedCraftingListener.Outcome.CRAFTED && inv.isEmpty() &&
                            output.getItem(0).equals(amount(recipe.output(), 2)), "Second routed technical craft failed");
                    check(routed.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH,
                            "Routed recipe duplicated output");
                }
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            dispenser.setType(Material.AIR, false);
            table.setType(Material.AIR, false);
        }
    }

    private static ItemStack[] doubled(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(stack -> stack == null ? null : amount(stack, 2 * stack.getAmount()))
                .toArray(ItemStack[]::new);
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
