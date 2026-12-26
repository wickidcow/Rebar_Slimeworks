package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.GrindStoneListener;
import com.wickidcow.slimeworks.LumpRecipes;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SingleInputMachine.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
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
import java.util.logging.Logger;
import static com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome.*;

final class LumpNativeChecks {
    private LumpNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        Block top = world.getBlockAt(61, world.getMinHeight() + 52, 61);
        Block dispenser = top.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.EAST);
        top.setType(Material.CRAFTING_TABLE, false);
        dispenser.setType(Material.DISPENSER, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var local = new EnhancedCraftingListener(items, logger);
        var chests = new OutputChestSupport(addon, items);
        var routed = new EnhancedCraftingListener(items, logger, chests);
        try {
            for (var family : LumpRecipes.Family.values()) {
                for (int tier = 1; tier <= 3; tier++) {
                    ItemStack lump = family.item(items, tier);
                    check(lump.getType() == Material.GOLD_NUGGET &&
                            RebarItem.isRebarItem(lump, new NamespacedKey("slimeworks", family.id(tier))),
                            "Lump mapping or identity mismatch");
                }
                for (int tier = 2; tier <= 3; tier++) {
                    ItemStack lower = family.item(items, tier - 1), higher = family.item(items, tier);
                    fill(inv, lower, 1);
                    check(local.craft(top) == CRAFTED && higher.equals(inv.getItem(0)),
                            "Upgrade failed: " + family.id(tier));
                    check(local.craft(top) == PATTERN_MISMATCH, "Upgrade replay duplicated output");

                    fill(inv, lower, 2);
                    check(local.craft(top) == CRAFTED && local.craft(top) == CRAFTED &&
                            amount(higher, 2).equals(inv.getItem(2)), "Stacked exact upgrades failed");
                    for (int i : new int[]{0,1,3,4}) check(inv.getItem(i) == null, "Unconsumed lump");

                    fill(inv, lower, 1);
                    inv.setItem(5, inv.getItem(4));
                    inv.setItem(4, null);
                    var before = snapshot(inv);
                    check(local.craft(top) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                            "Wrong square accepted");
                    fill(inv, lower, 1);
                    ItemStack fake = ItemStack.of(Material.GOLD_NUGGET);
                    fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:" + family.id(tier - 1)));
                    inv.setItem(4, fake);
                    before = snapshot(inv);
                    check(local.craft(top) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                            "Model-only lump accepted");
                    fill(inv, lower, 1);
                    inv.setItem(4, items.lump(family == LumpRecipes.Family.MAGICAL, tier - 1));
                    before = snapshot(inv);
                    check(local.craft(top) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                            "Mixed lump families accepted");

                    chest.setType(Material.CHEST, false);
                    Inventory output = ((Chest) chest.getState()).getInventory();
                    check(chests.markPlacedBlock(chest, items.outputChest()), "Native chest marker");
                    try {
                        fill(inv, lower, 2);
                        for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.STONE, 64));
                        before = snapshot(inv);
                        var destBefore = snapshot(output);
                        check(routed.craft(top) == OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                                Arrays.equals(destBefore, snapshot(output)), "Blocked upgrade consumed input");
                        output.clear();
                        check(routed.craft(top) == CRAFTED && routed.craft(top) == CRAFTED && inv.isEmpty()
                                && amount(higher, 2).equals(output.getItem(0)), "Routed upgrade failed");
                        check(routed.craft(top) == PATTERN_MISMATCH, "Routed upgrade duplicated result");
                    } finally {
                        output.clear();
                        chest.setType(Material.AIR, false);
                    }
                }
            }
            inv.clear();
            GrindStoneNativeChecks.buildGrindStone(top);
            inv = ((Dispenser) dispenser.getState()).getInventory();
            var grinder = new GrindStoneListener(items, null, logger);
            for (var family : LumpRecipes.Family.values()) {
                inv.clear();
                Material raw = family == LumpRecipes.Family.MAGICAL ? Material.NETHER_WART : Material.ENDER_EYE;
                inv.setItem(0, ItemStack.of(raw));
                check(grinder.grind(top) == Status.CRAFTED &&
                        amount(family.item(items, 1), 2).equals(inv.getItem(0)), "Tier I acquisition");
                check(grinder.grind(top) == Status.INPUT_MISSING, "Tier I cannot be recycled");
                inv.clear();
                inv.setItem(0, family.item(items, 3));
                check(grinder.grind(top) == Status.CRAFTED &&
                        amount(family.item(items, 2), 4).equals(inv.getItem(0)), "Tier III recycling");
                for (int i = 0; i < 4; i++) check(grinder.grind(top) == Status.CRAFTED, "Tier II recycling");
                ItemStack expected = amount(family.item(items, 1), 16);
                check(Arrays.stream(inv.getContents()).filter(java.util.Objects::nonNull).count() == 1 &&
                        Arrays.stream(inv.getContents()).anyMatch(expected::equals), "Tier I conservation");
                check(grinder.grind(top) == Status.INPUT_MISSING, "Tier I cannot be recycled further");
            }
            inv.clear();
            inv.setItem(0, ItemStack.of(Material.GOLD_NUGGET));
            ItemStack fake = ItemStack.of(Material.GOLD_NUGGET);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:magic_lump_2"));
            inv.setItem(1, fake);
            var before = snapshot(inv);
            check(grinder.grind(top) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(inv)),
                    "Plain or model-only nugget recycled");
        } finally {
            inv.clear();
            top.setType(Material.AIR, false);
            dispenser.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_LUMPS_PASS (four upgrades, identities, routing and recycling)");
    }

    private static void fill(Inventory inv, ItemStack input, int count) {
        inv.clear();
        for (int i : new int[]{0,1,3,4}) inv.setItem(i, amount(input, count));
    }
    private static ItemStack amount(ItemStack stack, int count) {
        ItemStack result = stack.clone();
        result.setAmount(count);
        return result;
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
