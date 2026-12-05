package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;

import static com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome.*;

/** Runs only in the disposable CI server, never in the distributed addon. */
public final class NativeChecks extends JavaPlugin {
    @Override
    public void onEnable() {
        Bukkit.getScheduler().runTask(this, () -> {
            try {
                runChecks();
                getLogger().info("SLIMEWORKS_NATIVE_DISPENSER_PASS (6 cases)");
            } catch (Throwable failure) {
                getLogger().log(java.util.logging.Level.SEVERE,
                        "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
            }
        });
    }

    private void runChecks() {
        JavaPlugin addon = (JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks");
        require(addon != null && addon.isEnabled(), "Slimeworks enabled");
        // Construct fresh templates with the real addon namespace. The addon
        // has already registered these IDs; do not register them a second time.
        SlimeworksItems items = new SlimeworksItems(addon);
        EnhancedCraftingListener station = new EnhancedCraftingListener(items, getLogger());
        World world = Bukkit.getWorlds().getFirst();
        int y = world.getMinHeight() + 12;
        Block top = world.getBlockAt(0, y, 0);
        Block bottom = top.getRelative(BlockFace.DOWN);
        top.setType(Material.CRAFTING_TABLE, false);
        bottom.setType(Material.DROPPER, false);
        require(station.craft(top) == INVALID_STRUCTURE, "Dropper must not work");
        bottom.setType(Material.DISPENSER, false);
        Inventory inventory = ((Dispenser) bottom.getState()).getInventory();

        fill(inventory, 1);
        require(station.craft(top) == CRAFTED, "Exact six-ingredient recipe");
        ItemStack result = inventory.getItem(0);
        require(result != null && result.getAmount() == 1
                && RebarItem.isRebarItem(result, items.goldPanKey())
                && result.isSimilar(items.goldPan()), "Correct native Gold Pan and model");
        for (int i = 1; i < 9; i++) require(empty(inventory.getItem(i)), "Only output remains");

        fill(inventory, 64);
        require(station.craft(top) == CRAFTED, "Full input stacks with space");
        for (int i = 0; i < 6; i++) require(inventory.getItem(i).getAmount() == 63, "Consume exactly one");
        result = inventory.getItem(6);
        require(result != null && result.getAmount() == 1 && result.isSimilar(items.goldPan()), "Output in empty slot");
        ItemStack[] before = snapshot(inventory);
        for (int i = 0; i < 64; i++) {
            require(station.craft(top) == PATTERN_MISMATCH, "Repeated invocation cannot produce output until removed");
        }
        require(Arrays.equals(before, snapshot(inventory)), "Repeated invocation leaves all contents unchanged");

        fill(inventory, 2);
        ItemStack renamed = ItemStack.of(Material.BOWL, 2);
        renamed.editMeta(meta -> meta.displayName(Component.text("Other plugin bowl")));
        inventory.setItem(1, renamed);
        before = snapshot(inventory);
        require(station.craft(top) == PATTERN_MISMATCH, "Modified bowl rejected");
        require(Arrays.equals(before, snapshot(inventory)), "Modified ingredient rejection consumes nothing");

        fill(inventory, 2);
        for (int i = 6; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
        before = snapshot(inventory);
        require(station.craft(top) == PATTERN_MISMATCH, "Occupied required-empty slots rejected");
        require(Arrays.equals(before, snapshot(inventory)), "Full inventory remains intact");

        inventory.clear();
        top.setType(Material.AIR, false);
        bottom.setType(Material.AIR, false);
    }

    private static void fill(Inventory inventory, int amount) {
        inventory.clear();
        for (int i = 0; i < 6; i++) {
            inventory.setItem(i, ItemStack.of(i == 1 ? Material.BOWL : Material.STONE, amount));
        }
    }

    private static boolean empty(ItemStack stack) {
        return stack == null || stack.getType().isAir();
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        ItemStack[] contents = inventory.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null) contents[i] = contents[i].clone();
        }
        return contents;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
