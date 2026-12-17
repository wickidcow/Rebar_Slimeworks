package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TravellerTalismanListener;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerToggleSprintEvent;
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
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class TravellerTalismanNativeChecks {
    private TravellerTalismanNativeChecks() {}

    static void run(SlimeworksItems items,JavaPlugin addon,Logger logger) {
        check(HandlerList.getRegisteredListeners(addon).stream()
                .filter(reg->reg.getListener() instanceof TravellerTalismanListener).count()==1,
                "Expected one installed Traveller handler");
        var permission=Bukkit.getPluginManager().getPermission(TravellerTalismanListener.PERMISSION);
        check(permission!=null && permission.getDefault().getValue(false),"Traveller permission missing");
        var f=new Fixture();
        int[] rolls={0},value={0};
        boolean[] researched={true,true};
        Runnable[] researchHook={()->{}},rollHook={()->{}};
        var use=new TravellerTalismanListener(items,(p,id)->{
            researchHook[0].run();
            return researched[id.equals(TravellerTalismanListener.TRAVELLER)?0:1];
        },()->{rolls[0]++;rollHook[0].run();return value[0];});
        var other=new TravellerTalismanListener(items,(p,id)->true,()->{
            throw new AssertionError("Nested Traveller rolled");
        });
        var traveller=items.travellerTalisman();
        var ender=items.enderTravellerTalisman();
        var fake=ItemStack.of(Material.EMERALD);
        fake.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:traveller_talisman"));
        var future=traveller.clone();
        future.editMeta(meta->meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
        try {
            for(var invalid:List.of(ItemStack.of(Material.EMERALD),items.angelTalisman(),fake,future)) {
                f.storage.setItem(0,invalid);
                use.onSprint(f.start());
                check(f.calls==0 && rolls[0]==0 && invalid.equals(f.storage.getItem(0)),"Foreign Traveller worked");
            }
            f.storage.clear();
            f.ender.setItem(0,traveller);
            use.onSprint(f.start());
            check(f.calls==0 && rolls[0]==0,"Tier I worked from Ender Chest");
            f.ender.clear();
            f.storage.setItem(0,traveller.asQuantity(4));
            f.storage.setItem(1,ender.asQuantity(2));
            f.ender.setItem(2,ender);
            var storageBefore=f.storage.getContents();
            var enderBefore=f.ender.getContents();
            int successes=0;
            for(int n=0;n<100;n++) {
                f.effect=null;
                value[0]=n;
                var event=f.start();
                use.onSprint(event);
                check(!event.isCancelled(),"Traveller changed sprint event");
                if(f.effect!=null) successes++;
            }
            check(successes==60 && rolls[0]==100 && f.calls==60 &&
                    Arrays.equals(storageBefore,f.storage.getContents()) &&
                    Arrays.equals(enderBefore,f.ender.getContents()),"Wrong probability, duplicate roll or inventory mutation");
            f.effect=new PotionEffect(PotionEffectType.SPEED,100,2);
            value[0]=0;
            use.onSprint(f.start());
            check(f.calls==60 && rolls[0]==100 && f.effect.getAmplifier()==2,"Existing Speed overwritten");
            f.effect=null;
            int last=rolls[0], calls=f.calls;
            use.onSprint(new PlayerToggleSprintEvent(f.player,false));
            var denied=f.start();
            denied.setCancelled(true);
            use.onSprint(denied);
            f.permission=false;
            f.inventoryReads=0; f.enderReads=0; f.potionQueries=0;
            for(int n=0;n<256;n++) {
                var deniedSprint=f.start(); use.onSprint(deniedSprint);
                check(!deniedSprint.isCancelled(),"Denied Traveller changed native sprint event");
            }
            check(f.inventoryReads==0 && f.enderReads==0 && f.potionQueries==0,
                    "Denied Traveller scanned storage/Ender Chest or checked potion status");
            f.permission=true;
            f.online=false; use.onSprint(f.start()); f.online=true;
            f.dead=true; use.onSprint(f.start()); f.dead=false;
            f.mode=GameMode.CREATIVE; use.onSprint(f.start());
            f.mode=GameMode.SPECTATOR; use.onSprint(f.start());
            f.mode=GameMode.SURVIVAL;
            researched[0]=false; researched[1]=false;
            use.onSprint(f.start());
            check(rolls[0]==last && f.calls==calls,"Denied or stop event rolled or applied");
            researched[1]=true;
            f.storage.clear();
            use.onSprint(f.start());
            check(f.effect!=null && rolls[0]==++last && f.calls==++calls,"Ender Chest activation failed");
            f.effect=null;
            f.ender.clear();
            f.storage.setItem(0,ender);
            use.onSprint(f.start());
            check(f.effect!=null && rolls[0]==++last && f.calls==++calls,"Carried Tier II activation failed");
            f.effect=null;
            f.storage.clear();
            researched[0]=true;
            f.offhand=traveller.clone();
            f.mode=GameMode.ADVENTURE;
            use.onSprint(f.start());
            check(f.effect!=null && rolls[0]==++last && f.calls==++calls,"Offhand activation failed");
            f.effect=null;
            f.offhand=ItemStack.of(Material.AIR);
            f.storage.setItem(0,traveller);
            researchHook[0]=()->{other.onSprint(f.start());f.storage.setItem(0,ItemStack.of(Material.DIAMOND));};
            use.onSprint(f.start());
            check(f.calls==calls && rolls[0]==last && ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),
                    "Research callback stale possession or reentry admitted");
            researchHook[0]=()->{};
            f.storage.setItem(0,traveller);
            rollHook[0]=()->f.permission=false;
            use.onSprint(f.start());
            check(f.calls==calls && rolls[0]==++last,"Withdrawn permission applied effect");
            f.permission=true;
            rollHook[0]=()->researched[0]=false;
            use.onSprint(f.start());
            check(f.calls==calls && rolls[0]==++last,"Withdrawn research applied effect");
            researched[0]=true;
            rollHook[0]=()->f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            use.onSprint(f.start());
            check(f.calls==calls && rolls[0]==++last && ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),
                    "Roll callback stale possession admitted");
            f.storage.setItem(0,traveller);
            var cancelled=f.start();
            rollHook[0]=()->cancelled.setCancelled(true);
            use.onSprint(cancelled);
            check(f.calls==calls && rolls[0]==++last && cancelled.isCancelled(),"Later cancelled sprint admitted");
            rollHook[0]=()->{throw new IllegalStateException("Injected chance failure");};
            use.onSprint(f.start());
            check(f.calls==calls && rolls[0]==++last,"Chance failure applied effect");
            rollHook[0]=()->{};
            f.reject=true;
            var veto=f.start();
            f.onEffect=()->other.onSprint(f.start());
            use.onSprint(veto);
            check(f.effect==null && f.calls==++calls && rolls[0]==++last && !veto.isCancelled() &&
                    traveller.equals(f.storage.getItem(0)),"Potion refusal altered inventory or sprint");
            f.reject=false;
            f.onEffect=()->{throw new IllegalStateException("Injected native effect failure");};
            use.onSprint(f.start());
            check(f.effect==null && f.calls==++calls && rolls[0]==++last,"Effect failure retried");
            f.onEffect=()->{};
            use.onSprint(f.start());
            check(f.effect!=null && f.calls==++calls && rolls[0]==++last && traveller.equals(f.storage.getItem(0)),
                    "Guard did not release after failure");
        } finally { f.storage.clear(); f.ender.clear(); }
        logger.info("SLIMEWORKS_NATIVE_TRAVELLER_TALISMAN_PASS (60/100 exact rolls, read-only possession, native Speed I proposal, denial, reentry and recovery)");
    }

    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,36),ender=Bukkit.createInventory(null,27);
        ItemStack offhand=ItemStack.of(Material.AIR);
        PotionEffect effect;
        int calls,inventoryReads,enderReads,potionQueries;
        boolean permission=true,online=true,dead,reject;
        GameMode mode=GameMode.SURVIVAL;
        Runnable onEffect=()->{};
        final Player player;
        Fixture() {
            var inv=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->switch(method.getName()) {
                        case "getStorageContents" -> storage.getContents();
                        case "getItem" -> storage.getItem((int)args[0]);
                        case "getItemInOffHand" -> offhand.clone();
                        default -> throw new AssertionError("Unexpected inventory access: "+method.getName());
                    });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()) {
                        case "getInventory" -> {inventoryReads++;yield inv;}
                        case "getEnderChest" -> {enderReads++;yield ender;}
                        case "hasPermission" -> permission;
                        case "isOnline" -> online;
                        case "isDead" -> dead;
                        case "getGameMode" -> mode;
                        case "getPotionEffect" -> {potionQueries++;check(PotionEffectType.SPEED.equals(args[0]),"Wrong effect query");yield effect;}
                        case "addPotionEffect" -> {
                            calls++;
                            var proposed=(PotionEffect)args[0];
                            check(proposed.getType().equals(PotionEffectType.SPEED) &&
                                    proposed.getDuration()==3600 && proposed.getAmplifier()==0,"Wrong Traveller potion");
                            onEffect.run();
                            if(!reject) effect=proposed;
                            yield !reject;
                        }
                        default -> throw new AssertionError("Unexpected player access: "+method.getName());
                    });
        }
        PlayerToggleSprintEvent start() {return new PlayerToggleSprintEvent(player,true);}
    }

    private static void check(boolean ok,String reason) {if(!ok) throw new AssertionError(reason);}
}
