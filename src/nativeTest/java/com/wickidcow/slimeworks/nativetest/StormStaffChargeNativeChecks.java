package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AdvancedRuneListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.StormStaffCharge;
import com.wickidcow.slimeworks.StormStaffCharge.Status;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.logging.Logger;

/** Native PDC, serialization and inventory fault checks; not production registration. */
final class StormStaffChargeNativeChecks {
    private StormStaffChargeNativeChecks() {}
    private static final NamespacedKey USES = new NamespacedKey("slimeworks", "storm_staff_uses_remaining");
    private static final NamespacedKey SCHEMA = new NamespacedKey("slimeworks", "item_schema_version");

    static void run(SlimeworksItems items, Logger logger) {
        check(!RebarRegistry.ITEMS.getKeys().contains(StormStaffCharge.ID), "Unfinished Storm Staff registered");
        var template = items.stormStaffTemplate();
        // Late registration after all ordinary registry/guide and gameplay checks.
        RebarItem.register(RebarItem.class, template.clone());
        check(RebarItem.isRebarItem(template, StormStaffCharge.ID) &&
                Key.key(StormStaffCharge.ID.toString()).equals(template.getData(DataComponentTypes.ITEM_MODEL)) &&
                template.getMaxStackSize() == 1 && !template.hasData(DataComponentTypes.MAX_DAMAGE),
                "Wrong mapped staff identity, stacking or vanilla damage admission");
        var charges = new StormStaffCharge(template, logger);
        var fixture = new Slots(template);
        for (int uses = 8; uses >= 1; uses--) {
            var before = fixture.current();
            check(charges.remaining(before) == uses, "Incorrect charge before use " + uses);
            var roundTrip = ItemStack.deserializeBytes(before.serializeAsBytes());
            check(before.equals(roundTrip) && charges.remaining(roundTrip) == uses, "NBT changed charges");
            fixture.storage.setItem(4, roundTrip);
            check(charges.debit(fixture.player, 4, before) == Status.SPENT, "Charge debit failed");
            int writes = fixture.writes;
            check(charges.debit(fixture.player, 4, before) == Status.CHANGED && fixture.writes == writes,
                    "Stale charge replay debited twice");
            if (uses > 1) check(charges.remaining(fixture.current()) == uses - 1, "Debit did not spend exactly one");
            else check(fixture.current() == null, "Eighth use did not remove staff");
            check(charges.remaining(template) == 8, "Canonical template mutated");
        }
        check(charges.debit(fixture.player, 4, null) == Status.INVALID, "Empty slot admitted");
        var fake = ItemStack.of(Material.STICK);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key(StormStaffCharge.ID.toString()));
        var stack = template.clone(); stack.setAmount(2);
        var missing = template.clone(); missing.editMeta(meta -> meta.getPersistentDataContainer().remove(USES));
        var malformed = template.clone(); malformed.editMeta(meta -> meta.getPersistentDataContainer().set(USES, PersistentDataType.STRING, "8"));
        var future = template.clone(); future.editMeta(meta -> meta.getPersistentDataContainer().set(SCHEMA, PersistentDataType.INTEGER, 2));
        var zero = withUses(template, 0);
        var negative = withUses(template, -1);
        var over = withUses(template, 9);
        var renamed = template.clone(); renamed.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Modified")));
        var repaired = template.clone(); repaired.setData(DataComponentTypes.MAX_DAMAGE, 8);
        for (var invalid : List.of(fake, stack, missing, malformed, future, zero, negative, over, renamed, repaired)) {
            fixture.storage.setItem(4, invalid);
            int writes = fixture.writes;
            check(charges.remaining(invalid) == -1 && charges.debit(fixture.player, 4, invalid) == Status.INVALID &&
                    fixture.writes == writes, "Invalid/modified charge state admitted");
        }
        fixture.storage.clear();
        for (int uses : new int[]{8, 1}) {
            var before = withUses(template, uses);
            fixture.storage.setItem(4, before);
            for (int mode : new int[]{1, 2, 3}) {
                fixture.mode = mode;
                var wanted = mode == 3 ? Status.CHANGED : Status.DEBIT_FAILED;
                check(charges.debit(fixture.player, 4, before) == wanted &&
                        before.equals(fixture.current()), "Failed debit lost a charge at " + uses + "/" + mode);
                fixture.selected = 4;
            }
            fixture.mode = 4;
            check(charges.debit(fixture.player, 4, before) == Status.RECONCILIATION_REQUIRED &&
                    ItemStack.of(Material.DIAMOND).equals(fixture.current()), "Foreign slot edit overwritten");
        }
        fixture.storage.setItem(4, template.clone());
        var other = new StormStaffCharge(template, logger);
        fixture.callback = () -> check(other.debit(fixture.player, 4, fixture.current()) == Status.CHANGED,
                "Recursive debit admitted");
        fixture.mode = 5;
        check(charges.debit(fixture.player, 4, template) == Status.SPENT &&
                charges.remaining(fixture.current()) == 7, "Recursive callback changed charge");
        fixture.callback = () -> {};
        var used = fixture.current();
        var stick = ItemStack.of(Material.STICK);
        var sword = ItemStack.of(Material.DIAMOND_SWORD);
        var book = ItemStack.of(Material.BOOK);
        for (var marked : List.of(template, used, missing, malformed, future, zero, negative, over)) {
            check(StormStaffCharge.reserved(marked), "Reserved marker escaped guard");
            check(!AdvancedRuneListener.allowsAnvilResult(marked, book, template) &&
                    !AdvancedRuneListener.allowsAnvilResult(stick, marked, stick) &&
                    !AdvancedRuneListener.allowsAnvilResult(stick, book, marked) &&
                    !AdvancedRuneListener.allowsGrindstoneResult(marked, null, marked) &&
                    !AdvancedRuneListener.allowsGrindstoneResult(null, marked, stick) &&
                    !AdvancedRuneListener.allowsGrindstoneResult(stick, null, marked),
                    "Anvil/grindstone admitted reserved staff");
            check(!AdvancedRuneListener.allowsSmithingResult(marked, sword, book, sword) &&
                    !AdvancedRuneListener.allowsSmithingResult(book, marked, book, sword) &&
                    !AdvancedRuneListener.allowsSmithingResult(book, sword, marked, sword) &&
                    !AdvancedRuneListener.allowsSmithingResult(book, sword, book, marked),
                    "Smithing admitted reserved staff");
            for (int size : new int[]{4, 9}) for (int slot = 0; slot < size; slot++) {
                ItemStack[] grid = new ItemStack[size]; grid[slot] = marked;
                check(!AdvancedRuneListener.allowsCraftingResult(grid, stick), "Crafting/Crafter accepted charge");
            }
            check(!AdvancedRuneListener.allowsCraftingResult(new ItemStack[]{stick}, marked), "Crafting fabricated a staff");
        }
        var runes = new AdvancedRuneListener(items);
        check(runes.apply(repaired, items.soulboundRune()).status() == AdvancedRuneListener.Status.INVALID_TARGET,
                "Tampered charge item accepted enhancement");
        check(!StormStaffCharge.reserved(stick) && !StormStaffCharge.reserved(fake) &&
                AdvancedRuneListener.allowsCraftingResult(new ItemStack[]{stick, book}, sword) &&
                AdvancedRuneListener.allowsAnvilResult(stick, book, stick) &&
                AdvancedRuneListener.allowsGrindstoneResult(stick, null, stick) &&
                AdvancedRuneListener.allowsSmithingResult(book, sword, book, sword),
                "Ordinary controls affected");
        fixture.storage.clear();
        logger.info("SLIMEWORKS_NATIVE_STORM_CHARGE_PASS (eight debits, NBT, stale replay, invalid schemas, final-slot rollback, transformation gates)");
    }

    // Only the disposable CI world: deliberately keep a real vanilla chest
    // through a graceful shutdown, not just an in-memory NBT round trip.
    private static org.bukkit.block.Block savedChestBlock() {
        var world = Bukkit.getWorlds().getFirst();
        world.getChunkAt(0, 0);
        return world.getBlockAt(1, world.getMinHeight() + 140, 1);
    }

    static void stageSavedChest(SlimeworksItems items, ItemStack crafted, Logger logger) {
        var template = items.stormStaffTemplate();
        var charges = new StormStaffCharge(template, logger);
        check(items.stormStaffEnabled() && RebarRegistry.ITEMS.getKeys().contains(StormStaffCharge.ID)
                && charges.remaining(crafted) == 8 && crafted.equals(template), "Expected installed altar output");
        var block = savedChestBlock();
        check(block.getType().isAir(), "Storm restart fixture would overwrite an existing block");
        // Test-only copies deliberately exercise different valid charge states.
        // All spent states are produced through the real charge debit helper.
        var five = spendTo(charges, crafted, 5);
        var one = spendTo(charges, crafted, 1);
        block.setType(Material.CHEST, false);
        var chest = ((org.bukkit.block.Chest) block.getState()).getBlockInventory();
        check(chest.isEmpty(), "Expected empty Storm restart chest");
        chest.setItem(0, five);
        chest.setItem(9, one);
        chest.setItem(18, ItemStack.of(Material.STICK, 3));
        check(five.equals(chest.getItem(0)) && one.equals(chest.getItem(9))
                && ItemStack.of(Material.STICK, 3).equals(chest.getItem(18)), "Could not stage real chest");
    }

    static void verifySavedChest(SlimeworksItems items, Logger logger) {
        check(items.stormStaffEnabled() && RebarRegistry.ITEMS.getKeys().contains(StormStaffCharge.ID),
                "Storm registry absent after opt-in restart");
        var template = items.stormStaffTemplate();
        var charges = new StormStaffCharge(template, logger);
        var block = savedChestBlock();
        check(block.getType() == Material.CHEST, "Persisted Storm chest missing");
        var chest = ((org.bukkit.block.Chest) block.getState()).getBlockInventory();
        for (int slot = 0; slot < chest.getSize(); slot++) {
            var expected = switch (slot) {
                case 0 -> withUses(template, 5);
                case 9 -> withUses(template, 1);
                case 18 -> ItemStack.of(Material.STICK, 3);
                default -> null;
            };
            check(java.util.Objects.equals(expected, chest.getItem(slot)), "Restart changed chest slot " + slot);
        }
        for (int slot : new int[]{0, 9}) {
            var restored = chest.getItem(slot).clone();
            int expected = slot == 0 ? 5 : 1;
            check(charges.remaining(restored) == expected && StormStaffCharge.reserved(restored),
                    "Invalid persisted charge identity");
            // Extract once into the isolated selected-slot fixture, then debit
            // until exhausted. No second copy remains in the saved chest.
            chest.setItem(slot, null);
            var held = new Slots(restored);
            for (int uses = expected; uses > 0; uses--) {
                var before = held.current();
                check(charges.remaining(before) == uses && charges.debit(held.player, 4, before) == Status.SPENT,
                        "Reloaded staff could not spend charge " + uses);
                check(charges.debit(held.player, 4, before) == Status.CHANGED, "Reloaded stale snapshot replay");
            }
            check(held.current() == null, "Reloaded staff not removed on final use");
            check(charges.debit(held.player, 4, null) == Status.INVALID, "Empty slot replay");
        }
        check(charges.remaining(template) == 8 && ItemStack.of(Material.STICK, 3).equals(chest.getItem(18)),
                "Restart debit changed canonical staff or unrelated vanilla control");
        chest.clear();
        block.setType(Material.AIR, false);
    }

    private static ItemStack spendTo(StormStaffCharge charges, ItemStack crafted, int remaining) {
        var held = new Slots(crafted);
        for (int uses = 8; uses > remaining; uses--) {
            var before = held.current();
            check(charges.remaining(before) == uses && charges.debit(held.player, 4, before) == Status.SPENT,
                    "Could not prepare partial charge through debit");
        }
        var partial = held.current();
        check(charges.remaining(partial) == remaining, "Incorrect staged charge");
        held.storage.clear();
        return partial;
    }

    private static ItemStack withUses(ItemStack template, int uses) {
        var copy = template.clone();
        copy.editMeta(meta -> meta.getPersistentDataContainer().set(USES, PersistentDataType.INTEGER, uses));
        return copy;
    }

    private static final class Slots {
        final Inventory storage = Bukkit.createInventory(null, 36);
        int selected = 4, writes, mode;
        Runnable callback = () -> {};
        final PlayerInventory player;
        Slots(ItemStack template) {
            storage.setItem(4, template.clone());
            player = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                        case "getHeldItemSlot" -> selected;
                        case "getItem" -> storage.getItem((int) args[0]);
                        case "setItem" -> {
                            int slot = (int) args[0];
                            check(slot == 4, "Debit touched another slot");
                            writes++;
                            int fail = mode; mode = 0;
                            if (fail == 1) throw new IllegalStateException("Before write");
                            storage.setItem(slot, (ItemStack) args[1]);
                            if (fail == 2) throw new IllegalStateException("After write");
                            if (fail == 3) selected = 5;
                            if (fail == 4) {
                                storage.setItem(slot, ItemStack.of(Material.DIAMOND));
                                throw new IllegalStateException("Foreign slot edit");
                            }
                            if (fail == 5) callback.run();
                            yield null;
                        }
                        default -> throw new AssertionError("Unexpected inventory method: " + method.getName());
                    });
        }
        ItemStack current() { var item = storage.getItem(4); return item == null || item.getType().isAir() ? null : item.clone(); }
    }

    private static void check(boolean condition, String reason) { if (!condition) throw new AssertionError(reason); }
}
