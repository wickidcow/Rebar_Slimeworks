package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.CoreComponentRecipes;
import com.wickidcow.slimeworks.EnergyHardwareRecipes;
import com.wickidcow.slimeworks.EnergyHardwarePlacementGuard;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes;
import com.wickidcow.slimeworks.MetalResource;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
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
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import java.lang.reflect.Proxy;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

final class CoreComponentNativeChecks {
    private CoreComponentNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var recipes = new ArrayList<>(CoreComponentRecipes.electrical(items));
        recipes.addAll(CoreComponentRecipes.utility(items));
        recipes.addAll(EnergyHardwareRecipes.catalog(items));
        recipes.addAll(com.wickidcow.slimeworks.TextileRecipes.catalog(items));
        recipes.addAll(com.wickidcow.slimeworks.MedicalRecipes.catalog(items));
        check(recipes.size() == 22, "Expected fourteen component recipes and eight passive power recipes");
        Map<String, TechnicalCraftingRecipes.Recipe> byId = new HashMap<>();
        for (var recipe : recipes) check(byId.put(recipe.id(), recipe) == null, "Duplicate component recipe");

        // Independently specify observed 3x3 positions and yields. Do not derive
        // expected values from the production catalog.
        ItemStack lead = items.ingot(MetalResource.LEAD), steel = items.steel();
        ItemStack copper = items.ingot(MetalResource.COPPER), zinc = items.ingot(MetalResource.ZINC);
        ItemStack sulfate = items.sulfate(), wire = items.copperWire();
        assertRecipe(byId, "output_chest", items.outputChest(),
                lead, ItemStack.of(Material.HOPPER), lead, lead, ItemStack.of(Material.CHEST), lead,
                null, lead, null);
        assertRecipe(byId, "chain", amount(items.chain(), 8),
                null, null, steel, null, steel, null, steel, null, null);
        assertRecipe(byId, "battery", items.battery(),
                null, ItemStack.of(Material.REDSTONE), null, zinc, sulfate, copper, zinc, sulfate, copper);
        assertRecipe(byId, "copper_wire", amount(wire, 8),
                null, null, null, copper, copper, copper, null, null, null);
        assertRecipe(byId, "electro_magnet", items.electromagnet(),
                items.nickel(), items.magnet(), items.cobalt(), null, items.battery(), null, null, null, null);
        assertRecipe(byId, "electric_motor", items.electricMotor(),
                wire, wire, wire, null, items.electromagnet(), null, wire, wire, wire);
        assertRecipe(byId, "heating_coil", items.heatingCoil(),
                wire, wire, wire, wire, items.electricMotor(), wire, wire, wire, wire);
        ItemStack ice = ItemStack.of(Material.ICE), aluminum = items.ingot(MetalResource.ALUMINUM);
        assertRecipe(byId, "cooling_unit", items.coolingUnit(),
                ice, ice, ice, aluminum, items.electricMotor(), aluminum, ice, ice, ice);
        var wool = ItemStack.of(Material.WHITE_WOOL);
        var cloth = items.cloth();
        var dust = items.dust(MetalResource.ALUMINUM);
        var slime = ItemStack.of(Material.SLIME_BALL);
        var paper = ItemStack.of(Material.PAPER);
        assertRecipe(byId, "cloth", amount(cloth, 8),
                wool, null, null, null, null, null, null, null, null);
        assertRecipe(byId, "reinforced_cloth", amount(items.reinforcedCloth(), 2),
                null, cloth, null, cloth, lead, cloth, null, cloth, null);
        assertRecipe(byId, "duct_tape", amount(items.ductTape(), 2),
                dust, dust, dust, slime, wool, slime, paper, paper, paper);
        var rag = items.rag();
        var string = ItemStack.of(Material.STRING);
        var iron = ItemStack.of(Material.IRON_INGOT);
        var stick = ItemStack.of(Material.STICK);
        assertRecipe(byId, "rag", amount(rag, 2),
                cloth, cloth, cloth, string, null, string, cloth, cloth, cloth);
        assertRecipe(byId, "bandage", amount(items.bandage(), 4),
                rag, string, rag, null, null, null, null, null, null);
        assertRecipe(byId, "splint", amount(items.splint(), 4),
                null, iron, null, stick, stick, stick, null, iron, null);


        // Independent classic recipe fixtures, including the entire upgrade
        // ladder and its native, strictly model-independent ingredient identity.
        var silver = items.ingot(MetalResource.SILVER);
        var damascus = items.damascusSteel();
        var carbon = items.carbon();
        var rsBlock = ItemStack.of(Material.REDSTONE_BLOCK);
        var redstone = ItemStack.of(Material.REDSTONE);
        var rsAlloy = items.redstoneAlloy();
        var duralumin = items.duralumin();
        var billon = items.billon();
        var alloy = items.reinforcedAlloy();
        var carbonado = items.carbonado();
        assertRecipe(byId, "energy_regulator", items.energyRegulator(),
                silver, damascus, silver, damascus, items.electricMotor(), damascus, silver, damascus, silver);
        assertRecipe(byId, "energy_connector", amount(items.energyConnector(), 8),
                carbon, wire, carbon, wire, rsBlock, wire, carbon, wire, carbon);
        assertRecipe(byId, "small_capacitor", items.smallCapacitor(),
                duralumin, sulfate, duralumin, rsAlloy, items.energyConnector(), rsAlloy,
                duralumin, redstone, duralumin);
        assertRecipe(byId, "medium_capacitor", items.mediumCapacitor(),
                billon, rsAlloy, billon, redstone, items.smallCapacitor(), redstone,
                billon, rsAlloy, billon);
        assertRecipe(byId, "big_capacitor", items.bigCapacitor(),
                steel, rsAlloy, steel, redstone, items.mediumCapacitor(), redstone,
                steel, rsAlloy, steel);
        assertRecipe(byId, "large_capacitor", items.largeCapacitor(),
                alloy, rsAlloy, alloy, redstone, items.bigCapacitor(), redstone,
                alloy, rsAlloy, alloy);
        assertRecipe(byId, "carbonado_edged_capacitor", items.carbonadoEdgedCapacitor(),
                carbonado, rsAlloy, carbonado, redstone, items.largeCapacitor(), redstone,
                carbonado, rsAlloy, carbonado);
        assertRecipe(byId, "energized_capacitor", items.energizedCapacitor(),
                carbonado, rsAlloy, carbonado, ItemStack.of(Material.NETHER_STAR),
                items.carbonadoEdgedCapacitor(), ItemStack.of(Material.NETHER_STAR),
                carbonado, rsAlloy, carbonado);
        for (var entry : EnergyHardwareRecipes.catalog(items))
            check(EnergyHardwarePlacementGuard.isDormantHardware(entry.output()),
                    "Native energy hardware must refuse ordinary head placement: " + entry.id());
        var lookalike = ItemStack.of(Material.PLAYER_HEAD);
        lookalike.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:energy_connector"));
        check(!EnergyHardwarePlacementGuard.isDormantHardware(lookalike) &&
                !EnergyHardwarePlacementGuard.isDormantHardware(ItemStack.of(Material.STONE)),
                "Model-only and ordinary blocks must preserve vanilla placement");

        Block table = world.getBlockAt(54, world.getMinHeight() + 55, 54);
        Block dispenser = table.getRelative(BlockFace.DOWN);
        Block chest = dispenser.getRelative(BlockFace.NORTH);
        table.setType(Material.CRAFTING_TABLE, false);
        dispenser.setType(Material.DISPENSER, false);
        Inventory inv = ((Dispenser) dispenser.getState()).getInventory();
        var local = new EnhancedCraftingListener(items, logger);
        var chests = new OutputChestSupport(addon, items);
        ItemStack craftedChest = null;
        try {
            verifyDormantPlacement(items, table, dispenser);
            for (var recipe : recipes) {
                ItemStack expected = recipe.output();
                inv.setContents(recipe.inputs());
                check(local.craft(table) == Outcome.CRAFTED && inv.getItem(0).equals(expected),
                        "Local recipe failed: " + recipe.id());
                for (int i = 1; i < 9; i++) check(inv.getItem(i) == null, "Incorrect input debit");
                check(local.craft(table) == Outcome.PATTERN_MISMATCH, "Local output duplicated");
                if (recipe.id().equals("craft_output_chest")) craftedChest = inv.getItem(0).clone();

                // Forge one native ingredient using only its material/model.
                var grid = recipe.grid();
                int nativeSlot = -1;
                for (int i = 0; i < 9; i++)
                    if (grid[i] != null && grid[i].id().startsWith("slimeworks:")) { nativeSlot = i; break; }
                boolean nativeInput = nativeSlot >= 0;
                if (!nativeInput) {
                    for (int i = 0; i < 9; i++) if (grid[i] != null) { nativeSlot = i; break; }
                }
                check(nativeSlot >= 0, "Missing input fixture");
                inv.setContents(recipe.inputs());
                var fake = ItemStack.of(grid[nativeSlot].stack().getType());
                if (nativeInput) fake.setData(DataComponentTypes.ITEM_MODEL, Key.key(grid[nativeSlot].id()));
                else fake.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Modified vanilla ingredient")));
                inv.setItem(nativeSlot, fake);
                var before = snapshot(inv);
                check(local.craft(table) == Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Counterfeit input accepted: " + recipe.id());

                // Remove one required ingredient; every other position remains authentic.
                inv.setContents(recipe.inputs());
                inv.setItem(nativeSlot, null);
                before = snapshot(inv);
                check(local.craft(table) == Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Incomplete recipe accepted");

                // Test the exact location of empty cells or distinct ingredients.
                inv.setContents(recipe.inputs());
                int different = -1;
                ItemStack anchor = inv.getItem(nativeSlot);
                for (int i = 0; i < 9; i++)
                    if (!java.util.Objects.equals(anchor, inv.getItem(i))) { different = i; break; }
                check(different >= 0, "Missing shape fixture");
                ItemStack moved = inv.getItem(different);
                inv.setItem(different, anchor.clone());
                inv.setItem(nativeSlot, moved == null ? null : moved.clone());
                before = snapshot(inv);
                check(local.craft(table) == Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Incorrect shape accepted: " + recipe.id());

                inv.setContents(doubled(recipe.inputs()));
                int empty = -1;
                for (int i = 0; i < 9; i++) if (grid[i] == null) { empty = i; break; }
                if (empty >= 0) inv.setItem(empty, amount(expected, expected.getMaxStackSize()));
                before = snapshot(inv);
                check(local.craft(table) == Outcome.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(inv)), "Blocked local result debited inputs");
                if (empty >= 0) {
                    inv.setContents(doubled(recipe.inputs()));
                    check(local.craft(table) == Outcome.CRAFTED &&
                            inv.getItem(empty).equals(expected), "First local repeated recipe failed");
                    check(local.craft(table) == Outcome.CRAFTED &&
                            inv.getItem(empty).equals(amount(expected, 2 * expected.getAmount())),
                            "Repeated local output did not stack");
                }
            }

            check(craftedChest != null, "No survival-crafted Output Chest");
            chest.setType(Material.CHEST, false);
            check(chests.markPlacedBlock(chest, craftedChest), "Crafted Output Chest cannot become native tile");
            check(chests.isNativeChest(chest.getState()), "Crafted chest marker missing");
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                var routed = new EnhancedCraftingListener(items, logger, chests);
                for (var recipe : recipes) {
                    inv.setContents(doubled(recipe.inputs()));
                    for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                    var before = snapshot(inv);
                    var destBefore = snapshot(output);
                    check(routed.craft(table) == Outcome.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inv)) && Arrays.equals(destBefore, snapshot(output)),
                            "Blocked external craft mutated inventory");
                    output.clear();
                    check(routed.craft(table) == Outcome.CRAFTED &&
                            Arrays.equals(recipe.inputs(), snapshot(inv)) &&
                            output.getItem(0).equals(recipe.output()), "First routed recipe failed");
                    check(routed.craft(table) == Outcome.CRAFTED && inv.isEmpty() &&
                            output.getItem(0).equals(amount(recipe.output(), recipe.output().getAmount() * 2)),
                            "Second routed recipe failed");
                    check(routed.craft(table) == Outcome.PATTERN_MISMATCH, "Routed output duplicated");
                }

                ItemStack woven = craftOnce(byId.get("craft_cloth"), inv, output, table, routed);
                check(woven.getAmount() == 8 && woven.isSimilar(items.cloth()), "Incorrect Cloth yield");
                var reinforcement = byId.get("craft_reinforced_cloth").inputs();
                for (int cell : new int[]{1,3,5,7}) reinforcement[cell] = amount(woven, 1);
                craftGrid(reinforcement, inv, output, table, routed, amount(items.reinforcedCloth(), 2));

                ItemStack medicalCloth = craftOnce(byId.get("craft_cloth"), inv, output, table, routed);
                var ragGrid = byId.get("craft_rag").inputs();
                for (int cell : new int[]{0,1,2,6,7,8}) ragGrid[cell] = amount(medicalCloth, 1);
                ItemStack craftedRags = craftGrid(ragGrid, inv, output, table, routed, amount(items.rag(), 2));
                var bandageGrid = byId.get("craft_bandage").inputs();
                bandageGrid[0] = amount(craftedRags, 1);
                bandageGrid[2] = amount(craftedRags, 1);
                craftGrid(bandageGrid, inv, output, table, routed, amount(items.bandage(), 4));

                // Follow the actual intermediate outputs, not freshly generated
                // templates, through the electrical dependency chain.
                ItemStack battery = craftOnce(byId.get("craft_battery"), inv, output, table, routed);
                ItemStack[] magnetGrid = byId.get("craft_electro_magnet").inputs();
                magnetGrid[4] = battery;
                ItemStack electromagnet = craftGrid(magnetGrid, inv, output, table, routed, items.electromagnet());
                ItemStack wires = craftOnce(byId.get("craft_copper_wire"), inv, output, table, routed);
                check(wires.getAmount() == 8, "Wrong wire yield");
                ItemStack[] motorGrid = byId.get("craft_electric_motor").inputs();
                motorGrid[4] = electromagnet;
                for (int cell : new int[]{0,1,2,6,7,8}) motorGrid[cell] = amount(wires, 1);
                ItemStack motor = craftGrid(motorGrid, inv, output, table, routed, items.electricMotor());
                ItemStack moreWires = craftOnce(byId.get("craft_copper_wire"), inv, output, table, routed);
                ItemStack[] coilGrid = byId.get("craft_heating_coil").inputs();
                for (int i = 0; i < 9; i++) coilGrid[i] = i == 4 ? motor : amount(moreWires, 1);
                craftGrid(coilGrid, inv, output, table, routed, items.heatingCoil());

                // The cooling branch requires a second real motor, not a
                // duplicate of the one already spent on the heating coil.
                ItemStack nextBattery = craftOnce(byId.get("craft_battery"), inv, output, table, routed);
                ItemStack[] nextMagnetGrid = byId.get("craft_electro_magnet").inputs();
                nextMagnetGrid[4] = nextBattery;
                ItemStack nextMagnet = craftGrid(nextMagnetGrid, inv, output, table, routed, items.electromagnet());
                ItemStack nextWires = craftOnce(byId.get("craft_copper_wire"), inv, output, table, routed);
                ItemStack[] nextMotorGrid = byId.get("craft_electric_motor").inputs();
                nextMotorGrid[4] = nextMagnet;
                for (int cell : new int[]{0,1,2,6,7,8}) nextMotorGrid[cell] = amount(nextWires, 1);
                ItemStack nextMotor = craftGrid(nextMotorGrid, inv, output, table, routed, items.electricMotor());
                ItemStack[] coolingGrid = byId.get("craft_cooling_unit").inputs();
                coolingGrid[4] = nextMotor;
                // Packed and blue ice are not interchangeable with ordinary Ice.
                for (Material wrongIce : List.of(Material.PACKED_ICE, Material.BLUE_ICE)) {
                    inv.setContents(coolingGrid);
                    inv.setItem(0, ItemStack.of(wrongIce));
                    output.clear();
                    var wrongBefore = snapshot(inv);
                    check(routed.craft(table) == Outcome.PATTERN_MISMATCH &&
                            Arrays.equals(wrongBefore, snapshot(inv)) && output.isEmpty(),
                            "Wrong cooling ingredient consumed");
                }
                craftGrid(coolingGrid, inv, output, table, routed, items.coolingUnit());
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            inv.clear();
            dispenser.setType(Material.AIR, false);
            table.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_CORE_COMPONENTS_PASS (22 exact grids, passive energy hardware, textile/medical progression and routed capacity)");
    }

    // Direct synthetic callbacks exercise the production guard, not an actual
    // connected player's placement or Paper's post-cancellation rollback.
    private static void verifyDormantPlacement(SlimeworksItems items, Block target, Block support) {
        var guard = new EnergyHardwarePlacementGuard();
        var notifications = new java.util.concurrent.atomic.AtomicInteger();
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (self, method, args) -> {
                    if (method.getName().equals("sendMessage")) {
                        notifications.incrementAndGet();
                        return null;
                    }
                    throw new AssertionError("Unexpected hardware placement player call: " + method.getName());
                });
        var original = target.getState();
        var originalData = target.getBlockData().getAsString();
        for (var recipe : EnergyHardwareRecipes.catalog(items)) {
            for (var hand : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
                var stack = recipe.output();
                var before = stack.clone();
                int sent = notifications.get();
                var event = new BlockPlaceEvent(target, original, support, stack, player, true, hand);
                guard.onPlace(event);
                check(event.isCancelled() && notifications.get() == sent + 1 &&
                        before.equals(stack) && before.equals(event.getItemInHand()),
                        "Dormant energy placement was not safely denied: " + recipe.id() + " " + hand);
            }
        }
        var modelOnly = ItemStack.of(Material.PLAYER_HEAD);
        modelOnly.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:energy_connector"));
        for (var ordinary : List.of(ItemStack.of(Material.STONE), ItemStack.of(Material.PLAYER_HEAD), modelOnly)) {
            var before = ordinary.clone();
            int sent = notifications.get();
            var event = new BlockPlaceEvent(target, original, support, ordinary, player, true, EquipmentSlot.HAND);
            guard.onPlace(event);
            check(!event.isCancelled() && sent == notifications.get() && before.equals(ordinary),
                    "Energy placement guard changed ordinary or model-only item");
        }
        check(originalData.equals(target.getBlockData().getAsString()),
                "Synthetic placement guard modified the physical fixture block");
    }

    private static ItemStack craftOnce(TechnicalCraftingRecipes.Recipe recipe, Inventory inv, Inventory output,
                                        Block table, EnhancedCraftingListener machine) {
        return craftGrid(recipe.inputs(), inv, output, table, machine, recipe.output());
    }
    private static ItemStack craftGrid(ItemStack[] inputs, Inventory inv, Inventory output, Block table,
                                       EnhancedCraftingListener machine, ItemStack expected) {
        inv.setContents(inputs);
        output.clear();
        check(machine.craft(table) == Outcome.CRAFTED && inv.isEmpty() &&
                output.getItem(0).equals(expected), "Electrical dependency chain failed");
        return output.getItem(0).clone();
    }
    private static void assertRecipe(Map<String, TechnicalCraftingRecipes.Recipe> recipes, String id,
                                     ItemStack expected, ItemStack... inputs) {
        var actual = recipes.get("craft_" + id);
        check(actual != null && Arrays.equals(actual.inputs(), inputs) &&
                actual.output().equals(expected), "Wrong documented grid or yield: " + id);
        check(RebarItem.isRebarItem(actual.output(), new NamespacedKey("slimeworks", id)),
                "Output lacks mapped native identity: " + id);
    }

    private static ItemStack amount(ItemStack item, int n) {
        ItemStack copy = item.clone();
        copy.setAmount(n);
        return copy;
    }
    private static ItemStack[] doubled(ItemStack[] source) {
        return Arrays.stream(source).map(stack -> stack == null ? null : amount(stack, 2 * stack.getAmount()))
                .toArray(ItemStack[]::new);
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
