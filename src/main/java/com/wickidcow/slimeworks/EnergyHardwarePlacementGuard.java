package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import java.util.List;

/** No live power block may silently become a vanilla head or lose its ID. */
public final class EnergyHardwarePlacementGuard implements Listener {
    private static final List<NamespacedKey> IDS = List.of(
            new NamespacedKey("slimeworks", "energy_regulator"),
            new NamespacedKey("slimeworks", "energy_connector"),
            new NamespacedKey("slimeworks", "small_capacitor"),
            new NamespacedKey("slimeworks", "medium_capacitor"),
            new NamespacedKey("slimeworks", "big_capacitor"),
            new NamespacedKey("slimeworks", "large_capacitor"),
            new NamespacedKey("slimeworks", "carbonado_edged_capacitor"),
            new NamespacedKey("slimeworks", "energized_capacitor"));

    /** Blocks only genuine mapped Slimeworks heads, not cosmetic imitators. */
    public static boolean isDormantHardware(ItemStack item) {
        if (item == null || item.getType() != Material.PLAYER_HEAD) return false;
        for (var id : IDS) if (RebarItem.isRebarItem(item, id)) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!isDormantHardware(event.getItemInHand())) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage(Component.text(
                "Slimeworks electricity hardware is not placeable yet. Your item is safe.",
                NamedTextColor.YELLOW));
    }
}
