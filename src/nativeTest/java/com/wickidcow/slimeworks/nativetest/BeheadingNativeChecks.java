package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.BeheadingDrops;
import org.bukkit.*;
import org.bukkit.damage.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.logging.Logger;

/** Native death proposals in a disposable world, not connected-player kills. */
final class BeheadingNativeChecks {
    private BeheadingNativeChecks() {}

    static void run(World world, Logger logger) {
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
                check(plan != null, "Missing stale proposal");
                stale.getDrops().getFirst().setAmount(3);
                check(!plan.attempt(0) && stale.getDrops().size() == 1 &&
                        stale.getDrops().getFirst().getAmount() == 3, "Stale drop overwritten");
                var changedXp = event(mob, melee);
                plan = BeheadingDrops.capture(changedXp, player);
                changedXp.setDroppedExp(9);
                check(!plan.attempt(0) && changedXp.getDrops().isEmpty(), "Stale XP admitted");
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
        logger.info("SLIMEWORKS_NATIVE_BEHEADING_PREFLIGHT_PASS (four real mob types, 400 rolls, existing skull, replay and stale drop/XP conservation)");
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
