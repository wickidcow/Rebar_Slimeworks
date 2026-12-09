package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/** Event-only, one authentic item per useful treatment. */
public final class MedicalSupplyListener implements Listener {
    public enum Result { REJECTED, NO_BENEFIT, DENIED, CHANGED, USED, FAILED }
    private static final NamespacedKey VITAMINS = new NamespacedKey("slimeworks", "vitamins");
    private static final NamespacedKey MEDICINE = new NamespacedKey("slimeworks", "medicine");
    private record Supply(NamespacedKey id, ItemStack item, int health, boolean extinguishes,
                          boolean cures, boolean drink) {}
    private record State(double health, double max, int fire, PotionEffect poison, PotionEffect wither) {
        static State read(Player player, boolean cures) {
            var attribute = player.getAttribute(Attribute.MAX_HEALTH);
            return new State(player.getHealth(), attribute == null ? Double.NaN : attribute.getValue(),
                    player.getFireTicks(), cures ? player.getPotionEffect(PotionEffectType.POISON) : null,
                    cures ? player.getPotionEffect(PotionEffectType.WITHER) : null);
        }
        boolean valid() {
            return Double.isFinite(health) && Double.isFinite(max) && health > 0 && max >= health;
        }
        boolean hasBenefit(Supply supply) {
            return valid() && (health < max || (supply.extinguishes() && fire > 0) ||
                    (supply.cures() && (poison != null || wither != null)));
        }
    }

    private final List<Supply> supplies;
    private final Logger logger;
    // All treatment entry points run on Paper's primary thread. Share the
    // guard across listener instances, including callbacks from other plugins.
    private static final Set<UUID> ACTIVE = new HashSet<>();

    public MedicalSupplyListener(SlimeworksItems items, Logger logger) {
        this.logger = Objects.requireNonNull(logger);
        supplies = List.of(
                new Supply(new NamespacedKey("slimeworks", "rag"), items.rag(), 4, true, false, false),
                new Supply(new NamespacedKey("slimeworks", "bandage"), items.bandage(), 8, true, false, false),
                new Supply(new NamespacedKey("slimeworks", "splint"), items.splint(), 4, false, false, false),
                new Supply(VITAMINS, items.vitamins(), 8, true, true, false),
                new Supply(MEDICINE, items.medicine(), 8, true, true, true));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() ||
                (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK))
            return;
        var item = event.getItem();
        Supply supply = find(item);
        boolean advanced = advancedCarrier(item);
        boolean denied = event.useItemInHand() == Event.Result.DENY;
        boolean route = event.getAction() == Action.RIGHT_CLICK_AIR &&
                event.getHand() == EquipmentSlot.HAND && !denied;
        if (advanced) {
            // Vitamins must never plant as nether wart. Medicine may only
            // start its normal drinking action from a valid main-hand click.
            if (supply != null && supply.drink() && route) {
                Player player = event.getPlayer();
                if (allowed(player, supply) &&
                        item.equals(player.getInventory().getItemInMainHand()) &&
                        State.read(player, true).hasBenefit(supply)) return;
            }
            event.setUseItemInHand(Event.Result.DENY);
        }
        if (!route || supply == null || supply.drink()) return;
        event.setCancelled(true);
        try {
            treat(event.getPlayer(), item);
        } finally {
            // A callback may have reset this same interaction's cancellation.
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (!Bukkit.isPrimaryThread()) return;
        var item = event.getItem();
        var held = event.getPlayer().getInventory().getItem(event.getHand());
        if (!medicineCarrier(item) && !medicineCarrier(held)) return;
        if (event.isCancelled()) return;
        // Take over only at the end of the native drinking animation.
        // Paper's cancelled-consume branch returns without vanilla decrement
        // or bottle creation. Our transaction performs both in the same slot.
        event.setCancelled(true);
        try {
            Supply supply = find(item);
            if (event.getHand() != EquipmentSlot.HAND || event.getReplacement() != null ||
                    supply == null || !supply.drink() || !item.equals(held)) return;
            treat(event.getPlayer(), item);
        } finally {
            // Prevent vanilla consumption/bottle creation after our transaction,
            // even if a nested event callback resets the original cancellation.
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBrew(BrewEvent event) {
        // A custom reagent/potion must never become a different vanilla potion
        // while retaining its Slimeworks identity. No ordinary brew is changed.
        for (int slot = 0; slot < 4; slot++) {
            if (advancedCarrier(event.getContents().getItem(slot))) {
                event.setCancelled(true);
                return;
            }
        }
    }

    public Result treat(Player player, ItemStack expected) {
        if (!Bukkit.isPrimaryThread()) return Result.REJECTED;
        Supply supply = find(expected);
        if (supply == null) return Result.REJECTED;
        expected = expected.clone();
        UUID id = player.getUniqueId();
        if (!ACTIVE.add(id)) return Result.CHANGED;
        try {
            // Permission/research hooks are inside the guard, and the item
            // snapshot is taken before invoking any such authorization.
            if (!allowed(player, supply)) return Result.REJECTED;
            var inventory = player.getInventory();
            int slot = inventory.getHeldItemSlot();
            if (slot < 0 || slot > 8 || !expected.equals(inventory.getItem(slot))) return Result.CHANGED;
            var before = State.read(player, supply.cures());
            if (!before.valid()) return Result.REJECTED;
            if (!before.hasBenefit(supply)) return Result.NO_BENEFIT;
            double healing = Math.min(supply.health(), before.max() - before.health());
            boolean extinguish = supply.extinguishes() && before.fire() > 0;

            if (healing > 0) {
                var event = new EntityRegainHealthEvent(player, healing, EntityRegainHealthEvent.RegainReason.CUSTOM);
                Bukkit.getPluginManager().callEvent(event);
                if (event.isCancelled() || !Double.isFinite(event.getAmount()) || event.getAmount() <= 0)
                    return Result.DENIED;
                healing = Math.min(healing, event.getAmount());
            }
            if (!allowed(player, supply) || inventory.getHeldItemSlot() != slot ||
                    !expected.equals(inventory.getItem(slot)) || !before.equals(State.read(player, supply.cures())))
                return Result.CHANGED;
            // Medicine is deliberately nonstackable. The original potion
            // cell receives exactly one bottle; no inventory insertion/drop.
            ItemStack remainder = supply.drink() ? ItemStack.of(Material.GLASS_BOTTLE) :
                    expected.getAmount() == 1 ? null : expected.asQuantity(expected.getAmount()-1);
            boolean effectAttempted = false;
            try {
                inventory.setItem(slot, remainder == null ? null : remainder.clone());
                requireDebit(player, supply, inventory, slot, remainder);
                if (!before.equals(State.read(player, supply.cures())))
                    throw new IllegalStateException("Treatment state changed during debit");

                boolean benefit = false;
                if (healing > 0) {
                    effectAttempted = true;
                    double target = Math.min(before.max(), before.health() + healing);
                    player.setHealth(target);
                    double observed = player.getHealth();
                    if (!Double.isFinite(observed) || observed <= before.health() ||
                            Math.abs(observed - target) > 1e-4)
                        throw new IllegalStateException("Health credit not confirmed");
                    benefit = true;
                    requireDebit(player, supply, inventory, slot, remainder);
                }
                if (extinguish) {
                    effectAttempted = true;
                    player.setFireTicks(0);
                    if (player.getFireTicks() > 0)
                        throw new IllegalStateException("Extinguishing not confirmed");
                    benefit = true;
                    requireDebit(player, supply, inventory, slot, remainder);
                }
                // Bukkit's native potion-removal methods fire the effect
                // change hook. A veto is respected; do not forcibly clear it.
                if (before.poison() != null) {
                    if (!Objects.equals(before.poison(), player.getPotionEffect(PotionEffectType.POISON)))
                        throw new IllegalStateException("Poison state changed during treatment");
                    effectAttempted = true;
                    player.removePotionEffect(PotionEffectType.POISON);
                    benefit |= player.getPotionEffect(PotionEffectType.POISON) == null;
                    requireDebit(player, supply, inventory, slot, remainder);
                }
                if (before.wither() != null) {
                    if (!Objects.equals(before.wither(), player.getPotionEffect(PotionEffectType.WITHER)))
                        throw new IllegalStateException("Wither state changed during treatment");
                    effectAttempted = true;
                    player.removePotionEffect(PotionEffectType.WITHER);
                    benefit |= player.getPotionEffect(PotionEffectType.WITHER) == null;
                    requireDebit(player, supply, inventory, slot, remainder);
                }
                if (benefit) return Result.USED;
                // Both effect removals were denied and no credit was granted.
                // Only a verified unchanged player state permits a refund.
                if (before.equals(State.read(player, supply.cures()))) {
                    inventory.setItem(slot, expected.clone());
                    if (matches(inventory, slot, expected)) return Result.DENIED;
                }
                throw new IllegalStateException("Treatment benefit or refund uncertain");
            } catch (RuntimeException failure) {
                logger.warning("Slimeworks medical treatment failed: " + failure);
                try {
                    if (matches(inventory, slot, expected) &&
                            (!effectAttempted || before.equals(State.read(player, supply.cures()))))
                        return Result.FAILED;
                    if (inventory.getHeldItemSlot() == slot && matches(inventory, slot, remainder) &&
                            (!effectAttempted || before.equals(State.read(player, supply.cures())))) {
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
            ACTIVE.remove(id);
        }
    }

    private static void requireDebit(Player player, Supply supply, PlayerInventory inventory,
                                     int slot, ItemStack remainder) {
        if (!matches(inventory, slot, remainder) || inventory.getHeldItemSlot() != slot ||
                !allowed(player, supply))
            throw new IllegalStateException("Treatment debit/state not confirmed");
    }

    private Supply find(ItemStack item) {
        if (item == null || item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()) return null;
        for (Supply supply : supplies)
            if (supply.item().isSimilar(item) && (!supply.drink() || item.getAmount() == 1)) return supply;
        return null;
    }

    private static boolean medicineCarrier(ItemStack item) {
        return item != null && RebarItem.isRebarItem(item, MEDICINE);
    }
    private static boolean advancedCarrier(ItemStack item) {
        return item != null && (medicineCarrier(item) || RebarItem.isRebarItem(item, VITAMINS));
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
