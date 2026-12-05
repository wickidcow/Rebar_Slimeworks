package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TableSawListener;
import com.wickidcow.slimeworks.TableSawListener.Status;
import com.wickidcow.slimeworks.TableSawRecipes;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.logging.Logger;

final class TableSawNativeChecks {
    private TableSawNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.tablesaw.use");
        check(permission != null && permission.getDefault().getValue(false), "Missing default saw permission");
        Block saw = world.getBlockAt(58, world.getMinHeight() + 51, 58);
        Block base = saw.getRelative(BlockFace.DOWN);
        Block east = saw.getRelative(BlockFace.EAST), west = saw.getRelative(BlockFace.WEST);
        Block north = saw.getRelative(BlockFace.NORTH), south = saw.getRelative(BlockFace.SOUTH);
        saw.setType(Material.STONECUTTER, false);
        base.setType(Material.IRON_BLOCK, false);
        east.setType(Material.SMOOTH_STONE_SLAB, false);
        west.setType(Material.SMOOTH_STONE_SLAB, false);
        // A real Bukkit storage inventory, exposed through a test-only
        // PlayerInventory proxy. Any equipment or full-contents writes fail.
        Inventory storage = Bukkit.createInventory(null, 36);
        PlayerInventory player = storageProxy(storage);
        var machine = new TableSawListener(null, logger);
        try {
            check(TableSawListener.hasStructure(saw), "E/W saw invalid");
            east.setType(Material.AIR, false);
            check(!TableSawListener.hasStructure(saw), "Missing support accepted");
            east.setType(Material.SMOOTH_STONE_SLAB, false);
            base.setType(Material.AIR, false);
            check(!TableSawListener.hasStructure(saw), "Missing base accepted");
            base.setType(Material.IRON_BLOCK, false);
            var catalog = TableSawRecipes.catalog();
            // Verify against the actual server tags rather than the generator's
            // own list or a fixed count that becomes stale with a Minecraft update.
            assertRegistryCoverage(catalog);
            var unique = new HashSet<Material>();
            for (var recipe : catalog) {
                check(unique.add(recipe.inputMaterial()), "Duplicate saw input");
                storage.clear();
                storage.setItem(4, amount(recipe.input(), 2));
                check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.getItem(4).equals(recipe.input()) && storage.getItem(0).equals(recipe.output()),
                        "First saw quantity mismatch: " + recipe.id());
                check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.getItem(4) == null && storage.getItem(0).equals(amount(recipe.output(), recipe.count() * 2)),
                        "Second saw quantity mismatch: " + recipe.id());
                check(machine.cut(saw, player, recipe.input()) == Status.CHANGED, "Stale hand duplicated output");
            }

            storage.clear();
            ItemStack fake = ItemStack.of(Material.OAK_LOG);
            fake.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Custom Log")));
            storage.setItem(4, fake);
            var before = snapshot(storage);
            check(machine.cut(saw, player, fake) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(storage)),
                    "Modified wood was accepted");

            storage.clear();
            for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, ItemStack.of(Material.OAK_LOG, 2));
            before = snapshot(storage);
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.OUTPUT_BLOCKED &&
                    Arrays.equals(before, snapshot(storage)), "Full player inventory consumed logs");
            // Two compatible partial stacks can together receive exactly eight.
            storage.setItem(0, ItemStack.of(Material.OAK_PLANKS, 60));
            storage.setItem(1, ItemStack.of(Material.OAK_PLANKS, 60));
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(0).getAmount() == 64 && storage.getItem(1).getAmount() == 64 &&
                    storage.getItem(4).getAmount() == 1, "Partial stack capacity failed");
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(4).equals(ItemStack.of(Material.OAK_PLANKS, 8)),
                    "Last input must free its own storage slot");

            north.setType(Material.CHEST, false);
            Inventory output = ((Chest) north.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                check(chests.markPlacedBlock(north, items.outputChest()), "Cannot mark saw Output Chest");
                var routed = new TableSawListener(chests, logger);
                storage.clear();
                storage.setItem(4, ItemStack.of(Material.CRIMSON_STEM, 2));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(storage);
                var destBefore = snapshot(output);
                check(routed.cut(saw, player, storage.getItem(4).clone()) == Status.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(storage)) && Arrays.equals(destBefore, snapshot(output)),
                        "Blocked external result must not fall back or debit held item");
                output.clear();
                check(routed.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.getItem(4).equals(ItemStack.of(Material.CRIMSON_STEM)) &&
                        output.getItem(0).equals(ItemStack.of(Material.CRIMSON_PLANKS, 8)),
                        "Output Chest saw result mismatch");
                check(routed.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.isEmpty() && output.getItem(0).equals(ItemStack.of(Material.CRIMSON_PLANKS, 16)),
                        "Repeated routed saw result mismatch");
            } finally {
                output.clear();
                north.setType(Material.AIR, false);
            }
            east.setType(Material.AIR, false);
            west.setType(Material.AIR, false);
            north.setType(Material.SMOOTH_STONE_SLAB, false);
            south.setType(Material.SMOOTH_STONE_SLAB, false);
            check(TableSawListener.hasStructure(saw), "N/S saw invalid");
            storage.setItem(4, ItemStack.of(Material.BAMBOO_PLANKS));
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(0).equals(ItemStack.of(Material.STICK, 4)), "Bamboo planks did not yield four sticks");
        } finally {
            storage.clear();
            for (Block b : List.of(saw, base, east, west, north, south)) b.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_TABLE_SAW_PASS (" + TableSawRecipes.catalog().size() +
                " recipes, storage-only debit and routing)");
    }

    private static void assertRegistryCoverage(List<TableSawRecipes.Recipe> catalog) {
        var byInput = new java.util.EnumMap<Material, TableSawRecipes.Recipe>(Material.class);
        for (var recipe : catalog) check(byInput.put(recipe.inputMaterial(), recipe) == null, "Duplicate saw recipe");
        for (Material planks : Tag.PLANKS.getValues()) {
            if (!planks.isItem()) continue;
            var recipe = byInput.get(planks);
            check(recipe != null && recipe.outputMaterial() == Material.STICK && recipe.count() == 4,
                    "Registry plank missing from Table Saw: " + planks);
        }
        for (Material log : Tag.LOGS.getValues()) {
            if (!log.isItem()) continue;
            var recipe = byInput.get(log);
            check(recipe != null, "Registry log/wood variant missing from Table Saw: " + log);
            if (log == Material.BAMBOO_BLOCK || log == Material.STRIPPED_BAMBOO_BLOCK) {
                check(recipe.outputMaterial() == Material.BAMBOO_PLANKS && recipe.count() == 4,
                        "Bamboo raw block yield must be four planks");
            } else {
                check(Tag.PLANKS.isTagged(recipe.outputMaterial()) && recipe.count() == 8,
                        "Log must produce eight planks: " + log);
                String name = log.name().replaceFirst("^STRIPPED_", "")
                        .replaceFirst("_(LOG|WOOD|STEM|HYPHAE)$", "");
                check(recipe.outputMaterial().name().equals(name + "_PLANKS"),
                        "Wrong wood family for " + log);
            }
        }
        // The active target is 26.3: Poplar must really exist and be covered,
        // even if a server's custom tags accidentally omit it.
        Material poplar = Material.getMaterial("POPLAR_PLANKS");
        check(poplar != null && byInput.containsKey(poplar), "Minecraft 26.3 Poplar planks missing");
        for (String variant : List.of("POPLAR_LOG", "STRIPPED_POPLAR_LOG", "POPLAR_WOOD", "STRIPPED_POPLAR_WOOD")) {
            Material input = Material.getMaterial(variant);
            check(input != null && byInput.containsKey(input), "Missing Poplar variant: " + variant);
            check(byInput.get(input).outputMaterial() == poplar && byInput.get(input).count() == 8,
                    "Incorrect Poplar yield: " + variant);
        }
        for (Material bamboo : List.of(Material.BAMBOO_BLOCK, Material.STRIPPED_BAMBOO_BLOCK)) {
            var recipe = byInput.get(bamboo);
            check(recipe != null && recipe.outputMaterial() == Material.BAMBOO_PLANKS && recipe.count() == 4,
                    "Missing bamboo block variant");
        }
        check(byInput.get(Material.BAMBOO_MOSAIC) != null &&
                byInput.get(Material.BAMBOO_MOSAIC).outputMaterial() == Material.STICK &&
                byInput.get(Material.BAMBOO_MOSAIC).count() == 4, "Bamboo mosaic missing");
        for (Material excluded : List.of(Material.OAK_SLAB, Material.OAK_DOOR,
                Material.BAMBOO_MOSAIC_SLAB, Material.BAMBOO, Material.MANGROVE_ROOTS)) {
            check(!byInput.containsKey(excluded), "Unexpected raw wood recipe for " + excluded);
        }
    }

    private static PlayerInventory storageProxy(Inventory storage) {
        return (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                    case "getHeldItemSlot" -> 4;
                    case "getStorageContents" -> snapshot(storage);
                    case "setStorageContents" -> { storage.setContents((ItemStack[]) args[0]); yield null; }
                    case "getMaxStackSize" -> storage.getMaxStackSize();
                    case "toString" -> "TableSawNativeStorageProxy";
                    default -> throw new AssertionError("Saw accessed non-storage player inventory method: " + method.getName());
                });
    }

    private static ItemStack amount(ItemStack item, int count) {
        ItemStack copy = item.clone();
        copy.setAmount(count);
        return copy;
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(s -> s == null ? null : s.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
