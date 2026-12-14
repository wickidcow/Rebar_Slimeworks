package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.MagicianTalismanEnchantment;
import com.wickidcow.slimeworks.MagicianTalismanListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** Real Paper enchantment registry, item metadata and event objects; no connected player. */
final class MagicianTalismanNativeChecks {
    private MagicianTalismanNativeChecks() {}
    private static final Map<Enchantment,Integer> OFFER=Map.of(Enchantment.EFFICIENCY,3,Enchantment.FORTUNE,2);
    static void run(World world,SlimeworksItems items,Logger logger) {
        var first=items.magicianTalismanTemplate();
        var ender=items.enderMagicianTalismanTemplate();
        check(!RebarRegistry.ITEMS.getKeys().contains(MagicianTalismanListener.ORDINARY) &&
                !RebarRegistry.ITEMS.getKeys().contains(MagicianTalismanListener.ENDER),"Unfinished Magician registered");
        RebarItem.register(RebarItem.class,first.clone());
        RebarItem.register(RebarItem.class,ender.clone());
        check(RebarItem.isRebarItem(first,MagicianTalismanListener.ORDINARY) &&
                RebarItem.isRebarItem(ender,MagicianTalismanListener.ENDER) &&
                Key.key(MagicianTalismanListener.ORDINARY.toString()).equals(first.getData(DataComponentTypes.ITEM_MODEL)) &&
                Key.key(MagicianTalismanListener.ENDER.toString()).equals(ender.getData(DataComponentTypes.ITEM_MODEL)),
                "Wrong mapped Magician identity");
        var table=world.getBlockAt(44,world.getMinHeight()+120,44);
        check(table.getType().isAir(),"Magician fixture would overwrite a block");
        table.setType(Material.ENCHANTING_TABLE,false);
        var f=new Fixture(world,table);
        var planner=new MagicianTalismanEnchantment();
        try {
            var event=f.event();
            var plan=planner.plan(event);
            check(plan!=null && plan.choices().equals(List.of(Enchantment.UNBREAKING)),
                    "Pickaxe candidate must exclude existing Fortune/Efficiency, Silk Touch, Mending and curses: "+
                            (plan==null?"none":plan.choices()));
            check(planner.isCurrent(plan) && planner.apply(plan,79,0) &&
                    event.getEnchantsToAdd().equals(boosted()) && !planner.apply(plan,0,0) &&
                    f.target.getEnchantments().isEmpty() && f.lapis.getAmount()==3 && f.level==30 &&
                    event.getExpLevelCost()==12 && !event.isCancelled(),"Proposal did not preserve native debit/item");
            for(int roll:new int[]{-1,80,100}) {
                event=f.event(); plan=planner.plan(event);
                check(plan!=null && !planner.apply(plan,roll,0) && !planner.apply(plan,0,0) &&
                        event.getEnchantsToAdd().equals(OFFER),"Miss was retried or changed offer");
            }
            event=f.event(); plan=planner.plan(event);
            check(plan!=null && !planner.apply(plan,0,1) && event.getEnchantsToAdd().equals(OFFER),
                    "Invalid candidate index changed offer");
            for(var bad:List.of(Map.of(Enchantment.EFFICIENCY,99),Map.of(Enchantment.MENDING,1),
                    Map.of(Enchantment.EFFICIENCY,3,Enchantment.SILK_TOUCH,1,Enchantment.FORTUNE,2),
                    Map.of(Enchantment.EFFICIENCY,3,Enchantment.SHARPNESS,1),
                    Map.of(Enchantment.EFFICIENCY,3,Enchantment.VANISHING_CURSE,1))) {
                var proposal=new HashMap<>(bad);
                event=f.event(proposal);
                check(planner.plan(event)==null && proposal.equals(bad),"Invalid native proposal admitted");
            }
            event=f.event(new HashMap<>(boosted()));
            check(planner.plan(event)==null,"Already exhausted compatible candidates admitted");
            var original=f.target;
            var enchanted=original.clone(); enchanted.addEnchantment(Enchantment.EFFICIENCY,1);
            var model=original.clone(); model.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:foreign_tool"));
            var marker=original.clone(); marker.editMeta(meta->meta.getPersistentDataContainer().set(
                    new NamespacedKey("fixture","custom_item"),PersistentDataType.INTEGER,1));
            var max=original.clone(); max.setData(DataComponentTypes.MAX_DAMAGE,max.getData(DataComponentTypes.MAX_DAMAGE)+1);
            var unbreakable=original.clone(); unbreakable.editMeta(meta->meta.setUnbreakable(true));
            for(var invalid:List.of(enchanted,model,marker,max,unbreakable,original.asQuantity(2),
                    ItemStack.of(Material.BOOK),items.stormStaffTemplate())) {
                f.target=invalid;
                check(planner.plan(f.event())==null,"Unsupported item admitted: "+invalid.getType());
            }
            f.target=original;
            f.lapis=ItemStack.of(Material.LAPIS_LAZULI,1);
            check(planner.plan(f.event())==null,"Insufficient lapis admitted");
            f.lapis=ItemStack.of(Material.LAPIS_LAZULI,3);
            f.level=11;
            check(planner.plan(f.event())==null,"Insufficient level admitted");
            f.level=30;
            event=f.event(); event.setCancelled(true);
            check(planner.plan(event)==null,"Cancelled enchanting admitted");
            event=f.event(); plan=planner.plan(event);
            event.getEnchantsToAdd().put(Enchantment.FORTUNE,1);
            check(!planner.isCurrent(plan) && !planner.apply(plan,0,0) &&
                    event.getEnchantsToAdd().equals(Map.of(Enchantment.EFFICIENCY,3,Enchantment.FORTUNE,1)),
                    "Changed offer overwritten");
            event=f.event(); plan=planner.plan(event);
            event.setExpLevelCost(13);
            check(!planner.apply(plan,0,0) && event.getExpLevelCost()==13,"Changed cost overwritten");
            event=f.event(); plan=planner.plan(event);
            f.lapis=ItemStack.of(Material.LAPIS_LAZULI,2);
            check(!planner.apply(plan,0,0) && event.getEnchantsToAdd().equals(OFFER),"Changed lapis admitted");
            f.lapis=ItemStack.of(Material.LAPIS_LAZULI,3);
            event=f.event(); plan=planner.plan(event);
            table.setType(Material.STONE,false);
            check(!planner.apply(plan,0,0),"Changed table admitted");
            table.setType(Material.ENCHANTING_TABLE,false);

            // Actual canonical tier identity and event-only guarded dispatch.
            int[] value={0},rolls={0},selections={0};
            boolean[] researched={true,true};
            Runnable[] researchHook={()->{}},rollHook={()->{}},chooseHook={()->{}};
            var use=new MagicianTalismanListener(items,logger,(player,id)->{
                researchHook[0].run();
                return researched[id.equals(MagicianTalismanListener.ORDINARY)?0:1];
            },()->{rolls[0]++;rollHook[0].run();return value[0];},
                    bound->{selections[0]++;chooseHook[0].run();return 0;});
            var other=new MagicianTalismanListener(items,logger,(player,id)->true,
                    ()->{throw new AssertionError("Reentrant or replayed Magician rolled");},bound->0);
            var fake=ItemStack.of(Material.EMERALD);
            fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(MagicianTalismanListener.ORDINARY.toString()));
            var future=first.clone();future.editMeta(meta->meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
            for(var invalid:List.of(ItemStack.of(Material.EMERALD),items.commonTalisman(),fake,future)) {
                f.storage.setItem(0,invalid);
                event=f.event();use.onEnchant(event);
                check(event.getEnchantsToAdd().equals(OFFER) && rolls[0]==0 && invalid.equals(f.storage.getItem(0)),
                        "Counterfeit Magician admitted");
            }
            f.storage.clear();f.ender.setItem(0,first);
            use.onEnchant(f.event());check(rolls[0]==0,"Ordinary tier activated in Ender Chest");
            f.ender.clear();f.storage.setItem(0,first.asQuantity(4));f.storage.setItem(1,ender.asQuantity(2));f.ender.setItem(2,ender);
            var before=snapshot(f.storage);var chestBefore=snapshot(f.ender);
            var retained=new ArrayList<EnchantItemEvent>();
            int successes=0;
            for(int n=0;n<100;n++) {
                value[0]=n;event=f.event();retained.add(event);use.onEnchant(event);
                check(event.getEnchantsToAdd().equals(n<80?boosted():OFFER),"Wrong Magician probability");
                if(event.getEnchantsToAdd().size()==3) successes++;
                check(!event.isCancelled() && event.getExpLevelCost()==12,"Magician changed native event cost/cancellation");
            }
            for(int n=0;n<retained.size();n++) {
                other.onEnchant(retained.get(n));
                check(retained.get(n).getEnchantsToAdd().equals(n<80?boosted():OFFER),"Replay changed proposal");
            }
            check(successes==80 && rolls[0]==100 && selections[0]==80 &&
                    Arrays.equals(before,snapshot(f.storage)) && Arrays.equals(chestBefore,snapshot(f.ender)) &&
                    f.target.getEnchantments().isEmpty() && f.lapis.getAmount()==3 && f.level==30,
                    "Magician changed inventory, tool or native cost");
            int last=rolls[0];value[0]=0;
            f.permission=false;use.onEnchant(f.event());f.permission=true;
            f.online=false;use.onEnchant(f.event());f.online=true;
            f.dead=true;use.onEnchant(f.event());f.dead=false;
            f.mode=GameMode.CREATIVE;use.onEnchant(f.event());
            f.mode=GameMode.SPECTATOR;use.onEnchant(f.event());f.mode=GameMode.SURVIVAL;
            researched[0]=false;researched[1]=false;use.onEnchant(f.event());
            check(rolls[0]==last,"Denied player rolled");
            researched[1]=true;f.storage.clear();
            event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(boosted()) && rolls[0]==++last,"Ender Chest tier failed");
            f.ender.clear();f.storage.setItem(0,ender);event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(boosted()) && rolls[0]==++last,"Carried Ender tier failed");
            f.storage.clear();researched[0]=true;f.offhand=first;f.mode=GameMode.ADVENTURE;
            event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(boosted()) && rolls[0]==++last && first.equals(f.offhand),"Offhand failed");
            f.offhand=ItemStack.of(Material.AIR);f.storage.setItem(0,first);
            var nested=f.event();
            researchHook[0]=()->{other.onEnchant(nested);f.storage.setItem(0,ItemStack.of(Material.DIAMOND));};
            event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(OFFER) && nested.getEnchantsToAdd().equals(OFFER) && rolls[0]==last,
                    "Stale/reentrant admission rolled");
            researchHook[0]=()->{};f.storage.setItem(0,first);
            rollHook[0]=()->f.permission=false;event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(OFFER) && rolls[0]==++last,"Revoked permission admitted");
            f.permission=true;rollHook[0]=()->researched[0]=false;event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(OFFER) && rolls[0]==++last,"Revoked research admitted");
            researched[0]=true;
            rollHook[0]=()->f.storage.setItem(0,ItemStack.of(Material.DIAMOND));event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(OFFER) && rolls[0]==++last &&
                    ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)),"Foreign possession admitted");
            f.storage.setItem(0,first);rollHook[0]=()->{};
            var changed=f.event();chooseHook[0]=()->changed.getEnchantsToAdd().put(Enchantment.FORTUNE,1);
            use.onEnchant(changed);
            check(changed.getEnchantsToAdd().equals(Map.of(Enchantment.EFFICIENCY,3,Enchantment.FORTUNE,1)) &&
                    rolls[0]==++last,"Selection callback overwrote changed offer");
            chooseHook[0]=()->{};
            rollHook[0]=()->{other.onEnchant(nested);throw new IllegalStateException("Injected roll fault");};
            event=f.event();use.onEnchant(event);other.onEnchant(event);
            check(event.getEnchantsToAdd().equals(OFFER) && rolls[0]==++last,"Faulted event retried");
            rollHook[0]=()->{};event=f.event();use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(boosted()) && rolls[0]==++last && first.equals(f.storage.getItem(0)),
                    "Guard did not recover");
            java.lang.ref.Reference.reachabilityFence(retained);
        } finally {
            f.storage.clear();f.ender.clear();table.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_MAGICIAN_ADMISSION_PASS (80/100 exact proposals, compatible table enchantments, tier identity, no item/cost mutation, stale admission and replay)");
    }
    /** Actual registered handler denial, then positive seam with each actual crafted output. */
    static void verifyInstalledUse(org.bukkit.plugin.java.JavaPlugin addon,SlimeworksItems items,
                                   ItemStack first,ItemStack ender,Logger logger) throws Exception {
        var world=Bukkit.getWorlds().getFirst();
        var table=world.getBlockAt(44,world.getMinHeight()+120,44);
        check(table.getType().isAir(),"Opt-in Magician fixture would overwrite a block");
        table.setType(Material.ENCHANTING_TABLE,false);
        var f=new Fixture(world,table);
        try {
            var handler=Arrays.stream(EnchantItemEvent.getHandlerList().getRegisteredListeners())
                    .filter(l->l.getPlugin()==addon && l.getListener() instanceof MagicianTalismanListener)
                    .findFirst().orElseThrow();
            f.storage.setItem(0,first);
            f.permission=false;
            for(int denied=0;denied<256;denied++) {
                var event=f.event();handler.callEvent(event);
                check(event.getEnchantsToAdd().equals(OFFER),"Denied Magician offer changed");
            }
            check(f.inventoryReads==0 && f.levelReads==0,
                    "Denied Magician events inspected inventory or enchantment level");
            check(first.equals(f.storage.getItem(0)),
                    "Installed Magician handler bypassed permission");
            f.permission=true;
            var cancelled=f.event(); cancelled.setCancelled(true);
            handler.callEvent(cancelled);
            check(cancelled.isCancelled() && cancelled.getEnchantsToAdd().equals(OFFER) &&
                    first.equals(f.storage.getItem(0)),"Installed Magician handler modified cancelled proposal");
            var use=new MagicianTalismanListener(items,logger,(p,id)->true,()->0,bound->0);
            var event=f.event(); use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(boosted()) && first.equals(f.storage.getItem(0)),
                    "Actual crafted Magician failed positive seam");
            f.storage.clear(); f.ender.setItem(2,ender);
            event=f.event(); use.onEnchant(event);
            check(event.getEnchantsToAdd().equals(boosted()) && ender.equals(f.ender.getItem(2)) &&
                    f.target.getEnchantments().isEmpty() && f.lapis.getAmount()==3 && f.level==30,
                    "Actual crafted Ender Magician failed positive seam");
        } finally {f.storage.clear();f.ender.clear();table.setType(Material.AIR,false);}
    }

    static void verifyWizard(SlimeworksItems items,ItemStack first,ItemStack ender,Logger logger) {
        var world=Bukkit.getWorlds().getFirst();
        var table=world.getBlockAt(44,world.getMinHeight()+120,44);
        check(table.getType().isAir(),"Wizard fixture would overwrite a block");
        table.setType(Material.ENCHANTING_TABLE,false);
        var f=new Fixture(world,table);
        var offered=Map.of(Enchantment.EFFICIENCY,3,Enchantment.FORTUNE,2,Enchantment.UNBREAKING,3);
        int[] roll={0},calls={0};
        var use=new com.wickidcow.slimeworks.RemainingTalismans(items,logger,(player,id)->true,
                ()->{calls[0]++;return roll[0];});
        var other=new com.wickidcow.slimeworks.RemainingTalismans(items,logger,(player,id)->true,
                ()->{throw new AssertionError("Wizard replay rolled");});
        try {
            f.storage.setItem(0,first);
            var events=new ArrayList<EnchantItemEvent>();
            for(int value=0;value<100;value++) {
                roll[0]=value;
                var event=f.event(new HashMap<>(offered)); events.add(event);
                use.onEnchant(event);
                check(Integer.valueOf(4+(value&1)).equals(event.getEnchantsToAdd().get(Enchantment.FORTUNE)) &&
                        Integer.valueOf(value<40?2:3).equals(event.getEnchantsToAdd().get(Enchantment.UNBREAKING)) &&
                        Integer.valueOf(3).equals(event.getEnchantsToAdd().get(Enchantment.EFFICIENCY)) &&
                        event.getExpLevelCost()==12 && !event.isCancelled(),"Wrong Wizard proposal or cost");
                other.onEnchant(event);
            }
            check(calls[0]==100 && first.equals(f.storage.getItem(0)) &&
                    f.target.getEnchantments().isEmpty() && f.lapis.getAmount()==3 && f.level==30,
                    "Wizard changed items or native cost");
            int prior=calls[0];
            var silk=f.event(new HashMap<>(Map.of(Enchantment.EFFICIENCY,3,Enchantment.SILK_TOUCH,1)));
            use.onEnchant(silk);
            check(calls[0]==prior && !silk.getEnchantsToAdd().containsKey(Enchantment.FORTUNE),"Silk Touch conflict admitted");
            var cancelled=f.event(new HashMap<>(offered));cancelled.setCancelled(true);
            use.onEnchant(cancelled);check(calls[0]==prior && cancelled.getEnchantsToAdd().equals(offered),"Cancelled Wizard proposal");
            f.storage.clear();f.ender.setItem(0,ender);
            var upgrade=f.event(new HashMap<>(offered));use.onEnchant(upgrade);
            check(calls[0]==prior+1 && upgrade.getEnchantsToAdd().get(Enchantment.FORTUNE)>=4 &&
                    ender.equals(f.ender.getItem(0)),"Ender Wizard failed");
            java.lang.ref.Reference.reachabilityFence(events);
        } finally {f.storage.clear();f.ender.clear();table.setType(Material.AIR,false);}
    }

    private static Map<Enchantment,Integer> boosted() {
        var map=new HashMap<>(OFFER);map.put(Enchantment.UNBREAKING,1);return map;
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(i->i==null?null:i.clone()).toArray(ItemStack[]::new);
    }
    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,36),ender=Bukkit.createInventory(null,27);
        final Block table;
        ItemStack target=ItemStack.of(Material.DIAMOND_PICKAXE),lapis=ItemStack.of(Material.LAPIS_LAZULI,3),offhand=ItemStack.of(Material.AIR);
        int level=30;
        boolean permission=true,online=true,dead;
        int inventoryReads,levelReads;
        GameMode mode=GameMode.SURVIVAL;
        final Player player; final InventoryView view;
        Fixture(World world,Block table) {
            this.table=table;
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
                case "getLevel" -> {levelReads++;yield level;}
                default -> throw new AssertionError("Unexpected player access: "+method.getName());
            });
            var top=(Inventory)Proxy.newProxyInstance(Inventory.class.getClassLoader(),new Class<?>[]{Inventory.class},
                    (self,method,args)->switch(method.getName()) {
                case "getType" -> InventoryType.ENCHANTING;
                case "getSize" -> 2;
                case "getItem" -> (int)args[0]==0?target:lapis;
                default -> throw new AssertionError("Unexpected enchanting inventory access: "+method.getName());
            });
            view=(InventoryView)Proxy.newProxyInstance(InventoryView.class.getClassLoader(),new Class<?>[]{InventoryView.class},
                    (self,method,args)->switch(method.getName()) {
                case "getType" -> InventoryType.ENCHANTING;
                case "getTopInventory" -> top;
                case "getPlayer" -> player;
                default -> throw new AssertionError("Unexpected view access: "+method.getName());
            });
        }
        EnchantItemEvent event() {return event(new HashMap<>(OFFER));}
        EnchantItemEvent event(Map<Enchantment,Integer> offer) {
            return new EnchantItemEvent(player,view,table,target,12,offer,Enchantment.EFFICIENCY,3,1);
        }
    }
    private static void check(boolean ok,String reason) {if(!ok) throw new AssertionError(reason);}
}
