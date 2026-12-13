package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnvironmentalTalismanListener;
import com.wickidcow.slimeworks.EnvironmentalTalismanListener.Family;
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

final class EnvironmentalTalismanNativeChecks {
    private EnvironmentalTalismanNativeChecks() {}

    @SuppressWarnings("removal")
    private static EntityDamageEvent damage(Player p,Family family,double damage) {
        var type=switch(family) {
            case FIRE -> DamageType.ON_FIRE;
            case WATER -> DamageType.DROWN;
            case LAVA -> DamageType.LAVA;
        };
        return new EntityDamageEvent(p,family.cause(),DamageSource.builder(type).build(),damage);
    }

    @SuppressWarnings("removal")
    static void run(SlimeworksItems items, JavaPlugin addon, Logger logger) {
        check(HandlerList.getRegisteredListeners(addon).stream()
                .filter(reg -> reg.getListener() instanceof EnvironmentalTalismanListener).count()==1,
                "Expected one installed shared environmental listener");
        for (Family family:Family.values()) runFamily(items,logger,family);
        checkShared(items,logger);
    }

    @SuppressWarnings("removal")
    private static void runFamily(SlimeworksItems items,Logger logger,Family family) {
        var permission = Bukkit.getPluginManager().getPermission(family.permission());
        check(permission != null && permission.getDefault().getValue(false),"Environmental permission missing");
        var f = new Fixture(family);
        boolean[] researched = {true};
        Runnable[] onResearch = {() -> {}};
        var listener = new EnvironmentalTalismanListener(items,logger,(p,id) -> {
            onResearch[0].run();
            return researched[0];
        });
        var other = new EnvironmentalTalismanListener(items,logger,(p,id) -> true);
        var fire=switch(family) {
            case FIRE -> items.fireTalisman();
            case WATER -> items.waterTalisman();
            case LAVA -> items.lavaTalisman();
        };
        var ender=switch(family) {
            case FIRE -> items.enderFireTalisman();
            case WATER -> items.enderWaterTalisman();
            case LAVA -> items.enderLavaTalisman();
        };
        var fake = ItemStack.of(Material.EMERALD);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key(family.ordinaryId().toString()));
        var future = fire.clone();
        future.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks","item_schema_version"), PersistentDataType.INTEGER,2));
        try {
            for (var invalid : List.of(ItemStack.of(Material.EMERALD), items.angelTalisman(), fake, future)) {
                f.storage.setItem(0,invalid);
                var event = damage(f.player,family,2);
                listener.onDamage(event);
                check(!event.isCancelled() && invalid.equals(f.storage.getItem(0)) && f.effectCalls==0,
                        "Counterfeit or unrelated Talisman activated");
            }
            f.storage.clear();
            f.ender.setItem(0,fire);
            listener.onDamage(damage(f.player,family,2));
            check(f.effectCalls==0 && fire.equals(f.ender.getItem(0)), "Tier I activated from Ender Chest");
            f.ender.clear();
            f.storage.setItem(0,fire.asQuantity(2));
            f.storage.setItem(1,ender.asQuantity(2));
            f.ender.setItem(2,ender);
            f.storage.setItem(3,ItemStack.of(Material.DIAMOND,7));
            var burn = damage(f.player,family,2);
            listener.onDamage(burn);
            listener.onDamage(damage(f.player,family,2));
            check(burn.isCancelled() && f.effectCalls==1 && fire.equals(f.storage.getItem(0)) &&
                    ender.asQuantity(2).equals(f.storage.getItem(1)) && ender.equals(f.ender.getItem(2)) &&
                    ItemStack.of(Material.DIAMOND,7).equals(f.storage.getItem(3)) &&
                    f.effect != null && f.effect.getDuration()==3600 && f.effect.getAmplifier()==0,
                    "Stack debit, tier priority, effect or repeat protection failed");
            f.reset(fire);
            f.permission=false;
            listener.onDamage(damage(f.player,family,2));
            f.permission=true;
            researched[0]=false;
            listener.onDamage(damage(f.player,family,2));
            researched[0]=true;
            f.mode=GameMode.CREATIVE;
            listener.onDamage(damage(f.player,family,2));
            f.mode=GameMode.SPECTATOR;
            listener.onDamage(damage(f.player,family,2));
            f.mode=GameMode.SURVIVAL;
            f.online=false;
            listener.onDamage(damage(f.player,family,2));
            f.online=true;
            f.dead=true;
            listener.onDamage(damage(f.player,family,2));
            f.dead=false;
            if (family==Family.FIRE) {
                f.fireTicks=0;
                listener.onDamage(damage(f.player,family,2));
                f.fireTicks=60;
            }
            listener.onDamage(damage(f.player,family,0));
            var cancelled=damage(f.player,family,2);
            cancelled.setCancelled(true);
            listener.onDamage(cancelled);
            listener.onDamage(new EntityDamageEvent(f.player,EntityDamageEvent.DamageCause.FIRE,
                    DamageSource.builder(DamageType.IN_FIRE).build(),2));
            check(f.effectCalls==0 && f.writes==0 && fire.equals(f.storage.getItem(0)),
                    "Ineligible event spent a talisman");
            f.reset(null);
            f.ender.setItem(2,ender);
            burn=damage(f.player,family,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && f.ender.getItem(2)==null && f.effectCalls==1,"Ender final item not consumed");
            f.reset(null);
            f.offhand=fire.clone();
            burn=damage(f.player,family,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && empty(f.offhand) && f.effectCalls==1,"Offhand final item not consumed");
            f.reset(ender);
            f.mode=GameMode.ADVENTURE;
            burn=damage(f.player,family,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && f.storage.getItem(0)==null,"Carried Ender Talisman failed");
            f.mode=GameMode.SURVIVAL;

            for (int count : new int[]{2,1}) {
                var before=fire.asQuantity(count);
                f.reset(before);
                f.rejectEffect=true;
                burn=damage(f.player,family,2);
                listener.onDamage(burn);
                check(!burn.isCancelled() && before.equals(f.storage.getItem(0)) &&
                        f.effect==null && f.effectCalls==1,"Explicit no-effect refusal failed refund");
                f.reset(before);
                f.afterWrite=() -> researched[0]=false;
                burn=damage(f.player,family,2);
                listener.onDamage(burn);
                check(!burn.isCancelled() && before.equals(f.storage.getItem(0)) && f.effectCalls==0,
                        "Research withdrawal spent a talisman");
                researched[0]=true;
                f.reset(before);
                f.afterWrite=() -> { throw new IllegalStateException("Injected post-debit failure"); };
                burn=damage(f.player,family,2);
                listener.onDamage(burn);
                check(!burn.isCancelled() && before.equals(f.storage.getItem(0)) && f.effectCalls==0,
                        "Attributable debit failure did not refund");
            }
            f.reset(fire);
            f.rejectEffect=true;
            f.onEffect=() -> f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            listener.onDamage(damage(f.player,family,2));
            check(ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),
                    "Refund overwrote foreign slot");
            f.reset(fire);
            f.onEffect=() -> { throw new IllegalStateException("Uncertain potion dispatch"); };
            burn=damage(f.player,family,2);
            listener.onDamage(burn);
            check(!burn.isCancelled() && f.storage.getItem(0)==null && f.effectCalls==1,
                    "Uncertain dispatched effect was refunded");
            f.reset(fire);
            var nested=damage(f.player,family,2);
            onResearch[0]=() -> {
                other.onDamage(nested);
                f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            };
            burn=damage(f.player,family,2);
            listener.onDamage(burn);
            check(!nested.isCancelled() && !burn.isCancelled() && f.effectCalls==0 &&
                    ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),
                    "Recursive/stale possession activated");
            onResearch[0]=() -> {};
            f.reset(fire);
            f.onEffect=() -> other.onDamage(nested);
            burn=damage(f.player,family,2);
            listener.onDamage(burn);
            check(burn.isCancelled() && !nested.isCancelled() && f.effectCalls==1 &&
                    f.storage.getItem(0)==null,"Final debit or effect callback guard failed");
        } finally {
            f.storage.clear(); f.ender.clear();
        }
        String marker=switch(family) {
            case FIRE -> "FIREFIGHTER";
            case WATER -> "WATER_BREATHER";
            case LAVA -> "LAVA_WALKER";
        };
        logger.info("SLIMEWORKS_NATIVE_"+marker+"_TALISMAN_PASS (tier and stack debit, native effect proposal, cancellation/refund and foreign-slot conservation)");
    }

    private static void checkShared(SlimeworksItems items,Logger logger) {
        var listener=new EnvironmentalTalismanListener(items,logger,(p,id)->true);
        var other=new EnvironmentalTalismanListener(items,logger,(p,id)->true);
        var f=new Fixture(Family.LAVA);
        var fire=items.fireTalisman();
        var lava=items.lavaTalisman();
        var water=items.waterTalisman();
        try {
            f.reset(lava);
            f.storage.setItem(1,fire);
            var burn=damage(f.player,Family.FIRE,2);
            f.onEffect=()->other.onDamage(burn);
            var contact=damage(f.player,Family.LAVA,2);
            listener.onDamage(contact);
            check(contact.isCancelled() && !burn.isCancelled() && f.effectCalls==1 &&
                    f.storage.getItem(0)==null && fire.equals(f.storage.getItem(1)),
                    "Cross-family reentry spent a Firefighter");
            listener.onDamage(damage(f.player,Family.FIRE,2));
            check(f.effectCalls==1 && fire.equals(f.storage.getItem(1)),
                    "Lava resistance did not prevent redundant Firefighter consumption");
            f.reset(water);
            // A valid other-family talisman cannot satisfy the selected damage cause.
            listener.onDamage(damage(f.player,Family.LAVA,2));
            check(f.effectCalls==0 && f.writes==0 && water.equals(f.storage.getItem(0)),
                    "Wrong environmental family was consumed");
        } finally { f.storage.clear(); f.ender.clear(); }
        logger.info("SLIMEWORKS_NATIVE_ENVIRONMENTAL_TALISMAN_SHARED_PASS (cross-family guard and common resistance)");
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
        Fixture(Family family) {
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
                    yield effect!=null && effect.getType().equals(args[0]) ? effect : null;
                }
                case "addPotionEffect" -> {
                    effectCalls++;
                    var proposed=(PotionEffect)args[0];
                    check(proposed.getType().equals(family.effect()) &&
                            proposed.getDuration()==EnvironmentalTalismanListener.DURATION &&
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
