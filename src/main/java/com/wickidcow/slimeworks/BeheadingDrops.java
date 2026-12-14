package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/**
 * Experimental death-drop proposal only. No weapon registration, authorization,
 * event listener, direct spawn or independent delivery path. The future caller
 * must establish authentic weapon identity at the fatal hit, not just at death.
 */
public final class BeheadingDrops {
    private BeheadingDrops() {}
    private record Rule(Material head, int chance) {}
    private static final Map<EntityType, Rule> RULES = Map.of(
            EntityType.CREEPER, new Rule(Material.CREEPER_HEAD, 40),
            EntityType.SKELETON, new Rule(Material.SKELETON_SKULL, 40),
            EntityType.ZOMBIE, new Rule(Material.ZOMBIE_HEAD, 40),
            EntityType.WITHER_SKELETON, new Rule(Material.WITHER_SKELETON_SKULL, 25));
    private static final int MAX_DROPS = 8, MAX_ATTEMPTS = 4096;
    // Primary-thread only. Never evict a still-live event to make room.
    private static final WeakHashMap<EntityDeathEvent, Boolean> ATTEMPTED = new WeakHashMap<>();
    private static boolean active;

    /**
     * Association prerequisite, not proof of weapon identity or authorization.
     * The caller must retain the observed hit and its tick from damage dispatch;
     * reading only the victim's last damage at death is insufficient.
     * No state is retained by this method. The generic direct attacker check
     * permits a real-entity pipeline fixture; gameplay must additionally require
     * a Player and an authentic captured weapon before calling capture().
     */
    public static boolean matchesObservedHit(EntityDeathEvent death,
                                             EntityDamageByEntityEvent hit, int observedTick) {
        if (!Bukkit.isPrimaryThread() || death == null || hit == null ||
                death.isCancelled() || hit.isCancelled() ||
                observedTick != Bukkit.getCurrentTick() ||
                hit.getEntity() != death.getEntity() ||
                death.getEntity().getLastDamageCause() != hit) return false;
        double finalDamage = hit.getFinalDamage();
        if (!Double.isFinite(finalDamage) || finalDamage <= 0) return false;
        var attacker = hit.getDamager();
        var hitSource = hit.getDamageSource();
        var deathSource = death.getDamageSource();
        return attacker.getWorld() == death.getEntity().getWorld() &&
                hitSource.getDirectEntity() == attacker &&
                hitSource.getCausingEntity() == attacker &&
                deathSource.getDirectEntity() == attacker &&
                deathSource.getCausingEntity() == attacker &&
                hitSource.getDamageType().equals(deathSource.getDamageType());
    }

    /** Low-level probability fixture only; gameplay must use an admitted hit. */
    public static Plan capture(EntityDeathEvent event, Player attacker) {
        return captureBound(event, attacker, () -> true);
    }

    static Plan captureBound(EntityDeathEvent event, Player attacker, BooleanSupplier association) {
        if (!Bukkit.isPrimaryThread() || active || event == null || attacker == null ||
                !association.getAsBoolean()) return null;
        var rule = RULES.get(event.getEntityType());
        if (rule == null || ATTEMPTED.containsKey(event) || ATTEMPTED.size() >= MAX_ATTEMPTS ||
                !eligible(event, attacker)) return null;
        var drops = event.getDrops();
        if (drops.size() >= MAX_DROPS) return null;
        var snapshot = new ArrayList<ItemStack>(drops.size());
        for (var item : drops) {
            // Do not grant a second head if vanilla or another plugin already proposed one.
            if (item == null || item.getType().isAir() || item.getType() == rule.head() ||
                    item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()) return null;
            snapshot.add(item.clone());
        }
        return new Plan(event, attacker, rule, drops, List.copyOf(snapshot), event.getDroppedExp(), association);
    }

    private static boolean eligible(EntityDeathEvent event, Player attacker) {
        var mob = event.getEntity();
        var source = event.getDamageSource();
        return !event.isCancelled() && attacker.isOnline() && !attacker.isDead() &&
                (attacker.getGameMode() == GameMode.SURVIVAL || attacker.getGameMode() == GameMode.ADVENTURE) &&
                mob.getWorld() == attacker.getWorld() && source.getCausingEntity() == attacker &&
                source.getDirectEntity() == attacker && DamageType.PLAYER_ATTACK.equals(source.getDamageType()) &&
                mob.getPersistentDataContainer().getKeys().isEmpty() && mob.customName() == null;
    }

    public static final class Plan {
        private final EntityDeathEvent event;
        private final Player attacker;
        private final Rule rule;
        private final List<ItemStack> drops, before;
        private final int xp;
        private final BooleanSupplier association;
        private boolean spent;
        private Plan(EntityDeathEvent event, Player attacker, Rule rule, List<ItemStack> drops,
                     List<ItemStack> before, int xp, BooleanSupplier association) {
            this.event = event; this.attacker = attacker; this.rule = rule;
            this.drops = drops; this.before = before; this.xp = xp; this.association = association;
        }

        public boolean isCurrent() {
            return Bukkit.isPrimaryThread() && !spent && !ATTEMPTED.containsKey(event) &&
                    matchesState();
        }

        private boolean matchesState() {
            return association.getAsBoolean() && eligible(event, attacker) && event.getDrops() == drops &&
                    drops.size() == before.size() && before.equals(drops) && event.getDroppedExp() == xp;
        }

        /**
         * One attempt per retained event, including stale state, misses and uncertain writes.
         * Only append a plain native head to the existing death event. Do not
         * retry an exception or spawn a fallback item. Caller handles failures.
         */
        public boolean attempt(int roll) {
            if (!Bukkit.isPrimaryThread() || active || spent) return false;
            spent = true;
            active = true;
            try {
                if (ATTEMPTED.size() >= MAX_ATTEMPTS || ATTEMPTED.containsKey(event)) return false;
                // A previously captured proposal is terminal even if a later
                // callback changed its state and then restored it. Claim before
                // revalidation so another plan cannot retry the same death.
                ATTEMPTED.put(event, Boolean.TRUE);
                if (!matchesState()) return false;
                if (roll < 0 || roll >= rule.chance()) return false;
                var head = ItemStack.of(rule.head());
                drops.add(head);
                return drops.size() == before.size() + 1 &&
                        before.equals(drops.subList(0, before.size())) &&
                        head.equals(drops.getLast()) && event.getDroppedExp() == xp;
            } finally {
                active = false;
            }
        }
    }
}
