package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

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

    public static Plan capture(EntityDeathEvent event, Player attacker) {
        if (!Bukkit.isPrimaryThread() || active || event == null || attacker == null) return null;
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
        return new Plan(event, attacker, rule, drops, List.copyOf(snapshot), event.getDroppedExp());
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
        private Plan(EntityDeathEvent event, Player attacker, Rule rule, List<ItemStack> drops,
                     List<ItemStack> before, int xp) {
            this.event = event; this.attacker = attacker; this.rule = rule;
            this.drops = drops; this.before = before; this.xp = xp;
        }

        public boolean isCurrent() {
            return Bukkit.isPrimaryThread() && !ATTEMPTED.containsKey(event) &&
                    eligible(event, attacker) && event.getDrops() == drops &&
                    drops.size() == before.size() && before.equals(drops) && event.getDroppedExp() == xp;
        }

        /**
         * One attempt per retained event, including misses and uncertain writes.
         * Only append a plain native head to the existing death event. Do not
         * retry an exception or spawn a fallback item. Caller handles failures.
         */
        public boolean attempt(int roll) {
            if (!Bukkit.isPrimaryThread() || active) return false;
            active = true;
            try {
                if (ATTEMPTED.size() >= MAX_ATTEMPTS || !isCurrent()) return false;
                ATTEMPTED.put(event, Boolean.TRUE);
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
