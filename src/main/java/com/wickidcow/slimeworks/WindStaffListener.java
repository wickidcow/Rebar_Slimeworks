package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.block.Block;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.Objects;
import java.util.function.Predicate;

/** Bounded, self-only movement. No inventory mutation or recurring work. */
public final class WindStaffListener implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("slimeworks", "staff_elemental_wind");
    public static final Key COOLDOWN_GROUP = Key.key("slimeworks:staff_elemental_wind");
    private static final int COOLDOWN_TICKS = 10;
    private static final double SPEED = 2.0;
    private static boolean active;
    private final ItemStack template;
    private final Predicate<FoodLevelChangeEvent> authorizeFood;

    public WindStaffListener(SlimeworksItems items) {
        this(items, FoodLevelChangeEvent::callEvent);
    }

    /** Test seam for synchronous cancellation and stale-state callbacks. */
    public WindStaffListener(SlimeworksItems items, Predicate<FoodLevelChangeEvent> authorizeFood) {
        this.template = items.windStaff();
        this.authorizeFood = Objects.requireNonNull(authorizeFood);
    }

    public static boolean isLaunchSurface(Material type) {
        // Avoid consuming block interaction on containers or active blocks.
        return type == Material.STONE || type == Material.COBBLESTONE ||
                type == Material.DIRT || type == Material.GRASS_BLOCK;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getHand() != EquipmentSlot.HAND ||
                event.useItemInHand() == Event.Result.DENY) return;
        LaunchSurface surface = null;
        if (event.getAction() != Action.RIGHT_CLICK_AIR) {
            if (event.getAction() != Action.RIGHT_CLICK_BLOCK ||
                    event.useInteractedBlock() == Event.Result.DENY) return;
            Block clicked = event.getClickedBlock();
            if (clicked == null || !loaded(clicked)) return;
            Material type = clicked.getType();
            if (!isLaunchSurface(type)) return;
            surface = new LaunchSurface(clicked, type);
        }
        ItemStack held = event.getItem();
        if (held == null || held.getAmount() < 1 || held.getAmount() > held.getMaxStackSize() ||
                !template.isSimilar(held)) return;
        event.setCancelled(true);
        if (active) return;
        active = true;
        try {
            ItemStack expected = held.clone();
            Player player = event.getPlayer();
            if (!eligible(player, expected) || !surfaceCurrent(surface, player) ||
                    !player.hasPermission("slimeworks.staff.wind.use") ||
                    !Research.canPlayerUse(player, ID, false) || !eligible(player, expected) ||
                    !surfaceCurrent(surface, player)) return;
            int food = player.getFoodLevel();
            float saturation = player.getSaturation();
            if (food < 1 || food > 20 || !Float.isFinite(saturation) || saturation < 0) return;
            var proposal = new FoodLevelChangeEvent(player, food - 1, null);
            if (!authorizeFood.test(proposal) || proposal.isCancelled() || proposal.getFoodLevel() != food - 1 ||
                    !eligible(player, expected) || !surfaceCurrent(surface, player) ||
                    player.getFoodLevel() != food ||
                    Float.compare(player.getSaturation(), saturation) != 0) return;
            var direction = player.getLocation().getDirection();
            double length = direction.lengthSquared();
            if (!Double.isFinite(length) || length < 0.000001) return;
            direction.normalize().multiply(SPEED);
            // Set cooldown before debit; callbacks must not override foreign state.
            player.setCooldown(COOLDOWN_GROUP, COOLDOWN_TICKS);
            if (!stillHolding(player, expected) || !surfaceCurrent(surface, player) ||
                    player.getCooldown(COOLDOWN_GROUP) != COOLDOWN_TICKS ||
                    player.getFoodLevel() != food || Float.compare(player.getSaturation(), saturation) != 0) return;
            player.setFoodLevel(food - 1);
            if (player.getFoodLevel() != food - 1) return;
            if (player.getSaturation() > food - 1) player.setSaturation(food - 1);
            // Never refund food on a later velocity cancellation: the native
            // movement or another listener may already have applied the launch.
            if (stillHolding(player, expected) && surfaceCurrent(surface, player) &&
                    player.getCooldown(COOLDOWN_GROUP) == COOLDOWN_TICKS &&
                    player.getFoodLevel() == food - 1) player.setVelocity(direction);
        } finally {
            active = false;
            event.setCancelled(true);
        }
    }

    private record LaunchSurface(Block block, Material originalType) {}

    private static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    /** Never force-load a clicked chunk or launch against a replaced surface. */
    private static boolean surfaceCurrent(LaunchSurface surface, Player player) {
        if (surface == null) return true;
        Block block = surface.block();
        return player.getWorld().equals(block.getWorld()) && loaded(block) &&
                block.getType() == surface.originalType();
    }

    private static boolean eligible(Player player, ItemStack expected) {
        return stillHolding(player, expected) && player.getCooldown(COOLDOWN_GROUP) == 0;
    }

    private static boolean stillHolding(Player player, ItemStack expected) {
        var mode = player.getGameMode();
        return player.isOnline() && !player.isDead() && !player.isInsideVehicle() &&
                (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) &&
                expected.equals(player.getInventory().getItemInMainHand());
    }
}
