package com.wickidcow.slimeworks;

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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

/** Both manual pans share the machine's immutable reward tables. */
public final class GoldPanListener implements Listener {
    private record Pan(ItemStack template, List<PanningRecipes.Outcome> outcomes) {}
    private final Pan regular;
    private final Pan nether;
    private final IntSupplier roll;
    // Main-thread calls currently in progress only; never retained world/player history.
    private final Set<Block> active = new HashSet<>();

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
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Block block = event.getClickedBlock();
        if (block == null) return;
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
        if (!player.hasPermission("slimeworks.tools.goldpan") ||
                !matchesHand(player, clicked) || !active.add(block)) return;
        try {
            BlockBreakEvent attemptedBreak = new BlockBreakEvent(block, player);
            attemptedBreak.setDropItems(false);
            attemptedBreak.setExpToDrop(0);
            Bukkit.getPluginManager().callEvent(attemptedBreak);
            if (attemptedBreak.isCancelled() || block.getType() != input ||
                    !matchesHand(player, clicked) || !player.hasPermission("slimeworks.tools.goldpan")) return;
            int selected = PanningRecipes.indexForRoll(pan.outcomes(), roll.getAsInt());
            ItemStack reward = pan.outcomes().get(selected).item();
            block.setType(Material.AIR, false);
            if (block.getType() != Material.AIR) return;
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), reward);
        } finally {
            active.remove(block);
        }
    }

    private static boolean matchesHand(Player player, ItemStack expected) {
        ItemStack actual = player.getInventory().getItemInMainHand();
        return expected.equals(actual) && actual.getAmount() >= 1 &&
                actual.getAmount() <= actual.getMaxStackSize();
    }
}
