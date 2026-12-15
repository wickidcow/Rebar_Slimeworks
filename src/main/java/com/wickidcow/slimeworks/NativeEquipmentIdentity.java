package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.RebarItemSchema;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/**
 * Read-only native equipment conservation for explicit vanilla station
 * proposals. Bukkit retains control of recipes, wear, enchantments and XP.
 * No inventory writes, registered item changes, polling or world access.
 */
final class NativeEquipmentIdentity {
    private static final NamespacedKey ITEM_SCHEMA =
            new NamespacedKey("slimeworks", "item_schema_version");
    private NativeEquipmentIdentity() {}

    /** Require all native sources to retain one common registered identity.
     * Never allow a fabricated native output without any native input.
     */
    static boolean preserves(ItemStack result, ItemStack... inputs) {
        boolean nativeSource = false;
        for (ItemStack input : inputs) {
            if (!RebarItem.isRebarItem(input)) continue;
            nativeSource = true;
            if (!same(input, result)) return false;
        }
        return nativeSource || !RebarItem.isRebarItem(result);
    }

    private static boolean same(ItemStack before, ItemStack after) {
        if (before == null || after == null || !RebarItem.isRebarItem(after) ||
                before.getType() != after.getType() ||
                before.getAmount() != 1 || after.getAmount() != 1) return false;
        try {
            RebarItemSchema original = RebarItemSchema.fromStack(before);
            RebarItemSchema result = RebarItemSchema.fromStack(after);
            if (original == null || result == null ||
                    !original.getKey().equals(result.getKey()) ||
                    !Objects.equals(before.getData(DataComponentTypes.ITEM_MODEL),
                            after.getData(DataComponentTypes.ITEM_MODEL)) ||
                    !Objects.equals(before.getData(DataComponentTypes.EQUIPPABLE),
                            after.getData(DataComponentTypes.EQUIPPABLE))) return false;

            if ("slimeworks".equals(original.getKey().getNamespace())) {
                var oldTags = before.getPersistentDataContainer();
                var newTags = after.getPersistentDataContainer();
                if (!oldTags.has(ITEM_SCHEMA, PersistentDataType.INTEGER) ||
                        !newTags.has(ITEM_SCHEMA, PersistentDataType.INTEGER) ||
                        !Integer.valueOf(1).equals(oldTags.get(ITEM_SCHEMA, PersistentDataType.INTEGER)) ||
                        !Integer.valueOf(1).equals(newTags.get(ITEM_SCHEMA, PersistentDataType.INTEGER)) ||
                        !Objects.equals(before.getData(DataComponentTypes.ITEM_MODEL),
                                original.getOriginalTemplate().getData(DataComponentTypes.ITEM_MODEL)))
                    return false;
            }

            // Preserve every registered item's native + third-party custom
            // state, including otherwise unknown PDC types and owner metadata.
            // Fail closed if Paper cannot serialize a container.
            return Arrays.equals(before.getPersistentDataContainer().serializeToBytes(),
                    after.getPersistentDataContainer().serializeToBytes());
        } catch (IOException | RuntimeException invalidNativeState) {
            return false;
        }
    }
}
