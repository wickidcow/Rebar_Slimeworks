package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TableSawListener;
import com.wickidcow.slimeworks.TableSawListener.Status;
import com.wickidcow.slimeworks.TableSawRecipes;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.logging.Logger;

final class TableSawNativeChecks {
    private TableSawNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.tablesaw.use");
        check(permission != null && permission.getDefault().getValue(false), "Missing default saw permission");
        Block saw = world.getBlockAt(58, world.getMinHeight() + 51, 58);
        Block base = saw.getRelative(BlockFace.DOWN);
        Block east = saw.getRelative(BlockFace.EAST), west = saw.getRelative(BlockFace.WEST);
        Block north = saw.getRelative(BlockFace.NORTH), south = saw.getRelative(BlockFace.SOUTH);
        saw.setType(Material.STONECUTTER, false);
        base.setType(Material.IRON_BLOCK, false);
        east.setType(Material.SMOOTH_STONE_SLAB, false);
        west.setType(Material.SMOOTH_STONE_SLAB, false);
        // A real Bukkit storage inventory, exposed through a test-only
        // PlayerInventory proxy. Any equipment or full-contents writes fail.
        Inventory storage = Bukkit.createInventory(null, 36);
        PlayerInventory player = storageProxy(storage);
        var machine = new TableSawListener(null, logger);
        try {
            check(TableSawListener.hasStructure(saw), "E/W saw invalid");
            east.setType(Material.AIR, false);
            check(!TableSawListener.hasStructure(saw), "Missing support accepted");
            east.setType(Material.SMOOTH_STONE_SLAB, false);
            base.setType(Material.AIR, false);
            check(!TableSawListener.hasStructure(saw), "Missing base accepted");
            base.setType(Material.IRON_BLOCK, false);
            var catalog = TableSawRecipes.catalog();
            // Verify against the actual server tags rather than the generator's
            // own list or a fixed count that becomes stale with a Minecraft update.
            assertRegistryCoverage(catalog);
            var unique = new HashSet<Material>();
            for (var recipe : catalog) {
                check(unique.add(recipe.inputMaterial()), "Duplicate saw input");
                storage.clear();
                storage.setItem(4, amount(recipe.input(), 2));
                check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.getItem(4).equals(recipe.input()) && storage.getItem(0).equals(recipe.output()),
                        "First saw quantity mismatch: " + recipe.id());
                check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.getItem(4) == null && storage.getItem(0).equals(amount(recipe.output(), recipe.count() * 2)),
                        "Second saw quantity mismatch: " + recipe.id());
                check(machine.cut(saw, player, recipe.input()) == Status.CHANGED, "Stale hand duplicated output");
            }

            storage.clear();
            ItemStack fake = ItemStack.of(Material.OAK_LOG);
            fake.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Custom Log")));
            storage.setItem(4, fake);
            var before = snapshot(storage);
            check(machine.cut(saw, player, fake) == Status.INPUT_MISSING && Arrays.equals(before, snapshot(storage)),
                    "Modified wood was accepted");

            storage.clear();
            for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, ItemStack.of(Material.OAK_LOG, 2));
            before = snapshot(storage);
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.OUTPUT_BLOCKED &&
                    Arrays.equals(before, snapshot(storage)), "Full player inventory consumed logs");
            // Two compatible partial stacks can together receive exactly eight.
            storage.setItem(0, ItemStack.of(Material.OAK_PLANKS, 60));
            storage.setItem(1, ItemStack.of(Material.OAK_PLANKS, 60));
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(0).getAmount() == 64 && storage.getItem(1).getAmount() == 64 &&
                    storage.getItem(4).getAmount() == 1, "Partial stack capacity failed");
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(4).equals(ItemStack.of(Material.OAK_PLANKS, 8)),
                    "Last input must free its own storage slot");

            // Invalid and reduced player stack limits must never consume
            // a held input or overfill any slot. The positive 8-item limit
            // is enough for the exact normal log output.
            var configuredLimit = new java.util.concurrent.atomic.AtomicInteger(0);
            var limitedPlayer = storageProxy(storage, configuredLimit::get);
            storage.clear();
            storage.setItem(4, ItemStack.of(Material.OAK_LOG, 2));
            before = snapshot(storage);
            check(machine.cut(saw, limitedPlayer, storage.getItem(4).clone()) == Status.INVALID_INVENTORY &&
                    Arrays.equals(before, snapshot(storage)), "Zero-limit saw consumed input");
            configuredLimit.set(1);
            check(machine.cut(saw, limitedPlayer, storage.getItem(4).clone()) == Status.INVALID_INVENTORY &&
                    Arrays.equals(before, snapshot(storage)), "Reduced-limit saw consumed overstacked input");
            configuredLimit.set(8);
            check(machine.cut(saw, limitedPlayer, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(4).equals(ItemStack.of(Material.OAK_LOG)) &&
                    storage.getItem(0).equals(ItemStack.of(Material.OAK_PLANKS, 8)),
                    "Saw did not recover at a valid reduced stack limit");

            north.setType(Material.CHEST, false);
            Inventory output = ((Chest) north.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                check(chests.markPlacedBlock(north, items.outputChest()), "Cannot mark saw Output Chest");
                var routed = new TableSawListener(chests, logger);
                storage.clear();
                storage.setItem(4, ItemStack.of(Material.CRIMSON_STEM, 2));
                for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                before = snapshot(storage);
                var destBefore = snapshot(output);
                check(routed.cut(saw, player, storage.getItem(4).clone()) == Status.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(storage)) && Arrays.equals(destBefore, snapshot(output)),
                        "Blocked external result must not fall back or debit held item");
                output.clear();
                check(routed.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.getItem(4).equals(ItemStack.of(Material.CRIMSON_STEM)) &&
                        output.getItem(0).equals(ItemStack.of(Material.CRIMSON_PLANKS, 8)),
                        "Output Chest saw result mismatch");
                check(routed.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                        storage.isEmpty() && output.getItem(0).equals(ItemStack.of(Material.CRIMSON_PLANKS, 16)),
                        "Repeated routed saw result mismatch");
            } finally {
                output.clear();
                north.setType(Material.AIR, false);
            }
            east.setType(Material.AIR, false);
            west.setType(Material.AIR, false);
            north.setType(Material.SMOOTH_STONE_SLAB, false);
            south.setType(Material.SMOOTH_STONE_SLAB, false);
            check(TableSawListener.hasStructure(saw), "N/S saw invalid");
            storage.setItem(4, ItemStack.of(Material.BAMBOO_PLANKS));
            check(machine.cut(saw, player, storage.getItem(4).clone()) == Status.CRAFTED &&
                    storage.getItem(0).equals(ItemStack.of(Material.STICK, 4)), "Bamboo planks did not yield four sticks");
            assertInteractionPath(saw, machine, storage, player);
        } finally {
            storage.clear();
            for (Block b : List.of(saw, base, east, west, north, south)) b.setType(Material.AIR, false);
        }
        assertUnloadedAnchorRejected();
        assertDeniedAndAsyncPreflight(items, machine, logger);
        logger.info("SLIMEWORKS_NATIVE_TABLE_SAW_PASS (" + TableSawRecipes.catalog().size() +
                " recipes, storage-only debit, routing, interaction denials and unloaded-anchor guard)");
    }


    /** Public listener coverage with a proxy Player and real Paper storage; no connected client. */
    private static void assertInteractionPath(Block saw, TableSawListener machine, Inventory storage,
                                              PlayerInventory inventory) {
        var allowed = interactionPlayer(inventory, true);
        var denied = interactionPlayer(inventory, false);
        storage.clear();
        storage.setItem(4, ItemStack.of(Material.OAK_LOG, 2));
        var before = snapshot(storage);
        var blockDenied = click(allowed, saw, storage.getItem(4).clone(), org.bukkit.inventory.EquipmentSlot.HAND);
        blockDenied.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        machine.onInteract(blockDenied);
        var itemDenied = click(allowed, saw, storage.getItem(4).clone(), org.bukkit.inventory.EquipmentSlot.HAND);
        itemDenied.setUseInteractedBlock(org.bukkit.event.Event.Result.ALLOW);
        itemDenied.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        machine.onInteract(itemDenied);
        machine.onInteract(click(denied, saw, storage.getItem(4).clone(), org.bukkit.inventory.EquipmentSlot.HAND));
        machine.onInteract(click(allowed, saw, storage.getItem(4).clone(), org.bukkit.inventory.EquipmentSlot.OFF_HAND));
        machine.onInteract(new org.bukkit.event.player.PlayerInteractEvent(allowed,
                org.bukkit.event.block.Action.LEFT_CLICK_BLOCK, storage.getItem(4).clone(), saw,
                BlockFace.UP, org.bukkit.inventory.EquipmentSlot.HAND));
        machine.onInteract(click(allowed, saw, ItemStack.of(Material.OAK_LOG), org.bukkit.inventory.EquipmentSlot.HAND));
        check(Arrays.equals(before, snapshot(storage)), "Denied/offhand/left-click/stale saw event changed storage");

        var valid = click(allowed, saw, storage.getItem(4).clone(), org.bukkit.inventory.EquipmentSlot.HAND);
        machine.onInteract(valid);
        check(valid.useInteractedBlock() == org.bukkit.event.Event.Result.DENY &&
                storage.getItem(4).equals(ItemStack.of(Material.OAK_LOG)) &&
                storage.getItem(0).equals(ItemStack.of(Material.OAK_PLANKS, 8)),
                "Authorized saw interaction failed or opened the vanilla stonecutter");
        var after = snapshot(storage);
        machine.onInteract(click(allowed, saw, ItemStack.of(Material.OAK_LOG, 2), org.bukkit.inventory.EquipmentSlot.HAND));
        check(Arrays.equals(after, snapshot(storage)), "Stale repeated saw click duplicated output");
        machine.onInteract(click(allowed, saw, storage.getItem(4).clone(), org.bukkit.inventory.EquipmentSlot.HAND));
        check(storage.getItem(4) == null && storage.getItem(0).equals(ItemStack.of(Material.OAK_PLANKS, 16)),
                "Second authorized saw interaction failed exact conservation");

        // Full inventory through the actual event path, not just direct cut().
        for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
        storage.setItem(4, ItemStack.of(Material.OAK_LOG, 2));
        before = snapshot(storage);
        machine.onInteract(click(allowed, saw, storage.getItem(4).clone(), org.bukkit.inventory.EquipmentSlot.HAND));
        check(Arrays.equals(before, snapshot(storage)), "Blocked saw interaction consumed input");
    }

    private static org.bukkit.entity.Player interactionPlayer(PlayerInventory inventory, boolean permitted) {
        return (org.bukkit.entity.Player) Proxy.newProxyInstance(org.bukkit.entity.Player.class.getClassLoader(),
                new Class<?>[]{org.bukkit.entity.Player.class}, (self, method, args) -> switch (method.getName()) {
                    case "getInventory" -> inventory;
                    case "hasPermission" -> permitted;
                    case "sendActionBar" -> null;
                    case "toString" -> "TableSawInteractionProxy";
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> throw new AssertionError("Unexpected saw player access: " + method.getName());
                });
    }

    private static org.bukkit.event.player.PlayerInteractEvent click(org.bukkit.entity.Player player, Block saw,
            ItemStack item, org.bukkit.inventory.EquipmentSlot hand) {
        return new org.bukkit.event.player.PlayerInteractEvent(player, org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK,
                item, saw, BlockFace.UP, hand);
    }

    /** A proxy sentinel fails if hasStructure reads an unloaded anchor's block data. */
    private static void assertUnloadedAnchorRejected() {
        World unloaded = (World) Proxy.newProxyInstance(World.class.getClassLoader(),
                new Class<?>[]{World.class}, (self, method, args) -> {
                    if (method.getName().equals("isChunkLoaded")) return false;
                    throw new AssertionError("Unexpected unloaded world access: " + method.getName());
                });
        Block anchor = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (self, method, args) -> switch (method.getName()) {
                    case "getWorld" -> unloaded;
                    case "getX", "getZ" -> 16;
                    default -> throw new AssertionError("Read unloaded saw block: " + method.getName());
                });
        check(!TableSawListener.hasStructure(anchor), "Unloaded saw anchor was accepted");
    }

    /** Denied callbacks must not consult any world blocks; async public saw calls
     * must return before even attempting a chunk lookup or inventory read. */
    private static void assertDeniedAndAsyncPreflight(SlimeworksItems items, TableSawListener saw, Logger logger) {
        Block unreadable = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (self, method, args) -> {
                    throw new AssertionError("Denied or async machine read block: " + method.getName());
                });
        var player = interactionPlayer(null, true);
        var input = ItemStack.of(Material.OAK_LOG);
        List<java.util.function.Consumer<org.bukkit.event.player.PlayerInteractEvent>> handlers = List.of(
                saw::onInteract,
                new com.wickidcow.slimeworks.CompressorListener(items, null, logger)::onInteract,
                new com.wickidcow.slimeworks.OreCrusherListener(items, null, logger)::onInteract,
                new com.wickidcow.slimeworks.JuicerListener(items, null, logger)::onInteract);
        for (var handler : handlers) {
            var blockDenied = click(player, unreadable, input, org.bukkit.inventory.EquipmentSlot.HAND);
            blockDenied.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            handler.accept(blockDenied);
            var itemDenied = click(player, unreadable, input, org.bukkit.inventory.EquipmentSlot.HAND);
            itemDenied.setUseInteractedBlock(org.bukkit.event.Event.Result.ALLOW);
            itemDenied.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            handler.accept(itemDenied);
            check(itemDenied.useInteractedBlock() == org.bukkit.event.Event.Result.ALLOW,
                    "Denied machine changed the independent block result");
        }
        var asyncEvent = click(player, unreadable, input, org.bukkit.inventory.EquipmentSlot.HAND);
        asyncEvent.setUseInteractedBlock(org.bukkit.event.Event.Result.ALLOW);
        asyncEvent.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
        var probe = new java.util.concurrent.FutureTask<Boolean>(() -> {
            saw.onInteract(asyncEvent);
            return !TableSawListener.hasStructure(unreadable) &&
                    saw.cut(unreadable, null, input) == Status.INVALID_STRUCTURE;
        });
        Thread worker = Thread.ofVirtual().start(probe);
        try {
            check(probe.get(3, java.util.concurrent.TimeUnit.SECONDS),
                    "Off-thread saw accepted structure or touched inventory");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Saw thread probe interrupted", failure);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            throw new AssertionError("Saw thread admission failed", failure);
        } finally {
            worker.interrupt();
        }
        logger.info("SLIMEWORKS_NATIVE_MANUAL_PREFLIGHT_PASS (denied block reads, off-thread saw refusal)");
    }

    private static void assertRegistryCoverage(List<TableSawRecipes.Recipe> catalog) {
        var byInput = new java.util.EnumMap<Material, TableSawRecipes.Recipe>(Material.class);
        for (var recipe : catalog) check(byInput.put(recipe.inputMaterial(), recipe) == null, "Duplicate saw recipe");
        for (Material planks : Tag.PLANKS.getValues()) {
            if (!planks.isItem()) continue;
            var recipe = byInput.get(planks);
            check(recipe != null && recipe.outputMaterial() == Material.STICK && recipe.count() == 4,
                    "Registry plank missing from Table Saw: " + planks);
        }
        for (Material log : Tag.LOGS.getValues()) {
            if (!log.isItem()) continue;
            var recipe = byInput.get(log);
            check(recipe != null, "Registry log/wood variant missing from Table Saw: " + log);
            if (log == Material.BAMBOO_BLOCK || log == Material.STRIPPED_BAMBOO_BLOCK) {
                check(recipe.outputMaterial() == Material.BAMBOO_PLANKS && recipe.count() == 4,
                        "Bamboo raw block yield must be four planks");
            } else {
                check(Tag.PLANKS.isTagged(recipe.outputMaterial()) && recipe.count() == 8,
                        "Log must produce eight planks: " + log);
                String name = log.name().replaceFirst("^STRIPPED_", "")
                        .replaceFirst("_(LOG|WOOD|STEM|HYPHAE)$", "");
                check(recipe.outputMaterial().name().equals(name + "_PLANKS"),
                        "Wrong wood family for " + log);
            }
        }
        // The active target is 26.3: Poplar must really exist and be covered,
        // even if a server's custom tags accidentally omit it.
        Material poplar = Material.getMaterial("POPLAR_PLANKS");
        check(poplar != null && byInput.containsKey(poplar), "Minecraft 26.3 Poplar planks missing");
        for (String variant : List.of("POPLAR_LOG", "STRIPPED_POPLAR_LOG", "POPLAR_WOOD", "STRIPPED_POPLAR_WOOD")) {
            Material input = Material.getMaterial(variant);
            check(input != null && byInput.containsKey(input), "Missing Poplar variant: " + variant);
            check(byInput.get(input).outputMaterial() == poplar && byInput.get(input).count() == 8,
                    "Incorrect Poplar yield: " + variant);
        }
        for (Material bamboo : List.of(Material.BAMBOO_BLOCK, Material.STRIPPED_BAMBOO_BLOCK)) {
            var recipe = byInput.get(bamboo);
            check(recipe != null && recipe.outputMaterial() == Material.BAMBOO_PLANKS && recipe.count() == 4,
                    "Missing bamboo block variant");
        }
        check(byInput.get(Material.BAMBOO_MOSAIC) != null &&
                byInput.get(Material.BAMBOO_MOSAIC).outputMaterial() == Material.STICK &&
                byInput.get(Material.BAMBOO_MOSAIC).count() == 4, "Bamboo mosaic missing");
        for (Material excluded : List.of(Material.OAK_SLAB, Material.OAK_DOOR,
                Material.BAMBOO_MOSAIC_SLAB, Material.BAMBOO, Material.MANGROVE_ROOTS)) {
            check(!byInput.containsKey(excluded), "Unexpected raw wood recipe for " + excluded);
        }
    }

    static PlayerInventory storageProxy(Inventory storage) {
        return storageProxy(storage, storage::getMaxStackSize);
    }

    static PlayerInventory storageProxy(Inventory storage, java.util.function.IntSupplier stackLimit) {
        return (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                    case "getHeldItemSlot" -> 4;
                    case "getStorageContents" -> snapshot(storage);
                    case "setStorageContents" -> { storage.setContents((ItemStack[]) args[0]); yield null; }
                    case "getMaxStackSize" -> stackLimit.getAsInt();
                    case "toString" -> "TableSawNativeStorageProxy";
                    default -> throw new AssertionError("Saw accessed non-storage player inventory method: " + method.getName());
                });
    }

    private static ItemStack amount(ItemStack item, int count) {
        ItemStack copy = item.clone();
        copy.setAmount(count);
        return copy;
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(s -> s == null ? null : s.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
