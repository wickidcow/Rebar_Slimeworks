package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.StormStaffAuthorization;
import com.wickidcow.slimeworks.StormStaffCharge;
import com.wickidcow.slimeworks.StormStaffCharge.Status;
import com.wickidcow.slimeworks.StormStaffDamage;
import com.wickidcow.slimeworks.StormStaffImpact;
import com.wickidcow.slimeworks.StormStaffProtection;
import com.wickidcow.slimeworks.StormStaffTarget;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.List;

/** Runs on the loaded platform of the impact fixture, after late test registration. */
final class StormStaffDamageNativeChecks {
    private StormStaffDamageNativeChecks() {}

    static void run(JavaPlugin harness, SlimeworksItems items, Location eye) {
        var world = eye.getWorld();
        var center = StormStaffTarget.resolve(eye, eye.getDirection());
        check(center != null, "Expected loaded damage fixture target");
        var logger = harness.getLogger();
        var services = Bukkit.getServicesManager();
        var template = items.stormStaffTemplate();
        var charge = new StormStaffCharge(template, logger);
        var slots = new Slots(template);
        boolean[] permitted = {true}, researched = {true}, allowVictim = {true};
        int[] dispatches = {0}, victimChecks = {0}, feedback = {0};
        boolean[] failFeedback = {false};
        Runnable[] permissionHook = {() -> {}}, feedbackHook = {() -> {}};
        var player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                    case "getInventory" -> slots.player;
                    case "isOnline" -> true;
                    case "isDead", "isInsideVehicle" -> false;
                    case "getGameMode" -> GameMode.SURVIVAL;
                    case "getWorld" -> world;
                    case "getLocation" -> eye.clone().subtract(0, 1.62, 0);
                    case "getEyeLocation" -> eye.clone();
                    case "hasPermission" -> {
                        check(StormStaffAuthorization.PERMISSION.equals(args[0]), "Unexpected permission");
                        var hook = permissionHook[0];
                        permissionHook[0] = () -> {};
                        hook.run();
                        yield permitted[0];
                    }
                    case "spawnParticle" -> {
                        check(args.length == 7 && args[0] == Particle.ELECTRIC_SPARK &&
                                center.equals(args[1]) && Integer.valueOf(16).equals(args[2]) &&
                                Double.valueOf(0.25).equals(args[3]) && Double.valueOf(0.35).equals(args[4]) &&
                                Double.valueOf(0.25).equals(args[5]) && Double.valueOf(0.02).equals(args[6]),
                                "Unexpected or unbounded cosmetic burst");
                        feedback[0]++;
                        feedbackHook[0].run();
                        if (failFeedback[0]) throw new IllegalStateException("Injected cosmetic failure");
                        yield null;
                    }
                    default -> throw new AssertionError("Unexpected damage player method: " + method.getName());
                });
        Zombie victim = null;
        Cow source = null;
        Cow occluder = null;
        Zombie nearer = null;
        org.bukkit.block.Block obstruction = center.clone().add(0,5,0).getBlock();
        boolean obstructionPlaced = false;
        final class Probe implements Listener {
            Zombie subject;
            Cow attacker;
            int events;
            boolean cancel;
            @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
            public void observe(EntityDamageByEntityEvent event) {
                if (!event.getEntity().equals(subject)) return;
                check(event.getDamager().equals(attacker), "Wrong native fixture damage source");
                events++;
                if (cancel) event.setCancelled(true);
            }
        }
        Probe probe = new Probe();
        StormStaffProtection areaOnly = (p,a) -> true;
        StormStaffProtection approval = new StormStaffProtection() {
            @Override public boolean canStrike(Player p, StormStaffImpact a) {
                check(p == player && a.equals(StormStaffImpact.capture(center)), "Wrong impact approval");
                return true;
            }
            @Override public boolean canDamage(Player p, StormStaffImpact a, Monster target) {
                victimChecks[0]++;
                check(p == player && target == probe.subject, "Wrong victim approval");
                return allowVictim[0];
            }
        };
        try {
            check(services.getRegistrations(StormStaffProtection.class).isEmpty(), "Unexpected damage provider");
            victim = world.spawn(center, Zombie.class, z -> { z.setAI(false); z.setGravity(false); });
            source = world.spawn(center.clone().add(1,0,0), Cow.class, c -> { c.setAI(false); c.setGravity(false); });
            probe.subject = victim;
            probe.attacker = source;
            Bukkit.getPluginManager().registerEvents(probe, harness);
            Zombie actual = victim;
            Cow actualSource = source;
            check(StormStaffTarget.resolveVictim(player, center) == actual, "Direct aim missed hostile target");
            occluder = world.spawn(center.clone().add(0,4,0), Cow.class, c -> { c.setAI(false); c.setGravity(false); });
            check(StormStaffTarget.resolveVictim(player, center) == null, "Ray passed through passive mob");
            occluder.remove(); occluder = null;
            nearer = world.spawn(center.clone().add(0,4,0), Zombie.class, z -> { z.setAI(false); z.setGravity(false); });
            check(StormStaffTarget.resolveVictim(player, center) == null, "Ray skipped nearer out-of-impact hostile");
            nearer.remove(); nearer = null;
            check(obstruction.getType().isAir(), "Aim fixture would overwrite existing block");
            obstruction.setType(Material.STONE, false); obstructionPlaced = true;
            check(StormStaffTarget.resolveVictim(player, center) == null, "Stale block aim accepted through wall");
            obstruction.setType(Material.AIR, false); obstructionPlaced = false;
            check(StormStaffTarget.resolveVictim(player, center) == actual, "Aim did not recover after obstruction");
            // Synthetic player cannot be used as a native damage source; exercise
            // the exact same transaction with a real disposable entity as source.
            StormStaffDamage cast = new StormStaffDamage(charge, logger, p -> researched[0], (v,p) -> {
                check(p == player && v == actual, "Damage dispatched to unexpected target");
                dispatches[0]++;
                v.damage(StormStaffDamage.DAMAGE, actualSource);
            });
            var attempt = (java.util.function.Supplier<Status>) () -> cast.attempt(player, actual, center);
            double health = victim.getHealth();
            check(attempt.get() == Status.DENIED, "No provider admitted");
            services.register(StormStaffProtection.class, areaOnly, harness, ServicePriority.Normal);
            check(attempt.get() == Status.DENIED, "Area-only provider admitted damage");
            services.unregister(StormStaffProtection.class, areaOnly);
            services.register(StormStaffProtection.class, approval, harness, ServicePriority.Normal);
            allowVictim[0] = false;
            check(attempt.get() == Status.DENIED, "Victim denial admitted");
            allowVictim[0] = true;
            researched[0] = false;
            check(attempt.get() == Status.DENIED, "Research denial admitted");
            researched[0] = true;
            permitted[0] = false;
            check(attempt.get() == Status.DENIED, "Permission denial admitted");
            permitted[0] = true;
            check(cast.attempt(player, source, center) == Status.DENIED, "Passive target admitted");
            check(cast.attempt(player, victim, center.clone().add(4,0,0)) == Status.DENIED, "Distant candidate admitted");
            check(slots.writes == 0 && dispatches[0] == 0 && feedback[0] == 0 && victim.getHealth() == health,
                    "Denied preflight changed inventory or health");
            for (int uses : new int[]{8,1}) {
                var before = template.clone();
                before.editMeta(meta -> meta.getPersistentDataContainer().set(
                        new NamespacedKey("slimeworks","storm_staff_uses_remaining"), PersistentDataType.INTEGER, uses));
                slots.storage.setItem(4, before);
                slots.afterWrite = () -> services.unregister(StormStaffProtection.class, approval);
                check(attempt.get() == Status.CHANGED && before.equals(slots.current()) && dispatches[0] == 0,
                        "Provider withdrawal during debit not refunded");
                services.register(StormStaffProtection.class, approval, harness, ServicePriority.Normal);
                slots.afterWrite = () -> researched[0] = false;
                check(attempt.get() == Status.CHANGED && before.equals(slots.current()) && dispatches[0] == 0,
                        "Research withdrawal during debit not refunded");
                researched[0] = true;
                slots.afterWrite = () -> allowVictim[0] = false;
                check(attempt.get() == Status.CHANGED && before.equals(slots.current()) && dispatches[0] == 0,
                        "Victim policy withdrawal during debit not refunded");
                allowVictim[0] = true;
            }
            // A provider or another callback can introduce an intervening mob during debit.
            var blocker = world.spawn(center.clone().add(3,4,0), Cow.class, c -> { c.setAI(false); c.setGravity(false); });
            occluder = blocker;
            for (int uses : new int[]{8,1}) {
                var before = template.clone();
                before.editMeta(meta -> meta.getPersistentDataContainer().set(
                        new NamespacedKey("slimeworks","storm_staff_uses_remaining"), PersistentDataType.INTEGER, uses));
                slots.storage.setItem(4, before);
                slots.afterWrite = () -> check(blocker.teleport(center.clone().add(0,4,0)), "Blocker teleport failed");
                check(attempt.get() == Status.CHANGED && before.equals(slots.current()) && dispatches[0] == 0,
                        "Occlusion introduced during debit did not refund");
                check(blocker.teleport(center.clone().add(3,4,0)), "Blocker reset failed");
            }
            blocker.remove(); occluder = null;
            slots.storage.setItem(4, template.clone());
            int writesBefore = slots.writes;
            // Aim entry claims the same guard before invoking permission hooks.
            permissionHook[0] = () -> {
                check(cast.attemptAimed(player) == Status.DENIED && attempt.get() == Status.DENIED,
                        "Permission callback reentered cast");
                slots.storage.setItem(4, ItemStack.of(Material.DIAMOND));
            };
            check(cast.attemptAimed(player) == Status.CHANGED &&
                    ItemStack.of(Material.DIAMOND).equals(slots.current()) &&
                    slots.writes == writesBefore && dispatches[0] == 0 && feedback[0] == 0,
                    "Aim permission callback changed the held item but cast continued");
            slots.storage.setItem(4, template.clone());
            permissionHook[0] = () -> check(cast.attemptAimed(player) == Status.DENIED &&
                    attempt.get() == Status.DENIED, "Nested initial authorization admitted");
            feedbackHook[0] = () -> check(cast.attemptAimed(player) == Status.DENIED &&
                    attempt.get() == Status.DENIED, "Cosmetic callback reentered cast");
            slots.afterWrite = () -> {
                check(attempt.get() == Status.DENIED, "Recursive cast admitted");
            };
            check(cast.attemptAimed(player) == Status.SPENT && charge.remaining(slots.current()) == 7 &&
                    dispatches[0] == 1 && probe.events == 1 && feedback[0] == 1 && victim.getHealth() < health,
                    "Approved debit did not dispatch exactly one native damage");
            check(source.isValid() && source.getFireTicks() <= 0 && victim.getFireTicks() <= 0,
                    "Direct damage fixture ignited a subject");
            // Cancellation is handled by native damage pipeline. A dispatched
            // effect is never refunded automatically, even if health is unchanged.
            victim.setNoDamageTicks(0);
            health = victim.getHealth();
            probe.cancel = true;
            check(attempt.get() == Status.SPENT && charge.remaining(slots.current()) == 6 &&
                    dispatches[0] == 2 && probe.events == 2 && feedback[0] == 2 && victim.getHealth() == health,
                    "Native cancellation was bypassed or refunded after dispatch");
            probe.cancel = false;
            var fault = new StormStaffDamage(charge, logger, p -> true, (v,p) -> {
                throw new IllegalStateException("Uncertain post-dispatch fixture");
            });
            check(fault.attempt(player, victim, center) == Status.RECONCILIATION_REQUIRED &&
                    charge.remaining(slots.current()) == 5 && feedback[0] == 2,
                    "Uncertain effect manufactured a refund or displayed successful dispatch");
            // Presentation failure on the final charge cannot restore the staff.
            var last = template.clone();
            last.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","storm_staff_uses_remaining"), PersistentDataType.INTEGER, 1));
            slots.storage.setItem(4, last);
            failFeedback[0] = true;
            victim.setNoDamageTicks(0);
            probe.cancel = true;
            check(cast.attemptAimed(player) == Status.SPENT && slots.current() == null &&
                    dispatches[0] == 3 && probe.events == 3 && feedback[0] == 3,
                    "Cosmetic failure refunded or changed a completed final charge");
            check(cast.attemptAimed(player) == Status.INVALID && feedback[0] == 3,
                    "Final-charge replay produced cosmetic feedback");
            check(victimChecks[0] > 0, "Effect-specific provider never invoked");
            logger.info("SLIMEWORKS_NATIVE_STORM_FEEDBACK_PASS (bounded player-only particle dispatch, denied/uncertain silence, recursive aim and final-charge cosmetic failure conservation)");
            logger.info("SLIMEWORKS_NATIVE_STORM_AIM_PASS (direct hostile ray, passive/nearer occlusion, stale block and mid-debit occlusion refund)");
            logger.info("SLIMEWORKS_NATIVE_STORM_DAMAGE_PASS (single target, distinct area/victim approval, pre-effect refund, native damage and cancellation, uncertain effect conservation)");
        } finally {
            HandlerList.unregisterAll(probe);
            for (var provider : List.of(areaOnly,approval))
                services.unregister(StormStaffProtection.class,provider);
            if (obstructionPlaced) obstruction.setType(Material.AIR, false);
            if (occluder != null) occluder.remove();
            if (nearer != null) nearer.remove();
            if (victim != null) victim.remove();
            if (source != null) source.remove();
            slots.storage.clear();
        }
    }

    private static final class Slots {
        final Inventory storage = Bukkit.createInventory(null, 36);
        final PlayerInventory player;
        int writes;
        Runnable afterWrite = () -> {};
        Slots(ItemStack staff) {
            storage.setItem(4, staff.clone());
            player = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                        case "getHeldItemSlot" -> 4;
                        case "getItemInMainHand" -> storage.getItem(4);
                        case "getItem" -> storage.getItem((int) args[0]);
                        case "setItem" -> {
                            check((int) args[0] == 4, "Unexpected slot write");
                            storage.setItem(4, (ItemStack) args[1]);
                            writes++;
                            var hook = afterWrite;
                            afterWrite = () -> {};
                            hook.run();
                            yield null;
                        }
                        default -> throw new AssertionError("Unexpected inventory method: " + method.getName());
                    });
        }
        ItemStack current() { return storage.getItem(4); }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
