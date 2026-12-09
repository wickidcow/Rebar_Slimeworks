package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.OutputChestSupport;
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

final class NetherPanCraftChecks {
    private NetherPanCraftChecks() {}
    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        Block top = world.getBlockAt(61, world.getMinHeight() + 54, 61);
        Block bottom = top.getRelative(BlockFace.DOWN);
        Block chest = bottom.getRelative(BlockFace.EAST);
        top.setType(Material.CRAFTING_TABLE, false);
        bottom.setType(Material.DISPENSER, false);
        Inventory inv = ((Dispenser) bottom.getState()).getInventory();
        var local = new EnhancedCraftingListener(items, logger);
        var chests = new OutputChestSupport(addon, items);
        try {
            var result = items.netherGoldPan();
            check(result.getType() == Material.BOWL &&
                    RebarItem.isRebarItem(result, new NamespacedKey("slimeworks", "nether_gold_pan")), "Native mapped Nether pan");
            fill(inv, items.goldPan(), 1);
            check(local.craft(top) == CRAFTED && result.equals(inv.getItem(0)), "Exact Nether pan grid");
            check(local.craft(top) == PATTERN_MISMATCH, "Replay without inputs");
            fill(inv, items.goldPan(), 2);
            check(local.craft(top) == CRAFTED && local.craft(top) == CRAFTED &&
                    amount(result, 2).equals(inv.getItem(6)), "Two stacked upgrades");
            for (int i = 0; i < 6; i++) check(inv.getItem(i) == null, "Unconsumed input");
            ItemStack fake = ItemStack.of(Material.BOWL);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:gold_pan"));
            fill(inv, fake, 1);
            var before = snapshot(inv);
            check(local.craft(top) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)), "Model-only pan");
            fill(inv, items.goldPan(), 1);
            inv.setItem(0, ItemStack.of(Material.NETHER_BRICKS));
            before = snapshot(inv);
            check(local.craft(top) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)), "Block substituted for brick item");
            fill(inv, items.goldPan(), 1);
            inv.setItem(6, inv.getItem(5));
            inv.setItem(5, null);
            before = snapshot(inv);
            check(local.craft(top) == PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)), "Wrong grid");
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Native chest");
                var routed = new EnhancedCraftingListener(items, logger, chests);
                fill(inv, items.goldPan(), 2);
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.STONE, 64));
                before = snapshot(inv);
                var outputBefore = snapshot(output);
                check(routed.craft(top) == OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)) &&
                        Arrays.equals(outputBefore, snapshot(output)), "Blocked output consumed input");
                output.clear();
                check(routed.craft(top) == CRAFTED && routed.craft(top) == CRAFTED && inv.isEmpty() &&
                        amount(result, 2).equals(output.getItem(0)), "Routed stacked upgrades");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            bottom.setType(Material.AIR, false);
            top.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_NETHER_PAN_CRAFT_PASS (shape, identity, repeats and backpressure)");
    }
    private static void fill(Inventory inv, ItemStack pan, int count) {
        inv.clear();
        for (int i = 0; i < 6; i++) inv.setItem(i, ItemStack.of(Material.NETHER_BRICK, count));
        inv.setItem(1, amount(pan, count));
    }
    private static ItemStack amount(ItemStack item, int count) {
        ItemStack copy = item.clone();
        copy.setAmount(count);
        return copy;
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
