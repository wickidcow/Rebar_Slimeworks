package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.CargoTransferPlanner;
import com.wickidcow.slimeworks.CargoTransferFingerprint;
import com.wickidcow.slimeworks.ExternalInventoryCommit;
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
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Inactive Cargo Core planner probe on real Paper tiles.
 * The only writes are explicit fixture stages and the isolated existing
 * ExternalInventoryCommit; no cargo listener, network, tick loop or item.
 */
final class CargoTransferNativeChecks {
    private CargoTransferNativeChecks() {}

    static void run(World world, SlimeworksItems items, Logger logger) {
        Block source = world.getBlockAt(182, world.getMinHeight() + 80, 182);
        Block target = source.getRelative(BlockFace.EAST);
        require(source.getType().isAir() && target.getType().isAir(),
                "Cargo fixture would replace an existing world block");
        source.setType(Material.DISPENSER, false);
        target.setType(Material.CHEST, false);
        Inventory from = ((Dispenser) source.getState()).getInventory();
        Inventory to = ((Chest) target.getState()).getBlockInventory();
        var nativeItem = items.goldPan();
        var claim = new NamespacedKey("slimeworks", "powered_intake_claim_v1");
        var installation = new NamespacedKey("slimeworks", "powered_installation_v1");
        try {
            require(RebarItem.isRebarItem(nativeItem, items.goldPanKey()),
                    "Cargo fixture needs a genuine registered Gold Pan");
            ItemStack pair = nativeItem.clone();
            pair.setAmount(2);
            from.setItem(8, pair);
            var before = snapshot(from);
            var result = CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1);
            require(result.status() == CargoTransferPlanner.Status.READY && result.transfer() != null,
                    "Genuine one-stack transfer was not planned");
            var plan = result.transfer();
            require(Arrays.equals(before, snapshot(from)) && to.isEmpty() &&
                    plan.sourceBefore()[8].equals(pair) &&
                    plan.sourceAfter()[8].equals(nativeItem) &&
                    plan.destination().after()[0].equals(nativeItem),
                    "Cargo planning mutated the live inventory or lost exact native identity");
            // Bind exact native PDC, amounts, source/output before/after,
            // both block coordinates and capacity limits into a bounded
            // SHA-256 proposal digest. This never writes either inventory.
            byte[] fingerprint = CargoTransferFingerprint.capture(plan);
            require(fingerprint != null && fingerprint.length == 32 &&
                    Arrays.equals(fingerprint, CargoTransferFingerprint.capture(plan)) &&
                    Arrays.equals(before, snapshot(from)) && to.isEmpty(),
                    "Canonical Cargo snapshot evidence is missing or unstable");
            var alternate = CargoTransferPlanner.prepare(from, to, 8, nativeItem, 2);
            require(alternate.status() == CargoTransferPlanner.Status.READY &&
                    alternate.transfer().destination().after()[0].equals(nativeItem.asQuantity(2)) &&
                    !Arrays.equals(fingerprint, CargoTransferFingerprint.capture(alternate.transfer())),
                    "Cargo fingerprint failed to bind exact debit quantity and output stack");
            byte[] tamperedDigest = fingerprint.clone();
            tamperedDigest[0] ^= 0x45;
            require(!Arrays.equals(fingerprint, tamperedDigest) &&
                    Arrays.equals(fingerprint, CargoTransferFingerprint.capture(plan)),
                    "Mutating a returned digest changed the canonical Cargo evidence");
            logger.info("SLIMEWORKS_NATIVE_CARGO_EVIDENCE_PASS");

            ItemStack[] stolen = plan.sourceBefore();
            stolen[8].setAmount(64);
            ItemStack[] fakeCredit = plan.destination().after();
            fakeCredit[0].setAmount(64);
            require(plan.sourceBefore()[8].equals(pair) &&
                    plan.destination().after()[0].equals(nativeItem),
                    "Mutable caller snapshots rewrote the planned transfer");

            // Two distinct checks: the first only tests loaded endpoint
            // admission (usable after a debit), while the second re-plans
            // the exact initial source/destination BEFORE any debit.
            require(CargoTransferPlanner.endpointsRemainAdmitted(plan) &&
                    CargoTransferPlanner.revalidateBefore(plan),
                    "Fresh Cargo proposal could not be read-only revalidated");
            var forgedAfter = plan.sourceAfter();
            forgedAfter[8] = pair.clone(); // Wrong: no input debit at all.
            var forged = new CargoTransferPlanner.Transfer(plan.source(),
                    plan.sourceSlot(), plan.amount(), plan.sourceBefore(), forgedAfter,
                    plan.destination(), plan.sourceEndpoint(), plan.destinationEndpoint(),
                    plan.sourceLimit(), plan.destinationLimit());
            require(CargoTransferPlanner.endpointsRemainAdmitted(forged) &&
                    !CargoTransferPlanner.revalidateBefore(forged) &&
                    CargoTransferFingerprint.capture(forged) == null &&
                    Arrays.equals(before, snapshot(from)) && to.isEmpty(),
                    "Forged Cargo proposal bypassed exact debit reconstruction");

            // A proposal is not permission to use future protected containers.
            for (Block nowOwned : new Block[]{source, target}) {
                var state = (org.bukkit.block.TileState) nowOwned.getState();
                var foreign = new NamespacedKey("foreignplugin", "storage_owner");
                state.getPersistentDataContainer().set(foreign, PersistentDataType.INTEGER, 3);
                require(state.update(false, false), "Stage post-proposal Cargo ownership");
                try {
                    require(!CargoTransferPlanner.endpointsRemainAdmitted(plan) &&
                            !CargoTransferPlanner.revalidateBefore(plan) &&
                            CargoTransferFingerprint.capture(plan) == null &&
                            Integer.valueOf(3).equals(((org.bukkit.block.TileState) nowOwned.getState())
                                    .getPersistentDataContainer().get(foreign, PersistentDataType.INTEGER)) &&
                            Arrays.equals(before, snapshot(from)) && to.isEmpty(),
                            "Post-proposal foreign claim was adopted or overwritten");
                } finally {
                    var cleanup = (org.bukkit.block.TileState) nowOwned.getState();
                    cleanup.getPersistentDataContainer().remove(foreign);
                    require(cleanup.update(false, false), "Clean post-proposal Cargo ownership");
                }
            }
            require(CargoTransferPlanner.revalidateBefore(plan),
                    "Cargo proposal failed after explicit test-only ownership cleanup");
            from.setItem(0, ItemStack.of(Material.DIRT));
            require(CargoTransferPlanner.endpointsRemainAdmitted(plan) &&
                    !CargoTransferPlanner.revalidateBefore(plan) &&
                    CargoTransferFingerprint.capture(plan) == null,
                    "Foreign source slot edit did not invalidate a planned Cargo debit");
            from.setItem(0, null);
            to.setItem(0, ItemStack.of(Material.DIRT));
            require(CargoTransferPlanner.endpointsRemainAdmitted(plan) &&
                    !CargoTransferPlanner.revalidateBefore(plan) &&
                    CargoTransferFingerprint.capture(plan) == null,
                    "Foreign destination slot edit did not invalidate a planned Cargo credit");
            to.setItem(0, null);
            require(CargoTransferPlanner.revalidateBefore(plan) &&
                    Arrays.equals(before, snapshot(from)) && to.isEmpty(),
                    "Clean Cargo proposal did not recover after foreign slot edits");

            // A synchronous inventory getter can call another plugin
            // between the two snapshot reads. Planning must reject the
            // proposed result if that callback changes source contents.
            var getterCalls = new java.util.concurrent.atomic.AtomicInteger();
            Inventory callbackDestination = (Inventory) java.lang.reflect.Proxy.newProxyInstance(
                    Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getHolder" -> to.getHolder(false);
                        case "getSize" -> to.getSize();
                        case "getMaxStackSize" -> to.getMaxStackSize();
                        case "getContents" -> {
                            ItemStack[] visible = to.getContents();
                            if (getterCalls.getAndIncrement() == 0)
                                from.setItem(0, ItemStack.of(Material.DIRT));
                            yield visible;
                        }
                        default -> throw new AssertionError(
                                "Unexpected Cargo callback method: " + method.getName());
                    });
            require(CargoTransferPlanner.prepare(from, callbackDestination, 8, nativeItem, 1)
                            .status() == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                    getterCalls.get() > 0 &&
                    from.getItem(0).equals(ItemStack.of(Material.DIRT)) &&
                    from.getItem(8).equals(pair) && to.isEmpty(),
                    "Cargo returned READY after source changed during output preview");
            from.setItem(0, null);
            require(CargoTransferPlanner.revalidateBefore(plan),
                    "Cargo did not recover after controlled mid-plan source mutation");

            var cosmetic = ItemStack.of(nativeItem.getType());
            cosmetic.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:gold_pan"));
            require(CargoTransferPlanner.prepare(from, to, 8, cosmetic, 1).status()
                            == CargoTransferPlanner.Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(from)) && to.isEmpty(),
                    "Model-only Gold Pan was accepted as an authentic item");
            require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 3).status()
                            == CargoTransferPlanner.Status.INPUT_MISSING,
                    "Cargo proposed more items than the source actually owns");
            require(CargoTransferPlanner.prepare(from, from, 8, nativeItem, 1).status()
                            == CargoTransferPlanner.Status.INVALID_REQUEST &&
                    CargoTransferPlanner.prepare(from, ((Dispenser) source.getState()).getInventory(),
                            8, nativeItem, 1).status()
                            == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE,
                    "Same physical source and destination were not rejected");

            require(ExternalInventoryCommit.commit(from, plan.sourceBefore(), plan.sourceAfter(),
                            plan.destination(), logger, "CI-only planned cargo transfer",
                            () -> source.getType() == Material.DISPENSER,
                            () -> target.getType() == Material.CHEST) &&
                    nativeItem.equals(from.getItem(8)) &&
                    nativeItem.equals(to.getItem(0)),
                    "Existing shared transaction did not conserve the exact native item");
            ItemStack[] once = snapshot(from), onceDelivered = snapshot(to);
            require(CargoTransferPlanner.endpointsRemainAdmitted(plan) &&
                    !CargoTransferPlanner.revalidateBefore(plan),
                    "Completed Cargo debit incorrectly allowed old proposal replay");
            require(!ExternalInventoryCommit.commit(from, plan.sourceBefore(), plan.sourceAfter(),
                            plan.destination(), logger, "CI-only cargo stale replay") &&
                    Arrays.equals(once, snapshot(from)) &&
                    Arrays.equals(onceDelivered, snapshot(to)),
                    "Old cargo proposal was replayed after the committed debit");

            // Backpressure must never consume the source or overwrite the sink.
            to.clear();
            for (int i = 0; i < to.getSize(); i++)
                to.setItem(i, ItemStack.of(Material.DIRT, 64));
            var full = snapshot(to);
            require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1).status()
                            == CargoTransferPlanner.Status.OUTPUT_BLOCKED &&
                    Arrays.equals(once, snapshot(from)) && Arrays.equals(full, snapshot(to)),
                    "Full destination generated a partial cargo transfer");

            // A full destination may still have one genuine compatible stack.
            to.setItem(26, nativeItem.asQuantity(63));
            var merge = CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1);
            require(merge.status() == CargoTransferPlanner.Status.READY &&
                    merge.transfer().destination().after()[26].equals(nativeItem.asQuantity(64)) &&
                    Arrays.equals(once, snapshot(from)) &&
                    nativeItem.asQuantity(63).equals(to.getItem(26)),
                    "Partially available exact native stack was not recognized");

            // External inventory edits invalidate all old proposals.
            to.clear();
            var stale = CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1);
            require(stale.status() == CargoTransferPlanner.Status.READY,
                    "Cargo stale-destination fixture had no capacity");
            to.setItem(0, ItemStack.of(Material.DIRT));
            var changed = snapshot(to);
            require(CargoTransferPlanner.endpointsRemainAdmitted(stale.transfer()) &&
                    !CargoTransferPlanner.revalidateBefore(stale.transfer()),
                    "Stale destination did not fail read-only Cargo revalidation");
            require(!ExternalInventoryCommit.commit(from, stale.transfer().sourceBefore(),
                            stale.transfer().sourceAfter(), stale.transfer().destination(),
                            logger, "CI-only cargo foreign destination edit") &&
                    Arrays.equals(changed, snapshot(to)) &&
                    Arrays.equals(once, snapshot(from)),
                    "Cargo stale plan overwrote another plugin's inventory change");

            to.clear();
            for (var location : new Block[]{source, target}) {
                for (var key : new NamespacedKey[]{claim, installation}) {
                    var tile = (org.bukkit.block.TileState) location.getState();
                    tile.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, 77);
                    require(tile.update(false, false), "Failed to stage malformed cargo owner");
                    try {
                        require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1).status()
                                        == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                                Arrays.equals(once, snapshot(from)) && to.isEmpty(),
                                "Malformed cargo ownership allowed a transfer");
                        var evidence = ((org.bukkit.block.TileState) location.getState())
                                .getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
                        require(Integer.valueOf(77).equals(evidence),
                                "Cargo planner rewrote foreign ownership evidence");
                    } finally {
                        tile = (org.bukkit.block.TileState) location.getState();
                        tile.getPersistentDataContainer().remove(key);
                        require(tile.update(false, false), "Could not clean disposable cargo marker");
                    }
                }
            }
            // Plain Cargo only admits vanilla storage with unrestricted slots.
            // Furnaces, brewing stands and hoppers require separate explicit
            // slot adapters; they cannot be treated as 9/27-slot chests.
            Block auxiliary = source.getRelative(BlockFace.SOUTH);
            require(auxiliary.getType().isAir(), "Cargo slot-policy fixture would overwrite a block");
            try {
                for (Material special : new Material[]{Material.FURNACE, Material.HOPPER,
                        Material.BREWING_STAND}) {
                    auxiliary.setType(special, false);
                    Inventory specialInventory =
                            ((org.bukkit.block.Container) auxiliary.getState()).getInventory();
                    require(CargoTransferPlanner.prepare(from, specialInventory, 8, nativeItem, 1)
                                    .status() == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                            CargoTransferPlanner.prepare(specialInventory, to, 0, nativeItem, 1)
                                    .status() == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                            Arrays.equals(once, snapshot(from)) && to.isEmpty() &&
                            specialInventory.isEmpty(),
                            "Specialized inventory was admitted into unrestricted Cargo: " + special);
                }
                // Allowed storage types keep their ordinary one-slot planner
                // behavior without enabling any automatic cargo work.
                for (Material ordinary : new Material[]{Material.BARREL,
                        Material.TRAPPED_CHEST, Material.DROPPER}) {
                    auxiliary.setType(ordinary, false);
                    Inventory ordinaryInventory =
                            ((org.bukkit.block.Container) auxiliary.getState()).getInventory();
                    var ordinaryPlan = CargoTransferPlanner.prepare(from, ordinaryInventory, 8, nativeItem, 1);
                    require(ordinaryPlan.status() == CargoTransferPlanner.Status.READY &&
                            CargoTransferPlanner.endpointsRemainAdmitted(ordinaryPlan.transfer()) &&
                            CargoTransferPlanner.revalidateBefore(ordinaryPlan.transfer()) &&
                            ordinaryInventory.isEmpty() &&
                            Arrays.equals(once, snapshot(from)),
                            "Plain storage container unexpectedly denied: " + ordinary);
                    if (ordinary == Material.BARREL) {
                        auxiliary.setType(Material.DROPPER, false);
                        require(!CargoTransferPlanner.endpointsRemainAdmitted(ordinaryPlan.transfer()) &&
                                !CargoTransferPlanner.revalidateBefore(ordinaryPlan.transfer()),
                                "Changing a Cargo endpoint's block type retained stale admission");
                    }
                }
            } finally {
                if (auxiliary.getState() instanceof org.bukkit.block.Container container)
                    container.getInventory().clear();
                auxiliary.setType(Material.AIR, false);
            }
            // Unknown third-party ownership PDC is not a Cargo authorization.
            // Neither source nor destination may be adopted or rewritten.
            var foreignKey = new NamespacedKey("otherplugin", "container_claim");
            for (Block ownedBlock : new Block[]{source, target}) {
                var tile = (org.bukkit.block.TileState) ownedBlock.getState();
                tile.getPersistentDataContainer().set(foreignKey, PersistentDataType.STRING, "foreign");
                require(tile.update(false, false), "Stage foreign Cargo ownership");
                try {
                    require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1)
                                    .status() == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                            Arrays.equals(once, snapshot(from)) && to.isEmpty() &&
                            "foreign".equals(((org.bukkit.block.TileState) ownedBlock.getState())
                                    .getPersistentDataContainer().get(foreignKey, PersistentDataType.STRING)),
                            "Cargo adopted or modified third-party container ownership");
                } finally {
                    var clean = (org.bukkit.block.TileState) ownedBlock.getState();
                    clean.getPersistentDataContainer().remove(foreignKey);
                    require(clean.update(false, false), "Restore foreign Cargo fixture");
                }
            }
            // A vanilla lock is access control even without any tile PDC.
            // Stage the lock on each endpoint independently, then prove that
            // refusing it neither changes items nor removes the lock.
            for (Block lockedBlock : new Block[]{source, target}) {
                var locked = (org.bukkit.block.Container) lockedBlock.getState();
                locked.setLockItem(ItemStack.of(Material.STICK));
                require(locked.update(false, false), "Stage Cargo lock");
                try {
                    require(((org.bukkit.block.Container) lockedBlock.getState()).isLocked(),
                            "Cargo fixture did not install a real lock");
                    require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1)
                                    .status() == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                            ((org.bukkit.block.Container) lockedBlock.getState()).isLocked() &&
                            Arrays.equals(once, snapshot(from)) && to.isEmpty(),
                            "Cargo bypassed or removed a vanilla lock");
                } finally {
                    var unlocked = (org.bukkit.block.Container) lockedBlock.getState();
                    unlocked.setLockItem(null);
                    require(unlocked.update(false, false), "Restore Cargo lock fixture");
                }
            }
            // A pending loot table may generate items when inventory contents
            // are queried. Capture the handle before installing the table, and
            // inspect only tile metadata until the fixture explicitly clears it.
            require(auxiliary.getType().isAir(), "Loot fixture would overwrite a block");
            auxiliary.setType(Material.CHEST, false);
            var lootChest = (Chest) auxiliary.getState();
            Inventory lootInventory = lootChest.getBlockInventory();
            var lootTable = org.bukkit.loot.LootTables.SIMPLE_DUNGEON.getLootTable();
            final long lootSeed = 38491L;
            try {
                lootChest.setLootTable(lootTable, lootSeed);
                require(lootChest.update(false, false), "Stage Cargo loot table");
                require(CargoTransferPlanner.prepare(lootInventory, to, 0, nativeItem, 1)
                                .status() == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE,
                        "Cargo read an ungenerated loot source");
                var evidence = (Chest) auxiliary.getState();
                require(lootTable.equals(evidence.getLootTable()) && evidence.getSeed() == lootSeed,
                        "Cargo source probe consumed or changed loot evidence");
                require(CargoTransferPlanner.prepare(from, lootInventory, 8, nativeItem, 1)
                                .status() == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE,
                        "Cargo planned output into an ungenerated loot destination");
                evidence = (Chest) auxiliary.getState();
                require(lootTable.equals(evidence.getLootTable()) && evidence.getSeed() == lootSeed &&
                        Arrays.equals(once, snapshot(from)) && to.isEmpty(),
                        "Cargo destination probe changed loot or unrelated inventories");
            } finally {
                var cleanLoot = (Chest) auxiliary.getState();
                cleanLoot.clearLootTable();
                require(cleanLoot.update(false, false), "Clear disposable Cargo loot fixture");
                lootInventory.clear();
                auxiliary.setType(Material.AIR, false);
            }
            require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1)
                            .status() == CargoTransferPlanner.Status.READY,
                    "Ordinary Cargo did not recover after lock/loot test cleanup");
            logger.info("SLIMEWORKS_NATIVE_CARGO_STORAGE_POLICY_PASS");
            // Unknown native Output Chest schema/installation markers are
            // owned evidence too; Cargo must not silently adopt their tiles.
            for (String keyName : new String[]{"output_chest_block_schema",
                    "output_chest_installation_v1"}) {
                var key = new NamespacedKey("slimeworks", keyName);
                Chest tile = (Chest) target.getState();
                tile.getPersistentDataContainer().set(key, PersistentDataType.STRING, "opaque-chest");
                require(tile.update(false, false), "Could not stage Output Chest evidence");
                try {
                    require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1).status()
                                    == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                            "opaque-chest".equals(((Chest) target.getState())
                                    .getPersistentDataContainer().get(key, PersistentDataType.STRING)) &&
                            to.isEmpty(),
                            "Cargo adopted an unresolved native Output Chest installation");
                } finally {
                    Chest clean = (Chest) target.getState();
                    clean.getPersistentDataContainer().remove(key);
                    require(clean.update(false, false), "Could not clean native chest marker");
                }
            }
            // A double-chest half (even an orphan one) is not a safe bounded
            // target. Never select a combined or malformed partner inventory.
            var originalData = (org.bukkit.block.data.type.Chest) target.getBlockData();
            var half = (org.bukkit.block.data.type.Chest) target.getBlockData();
            half.setType(org.bukkit.block.data.type.Chest.Type.LEFT);
            target.setBlockData(half, false);
            try {
                require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1).status()
                                == CargoTransferPlanner.Status.SOURCE_UNAVAILABLE,
                        "Cargo planned output into an unsupported double-chest half");
            } finally {
                target.setBlockData(originalData, false);
            }

            var forAsync = CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1);
            require(forAsync.status() == CargoTransferPlanner.Status.READY,
                    "Off-thread Cargo revalidation fixture lacks an admitted proposal");
            var async = new FutureTask<>(() ->
                    CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1).status() ==
                            CargoTransferPlanner.Status.SOURCE_UNAVAILABLE &&
                    !CargoTransferPlanner.endpointsRemainAdmitted(forAsync.transfer()) &&
                    !CargoTransferPlanner.revalidateBefore(forAsync.transfer()) &&
                    CargoTransferFingerprint.capture(forAsync.transfer()) == null);
            Thread thread = Thread.ofVirtual().start(async);
            try {
                require(async.get(3, TimeUnit.SECONDS),
                        "Off-thread cargo proposal or revalidation accessed Bukkit inventories");
            } catch (Exception failure) {
                throw new AssertionError("Off-thread Cargo planner did not fail closed", failure);
            } finally {
                thread.interrupt();
            }
            require(CargoTransferPlanner.prepare(from, to, 8, nativeItem, 1).status()
                            == CargoTransferPlanner.Status.READY &&
                    to.isEmpty() && Arrays.equals(once, snapshot(from)),
                    "Clean Cargo planning did not recover after test-only ownership cleanup");
        } finally {
            from.clear();
            to.clear();
            source.setType(Material.AIR, false);
            target.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_CARGO_REVALIDATION_PASS "
                + "(fresh, forged, edited, owned, replaced-type, replayed, async)");
        logger.info("SLIMEWORKS_NATIVE_CARGO_PLANNER_PASS "
                + "(genuine native identity, source/output conservation, blocked/stale/owned/async refusal)");
    }

    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(x -> x == null ? null : x.clone())
                .toArray(ItemStack[]::new);
    }

    private static void require(boolean okay, String explanation) {
        if (!okay) throw new AssertionError(explanation);
    }
}
