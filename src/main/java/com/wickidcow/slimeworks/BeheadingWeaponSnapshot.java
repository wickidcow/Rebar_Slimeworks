package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;

/**
 * Unregistered weapon-observation prerequisite. Not an event listener, a loot
 * grant, or proof of the item used by the native attack engine. The future
 * caller must supply an authoritative registered template, not the held item.
 */
public final class BeheadingWeaponSnapshot {
    public static final NamespacedKey ID = new NamespacedKey("slimeworks", "sword_of_beheading");
    private BeheadingWeaponSnapshot() {}

    public static Observation capture(EntityDamageByEntityEvent hit, ItemStack canonical) {
        if (!Bukkit.isPrimaryThread() || hit == null ||
                !(hit.getDamager() instanceof Player player) || !eligible(hit, player)) return null;
        // The caller is not an identity authority. A matching pair of altered
        // stacks must not turn a counterfeit or future schema into a valid hit.
        var schema = RebarRegistry.ITEMS.get(ID);
        if (schema == null || canonical == null) return null;
        var registered = schema.getOriginalTemplate();
        if (!registered.equals(canonical) || !RebarItem.isRebarItem(registered, ID) ||
                !(registered.getItemMeta() instanceof Damageable pristine) ||
                pristine.getDamage() != 0) return null;
        var normalized = zeroWear(registered);
        if (normalized == null) return null;
        var inventory = player.getInventory();
        int slot = inventory.getHeldItemSlot();
        if (slot < 0 || slot > 8) return null;
        var held = inventory.getItemInMainHand();
        if (!authentic(held, normalized)) return null;
        var observation = new Observation(hit, player, inventory, slot, held.clone(),
                Bukkit.getCurrentTick(), hit.getFinalDamage());
        return observation.isCurrentAtObservation() ? observation : null;
    }

    private static boolean eligible(EntityDamageByEntityEvent hit, Player player) {
        var source = hit.getDamageSource();
        return !hit.isCancelled() && hit.getDamager() == player &&
                hit.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK &&
                hit.getEntity() instanceof LivingEntity victim && victim != player &&
                !victim.isDead() && player.isOnline() && !player.isDead() &&
                (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE) &&
                victim.getWorld() == player.getWorld() &&
                source.getDirectEntity() == player && source.getCausingEntity() == player &&
                DamageType.PLAYER_ATTACK.equals(source.getDamageType()) &&
                Double.isFinite(hit.getFinalDamage()) && hit.getFinalDamage() > 0;
    }

    private static boolean authentic(ItemStack held, ItemStack normalized) {
        return held != null && RebarItem.isRebarItem(held, ID) &&
                normalized.equals(zeroWear(held));
    }

    private static ItemStack zeroWear(ItemStack stack) {
        if (stack == null || stack.getType() != Material.IRON_SWORD ||
                stack.getAmount() != 1 || stack.getMaxStackSize() != 1 ||
                !(stack.getItemMeta() instanceof Damageable meta)) return null;
        int wear = meta.getDamage();
        if (wear < 0 || wear >= stack.getType().getMaxDurability()) return null;
        var copy = stack.clone();
        meta.setDamage(0);
        copy.setItemMeta(meta);
        return copy;
    }

    public static final class Observation {
        private final EntityDamageByEntityEvent hit;
        private final Player player;
        private final PlayerInventory inventory;
        private final int slot, tick;
        private final ItemStack before;
        private final double damage;

        private Observation(EntityDamageByEntityEvent hit, Player player, PlayerInventory inventory,
                            int slot, ItemStack before, int tick, double damage) {
            this.hit = hit; this.player = player; this.inventory = inventory; this.slot = slot;
            this.before = before; this.tick = tick; this.damage = damage;
        }

        // Do not inspect the held item at death: vanilla may have worn or
        // broken it. Recheck the exact admitted event and damage instead.
        private boolean matchesDeath(EntityDeathEvent death) {
            return Bukkit.isPrimaryThread() &&
                    Double.compare(hit.getFinalDamage(), damage) == 0 &&
                    BeheadingDrops.matchesObservedHit(death, hit, tick);
        }

        BeheadingDrops.Plan captureAuthorizedDrops(EntityDeathEvent death) {
            if (!matchesDeath(death)) return null;
            return BeheadingDrops.captureBound(death, player, () -> matchesDeath(death));
        }

        /**
         * Only valid during the observation window before native wear/death.
         * Never treat this as a death-time held-item check: the real engine can
         * damage or break the sword during the attack. No item is restored.
         */
        public boolean isCurrentAtObservation() {
            return Bukkit.isPrimaryThread() && Bukkit.getCurrentTick() == tick &&
                    eligible(hit, player) && Double.compare(hit.getFinalDamage(), damage) == 0 &&
                    player.getInventory() == inventory && inventory.getHeldItemSlot() == slot &&
                    before.equals(inventory.getItemInMainHand());
        }
    }
}
