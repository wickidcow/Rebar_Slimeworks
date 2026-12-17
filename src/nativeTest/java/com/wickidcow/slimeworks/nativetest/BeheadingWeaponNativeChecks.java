package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.BeheadingWeaponSnapshot;
import com.wickidcow.slimeworks.BeheadingAuthorization;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.*;
import org.bukkit.damage.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import java.lang.reflect.Proxy;
import java.util.logging.Logger;

/** Test-only late template, synthetic player; no production registration. */
final class BeheadingWeaponNativeChecks {
    private BeheadingWeaponNativeChecks() {}

    @SuppressWarnings("removal")
    static void run(World world, Logger logger) {
        var id = BeheadingWeaponSnapshot.ID;
        var schema = new NamespacedKey("slimeworks", "item_schema_version");
        check(!RebarRegistry.ITEMS.getKeys().contains(id), "Unfinished Sword of Beheading registered");
        var template = ItemStackBuilder.rebar(Material.IRON_SWORD, id)
                .set(DataComponentTypes.ITEM_MODEL, Key.key(id.toString()))
                .editPdc(pdc -> pdc.set(schema, PersistentDataType.INTEGER, 1)).build();
        // Disposable first boot only, after production registry/guide checks.
        RebarItem.register(RebarItem.class, template.clone());
        var hand = new ItemStack[]{template.clone()};
        int[] slot = {4};
        boolean[] permitted = {true};
        Runnable[] permissionCallback = {() -> {}};
        int[] permissionCalls = {0};
        var inventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                    case "getHeldItemSlot" -> slot[0];
                    case "getItemInMainHand" -> hand[0].clone();
                    default -> throw new AssertionError("Unexpected inventory access: " + method.getName());
                });
        var player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                    case "getInventory" -> inventory;
                    case "getWorld" -> world;
                    case "isOnline" -> true;
                    case "isDead" -> false;
                    case "getGameMode" -> GameMode.SURVIVAL;
                    case "hasPermission" -> {
                        check(BeheadingAuthorization.PERMISSION.equals(args[0]), "Unexpected permission key");
                        permissionCalls[0]++;
                        permissionCallback[0].run();
                        yield permitted[0];
                    }
                    default -> throw new AssertionError("Unexpected player access: " + method.getName());
                });
        var source = (DamageSource) Proxy.newProxyInstance(DamageSource.class.getClassLoader(),
                new Class<?>[]{DamageSource.class}, (self, method, args) -> switch (method.getName()) {
                    case "getDirectEntity", "getCausingEntity" -> player;
                    case "getDamageType" -> DamageType.PLAYER_ATTACK;
                    default -> throw new AssertionError("Unexpected damage source access: " + method.getName());
                });
        var mob = world.spawn(world.getBlockAt(92, world.getMinHeight()+86, 92).getLocation()
                .add(.5, 1, .5), Creeper.class, m -> {m.setAI(false);m.setGravity(false);});
        try {
            var hit = new EntityDamageByEntityEvent(player, mob,
                    EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, 5);
            var snapshot = BeheadingWeaponSnapshot.capture(hit, template);
            check(snapshot != null && snapshot.isCurrentAtObservation(), "Authentic hit snapshot rejected");
            slot[0] = 5;
            check(!snapshot.isCurrentAtObservation(), "Selected-slot swap admitted");
            slot[0] = 4;
            hand[0] = ItemStack.of(Material.IRON_SWORD);
            check(!snapshot.isCurrentAtObservation() && BeheadingWeaponSnapshot.capture(hit, template) == null,
                    "Vanilla sword admitted");
            hand[0].setData(DataComponentTypes.ITEM_MODEL, Key.key(id.toString()));
            check(BeheadingWeaponSnapshot.capture(hit, template) == null, "Model-only sword admitted");
            hand[0] = template.clone();
            hand[0].editMeta(meta -> meta.getPersistentDataContainer().set(schema, PersistentDataType.INTEGER, 2));
            check(BeheadingWeaponSnapshot.capture(hit, template) == null, "Future schema admitted");
            check(BeheadingWeaponSnapshot.capture(hit, hand[0]) == null,
                    "Caller-supplied future-schema canonical admitted");
            hand[0] = template.clone();
            hand[0].editMeta(meta -> meta.displayName(
                    net.kyori.adventure.text.Component.text("Counterfeit canonical")));
            check(BeheadingWeaponSnapshot.capture(hit, hand[0].clone()) == null,
                    "Caller-supplied renamed canonical admitted");
            hand[0] = template.clone();
            var wear = (Damageable) hand[0].getItemMeta();
            wear.setDamage(Material.IRON_SWORD.getMaxDurability()-1);
            hand[0].setItemMeta(wear);
            var lastUse = hand[0].clone();
            check(BeheadingWeaponSnapshot.capture(hit, lastUse) == null,
                    "Worn sword accepted as the pristine registered canonical");
            check(BeheadingWeaponSnapshot.capture(hit, null) == null,
                    "Missing canonical accepted");
            var worn = BeheadingWeaponSnapshot.capture(hit, template);
            check(worn != null && worn.isCurrentAtObservation() && lastUse.equals(hand[0]),
                    "Last-use snapshot rejected or mutated");
            hand[0] = ItemStack.of(Material.AIR);
            check(!worn.isCurrentAtObservation(), "Broken/missing sword treated as current");
            hand[0] = template.clone();
            hit.setCancelled(true);
            check(!snapshot.isCurrentAtObservation() && BeheadingWeaponSnapshot.capture(hit, template) == null,
                    "Cancelled hit admitted");
            check(template.equals(hand[0]), "Observation mutated held item");

            // Unregistered authorization exercises the same native snapshot;
            // no loot path or test-only permission is installed.
            java.util.function.Supplier<EntityDamageByEntityEvent> fresh = () ->
                    new EntityDamageByEntityEvent(player, mob, EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, 5);
            int[] researchCalls = {0};
            var allow = new BeheadingAuthorization((p, key) -> {
                check(p == player && id.equals(key), "Wrong research identity");
                researchCalls[0]++;
                return true;
            }, logger);
            var deny = new BeheadingAuthorization((p, key) -> false, logger);
            hand[0] = ItemStack.of(Material.IRON_SWORD);
            int beforePermission = permissionCalls[0];
            check(allow.authorize(fresh.get(), template) == null &&
                    permissionCalls[0] == beforePermission && researchCalls[0] == 0,
                    "Counterfeit reached permission/research");
            hand[0] = template.clone();
            hand[0].editMeta(meta -> meta.getPersistentDataContainer().set(schema, PersistentDataType.INTEGER, 2));
            check(allow.authorize(fresh.get(), hand[0].clone()) == null &&
                    permissionCalls[0] == beforePermission && researchCalls[0] == 0,
                    "Untrusted canonical reached external authorization");
            hand[0] = template.clone();
            var permissionDenied = fresh.get();
            permitted[0] = false;
            check(allow.authorize(permissionDenied, template) == null && researchCalls[0] == 0,
                    "Denied permission reached research");
            permitted[0] = true;
            check(allow.authorize(permissionDenied, template) == null, "Permission denial replayed");
            var researchDenied = fresh.get();
            check(deny.authorize(researchDenied, template) == null &&
                    allow.authorize(researchDenied, template) == null, "Research denial replayed");
            var throwing = fresh.get();
            var failed = new BeheadingAuthorization((p, key) -> {
                throw new IllegalStateException("fixture");
            }, logger);
            check(failed.authorize(throwing, template) == null &&
                    allow.authorize(throwing, template) == null, "Research exception replayed");
            var stale = fresh.get();
            var swap = new BeheadingAuthorization((p, key) -> {
                slot[0] = 5;
                return true;
            }, logger);
            check(swap.authorize(stale, template) == null, "Research slot swap admitted");
            slot[0] = 4;
            check(allow.authorize(stale, template) == null, "Stale research replayed");
            var cancelled = fresh.get();
            var cancel = new BeheadingAuthorization((p, key) -> {
                cancelled.setCancelled(true);
                return true;
            }, logger);
            check(cancel.authorize(cancelled, template) == null, "Cancelled research hit admitted");
            var permissionSwap = fresh.get();
            permissionCallback[0] = () -> hand[0] = ItemStack.of(Material.IRON_SWORD);
            check(allow.authorize(permissionSwap, template) == null && researchCalls[0] == 0,
                    "Permission callback substituted weapon");
            permissionCallback[0] = () -> {};
            hand[0] = template.clone();
            check(allow.authorize(permissionSwap, template) == null, "Stale permission replayed");
            var recursive = fresh.get();
            var nested = fresh.get();
            permissionCallback[0] = () -> check(allow.authorize(nested, template) == null,
                    "Recursive permission callback admitted nested event");
            var approved = allow.authorize(recursive, template);
            permissionCallback[0] = () -> {};
            check(approved != null && approved.isCurrentAtObservation() &&
                    allow.authorize(recursive, template) == null && researchCalls[0] == 1,
                    "Valid authorization or exact-event replay guard failed");
            check(allow.authorize(nested, template) != null && researchCalls[0] == 2 &&
                    template.equals(hand[0]) && slot[0] == 4,
                    "Fresh authorization failed or mutated inventory");
            // Deliberately synthetic last-damage evidence on a real mob's
            // interface. This tests composition, not engine weapon provenance.
            var last = new EntityDamageByEntityEvent[1];
            var observedMob = (Creeper) Proxy.newProxyInstance(Creeper.class.getClassLoader(),
                    new Class<?>[]{Creeper.class}, (self, method, args) -> {
                        if (method.getName().equals("getLastDamageCause")) return last[0];
                        return method.invoke(mob, args);
                    });
            java.util.function.Supplier<EntityDamageByEntityEvent> observedHit = () ->
                    new EntityDamageByEntityEvent(player, observedMob,
                            EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, 5);
            java.util.function.Supplier<EntityDeathEvent> death = () ->
                    new EntityDeathEvent(observedMob, source,
                            new java.util.ArrayList<>(java.util.List.of(ItemStack.of(Material.BONE, 2))), 7);
            var admittedHit = observedHit.get();
            var admission = allow.authorize(admittedHit, template);
            check(admission != null, "Missing composed approval");
            last[0] = admittedHit;
            var associatedDeath = death.get();
            // Death must not inspect a replacement held item, or restore the sword.
            hand[0] = ItemStack.of(Material.AIR);
            var drops = admission.captureDrops(associatedDeath);
            check(drops != null && admission.captureDrops(associatedDeath) == null &&
                    drops.attempt(0) && !drops.attempt(0) &&
                    associatedDeath.getDrops().equals(java.util.List.of(
                            ItemStack.of(Material.BONE, 2), ItemStack.of(Material.CREEPER_HEAD))) &&
                    associatedDeath.getDroppedExp() == 7 && hand[0].getType().isAir(),
                    "Composed authorized proposal did not conserve loot/XP or replayed");
            hand[0] = template.clone();
            var wrongHit = observedHit.get();
            var wrongAdmission = allow.authorize(wrongHit, template);
            check(wrongAdmission != null && wrongAdmission.captureDrops(death.get()) == null,
                    "Earlier exact-tick hit was accepted for a different death");
            last[0] = wrongHit;
            check(wrongAdmission.captureDrops(death.get()) == null,
                    "Rejected association was retried");
            var staleHit = observedHit.get();
            var staleAdmission = allow.authorize(staleHit, template);
            last[0] = staleHit;
            var staleDeath = death.get();
            var staleDrops = staleAdmission.captureDrops(staleDeath);
            check(staleDrops != null, "Missing stale test proposal");
            last[0] = observedHit.get();
            check(!staleDrops.attempt(0) && staleDeath.getDrops().size() == 1 &&
                    staleDeath.getDroppedExp() == 7, "Stale fatal association delivered loot");
            last[0] = staleHit;
            check(!staleDrops.isCurrent() && !staleDrops.attempt(0) &&
                    staleDeath.getDrops().size() == 1 && staleDeath.getDroppedExp() == 7,
                    "Restored fatal association replayed");
            var cancelledHit = observedHit.get();
            var cancelledAdmission = allow.authorize(cancelledHit, template);
            last[0] = cancelledHit;
            cancelledHit.setCancelled(true);
            check(cancelledAdmission.captureDrops(death.get()) == null,
                    "Cancelled admitted hit delivered a proposal");
            check(template.equals(hand[0]), "Composed proposal changed held inventory");
            logger.info("SLIMEWORKS_NATIVE_BEHEADING_BOUND_PROPOSAL_PASS (synthetic player/last-hit evidence, one-use approval, stale association and inventory/XP conservation)");
            logger.info("SLIMEWORKS_NATIVE_BEHEADING_AUTHORIZATION_PASS (synthetic player, exact identity, permission/research refusal, callback reentry, stale observation and recovery)");
            logger.info("SLIMEWORKS_NATIVE_BEHEADING_WEAPON_SNAPSHOT_PASS (synthetic player, exact template, spoof, slot swap and final-wear observation)");
        } finally {mob.remove();}
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
