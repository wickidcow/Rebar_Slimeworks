package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.InfernalBonemealListener;
import com.wickidcow.slimeworks.InfernalBonemealListener.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.logging.Logger;

final class InfernalBonemealNativeChecks {
    private InfernalBonemealNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var listener = new InfernalBonemealListener(items, logger);
        Block crop = world.getBlockAt(60, world.getMinHeight()+67, 60);
        Block soil = crop.getRelative(BlockFace.DOWN);
        soil.setType(Material.SOUL_SAND, false);
        crop.setType(Material.NETHER_WART, false);
        var hands = new Hands(items.infernalBonemeal());
        var protection = new Protection(crop);
        Bukkit.getPluginManager().registerEvents(protection, addon);
        try {
            int maximum = ((Ageable) crop.getBlockData()).getMaximumAge();
            hands.set(maximum + 1);
            for (int age=0; age<maximum; age++) {
                check(listener.grow(hands.player, crop, hands.hand()) == Status.GROWN &&
                        age(crop)==age+1 && hands.hand().getAmount()==maximum-age, "Wrong growth stage or debit");
            }
            check(listener.grow(hands.player,crop,hands.hand())==Status.MATURE &&
                    hands.hand().getAmount()==1, "Mature crop consumed a meal");
            setAge(crop,0);
            hands.set(1);
            protection.denyGrow=true;
            check(listener.grow(hands.player,crop,hands.hand())==Status.DENIED &&
                    age(crop)==0 && hands.hand().getAmount()==1, "Growth denial ignored");
            protection.denyGrow=false; protection.denyFertilize=true;
            check(listener.grow(hands.player,crop,hands.hand())==Status.DENIED &&
                    age(crop)==0 && hands.hand().getAmount()==1, "Fertilization denial ignored");
            protection.denyFertilize=false; protection.clearProposal=true;
            check(listener.grow(hands.player,crop,hands.hand())==Status.CHANGED &&
                    age(crop)==0 && hands.hand().getAmount()==1, "Modified proposal accepted");
            protection.clearProposal=false;
            hands.permitted=false;
            check(listener.grow(hands.player,crop,hands.hand())==Status.REJECTED, "Permission denied use accepted");
            hands.permitted=true; hands.mode=GameMode.CREATIVE;
            check(listener.grow(hands.player,crop,hands.hand())==Status.REJECTED, "Creative use accepted");
            hands.mode=GameMode.SURVIVAL;
            check(listener.grow(hands.player,crop,ItemStack.of(Material.BONE_MEAL))==Status.REJECTED,
                    "Ordinary bone meal accepted");
            hands.set(2);
            check(listener.grow(hands.player,crop,items.infernalBonemeal())==Status.CHANGED, "Stale stack accepted");
            hands.set(1); hands.ignoreWrite=true;
            check(listener.grow(hands.player,crop,hands.hand())==Status.COMMIT_FAILED &&
                    age(crop)==0 && hands.hand().getAmount()==1, "Failed debit grew crop");
            hands.ignoreWrite=false;
            var event = new PlayerInteractEvent(hands.player,Action.RIGHT_CLICK_BLOCK,hands.hand(),crop,BlockFace.UP,EquipmentSlot.OFF_HAND);
            event.setUseItemInHand(Event.Result.DEFAULT);
            listener.onInteract(event);
            check(event.useItemInHand()==Event.Result.DENY && age(crop)==0 && hands.hand().getAmount()==1,
                    "Offhand fallback or growth");
            event = new PlayerInteractEvent(hands.player,Action.RIGHT_CLICK_BLOCK,hands.hand(),crop,BlockFace.UP,EquipmentSlot.HAND);
            event.setUseInteractedBlock(Event.Result.DENY);
            listener.onInteract(event);
            check(age(crop)==0 && hands.hand().getAmount()==1,"Denied interaction grew crop");
            event = new PlayerInteractEvent(hands.player,Action.RIGHT_CLICK_BLOCK,hands.hand(),crop,BlockFace.UP,EquipmentSlot.HAND);
            event.setUseInteractedBlock(Event.Result.DEFAULT);
            event.setUseItemInHand(Event.Result.DEFAULT);
            listener.onInteract(event);
            check(age(crop)==1 && hands.hand()==null,"Valid main-hand use did not consume last meal");
            logger.info("SLIMEWORKS_NATIVE_INFERNAL_BONEMEAL_PASS (real crop stages, denial, debit and stale-hand guards)");
        } finally {
            HandlerList.unregisterAll(protection);
            crop.setType(Material.AIR,false);
            soil.setType(Material.AIR,false);
        }
    }

    private static final class Protection implements Listener {
        final Block crop;
        boolean denyGrow,denyFertilize,clearProposal;
        Protection(Block crop){this.crop=crop;}
        @EventHandler public void onGrow(BlockGrowEvent event){
            if(event.getBlock().equals(crop)&&denyGrow)event.setCancelled(true);
        }
        @EventHandler public void onFertilize(BlockFertilizeEvent event){
            if(!event.getBlock().equals(crop))return;
            if(denyFertilize)event.setCancelled(true);
            if(clearProposal)event.getBlocks().clear();
        }
    }
    private static final class Hands {
        final ItemStack template;
        final Inventory storage=Bukkit.createInventory(null,36);
        final Player player;
        boolean permitted=true,ignoreWrite=false;
        GameMode mode=GameMode.SURVIVAL;
        Hands(ItemStack item){
            template=item.clone();
            var inventory=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->switch(method.getName()){
                        case "getHeldItemSlot"->4;
                        case "getStorageContents"->storage.getContents();
                        case "setStorageContents"->{if(!ignoreWrite)storage.setContents((ItemStack[])args[0]);yield null;}
                        default->throw new AssertionError("Unexpected inventory call: "+method.getName());
                    });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()){
                        case "getInventory"->inventory;
                        case "getGameMode"->mode;
                        case "hasPermission"->permitted;
                        default->throw new AssertionError("Unexpected player call: "+method.getName());
                    });
        }
        void set(int count){var item=template.clone();item.setAmount(count);storage.setItem(4,item);}
        ItemStack hand(){var item=storage.getItem(4);return item==null?null:item.clone();}
    }
    private static int age(Block crop){return ((Ageable)crop.getBlockData()).getAge();}
    private static void setAge(Block crop,int age){var data=(Ageable)crop.getBlockData();data.setAge(age);crop.setBlockData(data,false);}
    private static void check(boolean valid,String reason){if(!valid)throw new AssertionError(reason);}
}
