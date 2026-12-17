package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.ArmorForgeRecipes;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.HashSet;
import java.util.logging.Logger;

final class ArmorForgeNativeChecks {
    private ArmorForgeNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.armorforge.use");
        check(permission != null && permission.getDefault().getValue(false), "Armor Forge permission missing");
        Block top = world.getBlockAt(50, world.getMinHeight() + 53, 50);
        Block bottom = top.getRelative(BlockFace.DOWN);
        Block chest = bottom.getRelative(BlockFace.NORTH);
        bottom.setType(Material.DISPENSER, false);
        setFacing(bottom, BlockFace.UP);
        top.setType(Material.ANVIL, false);
        Inventory inv = ((Dispenser) bottom.getState()).getInventory();
        var local = new EnhancedCraftingListener(items, logger);
        try {
            check(EnhancedCraftingListener.hasArmorForgeStructure(top), "Valid Forge not recognized");
            setFacing(bottom, BlockFace.NORTH);
            check(local.forge(top) == Outcome.INVALID_STRUCTURE, "Wrong dispenser facing accepted");
            setFacing(bottom, BlockFace.UP);
            top.setType(Material.CHIPPED_ANVIL, false);
            check(local.forge(top) == Outcome.INVALID_STRUCTURE, "Chipped anvil accepted");
            top.setType(Material.DAMAGED_ANVIL, false);
            check(local.forge(top) == Outcome.INVALID_STRUCTURE, "Damaged anvil accepted");
            top.setType(Material.ANVIL, false);

            var catalog = ArmorForgeRecipes.catalog(items);
            check(catalog.size() == 24, "Expected 24 armor recipes");
            var ids = new HashSet<String>();
            for (var entry : catalog) {
                var recipe = entry.recipe();
                var family = entry.family();
                var piece = entry.piece();
                ItemStack result = recipe.output();
                check(ids.add(recipe.id()), "Duplicate armor recipe");
                check(result.getType() == family.material(piece) && result.getMaxStackSize() == 1,
                        "Armor base or stack limit mismatch");
                check(RebarItem.isRebarItem(result, new NamespacedKey("slimeworks", family.itemId(piece))),
                        "Native armor identity missing");
                check(result.getData(DataComponentTypes.ITEM_MODEL).equals(Key.key("slimeworks:" + family.itemId(piece))),
                        "Armor model mismatch");
                check(result.getData(DataComponentTypes.EQUIPPABLE) != null, "Armor lost native equippable component");
                check(result.getEnchantmentLevel(Enchantment.PROTECTION) == family.protection() &&
                        result.getEnchantmentLevel(Enchantment.UNBREAKING) == family.unbreaking() &&
                        result.getEnchantmentLevel(Enchantment.THORNS) == family.thorns(), "Wrong armor enchantments");
                if (family == ArmorForgeRecipes.Family.CACTUS)
                    check(result.getItemMeta() instanceof LeatherArmorMeta leather &&
                            leather.getColor().equals(Color.fromRGB(0x5E7C16)), "Cactus armor dye missing");
                int[] expected = switch (piece) {
                    case HELMET -> new int[]{0, 1, 2, 3, 5};
                    case CHESTPLATE -> new int[]{0, 2, 3, 4, 5, 6, 7, 8};
                    case LEGGINGS -> new int[]{0, 1, 2, 3, 5, 6, 8};
                    case BOOTS -> new int[]{0, 2, 3, 5};
                };
                ItemStack ingredient = switch (family) {
                    case DAMASCUS -> items.damascusSteel();
                    case REINFORCED -> items.reinforcedAlloy();
                    case CACTUS -> ItemStack.of(Material.CACTUS);
                    case GILDED -> items.gildedIron();
                    case GOLD -> items.gold(12);
                    case CHAIN -> items.chain();
                };
                ItemStack[] exact = new ItemStack[9];
                for (int slot : expected) exact[slot] = ingredient.clone();
                check(Arrays.equals(exact, recipe.inputs()), "Incorrect armor pattern: " + recipe.id());

                inv.setContents(recipe.inputs());
                top.setType(Material.CRAFTING_TABLE, false);
                var before = snapshot(inv);
                check(local.craft(top) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Enhanced Crafting Table accepted Armor Forge recipe");
                top.setType(Material.ANVIL, false);
                check(local.forge(top) == Outcome.CRAFTED && inv.getItem(0).equals(result),
                        "Armor recipe failed: " + recipe.id());
                check(local.forge(top) == Outcome.PATTERN_MISMATCH, "Armor output duplicated");

                inv.setContents(doubled(recipe.inputs()));
                check(local.forge(top) == Outcome.CRAFTED, "Stacked armor recipe failed");
                int outputSlot = -1;
                for (int i = 0; i < 9; i++) if (result.equals(inv.getItem(i))) outputSlot = i;
                check(outputSlot >= 0, "Missing local armor output");
                before = snapshot(inv);
                check(local.forge(top) == Outcome.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                        "Unstackable retained armor must block without consuming input");
                inv.setItem(outputSlot, null);
                check(local.forge(top) == Outcome.CRAFTED && inv.getItem(0).equals(result),
                        "Repeat after collecting armor failed");

                inv.setContents(recipe.inputs());
                int occupied = expected[0], empty = 0;
                while (recipe.grid()[empty] != null) empty++;
                inv.setItem(empty, inv.getItem(occupied).clone());
                inv.setItem(occupied, null);
                before = snapshot(inv);
                check(local.forge(top) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Wrong armor shape accepted");
                inv.setContents(recipe.inputs());
                ItemStack counterfeit = ItemStack.of(ingredient.getType());
                counterfeit.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:" + family.itemId(piece)));
                inv.setItem(occupied, counterfeit);
                before = snapshot(inv);
                check(local.forge(top) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Counterfeit armor ingredient accepted");
            }

            // A valid basic Gold Pan grid must not cross the station boundary.
            ItemStack[] pan = new ItemStack[9];
            for (int i = 0; i < 6; i++) pan[i] = ItemStack.of(i == 1 ? Material.BOWL : Material.STONE);
            inv.setContents(pan);
            var before = snapshot(inv);
            check(local.forge(top) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                    "Armor Forge accepted ordinary crafting recipe");

            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark Armor Forge output");
                var routed = new EnhancedCraftingListener(items, logger, chests);
                for (var entry : catalog) {
                    var recipe = entry.recipe();
                    inv.setContents(doubled(recipe.inputs()));
                    for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                    before = snapshot(inv);
                    var destBefore = snapshot(output);
                    check(routed.forge(top) == Outcome.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inv)) && Arrays.equals(destBefore, snapshot(output)),
                            "Blocked external armor craft changed inventory");
                    output.clear();
                    check(routed.forge(top) == Outcome.CRAFTED &&
                            Arrays.equals(recipe.inputs(), snapshot(inv)) &&
                            output.getItem(0).equals(recipe.output()), "First external armor craft failed");
                    check(routed.forge(top) == Outcome.CRAFTED && inv.isEmpty() &&
                            output.getItem(0).equals(recipe.output()) && output.getItem(1).equals(recipe.output()),
                            "Armor must occupy two distinct output slots");
                    check(routed.forge(top) == Outcome.PATTERN_MISMATCH, "External armor output duplicated");
                }
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            top.setType(Material.AIR, false);
            bottom.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_ARMOR_FORGE_PASS (24 recipes, native enchantments, exact grids and routing)");
    }

    private static void setFacing(Block block, BlockFace direction) {
        var data = (Directional) block.getBlockData();
        data.setFacing(direction);
        block.setBlockData(data, false);
    }

    private static ItemStack[] doubled(ItemStack[] inputs) {
        return Arrays.stream(inputs).map(stack -> {
            if (stack == null) return null;
            ItemStack copy = stack.clone();
            copy.setAmount(stack.getAmount() * 2);
            return copy;
        }).toArray(ItemStack[]::new);
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
