package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.WiseTalismanListener;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

final class WiseTalismanAdmissionNativeChecks {
    private WiseTalismanAdmissionNativeChecks() {}

    static void run(World world,SlimeworksItems items,Logger logger) {
        var first=items.wiseTalismanTemplate();
        var ender=items.enderWiseTalismanTemplate();
        check(!RebarRegistry.ITEMS.getKeys().contains(WiseTalismanListener.ORDINARY) &&
                !RebarRegistry.ITEMS.getKeys().contains(WiseTalismanListener.ENDER),
                "Unfinished Wise Talisman was registered during startup");
        // Late disposable fixture only, after normal guide and registry checks.
        RebarItem.register(RebarItem.class,first.clone());
        RebarItem.register(RebarItem.class,ender.clone());
        check(RebarItem.isRebarItem(first,WiseTalismanListener.ORDINARY) &&
                RebarItem.isRebarItem(ender,WiseTalismanListener.ENDER) &&
                Key.key(WiseTalismanListener.ORDINARY.toString()).equals(first.getData(DataComponentTypes.ITEM_MODEL)) &&
                Key.key(WiseTalismanListener.ENDER.toString()).equals(ender.getData(DataComponentTypes.ITEM_MODEL)),
                "Wrong native Wise identity");
        var f=new Fixture(world);
        int[] value={0},rolls={0};
        boolean[] researched={true,true};
        Runnable[] researchHook={()->{}},rollHook={()->{}};
        var use=new WiseTalismanListener(items,logger,(player,id)->{
            researchHook[0].run();
            return researched[id.equals(WiseTalismanListener.ORDINARY)?0:1];
        },()->{rolls[0]++;rollHook[0].run();return value[0];});
        var other=new WiseTalismanListener(items,logger,(player,id)->true,
                ()->{throw new AssertionError("Repeated or recursive event rolled");});
        var fake=ItemStack.of(Material.EMERALD);
        fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(WiseTalismanListener.ORDINARY.toString()));
        var future=first.clone();
        future.editMeta(meta->meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
        try {
            for(var invalid:List.of(ItemStack.of(Material.EMERALD),items.commonTalisman(),fake,future)) {
                f.storage.setItem(0,invalid);
                var event=f.event();
                use.onExperience(event);
                check(event.getAmount()==7 && rolls[0]==0 && invalid.equals(f.storage.getItem(0)),
                        "Counterfeit Wise was admitted");
            }
            f.storage.clear();
            f.ender.setItem(0,first);
            use.onExperience(f.event());
            check(rolls[0]==0,"Ordinary tier worked from Ender Chest");
            f.ender.clear();
            f.storage.setItem(0,first.asQuantity(4));
            f.storage.setItem(1,ender.asQuantity(2));
            f.ender.setItem(2,ender);
            var before=f.storage.getContents();
            var enderBefore=f.ender.getContents();
            var retained=new ArrayList<PlayerExpChangeEvent>();
            int successes=0;
            for(int n=0;n<100;n++) {
                value[0]=n;
                var event=f.event();
                retained.add(event);
                use.onExperience(event);
                check(event.getAmount()==(n<20?14:7),"Incorrect XP proposal");
                if(event.getAmount()==14) successes++;
            }
            check(successes==20 && rolls[0]==100,"Wrong Wise roll probability");
            // Test redispatch of both successful and missed events after
            // intervening events, including a second listener instance.
            value[0]=0;
            for(int n=0;n<retained.size();n++) {
                var event=retained.get(n);
                other.onExperience(event);
                check(event.getAmount()==(n<20?14:7),"Replay changed XP proposal");
            }
            check(rolls[0]==100 && Arrays.equals(before,f.storage.getContents()) &&
                    Arrays.equals(enderBefore,f.ender.getContents()) && f.balance==100 && f.orbAmount==20,
                    "Wise changed inventory or native XP source/balance");
            int last=rolls[0];
            f.permission=false; use.onExperience(f.event()); f.permission=true;
            f.online=false; use.onExperience(f.event()); f.online=true;
            f.dead=true; use.onExperience(f.event()); f.dead=false;
            f.mode=GameMode.CREATIVE; use.onExperience(f.event());
            f.mode=GameMode.SPECTATOR; use.onExperience(f.event()); f.mode=GameMode.SURVIVAL;
            f.reason=ExperienceOrb.SpawnReason.CUSTOM; use.onExperience(f.event());
            f.reason=ExperienceOrb.SpawnReason.BLOCK_BREAK;
            f.count=2; use.onExperience(f.event()); f.count=1;
            researched[0]=false; researched[1]=false;
            use.onExperience(f.event());
            check(rolls[0]==last,"Denied provenance or possession rolled");
            researched[1]=true;
            f.storage.clear();
            var event=f.event(); use.onExperience(event);
            check(event.getAmount()==14 && rolls[0]==++last,"Ender Chest upgrade failed");
            f.ender.clear();
            f.storage.setItem(0,ender);
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==14 && rolls[0]==++last,"Carried Ender tier failed");
            f.storage.clear();
            researched[0]=true;
            f.offhand=first;
            f.mode=GameMode.ADVENTURE;
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==14 && rolls[0]==++last && first.equals(f.offhand),"Offhand tier failed");
            f.offhand=ItemStack.of(Material.AIR);
            f.storage.setItem(0,first);
            var nested=f.event();
            researchHook[0]=()->{other.onExperience(nested);f.storage.setItem(0,ItemStack.of(Material.DIAMOND));};
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && nested.getAmount()==7 && rolls[0]==last,"Stale/reentrant research rolled");
            researchHook[0]=()->{};
            f.storage.setItem(0,first);
            rollHook[0]=()->f.permission=false;
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==++last,"Revoked permission admitted");
            f.permission=true;
            rollHook[0]=()->researched[0]=false;
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==++last,"Revoked research admitted");
            researched[0]=true;
            rollHook[0]=()->f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==++last && ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),
                    "Changed possession admitted");
            f.storage.setItem(0,first);
            rollHook[0]=()->f.balance++;
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==++last,"Changed balance admitted");
            f.balance=100;
            rollHook[0]=()->f.orbAmount++;
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==++last,"Changed orb value admitted");
            f.orbAmount=20;
            rollHook[0]=()->f.count=2;
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==++last,"Merged orb admitted after roll");
            f.count=1;
            rollHook[0]=()->{other.onExperience(nested);throw new IllegalStateException("Injected roll failure");};
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==++last,"Roll exception changed proposal");
            other.onExperience(event);
            check(event.getAmount()==7,"Faulted event retried");
            rollHook[0]=()->{};
            researchHook[0]=()->{throw new IllegalStateException("Injected research failure");};
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==7 && rolls[0]==last,"Research exception rolled");
            researchHook[0]=()->{};
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==14 && rolls[0]==++last && first.equals(f.storage.getItem(0)),
                    "Admission failed to recover");
            // Hold all events strongly on purpose: even another plugin retaining
            // thousands of proposals cannot force this cache to grow without
            // bound, or cause a second attempt on one of the admitted events.
            // Misses are intentional to avoid any extra XP in this test.
            value[0]=99;
            int start=rolls[0];
            var saturated=new ArrayList<PlayerExpChangeEvent>();
            for(int n=0;n<WiseTalismanListener.MAX_TRACKED_ATTEMPTS+1;n++) {
                var candidate=f.event();
                saturated.add(candidate);
                use.onExperience(candidate);
                check(candidate.getAmount()==7,"Miss or saturation changed XP");
            }
            check(rolls[0]-start<=WiseTalismanListener.MAX_TRACKED_ATTEMPTS &&
                    rolls[0]-start>0,"Bounded attempt admission failed");
            check(saturated.size()==WiseTalismanListener.MAX_TRACKED_ATTEMPTS+1 &&
                    saturated.getLast().getAmount()==7,"Retained-event fixture incomplete");
            value[0]=0;
            other.onExperience(retained.get(99));
            check(retained.get(99).getAmount()==7,"Saturated cache evicted live attempted event");
            java.lang.ref.Reference.reachabilityFence(saturated);
            java.lang.ref.Reference.reachabilityFence(retained);
        } finally { f.storage.clear(); f.ender.clear(); }
        logger.info("SLIMEWORKS_NATIVE_WISE_ADMISSION_PASS (native tier identity, 20/100 rolls, source/slot revalidation, bounded weak replay guard, callback faults)");
    }

    /** Actual registered handler denial, then positive seam with each actual crafted output. */
    static void verifyInstalledUse(org.bukkit.plugin.java.JavaPlugin addon,SlimeworksItems items,
                                   ItemStack first,ItemStack ender,Logger logger) throws Exception {
        var f=new Fixture(Bukkit.getWorlds().getFirst());
        try {
            var handler=Arrays.stream(PlayerExpChangeEvent.getHandlerList().getRegisteredListeners())
                    .filter(l->l.getPlugin()==addon && l.getListener() instanceof WiseTalismanListener)
                    .findFirst().orElseThrow();
            f.storage.setItem(0,first); f.permission=false;
            for(int n=0;n<256;n++) {
                var denied=f.event();handler.callEvent(denied);
                check(denied.getAmount()==7,"Denied Wise event changed native XP proposal");
            }
            check(f.inventoryReads==0 && f.balanceReads==0,
                    "Denied Wise events scanned inventory or calculated total XP");
            check(first.equals(f.storage.getItem(0)),
                    "Installed Wise handler bypassed permission");
            f.permission=true;
            var use=new WiseTalismanListener(items,logger,(p,id)->true,()->0);
            var event=f.event(); use.onExperience(event);
            check(event.getAmount()==14 && first.equals(f.storage.getItem(0)),
                    "Actual crafted Wise failed positive seam");
            f.storage.clear(); f.ender.setItem(2,ender);
            event=f.event(); use.onExperience(event);
            check(event.getAmount()==14 && ender.equals(f.ender.getItem(2)) && f.balance==100 &&
                    f.orbAmount==20,"Actual crafted Ender Wise failed positive seam");
        } finally {f.storage.clear();f.ender.clear();}
    }

    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,36),ender=Bukkit.createInventory(null,27);
        ItemStack offhand=ItemStack.of(Material.AIR);
        final UUID id=UUID.randomUUID();
        ExperienceOrb.SpawnReason reason=ExperienceOrb.SpawnReason.BLOCK_BREAK;
        int balance=100,orbAmount=20,count=1;
        boolean permission=true,online=true,dead;
        int inventoryReads,balanceReads;
        GameMode mode=GameMode.SURVIVAL;
        final Player player;
        final ExperienceOrb orb;
        Fixture(World world) {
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
                case "getEnderChest" -> ender;
                case "hasPermission" -> permission;
                case "isOnline" -> online;
                case "isDead" -> dead;
                case "getGameMode" -> mode;
                case "getWorld" -> world;
                case "getUniqueId" -> id;
                case "calculateTotalExperiencePoints" -> {balanceReads++;yield balance;}
                default -> throw new AssertionError("Unexpected player access: "+method.getName());
            });
            orb=(ExperienceOrb)Proxy.newProxyInstance(ExperienceOrb.class.getClassLoader(),new Class<?>[]{ExperienceOrb.class},
                    (self,method,args)->switch(method.getName()) {
                case "getWorld" -> world;
                case "isValid" -> true;
                case "getSpawnReason" -> reason;
                case "getTriggerEntityId" -> id;
                case "getExperience" -> orbAmount;
                case "getCount" -> count;
                default -> throw new AssertionError("Unexpected orb access: "+method.getName());
            });
        }
        PlayerExpChangeEvent event() {return new PlayerExpChangeEvent(player,orb,7);}
    }
    private static void check(boolean ok,String reason) {if(!ok) throw new AssertionError(reason);}
}
