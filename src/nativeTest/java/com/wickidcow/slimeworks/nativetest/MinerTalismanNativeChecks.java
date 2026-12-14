package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.MinerTalismanDrops;
import com.wickidcow.slimeworks.MinerTalismanListener;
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
import org.bukkit.block.BlockState;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** Actual native item entity and ore states, synthetic player/drop events. */
final class MinerTalismanNativeChecks {
    private MinerTalismanNativeChecks() {}
    static void run(World world,SlimeworksItems items,Logger logger) {
        var first=items.minerTalismanTemplate();var ender=items.enderMinerTalismanTemplate();
        check(!RebarRegistry.ITEMS.getKeys().contains(MinerTalismanListener.ORDINARY) &&
                !RebarRegistry.ITEMS.getKeys().contains(MinerTalismanListener.ENDER),"Unfinished Miner registered");
        RebarItem.register(RebarItem.class,first.clone());RebarItem.register(RebarItem.class,ender.clone());
        check(RebarItem.isRebarItem(first,MinerTalismanListener.ORDINARY) &&
                RebarItem.isRebarItem(ender,MinerTalismanListener.ENDER) &&
                Key.key(MinerTalismanListener.ORDINARY.toString()).equals(first.getData(DataComponentTypes.ITEM_MODEL)) &&
                Key.key(MinerTalismanListener.ENDER.toString()).equals(ender.getData(DataComponentTypes.ITEM_MODEL)),
                "Wrong native Miner identity");
        var block=world.getBlockAt(56,world.getMinHeight()+120,56);
        check(block.getType().isAir(),"Fixture would overwrite a block");
        var f=new Fixture(world,block);
        try {
            var ores=Map.ofEntries(
                    Map.entry(Material.COAL_ORE,Material.COAL),Map.entry(Material.DEEPSLATE_COAL_ORE,Material.COAL),
                    Map.entry(Material.COPPER_ORE,Material.RAW_COPPER),Map.entry(Material.DEEPSLATE_COPPER_ORE,Material.RAW_COPPER),
                    Map.entry(Material.IRON_ORE,Material.RAW_IRON),Map.entry(Material.DEEPSLATE_IRON_ORE,Material.RAW_IRON),
                    Map.entry(Material.GOLD_ORE,Material.RAW_GOLD),Map.entry(Material.DEEPSLATE_GOLD_ORE,Material.RAW_GOLD),
                    Map.entry(Material.REDSTONE_ORE,Material.REDSTONE),Map.entry(Material.DEEPSLATE_REDSTONE_ORE,Material.REDSTONE),
                    Map.entry(Material.LAPIS_ORE,Material.LAPIS_LAZULI),Map.entry(Material.DEEPSLATE_LAPIS_ORE,Material.LAPIS_LAZULI),
                    Map.entry(Material.DIAMOND_ORE,Material.DIAMOND),Map.entry(Material.DEEPSLATE_DIAMOND_ORE,Material.DIAMOND),
                    Map.entry(Material.EMERALD_ORE,Material.EMERALD),Map.entry(Material.DEEPSLATE_EMERALD_ORE,Material.EMERALD),
                    Map.entry(Material.NETHER_GOLD_ORE,Material.GOLD_NUGGET),Map.entry(Material.NETHER_QUARTZ_ORE,Material.QUARTZ));
            for(var ore:ores.entrySet()) {
                f.ore(ore.getKey());f.drop.setItemStack(ItemStack.of(ore.getValue(),3));
                var event=f.event();var plan=MinerTalismanDrops.plan(event);
                check(plan!=null && MinerTalismanDrops.apply(plan,19) &&
                        ItemStack.of(ore.getValue(),6).equals(f.drop.getItemStack()) &&
                        event.getItems().size()==1 && event.getItems().getFirst()==f.drop &&
                        !event.isCancelled() && !MinerTalismanDrops.apply(plan,0),
                        "Wrong native ore proposal or replay: "+ore.getKey());
            }
            f.ore(Material.DIAMOND_ORE);f.drop.setItemStack(ItemStack.of(Material.DIAMOND,32));
            var plan=MinerTalismanDrops.plan(f.event());
            check(plan!=null && MinerTalismanDrops.apply(plan,0) && f.drop.getItemStack().getAmount()==64,
                    "Exact maximum stack boundary failed");
            var custom=ItemStack.of(Material.DIAMOND,3);
            custom.editMeta(meta->meta.getPersistentDataContainer().set(
                    new NamespacedKey("fixture","custom"),PersistentDataType.INTEGER,1));
            for(var invalid:List.of(ItemStack.of(Material.DIAMOND,33),ItemStack.of(Material.DIAMOND_ORE),
                    ItemStack.of(Material.IRON_INGOT),custom,items.syntheticSapphire())) {
                f.drop.setItemStack(invalid);
                check(MinerTalismanDrops.plan(f.event())==null && invalid.equals(f.drop.getItemStack()),
                        "Unsupported drop admitted: "+invalid.getType());
            }
            f.ore(Material.ANCIENT_DEBRIS);f.drop.setItemStack(ItemStack.of(Material.ANCIENT_DEBRIS));
            check(MinerTalismanDrops.plan(f.event())==null,"Ancient Debris loop admitted");
            f.ore(Material.STONE);f.normalDrop();
            check(MinerTalismanDrops.plan(f.event())==null,"Unrelated block admitted");
            f.ore(Material.DIAMOND_ORE);f.normalDrop();
            var original=f.storage.getItem(4).clone();
            var silk=original.clone();silk.removeEnchantment(Enchantment.FORTUNE);silk.addEnchantment(Enchantment.SILK_TOUCH,1);
            var model=original.clone();model.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:custom_pickaxe"));
            var excess=original.clone();excess.addUnsafeEnchantment(Enchantment.FORTUNE,5);
            for(var bad:List.of(silk,model,excess,ItemStack.of(Material.DIAMOND_AXE),items.windStaff())) {
                f.storage.setItem(4,bad);
                check(MinerTalismanDrops.plan(f.event())==null,"Unsupported tool admitted");
            }
            f.storage.setItem(4,original);
            check(MinerTalismanDrops.plan(new BlockDropItemEvent(block,f.state,f.player,new ArrayList<>()))==null,
                    "Empty event admitted");
            check(MinerTalismanDrops.plan(new BlockDropItemEvent(block,f.state,f.player,
                    new ArrayList<>(List.of(f.drop,f.drop))))==null,"Mixed/aliased event admitted");
            var cancelled=f.event();cancelled.setCancelled(true);
            check(MinerTalismanDrops.plan(cancelled)==null,"Cancelled drop admitted");
            var event=f.event();plan=MinerTalismanDrops.plan(event);f.drop.setItemStack(ItemStack.of(Material.DIAMOND,2));
            check(!MinerTalismanDrops.isCurrent(plan) && !MinerTalismanDrops.apply(plan,0) &&
                    f.drop.getItemStack().getAmount()==2,"Changed drop overwritten");
            f.normalDrop();plan=MinerTalismanDrops.plan(f.event());f.selected=5;
            check(!MinerTalismanDrops.apply(plan,0),"Changed selected slot admitted");
            f.selected=4;plan=MinerTalismanDrops.plan(f.event());block.setType(Material.STONE,false);
            check(!MinerTalismanDrops.apply(plan,0),"Restored block admitted");
            block.setType(Material.AIR,false);event=f.event();plan=MinerTalismanDrops.plan(event);event.setCancelled(true);
            check(!MinerTalismanDrops.apply(plan,0) && f.drop.getItemStack().getAmount()==3,"Later cancellation admitted");
            for(int miss:new int[]{-1,20,100}) {
                plan=MinerTalismanDrops.plan(f.event());
                check(plan!=null && !MinerTalismanDrops.apply(plan,miss) && !MinerTalismanDrops.apply(plan,0),
                        "Missed plan retried");
            }
            int[] value={0},rolls={0};boolean[] researched={true,true};
            Runnable[] researchHook={()->{}},rollHook={()->{}};
            var use=new MinerTalismanListener(items,logger,(p,id)->{
                researchHook[0].run();return researched[id.equals(MinerTalismanListener.ORDINARY)?0:1];
            },()->{rolls[0]++;rollHook[0].run();return value[0];});
            var other=new MinerTalismanListener(items,logger,(p,id)->true,
                    ()->{throw new AssertionError("Reentrant or replayed Miner rolled");});
            var fake=ItemStack.of(Material.EMERALD);
            fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(MinerTalismanListener.ORDINARY.toString()));
            var future=first.clone();future.editMeta(meta->meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
            for(var invalid:List.of(fake,future,ItemStack.of(Material.EMERALD),items.commonTalisman())) {
                f.storage.setItem(0,invalid);f.normalDrop();use.onDrops(f.event());
                check(rolls[0]==0 && f.drop.getItemStack().getAmount()==3 &&
                        invalid.equals(f.storage.getItem(0)),"Counterfeit Miner admitted");
            }
            f.storage.setItem(0,null);f.ender.setItem(0,first);use.onDrops(f.event());
            check(rolls[0]==0,"Tier I worked from Ender Chest");
            f.ender.clear();f.storage.setItem(0,first.asQuantity(4));f.storage.setItem(1,ender.asQuantity(2));f.ender.setItem(2,ender);
            var before=snapshot(f.storage);var chestBefore=snapshot(f.ender);
            var retained=new ArrayList<BlockDropItemEvent>();int successes=0;
            for(int n=0;n<100;n++) {
                f.normalDrop();value[0]=n;event=f.event();retained.add(event);use.onDrops(event);
                check(f.drop.getItemStack().getAmount()==(n<20?6:3) && event.getItems().size()==1 &&
                        event.getItems().getFirst()==f.drop && !event.isCancelled(),"Wrong probability/drop");
                if(n<20) successes++;
            }
            for(var previous:retained) {
                f.normalDrop();other.onDrops(previous);
                check(f.drop.getItemStack().getAmount()==3,"Retained event replay changed drop");
            }
            check(successes==20 && rolls[0]==100 && Arrays.equals(before,snapshot(f.storage)) &&
                    Arrays.equals(chestBefore,snapshot(f.ender)),"Wrong probability or inventory conservation");
            int last=rolls[0];value[0]=0;
            f.permission=false;use.onDrops(f.event());f.permission=true;
            f.online=false;use.onDrops(f.event());f.online=true;
            f.dead=true;use.onDrops(f.event());f.dead=false;
            f.mode=GameMode.CREATIVE;use.onDrops(f.event());f.mode=GameMode.SPECTATOR;use.onDrops(f.event());f.mode=GameMode.SURVIVAL;
            researched[0]=false;researched[1]=false;use.onDrops(f.event());
            check(rolls[0]==last && f.drop.getItemStack().getAmount()==3,"Denied player rolled");
            researched[1]=true;f.storage.setItem(0,null);f.storage.setItem(1,null);use.onDrops(f.event());
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==6 && ender.equals(f.ender.getItem(2)),
                    "Ender Chest admission failed");
            f.normalDrop();f.ender.clear();f.storage.setItem(0,ender);use.onDrops(f.event());
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==6,"Carried Ender failed");
            f.normalDrop();f.storage.setItem(0,null);researched[0]=true;f.offhand=first;f.mode=GameMode.ADVENTURE;
            use.onDrops(f.event());check(rolls[0]==++last && f.drop.getItemStack().getAmount()==6 &&
                    first.equals(f.offhand),"Offhand failed");
            f.normalDrop();f.offhand=ItemStack.of(Material.AIR);f.storage.setItem(0,first);
            var nested=f.event();
            researchHook[0]=()->{other.onDrops(nested);f.storage.setItem(0,ItemStack.of(Material.DIRT));};
            use.onDrops(f.event());check(rolls[0]==last && f.drop.getItemStack().getAmount()==3,"Stale/reentrant admission rolled");
            researchHook[0]=()->{};f.storage.setItem(0,first);
            rollHook[0]=()->f.permission=false;use.onDrops(f.event());
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==3,"Revoked permission admitted");
            f.permission=true;rollHook[0]=()->researched[0]=false;use.onDrops(f.event());
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==3,"Revoked research admitted");
            researched[0]=true;rollHook[0]=()->f.drop.setItemStack(ItemStack.of(Material.DIAMOND,2));use.onDrops(f.event());
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==2,"Foreign drop edit overwritten");
            f.normalDrop();rollHook[0]=()->f.selected=5;use.onDrops(f.event());
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==3,"Changed tool slot admitted");
            f.selected=4;var revoked=f.event();rollHook[0]=()->revoked.setCancelled(true);use.onDrops(revoked);
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==3 && revoked.isCancelled(),"Later cancellation changed drop");
            rollHook[0]=()->{other.onDrops(nested);throw new IllegalStateException("Injected roll fault");};
            event=f.event();use.onDrops(event);other.onDrops(event);
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==3,"Faulted event retried");
            rollHook[0]=()->{};use.onDrops(f.event());
            check(rolls[0]==++last && f.drop.getItemStack().getAmount()==6 && first.equals(f.storage.getItem(0)) &&
                    original.equals(f.storage.getItem(4)) && block.getType().isAir(),"Recovery or tool conservation failed");
            java.lang.ref.Reference.reachabilityFence(retained);
        } finally {f.cleanup();}
        logger.info("SLIMEWORKS_NATIVE_MINER_ADMISSION_PASS (18 ore mappings, existing native drop entity, 20/100 rolls, Fortune results, Silk Touch exclusion, replay and conservation)");
    }
    static void verifyInstalledUse(org.bukkit.plugin.java.JavaPlugin addon,SlimeworksItems items,
                                   ItemStack first,ItemStack ender,Logger logger) throws Exception {
        var registered=Arrays.stream(BlockDropItemEvent.getHandlerList().getRegisteredListeners())
                .filter(l->l.getPlugin()==addon && l.getListener() instanceof MinerTalismanListener)
                .findFirst().orElseThrow();
        var world=Bukkit.getWorlds().getFirst();
        var block=world.getBlockAt(56,world.getMinHeight()+120,56);
        check(block.getType().isAir(),"Fixture would overwrite block");
        var f=new Fixture(world,block);
        try {
            f.storage.setItem(0,first);f.permission=false;
            // Repeated denied mining events must not inspect the player's
            // held tool/storage, even if a genuine talisman is present.
            for(int denied=0;denied<256;denied++) registered.callEvent(f.event());
            check(f.inventoryReads==0,"Denied Miner events scanned inventory or tool");
            check(f.drop.getItemStack().getAmount()==3 && first.equals(f.storage.getItem(0)),
                    "Installed handler granted denied bonus");
            f.permission=true;
            var cancelled=f.event();cancelled.setCancelled(true);registered.callEvent(cancelled);
            check(f.drop.getItemStack().getAmount()==3 && cancelled.isCancelled(),"Installed handler changed cancelled event");
            var use=new MinerTalismanListener(items,logger,(p,id)->true,()->0);
            use.onDrops(f.event());
            check(f.drop.getItemStack().getAmount()==6 && first.equals(f.storage.getItem(0)),
                    "Crafted Miner failed positive seam");
            f.normalDrop();f.storage.setItem(0,null);f.ender.setItem(0,ender);
            use.onDrops(f.event());
            check(f.drop.getItemStack().getAmount()==6 && ender.equals(f.ender.getItem(0)),
                    "Crafted Ender Miner failed positive seam");
        } finally {f.cleanup();}
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(i->i==null?null:i.clone()).toArray(ItemStack[]::new);
    }
    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,36),ender=Bukkit.createInventory(null,27);
        final Block block;BlockState state;final Item drop;
        ItemStack offhand=ItemStack.of(Material.AIR);
        int selected=4;boolean permission=true,online=true,dead;
        int inventoryReads;
        GameMode mode=GameMode.SURVIVAL;
        final Player player;
        Fixture(World world,Block block) {
            this.block=block;
            var tool=ItemStack.of(Material.DIAMOND_PICKAXE);tool.addEnchantment(Enchantment.FORTUNE,3);storage.setItem(4,tool);
            var inv=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),new Class<?>[]{PlayerInventory.class},
                    (self,method,args)->switch(method.getName()) {
                case "getStorageContents" -> storage.getContents();
                case "getHeldItemSlot" -> selected;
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
                default -> throw new AssertionError("Unexpected player access: "+method.getName());
            });
            ore(Material.DIAMOND_ORE);
            drop=world.dropItem(block.getLocation().add(0.5,0.5,0.5),ItemStack.of(Material.DIAMOND,3));
            drop.setPickupDelay(Integer.MAX_VALUE);drop.setGravity(false);
        }
        void ore(Material material) {block.setType(material,false);state=block.getState();block.setType(Material.AIR,false);}
        void normalDrop() {drop.setItemStack(ItemStack.of(Material.DIAMOND,3));}
        BlockDropItemEvent event() {return new BlockDropItemEvent(block,state,player,new ArrayList<>(List.of(drop)));}
        void cleanup() {drop.remove();storage.clear();ender.clear();block.setType(Material.AIR,false);}
    }
    private static void check(boolean ok,String reason) {if(!ok) throw new AssertionError(reason);}
}
