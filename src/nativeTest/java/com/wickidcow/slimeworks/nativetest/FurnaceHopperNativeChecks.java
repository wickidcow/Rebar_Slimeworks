package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** CI only. Use the fixture's retained chunk and the normal ticks of its seven queued smelts. */
final class FurnaceHopperNativeChecks implements Listener {
    private final JavaPlugin plugin;
    private final Block furnace, generator, furnacePull, coalPull, coalPush, control, controlPull;
    private final List<Block> fixtures;
    private int furnaceAttempts, fuelAttempts, insertAttempts;
    private boolean exposed;

    private FurnaceHopperNativeChecks(JavaPlugin plugin, Block furnace) {
        this.plugin = plugin;
        this.furnace = furnace;
        generator = furnace.getRelative(BlockFace.EAST);
        furnacePull = furnace.getRelative(BlockFace.DOWN);
        coalPull = generator.getRelative(BlockFace.DOWN);
        coalPush = generator.getRelative(BlockFace.UP);
        control = furnace.getRelative(BlockFace.NORTH, 3);
        controlPull = control.getRelative(BlockFace.DOWN);
        fixtures = List.of(furnacePull, coalPull, coalPush, control, controlPull);
    }

    static FurnaceHopperNativeChecks install(JavaPlugin plugin, Block furnace) {
        var test = new FurnaceHopperNativeChecks(plugin, furnace);
        test.requireLoaded();
        for (var block : test.fixtures) {
            if (!block.getType().isAir()) throw new AssertionError("Occupied hopper fixture " + block);
        }
        for (var block : test.fixtures) {
            block.setType(block.equals(test.control) ? Material.DISPENSER : Material.HOPPER, false);
        }
        inventory(test.coalPush).setItem(0, ItemStack.of(Material.DIAMOND));
        inventory(test.control).setItem(4, ItemStack.of(Material.EMERALD));
        Bukkit.getPluginManager().registerEvents(test, plugin);
        return test;
    }

    // Count real searches even when a protected target never reaches InventoryMoveItemEvent.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSearch(HopperInventorySearchEvent event) {
        var hopper = event.getBlock();
        var target = event.getSearchBlock();
        if (hopper.equals(furnacePull) && target.equals(furnace)) furnaceAttempts++;
        else if (hopper.equals(coalPull) && target.equals(generator)) fuelAttempts++;
        else if (hopper.equals(coalPush) && target.equals(generator)) insertAttempts++;
        else return;
        if (event.getInventory() != null) exposed = true;
    }

    void verifyAndRemove() {
        HandlerList.unregisterAll(this);
        requireLoaded();
        try {
            if (!inventory(control).isEmpty() || !only(inventory(controlPull), Material.EMERALD))
                throw new AssertionError("Unrelated hopper transfer did not complete");
            if (exposed || furnaceAttempts == 0 || fuelAttempts == 0 || insertAttempts == 0
                    || !inventory(furnacePull).isEmpty() || !inventory(coalPull).isEmpty()
                    || !only(inventory(coalPush), Material.DIAMOND))
                throw new AssertionError("Protected hopper mismatch furnace=" + furnaceAttempts
                        + " generator=" + fuelAttempts + " insert=" + insertAttempts + " exposed=" + exposed);
        } finally {
            for (var block : fixtures) {
                inventory(block).clear();
                block.setType(Material.AIR, false);
            }
        }
        plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_HOPPER_PASS furnace=" + furnaceAttempts
                + " generator=" + fuelAttempts + " insert=" + insertAttempts + " control=1");
    }

    private void requireLoaded() {
        if (!Bukkit.isPrimaryThread() || !furnace.getWorld().isChunkLoaded(furnace.getX() >> 4, furnace.getZ() >> 4))
            throw new AssertionError("Missing retained hopper fixture");
        for (var block : fixtures) {
            if ((block.getX() >> 4) != (furnace.getX() >> 4) || (block.getZ() >> 4) != (furnace.getZ() >> 4))
                throw new AssertionError("Hopper fixture crosses chunk boundary");
        }
    }

    private static Inventory inventory(Block block) {
        return ((Container) block.getState()).getInventory();
    }

    private static boolean only(Inventory inventory, Material material) {
        if (!ItemStack.of(material).equals(inventory.getItem(0))) return false;
        for (int i = 1; i < inventory.getSize(); i++) {
            var item = inventory.getItem(i);
            if (item != null && !item.isEmpty()) return false;
        }
        return true;
    }
}
