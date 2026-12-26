package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AncientAltarSupport;
import com.wickidcow.slimeworks.AncientAltarSupport.Status;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.ExternalInventoryCommit;
import com.wickidcow.slimeworks.MagicWorkbenchRecipes;
import com.wickidcow.slimeworks.SingleInputMachine;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class AncientAltarNativeChecks {
    private AncientAltarNativeChecks() {}
    private static final NamespacedKey INSTALLATION = new NamespacedKey("slimeworks", "ritual_installation_v1");
    private static final int[][] OFFSETS = {{-1,-1},{0,-2},{1,-1},{-2,0},{2,0},{-1,1},{0,2},{1,1}};

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.ancientaltar.use");
        check(permission != null && permission.getDefault().getValue(false), "Altar permission missing");
        var machine = new AncientAltarSupport(items, logger);
        checkAcquisition(world, items, logger);
        checkUnavailableAdmission(machine, items, logger);
        Block center = world.getBlockAt(58, world.getMinHeight() + 61, 58);
        center.setType(Material.ENCHANTING_TABLE, false);
        var blocks = new ArrayList<Block>();
        var inventories = new ArrayList<Inventory>();
        Inventory storage = Bukkit.createInventory(null, 36);
        var proxy = new Storage(storage);
        ItemStack obsidian = ItemStack.of(Material.OBSIDIAN);
        try {
            check(!machine.markPlacedBlock(center, ItemStack.of(Material.ENCHANTING_TABLE)), "Vanilla altar accepted");
            checkTilePlacement(machine, center, items.ancientAltar());
            check(machine.markPlacedBlock(center, items.ancientAltar()) && AncientAltarSupport.isAltar(center.getState()),
                    "Native altar marker missing");
            for (int[] offset : OFFSETS) {
                Block block = center.getRelative(offset[0], 0, offset[1]);
                blocks.add(block);
                block.setType(Material.DISPENSER, false);
                check(!machine.markPlacedBlock(block, ItemStack.of(Material.DISPENSER)), "Vanilla pedestal accepted");
                checkTilePlacement(machine, block, items.ancientPedestal());
                check(machine.markPlacedBlock(block, items.ancientPedestal()) && AncientAltarSupport.isPedestal(block.getState()),
                        "Native pedestal marker missing");
                inventories.add(((Dispenser) block.getState()).getInventory());
                var event = new BlockDispenseEvent(block, ItemStack.of(Material.STONE), new Vector());
                machine.onDispense(event);
                check(event.isCancelled(), "Pedestal redstone dispense not cancelled");
            }
            fill(inventories, items, 2);
            storage.setItem(4, amount(obsidian, 2));
            var before = snapshots(inventories);

            // A pedestal may carry a valid ritual role AND a corrupted/
            // unknown powered reservation. Neither the Altar nor the shared
            // manual machine is allowed to consume its protected contents.
            Block overlapping = blocks.get(0);
            var tileWithClaim = (Dispenser) overlapping.getState();
            var foreignClaim = new NamespacedKey("slimeworks", "powered_intake_claim_v1");
            tileWithClaim.getPersistentDataContainer().set(
                    foreignClaim, org.bukkit.persistence.PersistentDataType.STRING,
                    "unrecognized-powered-work");
            check(tileWithClaim.update(false, false),
                    "Could not stage a foreign powered marker on a pedestal");
            var beforePlayer = snapshot(storage);
            check(!machine.markPlacedBlock(overlapping, items.ancientPedestal()) &&
                    AncientAltarSupport.isPedestal(overlapping.getState()) &&
                    machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.INVALID_STRUCTURE &&
                    same(before, inventories) &&
                    Arrays.equals(beforePlayer, snapshot(storage)) &&
                    "unrecognized-powered-work".equals(((Dispenser) overlapping.getState())
                            .getPersistentDataContainer().get(foreignClaim,
                                    org.bukkit.persistence.PersistentDataType.STRING)),
                    "Ancient Altar consumed protected powered-work evidence");
            tileWithClaim = (Dispenser) overlapping.getState();
            tileWithClaim.getPersistentDataContainer().remove(foreignClaim);
            check(tileWithClaim.update(false, false) &&
                    AncientAltarSupport.isPedestal(overlapping.getState()),
                    "Could not restore the ordinary native pedestal fixture");
            logger.info("SLIMEWORKS_NATIVE_POWERED_ALTAR_ISOLATION_PASS (mixed ritual and powered markers, no debit)");

            // Ensure shared ordinary processing cannot consume marked pedestals.
            check(SingleInputMachine.process(blocks.get(0), stack -> stack.isSimilar(ItemStack.of(Material.STONE)),
                    ItemStack.of(Material.GRAVEL), null, logger) == SingleInputMachine.Status.INVALID_INVENTORY &&
                    same(before, inventories), "Ordinary processor consumed a native pedestal");
            Block table = blocks.get(0).getRelative(BlockFace.UP);
            table.setType(Material.CRAFTING_TABLE, false);
            try {
                check(new EnhancedCraftingListener(items, logger).craft(table) == EnhancedCraftingListener.Outcome.INVALID_STRUCTURE,
                        "Enhanced Crafting Table accepted pedestal");
            } finally { table.setType(Material.AIR, false); }

            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.CRAFTED &&
                    storage.getItem(4).equals(obsidian) && storage.getItem(0).equals(items.blankRune()),
                    "First altar ritual failed");
            for (Inventory inventory : inventories) check(inventory.getItem(0).getAmount() == 1, "Wrong pedestal debit");
            check(machine.ritual(center, proxy.player, obsidian) == Status.CRAFTED &&
                    storage.getItem(4) == null && storage.getItem(0).equals(amount(items.blankRune(), 2)),
                    "Second ritual failed");
            for (Inventory inventory : inventories) check(inventory.isEmpty(), "Ritual left ingredients");
            check(machine.ritual(center, proxy.player, obsidian) == Status.CHANGED, "Stale catalyst replay");

            // A synchronous callback may call ritual again before the outer
            // operation has finished. A second instance must share the guard.
            fill(inventories, items, 2);
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            var otherMachine = new AncientAltarSupport(items, logger);
            var nestedBefore = snapshots(inventories);
            var nestedPlayerBefore = snapshot(storage);
            Inventory crossInventory = Bukkit.createInventory(null, 9);
            crossInventory.setItem(0, ItemStack.of(Material.IRON_INGOT, 2));
            var crossBefore = snapshot(crossInventory);
            var crossAfter = snapshot(crossInventory);
            crossAfter[0].setAmount(1);
            proxy.afterRead = () -> {
                check(!ExternalInventoryCommit.commitLocal(crossInventory, crossBefore, crossAfter,
                        logger, "nested shared commit in ritual preflight") &&
                        Arrays.equals(crossBefore, snapshot(crossInventory)),
                        "Ritual preflight allowed a nested shared commit");
                check(otherMachine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.CHANGED &&
                        same(nestedBefore, inventories) &&
                        Arrays.equals(nestedPlayerBefore, snapshot(storage)),
                        "Nested preflight ritual touched inputs or output");
            };
            proxy.beforeWrite = () -> {
                var creditSources = snapshots(inventories);
                var creditPlayer = snapshot(storage);
                check(!ExternalInventoryCommit.commitLocal(crossInventory, crossBefore, crossAfter,
                        logger, "nested shared commit in ritual credit") &&
                        Arrays.equals(crossBefore, snapshot(crossInventory)),
                        "Ritual credit allowed a nested shared commit");
                check(otherMachine.ritual(center, proxy.player, obsidian) == Status.CHANGED &&
                        same(creditSources, inventories) &&
                        Arrays.equals(creditPlayer, snapshot(storage)),
                        "Nested credit ritual touched inputs or output");
            };
            proxy.fault = "CREDIT_AND_CALLBACK";
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.CRAFTED &&
                    items.blankRune().equals(storage.getItem(0)) && obsidian.equals(storage.getItem(4)),
                    "Outer ritual failed after nested refusal");
            for (Inventory inventory : inventories)
                check(inventory.getItem(0).getAmount() == 1, "Nested ritual changed outer debit");
            // The guard must be cleared after a failed commit as well.
            var retrySources = snapshots(inventories);
            var retryPlayer = snapshot(storage);
            // Reverse direction: shared storage commit must exclude a valid
            // ritual before it reads the altar or any of its eight pedestals.
            Inventory otherStorage = Bukkit.createInventory(null, 36);
            otherStorage.setItem(0, ItemStack.of(Material.IRON_INGOT, 2));
            var otherProxy = new Storage(otherStorage);
            var otherBefore = snapshot(otherStorage);
            var otherAfter = snapshot(otherStorage);
            otherAfter[0].setAmount(1);
            otherProxy.afterRead = () -> {
                check(machine.ritual(center, proxy.player, obsidian) == Status.CHANGED &&
                        same(retrySources, inventories) && Arrays.equals(retryPlayer, snapshot(storage)),
                        "Shared commit admitted a nested ritual");
            };
            check(ExternalInventoryCommit.commitStorageOnly(otherProxy.player, otherBefore, otherAfter,
                    logger, "shared commit after ritual") && Arrays.equals(otherAfter, snapshot(otherStorage)),
                    "Shared commit did not complete after ritual guard released");
            proxy.fault = "BEFORE";
            check(machine.ritual(center, proxy.player, obsidian) == Status.COMMIT_FAILED &&
                    same(retrySources, inventories) && Arrays.equals(retryPlayer, snapshot(storage)),
                    "Guarded ritual failure did not roll back");
            check(otherMachine.ritual(center, proxy.player, obsidian) == Status.CRAFTED &&
                    amount(items.blankRune(), 2).equals(storage.getItem(0)) &&
                    storage.getItem(4) == null, "Ritual guard did not release after failure");
            for (Inventory inventory : inventories)
                check(inventory.isEmpty(), "Guarded retry left ingredients");
            check(ExternalInventoryCommit.commitLocal(crossInventory, crossBefore, crossAfter,
                    logger, "shared commit after ritual retry") && Arrays.equals(crossAfter, snapshot(crossInventory)),
                    "Shared guard did not release after ritual rollback and retry");
            logger.info("SLIMEWORKS_NATIVE_ALTAR_REENTRANCY_PASS (nested read and credit refusal, cross-family exclusion, rollback and retry)");

            fill(inventories, items, 2);
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            inventories.get(1).setItem(0, ItemStack.of(Material.GOLD_NUGGET));
            before = snapshots(inventories);
            var playerBefore = snapshot(storage);
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.INPUT_MISSING &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)), "Vanilla lump accepted");
            ItemStack fake = ItemStack.of(Material.GOLD_NUGGET, 2);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:magic_lump_1"));
            inventories.get(1).setItem(0, fake);
            before = snapshots(inventories);
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.INPUT_MISSING &&
                    same(before, inventories), "Model-only lump accepted");
            fill(inventories, items, 2);
            inventories.get(0).setItem(1, ItemStack.of(Material.STONE));
            before = snapshots(inventories);
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.INVALID_INVENTORY &&
                    same(before, inventories), "Additional pedestal cells accepted");
            inventories.get(0).setItem(1, null);

            // Same block material without native marker must not qualify.
            Block removed = blocks.getLast();
            inventories.getLast().clear();
            removed.setType(Material.AIR, false);
            removed.setType(Material.DISPENSER, false);
            inventories.set(7, ((Dispenser) removed.getState()).getInventory());
            fill(inventories, items, 2);
            before = snapshots(inventories);
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.INVALID_STRUCTURE &&
                    same(before, inventories), "Unmarked pedestal accepted");
            check(machine.markPlacedBlock(removed, items.ancientPedestal()), "Could not restore marker");
            inventories.set(7, ((Dispenser) removed.getState()).getInventory());
            fill(inventories, items, 2);

            for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, amount(obsidian, 2));
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.OUTPUT_BLOCKED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)), "Full destination debited ritual");
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            for (String fault : List.of("BEFORE", "AFTER", "IGNORE")) {
                proxy.fault = fault;
                check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.COMMIT_FAILED &&
                        same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                        "Altar credit rollback failed: " + fault);
            }

            // A third-party player-storage edit during output delivery must
            // NOT be overwritten by the Altar's original player snapshot,
            // and must block refunds of all eight already-debited pedestals.
            proxy.fault = "ALTER_PLAYER";
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.COMMIT_FAILED &&
                    ItemStack.of(Material.DIAMOND).equals(storage.getItem(0)) &&
                    amount(obsidian, 2).equals(storage.getItem(4)),
                    "Altar overwrote a foreign player inventory change");
            for (int i = 0; i < inventories.size(); i++)
                check(before.get(i)[0] != null &&
                        inventories.get(i).getItem(0) != null &&
                        inventories.get(i).getItem(0).getAmount() == 1,
                        "Ambiguous player output improperly refunded a pedestal at index " + i);
            logger.info("SLIMEWORKS_NATIVE_ALTAR_PLAYER_AMBIGUITY_PASS (foreign player change, no refunds or extra output)");

            // Different case: a foreign plugin changes one of eight pedestals
            // before player credit. No other pedestal may be partially
            // refunded when one source can no longer be matched to our debit.
            fill(inventories, items, 2);
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            proxy.beforeWrite = () -> inventories.get(0).setItem(0, ItemStack.of(Material.DIAMOND, 3));
            proxy.fault = "ALTER_PEDESTAL";
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.COMMIT_FAILED &&
                    Arrays.equals(playerBefore, snapshot(storage)) &&
                    ItemStack.of(Material.DIAMOND, 3).equals(inventories.get(0).getItem(0)),
                    "Altar overwrote a foreign pedestal change");
            for (int i = 1; i < inventories.size(); i++) {
                var item = inventories.get(i).getItem(0);
                check(item != null && item.getAmount() == 1 &&
                        item.isSimilar(before.get(i)[0]),
                        "Ambiguous pedestal caused an unjustified partial refund at index " + i);
            }
            logger.info("SLIMEWORKS_NATIVE_ALTAR_PEDESTAL_AMBIGUITY_PASS (foreign pedestal change, all refunds withheld)");

            // A setter may succeed without throwing while a synchronous
            // third-party callback alters an already-debited pedestal.
            // The apparent credit must not turn that into a successful ritual.
            fill(inventories, items, 2);
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            proxy.beforeWrite = () -> inventories.get(0).setItem(0, ItemStack.of(Material.DIAMOND, 3));
            proxy.fault = "CREDIT_AND_CALLBACK";
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.COMMIT_FAILED &&
                    Arrays.equals(playerBefore, snapshot(storage)) &&
                    ItemStack.of(Material.DIAMOND, 3).equals(inventories.get(0).getItem(0)),
                    "Altar accepted successful credit despite changed source, or overwrote foreign state");
            for (int i = 1; i < inventories.size(); i++) {
                var item = inventories.get(i).getItem(0);
                check(item != null && item.getAmount() == 1 && item.isSimilar(before.get(i)[0]),
                        "Altar refunded an unrelated pedestal after ambiguous credit at index " + i);
            }
            // Reset disposable fixtures only, then confirm the success path
            // still completes exactly one recipe with the same native inputs.
            fill(inventories, items, 2);
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.CRAFTED &&
                    items.blankRune().equals(storage.getItem(0)) && obsidian.equals(storage.getItem(4)),
                    "Ordinary altar credit failed after the controlled fault");
            for (Inventory inventory : inventories)
                check(inventory.getItem(0).getAmount() == 1, "Ordinary ritual debit mismatch");
            logger.info("SLIMEWORKS_NATIVE_ALTAR_CREDIT_SOURCE_RECHECK_PASS (normal-return credit callback, no stale success, exact normal control)");

            // The reported player capacity belongs to the transaction snapshot,
            // not to a later setter. Keep the actual storage at its normal size:
            // the wrapper models a synchronous limit change without relying on
            // Bukkit's optional custom max-stack persistence.
            fill(inventories, items, 2);
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            storage.setItem(0, amount(items.blankRune(), 16));
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            proxy.limit = 0;
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.INVALID_INVENTORY &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Altar accepted invalid player capacity");
            proxy.limit = 64;
            proxy.afterRead = () -> proxy.limit = 16;
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.CHANGED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Altar debited against stale preflight capacity");
            proxy.limit = 64;
            proxy.beforeWrite = () -> proxy.limit = 16;
            proxy.fault = "CREDIT_AND_CALLBACK";
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.COMMIT_FAILED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Altar did not undo credit made against a stale capacity");
            proxy.limit = 64;
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.CRAFTED &&
                    amount(items.blankRune(), 17).equals(storage.getItem(0)) &&
                    obsidian.equals(storage.getItem(4)), "Altar capacity retry failed");
            for (Inventory inventory : inventories)
                check(inventory.getItem(0).getAmount() == 1, "Capacity retry duplicated or lost a debit");
            logger.info("SLIMEWORKS_NATIVE_ALTAR_CAPACITY_PASS (invalid and changed limits, exact rollback and retry)");

            // Replace a physical pedestal after its debit, with the same
            // role and exact expected remainder. A role/contents check alone
            // cannot prove the new block is the original installation.
            fill(inventories, items, 2);
            storage.clear();
            storage.setItem(4, amount(obsidian, 2));
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            Block replaced = blocks.get(0);
            String originalId = installation(replaced);
            check(originalId != null && machine.markPlacedBlock(replaced, items.ancientPedestal()) &&
                    originalId.equals(installation(replaced)), "Ritual re-mark changed installation ID");
            ItemStack remainder = before.get(0)[0].clone();
            remainder.setAmount(1);
            proxy.beforeWrite = () -> {
                replaced.setType(Material.AIR, false);
                replaced.setType(Material.DISPENSER, false);
                check(machine.markPlacedBlock(replaced, items.ancientPedestal()), "Replacement pedestal placement");
                check(!originalId.equals(installation(replaced)), "Replacement inherited an old installation ID");
                Inventory fresh = ((Dispenser) replaced.getState()).getInventory();
                fresh.setItem(0, remainder);
                inventories.set(0, fresh);
            };
            proxy.fault = "CREDIT_AND_CALLBACK";
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.COMMIT_FAILED &&
                    Arrays.equals(playerBefore, snapshot(storage)) &&
                    remainder.equals(inventories.get(0).getItem(0)),
                    "Replaced pedestal allowed successful credit or received an old refund");
            for (int i = 1; i < inventories.size(); i++)
                check(amount(before.get(i)[0], 1).equals(inventories.get(i).getItem(0)),
                        "Replacement ambiguity improperly refunded pedestal " + i);

            // The new installation can take part in a separate valid ritual.
            fill(inventories, items, 2);
            check(machine.ritual(center, proxy.player, amount(obsidian, 2)) == Status.CRAFTED &&
                    items.blankRune().equals(storage.getItem(0)) && obsidian.equals(storage.getItem(4)),
                    "New installation could not complete normal ritual");
            for (Inventory inventory : inventories)
                check(inventory.getItem(0).getAmount() == 1, "Replacement retry debit mismatch");
            logger.info("SLIMEWORKS_NATIVE_ALTAR_INSTALLATION_PASS (identical replacement rejected, no refunds, normal retry)");
        } finally {
            storage.clear();
            inventories.forEach(Inventory::clear);
            blocks.forEach(block -> block.setType(Material.AIR, false));
            center.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_ANCIENT_ALTAR_PASS (native tiles, acquisition, exact ritual, capacity and rollback)");
    }

    /** No Bukkit block or inventory access is legal in these refusal probes. */
    private static void checkUnavailableAdmission(AncientAltarSupport machine, SlimeworksItems items, Logger logger) {
        Block forbidden = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (self, method, args) -> {
                    throw new AssertionError("Off-thread block access: " + method.getName());
                });
        ItemStack altar = items.ancientAltar();
        ItemStack catalyst = ItemStack.of(Material.OBSIDIAN);
        // Only the CI fixture creates a thread. Never run production world work
        // on it; both entry points must refuse before even reading a Block.
        var refused = java.util.concurrent.CompletableFuture.supplyAsync(() ->
                !machine.markPlacedBlock(forbidden, altar) &&
                machine.ritual(forbidden, null, catalyst) == Status.INVALID_STRUCTURE);
        check(refused.orTimeout(3, java.util.concurrent.TimeUnit.SECONDS).join(),
                "Off-thread ritual admission accepted");

        World unloaded = (World) Proxy.newProxyInstance(World.class.getClassLoader(),
                new Class<?>[]{World.class}, (self, method, args) -> {
                    if (method.getName().equals("isChunkLoaded")) return false;
                    throw new AssertionError("Unavailable world accessed: " + method.getName());
                });
        Block unavailable = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (self, method, args) -> switch (method.getName()) {
                    case "getWorld" -> unloaded;
                    case "getX", "getZ" -> 0;
                    default -> throw new AssertionError("Unavailable block accessed: " + method.getName());
                });
        check(!machine.markPlacedBlock(unavailable, altar) &&
                machine.ritual(unavailable, null, catalyst) == Status.INVALID_STRUCTURE,
                "Unloaded ritual admission accepted");
        logger.info("SLIMEWORKS_NATIVE_ALTAR_ADMISSION_PASS (off-thread and unavailable block refusal)");
    }

    private static void checkTilePlacement(AncientAltarSupport machine, Block block, ItemStack authentic) {
        var itemSchema = new NamespacedKey("slimeworks", "item_schema_version");
        var tileSchema = new NamespacedKey("slimeworks", "ritual_tile_schema");
        var integer = org.bukkit.persistence.PersistentDataType.INTEGER;
        var player = (org.bukkit.entity.Player) Proxy.newProxyInstance(
                org.bukkit.entity.Player.class.getClassLoader(),
                new Class<?>[]{org.bukkit.entity.Player.class}, (proxy, method, args) -> null);
        ItemStack modelOnly = ItemStack.of(authentic.getType());
        modelOnly.setData(DataComponentTypes.ITEM_MODEL, authentic.getData(DataComponentTypes.ITEM_MODEL));
        check(!machine.markPlacedBlock(block, modelOnly), "Model-only ritual item accepted");
        ItemStack altered = authentic.clone();
        altered.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Altered ritual item")));
        check(!machine.markPlacedBlock(block, altered), "Altered native ritual item accepted");
        ItemStack outdated = authentic.clone();
        outdated.editMeta(meta -> meta.getPersistentDataContainer().set(itemSchema, integer, 0));
        check(!machine.markPlacedBlock(block, outdated), "Old-schema ritual item accepted");
        var event = new org.bukkit.event.block.BlockPlaceEvent(block, block.getState(),
                block.getRelative(BlockFace.DOWN), outdated, player, true);
        machine.onPlace(event);
        check(event.isCancelled() && !AncientAltarSupport.isAltar(block.getState()) &&
                !AncientAltarSupport.isPedestal(block.getState()), "Old-schema ritual placement did not fail closed");
        var tile = (org.bukkit.block.TileState) block.getState();
        tile.getPersistentDataContainer().set(tileSchema, integer, 99);
        check(tile.update(false, false), "Stage unknown ritual tile version");
        check(!machine.markPlacedBlock(block, authentic), "Unknown ritual tile marker overwritten");
        tile = (org.bukkit.block.TileState) block.getState();
        check(Integer.valueOf(99).equals(tile.getPersistentDataContainer().get(tileSchema, integer)),
                "Unknown ritual tile marker changed");
        var string = org.bukkit.persistence.PersistentDataType.STRING;
        tile.getPersistentDataContainer().set(tileSchema, string, "future-role");
        check(tile.update(false, false), "Stage wrong-type ritual marker");
        check(!AncientAltarSupport.isAltar(block.getState()) &&
                !AncientAltarSupport.isPedestal(block.getState()), "Wrong-type ritual marker accepted");
        check(!machine.markPlacedBlock(block, authentic), "Wrong-type ritual marker overwritten");
        var wrongType = new org.bukkit.event.block.BlockPlaceEvent(block, block.getState(),
                block.getRelative(BlockFace.DOWN), authentic, player, true);
        machine.onPlace(wrongType);
        check(wrongType.isCancelled(), "Wrong-type ritual marker must cancel native placement");
        tile = (org.bukkit.block.TileState) block.getState();
        check("future-role".equals(tile.getPersistentDataContainer().get(tileSchema, string)),
                "Wrong-type ritual marker changed");
        tile.getPersistentDataContainer().remove(tileSchema);
        check(tile.update(false, false), "Restore unmarked ritual fixture");
    }

    private static String installation(Block block) {
        return ((org.bukkit.block.TileState) block.getState()).getPersistentDataContainer()
                .get(INSTALLATION, org.bukkit.persistence.PersistentDataType.STRING);
    }

    // CI-only persistent fixture in one remote chunk.
    private static final int SAVED_X = 328, SAVED_Z = 328;

    static void stageRestart(World world, SlimeworksItems items, Logger logger) {
        world.getChunkAt(SAVED_X >> 4, SAVED_Z >> 4);
        Block center = world.getBlockAt(SAVED_X, world.getMinHeight() + 62, SAVED_Z);
        var machine = new AncientAltarSupport(items, logger);
        center.setType(Material.ENCHANTING_TABLE, false);
        check(machine.markPlacedBlock(center, items.ancientAltar()), "Stage native altar marker");
        var inventories = new ArrayList<Inventory>();
        for (int[] offset : OFFSETS) {
            Block block = center.getRelative(offset[0], 0, offset[1]);
            block.setType(Material.DISPENSER, false);
            check(machine.markPlacedBlock(block, items.ancientPedestal()), "Stage native pedestal marker");
            inventories.add(((Dispenser) block.getState()).getInventory());
        }
        fill(inventories, items, 2);
        Inventory storage = Bukkit.createInventory(null, 36);
        ItemStack catalyst = ItemStack.of(Material.OBSIDIAN, 2);
        storage.setItem(4, catalyst);
        check(machine.ritual(center, new Storage(storage).player, catalyst) == Status.CRAFTED &&
                items.blankRune().equals(storage.getItem(0)), "Pre-restart ritual");
        for (int i = 0; i < inventories.size(); i++) {
            ItemStack expected = OFFSETS[i][0] == 0 || OFFSETS[i][1] == 0 ?
                    items.lump(false, 1) : ItemStack.of(Material.STONE);
            check(expected.equals(inventories.get(i).getItem(0)), "Expected one remaining ingredient before restart");
        }
        storage.clear(); // simulated player storage is intentionally not persisted
    }

    static void verifyRestart(World world, SlimeworksItems items, Logger logger) {
        world.getChunkAt(SAVED_X >> 4, SAVED_Z >> 4);
        Block center = world.getBlockAt(SAVED_X, world.getMinHeight() + 62, SAVED_Z);
        check(AncientAltarSupport.isAltar(center.getState()), "Altar PDC did not survive restart");
        check(installation(center) != null, "Altar installation ID did not survive restart");
        var blocks = new ArrayList<Block>();
        var inventories = new ArrayList<Inventory>();
        try {
            for (int[] offset : OFFSETS) {
                Block block = center.getRelative(offset[0], 0, offset[1]);
                blocks.add(block);
                check(AncientAltarSupport.isPedestal(block.getState()), "Pedestal PDC did not survive restart");
                check(installation(block) != null, "Pedestal installation ID did not survive restart");
                Inventory inventory = ((Dispenser) block.getState()).getInventory();
                inventories.add(inventory);
                ItemStack expected = offset[0] == 0 || offset[1] == 0 ?
                        items.lump(false, 1) : ItemStack.of(Material.STONE);
                check(expected.equals(inventory.getItem(0)), "Saved native ingredient identity or amount changed");
                for (int i = 1; i < inventory.getSize(); i++)
                    check(inventory.getItem(i) == null, "Unexpected saved pedestal item");
            }
            Inventory storage = Bukkit.createInventory(null, 36);
            ItemStack catalyst = ItemStack.of(Material.OBSIDIAN, 2);
            storage.setItem(4, catalyst);
            var player = new Storage(storage).player;
            var machine = new AncientAltarSupport(items, logger);
            check(machine.ritual(center, player, catalyst) == Status.CRAFTED &&
                    items.blankRune().equals(storage.getItem(0)) &&
                    ItemStack.of(Material.OBSIDIAN).equals(storage.getItem(4)),
                    "Restored ritual failed");
            for (Inventory inventory : inventories) check(inventory.isEmpty(), "Restored ritual left ingredients");
            var before = snapshot(storage);
            check(machine.ritual(center, player, ItemStack.of(Material.OBSIDIAN)) == Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(storage)), "Restart replay minted extra output");
        } finally {
            inventories.forEach(Inventory::clear);
            blocks.forEach(block -> block.setType(Material.AIR, false));
            center.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_ANCIENT_ALTAR_RESTART_PASS (nine saved markers, exact debit and replay rejection)");
    }

    private static void checkAcquisition(World world, SlimeworksItems items, Logger logger) {
        var recipes = MagicWorkbenchRecipes.catalog(items);
        var pedestal = recipes.stream().filter(r -> r.id().equals("craft_ancient_pedestal")).findFirst().orElseThrow();
        var altar = recipes.stream().filter(r -> r.id().equals("craft_ancient_altar")).findFirst().orElseThrow();
        ItemStack obsidian = ItemStack.of(Material.OBSIDIAN), gold = items.gold(8), lump = items.lump(false, 3);
        check(Arrays.equals(pedestal.inputs(), new ItemStack[]{obsidian,gold,obsidian,null,ItemStack.of(Material.STONE),null,obsidian,gold,obsidian}) &&
                pedestal.output().equals(amount(items.ancientPedestal(), 4)), "Pedestal recipe mismatch");
        check(Arrays.equals(altar.inputs(), new ItemStack[]{null,ItemStack.of(Material.ENCHANTING_TABLE),null,lump,gold,lump,obsidian,gold,obsidian}) &&
                altar.output().equals(items.ancientAltar()), "Altar recipe mismatch");
        for (var entry : List.of(pedestal, altar))
            check(RebarItem.isRebarItem(entry.output(), new NamespacedKey("slimeworks", entry.id().substring(6))),
                    "Missing ritual block native identity");
        Block table = world.getBlockAt(54, world.getMinHeight() + 61, 54);
        Block input = table.getRelative(BlockFace.EAST), shelf = table.getRelative(BlockFace.WEST);
        table.setType(Material.CRAFTING_TABLE, false);
        input.setType(Material.DISPENSER, false);
        shelf.setType(Material.BOOKSHELF, false);
        Inventory inv = ((Dispenser) input.getState()).getInventory();
        var crafting = new EnhancedCraftingListener(items, logger);
        try {
            for (var entry : List.of(pedestal, altar)) {
                inv.setContents(entry.inputs());
                check(crafting.craftMagic(table) == EnhancedCraftingListener.Outcome.CRAFTED &&
                        inv.getItem(0).equals(entry.output()), "Native ritual block crafting failed");
            }
        } finally {
            inv.clear();
            for (Block block : List.of(table, input, shelf)) block.setType(Material.AIR, false);
        }
    }

    private static final class Storage {
        final Inventory inventory;
        String fault = "";
        Runnable beforeWrite = () -> {};
        Runnable afterRead = () -> {};
        int limit;
        final PlayerInventory player;
        Storage(Inventory inventory) {
            this.inventory = inventory;
            this.limit = inventory.getMaxStackSize();
            player = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                        case "getHeldItemSlot" -> 4;
                        case "getStorageContents" -> {
                            ItemStack[] result = snapshot(inventory);
                            Runnable hook = afterRead;
                            afterRead = () -> {};
                            hook.run();
                            yield result;
                        }
                        case "getMaxStackSize" -> limit;
                        case "setStorageContents" -> {
                            String next = fault; fault = "";
                            if (next.equals("BEFORE")) throw new IllegalStateException("test before");
                            if (next.equals("ALTER_PEDESTAL")) {
                                Runnable hook = beforeWrite;
                                beforeWrite = () -> {};
                                hook.run();
                                throw new IllegalStateException("test divergent pedestal");
                            }
                            if (next.equals("ALTER_PLAYER")) {
                                inventory.setItem(0, ItemStack.of(Material.DIAMOND));
                                throw new IllegalStateException("test divergent player");
                            }
                            if (!next.equals("IGNORE")) inventory.setContents((ItemStack[]) args[0]);
                            if (next.equals("CREDIT_AND_CALLBACK")) {
                                Runnable hook = beforeWrite;
                                beforeWrite = () -> {};
                                hook.run();
                            }
                            if (next.equals("AFTER")) throw new IllegalStateException("test after");
                            yield null;
                        }
                        default -> throw new AssertionError("Unexpected player inventory call: " + method.getName());
                    });
        }
    }
    private static void fill(List<Inventory> inventories, SlimeworksItems items, int count) {
        for (int i = 0; i < inventories.size(); i++) {
            Inventory inventory = inventories.get(i);
            inventory.clear();
            boolean cardinal = OFFSETS[i][0] == 0 || OFFSETS[i][1] == 0;
            inventory.setItem(0, amount(cardinal ? items.lump(false, 1) : ItemStack.of(Material.STONE), count));
        }
    }
    private static List<ItemStack[]> snapshots(List<Inventory> inventories) {
        return inventories.stream().map(AncientAltarNativeChecks::snapshot).toList();
    }
    private static boolean same(List<ItemStack[]> expected, List<Inventory> inventories) {
        for (int i = 0; i < inventories.size(); i++) if (!Arrays.equals(expected.get(i), snapshot(inventories.get(i)))) return false;
        return true;
    }
    private static ItemStack amount(ItemStack stack, int count) {
        ItemStack copy = stack.clone(); copy.setAmount(count); return copy;
    }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String reason) { if (!valid) throw new AssertionError(reason); }
}
