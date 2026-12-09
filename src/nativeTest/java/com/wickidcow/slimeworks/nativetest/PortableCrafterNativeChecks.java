package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.block.context.BlockCreateContext;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.logging.Logger;

final class PortableCrafterNativeChecks {
    private PortableCrafterNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var template = items.portableCrafter();
        var key = new NamespacedKey("slimeworks","portable_crafter");
        var schema = RebarRegistry.ITEMS.getOrThrow(key);
        check(template.getType()==Material.PLAYER_HEAD && RebarItem.isRebarItem(template,key) &&
                Key.key(key.toString()).equals(template.getData(DataComponentTypes.ITEM_MODEL)) &&
                template.isSimilar(schema.getOriginalTemplate()), "Wrong native crafter identity");
        check(Bukkit.getPluginManager().getPermission("slimeworks.portablecrafter.use") != null,
                "Portable Crafter permission missing");

        var recipe = PortableCrafterRecipe.recipe(items);
        check(Arrays.equals(recipe.inputs(),new ItemStack[]{ItemStack.of(Material.BOOK),
                ItemStack.of(Material.CRAFTING_TABLE),null,null,null,null,null,null,null}) &&
                recipe.output().equals(template), "Wrong recipe or yield");
        var table=world.getBlockAt(53,world.getMinHeight()+76,53);
        var bottom=table.getRelative(BlockFace.DOWN);
        var chestBlock=bottom.getRelative(BlockFace.EAST);
        table.setType(Material.CRAFTING_TABLE,false);
        bottom.setType(Material.DISPENSER,false);
        var inv=((Dispenser)bottom.getState()).getInventory();
        var station=new EnhancedCraftingListener(items,logger);
        try {
            check(!schema.prePlace(new BlockCreateContext.Default(null,bottom)),
                    "Portable Crafter can be placed as a head");
            inv.setContents(recipe.inputs());
            inv.setItem(0, ItemStack.of(Material.BOOK,2));
            inv.setItem(1, ItemStack.of(Material.CRAFTING_TABLE,2));
            check(station.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                    station.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                    Arrays.stream(inv.getContents()).filter(s->s!=null && s.isSimilar(template))
                            .mapToInt(ItemStack::getAmount).sum()==2,
                    "Repeated crafting failed exact two-set debit");
            check(station.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH,
                    "Replay after ingredients exhausted");
            inv.setContents(recipe.inputs());
            var spoof=ItemStack.of(Material.BOOK);
            spoof.editMeta(meta->meta.displayName(net.kyori.adventure.text.Component.text("Custom book")));
            inv.setItem(0,spoof);
            var before=inv.getContents();
            check(station.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(before,inv.getContents()), "Modified book consumed");
            inv.setContents(recipe.inputs());
            inv.setItem(2, template.asQuantity(template.getMaxStackSize()));
            before=inv.getContents();
            check(station.craft(table)==EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                    Arrays.equals(before,inv.getContents()), "Full output stack consumed ingredients");

            chestBlock.setType(Material.CHEST,false);
            var chests=new OutputChestSupport(addon,items);
            check(chests.markPlacedBlock(chestBlock,items.outputChest()),"Could not mark Output Chest");
            var destination=((Chest)chestBlock.getState()).getInventory();
            try {
                var routed=new EnhancedCraftingListener(items,logger,chests);
                inv.setContents(recipe.inputs());
                for(int i=0;i<destination.getSize();i++)destination.setItem(i,ItemStack.of(Material.DIRT,64));
                before=inv.getContents();
                check(routed.craft(table)==EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                        Arrays.equals(before,inv.getContents()),"Full Output Chest consumed inputs");
                destination.clear();
                check(routed.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        template.equals(destination.getItem(0)) &&
                        Arrays.stream(inv.getContents()).noneMatch(s->s!=null && !s.getType().isAir()),
                        "Native Output Chest routing failed");
            } finally {destination.clear();}
        } finally {
            inv.clear(); chestBlock.setType(Material.AIR,false);
            bottom.setType(Material.AIR,false); table.setType(Material.AIR,false);
        }

        var fixture=new Clicks(template);
        var listener=PortableCrafterListener.forValidation(items,p->{
            check(p==fixture.player,"Wrong menu owner");
            fixture.opens++;
        });
        var accepted=fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template);
        listener.onInteract(accepted);
        check(fixture.opens==1 && accepted.useItemInHand()==Event.Result.DENY &&
                fixture.hand.equals(template),"Authorized air click did not open without mutation");
        listener.onInteract(accepted);
        fixture.permission=false;
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template));
        fixture.permission=true;
        fixture.online=false;
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template));
        fixture.online=true;
        fixture.mode=GameMode.SPECTATOR;
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template));
        fixture.mode=GameMode.SURVIVAL;
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.OFF_HAND,template));
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_BLOCK,EquipmentSlot.HAND,template));
        listener.onInteract(fixture.click(Action.LEFT_CLICK_AIR,EquipmentSlot.HAND,template));
        var denied=fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template);
        denied.setUseItemInHand(Event.Result.DENY);
        listener.onInteract(denied);
        var fake=ItemStack.of(Material.PLAYER_HEAD);
        fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(key.toString()));
        fixture.hand=fake;
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,fake));
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template));
        check(fixture.opens==1,"Rejected, stale or counterfeit interaction opened menu");
        fixture.hand=template.clone();
        var nested=fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template);
        var outer=fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template);
        var recursive=PortableCrafterListener.forValidation(items,p->{
            fixture.opens++;
            listener.onInteract(nested);
            outer.setCancelled(false);
        });
        recursive.onInteract(outer);
        check(fixture.opens==2 && nested.useItemInHand()==Event.Result.DENY &&
                outer.useItemInHand()==Event.Result.DENY && fixture.hand.equals(template),
                "Nested menu opened or claimed cancellation lost");
        var fault=fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template);
        var throwing=PortableCrafterListener.forValidation(items,p->{
            fault.setCancelled(false);
            throw new IllegalStateException("Injected menu failure");
        });
        boolean threw=false;
        try { throwing.onInteract(fault); }
        catch (IllegalStateException expected) { threw=true; }
        check(threw && fault.useItemInHand()==Event.Result.DENY,
                "Menu failure must preserve cancellation");
        listener.onInteract(fixture.click(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,template));
        check(fixture.opens==3 && fixture.hand.equals(template),
                "Guard not released after menu callback failure");
        logger.info("SLIMEWORKS_NATIVE_PORTABLE_CRAFTER_PASS (registered item, recipe, native dispenser/backpressure, guarded menu dispatch and reentry)");
    }

    private static final class Clicks {
        ItemStack hand;
        int opens;
        boolean permission=true,online=true;
        GameMode mode=GameMode.SURVIVAL;
        final Player player;
        Clicks(ItemStack template) {
            hand=template.clone();
            var inventory=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->switch(method.getName()){
                        case "getItemInMainHand" -> hand.clone();
                        default -> throw new AssertionError("Unexpected inventory access: "+method.getName());
                    });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()){
                        case "getInventory" -> inventory;
                        case "getGameMode" -> mode;
                        case "isOnline" -> online;
                        case "hasPermission" -> permission;
                        default -> throw new AssertionError("Unexpected player access: "+method.getName());
                    });
        }
        PlayerInteractEvent click(Action action,EquipmentSlot slot,ItemStack item){
            var event=new PlayerInteractEvent(player,action,item.clone(),null,BlockFace.UP,slot);
            event.setUseItemInHand(Event.Result.DEFAULT);
            return event;
        }
    }

    private static void check(boolean valid,String message){if(!valid)throw new AssertionError(message);}
}
