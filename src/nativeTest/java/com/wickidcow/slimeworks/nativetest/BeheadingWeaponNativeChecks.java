package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.BeheadingWeaponSnapshot;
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
            hand[0] = template.clone();
            var wear = (Damageable) hand[0].getItemMeta();
            wear.setDamage(Material.IRON_SWORD.getMaxDurability()-1);
            hand[0].setItemMeta(wear);
            var lastUse = hand[0].clone();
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
            logger.info("SLIMEWORKS_NATIVE_BEHEADING_WEAPON_SNAPSHOT_PASS (synthetic player, exact template, spoof, slot swap and final-wear observation)");
        } finally {mob.remove();}
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
