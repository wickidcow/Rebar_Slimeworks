package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AdvancedRuneListener;
import com.wickidcow.slimeworks.AdvancedRuneListener.Status;
import com.wickidcow.slimeworks.ArmorForgeRecipes;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.block.Crafter;
import org.bukkit.block.Block;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

final class AdvancedRuneNativeChecks {
    private AdvancedRuneNativeChecks() {}

    static void run(SlimeworksItems items, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.runes.use");
        check(permission != null && permission.getDefault().getValue(false), "Rune permission missing");
        var listener = new AdvancedRuneListener(items, bound -> 0);
        ItemStack sword = ItemStack.of(Material.DIAMOND_SWORD);
        ItemStack runes = amount(items.soulboundRune(), 2);
        var bound = listener.apply(sword, runes);
        check(bound.status() == Status.APPLIED && AdvancedRuneListener.isBound(bound.target()) &&
                !AdvancedRuneListener.isBound(sword) && runes.getAmount() == 2 &&
                bound.remainingRune().equals(items.soulboundRune()), "Binding must plan exact one-rune debit");
        check(listener.apply(bound.target(), items.soulboundRune()).status() == Status.ALREADY_BOUND,
                "Repeat binding accepted");
        ItemStack cursed = sword.clone();
        cursed.addUnsafeEnchantment(Enchantment.VANISHING_CURSE, 1);
        check(listener.apply(cursed, runes).status() == Status.INVALID_TARGET, "Vanishing curse accepted");
        check(listener.apply(ItemStack.of(Material.DIAMOND, 2), runes).status() == Status.INVALID_TARGET,
                "Stackable target accepted");
        ItemStack fake = ItemStack.of(Material.FIREWORK_STAR);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:ancient_rune_soulbound"));
        check(listener.apply(sword, fake).status() == Status.WRONG_RUNE, "Model-only rune accepted");

        var drops = new ArrayList<>(List.of(sword.clone(), bound.target(), bound.target().clone()));
        var keep = new ArrayList<ItemStack>();
        AdvancedRuneListener.retainBoundDrops(drops, keep);
        check(drops.size() == 1 && drops.getFirst().equals(sword) && keep.size() == 2 &&
                keep.stream().allMatch(AdvancedRuneListener::isBound), "Death drop conservation failed");
        AdvancedRuneListener.retainBoundDrops(drops, keep);
        check(drops.size() == 1 && keep.size() == 2, "Death replay duplicated an item");
        ItemStack loreOnly = sword.clone();
        loreOnly.editMeta(meta -> meta.lore(List.of(Component.text("Soulbound"))));
        drops.add(loreOnly);
        AdvancedRuneListener.retainBoundDrops(drops, keep);
        check(drops.size() == 2 && keep.size() == 2, "Lore alone granted death protection");

        // Model an earlier death listener which retained an actual drop object
        // but left that object in the drops list, and a repeated reference in
        // drops. Distinct equal stacks represent separate equipment.
        ItemStack shared = bound.target().clone();
        ItemStack distinct = shared.clone();
        ItemStack repeated = shared.clone();
        ItemStack unrelated = ItemStack.of(Material.IRON_PICKAXE);
        var overlappingDrops = new ArrayList<>(List.of(shared, distinct, repeated, repeated, unrelated));
        var overlappingKeep = new ArrayList<>(List.of(shared, sword));
        AdvancedRuneListener.retainBoundDrops(overlappingDrops, overlappingKeep);
        check(overlappingDrops.size() == 1 && overlappingDrops.getFirst() == unrelated &&
                overlappingKeep.size() == 4 && overlappingKeep.get(0) == shared &&
                overlappingKeep.get(1) == sword && overlappingKeep.get(2) == distinct &&
                overlappingKeep.get(3) == repeated, "Aliased death entries duplicated or lost distinct equipment");
        AdvancedRuneListener.retainBoundDrops(overlappingDrops, overlappingKeep);
        check(overlappingDrops.size() == 1 && overlappingKeep.size() == 4,
                "Overlapping death transfer was not idempotent");
        ItemStack futureSchema = bound.target().clone();
        futureSchema.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks", "soulbound_schema"),
                org.bukkit.persistence.PersistentDataType.INTEGER, 2));
        overlappingDrops.add(futureSchema);
        AdvancedRuneListener.retainBoundDrops(overlappingDrops, overlappingKeep);
        check(overlappingDrops.size() == 2 && overlappingDrops.getLast() == futureSchema &&
                overlappingKeep.size() == 4, "Unknown Soulbound schema was silently retained");
        // Unsupported versions must not be silently downgraded by a new rune,
        // and a malformed primitive type must not abort the entire death list.
        var marker = new NamespacedKey("slimeworks", "soulbound_schema");
        ItemStack malformed = sword.clone();
        malformed.editMeta(meta -> meta.getPersistentDataContainer().set(marker,
                org.bukkit.persistence.PersistentDataType.STRING, "1"));
        ItemStack wrongPrimitive = sword.clone();
        wrongPrimitive.editMeta(meta -> meta.getPersistentDataContainer().set(marker,
                org.bukkit.persistence.PersistentDataType.LONG, 1L));
        ItemStack zeroVersion = sword.clone();
        zeroVersion.editMeta(meta -> meta.getPersistentDataContainer().set(marker,
                org.bukkit.persistence.PersistentDataType.INTEGER, 0));
        for (ItemStack unsupported : List.of(futureSchema, malformed, wrongPrimitive, zeroVersion)) {
            ItemStack before = unsupported.clone();
            ItemStack runeBefore = runes.clone();
            check(!AdvancedRuneListener.isBound(unsupported), "Unsupported marker granted death protection");
            var refused = listener.apply(unsupported, runes);
            check(refused.status() == Status.INVALID_TARGET && refused.target() == null &&
                    refused.remainingRune() == null && unsupported.equals(before) &&
                    runes.equals(runeBefore), "Unsupported binding overwritten or rune spent");
            // A denied event must not propose a replacement for the old item.
            var invalidHand = new Hands(unsupported, runes);
            var invalidSwap = invalidHand.event();
            listener.onSwap(invalidSwap);
            check(invalidSwap.isCancelled() && invalidSwap.getMainHandItem().equals(runes) &&
                    invalidSwap.getOffHandItem().equals(before) &&
                    invalidHand.main.equals(before) && invalidHand.off.equals(runeBefore),
                    "Unsupported binding swap altered inventory");
        }
        ItemStack validAfterMalformed = bound.target().clone();
        var mixedDrops = new ArrayList<>(List.of(malformed, wrongPrimitive, futureSchema,
                zeroVersion, validAfterMalformed, unrelated));
        var mixedKeep = new ArrayList<ItemStack>();
        AdvancedRuneListener.retainBoundDrops(mixedDrops, mixedKeep);
        check(mixedKeep.size() == 1 && mixedKeep.getFirst() == validAfterMalformed &&
                mixedDrops.size() == 5 && mixedDrops.get(0) == malformed &&
                mixedDrops.get(1) == wrongPrimitive && mixedDrops.get(2) == futureSchema &&
                mixedDrops.get(3) == zeroVersion && mixedDrops.get(4) == unrelated,
                "Malformed binding interrupted death processing or discarded a drop");
        checkAnvil(listener, sword, bound.target(), futureSchema, malformed);
        checkGrindstone(listener, sword, bound.target(), futureSchema, malformed);
        checkCrafting(listener, sword, bound.target(), futureSchema, malformed, items.strangeNetherGoo());
        checkSmithing(listener, items, sword, bound.target(), futureSchema, malformed);
        var sameList = new ArrayList<>(List.of(shared));
        AdvancedRuneListener.retainBoundDrops(sameList, sameList);
        check(sameList.size() == 1 && sameList.getFirst() == shared,
                "Identical drop/keep list was modified");

        ItemStack pick = ItemStack.of(Material.DIAMOND_PICKAXE);
        pick.addEnchantment(Enchantment.FORTUNE, 1);
        check(!listener.available(pick).contains(Enchantment.SILK_TOUCH), "Conflicting enchantment eligible");
        var enchanted = listener.apply(pick, items.enchantmentRune());
        check(enchanted.status() == Status.APPLIED && enchanted.remainingRune() == null &&
                !enchanted.target().equals(pick) && enchanted.target().getEnchantmentLevel(Enchantment.FORTUNE) >= 1,
                "Enchantment plan did not improve an item");
        ItemStack maxed = pick.clone();
        for (int i = 0; i < 128 && !listener.available(maxed).isEmpty(); i++) {
            var next = listener.apply(maxed, items.enchantmentRune());
            check(next.status() == Status.APPLIED, "Eligible enchantment refused");
            maxed = next.target();
        }
        check(listener.available(maxed).isEmpty() &&
                listener.apply(maxed, items.enchantmentRune()).status() == Status.NO_ENCHANTMENT,
                "Maxed equipment consumed a rune");
        for (var enchant : maxed.getEnchantments().entrySet())
            check(enchant.getValue() <= enchant.getKey().getMaxLevel() && !enchant.getKey().isCursed(),
                    "Unsafe enchantment added");
        ItemStack high = sword.clone();
        high.addUnsafeEnchantment(Enchantment.SHARPNESS, 9);
        check(!listener.available(high).contains(Enchantment.SHARPNESS), "Overlevel enchant eligible");
        var nativeArmor = items.armor(ArmorForgeRecipes.Family.DAMASCUS, ArmorForgeRecipes.Piece.HELMET);
        var nativeBound = listener.apply(nativeArmor, items.soulboundRune());
        check(nativeBound.status() == Status.APPLIED &&
                RebarItem.isRebarItem(nativeBound.target(), new NamespacedKey("slimeworks", "damascus_steel_helmet")) &&
                nativeBound.target().getEnchantments().equals(nativeArmor.getEnchantments()),
                "Binding changed native armor identity or stats");

        var boundElytra = items.soulboundElytra();
        var infusedElytra = items.infusedElytra();
        check(AdvancedRuneListener.isBound(boundElytra) && !AdvancedRuneListener.isBound(infusedElytra) &&
                listener.apply(boundElytra, items.soulboundRune()).status() == Status.ALREADY_BOUND,
                "Crafted Soulbound Elytra does not share rune binding");
        var wingDrops = new ArrayList<>(List.of(boundElytra, boundElytra, boundElytra.clone(),
                infusedElytra, ItemStack.of(Material.ELYTRA)));
        var wingKeep = new ArrayList<ItemStack>();
        AdvancedRuneListener.retainBoundDrops(wingDrops, wingKeep);
        AdvancedRuneListener.retainBoundDrops(wingDrops, wingKeep);
        check(wingKeep.size() == 2 && wingKeep.getFirst() == boundElytra &&
                wingKeep.stream().allMatch(AdvancedRuneListener::isBound) &&
                wingDrops.size() == 2 && wingDrops.getFirst() == infusedElytra,
                "Soulbound wing death transfer lost or duplicated items");
        var repairedWing = boundElytra.clone();
        repairedWing.editMeta(meta -> meta.displayName(Component.text("Renamed Soulbound Elytra")));
        var membrane = ItemStack.of(Material.PHANTOM_MEMBRANE);
        var plainBoundWing = listener.apply(ItemStack.of(Material.ELYTRA), items.soulboundRune()).target();
        var wrongModelWing = repairedWing.clone();
        wrongModelWing.setData(DataComponentTypes.ITEM_MODEL, Key.key("minecraft:elytra"));
        var wrongAssetWing = repairedWing.clone();
        wrongAssetWing.setData(DataComponentTypes.EQUIPPABLE,
                ItemStack.of(Material.ELYTRA).getData(DataComponentTypes.EQUIPPABLE));
        check(AdvancedRuneListener.allowsAnvilResult(boundElytra, membrane, repairedWing) &&
                AdvancedRuneListener.allowsGrindstoneResult(boundElytra, null, repairedWing) &&
                !AdvancedRuneListener.allowsAnvilResult(boundElytra, membrane, plainBoundWing) &&
                !AdvancedRuneListener.allowsAnvilResult(plainBoundWing, membrane, boundElytra) &&
                !AdvancedRuneListener.allowsAnvilResult(boundElytra, membrane, wrongModelWing) &&
                !AdvancedRuneListener.allowsGrindstoneResult(boundElytra, null, wrongAssetWing) &&
                !AdvancedRuneListener.allowsGrindstoneResult(boundElytra, null, plainBoundWing) &&
                !AdvancedRuneListener.allowsCraftingResult(new ItemStack[]{boundElytra, ItemStack.of(Material.ELYTRA)}, ItemStack.of(Material.ELYTRA)),
                "Soulbound Elytra station conservation failed");

        var hand = new Hands(sword, runes);
        PlayerSwapHandItemsEvent event = hand.event();
        listener.onSwap(event);
        check(!event.isCancelled() && AdvancedRuneListener.isBound(event.getMainHandItem()) &&
                event.getOffHandItem().equals(items.soulboundRune()) &&
                hand.main.equals(sword) && hand.off.equals(runes), "Swap event failed or directly wrote inventory");
        hand.sneaking = false;
        event = hand.event(); listener.onSwap(event);
        check(!event.isCancelled() && event.getMainHandItem().equals(runes) &&
                event.getOffHandItem().equals(sword), "Normal swap intercepted");
        hand.sneaking = true;
        event = hand.event(); event.setCancelled(true); listener.onSwap(event);
        check(event.isCancelled() && event.getMainHandItem().equals(runes), "Cancelled swap modified");
        hand.permitted = false;
        event = hand.event(); listener.onSwap(event);
        check(event.isCancelled() && event.getMainHandItem().equals(runes), "Denied swap modified");
        hand.permitted = true; hand.mode = GameMode.CREATIVE;
        event = hand.event(); listener.onSwap(event);
        check(event.isCancelled(), "Creative swap accepted");
        hand.mode = GameMode.SURVIVAL;
        event = hand.event(); event.setOffHandItem(ItemStack.of(Material.IRON_SWORD)); listener.onSwap(event);
        check(event.isCancelled(), "Stale proposed swap accepted");

        var enchantHand = new Hands(pick, items.enchantmentRune());
        event = enchantHand.event(); listener.onSwap(event);
        check(!event.isCancelled() && !event.getMainHandItem().equals(pick) &&
                (event.getOffHandItem() == null || event.getOffHandItem().getType().isAir()),
                "Last enchantment rune did not consume through native swap output");
        var rejectedHand = new Hands(maxed, items.enchantmentRune());
        event = rejectedHand.event(); listener.onSwap(event);
        check(event.isCancelled() && event.getMainHandItem().equals(items.enchantmentRune()),
                "No available enchantment must leave both hands untouched");
        // The callback boundary must not debit a rune against stale hands or
        // allow another listener instance to plan a second native swap.
        var guarded = new Hands(sword, runes);
        var other = new AdvancedRuneListener(items, boundSize -> 0);
        var nested = guarded.event();
        guarded.permissionCheck = () -> other.onSwap(nested);
        var outer = guarded.event();
        listener.onSwap(outer);
        check(nested.isCancelled() && !outer.isCancelled() &&
                AdvancedRuneListener.isBound(outer.getMainHandItem()) &&
                outer.getOffHandItem().equals(items.soulboundRune()), "Recursive rune swap accepted");
        guarded.permissionCheck = () -> guarded.slot = 1;
        outer = guarded.event(); listener.onSwap(outer);
        check(outer.isCancelled() && outer.getMainHandItem().equals(runes), "Stale selected slot accepted");
        guarded.permissionCheck = () -> guarded.main = ItemStack.of(Material.IRON_SWORD);
        outer = guarded.event(); listener.onSwap(outer);
        check(outer.isCancelled() && guarded.main.getType() == Material.IRON_SWORD,
                "Authorization-time hand change overwritten");
        guarded.main = sword.clone();
        guarded.permissionCheck = () -> { throw new IllegalStateException("injected permission failure"); };
        outer = guarded.event();
        try { listener.onSwap(outer); throw new AssertionError("Expected injected failure"); }
        catch (IllegalStateException expected) {
            check(expected.getMessage().equals("injected permission failure"), "Wrong failure");
        }
        check(outer.isCancelled(), "Exceptional swap was not cancelled");
        guarded.permissionCheck = () -> {};
        guarded.online = false;
        outer = guarded.event(); listener.onSwap(outer);
        check(outer.isCancelled(), "Offline rune swap accepted");
        guarded.online = true; guarded.dead = true;
        outer = guarded.event(); listener.onSwap(outer);
        check(outer.isCancelled(), "Dead player rune swap accepted");
        guarded.dead = false;
        outer = guarded.event(); listener.onSwap(outer);
        check(!outer.isCancelled() && AdvancedRuneListener.isBound(outer.getMainHandItem()),
                "Rune guard did not recover");

        var rolling = new Hands(pick, items.enchantmentRune());
        var rollEvent = rolling.event();
        var rollNested = rolling.event();
        var rollListener = new AdvancedRuneListener(items, boundSize -> {
            other.onSwap(rollNested);
            rollEvent.setOffHandItem(ItemStack.of(Material.IRON_SWORD));
            return 0;
        });
        rollListener.onSwap(rollEvent);
        check(rollNested.isCancelled() && rollEvent.isCancelled() &&
                rollEvent.getMainHandItem().equals(items.enchantmentRune()) &&
                rolling.main.equals(pick) && rolling.off.equals(items.enchantmentRune()),
                "Stale roll proposal was committed");
        logger.info("SLIMEWORKS_NATIVE_ADVANCED_RUNES_PASS (native swap proposals, exact rune debit and death-drop transfer)");
    }

    private static void checkAnvil(AdvancedRuneListener listener, ItemStack plain,
                                   ItemStack bound, ItemStack future, ItemStack malformed) {
        ItemStack renamed = bound.clone();
        renamed.editMeta(meta -> meta.displayName(Component.text("Repaired sword")));
        ItemStack vanished = renamed.clone();
        vanished.addUnsafeEnchantment(Enchantment.VANISHING_CURSE, 1);
        // Build a different carrier bearing the same marker; the binding alone
        // must not authorize a material conversion in an anvil.
        ItemStack wrongType = ItemStack.of(Material.IRON_SWORD);
        wrongType.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks", "soulbound_schema"),
                org.bukkit.persistence.PersistentDataType.INTEGER, 1));
        ItemStack material = ItemStack.of(Material.DIAMOND);
        // Simulated native proposals, not synthetic marker transfers.
        check(AdvancedRuneListener.allowsAnvilResult(bound, material, renamed),
                "Marker-preserving anvil repair/rename denied");
        check(AdvancedRuneListener.allowsAnvilResult(bound, null, renamed),
                "Marker-preserving rename denied");
        check(AdvancedRuneListener.allowsAnvilResult(plain, material, plain),
                "Ordinary anvil denied");
        check(!AdvancedRuneListener.allowsAnvilResult(bound, material, plain) &&
                !AdvancedRuneListener.allowsAnvilResult(plain, bound, renamed) &&
                !AdvancedRuneListener.allowsAnvilResult(bound, bound.clone(), renamed) &&
                !AdvancedRuneListener.allowsAnvilResult(bound, material, vanished) &&
                !AdvancedRuneListener.allowsAnvilResult(bound, material, wrongType) &&
                !AdvancedRuneListener.allowsAnvilResult(plain, material, renamed),
                "Anvil accepted lost, transferred, merged or newly fabricated binding");
        for (ItemStack unsupported : List.of(future, malformed)) {
            check(!AdvancedRuneListener.allowsAnvilResult(unsupported, material, renamed) &&
                    !AdvancedRuneListener.allowsAnvilResult(plain, unsupported, plain),
                    "Anvil accepted unsupported schema in an input");
        }

        ItemStack[] slots = {bound.clone(), material.clone(), renamed.clone()};
        AnvilInventory inventory = (AnvilInventory) Proxy.newProxyInstance(
                AnvilInventory.class.getClassLoader(), new Class<?>[]{AnvilInventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getItem" -> slots[(Integer) args[0]];
                    case "getSize" -> 3;
                    case "getType" -> InventoryType.ANVIL;
                    default -> throw new AssertionError("Unexpected anvil inventory call: " + method.getName());
                });
        AnvilView view = (AnvilView) Proxy.newProxyInstance(AnvilView.class.getClassLoader(),
                new Class<?>[]{AnvilView.class}, (self, method, args) -> switch (method.getName()) {
                    case "getTopInventory", "getInventory" -> inventory;
                    case "getItem" -> slots[(Integer) args[0]];
                    case "convertSlot" -> args[0];
                    case "getType" -> InventoryType.ANVIL;
                    case "getSlotType" -> InventoryType.SlotType.RESULT;
                    case "getRepairCost", "getRepairItemCountCost" -> 1;
                    case "setRepairCost", "setRepairItemCountCost" -> null;
                    default -> throw new AssertionError("Unexpected anvil view call: " + method.getName());
                });
        var preview = new PrepareAnvilEvent(view, renamed.clone());
        listener.onAnvilPrepare(preview);
        check(renamed.equals(preview.getResult()), "Safe anvil preview changed");
        preview = new PrepareAnvilEvent(view, plain.clone());
        listener.onAnvilPrepare(preview);
        check(preview.getResult() == null || preview.getResult().getType().isAir(),
                "Unsafe anvil preview retained");
        for (ClickType click : List.of(ClickType.LEFT, ClickType.SHIFT_LEFT, ClickType.NUMBER_KEY)) {
            // The result changed after a valid preview. Native extraction must
            // remain cancelled without touching either input or the XP cost.
            slots[2] = plain.clone();
            var take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 2,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onAnvilTake(take);
            check(take.isCancelled() && slots[0].equals(bound) && slots[1].equals(material) &&
                    slots[2].equals(plain), "Unsafe anvil extraction was not cancelled");
            slots[2] = renamed.clone();
            take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 2,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onAnvilTake(take);
            check(!take.isCancelled() && slots[0].equals(bound) && slots[1].equals(material),
                    "Safe anvil extraction blocked or wrote inputs");
        }
        var inputClick = new InventoryClickEvent(view, InventoryType.SlotType.CRAFTING, 0,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        slots[1] = future.clone();
        listener.onAnvilTake(inputClick);
        check(!inputClick.isCancelled(), "Anvil input recovery blocked");
    }

    private static void checkGrindstone(AdvancedRuneListener listener, ItemStack plain,
                                        ItemStack bound, ItemStack future, ItemStack malformed) {
        ItemStack enchanted = bound.clone();
        enchanted.addEnchantment(Enchantment.SHARPNESS, 1);
        ItemStack air = ItemStack.of(Material.AIR);
        ItemStack wrongCarrier = ItemStack.of(Material.IRON_SWORD);
        wrongCarrier.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks", "soulbound_schema"),
                org.bukkit.persistence.PersistentDataType.INTEGER, 1));
        ItemStack cursed = bound.clone();
        cursed.addUnsafeEnchantment(Enchantment.VANISHING_CURSE, 1);

        check(AdvancedRuneListener.allowsGrindstoneResult(enchanted, null, bound) &&
                AdvancedRuneListener.allowsGrindstoneResult(air, enchanted, bound) &&
                AdvancedRuneListener.allowsGrindstoneResult(plain, plain.clone(), plain),
                "Single bound disenchantment or ordinary grindstone refused");
        check(!AdvancedRuneListener.allowsGrindstoneResult(enchanted, plain, bound) &&
                !AdvancedRuneListener.allowsGrindstoneResult(plain, enchanted, bound) &&
                !AdvancedRuneListener.allowsGrindstoneResult(enchanted, bound.clone(), bound) &&
                !AdvancedRuneListener.allowsGrindstoneResult(enchanted, null, plain) &&
                !AdvancedRuneListener.allowsGrindstoneResult(enchanted, null, wrongCarrier) &&
                !AdvancedRuneListener.allowsGrindstoneResult(enchanted, null, cursed) &&
                !AdvancedRuneListener.allowsGrindstoneResult(plain, null, bound) &&
                !AdvancedRuneListener.allowsGrindstoneResult(future, null, bound) &&
                !AdvancedRuneListener.allowsGrindstoneResult(null, malformed, bound),
                "Unsafe grindstone marker transfer, loss or combination accepted");

        ItemStack[] slots = {enchanted.clone(), null, bound.clone()};
        GrindstoneInventory inventory = (GrindstoneInventory) Proxy.newProxyInstance(
                GrindstoneInventory.class.getClassLoader(), new Class<?>[]{GrindstoneInventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getItem" -> slots[(Integer) args[0]];
                    case "getSize" -> 3;
                    case "getType" -> InventoryType.GRINDSTONE;
                    default -> throw new AssertionError("Unexpected grindstone inventory call: " + method.getName());
                });
        InventoryView view = (InventoryView) Proxy.newProxyInstance(
                InventoryView.class.getClassLoader(), new Class<?>[]{InventoryView.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getTopInventory", "getInventory" -> inventory;
                    case "getItem" -> slots[(Integer) args[0]];
                    case "convertSlot" -> args[0];
                    case "getType" -> InventoryType.GRINDSTONE;
                    case "getSlotType" -> InventoryType.SlotType.RESULT;
                    default -> throw new AssertionError("Unexpected grindstone view call: " + method.getName());
                });
        var prepare = new PrepareGrindstoneEvent(view, bound.clone());
        listener.onGrindstonePrepare(prepare);
        check(bound.equals(prepare.getResult()), "Safe grindstone preview changed");
        prepare = new PrepareGrindstoneEvent(view, plain.clone());
        listener.onGrindstonePrepare(prepare);
        check(prepare.getResult() == null || prepare.getResult().getType().isAir(),
                "Marker-stripping grindstone preview retained");
        for (ClickType click : List.of(ClickType.LEFT, ClickType.SHIFT_LEFT,
                ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.DROP)) {
            slots[2] = plain.clone();
            var take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 2,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onGrindstoneTake(take);
            check(take.isCancelled() && slots[0].equals(enchanted) && slots[1] == null &&
                    slots[2].equals(plain), "Unsafe grindstone extraction was not cancelled");
            slots[2] = bound.clone();
            take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 2,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onGrindstoneTake(take);
            check(!take.isCancelled() && slots[0].equals(enchanted) && slots[1] == null,
                    "Safe grindstone extraction blocked or wrote inputs");
            slots[1] = plain.clone();
            take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 2,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onGrindstoneTake(take);
            check(take.isCancelled() && slots[0].equals(enchanted) && slots[1].equals(plain),
                    "Stale grindstone input change accepted");
            slots[1] = null;
        }
        slots[0] = malformed.clone();
        var recover = new InventoryClickEvent(view, InventoryType.SlotType.CRAFTING, 0,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        listener.onGrindstoneTake(recover);
        check(!recover.isCancelled(), "Malformed grindstone input recovery blocked");
    }

    private static void checkCrafting(AdvancedRuneListener listener, ItemStack plain,
                                      ItemStack bound, ItemStack future, ItemStack malformed, ItemStack goo) {
        var futureGoo = goo.clone();
        futureGoo.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks", "item_schema_version"), org.bukkit.persistence.PersistentDataType.INTEGER, 2));
        var malformedGoo = goo.clone();
        malformedGoo.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks", "item_schema_version"), org.bukkit.persistence.PersistentDataType.STRING, "unknown"));
        var ordinaryDye = ItemStack.of(Material.PURPLE_DYE);
        var wool = ItemStack.of(Material.WHITE_WOOL);
        var dyedWool = ItemStack.of(Material.PURPLE_WOOL);
        var modelOnlyDye = ordinaryDye.clone();
        modelOnlyDye.setData(io.papermc.paper.datacomponent.DataComponentTypes.ITEM_MODEL,
                net.kyori.adventure.key.Key.key("slimeworks:strange_nether_goo"));
        var protectedGoo = List.of(goo, futureGoo, malformedGoo);
        for (var dye : List.of(ordinaryDye, modelOnlyDye)) {
            check(AdvancedRuneListener.allowsCraftingResult(new ItemStack[]{wool, dye}, dyedWool),
                    "Unmarked purple dye incorrectly reserved");
        }
        // Native ItemStacks and actual Paper event objects; proxy only the
        // inventory/view boundary so accidental input writes fail the fixture.
        for (int size : new int[]{4, 9}) {
            ItemStack[] matrix = new ItemStack[size];
            ItemStack[] result = {plain.clone()};
            InventoryType type = size == 4 ? InventoryType.CRAFTING : InventoryType.WORKBENCH;
            CraftingInventory inventory = (CraftingInventory) Proxy.newProxyInstance(
                    CraftingInventory.class.getClassLoader(), new Class<?>[]{CraftingInventory.class},
                    (self, method, args) -> switch (method.getName()) {
                        case "getMatrix" -> matrix.clone();
                        case "getResult" -> result[0];
                        case "setResult" -> { result[0] = (ItemStack) args[0]; yield null; }
                        case "getSize" -> size + 1;
                        case "getType" -> type;
                        default -> throw new AssertionError("Unexpected crafting inventory call: " + method.getName());
                    });
            InventoryView view = (InventoryView) Proxy.newProxyInstance(
                    InventoryView.class.getClassLoader(), new Class<?>[]{InventoryView.class},
                    (self, method, args) -> switch (method.getName()) {
                        case "getTopInventory", "getInventory" -> inventory;
                        case "getItem" -> (Integer) args[0] == 0 ? result[0] : matrix[(Integer) args[0] - 1];
                        case "convertSlot" -> args[0];
                        case "getType" -> type;
                        case "getSlotType" -> InventoryType.SlotType.RESULT;
                        default -> throw new AssertionError("Unexpected crafting view call: " + method.getName());
                    });
            matrix[0] = plain.clone();
            matrix[size - 1] = plain.clone();
            listener.onCraftPrepare(new PrepareItemCraftEvent(inventory, view, true));
            check(plain.equals(result[0]), "Ordinary repair preview blocked");
            for (ItemStack marked : List.of(bound, future, malformed)) {
                matrix[size - 1] = marked.clone();
                ItemStack before = matrix[size - 1].clone();
                result[0] = plain.clone();
                listener.onCraftPrepare(new PrepareItemCraftEvent(inventory, view, true));
                check(result[0] == null && matrix[size - 1].equals(before),
                        "Marked repair preview retained or input changed");
                for (ClickType click : List.of(ClickType.LEFT, ClickType.SHIFT_LEFT,
                        ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.DROP)) {
                    result[0] = plain.clone(); // simulate stale/foreign preview
                    var take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 0,
                            click, InventoryAction.PICKUP_ALL, 0);
                    listener.onCraftTake(take);
                    check(take.isCancelled() && matrix[0].equals(plain) &&
                            matrix[size - 1].equals(before) && result[0].equals(plain),
                            "Marked crafting extraction accepted or inventory modified");
                }
                var recovery = new InventoryClickEvent(view, InventoryType.SlotType.CRAFTING, size,
                        ClickType.LEFT, InventoryAction.PICKUP_ALL);
                listener.onCraftTake(recovery);
                check(!recovery.isCancelled(), "Marked crafting ingredient recovery blocked");
            }
            matrix[size - 1] = plain.clone();
            result[0] = bound.clone();
            listener.onCraftPrepare(new PrepareItemCraftEvent(inventory, view, false));
            check(result[0] == null, "Fabricated marked crafting preview retained");
            result[0] = bound.clone();
            var fabricated = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 0,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
            listener.onCraftTake(fabricated);
            check(fabricated.isCancelled(), "Fabricated marked crafting extraction accepted");
            result[0] = plain.clone();
            var normal = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 0,
                    ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
            listener.onCraftTake(normal);
            check(!normal.isCancelled(), "Ordinary crafting extraction blocked");
            normal.setCancelled(true);
            listener.onCraftTake(normal);
            check(normal.isCancelled(), "Previous crafting cancellation overridden");

            // Dye recipes are not equipment repairs. Check both inventory sizes,
            // each slot position and a stale result supplied by another plugin.
            for (var dye : List.of(ordinaryDye, modelOnlyDye)) {
                matrix[0] = wool.clone();
                matrix[size - 1] = dye.clone();
                result[0] = dyedWool.clone();
                listener.onCraftPrepare(new PrepareItemCraftEvent(inventory, view, false));
                check(dyedWool.equals(result[0]), "Plain or visual-only dye preview blocked");
                var take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 0,
                        ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
                listener.onCraftTake(take);
                check(!take.isCancelled(), "Unmarked dye extraction blocked");
            }
            for (var protectedItem : protectedGoo) {
                for (int slot = 0; slot < size; slot++) {
                    java.util.Arrays.fill(matrix, null);
                    matrix[slot] = protectedItem.clone();
                    matrix[(slot + 1) % size] = wool.clone();
                    var before = java.util.Arrays.stream(matrix)
                            .map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
                    result[0] = dyedWool.clone();
                    listener.onCraftPrepare(new PrepareItemCraftEvent(inventory, view, false));
                    check(result[0] == null && java.util.Arrays.equals(matrix, before),
                            "Goo dye preview accepted or input changed");
                    for (ClickType click : List.of(ClickType.LEFT, ClickType.SHIFT_LEFT,
                            ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.DROP)) {
                        result[0] = dyedWool.clone();
                        var take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 0,
                                click, InventoryAction.PICKUP_ALL, 0);
                        listener.onCraftTake(take);
                        check(take.isCancelled() && java.util.Arrays.equals(matrix, before) &&
                                dyedWool.equals(result[0]), "Goo dye extraction accepted or inputs changed");
                    }
                    var recovery = new InventoryClickEvent(view, InventoryType.SlotType.CRAFTING,
                            slot + 1, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                    listener.onCraftTake(recovery);
                    check(!recovery.isCancelled(), "Goo ingredient recovery blocked");
                }
                java.util.Arrays.fill(matrix, null);
                matrix[0] = ordinaryDye.clone();
                result[0] = protectedItem.clone();
                listener.onCraftPrepare(new PrepareItemCraftEvent(inventory, view, false));
                check(result[0] == null, "Unregistered Goo crafting preview retained");
                result[0] = protectedItem.clone();
                var take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 0,
                        ClickType.LEFT, InventoryAction.PICKUP_ALL);
                listener.onCraftTake(take);
                check(take.isCancelled(), "Unregistered Goo crafting extraction accepted");
            }
        }

        // The automated route reads its live local matrix at the craft event;
        // synthetic event delivery, not a claim about actual redstone timing.
        ItemStack[] grid = new ItemStack[9];
        var inventory = (org.bukkit.inventory.Inventory) Proxy.newProxyInstance(
                org.bukkit.inventory.Inventory.class.getClassLoader(),
                new Class<?>[]{org.bukkit.inventory.Inventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getContents" -> grid.clone();
                    default -> throw new AssertionError("Unexpected automated crafter call: " + method.getName());
                });
        var state = (Crafter) Proxy.newProxyInstance(Crafter.class.getClassLoader(),
                new Class<?>[]{Crafter.class}, (self, method, args) -> switch (method.getName()) {
                    case "getInventory" -> inventory;
                    default -> throw new AssertionError("Unexpected crafter state call: " + method.getName());
                });
        var block = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(),
                new Class<?>[]{Block.class}, (self, method, args) -> switch (method.getName()) {
                    case "getState" -> state;
                    default -> throw new AssertionError("Unexpected crafter block call: " + method.getName());
                });
        var recipe = new ShapelessRecipe(new NamespacedKey("slimeworks", "test_crafter_repair"), plain.clone())
                .addIngredient(Material.DIAMOND_SWORD, 2);
        grid[0] = plain.clone();
        grid[8] = plain.clone();
        var craft = new CrafterCraftEvent(block, recipe, plain.clone());
        listener.onCrafterCraft(craft);
        check(!craft.isCancelled(), "Ordinary automated crafting blocked");
        for (ItemStack marked : List.of(bound, future, malformed)) {
            grid[8] = marked.clone();
            craft = new CrafterCraftEvent(block, recipe, plain.clone());
            listener.onCrafterCraft(craft);
            check(craft.isCancelled() && grid[8].equals(marked) && grid[0].equals(plain),
                    "Automated crafting consumed a marked input or wrote the matrix");
        }
        grid[8] = plain.clone();
        craft = new CrafterCraftEvent(block, recipe, bound.clone());
        listener.onCrafterCraft(craft);
        check(craft.isCancelled(), "Automated crafting accepted fabricated binding");
        craft = new CrafterCraftEvent(block, recipe, plain.clone());
        craft.setCancelled(true);
        listener.onCrafterCraft(craft);
        check(craft.isCancelled(), "Previous automated cancellation overridden");

        var dyeRecipe = new ShapelessRecipe(new NamespacedKey("slimeworks", "test_crafter_dye"), dyedWool.clone())
                .addIngredient(Material.WHITE_WOOL).addIngredient(Material.PURPLE_DYE);
        grid[0] = wool.clone();
        for (var dye : List.of(ordinaryDye, modelOnlyDye)) {
            grid[8] = dye.clone();
            craft = new CrafterCraftEvent(block, dyeRecipe, dyedWool.clone());
            listener.onCrafterCraft(craft);
            check(!craft.isCancelled() && grid[8].equals(dye), "Ordinary automated dye blocked");
        }
        for (var protectedItem : protectedGoo) {
            grid[8] = protectedItem.clone();
            craft = new CrafterCraftEvent(block, dyeRecipe, dyedWool.clone());
            listener.onCrafterCraft(craft);
            check(craft.isCancelled() && grid[8].equals(protectedItem) && grid[0].equals(wool),
                    "Automated Goo dye accepted or matrix changed");
            grid[8] = ordinaryDye.clone();
            craft = new CrafterCraftEvent(block, dyeRecipe, protectedItem.clone());
            listener.onCrafterCraft(craft);
            check(craft.isCancelled() && grid[8].equals(ordinaryDye),
                    "Automated crafting accepted unregistered Goo output");
        }
    }

    private static void checkSmithing(AdvancedRuneListener listener, SlimeworksItems items,
                                      ItemStack plain, ItemStack bound, ItemStack future, ItemStack malformed) {
        ItemStack template = ItemStack.of(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        ItemStack ingot = ItemStack.of(Material.NETHERITE_INGOT);
        ItemStack upgradedPlain = ItemStack.of(Material.NETHERITE_SWORD);
        ItemStack upgraded = listener.apply(upgradedPlain, items.soulboundRune()).target();
        ItemStack wrong = listener.apply(ItemStack.of(Material.NETHERITE_AXE), items.soulboundRune()).target();
        ItemStack cursed = upgraded.clone();
        cursed.addUnsafeEnchantment(Enchantment.VANISHING_CURSE, 1);
        ItemStack helmet = listener.apply(ItemStack.of(Material.DIAMOND_HELMET), items.soulboundRune()).target();
        ItemStack trim = ItemStack.of(Material.SENTRY_ARMOR_TRIM_SMITHING_TEMPLATE);
        ItemStack nativeHelmet = listener.apply(
                items.armor(ArmorForgeRecipes.Family.DAMASCUS, ArmorForgeRecipes.Piece.HELMET),
                items.soulboundRune()).target();
        check(AdvancedRuneListener.allowsSmithingResult(template, bound, ingot, upgraded) &&
                AdvancedRuneListener.allowsSmithingResult(template, plain, ingot, upgradedPlain) &&
                AdvancedRuneListener.allowsSmithingResult(trim, helmet, ingot, helmet.clone()),
                "Valid smithing binding conservation or ordinary upgrade refused");
        check(!AdvancedRuneListener.allowsSmithingResult(template, bound, ingot, upgradedPlain) &&
                !AdvancedRuneListener.allowsSmithingResult(template, bound, ingot, wrong) &&
                !AdvancedRuneListener.allowsSmithingResult(template, bound, ingot, cursed) &&
                !AdvancedRuneListener.allowsSmithingResult(template, bound, ingot, bound) &&
                !AdvancedRuneListener.allowsSmithingResult(template, plain, ingot, upgraded) &&
                !AdvancedRuneListener.allowsSmithingResult(bound, plain, ingot, upgradedPlain) &&
                !AdvancedRuneListener.allowsSmithingResult(template, plain, bound, upgradedPlain) &&
                !AdvancedRuneListener.allowsSmithingResult(template, bound, ItemStack.of(Material.IRON_INGOT), upgraded) &&
                !AdvancedRuneListener.allowsSmithingResult(trim, bound, ingot, upgraded) &&
                !AdvancedRuneListener.allowsSmithingResult(null, bound, ingot, upgraded) &&
                !AdvancedRuneListener.allowsSmithingResult(template, bound, null, upgraded) &&
                !AdvancedRuneListener.allowsSmithingResult(trim, nativeHelmet, ingot, nativeHelmet.clone()),
                "Unsafe smithing transfer, schema loss, custom carrier or material change accepted");
        for (ItemStack unsupported : List.of(future, malformed)) {
            check(!AdvancedRuneListener.allowsSmithingResult(template, unsupported, ingot, upgraded) &&
                    !AdvancedRuneListener.allowsSmithingResult(unsupported, plain, ingot, upgradedPlain) &&
                    !AdvancedRuneListener.allowsSmithingResult(template, plain, unsupported, upgradedPlain),
                    "Unsupported smithing marker accepted");
        }

        ItemStack[] slots = {template.clone(), bound.clone(), ingot.clone(), upgraded.clone()};
        SmithingInventory inventory = (SmithingInventory) Proxy.newProxyInstance(
                SmithingInventory.class.getClassLoader(), new Class<?>[]{SmithingInventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getItem" -> slots[(Integer) args[0]];
                    case "getSize" -> 4;
                    case "getType" -> InventoryType.SMITHING;
                    default -> throw new AssertionError("Unexpected smithing inventory call: " + method.getName());
                });
        InventoryView view = (InventoryView) Proxy.newProxyInstance(
                InventoryView.class.getClassLoader(), new Class<?>[]{InventoryView.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getTopInventory", "getInventory" -> inventory;
                    case "getItem" -> slots[(Integer) args[0]];
                    case "convertSlot" -> args[0];
                    case "getType" -> InventoryType.SMITHING;
                    case "getSlotType" -> InventoryType.SlotType.RESULT;
                    default -> throw new AssertionError("Unexpected smithing view call: " + method.getName());
                });
        var preview = new PrepareSmithingEvent(view, upgraded.clone());
        listener.onSmithingPrepare(preview);
        check(upgraded.equals(preview.getResult()), "Valid smithing preview changed");
        preview = new PrepareSmithingEvent(view, upgradedPlain.clone());
        listener.onSmithingPrepare(preview);
        check(preview.getResult() == null || preview.getResult().getType().isAir(),
                "Binding-stripping smithing preview retained");

        for (ClickType click : List.of(ClickType.LEFT, ClickType.SHIFT_LEFT,
                ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.DROP)) {
            slots[3] = upgradedPlain.clone();
            var take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 3,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onSmithingTake(take);
            check(take.isCancelled() && slots[0].equals(template) && slots[1].equals(bound) &&
                    slots[2].equals(ingot) && slots[3].equals(upgradedPlain),
                    "Unsafe smithing extraction accepted or inventory changed");
            slots[3] = upgraded.clone();
            take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 3,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onSmithingTake(take);
            check(!take.isCancelled() && slots[1].equals(bound), "Valid smithing extraction refused");
            slots[2] = malformed.clone();
            take = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 3,
                    click, InventoryAction.PICKUP_ALL, 0);
            listener.onSmithingTake(take);
            check(take.isCancelled() && slots[2].equals(malformed), "Stale smithing addition accepted");
            slots[2] = ingot.clone();
        }
        slots[1] = future.clone();
        var recovery = new InventoryClickEvent(view, InventoryType.SlotType.CRAFTING, 1,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        listener.onSmithingTake(recovery);
        check(!recovery.isCancelled() && slots[1].equals(future), "Smithing input recovery refused");
        slots[1] = plain.clone();
        slots[3] = upgradedPlain.clone();
        var ordinary = new InventoryClickEvent(view, InventoryType.SlotType.RESULT, 3,
                ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
        listener.onSmithingTake(ordinary);
        check(!ordinary.isCancelled(), "Ordinary smithing extraction blocked");
        ordinary.setCancelled(true);
        listener.onSmithingTake(ordinary);
        check(ordinary.isCancelled(), "Previous smithing cancellation overridden");
    }

    private static final class Hands {
        ItemStack main, off;
        boolean sneaking = true, permitted = true, online = true, dead;
        int slot;
        Runnable permissionCheck = () -> {};
        GameMode mode = GameMode.SURVIVAL;
        final PlayerInventory inventory;
        final Player player;
        Hands(ItemStack main, ItemStack off) {
            this.main = main.clone(); this.off = off.clone();
            inventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                        case "getItemInMainHand" -> this.main.clone();
                        case "getItemInOffHand" -> this.off.clone();
                        case "getHeldItemSlot" -> slot;
                        default -> throw new AssertionError("Unexpected hand write/read: " + method.getName());
                    });
            player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                    new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                        case "getInventory" -> inventory;
                        case "isSneaking" -> sneaking;
                        case "hasPermission" -> { permissionCheck.run(); yield permitted; }
                        case "isOnline" -> online;
                        case "isDead" -> dead;
                        case "getGameMode" -> mode;
                        case "sendActionBar" -> null;
                        default -> throw new AssertionError("Unexpected player call: " + method.getName());
                    });
        }
        PlayerSwapHandItemsEvent event() { return new PlayerSwapHandItemsEvent(player, off.clone(), main.clone()); }
    }
    private static ItemStack amount(ItemStack item, int count) {
        ItemStack copy = item.clone(); copy.setAmount(count); return copy;
    }
    private static void check(boolean valid, String reason) { if (!valid) throw new AssertionError(reason); }
}
