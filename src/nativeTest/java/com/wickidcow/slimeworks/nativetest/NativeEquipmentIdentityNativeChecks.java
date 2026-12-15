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
        logger.info("SLIMEWORKS_NATIVE_REBAR_REPAIR_IDENTITY_PASS (native Cobalt/Blade Rune, anvil/grindstone/smithing identity, owner PDC, death conservation)");
    }

    private static void require(boolean success, String why) {
        if (!success) throw new AssertionError(why);
    }
}
