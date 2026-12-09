package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.GameMode;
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
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

/** Both manual pans share the machine's immutable reward tables. */
public final class GoldPanListener implements Listener {
    private record Pan(ItemStack template, List<PanningRecipes.Outcome> outcomes) {}
    private final Pan regular;
    private final Pan nether;
    private final IntSupplier roll;
    // A single synchronous transaction across listeners, including protection callbacks.
    private static boolean active;

    public GoldPanListener(SlimeworksItems items) {
        this(items, () -> ThreadLocalRandom.current().nextInt(100));
    }
    public GoldPanListener(SlimeworksItems items, IntSupplier roll) {
        regular = new Pan(items.goldPan(), PanningRecipes.outcomes(items, Material.GRAVEL));
        nether = new Pan(items.netherGoldPan(), PanningRecipes.outcomes(items, Material.SOUL_SAND));
        this.roll = Objects.requireNonNull(roll);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getHand() != EquipmentSlot.HAND ||
                event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Block block = event.getClickedBlock();
        if (block == null || !loaded(block)) return;
        Material input = block.getType();
        Pan pan = switch (input) {
            case GRAVEL -> regular;
            case SOUL_SAND -> nether;
            default -> null;
        };
        if (pan == null || event.getItem() == null || !event.getItem().isSimilar(pan.template())) return;
        ItemStack clicked = event.getItem().clone();
        Player player = event.getPlayer();
        event.setCancelled(true);
        if (active) return;
        active = true;
        try {
            int slot = player.getInventory().getHeldItemSlot();
            if (!admitted(player, block, input, clicked, slot)) return;
            BlockBreakEvent attemptedBreak = new BlockBreakEvent(block, player);
            attemptedBreak.setDropItems(false);
            attemptedBreak.setExpToDrop(0);
            Bukkit.getPluginManager().callEvent(attemptedBreak);
            if (attemptedBreak.isCancelled() || !admitted(player, block, input, clicked, slot)) return;
            int selected = PanningRecipes.indexForRoll(pan.outcomes(), roll.getAsInt());
            ItemStack reward = pan.outcomes().get(selected).item();
            if (!admitted(player, block, input, clicked, slot)) return;
            block.setType(Material.AIR, false);
            if (block.getType() != Material.AIR) return;
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), reward);
        } finally {
            active = false;
            event.setCancelled(true);
        }
    }

    private static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    private static boolean admitted(Player player, Block block, Material input, ItemStack expected, int slot) {
        if (!player.hasPermission("slimeworks.tools.goldpan") || !player.isOnline() || player.isDead() ||
                (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE) ||
                !player.getWorld().equals(block.getWorld())) return false;
        var inventory = player.getInventory();
        ItemStack actual = inventory.getItemInMainHand();
        return inventory.getHeldItemSlot() == slot && expected.equals(actual) && actual.getAmount() >= 1 &&
                actual.getAmount() <= actual.getMaxStackSize() && loaded(block) && block.getType() == input;
    }
}
