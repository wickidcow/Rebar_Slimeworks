package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.FirefighterTalismanListener;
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
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.logging.Logger;

final class FirefighterTalismanNativeChecks {
    private FirefighterTalismanNativeChecks() {}

    @SuppressWarnings("removal")
    private static EntityDamageEvent burn(Player p, double damage) {
        return new EntityDamageEvent(p, EntityDamageEvent.DamageCause.FIRE_TICK,
                DamageSource.builder(DamageType.ON_FIRE).build(),damage);
    }

    @SuppressWarnings("removal")
    static void run(SlimeworksItems items, JavaPlugin addon, Logger logger) {
        check(HandlerList.getRegisteredListeners(addon).stream()
                .filter(reg -> reg.getListener() instanceof FirefighterTalismanListener).count()==1,
                "Expected installed Firefighter listener");
        var permission = Bukkit.getPluginManager().getPermission(FirefighterTalismanListener.PERMISSION);
        check(permission != null && permission.getDefault().getValue(false),"Firefighter permission missing");
        var f = new Fixture();
        boolean[] researched = {true};
        Runnable[] onResearch = {() -> {}};
        var listener = new FirefighterTalismanListener(items,logger,(p,id) -> {
            onResearch[0].run();
            return researched[0];
        });
        var other = new FirefighterTalismanListener(items,logger,(p,id) -> true);
        var fire = items.fireTalisman();
        var ender = items.enderFireTalisman();
        var fake = ItemStack.of(Material.EMERALD);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:fire_talisman"));
        var future = fire.clone();
        future.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks","item_schema_version"), PersistentDataType.INTEGER,2));
        try {
            for (var invalid : List.of(ItemStack.of(Material.EMERALD), items.angelTalisman(), fake, future)) {
                f.storage.setItem(0,invalid);
                var event = burn(f.player,2);
                listener.onDamage(event);
                check(!event.isCancelled() && invalid.equals(f.storage.getItem(0)) && f.effectCalls==0,
                        "Counterfeit or unrelated Talisman activated");
            }
            f.storage.clear();
            f.ender.setItem(0,fire);
            listener.onDamage(burn(f.player,2));
            check(f.effectCalls==0 && fire.equals(f.ender.getItem(0)), "Tier I activated from Ender Chest");
            f.ender.clear();
            f.storage.setItem(0,fire.asQuantity(2));
            f.storage.setItem(1,ender.asQuantity(2));
            f.ender.setItem(2,ender);
            f.storage.setItem(3,ItemStack.of(Material.DIAMOND,7));
            var burn = burn(f.player,2);
            listener.onDamage(burn);
            listener.onDamage(burn(f.player,2));
            check(burn.isCancelled() && f.effectCalls==1 && fire.equals(f.storage.getItem(0)) &&
                    ender.asQuantity(2).equals(f.storage.getItem(1)) && ender.equals(f.ender.getItem(2)) &&
                    ItemStack.of(Material.DIAMOND,7).equals(f.storage.getItem(3)) &&
                    f.effect != null && f.effect.getDuration()==3600 && f.effect.getAmplifier()==0,
                    "Stack debit, tier priority, effect or repeat protection failed");
            f.reset(fire);
            f.permission=false;
            listener.onDamage(burn(f.player,2));
            f.permission=true;
            researched[0]=false;
            listener.onDamage(burn(f.player,2));
            researched[0]=true;
            f.mode=GameMode.CREATIVE;
            listener.onDamage(burn(f.player,2));
            f.mode=GameMode.SPECTATOR;
            listener.onDamage(burn(f.player,2));
            f.mode=GameMode.SURVIVAL;
            f.online=false;
            listener.onDamage(burn(f.player,2));
            f.online=true;
            f.dead=true;
            listener.onDamage(burn(f.player,2));
            f.dead=false;
            f.fireTicks=0;
            listener.onDamage(burn(f.player,2));
            f.fireTicks=60;
            listener.onDamage(burn(f.player,0));
            var cancelled=burn(f.player,2);
            cancelled.setCancelled(true);
            listener.onDamage(cancelled);
            listener.onDamage(new EntityDamageEvent(f.player,EntityDamageEvent.DamageCause.FIRE,
                    DamageSource.builder(DamageType.IN_FIRE).build(),2));
            check(f.effectCalls==0 && f.writes==0 && fire.equals(f.storage.getItem(0)),
                    "Ineligible event spent a talisman");
            f.reset(null);
            f.ender.setItem(2,ender);
            burn=burn(f.player,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && f.ender.getItem(2)==null && f.effectCalls==1,"Ender final item not consumed");
            f.reset(null);
            f.offhand=fire.clone();
            burn=burn(f.player,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && empty(f.offhand) && f.effectCalls==1,"Offhand final item not consumed");
            f.reset(ender);
            f.mode=GameMode.ADVENTURE;
            burn=burn(f.player,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && f.storage.getItem(0)==null,"Carried Ender Talisman failed");
            f.mode=GameMode.SURVIVAL;

            for (int count : new int[]{2,1}) {
                var before=fire.asQuantity(count);
                f.reset(before);
                f.rejectEffect=true;
                burn=burn(f.player,2);
                listener.onDamage(burn);
                check(!burn.isCancelled() && before.equals(f.storage.getItem(0)) &&
                        f.effect==null && f.effectCalls==1,"Explicit no-effect refusal failed refund");
                f.reset(before);
                f.afterWrite=() -> researched[0]=false;
                burn=burn(f.player,2);
                listener.onDamage(burn);
                check(!burn.isCancelled() && before.equals(f.storage.getItem(0)) && f.effectCalls==0,
                        "Research withdrawal spent a talisman");
                researched[0]=true;
                f.reset(before);
                f.afterWrite=() -> { throw new IllegalStateException("Injected post-debit failure"); };
                burn=burn(f.player,2);
                listener.onDamage(burn);
                check(!burn.isCancelled() && before.equals(f.storage.getItem(0)) && f.effectCalls==0,
                        "Attributable debit failure did not refund");
            }
            f.reset(fire);
            f.rejectEffect=true;
            f.onEffect=() -> f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            listener.onDamage(burn(f.player,2));
            check(ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),
                    "Refund overwrote foreign slot");
            f.reset(fire);
            f.onEffect=() -> { throw new IllegalStateException("Uncertain potion dispatch"); };
            burn=burn(f.player,2);
            listener.onDamage(burn);
            check(!burn.isCancelled() && f.storage.getItem(0)==null && f.effectCalls==1,
                    "Uncertain dispatched effect was refunded");
            f.reset(fire);
            var nested=burn(f.player,2);
            onResearch[0]=() -> {
                other.onDamage(nested);
                f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            };
            burn=burn(f.player,2);
            listener.onDamage(burn);
            check(!nested.isCancelled() && !burn.isCancelled() && f.effectCalls==0 &&
                    ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),
                    "Recursive/stale possession activated");
            onResearch[0]=() -> {};
            f.reset(fire);
            f.onEffect=() -> other.onDamage(nested);
            burn=burn(f.player,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && !nested.isCancelled() && f.effectCalls==1 &&
                    f.storage.getItem(0)==null,"Final debit or effect callback guard failed");
        } finally {
            f.storage.clear(); f.ender.clear();
        }
        logger.info("SLIMEWORKS_NATIVE_FIREFIGHTER_TALISMAN_PASS (tier and stack debit, native effect proposal, cancellation/refund and foreign-slot conservation)");
    }

    private static boolean empty(ItemStack item) { return item==null || item.getType().isAir(); }

    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,36), ender=Bukkit.createInventory(null,27);
        ItemStack offhand;
        PotionEffect effect;
        int effectCalls,writes,fireTicks=60;
        boolean permission=true, online=true, dead, rejectEffect;
        GameMode mode=GameMode.SURVIVAL;
        Runnable afterWrite=() -> {}, onEffect=() -> {};
        final Player player;
        Fixture() {
            var inv=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->switch(method.getName()) {
                case "getStorageContents" -> storage.getContents();
                case "getItem" -> storage.getItem((int)args[0]);
                case "getItemInOffHand" -> offhand;
                case "setItem" -> { storage.setItem((int)args[0],(ItemStack)args[1]); written(); yield null; }
                case "setItemInOffHand" -> { offhand=(ItemStack)args[0]; written(); yield null; }
                default -> throw new AssertionError("Unexpected inventory method: "+method.getName());
            });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),
                    new Class<?>[]{Player.class},(self,method,args)->switch(method.getName()) {
                case "getInventory" -> inv;
                case "getEnderChest" -> ender;
                case "hasPermission" -> permission;
                case "isOnline" -> online;
                case "isDead" -> dead;
                case "getGameMode" -> mode;
                case "getFireTicks" -> fireTicks;
                case "getPotionEffect" -> {
                    check(args[0].equals(PotionEffectType.FIRE_RESISTANCE),"Unexpected potion query");
                    yield effect;
                }
                case "addPotionEffect" -> {
                    effectCalls++;
                    var proposed=(PotionEffect)args[0];
                    check(proposed.getType().equals(PotionEffectType.FIRE_RESISTANCE) &&
                            proposed.getDuration()==FirefighterTalismanListener.DURATION &&
                            proposed.getAmplifier()==0, "Wrong native potion");
                    onEffect.run();
                    if (!rejectEffect) effect=proposed;
                    yield !rejectEffect;
                }
                default -> throw new AssertionError("Unexpected player method: "+method.getName());
            });
        }
        void written() {
            writes++;
            var hook=afterWrite;
            afterWrite=() -> {};
            hook.run();
        }
        void reset(ItemStack item) {
            storage.clear(); ender.clear(); offhand=null;
            storage.setItem(0,item==null?null:item.clone());
            effect=null; effectCalls=0; writes=0;
            rejectEffect=false; afterWrite=() -> {}; onEffect=() -> {};
        }
    }

    private static void check(boolean ok,String reason) { if (!ok) throw new AssertionError(reason); }
}
