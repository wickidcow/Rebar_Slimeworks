package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.RebarItemSchema;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Objects;

/**
 * The exact registered native identity used for Slimeworks block placement.
 * A model, name, lore, material or unregistered copy is never an authority.
 *
 * This check does not cryptographically attest an inventory item: a server
 * administrator able to reproduce every native NBT component can reproduce a
 * normal game item. Placement still requires permission and protection checks.
 */
final class NativePlacementIdentity {
    private static final NamespacedKey SCHEMA =
            new NamespacedKey("slimeworks", "item_schema_version");

    private NativePlacementIdentity() {}

    static boolean matches(ItemStack supplied, NamespacedKey registeredKey,
                           ItemStack canonicalTemplate) {
        if (supplied == null || canonicalTemplate == null ||
                registeredKey == null || !"slimeworks".equals(registeredKey.getNamespace()) ||
                supplied.getType().isAir() || canonicalTemplate.getType().isAir() ||
                supplied.getAmount() < 1 || canonicalTemplate.getAmount() != 1 ||
                supplied.getAmount() > supplied.getMaxStackSize() ||
                supplied.getAmount() > canonicalTemplate.getMaxStackSize() ||
                supplied.getType() != canonicalTemplate.getType()) return false;
        try {
            if (!RebarItem.isRebarItem(supplied, registeredKey) ||
                    !RebarItem.isRebarItem(canonicalTemplate, registeredKey) ||
                    !supplied.isSimilar(canonicalTemplate)) return false;
            var meta = supplied.getPersistentDataContainer();
            if (!meta.has(SCHEMA, PersistentDataType.INTEGER) ||
                    !Integer.valueOf(1).equals(meta.get(SCHEMA, PersistentDataType.INTEGER)))
                return false;
            RebarItemSchema schema = RebarItemSchema.fromStack(supplied);
            RebarItemSchema trusted = RebarItemSchema.fromStack(canonicalTemplate);
            return schema != null && trusted != null &&
                    registeredKey.equals(schema.getKey()) &&
                    registeredKey.equals(trusted.getKey()) &&
                    schema.getOriginalTemplate() != null &&
                    trusted.getOriginalTemplate() != null &&
                    schema.getOriginalTemplate().getType() == canonicalTemplate.getType() &&
                    trusted.getOriginalTemplate().getType() == canonicalTemplate.getType();
        } catch (RuntimeException malformed) {
            return false;
        }
    }
}
