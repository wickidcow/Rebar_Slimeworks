package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.logging.Level;

import static com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome.*;

/** CI-only plugin, NEVER packaged in the user installation JAR. */
public final class NativeChecks extends JavaPlugin {
    private static final int FAR_X = 256;
    private static final int FAR_Z = 256;

    private Path marker() {
        return getDataFolder().toPath().resolve("native-await-restart.marker");
    }

    @Override
    public void onEnable() {
        Bukkit.getScheduler().runTask(this, () -> {
            try {
                // Explicit disposable-server mode. Never run the automated world fixtures here.
                if (Boolean.getBoolean("slimeworks.native.beheadingProbe")) {
                    BeheadingConnectedProbe.start(this);
                    return;
                }
                if (Boolean.getBoolean("slimeworks.native.afterExchange")) {
                    FuelReceiptNativeChecks.recoverBatch(this, false,
                            () -> FuelCrashNativeChecks.test(this, "saved",
                                    () -> getLogger().info("SLIMEWORKS_NATIVE_FURNACE_AFTER_DONE")));
                    return;
                }
                if (Boolean.getBoolean("slimeworks.native.furnaceCut")) {
                    String phase = Boolean.getBoolean("slimeworks.native.beforeExchange") ? "logged" : "cut";
                    FuelReceiptNativeChecks.schedule(this, true,
                            () -> FuelCrashNativeChecks.test(this, phase,
                                    () -> getLogger().info("SLIMEWORKS_NATIVE_FURNACE_CUT_READY")));
                    return;
                }
                JavaPlugin addon = (JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks");
                if (addon != null && addon.getConfig().getBoolean("rainbow.preview-shapes", false)) {
                    RainbowShapePreviewNativeChecks.run(addon, marker(), getLogger());
                    return;
                }
                if (addon != null && addon.getConfig().getBoolean("villagers-rune.enabled", false)) {
                    require(!Files.exists(marker()), "Opt-in startup must follow completed default restart");
                    require(addon.getConfig().getBoolean("storm-staff.enabled", false),
                            "Expected both opt-ins for the isolated restart fixture");
                    Path stormMarker = getDataFolder().toPath().resolve("native-storm-await-restart.marker");
                    require(addon.isEnabled(), "Opt-in Slimeworks must be enabled");
                    AnvilTalismanTransactionNativeChecks.verifyStartup(addon, true);
                    MagicalTalismanStartupNativeChecks.verifyStartup(addon, true);
                    MinerTalismanStartupNativeChecks.verifyStartup(addon, true);
                    RemainingTalismanNativeChecks.verifyStartup(addon,true);
                    if (Files.isRegularFile(stormMarker)) {
                        require(Files.readString(stormMarker).equals("Storm Staff chest persistence v1"),
                                "Unexpected Storm restart fixture version");
                        StormStaffChargeNativeChecks.verifySavedChest(new SlimeworksItems(addon), getLogger());
                        Files.delete(stormMarker);
                        FuelReceiptNativeChecks.recoverBatch(this, true,
                                () -> getLogger().info("SLIMEWORKS_NATIVE_STORM_RESTART_PASS (saved chest, exact remaining uses and exhaustion)"));
                    } else {
                        require(!Files.exists(stormMarker), "Unexpected Storm restart marker");
                        AnvilTalismanTransactionNativeChecks.verifyOptInCrafts(addon, getLogger());
                        MagicalTalismanStartupNativeChecks.verifyOptInCrafts(addon, getLogger());
                        MinerTalismanStartupNativeChecks.verifyOptInCrafts(addon, getLogger());
                        RemainingTalismanNativeChecks.verifyOptIn(addon,getLogger());
                        VillagerJobSiteNativeProbe.verifyOptInStartup(addon, getLogger());
                        ItemStack crafted = VillagerJobSiteNativeProbe.verifyStormOptInStartup(addon, getLogger());
                        StormStaffChargeNativeChecks.stageSavedChest(new SlimeworksItems(addon), crafted, getLogger());
                        Files.createDirectories(getDataFolder().toPath());
                        Files.writeString(stormMarker, "Storm Staff chest persistence v1");
                        FuelReceiptNativeChecks.recoverBatch(this, false,
                                () -> FuelCrashNativeChecks.test(this, "unconfirmed",
                                        () -> getLogger().info("SLIMEWORKS_NATIVE_STORM_RESTART_STAGED")));
                    }
                    return;
                }
                VillagerJobSiteNativeProbe.verifyDisabledStartup(addon);
                VillagerJobSiteNativeProbe.verifyStormDisabledStartup(addon);
                AnvilTalismanTransactionNativeChecks.verifyStartup(addon, false);
                MagicalTalismanStartupNativeChecks.verifyStartup(addon, false);
                MinerTalismanStartupNativeChecks.verifyStartup(addon, false);
                RemainingTalismanNativeChecks.verifyStartup(addon,false);
                if (Files.isRegularFile(marker())) {
                    runRestartCheck();
                    FuelReceiptNativeChecks.schedule(this, true, () -> {
                        Files.delete(marker());
                        FuelCrashNativeChecks.test(this, "seed",
                                () -> getLogger().info("SLIMEWORKS_NATIVE_DISPENSER_PASS (8 cases incl. restart)"));
                    });
                } else {
                    SlimeworksItems items = runFirstBootChecks();
                    FuelReceiptNativeChecks.schedule(this, false, () -> finishFirstBoot(items));
                }
            } catch (Throwable failure) {
                getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
            }
        });
    }

    private void finishFirstBoot(SlimeworksItems items) {
        StormStaffImpactNativeChecks.schedule(this, items, () -> HopperTransferChecks.schedule(this, items, () ->
                VillagerJobSiteNativeProbe.schedule(this, () -> {
            try {
                Files.createDirectories(getDataFolder().toPath());
                Files.writeString(marker(), "Slimeworks native item persistence v1");
                getLogger().info("SLIMEWORKS_NATIVE_PHASE1_PASS (7 cases, restart + hopper passed)");
            } catch (Throwable failure) {
                getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
            }
        }, failure -> getLogger().log(Level.SEVERE,
                "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure)),
                failure -> getLogger().log(Level.SEVERE,
                        "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure)),
                failure -> getLogger().log(Level.SEVERE,
                        "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure));
    }

    private SlimeworksItems runFirstBootChecks() {
        JavaPlugin addon = (JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks");
        require(addon != null && addon.isEnabled(), "Slimeworks must be enabled");
        SlimeworksItems items = new SlimeworksItems(addon);
        EnhancedCraftingListener station = new EnhancedCraftingListener(items, getLogger());
        World world = Bukkit.getWorlds().getFirst();
        verifyCraftingAccessBoundary(world, station);
        verifyManualMachineAccessBoundary(world, items);
        int y = world.getMinHeight() + 12;
        Block top = world.getBlockAt(0, y, 0);
        Block bottom = top.getRelative(BlockFace.DOWN);
        top.setType(Material.CRAFTING_TABLE, false);
        bottom.setType(Material.DROPPER, false);
        require(station.craft(top) == INVALID_STRUCTURE, "Dropper must not work");
        bottom.setType(Material.DISPENSER, false);
        verifyUnknownMachinePrecedence(world, items);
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
        require(result != null && result.getAmount() == 1
                && result.isSimilar(items.goldPan()), "Output in empty slot");
        // 64 ingredients must produce exactly 64 Gold Pans, one per successful
        // click, stacking into the output cell without clearing it first.
        for (int crafts = 2; crafts <= 64; crafts++) {
            require(station.craft(top) == CRAFTED,
                    "Existing Gold Pan output should stack on click " + crafts);
            ItemStack stack = inventory.getItem(6);
            require(stack != null && stack.getAmount() == crafts
                            && RebarItem.isRebarItem(stack, items.goldPanKey())
                            && stack.isSimilar(items.goldPan()),
                    "Output identity/quantity mismatch after repeated craft " + crafts);
            for (int slot = 0; slot < 6; slot++) {
                ItemStack left = inventory.getItem(slot);
                int expected = 64 - crafts;
                require(expected == 0 ? empty(left) :
                        left != null && left.getAmount() == expected,
                        "Each craft must consume exactly one ingredient from slot " + slot);
            }
        }
        ItemStack[] before = snapshot(inventory);
        for (int i = 0; i < 64; i++) {
            require(station.craft(top) == PATTERN_MISMATCH,
                    "No free output once the 64 input sets are exhausted");
        }
        require(Arrays.equals(before, snapshot(inventory)),
                "Exhausted ingredients cannot produce extra items");

        // A pre-existing full output stack must not consume a new input batch.
        fill(inventory, 64);
        ItemStack fullOutput = items.goldPan();
        fullOutput.setAmount(64);
        inventory.setItem(6, fullOutput);
        before = snapshot(inventory);
        require(station.craft(top) == OUTPUT_BLOCKED,
                "A full output stack must block new crafts safely");
        require(Arrays.equals(before, snapshot(inventory)),
                "Blocked output must leave every ingredient and output untouched");
        fullOutput.setAmount(63);
        inventory.setItem(6, fullOutput);
        require(station.craft(top) == CRAFTED, "One last output must fit into a stack of 63");
        require(inventory.getItem(6).getAmount() == 64, "Output must reach exactly 64");
        for (int i = 0; i < 6; i++) {
            require(inventory.getItem(i).getAmount() == 63,
                    "Only one ingredient per slot was consumed on final stack merge");
        }

        verifyCraftingInventoryLimit(station, top, bottom, inventory, items);

        fill(inventory, 2);
        ItemStack renamed = ItemStack.of(Material.BOWL, 2);
        renamed.editMeta(meta -> meta.displayName(Component.text("Other plugin bowl")));
        inventory.setItem(1, renamed);
        before = snapshot(inventory);
        require(station.craft(top) == PATTERN_MISMATCH, "Modified bowl rejected");
        require(Arrays.equals(before, snapshot(inventory)), "Modified ingredient consumes nothing");

        fill(inventory, 2);
        for (int i = 6; i < 9; i++) inventory.setItem(i, ItemStack.of(Material.DIRT, 64));
        before = snapshot(inventory);
        require(station.craft(top) == PATTERN_MISMATCH, "Required-empty slots reject other contents");
        require(Arrays.equals(before, snapshot(inventory)), "Occupied slots remain unchanged");

        // Display name and client item model alone MUST NOT authenticate native PDC identity.
        ItemStack cosmeticFake = ItemStack.of(Material.BOWL);
        cosmeticFake.editMeta(meta -> meta.displayName(Component.text("Gold Pan")));
        cosmeticFake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:gold_pan"));
        require(!RebarItem.isRebarItem(cosmeticFake, items.goldPanKey()),
                "Visual lookalike cannot impersonate a native Slimeworks item");

        // Stage a remote native result. The CI script will stop the WHOLE server,
        // then restart the same world before the second phase verifies persistence.
        Block farTop = world.getBlockAt(FAR_X, y, FAR_Z);
        Block farBottom = farTop.getRelative(BlockFace.DOWN);
        farTop.setType(Material.CRAFTING_TABLE, false);
        farBottom.setType(Material.DISPENSER, false);
        Inventory farInv = ((Dispenser) farBottom.getState()).getInventory();
        fill(farInv, 1);
        require(station.craft(farTop) == CRAFTED, "Stage authentic output for server restart");
        ItemStack staged = farInv.getItem(0);
        require(staged != null && staged.isSimilar(items.goldPan()),
                "Expected native output staged in remote chunk");

        inventory.clear();
        top.setType(Material.AIR, false);
        bottom.setType(Material.AIR, false);

        SyntheticInteractions.run(world, items, this);
        getLogger().info("SLIMEWORKS_NATIVE_INTERACTIONS_PASS (synthetic permission and protection tests)");
        GuideGraphChecks.run();
        GuideShortcutNativeChecks.run(addon, getLogger());
        getLogger().info("SLIMEWORKS_NATIVE_GUIDE_PASS (root, 20 categories, Output Chest and shortcut)");
        WalkingStickNativeChecks.run(world, items, addon, getLogger());
        CobaltPickaxeNativeChecks.run(world,items,addon,getLogger());
        VampireBladeNativeChecks.run(world,items,addon,getLogger());
        BeheadingNativeChecks.run(world,this,getLogger());
        MetalProcessingNativeChecks.run(world, items, addon, getLogger());
        CompressorNativeChecks.run(world, items, addon, getLogger());
        CarbonadoNativeChecks.run(world, items, addon, getLogger());
        AdvancedAlloyNativeChecks.run(world, items, addon, getLogger());
        OreCrusherNativeChecks.run(world, items, addon, getLogger());
        GrindStoneNativeChecks.run(world, items, addon, getLogger());
        SupplementalSmelteryNativeChecks.run(world, items, addon, getLogger());
        TechnicalNativeChecks.run(world, items, addon, getLogger());
        CoreComponentNativeChecks.run(world, items, addon, getLogger());
        ShapelessReservationNativeChecks.run(world, items, getLogger());
        NativePlacementAdmissionChecks.run(world, items, getLogger());
        PoweredPlacementAuthorizationNativeChecks.run(world, this, items, getLogger());
        PoweredIngredientReservationNativeChecks.run(world, items, getLogger());
        PoweredRecoveryNativeChecks.stage(world, items, getLogger());
        PoweredIntakeOwnershipNativeChecks.stage(world, items, getLogger());
        MagicWorkbenchNativeChecks.run(world, items, addon, getLogger());
        KnowledgeFlaskNativeChecks.run(world, items, addon, getLogger());
        MagicalUtilityNativeChecks.run(world, items, getLogger());
        AngelTalismanNativeChecks.run(items, addon, getLogger());
        TravellerTalismanNativeChecks.run(items, addon, getLogger());
        AnvilTalismanNativeChecks.run(world, items, this);
        WiseTalismanNativeChecks.run(world, getLogger());
        EnvironmentalTalismanNativeChecks.run(items, addon, getLogger());
        StormStaffNativeChecks.run(world, this, getLogger());
        PortableCrafterNativeChecks.run(world, items, addon, getLogger());
        MedicalSupplyNativeChecks.run(items, addon, getLogger());
        DairyAndCanNativeChecks.run(world, items, addon, getLogger());
        JuicerNativeChecks.run(world, items, addon, getLogger());
        AdvancedMedicalNativeChecks.run(world, items, addon, getLogger());
        InfernalBonemealNativeChecks.run(world, items, addon, getLogger());
        AncientAltarNativeChecks.run(world, items, addon, getLogger());
        AncientAltarNativeChecks.stageRestart(world, items, getLogger());
        ElementalRuneNativeChecks.run(world, items, getLogger());
        RainbowNativeChecks.run(world, items, addon, getLogger());
        RainbowShapeNativeChecks.run(world, getLogger());
        RainbowShapeTextureNativeChecks.run(world, addon, getLogger());
        RainbowNativeChecks.stageRestart(world, items, getLogger());
        RainbowShapeRestartNativeChecks.stage(world, items, getLogger());
        AdvancedRuneNativeChecks.run(items, getLogger());
        NativeEquipmentIdentityNativeChecks.run(items, getLogger());
        SoulboundEquipmentNativeChecks.run(world,items,addon,getLogger());
        VillagerResetNativeProbe.run(world, getLogger());
        LumpNativeChecks.run(world, items, addon, getLogger());
        ArmorForgeNativeChecks.run(world, items, addon, getLogger());
        NetherPanCraftChecks.run(world, items, addon, getLogger());
        TableSawNativeChecks.run(world, items, addon, getLogger());
        PanningNativeChecks.run(world, items, addon, getLogger());
        ExternalCommitChecks.run(getLogger());
        // Pure cargo planning; test-only explicit commit and fault checks.
        // This never registers a cargo listener, item, network or scheduler.
        CargoTransferNativeChecks.run(world, items, getLogger());
        // Owner decision: Slimeworks electricity is native, NOT Rebar power.
        // Historical Rebar electricity diagnostics remain source-only and
        // are no longer an active prerequisite in Slimeworks native CI.
        // The pure self-owned energy planner is checked in mandatory JUnit.
        OutputChestNativeChecks.runFirstBoot(world, items, addon, getLogger());
        getLogger().info("SLIMEWORKS_NATIVE_OUTPUT_CHEST_PASS (native marker, routing, full blocking)");
        StormStaffChargeNativeChecks.run(items, getLogger());
        AnvilTalismanTransactionNativeChecks.run(items, getLogger());
        WiseTalismanAdmissionNativeChecks.run(world,items,getLogger());
        MagicianTalismanNativeChecks.run(world,items,getLogger());
        MinerTalismanNativeChecks.run(world,items,getLogger());
        BeheadingWeaponNativeChecks.run(world,getLogger());
        BeheadingCraftNativeChecks.run(world,items,addon,getLogger());
        return items;
    }

    private void runRestartCheck() {
        JavaPlugin addon = (JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks");
        require(addon != null && addon.isEnabled(), "Slimeworks enabled on second boot");
        require(io.github.pylonmc.rebar.registry.RebarRegistry.ITEMS.get(com.wickidcow.slimeworks.BeheadingWeaponSnapshot.ID) == null,
                "Unfinished Beheading Sword registered in ordinary restart");
        SlimeworksItems items = new SlimeworksItems(addon);
        EnhancedCraftingListener station = new EnhancedCraftingListener(items, getLogger());
        World world = Bukkit.getWorlds().getFirst();
        int y = world.getMinHeight() + 12;
        Block farTop = world.getBlockAt(FAR_X, y, FAR_Z);
        Block farBottom = farTop.getRelative(BlockFace.DOWN);
        require(farTop.getType() == Material.CRAFTING_TABLE
                && farBottom.getType() == Material.DISPENSER,
                "Enhanced Crafting Table structure saved across full server restart");
        Inventory inventory = ((Dispenser) farBottom.getState()).getInventory();
        ItemStack result = inventory.getItem(0);
        require(result != null && result.getAmount() == 1
                && result.isSimilar(items.goldPan())
                && RebarItem.isRebarItem(result, items.goldPanKey()),
                "Native model, PDC identity and quantity survive the full server restart");
        require(station.craft(farTop) == PATTERN_MISMATCH,
                "A server restart cannot duplicate already-crafted contents");
        inventory.clear();
        farTop.setType(Material.AIR, false);
        farBottom.setType(Material.AIR, false);

        OutputChestNativeChecks.runSecondBoot(world, items, addon, getLogger());
        getLogger().info("SLIMEWORKS_NATIVE_OUTPUT_CHEST_RESTART_PASS (PDC and routing)");
        AncientAltarNativeChecks.verifyRestart(world, items, getLogger());
        RainbowNativeChecks.verifyRestart(world, items, getLogger());
        RainbowShapeRestartNativeChecks.verify(world, items, getLogger());
        PoweredRecoveryNativeChecks.verifyRestart(world, items, getLogger());
        PoweredIntakeOwnershipNativeChecks.verifyRestart(world, items, getLogger());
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

    /** No chunk generation, loading, or block-state inspection in the rejection fixture. */
    static Block unavailableBlock(World world) {
        int chunk = 100000;
        // Bound fixture discovery; no getChunkAt or block lookup.
        for (int i = 0; i < 16; i++, chunk++) {
            if (!world.isChunkLoaded(chunk, chunk)) {
                int coordinate = chunk << 4;
                return (Block) java.lang.reflect.Proxy.newProxyInstance(
                        Block.class.getClassLoader(), new Class<?>[]{Block.class},
                        (proxy, method, args) -> switch (method.getName()) {
                            case "getWorld" -> world;
                            case "getX", "getZ" -> coordinate;
                            default -> throw new AssertionError("Accessed unavailable block: " + method.getName());
                        });
            }
        }
        throw new AssertionError("No unloaded fixture coordinate");
    }

    private static void verifyCraftingAccessBoundary(World world, EnhancedCraftingListener station) {
        Block unloaded = unavailableBlock(world);
        require(station.craft(unloaded) == INVALID_STRUCTURE &&
                station.craftMagic(unloaded) == INVALID_STRUCTURE &&
                station.forge(unloaded) == INVALID_STRUCTURE &&
                EnhancedCraftingListener.findMagicDispenser(unloaded) == null &&
                !EnhancedCraftingListener.hasArmorForgeStructure(unloaded),
                "Unloaded crafting entry did not fail closed");
        require(!world.isChunkLoaded(unloaded.getX() >> 4, unloaded.getZ() >> 4),
                "Rejected crafting entry loaded a chunk");

        Block inaccessible = (Block) java.lang.reflect.Proxy.newProxyInstance(
                Block.class.getClassLoader(), new Class<?>[]{Block.class},
                (proxy, method, args) -> {
                    throw new AssertionError("Off-thread block access: " + method.getName());
                });
        var check = new java.util.concurrent.FutureTask<Boolean>(() ->
                station.craft(inaccessible) == INVALID_STRUCTURE &&
                station.craftMagic(inaccessible) == INVALID_STRUCTURE &&
                station.forge(inaccessible) == INVALID_STRUCTURE &&
                EnhancedCraftingListener.findMagicDispenser(inaccessible) == null &&
                !EnhancedCraftingListener.hasArmorForgeStructure(inaccessible));
        Thread worker = new Thread(check, "slimeworks-native-crafting-boundary");
        worker.setDaemon(true);
        worker.start();
        try {
            require(check.get(5, java.util.concurrent.TimeUnit.SECONDS),
                    "Off-thread crafting entry did not fail closed");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Crafting access fixture interrupted", interrupted);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            throw new AssertionError("Crafting access fixture failed", failure);
        } finally {
            check.cancel(true);
        }
    }

    private void verifyManualMachineAccessBoundary(World world, SlimeworksItems items) {
        var washer = new com.wickidcow.slimeworks.OreWasherListener(items, null, getLogger());
        var smeltery = new com.wickidcow.slimeworks.SmelteryListener(items, null, getLogger());
        var compressor = new com.wickidcow.slimeworks.CompressorListener(items, null, getLogger());
        var crusher = new com.wickidcow.slimeworks.OreCrusherListener(items, null, getLogger());
        var grinder = new com.wickidcow.slimeworks.GrindStoneListener(items, null, getLogger());
        var juicer = new com.wickidcow.slimeworks.JuicerListener(items, null, getLogger());
        var pressure = new com.wickidcow.slimeworks.PressureChamberListener(items, null, getLogger());
        var output = ItemStack.of(Material.STONE);
        java.util.function.Predicate<Block> rejected = block -> {
            var invalid = com.wickidcow.slimeworks.SingleInputMachine.Status.INVALID_INVENTORY;
            return washer.wash(block) == invalid && smeltery.smelt(block) == invalid &&
                    compressor.compress(block) == invalid && crusher.crush(block) == invalid &&
                    grinder.grind(block) == invalid && juicer.juice(block) == invalid &&
                    pressure.press(block) == invalid &&
                    com.wickidcow.slimeworks.SingleInputMachine.process(block,
                            stack -> { throw new AssertionError("Ingredient inspected before admission"); },
                            output, null, getLogger()) == invalid;
        };
        Block unloaded = unavailableBlock(world);
        require(rejected.test(unloaded), "Unloaded manual machine did not fail closed");
        require(!world.isChunkLoaded(unloaded.getX() >> 4, unloaded.getZ() >> 4),
                "Rejected manual machine loaded a chunk");
        Block inaccessible = (Block) java.lang.reflect.Proxy.newProxyInstance(
                Block.class.getClassLoader(), new Class<?>[]{Block.class},
                (proxy, method, args) -> {
                    throw new AssertionError("Off-thread manual machine access: " + method.getName());
                });
        var check = new java.util.concurrent.FutureTask<Boolean>(() -> rejected.test(inaccessible));
        Thread worker = new Thread(check, "slimeworks-native-manual-machine-boundary");
        worker.setDaemon(true);
        worker.start();
        try {
            require(check.get(5, java.util.concurrent.TimeUnit.SECONDS),
                    "Off-thread manual machine did not fail closed");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Manual machine access fixture interrupted", interrupted);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            throw new AssertionError("Manual machine access fixture failed", failure);
        } finally {
            check.cancel(true);
        }
    }

    /**
     * Real Paper loaded-chunk queries with controlled support proxies. A
     * rejected lower-priority machine must never reach getState or inventory.
     * All positive recognition checks here are structure-only.
     */
    private void verifyUnknownMachinePrecedence(World world, SlimeworksItems items) {
        require(world.isChunkLoaded(0, 0), "Expected admitted fixture anchor");
        var crusher = new com.wickidcow.slimeworks.OreCrusherListener(items, null, getLogger());
        var juicer = new com.wickidcow.slimeworks.JuicerListener(items, null, getLogger());
        var sides = new java.util.EnumMap<BlockFace, Block>(BlockFace.class);
        var topSides = new java.util.EnumMap<BlockFace, Block>(BlockFace.class);
        Block air = precedenceBlock(world, Material.AIR, java.util.Map.of());
        Block bars = precedenceBlock(world, Material.IRON_BARS, java.util.Map.of());
        Block bricks = precedenceBlock(world, Material.NETHER_BRICKS, java.util.Map.of());
        Block piston = precedenceBlock(world, Material.PISTON, java.util.Map.of());
        Block fire = precedenceBlock(world, Material.FIRE, java.util.Map.of());
        Block unknown = unavailableBlock(world);
        sides.put(BlockFace.EAST, bars);
        sides.put(BlockFace.WEST, bars);
        sides.put(BlockFace.NORTH, unknown);
        sides.put(BlockFace.SOUTH, piston);
        sides.put(BlockFace.DOWN, air);
        Block dispenser = precedenceBlock(world, Material.DISPENSER, sides);
        topSides.put(BlockFace.DOWN, dispenser);
        topSides.put(BlockFace.UP, precedenceBlock(world, Material.GLASS, java.util.Map.of()));
        Block fence = precedenceBlock(world, Material.NETHER_BRICK_FENCE, topSides);
        var invalid = com.wickidcow.slimeworks.SingleInputMachine.Status.INVALID_INVENTORY;

        require(!com.wickidcow.slimeworks.OreCrusherListener.hasStructure(fence) &&
                crusher.crush(fence) == invalid, "Unknown Compressor support must block Crusher");
        require(com.wickidcow.slimeworks.JuicerListener.hasStructure(fence),
                "No fire rules out Smeltery even with an unavailable support");
        sides.put(BlockFace.SOUTH, air);
        require(com.wickidcow.slimeworks.OreCrusherListener.hasStructure(fence),
                "Known mismatch rules out both competing support pairs");

        sides.put(BlockFace.DOWN, fire);
        sides.put(BlockFace.SOUTH, bricks);
        require(!com.wickidcow.slimeworks.SmelteryListener.hasStructure(fence),
                "Unavailable support cannot positively recognize Smeltery");
        require(crusher.crush(fence) == invalid && juicer.juice(fence) == invalid,
                "Unknown Smeltery support must block both lower-priority machines");
        sides.put(BlockFace.SOUTH, air);
        require(com.wickidcow.slimeworks.OreCrusherListener.hasStructure(fence) &&
                com.wickidcow.slimeworks.JuicerListener.hasStructure(fence),
                "Known mismatch permits recognition despite unknown opposite support");

        sides.put(BlockFace.NORTH, bricks);
        sides.put(BlockFace.SOUTH, bricks);
        require(com.wickidcow.slimeworks.SmelteryListener.hasStructure(fence) &&
                crusher.crush(fence) == invalid && juicer.juice(fence) == invalid,
                "Fully loaded Smeltery retains precedence");
        sides.put(BlockFace.NORTH, piston);
        sides.put(BlockFace.SOUTH, piston);
        require(com.wickidcow.slimeworks.CompressorListener.hasStructure(fence) &&
                crusher.crush(fence) == invalid,
                "Fully loaded Compressor retains Crusher precedence");
        require(!world.isChunkLoaded(unknown.getX() >> 4, unknown.getZ() >> 4),
                "Structure precedence must not load unknown chunk");
    }

    private static Block precedenceBlock(World world, Material type,
                                         java.util.Map<BlockFace, Block> relatives) {
        return (Block) java.lang.reflect.Proxy.newProxyInstance(
                Block.class.getClassLoader(), new Class<?>[]{Block.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world;
                    case "getX", "getZ" -> 0;
                    case "getType" -> type;
                    case "getBlockData" -> {
                        var data = (org.bukkit.block.data.Directional) type.createBlockData();
                        data.setFacing(BlockFace.UP);
                        yield data;
                    }
                    case "getRelative" -> {
                        Block relative = relatives.get(args[0]);
                        if (relative == null) throw new AssertionError("Unexpected relative " + args[0]);
                        yield relative;
                    }
                    default -> throw new AssertionError("Unexpected precedence block access: " + method.getName());
                });
    }

    /** Real dispenser storage with a controlled reported inventory limit.
     * Paper does not guarantee custom limits survive across wrappers. */
    private static void verifyCraftingInventoryLimit(EnhancedCraftingListener station, Block top,
                                                     Block bottom, Inventory actual, SlimeworksItems items) {
        var limit = new java.util.concurrent.atomic.AtomicInteger(2);
        Inventory capped = (Inventory) java.lang.reflect.Proxy.newProxyInstance(
                Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class},
                (proxy, method, args) -> method.getName().equals("getMaxStackSize")
                        ? limit.get() : method.invoke(actual, args));
        Dispenser state = (Dispenser) bottom.getState();
        Dispenser cappedState = (Dispenser) java.lang.reflect.Proxy.newProxyInstance(
                Dispenser.class.getClassLoader(), new Class<?>[]{Dispenser.class},
                (proxy, method, args) -> method.getName().equals("getInventory")
                        ? capped : method.invoke(state, args));
        Block cappedBottom = (Block) java.lang.reflect.Proxy.newProxyInstance(
                Block.class.getClassLoader(), new Class<?>[]{Block.class},
                (proxy, method, args) -> method.getName().equals("getState")
                        ? cappedState : method.invoke(bottom, args));
        Block cappedTop = (Block) java.lang.reflect.Proxy.newProxyInstance(
                Block.class.getClassLoader(), new Class<?>[]{Block.class},
                (proxy, method, args) -> method.getName().equals("getRelative")
                        && args.length == 1 && args[0] == BlockFace.DOWN
                        ? cappedBottom : method.invoke(top, args));

        fill(actual, 2);
        ItemStack output = items.goldPan();
        output.setAmount(2);
        actual.setItem(6, output);
        ItemStack[] before = snapshot(actual);
        require(station.craft(cappedTop) == OUTPUT_BLOCKED,
                "Inventory-specific cap must block an otherwise mergeable Gold Pan");
        require(Arrays.equals(before, snapshot(actual)), "Cap-blocked craft must not debit inputs");

        output.setAmount(1);
        actual.setItem(6, output);
        require(station.craft(cappedTop) == CRAFTED, "Merge within inventory-specific cap must succeed");
        require(actual.getItem(6).getAmount() == 2, "Merge must reach but never exceed cap");
        for (int i = 0; i < 6; i++)
            require(actual.getItem(i).getAmount() == 1, "Cap-limited merge must debit exactly one");

        fill(actual, 3);
        before = snapshot(actual);
        require(station.craft(cappedTop) == INVALID_INVENTORY,
                "Source stacks above reported inventory cap must be rejected");
        require(Arrays.equals(before, snapshot(actual)), "Malformed source must remain unchanged");

        fill(actual, 1);
        limit.set(0);
        before = snapshot(actual);
        require(station.craft(cappedTop) == INVALID_INVENTORY,
                "Nonpositive inventory limit must reject the transaction");
        require(Arrays.equals(before, snapshot(actual)), "Invalid limit must preserve all ingredients");
        limit.set(2);
        require(station.craft(cappedTop) == CRAFTED, "Fresh craft must recover after valid limit returns");
        require(actual.getItem(0).isSimilar(items.goldPan()) && actual.getItem(0).getAmount() == 1,
                "Fresh craft must deliver exactly one authentic Gold Pan");
        for (int i = 1; i < 9; i++) require(empty(actual.getItem(i)), "Only fresh output remains");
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
