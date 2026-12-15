package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.MetalResource;
import com.wickidcow.slimeworks.OreWasherListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SingleInputMachine;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.SmelteryListener;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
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

/**
 * Native CI-only Paper/Rebar integration tests for washer/dust/ingot pipeline.
 *
 * Each of the nine metal outcomes is tested against a real Dispenser inventory.
 * No automation/chunk loading is enabled in the production machine handlers.
 */
final class MetalProcessingNativeChecks {
    private MetalProcessingNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        OutputChestSupport chests = new OutputChestSupport(addon, items);
        testReadOnlyReservation(items);
        testWasher(world, items, chests, logger);
        testSmeltery(world, items, chests, logger);
        logger.info("SLIMEWORKS_NATIVE_METALS_PASS (9 dusts, 9 ingots, Output Chest and capacity)");
    }

    private static void testReadOnlyReservation(SlimeworksItems items) {
        ItemStack copper = items.dust(MetalResource.COPPER);
        ItemStack[] slots = new ItemStack[9];
        slots[0] = stack(copper, 2);
        slots[8] = stack(copper, 1);
        var two = new SingleInputMachine.Requirement(copper::isSimilar, 2);
        var one = new SingleInputMachine.Requirement(copper::isSimilar, 1);
        var requirements = java.util.List.of(two, one);
        require(SingleInputMachine.hasIngredients(slots, requirements),
                "Reservation must accept split quantities and overlapping identity requirements");
        require(!SingleInputMachine.hasIngredients(slots, java.util.List.of(two, two)),
                "Reservation must not count already reserved items twice");
        require(slots[0].getAmount() == 2 && slots[8].getAmount() == 1,
                "Read-only reservation must not mutate input stacks");
        ItemStack fake = ItemStack.of(copper.getType());
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:copper_dust"));
        slots[8] = fake;
        require(!SingleInputMachine.hasIngredients(slots, requirements),
                "Model-only counterfeit must not satisfy the quantity preflight");
        require(slots[0].getAmount() == 2 && slots[8].equals(fake),
                "Rejected preflight must leave both genuine and fake stacks untouched");
    }

    private static void testWasher(World world, SlimeworksItems items,
                                   OutputChestSupport chests, Logger logger) {
        int y = world.getMinHeight() + 38;
        // Positive routing fixture: all horizontal neighbors share the loaded anchor chunk.
        Block fence = world.getBlockAt(50, y, 50);
        Block top = fence.getRelative(BlockFace.UP);
        Block bottom = fence.getRelative(BlockFace.DOWN);
        top.setType(Material.DISPENSER, false);
        fence.setType(Material.OAK_FENCE, false);
        bottom.setType(Material.CAULDRON, false);
        Inventory inventory = ((Dispenser) top.getState()).getInventory();

        try {
            require(OreWasherListener.hasStructure(fence), "Washer: structure invalid");
            for (int roll = 0; roll < 9; roll++) {
                int selected = roll;
                OreWasherListener washer = new OreWasherListener(
                        items, null, logger, () -> selected);
                inventory.clear();
                inventory.setItem(0, stack(items.siftedOre(), 2));
                require(washer.wash(fence) == SingleInputMachine.Status.CRAFTED,
                        "Washer did not process Sifted Ore at roll " + roll);
                require(inventory.getItem(0) != null && inventory.getItem(0).getAmount() == 1 &&
                                inventory.getItem(0).isSimilar(items.siftedOre()),
                        "Washer must consume exactly one native Sifted Ore");
                ItemStack dust = inventory.getItem(1);
                require(dust != null && dust.getAmount() == 1 &&
                                dust.isSimilar(items.dust(MetalResource.fromRoll(roll))),
                        "Incorrect native Metal Dust for roll " + roll);
                require(RebarItem.isRebarItem(dust, items.dustKey(MetalResource.fromRoll(roll))),
                        "Dust must have native namespaced Rebar PDC identity");
            }

            // A renamed/model-only vanilla item must never masquerade as Sifted Ore.
            inventory.clear();
            ItemStack fake = ItemStack.of(Material.GUNPOWDER);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:sifted_ore"));
            inventory.setItem(0, fake);
            ItemStack[] before = snapshot(inventory);
            require(new OreWasherListener(items, null, logger, () -> 0).wash(fence)
                            == SingleInputMachine.Status.INPUT_MISSING,
                    "Visual imitation cannot wash as real Sifted Ore");
            require(Arrays.equals(before, snapshot(inventory)), "Fake wash mutated inventory");

            // All slots occupied with more than one Sifted Ore: no dust output
            // can fit. Refuse the craft before subtracting anything.
            inventory.clear();
            for (int i = 0; i < 9; i++) {
                inventory.setItem(i, stack(items.siftedOre(), 2));
            }
            before = snapshot(inventory);
            require(new OreWasherListener(items, null, logger, () -> 0).wash(fence)
                            == SingleInputMachine.Status.OUTPUT_BLOCKED,
                    "Full input inventory must not lose a Sifted Ore");
            require(Arrays.equals(before, snapshot(inventory)), "Blocked wash consumed Sifted Ore");

            // Selective capacity must not let a player reroll until a favored
            // dust happens to fit. Even the deterministic test roll is not
            // invoked when the other eight outcomes cannot fit.
            java.util.concurrent.atomic.AtomicInteger draws = new java.util.concurrent.atomic.AtomicInteger();
            OreWasherListener fairWasher = new OreWasherListener(items, null, logger, () -> {
                draws.incrementAndGet();
                return 6;
            });
            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(0, stack(items.siftedOre(), 2));
            inventory.setItem(1, items.dust(MetalResource.LEAD));
            before = snapshot(inventory);
            require(fairWasher.wash(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            draws.get() == 0 && Arrays.equals(before, snapshot(inventory)),
                    "Selective local capacity must block before drawing or consuming");
            inventory.setItem(0, items.siftedOre());
            require(fairWasher.wash(fence) == SingleInputMachine.Status.CRAFTED &&
                            draws.get() == 1 &&
                            inventory.getItem(1).equals(stack(items.dust(MetalResource.LEAD), 2)),
                    "Consumed last ore frees a slot for every outcome; roll exactly once");

            // Salt uses two plain Sand, even when split across slots; no RNG.
            inventory.clear();
            inventory.setItem(0, ItemStack.of(Material.SAND));
            before = snapshot(inventory);
            require(fairWasher.wash(fence) == SingleInputMachine.Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(inventory)) && draws.get() == 1,
                    "One Sand cannot make Salt or draw a dust");
            inventory.setItem(3, ItemStack.of(Material.SAND, 3));
            require(fairWasher.wash(fence) == SingleInputMachine.Status.CRAFTED &&
                    inventory.getItem(0).isSimilar(items.salt()) &&
                    inventory.getItem(3).getAmount() == 2 && draws.get() == 1,
                    "Split Sand stacks must consume exactly two and make one native Salt");
            require(RebarItem.isRebarItem(inventory.getItem(0), new org.bukkit.NamespacedKey("slimeworks", "salt")),
                    "Salt must have authoritative native identity");
            inventory.clear();
            ItemStack fakeSand = ItemStack.of(Material.SAND, 2);
            fakeSand.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Custom Sand")));
            inventory.setItem(0, fakeSand);
            inventory.setItem(1, ItemStack.of(Material.SAND));
            before = snapshot(inventory);
            require(fairWasher.wash(fence) == SingleInputMachine.Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(inventory)), "Custom Sand must not satisfy recipe");
            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.SAND, 64));
            before = snapshot(inventory);
            require(fairWasher.wash(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                    Arrays.equals(before, snapshot(inventory)), "Blocked salt must preserve all sand");
            Block chest = top.getRelative(BlockFace.EAST);
            chest.setType(Material.CHEST, false);
            Inventory outputInventory = ((Chest) chest.getState()).getInventory();
            try {
                require(chests.markPlacedBlock(chest, items.outputChest()),
                        "Washer Output Chest marker could not be staged");
                inventory.clear();
                inventory.setItem(0, items.siftedOre());
                require(new OreWasherListener(items, chests, logger, () -> 6).wash(fence)
                                == SingleInputMachine.Status.CRAFTED,
                        "Washer must route lead dust into adjacent native Output Chest");
                require(inventory.isEmpty(), "Output Chest wash must consume input with no duplicate");
                require(outputInventory.getItem(0) != null &&
                                outputInventory.getItem(0).isSimilar(items.dust(MetalResource.LEAD)),
                        "Washer Output Chest produced wrong lead dust result");

                outputInventory.clear();
                for (int i = 0; i < outputInventory.getSize(); i++) {
                    outputInventory.setItem(i, ItemStack.of(Material.DIRT, 64));
                }
                inventory.setItem(0, items.siftedOre());
                before = snapshot(inventory);
                ItemStack[] chestBefore = snapshot(outputInventory);
                require(new OreWasherListener(items, chests, logger, () -> 6).wash(fence)
                                == SingleInputMachine.Status.OUTPUT_BLOCKED,
                        "Full washer Output Chest must block crafting");
                require(Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(chestBefore, snapshot(outputInventory)),
                        "Blocked washer must leave both inventories unchanged");

                // Same selective-capacity exploit via native Output Chest.
                outputInventory.setItem(0, items.dust(MetalResource.LEAD));
                chestBefore = snapshot(outputInventory);
                OreWasherListener routedFair = new OreWasherListener(items, chests, logger, () -> {
                    draws.incrementAndGet();
                    return 6;
                });
                require(routedFair.wash(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                draws.get() == 1 && Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(chestBefore, snapshot(outputInventory)),
                        "Selective external capacity must block before drawing or consuming");
                outputInventory.setItem(1, null);
                require(routedFair.wash(fence) == SingleInputMachine.Status.CRAFTED &&
                                draws.get() == 2 && inventory.isEmpty() &&
                                outputInventory.getItem(0).equals(stack(items.dust(MetalResource.LEAD), 2)),
                        "Available external slot permits every outcome and exactly one draw");
                // External Salt delivery and blocked destination leave no partial consumption.
                inventory.setItem(0, ItemStack.of(Material.SAND, 2));
                outputInventory.setItem(1, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                chestBefore = snapshot(outputInventory);
                require(routedFair.wash(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(inventory)) &&
                        Arrays.equals(chestBefore, snapshot(outputInventory)),
                        "Full output chest must preserve Sand");
                outputInventory.setItem(1, null);
                require(routedFair.wash(fence) == SingleInputMachine.Status.CRAFTED &&
                        inventory.isEmpty() && outputInventory.getItem(1).isSimilar(items.salt()) &&
                        draws.get() == 2, "Salt routes externally without a random roll");
            } finally {
                outputInventory.clear();
                chest.setType(Material.AIR, false);
            }

            bottom.setType(Material.AIR, false);
            before = snapshot(inventory);
            require(new OreWasherListener(items, null, logger, () -> 0).wash(fence)
                            == SingleInputMachine.Status.INVALID_INVENTORY,
                    "Washer without Cauldron must not process");
            require(Arrays.equals(before, snapshot(inventory)),
                    "Invalid multiblock must preserve items");
        } finally {
            inventory.clear();
            top.setType(Material.AIR, false);
            fence.setType(Material.AIR, false);
            bottom.setType(Material.AIR, false);
        }
    }

    private static void testSmeltery(World world, SlimeworksItems items,
                                    OutputChestSupport chests, Logger logger) {
        int y = world.getMinHeight() + 40;
        // Keep the supports and all output-route candidates inside the loaded chunk.
        Block fence = world.getBlockAt(66, y, 66);
        Block dispenserBlock = fence.getRelative(BlockFace.DOWN);
        Block fire = dispenserBlock.getRelative(BlockFace.DOWN);
        Block netherrack = fire.getRelative(BlockFace.DOWN);
        Block east = dispenserBlock.getRelative(BlockFace.EAST);
        Block west = dispenserBlock.getRelative(BlockFace.WEST);
        netherrack.setType(Material.NETHERRACK, false);
        fire.setType(Material.FIRE, false);
        dispenserBlock.setType(Material.DISPENSER, false);
        east.setType(Material.NETHER_BRICKS, false);
        west.setType(Material.NETHER_BRICKS, false);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        Inventory inventory = ((Dispenser) dispenserBlock.getState()).getInventory();

        try {
            require(SmelteryListener.hasStructure(fence), "Smeltery multiblock is invalid");
            SmelteryListener smeltery = new SmelteryListener(items, null, logger);
            PoweredManualIsolationNativeChecks.expectEarlyOwnedRefusal(dispenserBlock,
                    () -> smeltery.smelt(fence), "Smeltery");
            for (MetalResource metal : MetalResource.values()) {
                inventory.clear();
                inventory.setItem(0, stack(items.dust(metal), 2));
                require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED,
                        "Smeltery failed for " + metal);
                require(inventory.getItem(0) != null &&
                                inventory.getItem(0).isSimilar(items.dust(metal)) &&
                                inventory.getItem(0).getAmount() == 1,
                        "Smeltery consumed too much dust for " + metal);
                ItemStack product = inventory.getItem(1);
                require(product != null && product.getAmount() == 1 &&
                                product.isSimilar(items.ingot(metal)),
                        "Smeltery produced incorrect Ingot for " + metal);
                if (metal.usesNativeIngot()) {
                    require(RebarItem.isRebarItem(product, items.ingotKey(metal)),
                            "Expected native PDC on custom Ingot " + metal);
                } else {
                    require(product.getType() == Material.IRON_INGOT,
                            "Iron Dust should produce vanilla Iron Ingot");
                }
            }

            // Incorrect custom item with identical model is not a valid native Dust.
            inventory.clear();
            ItemStack fakeDust = ItemStack.of(Material.GUNPOWDER);
            fakeDust.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:lead_dust"));
            inventory.setItem(0, fakeDust);
            ItemStack[] before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Smeltery accepted a model-only fake Lead Dust");
            require(Arrays.equals(before, snapshot(inventory)), "Invalid input mutated inventory");

            // Mixed stacks: skip fake and unrelated items, then process only
            // the first authentic dust in physical slot order. The cached
            // templates must not be mutated by output insertion.
            inventory.clear();
            inventory.setItem(0, fakeDust);
            inventory.setItem(1, ItemStack.of(Material.DIRT));
            inventory.setItem(2, stack(items.dust(MetalResource.ZINC), 2));
            inventory.setItem(3, items.dust(MetalResource.LEAD));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED,
                    "Mixed dispenser failed to select first authentic dust");
            require(inventory.getItem(0).equals(fakeDust) &&
                            inventory.getItem(1).equals(ItemStack.of(Material.DIRT)) &&
                            inventory.getItem(2).equals(items.dust(MetalResource.ZINC)) &&
                            inventory.getItem(3).equals(items.dust(MetalResource.LEAD)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.ZINC)),
                    "Mixed smelt changed a non-selected slot or produced the wrong metal");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED,
                    "Second mixed-input smelt failed");
            require(inventory.getItem(2) == null &&
                            inventory.getItem(3).equals(items.dust(MetalResource.LEAD)) &&
                            inventory.getItem(4).equals(stack(items.ingot(MetalResource.ZINC), 2)),
                    "Repeated smelt must merge one ingot without changing later dust");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED,
                    "Later lead dust was not processed");
            require(inventory.getItem(2).equals(items.ingot(MetalResource.LEAD)) &&
                            inventory.getItem(3) == null,
                    "Cached templates failed after switching metal");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Finished ingots and fake dust must never be reprocessed as dust");

            // The first ingredient may live in ANY slot, but if its
            // material is absent an alloy cannot possibly match. The cheap
            // prefilter must preserve ordinary dust fallback and catalog
            // priority, without conflating visually similar native items.
            inventory.clear();
            for (int slot = 0; slot < 9; slot++)
                inventory.setItem(slot, ItemStack.of(Material.FEATHER, 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(inventory)),
                    "Unrelated materials activated a Smeltery recipe or changed contents");

            inventory.clear();
            inventory.setItem(1, items.ingot(MetalResource.LEAD));
            inventory.setItem(4, items.dust(MetalResource.TIN));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                    items.ingot(MetalResource.TIN).equals(inventory.getItem(0)) &&
                    items.ingot(MetalResource.LEAD).equals(inventory.getItem(1)) &&
                    inventory.getItem(4) == null,
                    "Missing Lead Dust alloy anchor prevented ordinary Tin smelting");

            // The anchor's *material* is sufficient for a full recipe check,
            // not a slot-order restriction: Lead Dust is deliberately last.
            inventory.clear();
            inventory.setItem(1, items.ingot(MetalResource.LEAD));
            inventory.setItem(4, items.dust(MetalResource.TIN));
            inventory.setItem(8, items.dust(MetalResource.LEAD));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                    items.solder().equals(inventory.getItem(0)) &&
                    inventory.getItem(1) == null && inventory.getItem(4) == null &&
                    inventory.getItem(8) == null,
                    "Material prefilter lost an alloy whose first ingredient was in the last slot");
            logger.info("SLIMEWORKS_NATIVE_SMELTERY_MATERIAL_PREFILTER_PASS");

            // A complete shapeless alloy must take priority over single dusts.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.LEAD), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.LEAD), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.TIN), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED,
                    "Complete Solder recipe must take priority");
            require(inventory.getItem(0).equals(items.solder()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.LEAD)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.LEAD)) &&
                            inventory.getItem(8).equals(items.dust(MetalResource.TIN)),
                    "Solder must consume exactly one of each distinct ingredient");
            require(RebarItem.isRebarItem(inventory.getItem(0),
                            new org.bukkit.NamespacedKey("slimeworks", "solder_ingot")),
                    "Solder must be an authentic native item");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.solder(), 2)),
                    "Second Solder must merge into first output stack");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Finished Solder cannot generate more alloy");

            // Bronze uses the owner's BRICK base, not vanilla Copper Ingot.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.COPPER), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.COPPER), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.TIN), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.bronze()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.COPPER)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.COPPER)) &&
                            inventory.getItem(8).equals(items.dust(MetalResource.TIN)),
                    "Bronze must consume one of each authentic ingredient");
            require(inventory.getItem(0).getType() == Material.BRICK &&
                            RebarItem.isRebarItem(inventory.getItem(0),
                                    new org.bukkit.NamespacedKey("slimeworks", "bronze_ingot")),
                    "Bronze must use the mapped base and authenticated native ID");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.bronze(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Bronze must stack exactly twice without free outputs");

            // Brass uses the mapped GOLD_INGOT base and exact native ingredients.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.COPPER), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.COPPER), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.ZINC), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.brass()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.COPPER)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.COPPER)) &&
                            inventory.getItem(8).equals(items.dust(MetalResource.ZINC)),
                    "Brass must consume exactly one of each ingredient");
            require(inventory.getItem(0).getType() == Material.GOLD_INGOT &&
                            RebarItem.isRebarItem(inventory.getItem(0),
                                    new org.bukkit.NamespacedKey("slimeworks", "brass_ingot")),
                    "Brass must have the mapped material and native ID");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.brass(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Brass must stack twice and stop when inputs are exhausted");

            // Duralumin uses the owner's IRON_INGOT base and native Aluminum.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.ALUMINUM), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.ALUMINUM), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.COPPER), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.duralumin()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.ALUMINUM)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.ALUMINUM)) &&
                            inventory.getItem(8).equals(items.dust(MetalResource.COPPER)),
                    "Duralumin must consume exactly one of each native ingredient");
            require(inventory.getItem(0).getType() == Material.IRON_INGOT &&
                            RebarItem.isRebarItem(inventory.getItem(0),
                                    new org.bukkit.NamespacedKey("slimeworks", "duralumin_ingot")),
                    "Duralumin must have the mapped material and authentic ID");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.duralumin(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Duralumin must stack exactly twice and stop");

            // Competing Brass and Duralumin share Copper Dust. Earlier recipe wins.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.COPPER));
            inventory.setItem(1, items.dust(MetalResource.ZINC));
            inventory.setItem(2, items.ingot(MetalResource.COPPER));
            inventory.setItem(3, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(4, items.ingot(MetalResource.ALUMINUM));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.brass()) &&
                            inventory.getItem(1) == null && inventory.getItem(2) == null &&
                            inventory.getItem(3).equals(items.dust(MetalResource.ALUMINUM)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.ALUMINUM)),
                    "Brass must precede Duralumin without spending Aluminum");

            // Same material/model without native identity cannot satisfy an alloy.
            inventory.clear();
            ItemStack fakeAluminum = ItemStack.of(Material.IRON_INGOT);
            fakeAluminum.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:aluminum_ingot"));
            inventory.setItem(0, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(1, fakeAluminum);
            inventory.setItem(2, items.dust(MetalResource.COPPER));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.ingot(MetalResource.ALUMINUM)) &&
                            inventory.getItem(1).equals(fakeAluminum) &&
                            inventory.getItem(2).equals(items.dust(MetalResource.COPPER)),
                    "Fake Aluminum Ingot must not enable Duralumin; ordinary smelting remains available");

            // Local backpressure must not silently fall back to ordinary dust.
            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.dust(MetalResource.ALUMINUM), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.ALUMINUM), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.COPPER), 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked Duralumin must preserve all source items");

            // Billon uses the owner's IRON_INGOT base and native Silver.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.SILVER), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.SILVER), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.COPPER), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.billon()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.SILVER)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.SILVER)) &&
                            inventory.getItem(8).equals(items.dust(MetalResource.COPPER)),
                    "Billon must consume exactly one of each native ingredient");
            require(inventory.getItem(0).getType() == Material.IRON_INGOT &&
                            RebarItem.isRebarItem(inventory.getItem(0),
                                    new org.bukkit.NamespacedKey("slimeworks", "billon_ingot")),
                    "Billon must have the mapped material and authentic ID");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.billon(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Billon must stack exactly twice and stop");

            // Competing Duralumin and Billon share Copper Dust. Earlier recipe wins.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.COPPER));
            inventory.setItem(1, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(2, items.ingot(MetalResource.ALUMINUM));
            inventory.setItem(3, items.dust(MetalResource.SILVER));
            inventory.setItem(4, items.ingot(MetalResource.SILVER));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.duralumin()) &&
                            inventory.getItem(1) == null && inventory.getItem(2) == null &&
                            inventory.getItem(3).equals(items.dust(MetalResource.SILVER)) &&
                            inventory.getItem(4).equals(items.ingot(MetalResource.SILVER)),
                    "Duralumin must precede Billon without spending Silver");

            // Same material/model without native identity cannot satisfy an alloy.
            inventory.clear();
            ItemStack fakeSilver = ItemStack.of(Material.IRON_INGOT);
            fakeSilver.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:silver_ingot"));
            inventory.setItem(0, items.dust(MetalResource.SILVER));
            inventory.setItem(1, fakeSilver);
            inventory.setItem(2, items.dust(MetalResource.COPPER));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.ingot(MetalResource.SILVER)) &&
                            inventory.getItem(1).equals(fakeSilver) &&
                            inventory.getItem(2).equals(items.dust(MetalResource.COPPER)),
                    "Fake Silver Ingot must not enable Billon; ordinary smelting remains available");

            // Local backpressure must not silently fall back to ordinary dust.
            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.dust(MetalResource.SILVER), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.SILVER), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.COPPER), 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked Billon must preserve all source items");

            // Aluminum Brass upgrades an authentic previously crafted Brass Ingot.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.ALUMINUM), 2));
            inventory.setItem(4, stack(items.brass(), 2));
            inventory.setItem(8, stack(items.ingot(MetalResource.ALUMINUM), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.aluminumBrass()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.ALUMINUM)) &&
                            inventory.getItem(4).equals(items.brass()) &&
                            inventory.getItem(8).equals(items.ingot(MetalResource.ALUMINUM)),
                    "Aluminum Brass must consume exactly one of each native ingredient");
            require(inventory.getItem(0).getType() == Material.GOLD_INGOT &&
                            RebarItem.isRebarItem(inventory.getItem(0),
                                    new org.bukkit.NamespacedKey("slimeworks", "aluminum_brass_ingot")),
                    "Aluminum Brass must have the mapped material and authentic ID");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.aluminumBrass(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Aluminum Brass must stack exactly twice and stop");

            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(1, items.ingot(MetalResource.ALUMINUM));
            inventory.setItem(2, items.dust(MetalResource.COPPER));
            inventory.setItem(3, items.brass());
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.duralumin()) &&
                            inventory.getItem(3).equals(items.brass()),
                    "Duralumin must precede Aluminum Brass without spending Brass");

            inventory.clear();
            ItemStack fakeBrass = ItemStack.of(Material.GOLD_INGOT);
            fakeBrass.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:brass_ingot"));
            inventory.setItem(0, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(1, items.ingot(MetalResource.ALUMINUM));
            inventory.setItem(2, fakeBrass);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0) == null &&
                            inventory.getItem(1).equals(stack(items.ingot(MetalResource.ALUMINUM), 2)) &&
                            inventory.getItem(2).equals(fakeBrass),
                    "Model-only Brass must not enable Aluminum Brass");

            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.dust(MetalResource.ALUMINUM), 2));
            inventory.setItem(4, stack(items.brass(), 2));
            inventory.setItem(8, stack(items.ingot(MetalResource.ALUMINUM), 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked Aluminum Brass must preserve all source items");

            // Aluminum Bronze upgrades an authentic previously crafted Bronze Ingot.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.ALUMINUM), 2));
            inventory.setItem(4, stack(items.bronze(), 2));
            inventory.setItem(8, stack(items.ingot(MetalResource.ALUMINUM), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.aluminumBronze()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.ALUMINUM)) &&
                            inventory.getItem(4).equals(items.bronze()) &&
                            inventory.getItem(8).equals(items.ingot(MetalResource.ALUMINUM)),
                    "Aluminum Bronze must consume exactly one of each native ingredient");
            require(inventory.getItem(0).getType() == Material.GOLD_INGOT &&
                            RebarItem.isRebarItem(inventory.getItem(0),
                                    new org.bukkit.NamespacedKey("slimeworks", "aluminum_bronze_ingot")),
                    "Aluminum Bronze must have the mapped material and authentic ID");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.aluminumBronze(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Aluminum Bronze must stack exactly twice and stop");

            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(1, items.ingot(MetalResource.ALUMINUM));
            inventory.setItem(2, items.dust(MetalResource.COPPER));
            inventory.setItem(3, items.bronze());
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.duralumin()) &&
                            inventory.getItem(3).equals(items.bronze()),
                    "Duralumin must precede Aluminum Bronze without spending Bronze");

            inventory.clear();
            ItemStack fakeBronzeForAluminum = ItemStack.of(Material.BRICK);
            fakeBronzeForAluminum.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:bronze_ingot"));
            inventory.setItem(0, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(1, items.ingot(MetalResource.ALUMINUM));
            inventory.setItem(2, fakeBronzeForAluminum);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0) == null &&
                            inventory.getItem(1).equals(stack(items.ingot(MetalResource.ALUMINUM), 2)) &&
                            inventory.getItem(2).equals(fakeBronzeForAluminum),
                    "Model-only Bronze must not enable Aluminum Bronze");

            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.dust(MetalResource.ALUMINUM), 2));
            inventory.setItem(4, stack(items.bronze(), 2));
            inventory.setItem(8, stack(items.ingot(MetalResource.ALUMINUM), 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked Aluminum Bronze must preserve all source items");

            // Both advanced alloys compete for the same Aluminum inputs.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.ALUMINUM));
            inventory.setItem(1, items.ingot(MetalResource.ALUMINUM));
            inventory.setItem(2, items.brass());
            inventory.setItem(3, items.bronze());
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.aluminumBrass()) &&
                            inventory.getItem(3).equals(items.bronze()),
                    "Aluminum Brass must precede Aluminum Bronze without spending Bronze");

            // Four distinct native ingredients, including a previously made Bronze.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.SILVER), 2));
            inventory.setItem(3, stack(items.dust(MetalResource.GOLD), 2));
            inventory.setItem(5, stack(items.dust(MetalResource.COPPER), 2));
            inventory.setItem(8, stack(items.bronze(), 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.corinthianBronze()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.SILVER)) &&
                            inventory.getItem(3).equals(items.dust(MetalResource.GOLD)) &&
                            inventory.getItem(5).equals(items.dust(MetalResource.COPPER)) &&
                            inventory.getItem(8).equals(items.bronze()),
                    "Corinthian Bronze must consume exactly one of each of four ingredients");
            require(inventory.getItem(0).getType() == Material.GOLD_INGOT &&
                            RebarItem.isRebarItem(inventory.getItem(0),
                                    new org.bukkit.NamespacedKey("slimeworks", "corinthian_bronze_ingot")),
                    "Corinthian Bronze must have mapped material and native identity");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.corinthianBronze(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Corinthian Bronze must stack exactly twice and stop");

            // Billon shares both Silver and Copper Dust with Corinthian Bronze.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.SILVER));
            inventory.setItem(1, items.dust(MetalResource.COPPER));
            inventory.setItem(2, items.ingot(MetalResource.SILVER));
            inventory.setItem(3, items.dust(MetalResource.GOLD));
            inventory.setItem(4, items.bronze());
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.billon()) &&
                            inventory.getItem(3).equals(items.dust(MetalResource.GOLD)) &&
                            inventory.getItem(4).equals(items.bronze()),
                    "Billon must retain precedence without spending Gold Dust or Bronze");

            inventory.clear();
            ItemStack fakeCorinthianBronzeInput = ItemStack.of(Material.BRICK);
            fakeCorinthianBronzeInput.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:bronze_ingot"));
            inventory.setItem(0, items.dust(MetalResource.SILVER));
            inventory.setItem(1, items.dust(MetalResource.GOLD));
            inventory.setItem(2, items.dust(MetalResource.COPPER));
            inventory.setItem(3, fakeCorinthianBronzeInput);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.ingot(MetalResource.SILVER)) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.GOLD)) &&
                            inventory.getItem(2).equals(items.dust(MetalResource.COPPER)) &&
                            inventory.getItem(3).equals(fakeCorinthianBronzeInput),
                    "Model-only Bronze must not enable Corinthian Bronze; ordinary smelting remains available");

            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.dust(MetalResource.SILVER), 2));
            inventory.setItem(3, stack(items.dust(MetalResource.GOLD), 2));
            inventory.setItem(5, stack(items.dust(MetalResource.COPPER), 2));
            inventory.setItem(8, stack(items.bronze(), 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked Corinthian Bronze must preserve every source ingredient");

            // Competing Bronze and Brass share Copper inputs; leave Zinc alone.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.COPPER));
            inventory.setItem(1, items.ingot(MetalResource.COPPER));
            inventory.setItem(2, items.dust(MetalResource.TIN));
            inventory.setItem(3, items.dust(MetalResource.ZINC));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.bronze()) &&
                            inventory.getItem(3).equals(items.dust(MetalResource.ZINC)),
                    "Bronze must precede Brass without consuming Zinc");

            // Model-only Zinc Dust must not satisfy Brass.
            inventory.clear();
            ItemStack authenticZinc = items.dust(MetalResource.ZINC);
            ItemStack fakeZinc = ItemStack.of(authenticZinc.getType());
            fakeZinc.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:zinc_dust"));
            inventory.setItem(0, items.dust(MetalResource.COPPER));
            inventory.setItem(1, items.ingot(MetalResource.COPPER));
            inventory.setItem(2, fakeZinc);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0) == null &&
                            inventory.getItem(1).equals(stack(items.ingot(MetalResource.COPPER), 2)) &&
                            inventory.getItem(2).equals(fakeZinc),
                    "Model-only Zinc must not enable Brass; ordinary smelting remains available");

            // Both alloys share Tin Dust. Solder wins; Bronze must not spend
            // the already-consumed Tin or process instead when Solder is blocked.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.COPPER));
            inventory.setItem(1, items.ingot(MetalResource.COPPER));
            inventory.setItem(2, items.dust(MetalResource.LEAD));
            inventory.setItem(3, items.ingot(MetalResource.LEAD));
            inventory.setItem(4, items.dust(MetalResource.TIN));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.dust(MetalResource.COPPER)) &&
                            inventory.getItem(1).equals(items.ingot(MetalResource.COPPER)) &&
                            inventory.getItem(2).equals(items.solder()) &&
                            inventory.getItem(3) == null && inventory.getItem(4) == null,
                    "Solder must win the shared Tin Dust without spending Bronze inputs");
            inventory.setItem(4, items.dust(MetalResource.TIN));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.bronze()) &&
                            inventory.getItem(1) == null && inventory.getItem(4) == null,
                    "Bronze must become available after replenishing Tin");

            inventory.clear();
            ItemStack fakeCopper = ItemStack.of(Material.BRICK);
            fakeCopper.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:copper_ingot"));
            inventory.setItem(0, items.dust(MetalResource.COPPER));
            inventory.setItem(1, fakeCopper);
            inventory.setItem(2, items.dust(MetalResource.TIN));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.ingot(MetalResource.COPPER)) &&
                            inventory.getItem(1).equals(fakeCopper) &&
                            inventory.getItem(2).equals(items.dust(MetalResource.TIN)),
                    "Model-only Copper Ingot must not enable Bronze");

            // Missing or overlapping requirements cannot consume partial inputs.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.LEAD));
            before = snapshot(inventory);
            var duplicate = new SingleInputMachine.Requirement(items.dust(MetalResource.LEAD)::isSimilar, 1);
            require(SingleInputMachine.processIngredients(dispenserBlock,
                            java.util.List.of(duplicate, duplicate), items.solder(), null, logger)
                            == SingleInputMachine.Status.INPUT_MISSING &&
                            Arrays.equals(before, snapshot(inventory)),
                    "A single stack must not satisfy two requirements twice");
            ItemStack fakeIngot = ItemStack.of(Material.IRON_INGOT);
            fakeIngot.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:lead_ingot"));
            inventory.setItem(1, items.dust(MetalResource.TIN));
            inventory.setItem(2, fakeIngot);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.ingot(MetalResource.LEAD)) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.TIN)) &&
                            inventory.getItem(2).equals(fakeIngot),
                    "Fake Lead Ingot must not enable alloy; ordinary dust recipe remains available");

            // Complete alloy with no output slot must not fall back to a dust recipe.
            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.dust(MetalResource.LEAD), 2));
            inventory.setItem(4, stack(items.ingot(MetalResource.LEAD), 2));
            inventory.setItem(8, stack(items.dust(MetalResource.TIN), 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked complete alloy must preserve all ingredients");

            // Steel requires native Iron Dust and Carbon plus a plain vanilla Iron Ingot.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.IRON), 2));
            inventory.setItem(4, stack(items.carbon(), 2));
            inventory.setItem(8, ItemStack.of(Material.IRON_INGOT, 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.steel()) &&
                            inventory.getItem(1).equals(items.dust(MetalResource.IRON)) &&
                            inventory.getItem(4).equals(items.carbon()) &&
                            inventory.getItem(8).equals(ItemStack.of(Material.IRON_INGOT)),
                    "Steel must consume precisely one of each required ingredient");
            require(RebarItem.isRebarItem(inventory.getItem(0),
                            new org.bukkit.NamespacedKey("slimeworks", "steel_ingot")) &&
                            inventory.getItem(0).getType() == Material.IRON_INGOT,
                    "Steel must have authentic native identity and mapped material");
            // A locally retained Steel output is also a real ingredient for
            // Damascus. Collect it before crafting more plain Steel.
            inventory.setItem(0, null);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.steel()) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Collecting Steel must allow another plain Steel craft without duplicates");
            // Explicitly cover automatic promotion when a result stays in the dispenser.
            inventory.clear();
            inventory.setItem(1, stack(items.dust(MetalResource.IRON), 2));
            inventory.setItem(4, stack(items.carbon(), 2));
            inventory.setItem(8, ItemStack.of(Material.IRON_INGOT, 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.steel()), "First Steel failed");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.damascusSteel()) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Retained Steel plus remaining ingredients must produce Damascus");

            // A fake Carbon must not enable Steel; the ordinary Iron Dust recipe remains available.
            inventory.clear();
            ItemStack fakeCarbon = ItemStack.of(Material.PLAYER_HEAD);
            fakeCarbon.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:carbon"));
            inventory.setItem(0, items.dust(MetalResource.IRON));
            inventory.setItem(1, fakeCarbon);
            inventory.setItem(2, ItemStack.of(Material.IRON_INGOT));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0) == null && inventory.getItem(1).equals(fakeCarbon) &&
                            inventory.getItem(2).equals(ItemStack.of(Material.IRON_INGOT, 2)),
                    "Counterfeit Carbon must not enable Steel");

            // Another native ingot sharing the vanilla base is not plain Iron Ingot.
            inventory.clear();
            inventory.setItem(0, items.dust(MetalResource.IRON));
            inventory.setItem(1, items.carbon());
            inventory.setItem(2, items.billon());
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(ItemStack.of(Material.IRON_INGOT)) &&
                            inventory.getItem(1).equals(items.carbon()) &&
                            inventory.getItem(2).equals(items.billon()),
                    "Native Billon cannot substitute for vanilla Iron in the Steel recipe");

            // A full local destination must block a complete Steel recipe without falling back.
            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.dust(MetalResource.IRON), 2));
            inventory.setItem(4, stack(items.carbon(), 2));
            inventory.setItem(8, ItemStack.of(Material.IRON_INGOT, 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked Steel must leave the inventory unchanged");

            // Damascus is a strict superset of Steel. It must take priority,
            // preserve exact quantities and not accidentally manufacture more Steel.
            inventory.clear();
            inventory.setItem(1, stack(items.steel(), 2));
            inventory.setItem(3, stack(items.dust(MetalResource.IRON), 2));
            inventory.setItem(5, stack(items.carbon(), 2));
            inventory.setItem(8, ItemStack.of(Material.IRON_INGOT, 2));
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.damascusSteel()) &&
                            inventory.getItem(1).equals(items.steel()) &&
                            inventory.getItem(3).equals(items.dust(MetalResource.IRON)) &&
                            inventory.getItem(5).equals(items.carbon()) &&
                            inventory.getItem(8).equals(ItemStack.of(Material.IRON_INGOT)),
                    "Damascus Steel must win over basic Steel and spend exactly one of four inputs");
            require(RebarItem.isRebarItem(inventory.getItem(0),
                            new org.bukkit.NamespacedKey("slimeworks", "damascus_steel_ingot")) &&
                            inventory.getItem(0).getType() == Material.IRON_INGOT,
                    "Damascus Steel must have mapped native identity");
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(stack(items.damascusSteel(), 2)) &&
                            smeltery.smelt(fence) == SingleInputMachine.Status.INPUT_MISSING,
                    "Repeated Damascus processing must produce exactly two and stop");

            inventory.clear();
            ItemStack fakeSteel = ItemStack.of(Material.IRON_INGOT);
            fakeSteel.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:steel_ingot"));
            inventory.setItem(1, items.dust(MetalResource.IRON));
            inventory.setItem(3, items.carbon());
            inventory.setItem(5, ItemStack.of(Material.IRON_INGOT));
            inventory.setItem(8, fakeSteel);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                            inventory.getItem(0).equals(items.steel()) &&
                            inventory.getItem(8).equals(fakeSteel),
                    "Model-only Steel must not enable Damascus; basic Steel remains available");

            // A full local destination must not fall back to stacking basic Steel.
            inventory.clear();
            for (int i = 0; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
            inventory.setItem(1, stack(items.steel(), 2));
            inventory.setItem(3, stack(items.dust(MetalResource.IRON), 2));
            inventory.setItem(5, stack(items.carbon(), 2));
            inventory.setItem(8, ItemStack.of(Material.IRON_INGOT, 2));
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inventory)),
                    "Blocked Damascus must not consume ingredients or fall back to Steel");

            // Native output route into a marked adjacent Output Chest.
            Block chest = dispenserBlock.getRelative(BlockFace.NORTH);
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                require(chests.markPlacedBlock(chest, items.outputChest()),
                        "Smeltery Output Chest marker could not be staged");
                inventory.clear();
                inventory.setItem(0, items.dust(MetalResource.LEAD));
                require(new SmelteryListener(items, chests, logger).smelt(fence)
                                == SingleInputMachine.Status.CRAFTED,
                        "Smeltery did not route Lead Ingot into native Output Chest");
                require(inventory.isEmpty() && output.getItem(0) != null &&
                                output.getItem(0).isSimilar(items.ingot(MetalResource.LEAD)),
                        "Incorrect native Lead Ingot Output Chest routing");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.LEAD));
                inventory.setItem(4, items.dust(MetalResource.TIN));
                inventory.setItem(7, items.ingot(MetalResource.LEAD));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                ItemStack[] outputBefore = snapshot(output);
                SmelteryListener routed = new SmelteryListener(items, chests, logger);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Full external Output Chest must preserve complete alloy ingredients");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.solder()),
                        "Alloy must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.COPPER));
                inventory.setItem(4, items.dust(MetalResource.TIN));
                inventory.setItem(7, items.ingot(MetalResource.COPPER));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Bronze must preserve every ingredient and destination slot");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.bronze()),
                        "Bronze must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.COPPER));
                inventory.setItem(4, items.dust(MetalResource.ZINC));
                inventory.setItem(7, items.ingot(MetalResource.COPPER));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Brass must preserve both inventories");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.brass()),
                        "Brass must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.ALUMINUM));
                inventory.setItem(4, items.dust(MetalResource.COPPER));
                inventory.setItem(7, items.ingot(MetalResource.ALUMINUM));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Duralumin must preserve both inventories");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.duralumin()),
                        "Duralumin must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.SILVER));
                inventory.setItem(4, items.dust(MetalResource.COPPER));
                inventory.setItem(7, items.ingot(MetalResource.SILVER));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Billon must preserve both inventories");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.billon()),
                        "Billon must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.ALUMINUM));
                inventory.setItem(4, items.brass());
                inventory.setItem(7, items.ingot(MetalResource.ALUMINUM));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Aluminum Brass must preserve both inventories");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.aluminumBrass()),
                        "Aluminum Brass must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.ALUMINUM));
                inventory.setItem(4, items.bronze());
                inventory.setItem(7, items.ingot(MetalResource.ALUMINUM));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Aluminum Bronze must preserve both inventories");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.aluminumBronze()),
                        "Aluminum Bronze must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(1, items.dust(MetalResource.SILVER));
                inventory.setItem(3, items.dust(MetalResource.GOLD));
                inventory.setItem(5, items.dust(MetalResource.COPPER));
                inventory.setItem(8, items.bronze());
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Corinthian Bronze must preserve both inventories");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.corinthianBronze()),
                        "Corinthian Bronze must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(2, items.dust(MetalResource.IRON));
                inventory.setItem(4, items.carbon());
                inventory.setItem(7, ItemStack.of(Material.IRON_INGOT));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Steel must preserve both inventories");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.steel()),
                        "Steel must route exactly once to external Output Chest");
                output.clear();
                inventory.setItem(1, items.steel());
                inventory.setItem(3, items.dust(MetalResource.IRON));
                inventory.setItem(5, items.carbon());
                inventory.setItem(8, ItemStack.of(Material.IRON_INGOT));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                // A compatible basic Steel stack is available, but Damascus is blocked.
                output.setItem(0, items.steel());
                before = snapshot(inventory);
                outputBefore = snapshot(output);
                require(routed.smelt(fence) == SingleInputMachine.Status.OUTPUT_BLOCKED &&
                                Arrays.equals(before, snapshot(inventory)) &&
                                Arrays.equals(outputBefore, snapshot(output)),
                        "Blocked Damascus must preserve both inventories even if Steel could fit");
                output.clear();
                require(routed.smelt(fence) == SingleInputMachine.Status.CRAFTED &&
                                inventory.isEmpty() && output.getItem(0).equals(items.damascusSteel()),
                        "Damascus Steel must route exactly once to the marked Output Chest");
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
            fire.setType(Material.AIR, false);
            before = snapshot(inventory);
            require(smeltery.smelt(fence) == SingleInputMachine.Status.INVALID_INVENTORY,
                    "Smeltery without fire must be inactive");
            require(Arrays.equals(before, snapshot(inventory)),
                    "Smeltery without fire must not mutate source inventory");
        } finally {
            inventory.clear();
            fence.setType(Material.AIR, false);
            dispenserBlock.setType(Material.AIR, false);
            east.setType(Material.AIR, false);
            west.setType(Material.AIR, false);
            fire.setType(Material.AIR, false);
            netherrack.setType(Material.AIR, false);
        }
    }

    private static ItemStack stack(ItemStack item, int amount) {
        ItemStack copy = item.clone();
        copy.setAmount(amount);
        return copy;
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        ItemStack[] stacks = inventory.getContents();
        for (int i = 0; i < stacks.length; i++) {
            if (stacks[i] != null) stacks[i] = stacks[i].clone();
        }
        return stacks;
    }

    private static void require(boolean expected, String message) {
        if (!expected) throw new AssertionError(message);
    }
}
