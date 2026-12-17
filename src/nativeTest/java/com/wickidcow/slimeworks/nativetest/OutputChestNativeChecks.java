package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.ExternalInventoryCommit;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.OutputChestItem;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.logging.Logger;

import static com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome.*;

/**
 * CI-only native Paper tests. Isolated temporary blocks are removed; the test
 * world never runs machine tick scans or force-loads chunks in production.
 */
final class OutputChestNativeChecks {
    // Positive and restart fixtures must not depend on incidental neighbor loading.
    // The explicit unknown-neighbor proxy below still exercises the boundary.
    private static final int FIRST_X = 34, FIRST_Z = 34;
    private static final int SAVED_X = 290, SAVED_Z = 290;

    private OutputChestNativeChecks() {}

    static void runFirstBoot(World world, SlimeworksItems items, JavaPlugin addon, Logger log) {
        OutputChestSupport chests = new OutputChestSupport(addon, items);
        EnhancedCraftingListener machine = new EnhancedCraftingListener(items, log, chests);
        int y = world.getMinHeight() + 24;

        Block table = world.getBlockAt(FIRST_X, y, FIRST_Z);
        Block dispenser = table.getRelative(BlockFace.DOWN);
        Block nativeChest = dispenser.getRelative(BlockFace.EAST);
        Block vanillaChest = dispenser.getRelative(BlockFace.NORTH);

        table.setType(Material.CRAFTING_TABLE, false);
        dispenser.setType(Material.DISPENSER, false);
        nativeChest.setType(Material.CHEST, false);
        vanillaChest.setType(Material.CHEST, false);
        Inventory inputs = ((Dispenser) dispenser.getState()).getInventory();
        Inventory outputs = ((Chest) nativeChest.getState()).getInventory();
        Inventory vanilla = ((Chest) vanillaChest.getState()).getInventory();

        try {
            require(RebarItem.isRebarItem(items.outputChest(), OutputChestItem.class),
                    "Native Output Chest must be a VanillaBlockItem to allow real-player placement");

            ItemStack fake = ItemStack.of(Material.CHEST);
            fake.editMeta(meta -> meta.displayName(
                    net.kyori.adventure.text.Component.text("Output Chest")));
            require(!chests.markPlacedBlock(nativeChest, fake),
                    "A renamed vanilla Chest cannot create an output marker");
            require(chests.findNearby(dispenser) == null,
                    "Unmarked ordinary chests must not intercept machine outputs");

            // Simulate the actual Bukkit placement callback instead of
            // bypassing it through a helper; the placed item has native PDC.
            Player synthetic = proxyPlayer();
            var foreign = new org.bukkit.NamespacedKey("otherplugin", "chest_owner");
            outputs.setItem(0, ItemStack.of(Material.DIRT, 3));
            ItemStack[] filledBefore = snapshot(outputs);
            require(!chests.markPlacedBlock(nativeChest, items.outputChest()),
                    "Occupied ordinary chest was adopted as a new native Output Chest");
            BlockPlaceEvent occupiedPlace = new BlockPlaceEvent(nativeChest, nativeChest.getState(),
                    dispenser, items.outputChest(), synthetic, true);
            chests.onPlace(occupiedPlace);
            require(occupiedPlace.isCancelled() &&
                    Arrays.equals(filledBefore, snapshot(outputs)) &&
                    !chests.hasNativeMarker(nativeChest.getState()),
                    "Occupied placement overwrote items or installed a native marker");
            outputs.clear();

            Chest tagged = (Chest) nativeChest.getState();
            tagged.getPersistentDataContainer().set(foreign,
                    org.bukkit.persistence.PersistentDataType.STRING, "unrelated-owner");
            require(tagged.update(false, false), "Stage third-party chest evidence");
            require(!chests.markPlacedBlock(nativeChest, items.outputChest()),
                    "Foreign-tagged ordinary chest was adopted");
            BlockPlaceEvent taggedPlace = new BlockPlaceEvent(nativeChest, nativeChest.getState(),
                    dispenser, items.outputChest(), synthetic, true);
            chests.onPlace(taggedPlace);
            tagged = (Chest) nativeChest.getState();
            require(taggedPlace.isCancelled() && !chests.hasNativeMarker(tagged) &&
                    "unrelated-owner".equals(tagged.getPersistentDataContainer().get(foreign,
                            org.bukkit.persistence.PersistentDataType.STRING)) &&
                    outputs.isEmpty(), "Native placement modified foreign chest evidence");
            tagged.getPersistentDataContainer().remove(foreign);
            require(tagged.update(false, false), "Restore pristine chest fixture");

            var itemSchema = new org.bukkit.NamespacedKey("slimeworks", "item_schema_version");
            var tileSchema = new org.bukkit.NamespacedKey("slimeworks", "output_chest_block_schema");
            for (int version : new int[]{0, 2}) {
                ItemStack altered = items.outputChest();
                altered.editMeta(meta -> meta.getPersistentDataContainer().set(itemSchema,
                        org.bukkit.persistence.PersistentDataType.INTEGER, version));
                require(RebarItem.isRebarItem(altered, items.outputChestKey()), "Fixture must retain Rebar ID");
                require(!chests.markPlacedBlock(nativeChest, altered), "Unsupported item schema accepted");
                BlockPlaceEvent rejected = new BlockPlaceEvent(nativeChest, nativeChest.getState(),
                        dispenser, altered, synthetic, true);
                chests.onPlace(rejected);
                require(rejected.isCancelled() && !chests.hasNativeMarker(nativeChest.getState()),
                        "Unsupported item schema must cancel placement without marking");
            }
            Chest unknown = (Chest) nativeChest.getState();
            unknown.getPersistentDataContainer().set(tileSchema, org.bukkit.persistence.PersistentDataType.INTEGER, 2);
            require(unknown.update(false, false), "Stage unsupported tile schema");
            require(!chests.markPlacedBlock(nativeChest, items.outputChest()) &&
                    chests.findNearby(dispenser) == null, "Unknown tile version must not be downgraded or routed");
            unknown = (Chest) nativeChest.getState();
            require(Integer.valueOf(2).equals(unknown.getPersistentDataContainer().get(tileSchema,
                    org.bukkit.persistence.PersistentDataType.INTEGER)), "Unsupported marker changed");
            unknown.getPersistentDataContainer().set(tileSchema,
                    org.bukkit.persistence.PersistentDataType.STRING, "future-schema");
            require(unknown.update(false, false), "Stage wrong-type chest marker");
            require(!chests.hasNativeMarker(nativeChest.getState()) &&
                    !chests.isNativeChest(nativeChest.getState()) &&
                    chests.findNearby(dispenser) == null, "Wrong-type marker must not route");
            require(!chests.markPlacedBlock(nativeChest, items.outputChest()),
                    "Wrong-type chest marker must not be overwritten");
            BlockPlaceEvent wrongType = new BlockPlaceEvent(nativeChest, nativeChest.getState(),
                    dispenser, items.outputChest(), synthetic, true);
            chests.onPlace(wrongType);
            require(wrongType.isCancelled(), "Wrong-type chest marker must cancel native placement");
            unknown = (Chest) nativeChest.getState();
            require("future-schema".equals(unknown.getPersistentDataContainer().get(tileSchema,
                    org.bukkit.persistence.PersistentDataType.STRING)), "Wrong-type marker changed");
            unknown.getPersistentDataContainer().remove(tileSchema);
            require(unknown.update(false, false), "Restore clean fixture");
            // Placement must inspect the pre-placement BlockState, not just
            // the new unmarked tile. Keep the original snapshot's opaque PDC.
            var poweredKeys = List.of(
                    new org.bukkit.NamespacedKey("slimeworks", "powered_installation_v1"),
                    new org.bukkit.NamespacedKey("slimeworks", "powered_intake_claim_v1"));
            var installation = new org.bukkit.NamespacedKey("slimeworks", "output_chest_installation_v1");
            var replacementKeys = new ArrayList<>(poweredKeys);
            replacementKeys.add(tileSchema);
            replacementKeys.add(installation);
            for (var ownerKey : replacementKeys) {
                Chest old = (Chest) nativeChest.getState();
                old.getPersistentDataContainer().set(ownerKey,
                        org.bukkit.persistence.PersistentDataType.STRING, "old-owner");
                require(old.update(false, false), "Stage pre-placement opaque owner");
                Chest replacedSnapshot = (Chest) nativeChest.getState();
                Chest newlyPlaced = (Chest) nativeChest.getState();
                newlyPlaced.getPersistentDataContainer().remove(ownerKey);
                require(newlyPlaced.update(false, false), "Stage clean post-placement tile");
                for (ItemStack incoming : List.of(items.outputChest(), ItemStack.of(Material.CHEST))) {
                    BlockPlaceEvent guardedPlace = new BlockPlaceEvent(nativeChest, replacedSnapshot,
                            dispenser, incoming, synthetic, true);
                    chests.onPlace(guardedPlace);
                    Chest live = (Chest) nativeChest.getState();
                    require(guardedPlace.isCancelled() &&
                            !live.getPersistentDataContainer().has(ownerKey) &&
                            !live.getPersistentDataContainer().has(tileSchema) &&
                            !live.getPersistentDataContainer().has(installation),
                            "Incoming chest bypassed protected replaced-state evidence: " + ownerKey);
                    require("old-owner".equals(replacedSnapshot.getPersistentDataContainer().get(ownerKey,
                            org.bukkit.persistence.PersistentDataType.STRING)),
                            "Protected replaced-state snapshot was modified");
                }
            }
            // A fully valid old native installation is equally protected.
            require(chests.markPlacedBlock(nativeChest, items.outputChest()), "Stage valid old installation");
            Chest oldNative = (Chest) nativeChest.getState();
            String oldId = oldNative.getPersistentDataContainer().get(installation,
                    org.bukkit.persistence.PersistentDataType.STRING);
            require(oldId != null, "Fixture old native identity missing");
            Chest clean = (Chest) nativeChest.getState();
            clean.getPersistentDataContainer().remove(tileSchema);
            clean.getPersistentDataContainer().remove(installation);
            require(clean.update(false, false), "Stage clean replacement of native tile");
            for (ItemStack incoming : List.of(items.outputChest(), ItemStack.of(Material.CHEST))) {
                BlockPlaceEvent rejected = new BlockPlaceEvent(nativeChest, oldNative,
                        dispenser, incoming, synthetic, true);
                chests.onPlace(rejected);
                Chest live = (Chest) nativeChest.getState();
                require(rejected.isCancelled() && !live.getPersistentDataContainer().has(tileSchema) &&
                        !live.getPersistentDataContainer().has(installation) &&
                        oldId.equals(oldNative.getPersistentDataContainer().get(installation,
                                org.bukkit.persistence.PersistentDataType.STRING)) &&
                        chests.isNativeChest(oldNative),
                        "Valid old native installation was bypassed or rewritten");
            }
            BlockPlaceEvent ordinaryPlace = new BlockPlaceEvent(nativeChest, nativeChest.getState(),
                    dispenser, ItemStack.of(Material.CHEST), synthetic, true);
            chests.onPlace(ordinaryPlace);
            require(!ordinaryPlace.isCancelled() && !chests.hasNativeMarker(nativeChest.getState()),
                    "Clean ordinary chest placement must remain allowed");
            BlockPlaceEvent placed = new BlockPlaceEvent(nativeChest,
                    nativeChest.getState(), dispenser, items.outputChest(), synthetic, true);
            chests.onPlace(placed);
            require(chests.isNativeChest(nativeChest.getState()),
                    "Native block-placement event did not persist the Output Chest marker");

            // During a real survival break Bukkit calculates one vanilla chest
            // drop and fires BlockDropItemEvent. Only that drop may be replaced.
            Item rawChestDrop = world.dropItem(nativeChest.getLocation().add(0.5, 0.5, 0.5),
                    ItemStack.of(Material.CHEST));
            try {
                BlockDropItemEvent dropEvent = new BlockDropItemEvent(nativeChest,
                        nativeChest.getState(), synthetic,
                        new ArrayList<>(List.of(rawChestDrop)));
                chests.onDrop(dropEvent);
                require(RebarItem.isRebarItem(rawChestDrop.getItemStack(), items.outputChestKey()),
                        "Survival chest drop must retain native Output Chest item identity");
                require(rawChestDrop.getItemStack().getAmount() == 1,
                        "Output Chest drop must remain exactly one item");
            } finally {
                rawChestDrop.remove();
            }

            // A doubly tagged chest must not manufacture a clean native
            // Output Chest on drop while powered ownership is unresolved.
            for (var poweredKey : poweredKeys) {
                Chest owned = (Chest) nativeChest.getState();
                owned.getPersistentDataContainer().set(poweredKey,
                        org.bukkit.persistence.PersistentDataType.STRING, "opaque-owner");
                require(owned.update(false, false), "Stage powered-owned native drop");
                Item guardedDrop = world.dropItem(nativeChest.getLocation().add(0.5, 0.5, 0.5),
                        ItemStack.of(Material.CHEST));
                try {
                    chests.onDrop(new BlockDropItemEvent(nativeChest, nativeChest.getState(), synthetic,
                            new ArrayList<>(List.of(guardedDrop))));
                    require(ItemStack.of(Material.CHEST).equals(guardedDrop.getItemStack()),
                            "Powered-owned tile minted a clean native Output Chest drop");
                    Chest stillOwned = (Chest) nativeChest.getState();
                    require(chests.hasNativeMarker(stillOwned) && !chests.isNativeChest(stillOwned) &&
                            "opaque-owner".equals(stillOwned.getPersistentDataContainer().get(poweredKey,
                                    org.bukkit.persistence.PersistentDataType.STRING)),
                            "Native marker or powered ownership was changed by drop handling");
                } finally {
                    guardedDrop.remove();
                    Chest restore = (Chest) nativeChest.getState();
                    restore.getPersistentDataContainer().remove(poweredKey);
                    require(restore.update(false, false), "Restore ordinary native Output Chest");
                }
                require(chests.isNativeChest(nativeChest.getState()),
                        "Ordinary Output Chest did not recover after ownership cleanup");
            }

            // Other plugins may modify the drop or combine several chests.
            // Do not rewrite those stacks or change their quantities.
            ItemStack modified = ItemStack.of(Material.CHEST);
            modified.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Other plugin chest")));
            for (ItemStack expected : List.of(modified, ItemStack.of(Material.CHEST, 2))) {
                Item entity = world.dropItem(nativeChest.getLocation().add(0.5, 0.5, 0.5), expected.clone());
                try {
                    chests.onDrop(new BlockDropItemEvent(nativeChest, nativeChest.getState(), synthetic,
                            new ArrayList<>(List.of(entity))));
                    require(expected.equals(entity.getItemStack()), "Modified or multi-item drop was rewritten");
                } finally {
                    entity.remove();
                }
            }

            Item vanillaDrop = world.dropItem(vanillaChest.getLocation().add(0.5, 0.5, 0.5),
                    ItemStack.of(Material.CHEST));
            try {
                chests.onDrop(new BlockDropItemEvent(vanillaChest,
                        vanillaChest.getState(), synthetic,
                        new ArrayList<>(List.of(vanillaDrop))));
                require(!RebarItem.isRebarItem(vanillaDrop.getItemStack()),
                        "Vanilla chest drop must not be converted to Slimeworks Output Chest");
            } finally {
                vanillaDrop.remove();
            }
            require(chests.findNearby(dispenser) != null,
                    "Four-side loaded-neighbor detection must find the native Output Chest");

            checkUnsupportedRoutes(items, chests, machine, table, dispenser,
                    nativeChest, vanillaChest, inputs, outputs, vanilla, log);

            fill(inputs, 2);
            require(machine.craft(table) == CRAFTED, "First Gold Pan should enter Output Chest");
            require(countGold(outputs, items) == 1, "Output Chest must contain exactly one native Gold Pan");
            require(countGold(inputs, items) == 0, "Dispenser cannot duplicate external output");
            require(vanilla.isEmpty(), "Unmarked vanilla chest must remain untouched");
            for (int i = 0; i < 6; i++) {
                require(inputs.getItem(i).getAmount() == 1,
                        "First output craft must consume one unit of each input");
            }

            require(machine.craft(table) == CRAFTED,
                    "Second craft must stack another Gold Pan in the Output Chest");
            require(countGold(outputs, items) == 2, "Output Chest should contain exactly two Gold Pans");
            require(machine.craft(table) == PATTERN_MISMATCH,
                    "Third craft with zero inputs must not create a free Gold Pan");

            // Unknown earlier neighbor must block rather than select the known east chest.
            checkUnknownRoutes(world, items, chests, machine, table, dispenser, nativeChest, inputs, outputs, log);

            checkManualCapacityDrift(dispenser, nativeChest, inputs, outputs, chests, log);
            log.info("SLIMEWORKS_NATIVE_MANUAL_CAPACITY_DRIFT_PASS");
            checkOwnershipDriftDuringDebit(dispenser, nativeChest, inputs, outputs, chests, log);

            // Full adjacent chest must block without silently falling back.
            outputs.clear();
            for (int i = 0; i < outputs.getSize(); i++) {
                outputs.setItem(i, ItemStack.of(Material.DIRT, 64));
            }
            fill(inputs, 2);
            ItemStack[] before = snapshot(inputs);
            ItemStack[] chestBefore = snapshot(outputs);
            require(machine.craft(table) == OUTPUT_BLOCKED, "Full Output Chest must block crafting");
            require(Arrays.equals(before, snapshot(inputs)),
                    "Blocked chest must not consume any ingredients");
            require(Arrays.equals(chestBefore, snapshot(outputs)),
                    "Blocked chest must not mutate destination contents");

            // Removing the native marker restores normal Dispenser output,
            // even when there is a vanilla chest next to the machine.
            nativeChest.setType(Material.AIR, false);
            fill(inputs, 1);
            require(chests.findNearby(dispenser) == null, "No native chest remains");
            require(machine.craft(table) == CRAFTED, "No Output Chest: use Dispenser normally");
            require(countGold(inputs, items) == 1, "Gold Pan must now remain in Dispenser");
            require(vanilla.isEmpty(), "Ordinary vanilla chest never routes output");
        } finally {
            inputs.clear();
            outputs.clear();
            vanilla.clear();
            nativeChest.setType(Material.AIR, false);
            vanillaChest.setType(Material.AIR, false);
            dispenser.setType(Material.AIR, false);
            table.setType(Material.AIR, false);
        }

        checkInstallationIdentity(world, items, chests, y, log);
        checkMergePlacement(world, items, chests, y);
        checkPhysicalAlias(world, y, log);
        log.info("SLIMEWORKS_PHYSICAL_INVENTORY_ALIAS_PASS");

        // Stage PDC chest marker on a remote chunk, intentionally unmodified
        // until after full Paper shutdown and restart in the test harness.
        Block savedTable = world.getBlockAt(SAVED_X, y, SAVED_Z);
        Block savedDispenser = savedTable.getRelative(BlockFace.DOWN);
        Block savedChest = savedDispenser.getRelative(BlockFace.EAST);
        savedTable.setType(Material.CRAFTING_TABLE, false);
        savedDispenser.setType(Material.DISPENSER, false);
        savedChest.setType(Material.CHEST, false);
        require(chests.markPlacedBlock(savedChest, items.outputChest()),
                "Failed to stage native Output Chest marker for restart");
        require(chests.isNativeChest(savedChest.getState()), "Staged marker missing");
    }

    static void runSecondBoot(World world, SlimeworksItems items, JavaPlugin addon, Logger log) {
        OutputChestSupport chests = new OutputChestSupport(addon, items);
        EnhancedCraftingListener machine = new EnhancedCraftingListener(items, log, chests);
        int y = world.getMinHeight() + 24;
        Block table = world.getBlockAt(SAVED_X, y, SAVED_Z);
        Block dispenser = table.getRelative(BlockFace.DOWN);
        Block chestBlock = dispenser.getRelative(BlockFace.EAST);
        require(table.getType() == Material.CRAFTING_TABLE &&
                dispenser.getType() == Material.DISPENSER &&
                chestBlock.getType() == Material.CHEST,
                "Output Chest multiblock layout must survive restart");
        require(chests.isNativeChest(chestBlock.getState()),
                "Native Output Chest PDC marker must survive full server restart");
        var installation = new org.bukkit.NamespacedKey("slimeworks", "output_chest_installation_v1");
        String savedId = ((Chest) chestBlock.getState()).getPersistentDataContainer().get(
                installation, org.bukkit.persistence.PersistentDataType.STRING);
        require(savedId != null && java.util.UUID.fromString(savedId).toString().equals(savedId),
                "Output Chest installation evidence missing after restart");
        require(chests.markPlacedBlock(chestBlock, items.outputChest()) &&
                savedId.equals(((Chest) chestBlock.getState()).getPersistentDataContainer().get(
                        installation, org.bukkit.persistence.PersistentDataType.STRING)),
                "Existing placement must not regenerate installation identity");
        Inventory inputs = ((Dispenser) dispenser.getState()).getInventory();
        Inventory outputs = ((Chest) chestBlock.getState()).getInventory();
        try {
            fill(inputs, 1);
            require(machine.craft(table) == CRAFTED,
                    "Output Chest must still receive machine items after restart");
            require(countGold(outputs, items) == 1,
                    "Exactly one native item in restored Output Chest");
            require(countGold(inputs, items) == 0,
                    "No duplicate in source after restored Output Chest craft");
        } finally {
            inputs.clear();
            outputs.clear();
            chestBlock.setType(Material.AIR, false);
            dispenser.setType(Material.AIR, false);
            table.setType(Material.AIR, false);
        }
    }

    /** Real tile replacement at the same coordinates during a randomized preflight. */
    private static void checkInstallationIdentity(World world, SlimeworksItems items,
                                                  OutputChestSupport chests, int y, Logger log) {
        Block anchor = world.getBlockAt(FIRST_X, y - 1, FIRST_Z);
        Block destination = anchor.getRelative(BlockFace.EAST);
        var schema = new org.bukkit.NamespacedKey("slimeworks", "output_chest_block_schema");
        var installation = new org.bukkit.NamespacedKey("slimeworks", "output_chest_installation_v1");
        var string = org.bukkit.persistence.PersistentDataType.STRING;
        var integer = org.bukkit.persistence.PersistentDataType.INTEGER;
        anchor.setType(Material.DISPENSER, false);
        destination.setType(Material.CHEST, false);
        Inventory inputs = ((Dispenser) anchor.getState()).getInventory();
        try {
            // Explicitly preserve existing native schema-only tiles, without
            // backfilling their identity during routing or idempotent marking.
            Chest old = (Chest) destination.getState();
            old.getPersistentDataContainer().set(schema, integer, 1);
            require(old.update(false, false), "Stage existing schema-only Output Chest");
            require(chests.markPlacedBlock(destination, items.outputChest()) &&
                    chests.resolveNearby(anchor).chest() != null &&
                    !((Chest) destination.getState()).getPersistentDataContainer().has(installation),
                    "Existing Output Chest was implicitly migrated");
            destination.setType(Material.AIR, false);
            destination.setType(Material.CHEST, false);
            require(chests.markPlacedBlock(destination, items.outputChest()), "Mark fresh Output Chest");
            Chest first = (Chest) destination.getState();
            String id = first.getPersistentDataContainer().get(installation, string);
            require(id != null && java.util.UUID.fromString(id).toString().equals(id),
                    "Fresh Output Chest has no canonical installation ID");
            var selected = chests.resolveNearby(anchor);
            require(chests.routeStillMatches(anchor, selected), "Unchanged installation not accepted");

            inputs.setItem(0, ItemStack.of(Material.STONE, 2));
            first.getBlockInventory().setItem(0, ItemStack.of(Material.DIRT, 3));
            ItemStack[] inputBefore = snapshot(inputs), outputBefore = snapshot(first.getBlockInventory());
            var match = (java.util.function.Predicate<ItemStack>) stack -> stack.isSimilar(ItemStack.of(Material.STONE));
            var output = ItemStack.of(Material.BOWL);
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            var status = com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, match,
                    List.of(output), () -> {
                        calls.incrementAndGet();
                        destination.setType(Material.AIR, false);
                        destination.setType(Material.CHEST, false);
                        require(chests.markPlacedBlock(destination, items.outputChest()), "Mark replacement");
                        ((Chest) destination.getState()).getBlockInventory().setContents(outputBefore);
                        return 0;
                    }, chests, log);
            Chest replacement = (Chest) destination.getState();
            String replacementId = replacement.getPersistentDataContainer().get(installation, string);
            require(replacementId != null && !id.equals(replacementId) && !chests.routeStillMatches(anchor, selected),
                    "Identical replacement was treated as the same installation");
            require(status == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED &&
                    calls.get() == 1 && Arrays.equals(inputBefore, snapshot(inputs)) &&
                    Arrays.equals(outputBefore, snapshot(replacement.getBlockInventory())),
                    "Replacement changed input or output inventory");

            // Unknown or orphan identity must block routing and re-marking.
            replacement.getPersistentDataContainer().set(installation, integer, 7);
            require(replacement.update(false, false), "Stage unsupported installation");
            require(!chests.resolveNearby(anchor).resolved() &&
                    !chests.markPlacedBlock(destination, items.outputChest()), "Wrong-type identity was adopted");
            replacement = (Chest) destination.getState();
            require(Integer.valueOf(7).equals(replacement.getPersistentDataContainer().get(installation, integer)),
                    "Unsupported identity was rewritten");
            replacement.getPersistentDataContainer().set(installation, string, replacementId);
            replacement.getPersistentDataContainer().remove(schema);
            require(replacement.update(false, false), "Stage orphan identity");
            require(!chests.resolveNearby(anchor).resolved() &&
                    !chests.markPlacedBlock(destination, items.outputChest()), "Orphan identity was adopted or bypassed");
            replacement = (Chest) destination.getState();
            require(replacementId.equals(replacement.getPersistentDataContainer().get(installation, string)) &&
                    !replacement.getPersistentDataContainer().has(schema), "Orphan identity changed");
            replacement.getPersistentDataContainer().set(schema, integer, 1);
            require(replacement.update(false, false), "Restore replacement marker");
            require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, match, List.of(output),
                    () -> { calls.incrementAndGet(); return 0; }, chests, log)
                    == com.wickidcow.slimeworks.SingleInputMachine.Status.CRAFTED, "Fresh route cannot recover");
            require(calls.get() == 2 && ItemStack.of(Material.STONE).equals(inputs.getItem(0)) &&
                    ItemStack.of(Material.DIRT, 3).equals(((Chest) destination.getState()).getBlockInventory().getItem(0)) &&
                    output.equals(((Chest) destination.getState()).getBlockInventory().getItem(1)),
                    "Successful retry did not conserve exact quantities");
        } finally {
            inputs.clear();
            if (destination.getState() instanceof Chest chest) chest.getBlockInventory().clear();
            destination.setType(Material.AIR, false);
            anchor.setType(Material.AIR, false);
        }
        log.info("SLIMEWORKS_NATIVE_OUTPUT_INSTALLATION_PASS");
    }

    /** A marked but unsupported chest must not be bypassed as ordinary storage. */
    private static void checkUnsupportedRoutes(SlimeworksItems items, OutputChestSupport chests,
                                               EnhancedCraftingListener machine, Block table, Block dispenser,
                                               Block east, Block north, Inventory inputs, Inventory outputs,
                                               Inventory vanilla, Logger log) {
        var key = new org.bukkit.NamespacedKey("slimeworks", "output_chest_block_schema");
        var integer = org.bukkit.persistence.PersistentDataType.INTEGER;
        var string = org.bukkit.persistence.PersistentDataType.STRING;
        fill(inputs, 2);
        ItemStack[] before = snapshot(inputs), outputBefore = snapshot(outputs), northBefore = snapshot(vanilla);
        var rolls = new java.util.concurrent.atomic.AtomicInteger();
        var matchStone = (java.util.function.Predicate<ItemStack>) stack -> stack.isSimilar(ItemStack.of(Material.STONE));
        var result = ItemStack.of(Material.BOWL);
        // First the only marked chest, then an earlier marked chest ahead of a valid east route.
        for (Block target : List.of(east, north)) {
            for (boolean wrongType : new boolean[]{false, true}) {
                Chest state = (Chest) target.getState();
                if (wrongType) state.getPersistentDataContainer().set(key, string, "future-schema");
                else state.getPersistentDataContainer().set(key, integer, 2);
                require(state.update(false, false), "Stage unsupported output route");
                require(!chests.resolveNearby(dispenser).resolved(),
                        "Unsupported marker must not permit local or later output");
                require(machine.craft(table) == CHANGED, "Unsupported route must block shaped craft");
                require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(dispenser, matchStone,
                        List.of(result), () -> { rolls.incrementAndGet(); return 0; }, chests, log)
                        == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED,
                        "Unsupported route must block randomized processing");
                require(rolls.get() == 0 && Arrays.equals(before, snapshot(inputs)) &&
                        Arrays.equals(outputBefore, snapshot(outputs)) && Arrays.equals(northBefore, snapshot(vanilla)),
                        "Unsupported route drew RNG or changed inventory");
                Chest current = (Chest) target.getState();
                require(wrongType ? "future-schema".equals(current.getPersistentDataContainer().get(key, string))
                                : Integer.valueOf(2).equals(current.getPersistentDataContainer().get(key, integer)),
                        "Unsupported route marker was modified");
            }
            Chest restored = (Chest) target.getState();
            if (target.equals(east)) restored.getPersistentDataContainer().set(key, integer, 1);
            else restored.getPersistentDataContainer().remove(key);
            require(restored.update(false, false), "Restore original output marker");
            var route = chests.resolveNearby(dispenser);
            require(route.resolved() && route.chest() != null && east.equals(route.chest().getBlock()),
                    "Valid east route must recover when unsupported marker is removed");
        }
        // Even malformed powered ownership records must not be adopted,
        // overwritten or bypassed by a manual output route.
        var ownershipKeys = List.of(
                new org.bukkit.NamespacedKey("slimeworks", "powered_installation_v1"),
                new org.bukkit.NamespacedKey("slimeworks", "powered_intake_claim_v1"));
        for (Block target : List.of(east, north)) {
            for (var ownershipKey : ownershipKeys) {
                Chest owned = (Chest) target.getState();
                owned.getPersistentDataContainer().set(ownershipKey, string, "opaque-owner");
                require(owned.update(false, false), "Stage opaque powered ownership");
                require(!chests.markPlacedBlock(target, items.outputChest()),
                        "Owned chest must not be marked");
                require(!chests.resolveNearby(dispenser).resolved(), "Owned chest was bypassed");
                require(machine.craft(table) == CHANGED, "Owned chest permitted shaped craft");
                require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(dispenser, matchStone,
                        List.of(result), () -> { rolls.incrementAndGet(); return 0; }, chests, log)
                        == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED,
                        "Owned chest permitted randomized craft");
                require(rolls.get() == 0 && Arrays.equals(before, snapshot(inputs)) &&
                        Arrays.equals(outputBefore, snapshot(outputs)) && Arrays.equals(northBefore, snapshot(vanilla)),
                        "Owned route changed inventory or drew RNG");
                owned = (Chest) target.getState();
                require("opaque-owner".equals(owned.getPersistentDataContainer().get(ownershipKey, string)),
                        "Ownership record changed");
                require(target.equals(east) == owned.getPersistentDataContainer().has(key),
                        "Output marker changed during refused placement");
                owned.getPersistentDataContainer().remove(ownershipKey);
                require(owned.update(false, false), "Restore ordinary ownership state");
                var recovered = chests.resolveNearby(dispenser);
                require(recovered.resolved() && recovered.chest() != null &&
                        east.equals(recovered.chest().getBlock()), "Route did not recover");
            }
        }
        // Only the north half is a direct neighbor; the west half is
        // diagonal to the dispenser. A marker on either tile must stop the
        // machine, including when the adjacent tile itself is unmarked.
        Block partner = north.getRelative(BlockFace.WEST);
        require(partner.getType().isAir(), "Double route fixture must have empty partner position");
        var original = north.getBlockData();
        try {
            partner.setType(Material.CHEST, false);
            var adjacentData = (org.bukkit.block.data.type.Chest) north.getBlockData();
            var partnerData = (org.bukkit.block.data.type.Chest) partner.getBlockData();
            adjacentData.setFacing(BlockFace.NORTH);
            adjacentData.setType(org.bukkit.block.data.type.Chest.Type.RIGHT);
            partnerData.setFacing(BlockFace.NORTH);
            partnerData.setType(org.bukkit.block.data.type.Chest.Type.LEFT);
            north.setBlockData(adjacentData, false);
            partner.setBlockData(partnerData, false);
            Inventory near = ((Chest) north.getState()).getBlockInventory();
            Inventory far = ((Chest) partner.getState()).getBlockInventory();
            near.setItem(0, ItemStack.of(Material.DIRT, 3));
            far.setItem(0, ItemStack.of(Material.COBBLESTONE, 5));
            ItemStack[] nearBefore = snapshot(near), farBefore = snapshot(far);
            var ordinary = chests.resolveNearby(dispenser);
            require(ordinary.resolved() && ordinary.chest() != null &&
                    east.equals(ordinary.chest().getBlock()), "Unmarked double chest must not intercept output");

            for (Block half : List.of(north, partner)) {
                for (int version : new int[]{1, 2}) {
                    Chest marked = (Chest) half.getState();
                    marked.getPersistentDataContainer().set(key, integer, version);
                    require(marked.update(false, false), "Stage marked double chest");
                    require(!chests.resolveNearby(dispenser).resolved(), "Marked double half was bypassed");
                    require(machine.craft(table) == CHANGED, "Marked double half permitted shaped craft");
                    require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(dispenser, matchStone,
                            List.of(result), () -> { rolls.incrementAndGet(); return 0; }, chests, log)
                            == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED,
                            "Marked double half permitted random craft");
                    require(rolls.get() == 0 && Arrays.equals(before, snapshot(inputs)) &&
                            Arrays.equals(outputBefore, snapshot(outputs)) &&
                            Arrays.equals(nearBefore, snapshot(near)) && Arrays.equals(farBefore, snapshot(far)),
                            "Marked double route changed inventory or drew RNG");
                    marked = (Chest) half.getState();
                    require(Integer.valueOf(version).equals(marked.getPersistentDataContainer().get(key, integer)),
                            "Double half marker changed");
                    marked.getPersistentDataContainer().remove(key);
                    require(marked.update(false, false), "Restore unmarked double half");
                }
            }
            for (var ownershipKey : ownershipKeys) {
                Chest owned = (Chest) partner.getState();
                owned.getPersistentDataContainer().set(ownershipKey, string, "opaque-owner");
                require(owned.update(false, false), "Stage owned diagonal half");
                require(!chests.resolveNearby(dispenser).resolved(), "Owned diagonal half was bypassed");
                require(machine.craft(table) == CHANGED, "Owned diagonal half permitted shaped craft");
                require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(dispenser, matchStone,
                        List.of(result), () -> { rolls.incrementAndGet(); return 0; }, chests, log)
                        == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED,
                        "Owned diagonal half permitted randomized craft");
                require(rolls.get() == 0 && Arrays.equals(before, snapshot(inputs)) &&
                        Arrays.equals(outputBefore, snapshot(outputs)) &&
                        Arrays.equals(nearBefore, snapshot(near)) && Arrays.equals(farBefore, snapshot(far)),
                        "Owned diagonal half changed inventory or drew RNG");
                owned = (Chest) partner.getState();
                require("opaque-owner".equals(owned.getPersistentDataContainer().get(ownershipKey, string)),
                        "Diagonal ownership record changed");
                owned.getPersistentDataContainer().remove(ownershipKey);
                require(owned.update(false, false), "Restore ordinary diagonal half");
            }
            // Even without a marker, a nonreciprocal pair cannot establish
            // that the route is ordinary. Reconnect only after refusal.
            partnerData.setType(org.bukkit.block.data.type.Chest.Type.SINGLE);
            partner.setBlockData(partnerData, false);
            require(!chests.resolveNearby(dispenser).resolved(), "Nonreciprocal double route was bypassed");
            partnerData.setType(org.bukkit.block.data.type.Chest.Type.LEFT);
            partner.setBlockData(partnerData, false);
            var recovered = chests.resolveNearby(dispenser);
            require(recovered.resolved() && recovered.chest() != null &&
                    east.equals(recovered.chest().getBlock()), "Ordinary double route did not recover");
        } finally {
            ((Chest) north.getState()).getBlockInventory().clear();
            ((Chest) partner.getState()).getBlockInventory().clear();
            north.setBlockData(original, false);
            partner.setType(Material.AIR, false);
        }
        log.info("SLIMEWORKS_NATIVE_UNSUPPORTED_OUTPUT_ROUTE_PASS");
    }

    private static void checkUnknownRoutes(World world, SlimeworksItems items,
                                            OutputChestSupport chests, EnhancedCraftingListener machine,
                                            Block table, Block dispenser, Block east, Inventory inputs,
                                            Inventory outputs, Logger log) {
        // No distant block lookup: the proxy only supplies coordinates to a
        // real Paper isChunkLoaded query. Any state access is a test failure.
        require(!world.isChunkLoaded(62500, 62500), "Boundary fixture must be unloaded");
        Block unknown = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world;
                    case "getX", "getZ" -> 1000000;
                    default -> throw new AssertionError("Unloaded block accessed: " + method.getName());
                });
        var unknownFace = new java.util.concurrent.atomic.AtomicReference<>(BlockFace.NORTH);
        Block anchor = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getRelative") && args.length == 1 &&
                            args[0] == unknownFace.get()) return unknown;
                    return method.invoke(dispenser, args);
                });
        Block top = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getRelative") && args.length == 1 &&
                            args[0] == BlockFace.DOWN) return anchor;
                    return method.invoke(table, args);
                });
        fill(inputs, 2);
        ItemStack[] before = snapshot(inputs), outputBefore = snapshot(outputs);
        require(!chests.resolveNearby(anchor).resolved(), "Unknown north cannot select east");
        require(machine.craft(top) == CHANGED, "Unknown route must block shaped crafting");
        var rolls = new java.util.concurrent.atomic.AtomicInteger();
        var matchStone = (java.util.function.Predicate<ItemStack>) stack -> stack.isSimilar(ItemStack.of(Material.STONE));
        var result = ItemStack.of(Material.BOWL);
        require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, matchStone,
                List.of(result), () -> { rolls.incrementAndGet(); return 0; }, chests, log)
                == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED,
                "Unknown route must block shapeless crafting");
        require(rolls.get() == 0, "Unknown route must not draw random outcome");
        require(Arrays.equals(before, snapshot(inputs)) && Arrays.equals(outputBefore, snapshot(outputs)),
                "Unknown route changed either inventory");

        unknownFace.set(BlockFace.SOUTH);
        var selected = chests.resolveNearby(anchor);
        require(selected.resolved() && selected.chest() != null && east.equals(selected.chest().getBlock()),
                "Unknown lower-priority south cannot override known east");
        require(chests.routeStillMatches(anchor, selected), "Known earlier route should remain stable");
        require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, matchStone,
                List.of(result), () -> { rolls.incrementAndGet(); unknownFace.set(BlockFace.NORTH); return 0; },
                chests, log) == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED,
                "Route becoming unknown during roll must block debit and credit");
        require(rolls.get() == 1 && Arrays.equals(before, snapshot(inputs)) &&
                Arrays.equals(outputBefore, snapshot(outputs)), "Stale route modified inventories");
        require(!chests.routeStillMatches(anchor, selected), "Previously selected route must be stale");
        // The held-material path uses the same route contract, but debits player storage.
        Inventory storage = org.bukkit.Bukkit.createInventory(null, 36);
        var player = TableSawNativeChecks.storageProxy(storage);
        storage.setItem(4, ItemStack.of(Material.GRAVEL, 2));
        ItemStack[] heldBefore = snapshot(storage);
        var heldRolls = new java.util.concurrent.atomic.AtomicInteger();
        var reward = ItemStack.of(Material.FLINT);
        var heldStatus = com.wickidcow.slimeworks.HeldMaterialProcessor.process(player,
                storage.getItem(4).clone(), anchor, List.of(reward),
                () -> { heldRolls.incrementAndGet(); return 0; }, () -> true, chests, log, "held boundary fixture");
        require(heldStatus == com.wickidcow.slimeworks.HeldMaterialProcessor.Status.CHANGED &&
                heldRolls.get() == 0 && Arrays.equals(heldBefore, snapshot(storage)) &&
                Arrays.equals(outputBefore, snapshot(outputs)), "Unknown held route drew or changed inventory");
        unknownFace.set(BlockFace.SOUTH);
        heldStatus = com.wickidcow.slimeworks.HeldMaterialProcessor.process(player,
                storage.getItem(4).clone(), anchor, List.of(reward),
                () -> { heldRolls.incrementAndGet(); unknownFace.set(BlockFace.NORTH); return 0; },
                () -> true, chests, log, "held boundary fixture");
        require(heldStatus == com.wickidcow.slimeworks.HeldMaterialProcessor.Status.CHANGED &&
                heldRolls.get() == 1 && Arrays.equals(heldBefore, snapshot(storage)) &&
                Arrays.equals(outputBefore, snapshot(outputs)), "Stale held route changed inventory");
        // A fresh operation may recover when the earlier neighbor is known again.
        unknownFace.set(BlockFace.SOUTH);
        heldStatus = com.wickidcow.slimeworks.HeldMaterialProcessor.process(player,
                storage.getItem(4).clone(), anchor, List.of(reward),
                () -> { heldRolls.incrementAndGet(); return 0; }, () -> true, chests, log, "held boundary fixture");
        ItemStack[] expectedStorage = heldBefore.clone();
        expectedStorage[4] = ItemStack.of(Material.GRAVEL);
        ItemStack[] expectedOutput = outputBefore.clone();
        require(expectedOutput[1] == null, "Expected empty second chest slot for recovery");
        expectedOutput[1] = reward;
        require(heldStatus == com.wickidcow.slimeworks.HeldMaterialProcessor.Status.CRAFTED &&
                heldRolls.get() == 2 && Arrays.equals(expectedStorage, snapshot(storage)) &&
                Arrays.equals(expectedOutput, snapshot(outputs)) && Arrays.equals(before, snapshot(inputs)),
                "Fresh held operation must debit one gravel and deliver one flint only");
        storage.clear();
        // Existing positive and local fallback cases continue below.
    }

    /**
     * Keep real Paper tile inventories, but report a controlled per-wrapper
     * capacity. Paper need not preserve a custom max across fresh wrappers.
     * Only the synchronous callback changes the advertised limit.
     */
    private static void checkManualCapacityDrift(Block dispenser, Block east,
                                                 Inventory inputs, Inventory outputs,
                                                 OutputChestSupport chests, Logger log) {
        var sourceLimit = new java.util.concurrent.atomic.AtomicInteger(64);
        var outputLimit = new java.util.concurrent.atomic.AtomicInteger(64);
        Inventory source = capacityWrapper(inputs, sourceLimit);
        Inventory output = capacityWrapper(outputs, outputLimit);
        Dispenser sourceState = (Dispenser) dispenser.getState();
        Chest outputState = (Chest) east.getState();
        Dispenser wrappedSource = (Dispenser) Proxy.newProxyInstance(Dispenser.class.getClassLoader(),
                new Class<?>[]{Dispenser.class}, (proxy, method, args) ->
                        method.getName().equals("getInventory") ? source : method.invoke(sourceState, args));
        Chest wrappedOutput = (Chest) Proxy.newProxyInstance(Chest.class.getClassLoader(),
                new Class<?>[]{Chest.class}, (proxy, method, args) ->
                        method.getName().equals("getInventory") ? output : method.invoke(outputState, args));
        Block wrappedEast = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (proxy, method, args) ->
                        method.getName().equals("getState") && (args == null || args.length == 0)
                                ? wrappedOutput : method.invoke(east, args));
        Block anchor = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getState") && (args == null || args.length == 0))
                        return wrappedSource;
                    if (method.getName().equals("getRelative") && args != null && args.length == 1 &&
                            args[0] == BlockFace.EAST) return wrappedEast;
                    return method.invoke(dispenser, args);
                });

        inputs.clear();
        outputs.clear();
        inputs.setItem(0, ItemStack.of(Material.STONE, 2));
        var before = snapshot(inputs);
        var outputBefore = snapshot(outputs);
        var rolls = new java.util.concurrent.atomic.AtomicInteger();
        var match = (java.util.function.Predicate<ItemStack>) stack -> stack.isSimilar(ItemStack.of(Material.STONE));
        var rewards = List.of(ItemStack.of(Material.BOWL, 2));
        try {
            for (OutputChestSupport routing : new OutputChestSupport[]{null, chests}) {
                sourceLimit.set(0);
                var invalid = com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, match,
                        rewards, () -> { rolls.incrementAndGet(); return 0; }, routing, log);
                require(invalid == com.wickidcow.slimeworks.SingleInputMachine.Status.INVALID_INVENTORY &&
                        rolls.get() == 0, "Invalid source capacity must refuse before choosing an outcome");
                sourceLimit.set(64);
                var changed = com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, match,
                        rewards, () -> { rolls.incrementAndGet(); sourceLimit.set(1); return 0; }, routing, log);
                require(changed == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED &&
                        rolls.get() == 1, "Late source capacity change must refuse the entire transaction");
                require(Arrays.equals(before, snapshot(inputs)) && Arrays.equals(outputBefore, snapshot(outputs)),
                        "Source capacity drift changed either real tile inventory");
                sourceLimit.set(64);
                rolls.set(0);
            }
            outputLimit.set(0);
            var blocked = com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, match,
                    rewards, () -> { rolls.incrementAndGet(); return 0; }, chests, log);
            require(blocked == com.wickidcow.slimeworks.SingleInputMachine.Status.OUTPUT_BLOCKED &&
                    rolls.get() == 0, "Invalid routed capacity must not select an outcome");
            outputLimit.set(64);
            var changed = com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, match,
                    rewards, () -> { rolls.incrementAndGet(); outputLimit.set(1); return 0; }, chests, log);
            require(changed == com.wickidcow.slimeworks.SingleInputMachine.Status.CHANGED && rolls.get() == 1,
                    "Late routed capacity change must refuse the entire transaction");
            require(Arrays.equals(before, snapshot(inputs)) && Arrays.equals(outputBefore, snapshot(outputs)),
                    "Output capacity drift changed either real tile inventory");

            outputLimit.set(64);
            var recovered = com.wickidcow.slimeworks.SingleInputMachine.processRandom(anchor, match,
                    rewards, () -> { rolls.incrementAndGet(); return 0; }, chests, log);
            require(recovered == com.wickidcow.slimeworks.SingleInputMachine.Status.CRAFTED && rolls.get() == 2,
                    "A fresh routed operation must recover after restoring capacity");
            ItemStack[] expectedInput = before.clone(), expectedOutput = outputBefore.clone();
            expectedInput[0] = ItemStack.of(Material.STONE);
            expectedOutput[0] = ItemStack.of(Material.BOWL, 2);
            require(Arrays.equals(expectedInput, snapshot(inputs)) &&
                    Arrays.equals(expectedOutput, snapshot(outputs)),
                    "Capacity recovery must consume exactly one stone and deliver two bowls only");
        } finally {
            inputs.clear();
            outputs.clear();
        }
    }

    /**
     * Exercise actual manual machine routing while a synchronous setter
     * introduces a new tile claim *after* debit. Identical inventory slots
     * cannot detect ownership drift by themselves.
     */
    private static void checkOwnershipDriftDuringDebit(Block dispenser, Block east,
                                                       Inventory inputs, Inventory outputs,
                                                       OutputChestSupport chests, Logger log) {
        var claim = new org.bukkit.NamespacedKey("slimeworks", "powered_intake_claim_v1");
        var string = org.bukkit.persistence.PersistentDataType.STRING;
        var match = (java.util.function.Predicate<ItemStack>) stack ->
                stack.isSimilar(ItemStack.of(Material.STONE));
        var rewards = List.of(ItemStack.of(Material.BOWL));
        for (boolean sourceBecomesOwned : new boolean[]{false, true}) {
            inputs.clear();
            outputs.clear();
            inputs.setItem(0, ItemStack.of(Material.STONE, 2));
            ItemStack[] before = snapshot(inputs), outputBefore = snapshot(outputs);
            Block affected = sourceBecomesOwned ? dispenser : east;
            var setterCalls = new java.util.concurrent.atomic.AtomicInteger();
            Inventory wrappedInventory = (Inventory) Proxy.newProxyInstance(
                    Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class},
                    (proxy, method, args) -> {
                        if (!method.getName().equals("setContents"))
                            return method.invoke(inputs, args);
                        inputs.setContents((ItemStack[]) args[0]);
                        if (setterCalls.incrementAndGet() == 1) {
                            var tile = (org.bukkit.block.TileState) affected.getState();
                            tile.getPersistentDataContainer().set(claim, string, "late-owner");
                            require(tile.update(false, false), "Stage ownership during source debit");
                        }
                        return null;
                    });
            // Return a FRESH tile snapshot on each getState call so the
            // source ownership check sees the claim introduced during debit.
            Block wrappedAnchor = (Block) Proxy.newProxyInstance(
                    Block.class.getClassLoader(), new Class<?>[]{Block.class},
                    (proxy, method, args) -> {
                        if (!method.getName().equals("getState"))
                            return method.invoke(dispenser, args);
                        Dispenser current = (Dispenser) dispenser.getState();
                        return Proxy.newProxyInstance(Dispenser.class.getClassLoader(),
                                new Class<?>[]{Dispenser.class},
                                (tileProxy, tileMethod, tileArgs) ->
                                        tileMethod.getName().equals("getInventory")
                                                ? wrappedInventory : tileMethod.invoke(current, tileArgs));
                    });
            try {
                var result = com.wickidcow.slimeworks.SingleInputMachine.processRandom(
                        wrappedAnchor, match, rewards, () -> 0, chests, log);
                require(result == com.wickidcow.slimeworks.SingleInputMachine.Status.COMMIT_FAILED,
                        "Late ownership unexpectedly permitted routed output credit");
                ItemStack[] expected = snapshot(inputs);
                require(setterCalls.get() == (sourceBecomesOwned ? 1 : 2) &&
                        Arrays.equals(outputBefore, snapshot(outputs)) &&
                        (sourceBecomesOwned
                                ? ItemStack.of(Material.STONE).equals(expected[0])
                                : Arrays.equals(before, expected)),
                        "Late ownership changed destination or performed an unsafe source refund");
                require("late-owner".equals(((org.bukkit.block.TileState) affected.getState())
                        .getPersistentDataContainer().get(claim, string)),
                        "Failed transaction cleared a foreign powered ownership claim");
            } finally {
                var tile = (org.bukkit.block.TileState) affected.getState();
                tile.getPersistentDataContainer().remove(claim);
                require(tile.update(false, false), "Restore fixture-owned marker");
                inputs.clear();
                outputs.clear();
            }
        }

        // Credit-time ownership drift is ambiguous: the output may already
        // have been written into a now-owned chest. Withhold both refunds.
        inputs.setItem(0, ItemStack.of(Material.STONE, 2));
        ItemStack[] sourceBefore = snapshot(inputs), sourceAfter = snapshot(inputs);
        sourceAfter[0].setAmount(1);
        var selectedRoute = chests.resolveNearby(dispenser);
        require(selectedRoute.resolved() && selectedRoute.chest() != null,
                "Credit drift fixture needs a real native Output Chest");
        var creditSetters = new java.util.concurrent.atomic.AtomicInteger();
        Inventory wrappedOutput = (Inventory) Proxy.newProxyInstance(
                Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("setContents"))
                        return method.invoke(outputs, args);
                    outputs.setContents((ItemStack[]) args[0]);
                    creditSetters.incrementAndGet();
                    var tile = (Chest) east.getState();
                    tile.getPersistentDataContainer().set(claim, string, "credit-owner");
                    require(tile.update(false, false), "Stage owner during output credit");
                    return null;
                });
        var delivery = OutputChestSupport.previewInsertion(wrappedOutput, ItemStack.of(Material.BOWL));
        require(delivery != null, "Credit drift fixture needs output capacity");
        try {
            require(!ExternalInventoryCommit.commit(inputs, sourceBefore, sourceAfter, delivery,
                    log, "native credit-time ownership drift",
                    () -> true, () -> chests.routeStillMatches(dispenser, selectedRoute)),
                    "Late owner was credited without reconciliation");
            require(creditSetters.get() == 1 &&
                    ItemStack.of(Material.STONE).equals(inputs.getItem(0)) &&
                    ItemStack.of(Material.BOWL).equals(outputs.getItem(0)) &&
                    "credit-owner".equals(((Chest) east.getState()).getPersistentDataContainer().get(claim, string)),
                    "Credit-time ambiguity overwrote input/output or owner evidence");
        } finally {
            var tile = (Chest) east.getState();
            tile.getPersistentDataContainer().remove(claim);
            require(tile.update(false, false), "Restore credit-time fixture ownership");
            inputs.clear();
            outputs.clear();
        }

        inputs.setItem(0, ItemStack.of(Material.STONE, 2));
        require(com.wickidcow.slimeworks.SingleInputMachine.processRandom(dispenser, match,
                rewards, () -> 0, chests, log)
                == com.wickidcow.slimeworks.SingleInputMachine.Status.CRAFTED &&
                ItemStack.of(Material.STONE).equals(inputs.getItem(0)) &&
                ItemStack.of(Material.BOWL).equals(outputs.getItem(0)),
                "Fresh ordinary route failed after deliberate fixture claim removal");
        inputs.clear();
        outputs.clear();
        log.info("SLIMEWORKS_NATIVE_ROUTED_OWNERSHIP_DRIFT_PASS");
    }

    private static Inventory capacityWrapper(Inventory inventory,
                                              java.util.concurrent.atomic.AtomicInteger limit) {
        return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class}, (proxy, method, args) ->
                        method.getName().equals("getMaxStackSize") ? limit.get() : method.invoke(inventory, args));
    }

    private static void checkMergePlacement(World world, SlimeworksItems items,
                                            OutputChestSupport chests, int y) {
        Block placed = world.getBlockAt(FIRST_X + 4, y, FIRST_Z + 4);
        BlockFace[] facings = {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};
        Player player = proxyPlayer();
        var marker = new org.bukkit.NamespacedKey("slimeworks", "output_chest_block_schema");
        var poweredKeys = List.of(
                new org.bukkit.NamespacedKey("slimeworks", "powered_installation_v1"),
                new org.bukkit.NamespacedKey("slimeworks", "powered_intake_claim_v1"));
        require(!world.isChunkLoaded(62500, 62500), "Merge boundary fixture must be unloaded");
        Block unknown = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world;
                    case "getX", "getZ" -> 1000000;
                    default -> throw new AssertionError("Unloaded merge partner accessed: " + method.getName());
                });
        require(!chests.markPlacedBlock(unknown, items.outputChest()), "Unloaded chest marking accepted");
        for (int i = 0; i < facings.length; i++) {
            for (var type : List.of(org.bukkit.block.data.type.Chest.Type.LEFT,
                    org.bukkit.block.data.type.Chest.Type.RIGHT)) {
                Block partner = placed.getRelative(facings[(i +
                        (type == org.bukkit.block.data.type.Chest.Type.LEFT ? 1 : 3)) % 4]);
                try {
                    placed.setType(Material.CHEST, false);
                    partner.setType(Material.CHEST, false);
                    var partnerData = (org.bukkit.block.data.type.Chest) partner.getBlockData();
                    partnerData.setFacing(facings[i]);
                    partnerData.setType(org.bukkit.block.data.type.Chest.Type.SINGLE);
                    partner.setBlockData(partnerData, false);
                    var data = (org.bukkit.block.data.type.Chest) placed.getBlockData();
                    data.setFacing(facings[i]);
                    data.setType(type);
                    placed.setBlockData(data, false);
                    BlockPlaceEvent ordinary = new BlockPlaceEvent(placed, placed.getState(), partner,
                            ItemStack.of(Material.CHEST), player, true);
                    chests.onPlace(ordinary);
                    require(!ordinary.isCancelled(), "Ordinary double chest placement must remain allowed");
                    // A vanilla chest must not merge with a powered-owned tile,
                    // even when the ownership marker has an unknown type.
                    for (var poweredKey : poweredKeys) {
                        Chest ownedPartner = (Chest) partner.getState();
                        ownedPartner.getPersistentDataContainer().set(poweredKey,
                                org.bukkit.persistence.PersistentDataType.STRING, "merge-owner");
                        require(ownedPartner.update(false, false), "Stage powered merge partner");
                        BlockPlaceEvent protectedMerge = new BlockPlaceEvent(placed, placed.getState(),
                                partner, ItemStack.of(Material.CHEST), player, true);
                        chests.onPlace(protectedMerge);
                        require(protectedMerge.isCancelled(),
                                "Vanilla double chest merged into powered-owned partner: " + facings[i] + "/" + type);
                        ownedPartner = (Chest) partner.getState();
                        require("merge-owner".equals(ownedPartner.getPersistentDataContainer().get(poweredKey,
                                org.bukkit.persistence.PersistentDataType.STRING)),
                                "Rejected merge modified powered partner ownership");
                        ownedPartner.getPersistentDataContainer().remove(poweredKey);
                        require(ownedPartner.update(false, false), "Restore ordinary merge partner");
                    }
                    // Simulate a cross-chunk merge partner that cannot be inspected.
                    BlockFace partnerFace = facings[(i +
                            (type == org.bukkit.block.data.type.Chest.Type.LEFT ? 1 : 3)) % 4];
                    Block boundary = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                            new Class<?>[]{Block.class}, (proxy, method, args) -> {
                                if (method.getName().equals("getRelative") && args.length == 1 &&
                                        args[0] == partnerFace) return unknown;
                                return method.invoke(placed, args);
                            });
                    BlockPlaceEvent uncertain = new BlockPlaceEvent(boundary, placed.getState(), partner,
                            ItemStack.of(Material.CHEST), player, true);
                    chests.onPlace(uncertain);
                    require(uncertain.isCancelled(), "Unknown merge partner must reject: " + facings[i] + "/" + type);
                    require(!world.isChunkLoaded(62500, 62500), "Merge guard loaded the unknown chunk");
                    // An unsupported marker is not a routable chest, but its
                    // identity must remain protected against vanilla merging.
                    Chest future = (Chest) partner.getState();
                    future.getPersistentDataContainer().set(marker,
                            org.bukkit.persistence.PersistentDataType.INTEGER, 2);
                    require(future.update(false, false), "Stage future merge marker");
                    BlockPlaceEvent futureMerge = new BlockPlaceEvent(placed, placed.getState(), partner,
                            ItemStack.of(Material.CHEST), player, true);
                    chests.onPlace(futureMerge);
                    require(futureMerge.isCancelled(), "Unsupported marker must reject merging");
                    future = (Chest) partner.getState();
                    require(Integer.valueOf(2).equals(future.getPersistentDataContainer().get(marker,
                            org.bukkit.persistence.PersistentDataType.INTEGER)), "Future marker modified");
                    future.getPersistentDataContainer().remove(marker);
                    require(future.update(false, false), "Restore clean merge partner");
                    require(chests.markPlacedBlock(partner, items.outputChest()),
                            "Could not stage native single chest for merge protection");
                    BlockPlaceEvent merge = new BlockPlaceEvent(placed, placed.getState(), partner,
                            ItemStack.of(Material.CHEST), player, true);
                    chests.onPlace(merge);
                    require(merge.isCancelled(), "Vanilla chest must not merge with native chest: " + facings[i] + "/" + type);
                    require(chests.hasNativeMarker(partner.getState()), "Native marker must survive rejection");
                    BlockPlaceEvent nativeMerge = new BlockPlaceEvent(placed, placed.getState(), partner,
                            items.outputChest(), player, true);
                    chests.onPlace(nativeMerge);
                    require(nativeMerge.isCancelled(), "Native item must still reject double placement");
                    data.setType(org.bukkit.block.data.type.Chest.Type.SINGLE);
                    placed.setBlockData(data, false);
                    BlockPlaceEvent separate = new BlockPlaceEvent(placed, placed.getState(), partner,
                            ItemStack.of(Material.CHEST), player, true);
                    chests.onPlace(separate);
                    require(!separate.isCancelled(), "Adjacent non-merging ordinary chest must remain allowed");
                } finally {
                    placed.setType(Material.AIR, false);
                    partner.setType(Material.AIR, false);
                }
            }
        }
    }

    private static void checkPhysicalAlias(World world, int y, Logger log) {
        Block block = world.getBlockAt(FIRST_X + 7, y, FIRST_Z + 4);
        Block other = block.getRelative(BlockFace.EAST);
        block.setType(Material.CHEST, false);
        other.setType(Material.DISPENSER, false);
        Inventory source = ((Chest) block.getState()).getBlockInventory();
        Inventory alias = ((Chest) block.getState()).getBlockInventory();
        Inventory distinct = ((Dispenser) other.getState()).getInventory();
        try {
            source.clear();
            distinct.clear();
            source.setItem(0, ItemStack.of(Material.STONE, 2));
            require(source != alias, "Fixture must use distinct inventory wrappers");
            ItemStack[] before = snapshot(source);
            ItemStack[] after = snapshot(source);
            after[0].setAmount(1);
            var overlap = OutputChestSupport.previewInsertion(alias, ItemStack.of(Material.BOWL));
            require(overlap != null, "Alias fixture must have output capacity");
            require(!ExternalInventoryCommit.commit(source, before, after, overlap, log,
                    "same block, separate wrappers"), "Separate wrappers of same block accepted");
            require(Arrays.equals(before, snapshot(source)) && Arrays.equals(before, snapshot(alias)),
                    "Aliased block inventory was changed");
            var valid = OutputChestSupport.previewInsertion(distinct, ItemStack.of(Material.BOWL));
            require(valid != null && ExternalInventoryCommit.commit(source, before, after, valid, log,
                    "distinct block inventories"), "Distinct physical containers rejected");
            require(Arrays.equals(after, snapshot(source)) &&
                    distinct.getItem(0) != null && distinct.getItem(0).equals(ItemStack.of(Material.BOWL)),
                    "Distinct physical transfer quantities incorrect");

            // Combined inventories are unsupported even if the second holder
            // looks unrelated. No method on the combined wrapper may be called.
            Inventory combined = (Inventory) Proxy.newProxyInstance(
                    Inventory.class.getClassLoader(),
                    new Class<?>[]{org.bukkit.inventory.DoubleChestInventory.class},
                    (proxy, method, args) -> {
                        throw new AssertionError("Combined inventory accessed: " + method.getName());
                    });
            var rejected = new OutputChestSupport.Delivery(combined, new ItemStack[54], new ItemStack[54]);
            require(!ExternalInventoryCommit.commit(source, after, after, rejected, log,
                    "combined destination"), "Combined chest destination accepted");
            require(!ExternalInventoryCommit.commit(combined, new ItemStack[54], new ItemStack[54],
                    valid, log, "combined source"), "Combined chest source accepted");
            require(Arrays.equals(after, snapshot(source)), "Rejected combined inventory changed source");
            checkCommitReentrancy(source, distinct, log);
            checkCommitCapacity(source, distinct, log);
            checkLocalOwnership(other, distinct, log);
        } finally {
            source.clear();
            distinct.clear();
            block.setType(Material.AIR, false);
            other.setType(Material.AIR, false);
        }
    }

    // Same real Paper containers as the physical-alias fixture. The wrapper
    // adds a deterministic synchronous callback after a successful debit.
    private static void checkCommitReentrancy(Inventory source, Inventory destination, Logger log) {
        source.clear();
        destination.clear();
        source.setItem(0, ItemStack.of(Material.STONE, 2));
        ItemStack[] before = snapshot(source);
        ItemStack[] after = snapshot(source);
        after[0].setAmount(1);
        var delivery = OutputChestSupport.previewInsertion(destination, ItemStack.of(Material.BOWL));
        require(delivery != null, "Reentrancy fixture needs output capacity");

        ItemStack[] nestedBefore = snapshot(destination);
        ItemStack[] nestedAfter = snapshot(destination);
        nestedAfter[0] = ItemStack.of(Material.DIAMOND);
        var untouchedPlayer = (org.bukkit.inventory.PlayerInventory) Proxy.newProxyInstance(
                Inventory.class.getClassLoader(),
                new Class<?>[]{org.bukkit.inventory.PlayerInventory.class},
                (proxy, method, args) -> {
                    throw new AssertionError("Nested player inventory accessed: " + method.getName());
                });
        boolean[] failOnce = {false};
        int[] callbacks = {0};
        Inventory wrapped = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("setContents")) return method.invoke(source, args);
                    source.setContents((ItemStack[]) args[0]);
                    // A rollback setter is also guarded. The inner commit
                    // targets a separate inventory with a valid local plan.
                    callbacks[0]++;
                    ItemStack[] observedSource = snapshot(source);
                    require(!ExternalInventoryCommit.commitLocal(destination, nestedBefore, nestedAfter, log,
                            "nested local"), "Nested local commit accepted");
                    require(!ExternalInventoryCommit.commit(source, before, after, delivery, log,
                            "nested external"), "Nested external commit accepted");
                    require(!ExternalInventoryCommit.commitStorageOnly(untouchedPlayer, new ItemStack[36],
                            new ItemStack[36], log, "nested player"), "Nested storage commit accepted");
                    require(!ExternalInventoryCommit.commitStorage(untouchedPlayer, new ItemStack[36],
                            new ItemStack[36], delivery, log, "nested routed player"), "Nested routed storage accepted");
                    require(Arrays.equals(nestedBefore, snapshot(destination)) &&
                            Arrays.equals(observedSource, snapshot(source)), "Nested commit changed inventories");
                    if (failOnce[0]) {
                        failOnce[0] = false;
                        throw new IllegalStateException("Injected failure after debit");
                    }
                    return null;
                });

        // Fail after the debit setter applies; rollback must retain the guard.
        failOnce[0] = true;
        require(!ExternalInventoryCommit.commit(wrapped, before, after, delivery, log, "reentrant rollback") &&
                callbacks[0] == 2 && Arrays.equals(before, snapshot(source)) &&
                Arrays.equals(nestedBefore, snapshot(destination)), "Guarded rollback did not conserve inventories");
        // The guard must release after failure and allow an ordinary transfer.
        require(ExternalInventoryCommit.commit(wrapped, before, after, delivery, log, "reentrant retry") &&
                callbacks[0] == 3 && Arrays.equals(after, snapshot(source)) &&
                ItemStack.of(Material.BOWL).equals(destination.getItem(0)), "Guarded external retry failed");

        destination.clear();
        // Local commits must take the same guard, not just routed transfers.
        require(ExternalInventoryCommit.commitLocal(wrapped, after, before, log, "reentrant local") &&
                callbacks[0] == 4 && Arrays.equals(before, snapshot(source)) &&
                Arrays.equals(nestedBefore, snapshot(destination)), "Guarded local commit failed");
        require(ExternalInventoryCommit.commitLocal(destination, nestedBefore, nestedAfter, log, "sequential local") &&
                ItemStack.of(Material.DIAMOND).equals(destination.getItem(0)), "Sequential local commit rejected");
        log.info("SLIMEWORKS_NATIVE_SHARED_COMMIT_REENTRANCY_PASS");
    }

    private static void checkCommitCapacity(Inventory source, Inventory destination, Logger log) {
        source.clear();
        destination.clear();
        source.setItem(0, ItemStack.of(Material.STONE, 2));
        ItemStack[] before = snapshot(source);
        ItemStack[] after = snapshot(source);
        after[0].setAmount(1);
        var limit = new java.util.concurrent.atomic.AtomicInteger(1);
        Inventory limited = capacityWrapper(source, limit);
        require(!ExternalInventoryCommit.commitLocal(limited, before, after, log, "invalid shared capacity") &&
                Arrays.equals(before, snapshot(source)), "Shared commit accepted an over-capacity snapshot");

        limit.set(64);
        var outputLimit = new java.util.concurrent.atomic.AtomicInteger(64);
        Inventory output = capacityWrapper(destination, outputLimit);
        var delivery = OutputChestSupport.previewInsertion(output, ItemStack.of(Material.BOWL, 2));
        require(delivery != null, "Capacity fixture needs output space");
        Inventory wrapped = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("setContents")) return method.invoke(source, args);
                    source.setContents((ItemStack[]) args[0]);
                    outputLimit.set(1);
                    return null;
                });
        require(!ExternalInventoryCommit.commit(wrapped, before, after, delivery, log, "capacity drift during debit") &&
                Arrays.equals(before, snapshot(source)) && destination.isEmpty(),
                "Changed output capacity must prevent credit and safely refund debit");
        outputLimit.set(64);
        require(ExternalInventoryCommit.commit(source, before, after, delivery, log, "capacity retry") &&
                Arrays.equals(after, snapshot(source)) && ItemStack.of(Material.BOWL, 2).equals(destination.getItem(0)),
                "Fresh shared transfer after capacity refusal failed");

        // After a write, the original stack may no longer fit. Do not
        // overwrite the smaller current state with an unsafe old snapshot.
        source.clear();
        source.setItem(0, ItemStack.of(Material.STONE, 2));
        limit.set(64);
        Inventory shrinking = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getMaxStackSize")) return limit.get();
                    if (!method.getName().equals("setContents")) return method.invoke(source, args);
                    source.setContents((ItemStack[]) args[0]);
                    limit.set(1);
                    return null;
                });
        require(!ExternalInventoryCommit.commitLocal(shrinking, before, after, log, "unsafe capacity rollback") &&
                Arrays.equals(after, snapshot(source)), "Shared rollback wrote an over-capacity refund");
        log.info("SLIMEWORKS_NATIVE_SHARED_COMMIT_CAPACITY_PASS");
    }

    private static void checkLocalOwnership(Block block, Inventory source, Logger log) {
        var claim = new org.bukkit.NamespacedKey("slimeworks", "powered_intake_claim_v1");
        var type = org.bukkit.persistence.PersistentDataType.STRING;
        java.util.function.BooleanSupplier writable = () ->
                block.getState() instanceof Dispenser tile && !tile.getPersistentDataContainer().has(claim);
        source.clear();
        source.setItem(0, ItemStack.of(Material.STONE, 2));
        ItemStack[] before = snapshot(source);
        ItemStack[] after = snapshot(source);
        after[0].setAmount(1);
        after[1] = ItemStack.of(Material.BOWL);
        int[] writes = {0};
        Inventory wrapped = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("setContents")) return method.invoke(source, args);
                    writes[0]++;
                    source.setContents((ItemStack[]) args[0]);
                    Dispenser claimed = (Dispenser) block.getState();
                    claimed.getPersistentDataContainer().set(claim, type, "local-owner");
                    require(claimed.update(false, false), "Stage local write ownership change");
                    return null;
                });
        try {
            require(!ExternalInventoryCommit.commitLocal(wrapped, before, after, log,
                    "local denied admission", () -> false) && writes[0] == 0 &&
                    Arrays.equals(before, snapshot(source)), "Denied local commit changed inventory");
            require(!ExternalInventoryCommit.commitLocal(wrapped, before, after, log,
                    "local ownership drift", writable) && writes[0] == 1 &&
                    Arrays.equals(after, snapshot(source)) &&
                    "local-owner".equals(((Dispenser) block.getState()).getPersistentDataContainer().get(claim, type)),
                    "Local write-time ownership drift was accepted or overwritten");
            require(!ExternalInventoryCommit.commitLocal(wrapped, after, before, log,
                    "local claimed retry", writable) && writes[0] == 1 &&
                    Arrays.equals(after, snapshot(source)), "Claimed local inventory accepted a retry");
        } finally {
            Dispenser tile = (Dispenser) block.getState();
            tile.getPersistentDataContainer().remove(claim);
            require(tile.update(false, false), "Restore local ownership fixture");
        }
        // The controlled fixture knows the intended outcome; reset it explicitly.
        source.setContents(before);
        int[] rollbackWrites = {0};
        Inventory failsOnce = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("setContents")) return method.invoke(source, args);
                    source.setContents((ItemStack[]) args[0]);
                    if (++rollbackWrites[0] == 1) throw new IllegalStateException("Local write failure");
                    return null;
                });
        require(!ExternalInventoryCommit.commitLocal(failsOnce, before, after, log,
                "local admitted rollback", writable) && rollbackWrites[0] == 2 &&
                Arrays.equals(before, snapshot(source)), "Admitted local rollback did not restore inputs");
        require(ExternalInventoryCommit.commitLocal(source, before, after, log,
                "local ownership retry", writable) && Arrays.equals(after, snapshot(source)),
                "Ordinary local retry failed after explicit fixture reset");
        log.info("SLIMEWORKS_NATIVE_LOCAL_OWNERSHIP_DRIFT_PASS");
    }

    private static Player proxyPlayer() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> "SlimeworksOutputChestCI";
                    case "isOnline" -> true;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    private static void fill(Inventory inventory, int amount) {
        inventory.clear();
        for (int i = 0; i < 6; i++) {
            inventory.setItem(i, ItemStack.of(i == 1 ? Material.BOWL : Material.STONE, amount));
        }
    }

    private static int countGold(Inventory inventory, SlimeworksItems items) {
        int result = 0;
        for (ItemStack stack : inventory) {
            if (stack != null && !stack.getType().isAir() &&
                    RebarItem.isRebarItem(stack, items.goldPanKey())) {
                require(stack.isSimilar(items.goldPan()), "Item identity changed in Output Chest");
                result += stack.getAmount();
            }
        }
        return result;
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        ItemStack[] content = inventory.getContents();
        for (int i = 0; i < content.length; i++) {
            if (content[i] != null) content[i] = content[i].clone();
        }
        return content;
    }

    private static void require(boolean valid, String explanation) {
        if (!valid) throw new AssertionError(explanation);
    }
}
