package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/** Event-only, one authentic item per useful treatment. */
public final class MedicalSupplyListener implements Listener {
    public enum Result { REJECTED, NO_BENEFIT, DENIED, CHANGED, USED, FAILED }
    private record Supply(NamespacedKey id, ItemStack item, int health, boolean extinguishes) {}
    private record State(double health, double max, int fire) {
        static State read(Player player) {
            var attribute = player.getAttribute(Attribute.MAX_HEALTH);
            return new State(player.getHealth(), attribute == null ? Double.NaN : attribute.getValue(),
                    player.getFireTicks());
        }
        boolean valid() {
            return Double.isFinite(health) && Double.isFinite(max) && health > 0 && max >= health;
        }
    }

    private final List<Supply> supplies;
    private final Logger logger;
    private final Set<UUID> active = new HashSet<>();

    public MedicalSupplyListener(SlimeworksItems items, Logger logger) {
        this.logger = Objects.requireNonNull(logger);
        supplies = List.of(
                new Supply(new NamespacedKey("slimeworks", "rag"), items.rag(), 4, true),
                new Supply(new NamespacedKey("slimeworks", "bandage"), items.bandage(), 8, true),
                new Supply(new NamespacedKey("slimeworks", "splint"), items.splint(), 4, false));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_AIR ||
                event.getHand() != EquipmentSlot.HAND || event.useItemInHand() == Event.Result.DENY)
            return;
        var item = event.getItem();
        if (find(item) == null) return;
        event.setCancelled(true);
        treat(event.getPlayer(), item.clone());
    }

    public Result treat(Player player, ItemStack expected) {
        if (!Bukkit.isPrimaryThread()) return Result.REJECTED;
        Supply supply = find(expected);
        if (supply == null || !allowed(player, supply)) return Result.REJECTED;
        UUID id = player.getUniqueId();
        if (!active.add(id)) return Result.CHANGED;
        try {
            var inventory = player.getInventory();
            int slot = inventory.getHeldItemSlot();
            if (slot < 0 || slot > 8 || !expected.equals(inventory.getItem(slot))) return Result.CHANGED;
            var before = State.read(player);
            if (!before.valid()) return Result.REJECTED;
            double healing = Math.min(supply.health(), before.max() - before.health());
            boolean extinguish = supply.extinguishes() && before.fire() > 0;
            if (healing <= 0 && !extinguish) return Result.NO_BENEFIT;

            if (healing > 0) {
                var event = new EntityRegainHealthEvent(player, healing, EntityRegainHealthEvent.RegainReason.CUSTOM);
                Bukkit.getPluginManager().callEvent(event);
                if (event.isCancelled() || !Double.isFinite(event.getAmount()) || event.getAmount() <= 0)
                    return Result.DENIED;
                // A third-party hook may reduce healing, not amplify a single item.
                healing = Math.min(healing, event.getAmount());
            }
            if (!allowed(player, supply) || inventory.getHeldItemSlot() != slot ||
                    !expected.equals(inventory.getItem(slot)) || !before.equals(State.read(player)))
                return Result.CHANGED;
            ItemStack remainder = expected.getAmount() == 1 ? null : expected.asQuantity(expected.getAmount()-1);
            boolean effectAttempted = false;
            try {
                inventory.setItem(slot, remainder == null ? null : remainder.clone());
                if (!matches(inventory, slot, remainder) || inventory.getHeldItemSlot() != slot ||
                        !allowed(player, supply) || !before.equals(State.read(player)))
                    throw new IllegalStateException("Treatment debit/state not confirmed");
                // No health credit is attempted until exactly one item is debited.
                if (healing > 0) {
                    effectAttempted = true;
                    double target = Math.min(before.max(), before.health() + healing);
                    player.setHealth(target);
                    double observed = player.getHealth();
                    if (!Double.isFinite(observed) || observed <= before.health() ||
                            Math.abs(observed - target) > 1e-4)
                        throw new IllegalStateException("Health credit not confirmed");
                }
                if (extinguish) {
                    effectAttempted = true;
                    player.setFireTicks(0);
                    if (player.getFireTicks() > 0)
                        throw new IllegalStateException("Extinguishing not confirmed");
                }
                return Result.USED;
            } catch (RuntimeException failure) {
                logger.warning("Slimeworks medical treatment failed: " + failure);
                try {
                    if (matches(inventory, slot, expected)) return Result.FAILED;
                    // No refund for a foreign slot or a possibly applied health/fire credit.
                    if (inventory.getHeldItemSlot() == slot && matches(inventory, slot, remainder) &&
                            (!effectAttempted || before.equals(State.read(player)))) {
                        inventory.setItem(slot, expected.clone());
                        if (matches(inventory, slot, expected)) return Result.FAILED;
                    }
                } catch (RuntimeException rollback) {
                    logger.warning("Slimeworks medical refund failed: " + rollback);
                }
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED: uncertain medical treatment; inspect before refunding");
                return Result.FAILED;
            }
        } finally {
            active.remove(id);
        }
    }

    private Supply find(ItemStack item) {
        if (item == null || item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()) return null;
        for (Supply supply : supplies) if (supply.item().isSimilar(item)) return supply;
        return null;
    }
    private static boolean allowed(Player player, Supply supply) {
        return player.isOnline() && !player.isDead() &&
                (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE) &&
                player.hasPermission("slimeworks.medical.use") && Research.canPlayerUse(player, supply.id(), false);
    }
    private static boolean matches(PlayerInventory inventory, int slot, ItemStack expected) {
        var actual = inventory.getItem(slot);
        return expected == null ? actual == null || actual.getType().isAir() : expected.equals(actual);
    }
}
