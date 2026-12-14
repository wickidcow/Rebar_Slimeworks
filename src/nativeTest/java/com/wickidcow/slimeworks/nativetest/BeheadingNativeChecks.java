package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.BeheadingDrops;
import org.bukkit.*;
import org.bukkit.damage.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.logging.Logger;

/** Native death proposals in a disposable world, not connected-player kills. */
final class BeheadingNativeChecks {
    private BeheadingNativeChecks() {}

    static void run(World world, JavaPlugin fixturePlugin, Logger logger) {
        var player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                    case "isOnline" -> true;
                    case "isDead" -> false;
                    case "getWorld" -> world;
                    case "getGameMode" -> GameMode.SURVIVAL;
                    default -> throw new AssertionError("Unexpected player access: " + method.getName());
                });
        var melee = damage(player, player, DamageType.PLAYER_ATTACK);
        var origin = world.getBlockAt(92, world.getMinHeight()+86, 92).getLocation().add(.5, 1, .5);
        var cases = List.of(new Case(Creeper.class, Material.CREEPER_HEAD, 40),
                new Case(Skeleton.class, Material.SKELETON_SKULL, 40),
                new Case(Zombie.class, Material.ZOMBIE_HEAD, 40),
                new Case(WitherSkeleton.class, Material.WITHER_SKELETON_SKULL, 25));
        var retained = new ArrayList<EntityDeathEvent>();
        for (var c : cases) {
            var mob = world.spawn(origin, c.mob(), m -> {m.setAI(false); m.setGravity(false);});
            try {
                int awarded = 0;
                for (int roll = 0; roll < 100; roll++) {
                    var event = event(mob, melee, ItemStack.of(Material.BONE, 2));
                    retained.add(event);
                    var plan = BeheadingDrops.capture(event, player);
                    var duplicate = BeheadingDrops.capture(event, player);
                    check(plan != null && duplicate != null, "Missing death proposal " + c.mob());
                    boolean result = plan.attempt(roll);
                    if (result) awarded++;
                    check(result == (roll < c.chance()) &&
                            event.getDrops().size() == (result ? 2 : 1) &&
                            ItemStack.of(Material.BONE, 2).equals(event.getDrops().getFirst()) &&
                            (!result || ItemStack.of(c.head()).equals(event.getDrops().getLast())) &&
                            event.getDroppedExp() == 7 && !event.isCancelled(), "Head/drop/XP conservation");
                    check(!plan.attempt(0) && !duplicate.attempt(0) &&
                            BeheadingDrops.capture(event, player) == null, "Retained event replay");
                }
                check(awarded == c.chance(), "Incorrect head probability");
                var existing = event(mob, melee, ItemStack.of(c.head()));
                check(BeheadingDrops.capture(existing, player) == null, "Existing skull duplicated");
                var cancelled = event(mob, melee);
                cancelled.setCancelled(true);
                check(BeheadingDrops.capture(cancelled, player) == null, "Cancelled death admitted");
                check(BeheadingDrops.capture(event(mob, damage(player, mob, DamageType.ARROW)), player) == null,
                        "Indirect kill admitted");
                var stale = event(mob, melee, ItemStack.of(Material.BONE, 2));
                var plan = BeheadingDrops.capture(stale, player);
                var staleDuplicate = BeheadingDrops.capture(stale, player);
                check(plan != null && staleDuplicate != null, "Missing stale proposal");
                stale.getDrops().getFirst().setAmount(3);
                check(!plan.attempt(0) && stale.getDrops().size() == 1 &&
                        stale.getDrops().getFirst().getAmount() == 3, "Stale drop overwritten");
                stale.getDrops().getFirst().setAmount(2);
                check(!plan.isCurrent() && !plan.attempt(0) && !staleDuplicate.attempt(0) &&
                        BeheadingDrops.capture(stale, player) == null &&
                        stale.getDrops().equals(List.of(ItemStack.of(Material.BONE, 2))) &&
                        stale.getDroppedExp() == 7, "Restored stale drop replayed");
                var changedXp = event(mob, melee);
                plan = BeheadingDrops.capture(changedXp, player);
                changedXp.setDroppedExp(9);
                check(!plan.attempt(0) && changedXp.getDrops().isEmpty(), "Stale XP admitted");
                changedXp.setDroppedExp(7);
                check(!plan.attempt(0) && BeheadingDrops.capture(changedXp, player) == null &&
                        changedXp.getDrops().isEmpty(), "Restored XP replayed");
                var lateVeto = event(mob, melee);
                var vetoPlan = BeheadingDrops.capture(lateVeto, player);
                check(vetoPlan != null, "Missing late-veto proposal");
                lateVeto.setCancelled(true);
                check(!vetoPlan.attempt(0), "Late veto admitted");
                lateVeto.setCancelled(false);
                check(!vetoPlan.attempt(0) && BeheadingDrops.capture(lateVeto, player) == null &&
                        lateVeto.getDrops().isEmpty() && lateVeto.getDroppedExp() == 7,
                        "Restored cancellation replayed");
                var full = event(mob, melee);
                for (int i=0;i<8;i++) full.getDrops().add(ItemStack.of(Material.BONE));
                check(BeheadingDrops.capture(full, player) == null, "Unbounded drop list");
                var empty = event(mob, melee);
                plan = BeheadingDrops.capture(empty, player);
                check(plan != null && plan.attempt(0) && empty.getDrops().equals(List.of(ItemStack.of(c.head()))),
                        "Empty native loot proposal failed");
                var invalid = event(mob, melee);
                plan = BeheadingDrops.capture(invalid, player);
                check(plan != null && !plan.attempt(-1) && !plan.attempt(0), "Invalid roll replay");
                mob.getPersistentDataContainer().set(new NamespacedKey("slimeworks", "test_managed"),
                        PersistentDataType.BYTE, (byte) 1);
                check(BeheadingDrops.capture(event(mob, melee), player) == null, "Managed mob admitted");
            } finally {mob.remove();}
        }
        var pig = world.spawn(origin, Pig.class, p -> {p.setAI(false);p.setGravity(false);});
        try {
            check(BeheadingDrops.capture(event(pig, melee), player) == null, "Unsupported mob admitted");
        } finally {pig.remove();}
        java.lang.ref.Reference.reachabilityFence(retained);
        nativeDamageOrdering(world, origin, fixturePlugin, logger);
        logger.info("SLIMEWORKS_NATIVE_BEHEADING_PREFLIGHT_PASS (four real mob types, 400 rolls, existing skull, replay and stale drop/XP conservation)");
    }
    /**
     * Exercise the actual Paper damage/death pipeline (real entities, no manual
     * last-damage setter). A mob attacker is deliberate: this verifies event
     * association, not held-player weapon provenance or live PvP.
     */
    private static void nativeDamageOrdering(World world, Location origin,
                                             JavaPlugin plugin, Logger logger) {
        var attacker = world.spawn(origin, Zombie.class, m -> {m.setAI(false); m.setGravity(false);});
        var victim = world.spawn(origin, Creeper.class, m -> {m.setAI(false); m.setGravity(false);});
        var listener = new Listener() {
            boolean cancel = true;
            int damageEvents, deathEvents;
            EntityDamageByEntityEvent observed;
            EntityDamageByEntityEvent cancelledHit;
            EntityDamageByEntityEvent earlierHit;
            boolean lastHitMatches, sourceMatches, sameTick, associationGuard;
            int hitTick;

            @EventHandler(priority = EventPriority.HIGHEST)
            public void veto(EntityDamageByEntityEvent hit) {
                if (hit.getEntity() == victim && hit.getDamager() == attacker && cancel) {
                    hit.setCancelled(true);
                }
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void observe(EntityDamageByEntityEvent hit) {
                if (hit.getEntity() != victim || hit.getDamager() != attacker) return;
                damageEvents++;
                if (hit.isCancelled()) {
                    cancelledHit = hit;
                    return;
                }
                observed = hit;
                hitTick = Bukkit.getCurrentTick();
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void death(EntityDeathEvent death) {
                if (death.getEntity() != victim) return;
                deathEvents++;
                var source = death.getDamageSource();
                lastHitMatches = observed != null && victim.getLastDamageCause() == observed &&
                        observed != cancelledHit && !observed.isCancelled() &&
                        observed.getFinalDamage() > 0;
                sourceMatches = source.getCausingEntity() == attacker &&
                        source.getDirectEntity() == attacker &&
                        observed != null &&
                        source.getDamageType().equals(observed.getDamageSource().getDamageType());
                sameTick = observed != null && Bukkit.getCurrentTick() == hitTick;
                // Earlier nonlethal damage by the same attacker in the same tick
                // must not be mistaken for the fatal hit, even with matching source.
                associationGuard = earlierHit != null && earlierHit != observed &&
                        BeheadingDrops.matchesObservedHit(death, observed, hitTick) &&
                        !BeheadingDrops.matchesObservedHit(death, earlierHit, hitTick) &&
                        !BeheadingDrops.matchesObservedHit(death, cancelledHit, hitTick) &&
                        !BeheadingDrops.matchesObservedHit(death, observed, hitTick - 1) &&
                        !BeheadingDrops.matchesObservedHit(death, null, hitTick);
            }
        };
        try {
            Bukkit.getPluginManager().registerEvents(listener, plugin);
            double initial = victim.getHealth();
            victim.damage(100.0, attacker);
            check(listener.damageEvents == 1 && listener.cancelledHit != null &&
                    listener.observed == null && listener.deathEvents == 0 &&
                    victim.getHealth() == initial && !victim.isDead(),
                    "Cancelled real native attack damaged or killed victim");
            listener.cancel = false;
            // Explicitly clear vanilla invulnerability before the next fixture hit.
            victim.setNoDamageTicks(0);
            victim.damage(2.0, attacker);
            check(listener.damageEvents == 2 && listener.deathEvents == 0 &&
                    listener.observed != null && victim.getHealth() < initial && !victim.isDead(),
                    "Real native nonlethal hit did not damage the victim");
            listener.earlierHit = listener.observed;
            int earlierTick = listener.hitTick;
            victim.setNoDamageTicks(0);
            victim.damage(100.0, attacker);
            check(listener.damageEvents == 3 && listener.deathEvents == 1,
                    "Real Paper lethal damage did not dispatch exactly one death");
            check(listener.lastHitMatches && listener.sourceMatches && listener.sameTick &&
                    earlierTick == listener.hitTick && listener.associationGuard,
                    "Native fatal damage/death association unavailable; do not activate Beheading");
            logger.info("SLIMEWORKS_NATIVE_BEHEADING_DAMAGE_ORDER_PASS (real mob damage, cancellation, exact last damage event, direct source, stale hit/tick rejection and same-tick death)");
        } finally {
            HandlerList.unregisterAll(listener);
            victim.remove();
            attacker.remove();
        }
    }

    private record Case(Class<? extends Mob> mob, Material head, int chance) {}
    private static DamageSource damage(Entity causing, Entity direct, DamageType type) {
        return (DamageSource) Proxy.newProxyInstance(DamageSource.class.getClassLoader(),
                new Class<?>[]{DamageSource.class}, (self, method, args) -> switch (method.getName()) {
                    case "getCausingEntity" -> causing;
                    case "getDirectEntity" -> direct;
                    case "getDamageType" -> type;
                    default -> throw new AssertionError("Unexpected damage source access: " + method.getName());
                });
    }
    private static EntityDeathEvent event(LivingEntity mob, DamageSource source, ItemStack... drops) {
        return new EntityDeathEvent(mob, source, new ArrayList<>(List.of(drops)), 7);
    }
    private static void check(boolean ok, String message) {if (!ok) throw new AssertionError(message);}
}
