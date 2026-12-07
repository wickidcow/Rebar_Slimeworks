package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;

import java.util.Objects;
import java.util.function.Consumer;

/** A native menu, not a copied inventory or a simulated crafting transaction. */
public final class PortableCrafterListener implements Listener {
    // Paper primary-thread only; shared across listener instances to prevent
    // nested menu opens from synchronous InventoryOpenEvent or research hooks.
    private static boolean opening;
    private final ItemStack template;
    private final Consumer<Player> opener;

    public PortableCrafterListener(SlimeworksItems items) {
        this(items, player -> MenuType.CRAFTING.builder().checkReachable(false).build(player).open());
    }

    /** Synthetic native fixture substitutes only the actual client menu opening boundary. */
    public static PortableCrafterListener forValidation(SlimeworksItems items, Consumer<Player> opener) {
        return new PortableCrafterListener(items, opener);
    }

    private PortableCrafterListener(SlimeworksItems items, Consumer<Player> opener) {
        this.template = items.portableCrafter();
        this.opener = Objects.requireNonNull(opener);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        // Air-only avoids claiming another machine or protected block click.
        // RIGHT_CLICK_AIR may be predicted-cancelled for block use; honor
        // the separate item-use result rather than overriding item denial.
        if (!Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_AIR ||
                event.getHand() != EquipmentSlot.HAND ||
                event.useItemInHand() == Event.Result.DENY) return;
        ItemStack held = event.getItem();
        if (held == null || !template.isSimilar(held) || held.getAmount() < 1 ||
                held.getAmount() > held.getMaxStackSize()) return;
        // Claim only authentic air interactions. Refuse nested opens before
        // invoking any more external player/research/menu callbacks.
        event.setCancelled(true);
        if (opening) return;
        opening = true;
        try {
            ItemStack expected = held.clone();
            Player player = event.getPlayer();
            if (!player.isOnline() || player.getGameMode() == GameMode.SPECTATOR ||
                    !player.hasPermission("slimeworks.portablecrafter.use") ||
                    !Research.canPlayerUse(player, new org.bukkit.NamespacedKey("slimeworks", "portable_crafter"), false) ||
                    !player.isOnline() || player.getGameMode() == GameMode.SPECTATOR ||
                    !expected.equals(player.getInventory().getItemInMainHand())) return;
            // The server owns the crafting menu lifecycle and item return.
            // No copied slots, tick task or location-bound menu.
            opener.accept(player);
        } finally {
            opening = false;
            event.setCancelled(true);
        }
    }
}
