package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AdvancedRuneListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Real Paper/Rebar ItemStack schemas in a synthetic station-decision fixture.
 * No inventory/XP mutation or connected player is claimed.
 */
final class NativeEquipmentIdentityNativeChecks {
    private NativeEquipmentIdentityNativeChecks() {}

    static void run(SlimeworksItems items, Logger logger) {
        var runes = new AdvancedRuneListener(items, size -> 0);
        var seededWing = items.soulboundElytra();
        require(AdvancedRuneListener.isBound(seededWing) &&
                RebarItem.isRebarItem(seededWing,
                        new NamespacedKey("slimeworks","soulbound_elytra")) &&
                seededWing.hasData(DataComponentTypes.GLIDER) &&
                seededWing.getData(DataComponentTypes.EQUIPPABLE) != null &&
                Key.key("slimeworks:soulbound_elytra").equals(
                        seededWing.getData(DataComponentTypes.EQUIPPABLE).assetId()),
                "Crafted Soulbound Elytra pre-registration seed must survive native registration");
        for (ItemStack original : List.of(items.cobaltPickaxe(), items.bladeOfVampires())) {
            var result = runes.apply(original, items.soulboundRune());
            require(result.status() == AdvancedRuneListener.Status.APPLIED &&
                    result.remainingRune() == null && AdvancedRuneListener.isBound(result.target()) &&
                    RebarItem.isRebarItem(result.target()) &&
                    original.getPersistentDataContainer().getKeys().stream()
                            .allMatch(key -> result.target().getPersistentDataContainer().has(key)) &&
                    original.getData(DataComponentTypes.ITEM_MODEL)
                            .equals(result.target().getData(DataComponentTypes.ITEM_MODEL)),
                    "Soulbound Rune altered native equipment identity or amount");
            ItemStack bound = result.target();
            ItemStack named = bound.clone();
            named.editMeta(meta -> meta.displayName(Component.text("Renamed native gear")));
            ItemStack worn = named.clone();
            worn.editMeta(meta -> ((Damageable) meta).setDamage(3));
            ItemStack disenchanted = bound.clone();
            Enchantment first = bound.getEnchantments().keySet().iterator().next();
            disenchanted.removeEnchantment(first);
            ItemStack material = ItemStack.of(Material.IRON_INGOT);
            require(AdvancedRuneListener.allowsAnvilResult(bound, null, named) &&
                    AdvancedRuneListener.allowsAnvilResult(bound, material, worn) &&
                    AdvancedRuneListener.allowsGrindstoneResult(bound, null, named) &&
                    AdvancedRuneListener.allowsGrindstoneResult(null, bound, disenchanted) &&
                    AdvancedRuneListener.allowsAnvilResult(original, null, original.clone()),
                    "Compatible native rename, repair, disenchant or unbound preservation denied");

            NamespacedKey rebarId = bound.getPersistentDataContainer().getKeys().stream()
                    .filter(k -> k.getKey().equals("rebar_item_key")).findFirst().orElseThrow();
            ItemStack stripped = bound.clone();
            stripped.editMeta(meta -> meta.getPersistentDataContainer().remove(rebarId));
            require(!RebarItem.isRebarItem(stripped), "Test did not remove actual Rebar identity");

            ItemStack wrongModel = bound.clone();
            wrongModel.setData(DataComponentTypes.ITEM_MODEL,
                    Key.key("minecraft:" + (original.getType() == Material.IRON_PICKAXE
                            ? "iron_pickaxe" : "golden_sword")));
            ItemStack future = bound.clone();
            future.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),
                    PersistentDataType.INTEGER, 2));
            ItemStack extra = bound.clone();
            extra.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","unexpected_station_state"),
                    PersistentDataType.INTEGER, 9));
            ItemStack mutated = bound.clone();
            mutated.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","soulbound_schema"),
                    PersistentDataType.INTEGER, 2));
            ItemStack vanillaWithMarker = ItemStack.of(original.getType());
            vanillaWithMarker.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","soulbound_schema"),
                    PersistentDataType.INTEGER, 1));

            for (ItemStack invalid : List.of(
                    original, ItemStack.of(original.getType()), stripped, wrongModel,
                    future, extra, mutated, vanillaWithMarker)) {
                require(!AdvancedRuneListener.allowsAnvilResult(bound, material, invalid) &&
                        !AdvancedRuneListener.allowsGrindstoneResult(bound, null, invalid) &&
                        !AdvancedRuneListener.allowsGrindstoneResult(null, bound, invalid),
                        "Native bound equipment identity was stripped, fabricated or altered");
            }
            require(!AdvancedRuneListener.allowsAnvilResult(
                            ItemStack.of(original.getType()), bound,
                            ItemStack.of(original.getType())) &&
                    !AdvancedRuneListener.allowsAnvilResult(
                            ItemStack.of(original.getType()), bound, bound),
                    "Native sacrifice was transferred into unrelated vanilla equipment");
            require(!AdvancedRuneListener.allowsAnvilResult(
                            original, material, ItemStack.of(original.getType())) &&
                    !AdvancedRuneListener.allowsGrindstoneResult(
                            original, null, ItemStack.of(original.getType())) &&
                    !AdvancedRuneListener.allowsSmithingResult(
                            ItemStack.of(Material.SENTRY_ARMOR_TRIM_SMITHING_TEMPLATE),
                            original, ItemStack.of(Material.REDSTONE), wrongModel) &&
                    !AdvancedRuneListener.allowsAnvilResult(
                            ItemStack.of(original.getType()), material, original),
                    "Unbound native identity was removed or manufactured");

            // Complete owner payload must be conserved, not merely the two
            // Slimeworks identity/version keys. A legitimate rename preserves it.
            ItemStack owned = bound.clone();
            var ownerKey = new NamespacedKey("slimeworks","test_owner_payload");
            owned.editMeta(meta -> meta.getPersistentDataContainer().set(
                    ownerKey, PersistentDataType.STRING, "owner-v1"));
            ItemStack safeRename = owned.clone();
            safeRename.editMeta(meta -> meta.displayName(Component.text("With owner preserved")));
            require(AdvancedRuneListener.allowsAnvilResult(owned, null, safeRename),
                    "Unchanged native owner payload denied on a rename");
            ItemStack changedOwner = safeRename.clone();
            changedOwner.editMeta(meta -> meta.getPersistentDataContainer().set(
                    ownerKey, PersistentDataType.STRING, "different-owner"));
            require(!AdvancedRuneListener.allowsAnvilResult(owned, null, changedOwner),
                    "Changed owner payload passed despite identical ID/schema");

            // Repeated references must be kept exactly once, while a cloned
            // equivalent is a distinct legitimate piece of gear.
            var drops = new ArrayList<>(List.of(bound, bound, bound.clone(), original));
            var keep = new ArrayList<ItemStack>();
            AdvancedRuneListener.retainBoundDrops(drops, keep);
            AdvancedRuneListener.retainBoundDrops(drops, keep);
            require(drops.size() == 1 && drops.getFirst() == original && keep.size() == 2 &&
                    keep.getFirst() == bound && keep.stream().allMatch(AdvancedRuneListener::isBound),
                    "Bound native death transfer lost gear or duplicated aliased references");
        }
        checkNativeDeathAndBindingRefusal(items, runes);
        logger.info("SLIMEWORKS_NATIVE_REBAR_REPAIR_IDENTITY_PASS (native Cobalt/Blade Rune, anvil/grindstone/smithing identity, owner PDC, death conservation, forged/degraded native death refusal)");
    }

    private static void checkNativeDeathAndBindingRefusal(SlimeworksItems items,
                                                          AdvancedRuneListener runes) {
        var rebarKey = new NamespacedKey("slimeworks", "item_schema_version");
        var soulboundKey = new NamespacedKey("slimeworks", "soulbound_schema");
        for (ItemStack original : List.of(items.cobaltPickaxe(), items.bladeOfVampires())) {
            ItemStack bound = runes.apply(original, items.soulboundRune()).target();
            require(bound != null && AdvancedRuneListener.isBound(bound),
                    "Fixture needs a genuine native Soulbound item");

            ItemStack worn = bound.clone();
            worn.editMeta(meta -> ((Damageable)meta).setDamage(1));
            ItemStack withOwner = bound.clone();
            withOwner.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","known_owner"),
                    PersistentDataType.STRING, "owner-preserved"));
            require(AdvancedRuneListener.isBound(worn) &&
                    AdvancedRuneListener.isBound(withOwner),
                    "Ordinary wear or retained owner PDC lost a valid binding");

            ItemStack future = bound.clone();
            future.editMeta(meta -> meta.getPersistentDataContainer().set(
                    rebarKey, PersistentDataType.INTEGER, 2));
            ItemStack malformed = bound.clone();
            malformed.editMeta(meta -> {
                meta.getPersistentDataContainer().remove(rebarKey);
                meta.getPersistentDataContainer().set(rebarKey, PersistentDataType.STRING, "unknown");
            });
            ItemStack changedModel = bound.clone();
            changedModel.setData(DataComponentTypes.ITEM_MODEL, Key.key(
                    "minecraft:" + original.getType().name().toLowerCase(java.util.Locale.ROOT)));
            ItemStack changedCarrier = bound.clone();
            changedCarrier.setType(Material.DIAMOND_SWORD);
            ItemStack removedNative = bound.clone();
            NamespacedKey key = removedNative.getPersistentDataContainer().getKeys().stream()
                    .filter(k -> k.getKey().equals("rebar_item_key")).findFirst().orElseThrow();
            removedNative.editMeta(meta -> meta.getPersistentDataContainer().remove(key));
            ItemStack forgedModel = ItemStack.of(original.getType());
            forgedModel.setData(DataComponentTypes.ITEM_MODEL,
                    original.getData(DataComponentTypes.ITEM_MODEL));
            forgedModel.editMeta(meta -> meta.getPersistentDataContainer().set(
                    soulboundKey, PersistentDataType.INTEGER, 1));
            ItemStack forgedSchema = ItemStack.of(original.getType());
            forgedSchema.editMeta(meta -> {
                meta.getPersistentDataContainer().set(soulboundKey, PersistentDataType.INTEGER, 1);
                meta.getPersistentDataContainer().set(rebarKey, PersistentDataType.INTEGER, 1);
            });
            // A removed Rebar ID or orphaned Slimeworks model is not a
            // plain vanilla item: only the original native identity could
            // have legitimately produced these components.
            for (ItemStack invalid : List.of(future, malformed, changedModel,
                    changedCarrier, removedNative, forgedModel, forgedSchema)) {
                ItemStack prior = invalid.clone();
                require(!AdvancedRuneListener.isBound(invalid) &&
                        runes.apply(invalid, items.soulboundRune()).status()
                            == AdvancedRuneListener.Status.INVALID_TARGET &&
                        invalid.equals(prior),
                        "Invalid native-looking item acquired Soulbound status or spent a Rune");
                require(!AdvancedRuneListener.allowsAnvilResult(invalid, null, invalid.clone()) &&
                        !AdvancedRuneListener.allowsGrindstoneResult(invalid, null, invalid.clone()),
                        "Malformed native source was admitted to vanilla repair stations");
            }
            var drops = new ArrayList<>(List.of(
                    future, malformed, changedModel, changedCarrier, removedNative,
                    forgedModel, forgedSchema, bound, worn, withOwner, original));
            var keep = new ArrayList<ItemStack>();
            AdvancedRuneListener.retainBoundDrops(drops, keep);
            require(keep.size() == 3 && keep.get(0) == bound && keep.get(1) == worn &&
                    keep.get(2) == withOwner && drops.size() == 8 &&
                    drops.getLast() == original,
                    "Death transferred a counterfeit/unsupported native item or lost genuine gear");
            AdvancedRuneListener.retainBoundDrops(drops, keep);
            require(keep.size() == 3 && drops.size() == 8,
                    "Second death-transfer pass changed invalid/native item counts");
            // Vanilla Soulbound Rune must retain its original use case.
            ItemStack vanilla = runes.apply(ItemStack.of(Material.DIAMOND_SWORD),
                    items.soulboundRune()).target();
            require(vanilla != null && AdvancedRuneListener.isBound(vanilla),
                    "Native safeguards disabled ordinary Soulbound vanilla equipment");
        }
    }

    private static void require(boolean success, String why) {
        if (!success) throw new AssertionError(why);
    }
}
