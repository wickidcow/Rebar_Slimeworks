package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Only register native items with working behavior; 565 pack assets are NOT 565 gameplay items. */
public final class SlimeworksItems {
    private final NamespacedKey goldPanKey;
    private final NamespacedKey siftedOreKey;
    private final NamespacedKey outputChestKey;
    private final NamespacedKey schemaVersionKey;
    private final ItemStack goldPan;
    private final ItemStack siftedOre;
    private final ItemStack outputChest;

    public SlimeworksItems(JavaPlugin plugin) {
        this.goldPanKey = new NamespacedKey(plugin, "gold_pan");
        this.siftedOreKey = new NamespacedKey(plugin, "sifted_ore");
        this.outputChestKey = new NamespacedKey(plugin, "output_chest");
        this.schemaVersionKey = new NamespacedKey(plugin, "item_schema_version");
        this.goldPan = createTemplate(Material.BOWL, goldPanKey);
        this.siftedOre = createTemplate(Material.GUNPOWDER, siftedOreKey);
        this.outputChest = createTemplate(Material.CHEST, outputChestKey);
    }

    private ItemStack createTemplate(Material base, NamespacedKey id) {
        // PDC-based Rebar identity is authoritative; ITEM_MODEL is only visual.
        return ItemStackBuilder.rebar(base, id)
                .set(DataComponentTypes.ITEM_MODEL, Key.key(id.toString()))
                .editPdc(pdc -> pdc.set(schemaVersionKey, PersistentDataType.INTEGER, 1))
                .build();
    }

    public void register() {
        RebarItem.register(RebarItem.class, goldPan);
        RebarItem.register(RebarItem.class, siftedOre);
        // Native CHEST must remain placeable in Rebar. Plain RebarItem is
        // rejected by RebarItemSchema.prePlace for vanilla block placement.
        RebarItem.register(OutputChestItem.class, outputChest);
    }

    public NamespacedKey goldPanKey() {
        return goldPanKey;
    }

    public ItemStack goldPan() {
        return goldPan.clone();
    }

    public ItemStack siftedOre() {
        return siftedOre.clone();
    }

    public NamespacedKey outputChestKey() {
        return outputChestKey;
    }

    public ItemStack outputChest() {
        return outputChest.clone();
    }
}
