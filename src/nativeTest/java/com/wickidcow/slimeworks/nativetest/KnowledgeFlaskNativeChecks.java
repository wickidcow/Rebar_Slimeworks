package com.wickidcow.slimeworks.nativetest;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
import com.wickidcow.slimeworks.KnowledgeFlaskListener;
import com.wickidcow.slimeworks.KnowledgeFlaskListener.Status;
import com.wickidcow.slimeworks.MagicWorkbenchRecipes;
import com.wickidcow.slimeworks.MetalResource;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class KnowledgeFlaskNativeChecks {
    private KnowledgeFlaskNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.knowledgeflask.use");
        check(permission != null && permission.getDefault().getValue(false), "Flask permission missing");
        check(RebarItem.isRebarItem(items.filledFlask(), new NamespacedKey("slimeworks", "filled_flask_of_knowledge")) &&
                Key.key("minecraft:experience_bottle").equals(items.filledFlask().getData(DataComponentTypes.ITEM_MODEL)),
                "Filled flask must retain native identity and vanilla model");
        testExperience(items, logger);
        testInteractionGuard(items, logger);
        testRollbackConflicts(items, logger);
        testCarrierGuards(world, items, logger);
        testCrafting(world, items, addon, logger);
        logger.info("SLIMEWORKS_NATIVE_KNOWLEDGE_FLASK_PASS (XP conversion, failure handling and two exact grids)");
    }

    private static void testExperience(SlimeworksItems items, Logger logger) {
        var machine = new KnowledgeFlaskListener(items, logger);
        var fixture = new Fixture();
        Player player = fixture.player;
        fixture.storage.setItem(4, items.flaskOfKnowledge());
        var before = snapshot(fixture.storage);
        check(machine.exchange(player, items.flaskOfKnowledge()) == Status.INSUFFICIENT_XP &&
                fixture.points() == 0 && Arrays.equals(before, snapshot(fixture.storage)), "Zero XP was accepted");

        fixture.level = 1;
        fixture.progress = 0;
        check(machine.exchange(player, items.flaskOfKnowledge()) == Status.SUCCESS &&
                fixture.points() == 0 && fixture.storage.getItem(0).equals(items.filledFlask()) &&
                fixture.storage.getItem(4) == null, "Level one fill failed");
        check(machine.exchange(player, items.flaskOfKnowledge()) == Status.CHANGED, "Stale flask replay accepted");
        fixture.held = 0;
        check(machine.exchange(player, items.filledFlask()) == Status.SUCCESS &&
                fixture.points() == 7 && fixture.storage.isEmpty(), "Seven-point redemption failed");
        check(machine.exchange(player, items.filledFlask()) == Status.CHANGED, "Redeem replay accepted");

        fixture.held = 4;
        fixture.level = 20;
        fixture.progress = 0.5f;
        fixture.storage.setItem(4, amount(items.flaskOfKnowledge(), 2));
        int oldPoints = fixture.points();
        check(machine.exchange(player, amount(items.flaskOfKnowledge(), 2)) == Status.SUCCESS &&
                fixture.level == 19 && fixture.progress == 0.5f && oldPoints - fixture.points() >= 7 &&
                fixture.storage.getItem(4).equals(items.flaskOfKnowledge()) &&
                fixture.storage.getItem(0).equals(items.filledFlask()), "High-level fill failed");
        check(machine.exchange(player, ItemStack.of(Material.EXPERIENCE_BOTTLE)) == Status.INPUT_MISSING,
                "Ordinary bottle treated as native flask");
        fixture.mode = GameMode.CREATIVE;
        before = snapshot(fixture.storage);
        oldPoints = fixture.points();
        check(machine.exchange(player, items.flaskOfKnowledge()) == Status.INVALID_STATE &&
                fixture.points() == oldPoints && Arrays.equals(before, snapshot(fixture.storage)), "Creative exchange accepted");
        fixture.mode = GameMode.SURVIVAL;

        fixture.storage.clear();
        for (int i = 0; i < 36; i++) fixture.storage.setItem(i, ItemStack.of(Material.DIRT, 64));
        fixture.storage.setItem(4, amount(items.flaskOfKnowledge(), 2));
        before = snapshot(fixture.storage);
        check(machine.exchange(player, amount(items.flaskOfKnowledge(), 2)) == Status.OUTPUT_BLOCKED &&
                fixture.points() == oldPoints && Arrays.equals(before, snapshot(fixture.storage)), "Full storage consumed XP");
        fixture.storage.setItem(4, items.flaskOfKnowledge());
        check(machine.exchange(player, items.flaskOfKnowledge()) == Status.SUCCESS &&
                fixture.storage.getItem(4).equals(items.filledFlask()), "Last flask did not free capacity");

        // Fault-injection uses real Paper storage plus an isolated XP simulation.
        for (boolean filling : List.of(true, false)) {
            for (String failure : List.of("BEFORE", "AFTER", "IGNORE")) {
                fixture.storage.clear();
                fixture.level = 5;
                fixture.progress = 0.25f;
                ItemStack input = filling ? items.flaskOfKnowledge() : items.filledFlask();
                fixture.storage.setItem(4, input);
                before = snapshot(fixture.storage);
                oldPoints = fixture.points();
                fixture.storageFailure = failure;
                check(machine.exchange(player, input) == Status.COMMIT_FAILED &&
                        fixture.points() == oldPoints && Arrays.equals(before, snapshot(fixture.storage)),
                        "Storage write failure did not roll back: " + filling + "/" + failure);

                fixture.xpFailure = failure;
                check(machine.exchange(player, input) == Status.COMMIT_FAILED &&
                        fixture.points() == oldPoints && Arrays.equals(before, snapshot(fixture.storage)),
                        "XP write failure did not roll back: " + filling + "/" + failure);
            }
        }
    }

    private static void testRollbackConflicts(SlimeworksItems items, Logger logger) {
        var machine = new KnowledgeFlaskListener(items, logger);
        var fixture = new Fixture();
        var empty = items.flaskOfKnowledge();
        var filled = items.filledFlask();
        var unrelated = ItemStack.of(Material.DIAMOND, 3);
        fixture.level = 5;
        fixture.storage.setItem(4, empty);
        fixture.storageAfterWrite = () -> fixture.storage.setItem(9, unrelated);
        check(machine.exchange(fixture.player, empty) == Status.COMMIT_FAILED &&
                fixture.level == 4 && filled.equals(fixture.storage.getItem(0)) &&
                fixture.storage.getItem(4) == null && unrelated.equals(fixture.storage.getItem(9)),
                "Ambiguous flask credit erased unrelated storage or refunded XP");

        fixture.storage.clear();
        fixture.level = 5;
        fixture.storage.setItem(4, empty);
        fixture.storageAfterWrite = () -> fixture.level = 12;
        check(machine.exchange(fixture.player, empty) == Status.COMMIT_FAILED &&
                fixture.level == 12 && empty.equals(fixture.storage.getItem(4)) &&
                fixture.storage.getItem(0) == null,
                "Rollback overwrote unrelated XP during filled flask credit");

        fixture.storage.clear();
        fixture.level = 5;
        fixture.storage.setItem(4, filled);
        fixture.storageAfterWrite = () -> fixture.storage.setItem(9, unrelated);
        check(machine.exchange(fixture.player, filled) == Status.COMMIT_FAILED &&
                fixture.level == 5 && fixture.storage.getItem(4) == null &&
                unrelated.equals(fixture.storage.getItem(9)),
                "Ambiguous flask debit erased unrelated storage or granted XP");

        fixture.storage.clear();
        fixture.storage.setItem(4, filled);
        fixture.xpAfterWrite = () -> fixture.level = 12;
        check(machine.exchange(fixture.player, filled) == Status.COMMIT_FAILED &&
                fixture.level == 12 && fixture.storage.getItem(4) == null,
                "Ambiguous XP credit was overwritten or flask refunded");

        fixture.storage.setItem(4, filled);
        int points = fixture.points();
        check(machine.exchange(fixture.player, filled) == Status.SUCCESS &&
                fixture.points() == points + 7 && fixture.storage.isEmpty(),
                "Rollback conflict did not release exchange guard");
    }

    private static void testInteractionGuard(SlimeworksItems items, Logger logger) {
        var machine = new KnowledgeFlaskListener(items, logger);
        var nested = new KnowledgeFlaskListener(items, logger);
        var fixture = new Fixture();
        fixture.level = 5;
        ItemStack input = amount(items.flaskOfKnowledge(), 2);
        fixture.storage.setItem(4, input);
        var before = snapshot(fixture.storage);
        int points = fixture.points();
        fixture.allowed = false;
        check(machine.exchange(fixture.player, input) == Status.INVALID_STATE &&
                fixture.points() == points && Arrays.equals(before, snapshot(fixture.storage)), "Permission bypass");
        fixture.allowed = true;
        fixture.online = false;
        check(machine.exchange(fixture.player, input) == Status.INVALID_STATE &&
                fixture.points() == points && Arrays.equals(before, snapshot(fixture.storage)), "Offline exchange");
        fixture.online = true;

        var click = click(fixture, input, EquipmentSlot.HAND);
        fixture.permissionCallback = () -> {
            check(nested.exchange(fixture.player, input) == Status.CHANGED, "Recursive permission exchange");
            click.setCancelled(false);
        };
        fixture.xpCallback = () -> check(nested.exchange(fixture.player, input) == Status.CHANGED,
                "Recursive XP callback exchange");
        machine.onInteract(click);
        check(click.useItemInHand() == Event.Result.DENY && fixture.level == 4 &&
                fixture.storage.getItem(4).equals(items.flaskOfKnowledge()) &&
                fixture.storage.getItem(0).equals(items.filledFlask()), "Guarded fill must charge exactly once");

        fixture.held = 0;
        points = fixture.points();
        before = snapshot(fixture.storage);
        var offhand = click(fixture, items.filledFlask(), EquipmentSlot.OFF_HAND);
        machine.onInteract(offhand);
        check(offhand.useItemInHand() == Event.Result.DENY && fixture.points() == points &&
                Arrays.equals(before, snapshot(fixture.storage)), "Native offhand bottle fell through");
        var vanilla = click(fixture, ItemStack.of(Material.EXPERIENCE_BOTTLE), EquipmentSlot.OFF_HAND);
        machine.onInteract(vanilla);
        check(vanilla.useItemInHand() == Event.Result.ALLOW, "Vanilla bottle blocked");

        var failing = click(fixture, items.filledFlask(), EquipmentSlot.HAND);
        fixture.permissionCallback = () -> {
            failing.setCancelled(false);
            throw new IllegalStateException("test permission failure");
        };
        boolean threw = false;
        try { machine.onInteract(failing); }
        catch (IllegalStateException expected) { threw = true; }
        check(threw && failing.useItemInHand() == Event.Result.DENY &&
                fixture.points() == points && Arrays.equals(before, snapshot(fixture.storage)),
                "Failed authorization reopened vanilla use or changed state");

        fixture.permissionCallback = () -> fixture.held = 4;
        check(machine.exchange(fixture.player, items.filledFlask()) == Status.CHANGED &&
                fixture.points() == points && Arrays.equals(before, snapshot(fixture.storage)), "Stale selection accepted");
        fixture.held = 0;
        check(machine.exchange(fixture.player, items.filledFlask()) == Status.SUCCESS &&
                fixture.points() == points + 7 && fixture.storage.getItem(0) == null,
                "Guard did not release for next redemption");
    }

    private static void testCarrierGuards(World world, SlimeworksItems items, Logger logger) {
        var machine = new KnowledgeFlaskListener(items, logger);
        var fixture = new Fixture();
        fixture.level = 5;
        int points = fixture.points();
        var empty = items.flaskOfKnowledge();
        var filled = items.filledFlask();
        var staleEmpty = staleSchema(empty);
        var staleFilled = staleSchema(filled);
        check(!staleEmpty.isSimilar(empty) && !staleFilled.isSimilar(filled) &&
                RebarItem.isRebarItem(staleEmpty, new NamespacedKey("slimeworks", "flask_of_knowledge")) &&
                RebarItem.isRebarItem(staleFilled, new NamespacedKey("slimeworks", "filled_flask_of_knowledge")),
                "Stale schema fixture must retain identity but differ from canonical template");
        for (var stale : List.of(staleEmpty, staleFilled)) {
            fixture.storage.setItem(4, stale);
            var before = snapshot(fixture.storage);
            check(machine.exchange(fixture.player, stale) == Status.INPUT_MISSING,
                    "Stale schema allowed XP exchange");
            for (var hand : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
                var event = click(fixture, stale, hand);
                machine.onInteract(event);
                check(event.useItemInHand() == Event.Result.DENY &&
                        points == fixture.points() && Arrays.equals(before, snapshot(fixture.storage)),
                        "Stale flask fell through or changed XP/storage");
            }
        }

        var vanillaFilled = ItemStack.of(Material.EXPERIENCE_BOTTLE);
        var vanillaEmpty = ItemStack.of(Material.GLASS_BOTTLE);
        var visualOnly = ItemStack.of(Material.GLASS_BOTTLE);
        visualOnly.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:flask_of_knowledge"));
        Projectile projectile = (Projectile) Proxy.newProxyInstance(Projectile.class.getClassLoader(),
                new Class<?>[]{Projectile.class}, (self, method, args) -> {
                    throw new AssertionError("Unexpected projectile access");
                });
        Block carrier = world.getBlockAt(54, world.getMinHeight() + 59, 54);
        var original = carrier.getBlockData();
        try {
            carrier.setType(Material.DISPENSER, false);
            for (var item : List.of(empty, filled, staleEmpty, staleFilled, vanillaEmpty, vanillaFilled, visualOnly)) {
                boolean nativeFlask = List.of(empty, filled, staleEmpty, staleFilled).contains(item);
                var dispense = new BlockDispenseEvent(carrier, item.clone(), new Vector());
                machine.onDispense(dispense);
                check(dispense.isCancelled() == nativeFlask, "Wrong flask dispenser guard");
                if (item.getType() == Material.EXPERIENCE_BOTTLE) {
                    var launch = new PlayerLaunchProjectileEvent(fixture.player, item.clone(), projectile);
                    machine.onLaunch(launch);
                    check(launch.isCancelled() == nativeFlask, "Wrong flask projectile guard");
                }
                if (!nativeFlask) {
                    var event = click(fixture, item, EquipmentSlot.HAND);
                    machine.onInteract(event);
                    check(event.useItemInHand() == Event.Result.ALLOW, "Non-native carrier blocked");
                }
            }
            carrier.setType(Material.DROPPER, false);
            for (var item : List.of(empty, filled, staleEmpty, staleFilled)) {
                var drop = new BlockDispenseEvent(carrier, item.clone(), new Vector());
                machine.onDispense(drop);
                check(!drop.isCancelled(), "Native flask dropper transport blocked");
            }
        } finally {
            carrier.setBlockData(original, false);
        }
        check(points == fixture.points(), "Carrier guard changed XP");
    }

    private static ItemStack staleSchema(ItemStack template) {
        var stale = template.clone();
        var meta = stale.getItemMeta();
        meta.getPersistentDataContainer().set(new NamespacedKey("slimeworks", "item_schema_version"),
                PersistentDataType.INTEGER, 0);
        stale.setItemMeta(meta);
        return stale;
    }

    private static PlayerInteractEvent click(Fixture fixture, ItemStack item, EquipmentSlot hand) {
        var event = new PlayerInteractEvent(fixture.player, Action.RIGHT_CLICK_AIR, item,
                null, BlockFace.UP, hand);
        event.setUseItemInHand(Event.Result.ALLOW);
        return event;
    }

    private static void testCrafting(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var catalog = MagicWorkbenchRecipes.catalog(items);
        var flask = catalog.stream().filter(r -> r.id().equals("craft_flask_of_knowledge")).findFirst().orElseThrow();
        var glass = catalog.stream().filter(r -> r.id().equals("craft_magical_glass")).findFirst().orElseThrow();
        ItemStack lump = items.lump(false, 2), pane = ItemStack.of(Material.GLASS_PANE), filled = items.filledFlask();
        check(Arrays.equals(flask.inputs(), new ItemStack[]{null,null,null,lump,pane,lump,null,lump,null}) &&
                flask.output().equals(amount(items.flaskOfKnowledge(), 8)), "Flask grid/yield mismatch");
        check(Arrays.equals(glass.inputs(), new ItemStack[]{lump,items.dust(MetalResource.GOLD),lump,
                filled,pane,filled,lump,filled,lump}), "Magical Glass grid mismatch");

        Block table = world.getBlockAt(54, world.getMinHeight() + 59, 54);
        Block input = table.getRelative(BlockFace.EAST), shelf = table.getRelative(BlockFace.WEST);
        Block chest = input.getRelative(BlockFace.EAST);
        table.setType(Material.CRAFTING_TABLE, false);
        input.setType(Material.DISPENSER, false);
        shelf.setType(Material.BOOKSHELF, false);
        Inventory inv = ((Dispenser) input.getState()).getInventory();
        var local = new EnhancedCraftingListener(items, logger);
        try {
            inv.setContents(flask.inputs());
            check(local.craftMagic(table) == Outcome.CRAFTED &&
                    inv.getItem(0).equals(amount(items.flaskOfKnowledge(), 8)), "Eight flask output failed");
            inv.setContents(glass.inputs());
            inv.setItem(3, ItemStack.of(Material.EXPERIENCE_BOTTLE));
            var before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(before, snapshot(inv)), "Ordinary bottle accepted by Magical Glass");
            inv.setContents(glass.inputs());
            check(local.craftMagic(table) == Outcome.CRAFTED && inv.getItem(0).equals(items.magicalGlass()),
                    "Magical Glass failed");
            inv.setContents(doubled(glass.inputs()));
            before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.OUTPUT_BLOCKED && Arrays.equals(before, snapshot(inv)),
                    "Blocked full-grid Magical Glass consumed inputs");

            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                check(chests.markPlacedBlock(chest, items.outputChest()), "Cannot mark flask test chest");
                var routed = new EnhancedCraftingListener(items, logger, chests);
                for (var recipe : List.of(flask, glass)) {
                    inv.setContents(doubled(recipe.inputs()));
                    for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                    before = snapshot(inv);
                    var outputBefore = snapshot(output);
                    check(routed.craftMagic(table) == Outcome.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inv)) && Arrays.equals(outputBefore, snapshot(output)),
                            "Full flask/glass destination consumed input");
                    output.clear();
                    check(routed.craftMagic(table) == Outcome.CRAFTED &&
                            Arrays.equals(recipe.inputs(), snapshot(inv)) &&
                            output.getItem(0).equals(recipe.output()), "Routed first craft failed");
                    check(routed.craftMagic(table) == Outcome.CRAFTED && inv.isEmpty() &&
                            output.getItem(0).equals(amount(recipe.output(), 2 * recipe.output().getAmount())),
                            "Routed second craft failed");
                }
            } finally { output.clear(); chest.setType(Material.AIR, false); }
        } finally {
            inv.clear();
            for (Block block : List.of(table, input, shelf)) block.setType(Material.AIR, false);
        }
    }

    private static final class Fixture {
        final Inventory storage = Bukkit.createInventory(null, 36);
        int level = 0, held = 4;
        float progress = 0;
        GameMode mode = GameMode.SURVIVAL;
        String storageFailure = "", xpFailure = "";
        boolean online = true, allowed = true;
        Runnable permissionCallback = () -> {}, xpCallback = () -> {};
        Runnable storageAfterWrite = () -> {}, xpAfterWrite = () -> {};
        final PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                    case "getHeldItemSlot" -> held;
                    case "getMaxStackSize" -> storage.getMaxStackSize();
                    case "getStorageContents" -> snapshot(storage);
                    case "setStorageContents" -> {
                        String fault = storageFailure; storageFailure = "";
                        if (fault.equals("BEFORE")) throw new IllegalStateException("test storage before");
                        if (!fault.equals("IGNORE")) storage.setContents((ItemStack[]) args[0]);
                        Runnable callback = storageAfterWrite; storageAfterWrite = () -> {};
                        callback.run();
                        if (fault.equals("AFTER")) throw new IllegalStateException("test storage after");
                        yield null;
                    }
                    default -> throw new AssertionError("Unexpected inventory call: " + method.getName());
                });
        final Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                    case "getInventory" -> inventory;
                    case "getGameMode" -> mode;
                    case "isOnline" -> online;
                    case "hasPermission" -> {
                        Runnable callback = permissionCallback; permissionCallback = () -> {};
                        callback.run();
                        yield allowed;
                    }
                    case "sendActionBar" -> null;
                    case "getLevel" -> level;
                    case "getExp" -> progress;
                    case "calculateTotalExperiencePoints" -> points();
                    case "setLevel" -> { writeXP(() -> level = (Integer) args[0]); yield null; }
                    case "setExp" -> { writeXP(() -> progress = (Float) args[0]); yield null; }
                    case "setExperienceLevelAndProgress" -> {
                        writeXP(() -> {
                            int target = (Integer) args[0];
                            int l = 0;
                            while (base(l + 1) <= target) l++;
                            level = l; progress = (target - base(l)) / (float) (base(l + 1) - base(l));
                        });
                        yield null;
                    }
                    default -> throw new AssertionError("Unexpected player call: " + method.getName());
                });
        void writeXP(Runnable write) {
            Runnable callback = xpCallback; xpCallback = () -> {};
            callback.run();
            String fault = xpFailure; xpFailure = "";
            if (fault.equals("BEFORE")) throw new IllegalStateException("test XP before");
            if (!fault.equals("IGNORE")) write.run();
            Runnable after = xpAfterWrite; xpAfterWrite = () -> {};
            after.run();
            if (fault.equals("AFTER")) throw new IllegalStateException("test XP after");
        }
        int points() { return base(level) + Math.round(progress * (base(level + 1) - base(level))); }
        static int base(int l) {
            if (l <= 16) return l*l + 6*l;
            if (l <= 31) return (5*l*l - 81*l + 720)/2;
            return (9*l*l - 325*l + 4440)/2;
        }
    }

    private static ItemStack amount(ItemStack stack, int n) { ItemStack copy = stack.clone(); copy.setAmount(n); return copy; }
    private static ItemStack[] doubled(ItemStack[] source) {
        return Arrays.stream(source).map(stack -> stack == null ? null : amount(stack, 2 * stack.getAmount())).toArray(ItemStack[]::new);
    }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
