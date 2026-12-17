package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.PiglinBarterEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

/** A bounded bonus to completed native barters, never a separately spawned drop. */
public final class StrangeNetherGooBarter implements Listener {
    public static final String CONFIG_KEY = "drops.strange-nether-goo-percent";
    public static final int DEFAULT_PERCENT = 5;
    private static final int MAX_OUTCOME_STACKS = 16;
    private static final NamespacedKey ID = new NamespacedKey("slimeworks", "strange_nether_goo");
    private final ItemStack goo;
    private final ItemStack plainGold = ItemStack.of(Material.GOLD_INGOT);
    private final int percent;
    private final IntSupplier roll;

    public StrangeNetherGooBarter(SlimeworksItems items, int percent) {
        this(items, percent, () -> ThreadLocalRandom.current().nextInt(100));
    }

    public StrangeNetherGooBarter(SlimeworksItems items, int percent, IntSupplier roll) {
        this.goo = Objects.requireNonNull(items).strangeNetherGoo();
        this.percent = Math.clamp(percent, 0, 100);
        this.roll = Objects.requireNonNull(roll);
    }

    public static int configuredPercent(JavaPlugin plugin) {
        return Math.clamp(plugin.getConfig().getInt(CONFIG_KEY, DEFAULT_PERCENT), 0, 100);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBarter(PiglinBarterEvent event) {
        if (!Bukkit.isPrimaryThread() || event.isCancelled() || percent == 0 ||
                !plainGold.equals(event.getInput())) return;
        var outcome = event.getOutcome();
        if (outcome.isEmpty() || outcome.size() > MAX_OUTCOME_STACKS) return;
        for (var stack : outcome) {
            if (stack == null || stack.getType().isAir() || stack.getAmount() < 1 || isGoo(stack)) return;
        }
        if (percent < 100) {
            int value = roll.getAsInt();
            if (value < 0 || value >= 100) throw new IllegalStateException("Barter roll outside 0..99");
            if (value >= percent) return;
        }
        outcome.add(goo.clone());
    }

    // Shared with the native crafting admission guard. Reserve genuine Goo
    // even when its schema/lore differs, so a stale item is not lost as dye.
    static boolean isGoo(ItemStack stack) {
        return stack != null && stack.getType() == Material.PURPLE_DYE &&
                RebarItem.isRebarItem(stack, ID);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (isGoo(event.getItem())) event.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        var inventory = event.getPlayer().getInventory();
        ItemStack held = event.getHand() == EquipmentSlot.HAND
                ? inventory.getItemInMainHand() : inventory.getItemInOffHand();
        if (isGoo(held)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (event.getBlock().getType() == Material.DISPENSER && isGoo(event.getItem())) event.setCancelled(true);
    }
}
