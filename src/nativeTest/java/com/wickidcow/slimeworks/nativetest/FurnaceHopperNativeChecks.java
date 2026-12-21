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

/** CI only. Real hopper ticks in already retained test chunks. */
final class FurnaceHopperNativeChecks implements Listener {
    private final JavaPlugin plugin;
    private final Block generator, load, cable, loadPull, coalPull, coalPush, control, controlPull;
    private final Block cablePush, loadPush;
    private int cableAttempts, loadPushAttempts;
    private final List<Block> fixtures;
    private int loadAttempts, fuelAttempts, insertAttempts;
    private boolean exposed, resumed;

    private FurnaceHopperNativeChecks(JavaPlugin plugin, Block generator, Block load, Block cable) {
        this.plugin = plugin;
        this.generator = generator;
        this.load = load;
        this.cable = cable;
        loadPull = load.getRelative(BlockFace.DOWN);
        coalPull = generator.getRelative(BlockFace.DOWN);
        coalPush = generator.getRelative(BlockFace.UP);
        control = load.getRelative(BlockFace.NORTH, 3);
        controlPull = control.getRelative(BlockFace.DOWN);
        cablePush = cable == null ? null : cable.getRelative(BlockFace.UP);
        loadPush = cable == null ? null : load.getRelative(BlockFace.UP);
        fixtures = cable == null ? List.of(loadPull, coalPull, coalPush, control, controlPull)
                : List.of(loadPull, coalPull, coalPush, control, controlPull, cablePush, loadPush);
    }

    static FurnaceHopperNativeChecks install(JavaPlugin plugin, Block furnace) {
        return new FurnaceHopperNativeChecks(plugin, furnace.getRelative(BlockFace.EAST), furnace, null).install();
    }

    static FurnaceHopperNativeChecks stationary(JavaPlugin plugin, Block generator, Block capacitor) {
        return new FurnaceHopperNativeChecks(plugin, generator, capacitor, generator.getRelative(BlockFace.WEST)).install();
    }

    // Observe the original saved hoppers. Never replace or refill a protected fixture.
    static FurnaceHopperNativeChecks resume(JavaPlugin plugin, Block generator, Block capacitor) {
        var test = new FurnaceHopperNativeChecks(plugin, generator, capacitor, generator.getRelative(BlockFace.WEST));
        return resume(test);
    }

    static FurnaceHopperNativeChecks resumePair(JavaPlugin plugin, Block furnace) {
        return resume(new FurnaceHopperNativeChecks(plugin, furnace.getRelative(BlockFace.EAST), furnace, null));
    }

    private static FurnaceHopperNativeChecks resume(FurnaceHopperNativeChecks test) {
        test.requireLoaded();
        for (var block : test.fixtures) {
            if (block.getType() != (block.equals(test.control) ? Material.DISPENSER : Material.HOPPER))
                throw new AssertionError("Missing saved hopper fixture");
        }
        if (!inventory(test.control).isEmpty() || !only(inventory(test.controlPull), Material.EMERALD))
            throw new AssertionError("Control stock changed on restart");
        // A second control transfer must occur before any loaded enrollment check.
        inventory(test.control).setItem(4, ItemStack.of(Material.EMERALD));
        test.resumed = true;
        Bukkit.getPluginManager().registerEvents(test, test.plugin);
        return test;
    }

    private FurnaceHopperNativeChecks install() {
        requireLoaded();
        for (var block : fixtures) {
            if (!block.getType().isAir()) throw new AssertionError("Occupied hopper fixture " + block);
        }
        for (var block : fixtures) {
            block.setType(block.equals(control) ? Material.DISPENSER : Material.HOPPER, false);
        }
        inventory(coalPush).setItem(0, ItemStack.of(Material.DIAMOND));
        if (cable != null) {
            inventory(cablePush).setItem(0, ItemStack.of(Material.STONE));
            inventory(loadPush).setItem(0, ItemStack.of(Material.GOLD_INGOT));
        }
        inventory(control).setItem(4, ItemStack.of(Material.EMERALD));
        Bukkit.getPluginManager().registerEvents(this, plugin);
        return this;
    }

    // Count real searches even when a protected target never reaches InventoryMoveItemEvent.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSearch(HopperInventorySearchEvent event) {
        var hopper = event.getBlock();
        var target = event.getSearchBlock();
        if (hopper.equals(loadPull) && target.equals(load)) loadAttempts++;
        else if (hopper.equals(coalPull) && target.equals(generator)) fuelAttempts++;
        else if (hopper.equals(coalPush) && target.equals(generator)) insertAttempts++;
        else if (cable != null && hopper.equals(cablePush) && target.equals(cable)) cableAttempts++;
        else if (cable != null && hopper.equals(loadPush) && target.equals(load)) loadPushAttempts++;
        else return;
        if (event.getInventory() != null) exposed = true;
    }

    // Ignore prior search counts. Exposure and physical stock remain cumulative.
    void afterReload() {
        requireLoaded();
        cableAttempts = loadPushAttempts = loadAttempts = fuelAttempts = insertAttempts = 0;
    }

    void verifyBeforeEnrollment() {
        if (!resumed) throw new AssertionError("Expected persisted hoppers");
        verify();
        plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_EARLY_HOPPER_PASS control=2 generatorPull=" + fuelAttempts
                + " generatorPush=" + insertAttempts + " cablePush=" + cableAttempts
                + " capacitorPull=" + loadAttempts + " capacitorPush=" + loadPushAttempts);
        afterReload();
    }

    private void verify() {
        requireLoaded();
        if (!inventory(control).isEmpty() || !only(inventory(controlPull), Material.EMERALD, resumed ? 2 : 1))
            throw new AssertionError("Unrelated hopper transfer did not complete");
        if (cable != null && (cableAttempts == 0 || loadPushAttempts == 0
                || !only(inventory(cablePush), Material.STONE) || !only(inventory(loadPush), Material.GOLD_INGOT)
                || !inventory(cable).isEmpty() || !inventory(load).isEmpty()))
            throw new AssertionError("Stationary carrier received stock or missed a hopper search");
        if (exposed || loadAttempts == 0 || fuelAttempts == 0 || insertAttempts == 0
                || !inventory(loadPull).isEmpty() || !inventory(coalPull).isEmpty()
                || !only(inventory(coalPush), Material.DIAMOND))
            throw new AssertionError("Protected hopper mismatch furnace=" + loadAttempts
                    + " generator=" + fuelAttempts + " insert=" + insertAttempts + " exposed=" + exposed);
    }

    void verifyAndRemove() {
        finish(true);
    }

    void finish(boolean remove) {
        HandlerList.unregisterAll(this);
        verify();
        if (cable == null && (resumed || !remove)) {
            if (!inventory(load).isEmpty() || !only(inventory(generator), Material.COAL, 3, 4))
                throw new AssertionError("Reserved furnace stock changed before admission");
        }
        if (remove) {
            for (var block : fixtures) {
                inventory(block).clear();
                block.setType(Material.AIR, false);
            }
        }
        if (cable != null) {
            plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_HOPPER_PASS control=" + (resumed ? 2 : 1)
                    + " generatorPull=" + fuelAttempts
                    + " generatorPush=" + insertAttempts + " cablePush=" + cableAttempts
                    + " capacitorPull=" + loadAttempts + " capacitorPush=" + loadPushAttempts);
            return;
        }
        if (resumed) {
            plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_PRELOAD_PASS coal=3 control=2 furnacePull=" + loadAttempts
                    + " generatorPull=" + fuelAttempts + " generatorPush=" + insertAttempts);
            return;
        }
        plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_HOPPER_PASS furnace=" + loadAttempts
                + " generator=" + fuelAttempts + " insert=" + insertAttempts + " control=1");
    }

    private void requireLoaded() {
        if (!Bukkit.isPrimaryThread() || !load.getWorld().isChunkLoaded(load.getX() >> 4, load.getZ() >> 4))
            throw new AssertionError("Missing retained hopper fixture");
        for (var block : fixtures) {
            int x = block.getX() >> 4, z = block.getZ() >> 4;
            if (block.getWorld() != load.getWorld() || z != (load.getZ() >> 4)
                    || (x != (load.getX() >> 4) && (cable == null || x != (generator.getX() >> 4)))
                    || !block.getWorld().isChunkLoaded(x, z))
                throw new AssertionError("Hopper fixture outside retained chunks");
        }
    }

    private static Inventory inventory(Block block) {
        return ((Container) block.getState()).getInventory();
    }

    private static boolean only(Inventory inventory, Material material) {
        return only(inventory, material, 1);
    }

    private static boolean only(Inventory inventory, Material material, int count) {
        return only(inventory, material, count, 0);
    }

    private static boolean only(Inventory inventory, Material material, int count, int slot) {
        if (!ItemStack.of(material, count).equals(inventory.getItem(slot))) return false;
        for (int i = 0; i < inventory.getSize(); i++) {
            if (i == slot) continue;
            var item = inventory.getItem(i);
            if (item != null && !item.isEmpty()) return false;
        }
        return true;
    }
}
