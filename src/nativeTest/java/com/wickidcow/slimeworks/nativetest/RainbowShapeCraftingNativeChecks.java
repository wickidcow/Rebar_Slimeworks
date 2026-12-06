package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.HashSet;
import java.util.logging.Logger;

import static com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome.*;

/** Real dispenser transactions with temporary schemas, not production recipes. */
final class RainbowShapeCraftingNativeChecks {
    private RainbowShapeCraftingNativeChecks() {}

    static void run(World world, JavaPlugin addon, Logger logger) {
        var items = new SlimeworksItems(addon);
        var table = world.getBlockAt(40, world.getMinHeight()+89, 44);
        var dispenser = table.getRelative(BlockFace.DOWN);
        var chestBlock = dispenser.getRelative(BlockFace.EAST);
        table.setType(Material.CRAFTING_TABLE, false);
        dispenser.setType(Material.DISPENSER, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var ordinary = new EnhancedCraftingListener(items, logger);
        var candidate = EnhancedCraftingListener.forRainbowShapeValidation(items, logger, null);
        var catalog = RainbowShapeRecipes.catalog(items);
        try {
            check(catalog.size() == 20, "Expected 12 slab and eight stair patterns");
            var ids = new HashSet<String>();
            for (var recipe : catalog) {
                check(ids.add(recipe.id()), "Duplicate recipe ID");
                var family = RainbowShapeFamily.byKey(new org.bukkit.NamespacedKey(
                        "slimeworks", recipe.id().substring(6)
                        .replaceFirst("_(row_[123]|left|right)$", "")));
                boolean slab = family.carrier() == Material.STONE_SLAB;
                int expected = slab ? 6 : 4;
                var template = items.rainbowShape(family);
                var output = recipe.output();
                check(output.isSimilar(template) && output.getAmount() == expected &&
                        RebarItem.isRebarItem(output, family.key()) &&
                        Key.key(family.key().toString()).equals(output.getData(DataComponentTypes.ITEM_MODEL)),
                        "Wrong native output " + recipe.id());
                var grid = recipe.inputs();
                var ingredient = items.rainbowBlock(family.concrete());
                for (int i=0; i<9; i++) {
                    int row=i/3, col=i%3;
                    boolean used = slab ? row == recipe.id().charAt(recipe.id().length()-1)-'1'
                            : recipe.id().endsWith("_left") ? col<=row : col>=2-row;
                    check(used ? ingredient.equals(grid[i]) : grid[i]==null,
                            "Wrong independent grid " + recipe.id() + "/" + i);
                }
                fill(inv, grid, 1);
                var before = snapshot(inv);
                check(ordinary.craft(table) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Ordinary listener exposed candidate");
                check(candidate.craft(table) == CRAFTED, "Failed shape craft " + recipe.id());
                check(total(inv, template) == expected && total(inv, ingredient) == 0,
                        "Incorrect exact conversion");
                check(candidate.craft(table) == PATTERN_MISMATCH && total(inv, template)==expected,
                        "Empty recipe replay minted output");

                fill(inv, grid, 2);
                check(candidate.craft(table) == CRAFTED && total(inv, template)==expected &&
                        total(inv, ingredient)==(slab?3:6), "First stacked shape craft");
                check(candidate.craft(table) == CRAFTED && total(inv, template)==2*expected &&
                        total(inv, ingredient)==0, "Stacked craft did not merge exact output");
                check(candidate.craft(table) == PATTERN_MISMATCH, "Stacked replay minted output");

                fill(inv, grid, 1);
                int first = 0;
                while (grid[first] == null) first++;
                var foreign = items.rainbowBlock(family.concrete() == RainbowFamily.CONCRETE ?
                        RainbowFamily.CONCRETE_XMAS : RainbowFamily.CONCRETE);
                inv.setItem(first, foreign);
                before = snapshot(inv);
                check(candidate.craft(table) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Mixed seasonal ingredients accepted");
                var spoof = ItemStack.of(ingredient.getType());
                spoof.setData(DataComponentTypes.ITEM_MODEL, Key.key(family.concrete().key().toString()));
                inv.setItem(first, spoof);
                before = snapshot(inv);
                check(candidate.craft(table) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Model-only concrete accepted");
                fill(inv, grid, 2);
                int empty = 0;
                while (grid[empty] != null) empty++;
                inv.setItem(empty, template.asQuantity(template.getMaxStackSize()));
                before = snapshot(inv);
                check(candidate.craft(table) == OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                        "Full authentic result stack consumed ingredients");
            }

            // Route an actual shape output to an authentic native Output Chest.
            chestBlock.setType(Material.CHEST, false);
            var chests = new OutputChestSupport(addon, items);
            check(chests.markPlacedBlock(chestBlock, items.outputChest()), "Could not mark Output Chest");
            var destination = ((Chest) chestBlock.getState()).getInventory();
            try {
                var routed = EnhancedCraftingListener.forRainbowShapeValidation(items, logger, chests);
                for (var family : RainbowShapeFamily.values()) {
                    var recipe = catalog.stream().filter(r -> r.id().startsWith(
                            "craft_" + family.key().getKey() + "_") &&
                            r.output().isSimilar(items.rainbowShape(family))).findFirst().orElseThrow();
                    var grid = recipe.inputs();
                    fill(inv, grid, 2);
                    for(int slot=0; slot<destination.getSize(); slot++)
                        destination.setItem(slot, ItemStack.of(Material.DIRT, 64));
                    var before = snapshot(inv);
                    var destBefore = snapshot(destination);
                    check(routed.craft(table) == OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                            Arrays.equals(destBefore, snapshot(destination)),
                            "Blocked external output consumed or changed items");
                    destination.clear();
                    check(routed.craft(table) == CRAFTED && routed.craft(table) == CRAFTED &&
                            total(destination, recipe.output())==2*recipe.output().getAmount() &&
                            total(inv, items.rainbowBlock(family.concrete()))==0 &&
                            total(inv, recipe.output())==0, "Wrong external shape output");
                }
            } finally { destination.clear(); }
        } finally {
            inv.clear();
            chestBlock.setType(Material.AIR, false);
            dispenser.setType(Material.AIR, false);
            table.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPE_CRAFT_PASS (20 grids, exact native yields, spoof/mixed rejection, backpressure)");
    }

    private static void fill(Inventory inventory, ItemStack[] grid, int count) {
        inventory.clear();
        for (int i=0; i<grid.length; i++)
            if (grid[i]!=null) inventory.setItem(i, grid[i].asQuantity(count));
    }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(s -> s==null?null:s.clone()).toArray(ItemStack[]::new);
    }
    private static int total(Inventory inventory, ItemStack item) {
        return Arrays.stream(inventory.getContents()).filter(s -> s!=null && s.isSimilar(item))
                .mapToInt(ItemStack::getAmount).sum();
    }
    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
