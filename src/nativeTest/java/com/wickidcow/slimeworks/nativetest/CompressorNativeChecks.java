package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.CompressorListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SingleInputMachine.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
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
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class CompressorNativeChecks {
    private CompressorNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        // Validate the actual packaged localization tree, not only recipe page titles.
        try (var resource = addon.getResource("lang/en.yml")) {
            check(resource != null, "Packaged English localization missing");
            var yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(resource, StandardCharsets.UTF_8));
            for (var id : RebarRegistry.ITEMS.getKeys()) {
                if (id.getNamespace().equals("slimeworks")) {
                    check(yaml.isString("item." + id.getKey() + ".name"), "Missing English item name: " + id);
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot read packaged English localization", e);
        }

        Block fence = world.getBlockAt(56, world.getMinHeight() + 41, 56);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block east = dispenser.getRelative(BlockFace.EAST);
        Block west = dispenser.getRelative(BlockFace.WEST);
        Block north = dispenser.getRelative(BlockFace.NORTH);
        Block south = dispenser.getRelative(BlockFace.SOUTH);
        dispenser.setType(Material.DISPENSER, false);
        face(dispenser, BlockFace.UP);
        east.setType(Material.PISTON, false);
        west.setType(Material.PISTON, false);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        CompressorListener machine = new CompressorListener(items, null, logger);
        try {
            check(CompressorListener.hasStructure(fence), "E/W Compressor rejected");
            PoweredManualIsolationNativeChecks.expectEarlyOwnedRefusal(dispenser,
                    () -> machine.compress(fence), "Compressor");
            face(dispenser, BlockFace.NORTH);
            check(machine.compress(fence) == Status.INVALID_INVENTORY, "Wrong dispenser facing accepted");
            face(dispenser, BlockFace.UP);
            east.setType(Material.AIR, false);
            check(machine.compress(fence) == Status.INVALID_INVENTORY, "Missing piston accepted");
            west.setType(Material.AIR, false);
            north.setType(Material.PISTON, false);
            south.setType(Material.PISTON, false);
            check(CompressorListener.hasStructure(fence), "N/S Compressor rejected");
            north.setType(Material.AIR, false);
            south.setType(Material.AIR, false);
            east.setType(Material.PISTON, false);
            west.setType(Material.PISTON, false);

            inv.setItem(1, ItemStack.of(Material.COAL, 7));
            var before = snapshot(inv);
            check(machine.compress(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Insufficient coal consumed");
            inv.setItem(8, ItemStack.of(Material.COAL, 9));
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(items.carbon())
                    && inv.getItem(1) == null && inv.getItem(8).getAmount() == 8, "Split coal not consumed exactly");
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(amount(items.carbon(), 2))
                    && machine.compress(fence) == Status.INPUT_MISSING, "Repeated coal craft mismatch");
            check(RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "carbon")),
                    "Carbon has no authentic native ID");

            inv.clear();
            inv.setItem(2, ItemStack.of(Material.COAL_BLOCK, 8));
            inv.setItem(3, ItemStack.of(Material.CHARCOAL, 4));
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(amount(items.carbon(), 9))
                    && inv.getItem(3).getAmount() == 4, "Coal block priority or yield incorrect");
            // Process charcoal first; then turn the resulting carbon into compressed carbon.
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(1).equals(ItemStack.of(Material.COAL)),
                    "Charcoal conversion incorrect");
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(amount(items.carbon(), 5))
                    && inv.getItem(2).equals(items.compressedCarbon()), "Compression quantity incorrect");
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(items.carbon())
                    && inv.getItem(2).equals(amount(items.compressedCarbon(), 2)), "Compressed Carbon does not stack");
            check(RebarItem.isRebarItem(inv.getItem(2), new NamespacedKey("slimeworks", "compressed_carbon")),
                    "Compressed Carbon has no authentic native ID");
            check(machine.compress(fence) == Status.INPUT_MISSING, "Insufficient Carbon produced extra output");

            inv.clear();
            ItemStack fake = ItemStack.of(Material.PLAYER_HEAD, 4);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:carbon"));
            inv.setItem(0, fake);
            before = snapshot(inv);
            check(machine.compress(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Counterfeit Carbon accepted");
            inv.clear();
            for (int i = 0; i < 9; i++) inv.setItem(i, ItemStack.of(Material.DIRT, 64));
            inv.setItem(1, ItemStack.of(Material.COAL, 16));
            before = snapshot(inv);
            check(machine.compress(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "Blocked local Compressor consumed input");

            // Native Steel Plates: exact split-stack quantities, no vanilla substitutes.
            inv.clear();
            inv.setItem(1, amount(items.steel(), 7));
            before = snapshot(inv);
            check(machine.compress(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Seven Steel Ingots must not create a Plate");
            inv.setItem(8, amount(items.steel(), 9));
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(items.steelPlate()) &&
                    inv.getItem(1) == null && inv.getItem(8).equals(amount(items.steel(), 8)),
                    "Steel Plate recipe must reserve exactly eight native Steel Ingots");
            check(machine.compress(fence) == Status.CRAFTED && inv.getItem(0).equals(amount(items.steelPlate(), 2)) &&
                    machine.compress(fence) == Status.INPUT_MISSING,
                    "Repeated Steel Plate compression must stack and stop");
            check(RebarItem.isRebarItem(inv.getItem(0), new NamespacedKey("slimeworks", "steel_plate")) &&
                    inv.getItem(0).getType() == Material.PAPER, "Steel Plate identity or mapped material incorrect");

            inv.clear();
            inv.setItem(0, amount(items.steel(), 7));
            ItemStack fakeSteel = ItemStack.of(Material.IRON_INGOT);
            fakeSteel.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:steel_ingot"));
            inv.setItem(1, fakeSteel);
            inv.setItem(2, ItemStack.of(Material.IRON_INGOT, 64));
            before = snapshot(inv);
            check(machine.compress(fence) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Model-only Steel or ordinary Iron cannot satisfy the native recipe");
            inv.clear();
            for (int i = 0; i < 9; i++) inv.setItem(i, ItemStack.of(Material.DIRT, 64));
            inv.setItem(4, amount(items.steel(), 16));
            before = snapshot(inv);
            check(machine.compress(fence) == Status.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "A full local destination must preserve all Steel");

            north.setType(Material.CHEST, false);
            Inventory output = ((Chest) north.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                check(chests.markPlacedBlock(north, items.outputChest()), "Cannot mark output chest");
                var routed = new CompressorListener(items, chests, logger);
                inv.clear();
                inv.setItem(4, ItemStack.of(Material.COAL_BLOCK, 8));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inv);
                var destinationBefore = snapshot(output);
                check(routed.compress(fence) == Status.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(inv)) && Arrays.equals(destinationBefore, snapshot(output)),
                        "Blocked routed Compressor mutated inventories");
                output.clear();
                check(routed.compress(fence) == Status.CRAFTED && inv.isEmpty()
                        && output.getItem(0).equals(amount(items.carbon(), 9)), "Routed nine-carbon yield incorrect");
                output.clear();
                inv.setItem(4, amount(items.steel(), 8));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inv);
                destinationBefore = snapshot(output);
                check(routed.compress(fence) == Status.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(inv)) && Arrays.equals(destinationBefore, snapshot(output)),
                        "Blocked external Steel Plate recipe mutated inventories");
                output.clear();
                check(routed.compress(fence) == Status.CRAFTED && inv.isEmpty()
                        && output.getItem(0).equals(items.steelPlate()), "Incorrect routed Steel Plate");
                check(routed.compress(fence) == Status.INPUT_MISSING, "External result duplicated");
            } finally {
                output.clear();
                north.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            for (Block block : List.of(fence, dispenser, east, west, north, south)) block.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_COMPRESSOR_PASS (quantities, identity, routing and English localization)");
    }

    private static void face(Block dispenser, BlockFace direction) {
        Directional data = (Directional) dispenser.getBlockData();
        data.setFacing(direction);
        dispenser.setBlockData(data, false);
    }

    private static ItemStack amount(ItemStack item, int quantity) {
        ItemStack copy = item.clone();
        copy.setAmount(quantity);
        return copy;
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
