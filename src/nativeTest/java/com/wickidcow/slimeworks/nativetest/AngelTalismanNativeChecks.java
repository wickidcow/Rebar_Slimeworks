package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AngelTalismanListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class AngelTalismanNativeChecks {
    private AngelTalismanNativeChecks() {}

    @SuppressWarnings("removal") // Synthetic native event fixture only; production receives server events.
    private static EntityDamageEvent fall(Player p, double damage) {
        return new EntityDamageEvent(p, EntityDamageEvent.DamageCause.FALL,
                DamageSource.builder(DamageType.FALL).build(), damage);
    }

    @SuppressWarnings("removal")
    static void run(SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission(AngelTalismanListener.PERMISSION);
        check(permission != null && permission.getDefault().getValue(false), "Angel permission missing");
        check(Arrays.stream(HandlerList.getRegisteredListeners(addon).toArray(new org.bukkit.plugin.RegisteredListener[0]))
                .filter(reg -> reg.getListener() instanceof AngelTalismanListener).count() == 1,
                "Expected one installed Angel Talisman listener");
        var f = new Fixture();
        int[] rollValue = {0}, rolls = {0};
        boolean[] angelResearch = {true}, enderResearch = {true};
        Runnable[] onResearch = {() -> {}}, onRoll = {() -> {}};
        var listener = new AngelTalismanListener(items, (player,id) -> {
            onResearch[0].run();
            return id.equals(AngelTalismanListener.ANGEL) ? angelResearch[0] : enderResearch[0];
        }, () -> { rolls[0]++; onRoll[0].run(); return rollValue[0]; });
        var other = new AngelTalismanListener(items, (player,id) -> true,
                () -> { throw new AssertionError("Recursive talisman roll"); });
        var angel = items.angelTalisman();
        var ender = items.enderAngelTalisman();
        var fake = ItemStack.of(Material.EMERALD);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:angel_talisman"));
        var future = angel.clone();
        future.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks","item_schema_version"), PersistentDataType.INTEGER, 2));
        try {
            for (ItemStack invalid : List.of(ItemStack.of(Material.EMERALD), items.commonTalisman(), fake, future)) {
                f.storage.setItem(0,invalid);
                var denied = fall(f.player,6);
                listener.onDamage(denied);
                check(!denied.isCancelled() && rolls[0] == 0, "Foreign/malformed talisman worked");
            }
            f.storage.clear();
            f.ender.setItem(0,angel);
            var denied = fall(f.player,6);
            listener.onDamage(denied);
            check(!denied.isCancelled() && rolls[0] == 0, "Tier I worked inside Ender Chest");
            f.ender.clear();
            f.storage.setItem(0,angel.asQuantity(4));
            f.storage.setItem(1,ender.asQuantity(3));
            f.ender.setItem(2,ender);
            var before = f.storage.getContents();
            var enderBefore = f.ender.getContents();
            int successes = 0;
            for (int n=0; n<100; n++) {
                rollValue[0] = n;
                var event = fall(f.player,6);
                listener.onDamage(event);
                if (event.isCancelled()) successes++;
            }
            check(successes == 75 && rolls[0] == 100 &&
                    Arrays.equals(before,f.storage.getContents()) && Arrays.equals(enderBefore,f.ender.getContents()),
                    "Incorrect probability, stacked effects or inventory mutation");
            rollValue[0] = 0;
            int last = rolls[0];
            f.permission = false;
            f.inventoryReads=0; f.enderReads=0;
            for(int n=0;n<256;n++) {
                var deniedFall=fall(f.player,6);
                listener.onDamage(deniedFall);
                check(!deniedFall.isCancelled(),"Denied Angel Talisman cancelled fall damage");
            }
            check(f.inventoryReads==0 && f.enderReads==0 && rolls[0]==last,
                    "Denied Angel Talisman scanned storage/Ender Chest or rolled");
            f.permission = true;
            f.online = false;
            listener.onDamage(fall(f.player,6));
            f.online = true;
            f.dead = true;
            listener.onDamage(fall(f.player,6));
            f.dead = false;
            f.mode = GameMode.CREATIVE;
            listener.onDamage(fall(f.player,6));
            f.mode = GameMode.SPECTATOR;
            listener.onDamage(fall(f.player,6));
            f.mode = GameMode.SURVIVAL;
            listener.onDamage(fall(f.player,0));
            var cancelled = fall(f.player,6);
            cancelled.setCancelled(true);
            listener.onDamage(cancelled);
            var fire = new EntityDamageEvent(f.player, EntityDamageEvent.DamageCause.FIRE,
                    DamageSource.builder(DamageType.IN_FIRE).build(), 6);
            listener.onDamage(fire);
            check(!fire.isCancelled() && rolls[0] == last, "Ineligible damage rolled or changed");
            angelResearch[0] = false;
            enderResearch[0] = false;
            denied = fall(f.player,6);
            listener.onDamage(denied);
            check(!denied.isCancelled() && rolls[0] == last, "Unresearched talisman rolled");
            enderResearch[0] = true;
            f.storage.clear();
            var tier2 = fall(f.player,6);
            listener.onDamage(tier2);
            check(tier2.isCancelled() && rolls[0] == ++last, "Ender Talisman failed from Ender Chest");
            f.ender.clear();
            f.storage.setItem(0,ender);
            tier2 = fall(f.player,6);
            listener.onDamage(tier2);
            check(tier2.isCancelled() && rolls[0] == ++last, "Ender Talisman failed while carried");
            f.storage.clear();
            angelResearch[0] = true;
            f.offhand = angel.clone();
            var offhand = fall(f.player,6);
            listener.onDamage(offhand);
            check(offhand.isCancelled() && rolls[0] == ++last, "Offhand Angel Talisman failed");
            f.offhand = ItemStack.of(Material.AIR);
            f.storage.setItem(0,angel);
            f.mode = GameMode.ADVENTURE;
            var nested = fall(f.player,6);
            onResearch[0] = () -> {
                other.onDamage(nested);
                f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            };
            var stale = fall(f.player,6);
            listener.onDamage(stale);
            check(!nested.isCancelled() && !stale.isCancelled() && rolls[0] == last &&
                    ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)), "Stale/reentrant authorization worked");
            onResearch[0] = () -> {};
            f.storage.setItem(0,angel);
            onRoll[0] = () -> f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            stale = fall(f.player,6);
            listener.onDamage(stale);
            check(!stale.isCancelled() && rolls[0] == ++last, "Stale roll cancelled damage");
            onRoll[0] = () -> {};
            f.storage.setItem(0,angel);
            var unchangedStorage = f.storage.getContents();
            var unchangedEnder = f.ender.getContents();

            onRoll[0] = () -> f.permission = false;
            var revokedPermission = fall(f.player,6);
            listener.onDamage(revokedPermission);
            check(!revokedPermission.isCancelled() && rolls[0] == ++last,
                    "Permission withdrawn during roll still prevented fall damage");
            f.permission = true;
            onRoll[0] = () -> angelResearch[0] = false;
            var revokedResearch = fall(f.player,6);
            listener.onDamage(revokedResearch);
            check(!revokedResearch.isCancelled() && rolls[0] == ++last,
                    "Research withdrawn during roll still prevented fall damage");
            angelResearch[0] = true;
            onRoll[0] = () -> {};
            onResearch[0] = () -> { throw new IllegalStateException("synthetic research failure"); };
            var brokenResearch = fall(f.player,6);
            listener.onDamage(brokenResearch);
            check(!brokenResearch.isCancelled() && rolls[0] == last,
                    "Research failure granted protection or rolled");
            onResearch[0] = () -> {};
            onRoll[0] = () -> { throw new IllegalStateException("synthetic roll failure"); };
            var brokenRoll = fall(f.player,6);
            listener.onDamage(brokenRoll);
            check(!brokenRoll.isCancelled() && rolls[0] == ++last,
                    "Roll failure granted protection or retried");
            onRoll[0] = () -> onResearch[0] = () -> {
                throw new IllegalStateException("synthetic final research failure");
            };
            var brokenRecheck = fall(f.player,6);
            listener.onDamage(brokenRecheck);
            check(!brokenRecheck.isCancelled() && rolls[0] == ++last,
                    "Final research failure granted protection or retried");
            onResearch[0] = () -> {};
            onRoll[0] = () -> {};
            check(Arrays.equals(unchangedStorage,f.storage.getContents()) &&
                    Arrays.equals(unchangedEnder,f.ender.getContents()) && f.offhand.getType().isAir(),
                    "Failed authorization changed inventory");
            var recovery = fall(f.player,6);
            listener.onDamage(recovery);
            check(recovery.isCancelled() && rolls[0] == ++last, "Guard did not release");
        } finally {
            f.storage.clear();
            f.ender.clear();
        }
        logger.info("SLIMEWORKS_NATIVE_ANGEL_TALISMAN_PASS (75/100 exact rolls, tier possession, no stacking or consumption, guarded authorization, revocation and fault recovery)");
    }

    private static final class Fixture {
        final Inventory storage = Bukkit.createInventory(null,36);
        final Inventory ender = Bukkit.createInventory(null,27);
        ItemStack offhand = ItemStack.of(Material.AIR);
        int inventoryReads,enderReads;
        boolean permission = true, online = true, dead;
        GameMode mode = GameMode.SURVIVAL;
        final Player player;
        Fixture() {
            var inv = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch(method.getName()) {
                        case "getStorageContents" -> storage.getContents();
                        case "getItem" -> storage.getItem((int) args[0]);
                        case "getItemInOffHand" -> offhand.clone();
                        default -> throw new AssertionError("Unexpected inventory access: " + method.getName());
                    });
            player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                    new Class<?>[]{Player.class}, (self, method, args) -> switch(method.getName()) {
                        case "getInventory" -> {inventoryReads++;yield inv;}
                        case "getEnderChest" -> {enderReads++;yield ender;}
                        case "hasPermission" -> permission;
                        case "isOnline" -> online;
                        case "isDead" -> dead;
                        case "getGameMode" -> mode;
                        default -> throw new AssertionError("Unexpected player access: " + method.getName());
                    });
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
