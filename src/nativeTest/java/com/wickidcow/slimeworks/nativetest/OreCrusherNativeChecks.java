package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.OreCrusherListener;
import com.wickidcow.slimeworks.OreCrusherRecipes;
import com.wickidcow.slimeworks.OreWasherListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SingleInputMachine.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.MetalResource;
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
import java.util.HashSet;
import java.util.logging.Logger;

final class OreCrusherNativeChecks {
    private OreCrusherNativeChecks() {}

    static List<Block> buildCrusher(Block fence, BlockFace a, BlockFace b) {
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block left = dispenser.getRelative(a);
        Block right = dispenser.getRelative(b);
        dispenser.setType(Material.DISPENSER, false);
        face(dispenser, BlockFace.UP);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        left.setType(Material.IRON_BARS, false);
        right.setType(Material.IRON_BARS, false);
        return List.of(fence, dispenser, left, right);
    }

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        OutputChestSupport chests = new OutputChestSupport(addon, items);
        Block fence = world.getBlockAt(58, world.getMinHeight() + 44, 58);
        List<Block> structure = buildCrusher(fence, BlockFace.EAST, BlockFace.WEST);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block north = dispenser.getRelative(BlockFace.NORTH);
        Block south = dispenser.getRelative(BlockFace.SOUTH);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var crusher = new OreCrusherListener(items, null, logger);
        try {
            check(OreCrusherListener.hasStructure(fence), "E/W crusher not recognized");
            PoweredManualIsolationNativeChecks.expectEarlyOwnedRefusal(dispenser,
                    () -> crusher.crush(fence), "Ore Crusher");
            face(dispenser, BlockFace.NORTH);
            check(crusher.crush(fence) == Status.INVALID_INVENTORY, "Incorrect facing accepted");
            face(dispenser, BlockFace.UP);
            north.setType(Material.PISTON, false);
            south.setType(Material.PISTON, false);
            check(!OreCrusherListener.hasStructure(fence), "Ambiguous Compressor and Crusher should preserve Compressor");
            north.setType(Material.AIR, false);
            south.setType(Material.AIR, false);
            var catalog = OreCrusherRecipes.catalog(items);
            check(catalog.size() == 76, "Expected 44 original plus 32 variant/storage-block recipes");
            check(catalog.stream().noneMatch(recipe -> recipe.input().getType().name().endsWith("_SLAB") ||
                    recipe.input().getType().name().endsWith("_STAIRS") ||
                    recipe.input().getType().name().startsWith("INFESTED_")), "Partial or infested block recipe");
            for (var metal : List.of(MetalResource.IRON, MetalResource.COPPER, MetalResource.GOLD)) {
                Material block = Material.valueOf("RAW_" + metal.name() + "_BLOCK");
                check(catalog.stream().anyMatch(recipe -> recipe.input().getType() == block &&
                        recipe.input().getAmount() == 1 &&
                        recipe.output().equals(amount(items.dust(metal), 9))), "Raw metal block yield missing: " + block);
            }
            check(catalog.stream().anyMatch(recipe -> recipe.input().getType() == Material.CHISELED_POLISHED_BLACKSTONE &&
                    recipe.input().getAmount() == 8 && recipe.output().equals(ItemStack.of(Material.RED_SAND))),
                    "Blackstone variant must retain red sand yield");
            var ids = new HashSet<String>();
            for (var recipe : catalog) {
                check(ids.add(recipe.id()), "Duplicate crusher recipe " + recipe.id());
                inv.clear();
                ItemStack input = recipe.input();
                ItemStack output = recipe.output();
                inv.setItem(4, amount(input, input.getAmount() * 2));
                check(crusher.crush(fence) == Status.CRAFTED && inv.getItem(0).equals(output)
                        && inv.getItem(4).equals(input), "First exact crush failed: " + recipe.id());
                // Outputs for the ore chain themselves are valid later recipes.
                // Move output out while repeating the selected recipe.
                inv.setItem(0, null);
                check(crusher.crush(fence) == Status.CRAFTED && inv.getItem(0).equals(output)
                        && inv.getItem(4) == null, "Repeated exact crush failed: " + recipe.id());
            }

            inv.clear();
            inv.setItem(1, ItemStack.of(Material.COBBLESTONE, 7));
            var before = snapshot(inv);
            check(crusher.crush(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Insufficient cobble accepted");
            inv.setItem(8, ItemStack.of(Material.COBBLESTONE, 9));
            check(crusher.crush(fence) == Status.CRAFTED && inv.getItem(0).equals(ItemStack.of(Material.SAND))
                    && inv.getItem(1) == null && inv.getItem(8).getAmount() == 8, "Split cobble consumption failed");
            check(crusher.crush(fence) == Status.CRAFTED && inv.getItem(0).equals(ItemStack.of(Material.SAND, 2)),
                    "Sand results failed to stack");

            inv.clear();
            ItemStack fake = ItemStack.of(Material.GUNPOWDER);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:crushed_ore"));
            inv.setItem(0, fake);
            before = snapshot(inv);
            check(crusher.crush(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Counterfeit Crushed Ore accepted");
            // A complete but blocked candidate must not fall through to a different material.
            inv.clear();
            for (int i = 0; i < 9; i++) inv.setItem(i, ItemStack.of(Material.DIRT, 64));
            inv.setItem(0, ItemStack.of(Material.RAW_IRON, 2));
            inv.setItem(1, ItemStack.of(Material.GRAVEL));
            before = snapshot(inv);
            check(crusher.crush(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "Blocked first crusher recipe fell through");

            // Preserve both inventories while routing doubled ore output.
            north.setType(Material.CHEST, false);
            Inventory output = ((Chest) north.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(north, items.outputChest()), "Cannot mark crusher Output Chest");
                var routed = new OreCrusherListener(items, chests, logger);
                inv.clear();
                inv.setItem(4, ItemStack.of(Material.DEEPSLATE_IRON_ORE));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inv);
                var destBefore = snapshot(output);
                check(routed.crush(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(destBefore, snapshot(output)), "Blocked external crusher mutated inventory");
                output.clear();
                check(routed.crush(fence) == Status.CRAFTED && inv.isEmpty() &&
                        output.getItem(0).equals(amount(items.dust(MetalResource.IRON), 2)),
                        "Doubled iron output did not route exactly");
            } finally {
                output.clear();
                north.setType(Material.AIR, false);
            }

            // The full ore progression, using actual results of each stage.
            inv.clear();
            inv.setItem(0, items.siftedOre());
            check(crusher.crush(fence) == Status.CRAFTED && inv.getItem(0).equals(items.crushedOre()),
                    "Crushed Ore missing");
            check(crusher.crush(fence) == Status.CRAFTED && inv.getItem(0).equals(items.pulverizedOre()),
                    "Pulverized Ore missing");
            Block washerFence = world.getBlockAt(60, world.getMinHeight() + 44, 60);
            Block washerTop = washerFence.getRelative(BlockFace.UP);
            Block washerBottom = washerFence.getRelative(BlockFace.DOWN);
            washerFence.setType(Material.OAK_FENCE, false);
            washerTop.setType(Material.DISPENSER, false);
            washerBottom.setType(Material.CAULDRON, false);
            Inventory washing = ((Dispenser) washerTop.getState()).getInventory();
            try {
                var washer = new OreWasherListener(items, null, logger, () -> {
                    throw new AssertionError("Deterministic Pulverized Ore recipe drew RNG");
                });
                washing.setItem(0, inv.getItem(0).clone());
                inv.clear();
                check(washer.wash(washerFence) == Status.CRAFTED &&
                        washing.getItem(0).equals(items.pureOreCluster()), "Pure Ore Cluster missing");
                inv.setItem(0, washing.getItem(0).clone());
                washing.clear();
                check(crusher.crush(fence) == Status.CRAFTED && inv.getItem(0).equals(items.tinyUranium()) &&
                        RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "tiny_uranium")),
                        "Tiny Uranium identity missing");
                check(crusher.crush(fence) == Status.INPUT_MISSING, "Tiny uranium duplicated");
            } finally {
                washing.clear();
                for (Block b : List.of(washerTop, washerFence, washerBottom)) b.setType(Material.AIR, false);
            }

            inv.clear();
            for (Block b : structure) b.setType(Material.AIR, false);
            structure = buildCrusher(fence, BlockFace.NORTH, BlockFace.SOUTH);
            check(OreCrusherListener.hasStructure(fence), "N/S crusher not recognized");
            Inventory rotated = ((Dispenser) dispenser.getState()).getInventory();
            rotated.setItem(0, ItemStack.of(Material.RAW_GOLD));
            check(crusher.crush(fence) == Status.CRAFTED && rotated.getItem(0).equals(items.dust(MetalResource.GOLD)),
                    "Rotated crusher failed");
            rotated.clear();
        } finally {
            if (dispenser.getState() instanceof Dispenser current) current.getInventory().clear();
            for (Block b : structure) b.setType(Material.AIR, false);
            north.setType(Material.AIR, false);
            south.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_ORE_CRUSHER_PASS (76 recipes, ore refinement and capacity)");
    }

    private static void face(Block block, BlockFace face) {
        Directional data = (Directional) block.getBlockData();
        data.setFacing(face);
        block.setBlockData(data, false);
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
