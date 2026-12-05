package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/** A real Gold Pan action with the publicly documented Slimefun4 gravel results. */
public final class GoldPanListener implements Listener {
    private final SlimeworksItems items;

    public GoldPanListener(SlimeworksItems items) {
        this.items = items;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        // Bukkit exposes separate decisions for the clicked block and held item.
        // A plugin may deny use of the Gold Pan without denying block interaction.
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        Block gravel = event.getClickedBlock();
        if (gravel == null || gravel.getType() != Material.GRAVEL) return;
        if (!RebarItem.isRebarItem(event.getItem(), items.goldPanKey())) return;
        Player player = event.getPlayer();
        event.setCancelled(true);

        if (!player.hasPermission("slimeworks.tools.goldpan")) return;

        // Dispatch a normal block-break permission event so claim/protection plugins
        // can deny removal. Integration testing with each installed claim plugin is required.
        BlockBreakEvent attemptedBreak = new BlockBreakEvent(gravel, player);
        attemptedBreak.setDropItems(false);
        Bukkit.getPluginManager().callEvent(attemptedBreak);
        if (attemptedBreak.isCancelled() || gravel.getType() != Material.GRAVEL) return;

        final GoldPanDrops.Outcome outcome =
                GoldPanDrops.fromRoll(ThreadLocalRandom.current().nextInt(100));
        ItemStack drop = switch (outcome) {
            case FLINT -> ItemStack.of(Material.FLINT);
            case SIFTED_ORE -> items.siftedOre();
            case CLAY_BALL -> ItemStack.of(Material.CLAY_BALL);
            case IRON_NUGGET -> ItemStack.of(Material.IRON_NUGGET);
        };

        gravel.setType(Material.AIR, false);
        gravel.getWorld().dropItemNaturally(gravel.getLocation().add(0.5, 0.5, 0.5), drop);
    }
}
