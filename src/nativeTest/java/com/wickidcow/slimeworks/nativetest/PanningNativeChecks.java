package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.GoldPanDrops;
import com.wickidcow.slimeworks.HeldMaterialProcessor.Status;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.PanningMachineListener;
import com.wickidcow.slimeworks.PanningRecipes;
import com.wickidcow.slimeworks.SlimeworksItems;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

final class PanningNativeChecks {
    private PanningNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.panning.use");
        check(permission != null && permission.getDefault().getValue(false), "Missing default panning permission");
        Block trapdoor = world.getBlockAt(60, world.getMinHeight() + 53, 60);
        Block base = trapdoor.getRelative(BlockFace.DOWN);
        Block chest = base.getRelative(BlockFace.NORTH);
        base.setType(Material.CAULDRON, false);
        Inventory storage = Bukkit.createInventory(null, 36);
        var player = TableSawNativeChecks.storageProxy(storage);
        var roll = new AtomicInteger();
        var calls = new AtomicInteger();
        var machine = new PanningMachineListener(items, null, logger, () -> {
            calls.incrementAndGet(); return roll.get();
        });
        try {
            // Only coordinates are available. Any unloaded block material,
            // neighbor or block-state read must fail the native fixture.
            int farChunk = 62500;
            check(!world.isChunkLoaded(farChunk, farChunk), "Boundary fixture chunk unexpectedly loaded");
            Block unavailable = (Block) java.lang.reflect.Proxy.newProxyInstance(
                    Block.class.getClassLoader(), new Class<?>[]{Block.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getWorld" -> world;
                        case "getX", "getZ" -> 1000000;
                        default -> throw new AssertionError("Unloaded panning block accessed: " + method.getName());
                    });
            check(!PanningMachineListener.hasStructure(null) &&
                    !PanningMachineListener.hasStructure(unavailable) &&
                    machine.pan(unavailable, player, ItemStack.of(Material.GRAVEL)) == Status.INVALID_STRUCTURE &&
                    calls.get() == 0 && storage.isEmpty() &&
                    !world.isChunkLoaded(farChunk, farChunk),
                    "Unloaded panning structure accessed material, rolled or loaded chunk");
            for (Material wood : Tag.WOODEN_TRAPDOORS.getValues()) {
                trapdoor.setType(wood, false);
                check(PanningMachineListener.hasStructure(trapdoor), "Wooden trapdoor rejected: " + wood);
            }
            trapdoor.setType(Material.IRON_TRAPDOOR, false);
            check(!PanningMachineListener.hasStructure(trapdoor), "Metal trapdoor accepted");
            trapdoor.setType(Material.OAK_TRAPDOOR, false);
            base.setType(Material.WATER_CAULDRON, false);
            check(PanningMachineListener.hasStructure(trapdoor), "Water cauldron rejected");
            base.setType(Material.LAVA_CAULDRON, false);
            check(!PanningMachineListener.hasStructure(trapdoor), "Lava cauldron accepted");
            base.setType(Material.CAULDRON, false);

            for (Material input : List.of(Material.GRAVEL, Material.SOUL_SAND)) {
                var catalog = PanningRecipes.outcomes(items, input);
                int[] counts = new int[catalog.size()];
                for (int i = 0; i < 100; i++) {
                    roll.set(i);
                    storage.clear();
                    storage.setItem(4, ItemStack.of(input, 2));
                    ItemStack expected = input == Material.GRAVEL ? gravel(items, i) : soul(i);
                    check(machine.pan(trapdoor, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                            storage.getItem(4).equals(ItemStack.of(input)) &&
                            storage.getItem(0).equals(expected), "Incorrect panning outcome: " + input + "/" + i);
                    counts[PanningRecipes.indexForRoll(catalog, i)]++;
                    check(storage.getItem(1) == null, "Extra output");
                }
                for (int i = 0; i < counts.length; i++)
                    check(counts[i] == catalog.get(i).percent(), "Incorrect weighted count");
            }
            check(calls.get() == 200, "Expected one roll per successful conversion");
            storage.clear();
            ItemStack fake = ItemStack.of(Material.GRAVEL);
            fake.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Modified Gravel")));
            storage.setItem(4, fake);
            var before = snapshot(storage);
            check(machine.pan(trapdoor, player, fake) == Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(storage)) && calls.get() == 200, "Counterfeit input rolled");
            check(machine.pan(trapdoor, player, ItemStack.of(Material.GRAVEL)) == Status.CHANGED &&
                    calls.get() == 200, "Stale held item rolled");
            storage.clear();
            for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, ItemStack.of(Material.GRAVEL, 2));
            storage.setItem(0, ItemStack.of(Material.FLINT, 63));
            before = snapshot(storage);
            check(machine.pan(trapdoor, player, storage.getItem(4).clone()) == Status.OUTPUT_BLOCKED &&
                    Arrays.equals(before, snapshot(storage)) && calls.get() == 200, "Selective capacity allowed a roll");
            // Last input frees a slot for every possible one-item reward.
            storage.setItem(4, ItemStack.of(Material.GRAVEL));
            roll.set(40);
            check(machine.pan(trapdoor, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(4).equals(items.siftedOre()) && calls.get() == 201, "Freed input capacity failed");

            // The random selector can invoke synchronous callbacks. A
            // capacity change after preflight must not commit a stale plan.
            storage.clear();
            storage.setItem(4, ItemStack.of(Material.GRAVEL, 2));
            var configuredLimit = new AtomicInteger(64);
            var changingPlayer = TableSawNativeChecks.storageProxy(storage, configuredLimit::get);
            var changingCalls = new AtomicInteger();
            var changingLocal = new PanningMachineListener(items, null, logger, () -> {
                changingCalls.incrementAndGet();
                configuredLimit.set(1);
                return 40;
            });
            before = snapshot(storage);
            check(changingLocal.pan(trapdoor, changingPlayer, storage.getItem(4).clone()) == Status.CHANGED &&
                    Arrays.equals(before, snapshot(storage)) && changingCalls.get() == 1,
                    "Random callback changed local capacity and still consumed input");
            configuredLimit.set(64);
            var recovered = new PanningMachineListener(items, null, logger, () -> 40);
            check(recovered.pan(trapdoor, changingPlayer, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(4).equals(ItemStack.of(Material.GRAVEL)) &&
                    storage.getItem(0).equals(items.siftedOre()),
                    "Local panning failed after capacity recovery");

            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark panning output");
                var routed = new PanningMachineListener(items, chests, logger, () -> {
                    calls.incrementAndGet(); return 99;
                });
                storage.clear();
                storage.setItem(4, ItemStack.of(Material.SOUL_SAND, 2));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                output.setItem(0, ItemStack.of(Material.GHAST_TEAR, 63));
                before = snapshot(storage);
                var destBefore = snapshot(output);
                check(routed.pan(trapdoor, player, storage.getItem(4).clone()) == Status.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(storage)) && Arrays.equals(destBefore, snapshot(output)) &&
                        calls.get() == 201, "External selective capacity allowed a roll or fallback");
                output.clear();
                int outputLimit = output.getMaxStackSize();
                var changingOutputCalls = new AtomicInteger();
                var changingOutput = new PanningMachineListener(items, chests, logger, () -> {
                    changingOutputCalls.incrementAndGet();
                    output.setMaxStackSize(1);
                    return 99;
                });
                before = snapshot(storage);
                destBefore = snapshot(output);
                try {
                    check(changingOutput.pan(trapdoor, player, storage.getItem(4).clone()) == Status.CHANGED &&
                            Arrays.equals(before, snapshot(storage)) &&
                            Arrays.equals(destBefore, snapshot(output)) &&
                            changingOutputCalls.get() == 1,
                            "Random callback changed Output Chest capacity and still consumed input");
                } finally {
                    output.setMaxStackSize(outputLimit);
                }
                check(routed.pan(trapdoor, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.getItem(4).equals(ItemStack.of(Material.SOUL_SAND)) &&
                        output.getItem(0).equals(ItemStack.of(Material.GHAST_TEAR)), "Routed soul reward failed");
                check(routed.pan(trapdoor, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.isEmpty() && output.getItem(0).equals(ItemStack.of(Material.GHAST_TEAR, 2)) &&
                        calls.get() == 203, "Repeated routed panning failed");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            storage.clear();
            trapdoor.setType(Material.AIR, false);
            base.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_PANNING_PASS (all wooden trapdoors, 200 rolls, capacity and routing)");
    }
    private static ItemStack gravel(SlimeworksItems items, int roll) {
        return switch (GoldPanDrops.fromRoll(roll)) {
            case FLINT -> ItemStack.of(Material.FLINT);
            case SIFTED_ORE -> items.siftedOre();
            case CLAY_BALL -> ItemStack.of(Material.CLAY_BALL);
            case IRON_NUGGET -> ItemStack.of(Material.IRON_NUGGET);
        };
    }
    private static ItemStack soul(int roll) {
        return ItemStack.of(roll < 50 ? Material.QUARTZ : roll < 75 ? Material.GOLD_NUGGET :
                roll < 85 ? Material.NETHER_WART : roll < 93 ? Material.BLAZE_POWDER :
                roll < 98 ? Material.GLOWSTONE_DUST : Material.GHAST_TEAR);
    }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(s -> s == null ? null : s.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
