package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Chest;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;
import static com.wickidcow.slimeworks.SingleInputMachine.Status.*;

final class JuicerNativeChecks {
    private JuicerNativeChecks() {}
    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var fence = world.getBlockAt(55, world.getMinHeight()+77,55);
        var bottom = fence.getRelative(BlockFace.DOWN);
        var glass = fence.getRelative(BlockFace.UP);
        var chest = bottom.getRelative(BlockFace.EAST);
        var west = bottom.getRelative(BlockFace.WEST);
        var fire = bottom.getRelative(BlockFace.DOWN);
        var brewer = fence.getRelative(BlockFace.NORTH);
        fence.setType(Material.NETHER_BRICK_FENCE,false);
        bottom.setType(Material.DISPENSER,false);
        var direction = (Directional) bottom.getBlockData();
        direction.setFacing(BlockFace.UP);
        bottom.setBlockData(direction,false);
        glass.setType(Material.GLASS,false);
        var inventory = ((Dispenser)bottom.getState()).getInventory();
        var support = new OutputChestSupport(addon,items);
        var local = new JuicerListener(items,null,logger);
        var routed = new JuicerListener(items,support,logger);
        try {
            check(JuicerListener.hasStructure(fence), "Complete Juicer not recognized");
            PoweredManualIsolationNativeChecks.expectEarlyOwnedRefusal(bottom,
                    () -> local.juice(fence), "Juicer");
            check(Bukkit.getPluginManager().getPermission("slimeworks.juicer.use") != null &&
                    Bukkit.getPluginManager().getPermission("slimeworks.juicer.use").getDefault() ==
                            org.bukkit.permissions.PermissionDefault.TRUE, "Juicer permission missing");
            for (var recipe : JuiceRecipes.values()) {
                var drink = items.juice(recipe);
                check(drink.getType()==Material.POTION && RebarItem.isRebarItem(drink,recipe.key()) &&
                        Key.key(recipe.key().toString()).equals(drink.getData(DataComponentTypes.ITEM_MODEL)) &&
                        drink.isSimilar(RebarRegistry.ITEMS.getOrThrow(recipe.key()).getOriginalTemplate()),
                        "Juice registry identity mismatch: "+recipe);
                var food = drink.getData(DataComponentTypes.FOOD);
                var consume = drink.getData(DataComponentTypes.CONSUMABLE);
                var remainder = drink.getData(DataComponentTypes.USE_REMAINDER);
                check(consume!=null && remainder!=null &&
                        remainder.transformInto().equals(ItemStack.of(Material.GLASS_BOTTLE)),
                        "Missing native drink or bottle remainder");
                if (recipe.golden()) {
                    check(food==null && consume.consumeEffects().size()==1 &&
                            consume.consumeEffects().getFirst().equals(
                                io.papermc.paper.datacomponent.item.consumable.ConsumeEffect.applyStatusEffects(
                                    List.of(new org.bukkit.potion.PotionEffect(
                                        org.bukkit.potion.PotionEffectType.ABSORPTION,400,0)),1.0f)),
                            "Golden juice effect mismatch");
                } else {
                    check(food!=null && food.nutrition()==6 && food.saturation()==3.6f &&
                            !food.canAlwaysEat() && consume.consumeEffects().isEmpty(), "Juice nutrition mismatch");
                }
                inventory.clear();
                inventory.setItem(4,recipe.ingredient());
                check(local.juice(fence)==CRAFTED && drink.equals(inventory.getItem(0)) &&
                        inventory.getItem(4)==null, "Wrong local juice or debit");
                check(local.juice(fence)==INPUT_MISSING && drink.equals(inventory.getItem(0)), "Juice replayed");
                inventory.clear();
                var fake = recipe.ingredient();
                fake.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:foreign_fruit"));
                inventory.setItem(0,fake);
                check(local.juice(fence)==INPUT_MISSING && fake.equals(inventory.getItem(0)), "Foreign fruit consumed");
                inventory.clear();
                for (int i=0;i<9;i++) inventory.setItem(i,ItemStack.of(Material.DIRT,64));
                inventory.setItem(0,recipe.ingredient().asQuantity(2));
                var before=copy(inventory.getContents());
                check(local.juice(fence)==OUTPUT_BLOCKED && Arrays.equals(before,inventory.getContents()),
                        "Full local output debited fruit");
            }
            inventory.clear();
            inventory.setItem(0,ItemStack.of(Material.APPLE));
            glass.setType(Material.AIR,false);
            check(local.juice(fence)==INVALID_INVENTORY && inventory.getItem(0).getType()==Material.APPLE,
                    "Missing glass accepted");
            glass.setType(Material.GLASS,false);
            direction.setFacing(BlockFace.NORTH);
            bottom.setBlockData(direction,false);
            check(!JuicerListener.hasStructure(fence),"Wrong orientation accepted");
            direction.setFacing(BlockFace.UP);
            bottom.setBlockData(direction,false);
            chest.setType(Material.NETHER_BRICKS,false);
            west.setType(Material.NETHER_BRICKS,false);
            fire.setType(Material.FIRE,false);
            check(SmelteryListener.hasStructure(fence) && !JuicerListener.hasStructure(fence),
                    "Overlapping Smeltery must retain priority");
            fire.setType(Material.AIR,false);
            west.setType(Material.AIR,false);
            chest.setType(Material.CHEST,false);
            check(support.markPlacedBlock(chest,items.outputChest()),"Could not mark juice destination");
            var output = ((Chest)chest.getState()).getInventory();
            for (var recipe : JuiceRecipes.values()) {
                inventory.clear(); output.clear();
                inventory.setItem(0,recipe.ingredient().asQuantity(2));
                for(int i=0;i<output.getSize();i++) output.setItem(i,ItemStack.of(Material.DIRT,64));
                var before=copy(inventory.getContents());
                var full=copy(output.getContents());
                check(routed.juice(fence)==OUTPUT_BLOCKED && Arrays.equals(before,inventory.getContents()) &&
                        Arrays.equals(full,output.getContents()),"Blocked routed juice changed inventory");
                output.clear();
                check(routed.juice(fence)==CRAFTED && routed.juice(fence)==CRAFTED && inventory.isEmpty(),
                        "Repeated routed juice debit incorrect");
                int count=0;
                for(var stack:output.getContents()) if(stack!=null && stack.isSimilar(items.juice(recipe))) count+=stack.getAmount();
                check(count==2,"Routed juice count incorrect");
            }
            output.clear(); inventory.clear();
            inventory.setItem(0,ItemStack.of(Material.APPLE,2));
            var allowed = player(true);
            var denied = click(allowed,fence,EquipmentSlot.HAND);
            denied.setUseInteractedBlock(Event.Result.DENY); routed.onInteract(denied);
            var itemDenied = click(allowed,fence,EquipmentSlot.HAND);
            itemDenied.setUseItemInHand(Event.Result.DENY); routed.onInteract(itemDenied);
            routed.onInteract(click(player(false),fence,EquipmentSlot.HAND));
            routed.onInteract(click(allowed,fence,EquipmentSlot.OFF_HAND));
            check(inventory.getItem(0).getAmount()==2 && output.isEmpty(), "Denied Juicer interaction crafted");
            routed.onInteract(click(allowed,fence,EquipmentSlot.HAND));
            check(inventory.getItem(0).getAmount()==1 && items.juice(JuiceRecipes.APPLE).equals(output.getItem(0)),
                    "Authorized Juicer click failed");
            brewer.setType(Material.BREWING_STAND,false);
            var brewInventory=((BrewingStand)brewer.getState()).getInventory();
            for (var recipe:JuiceRecipes.values()) {
                brewInventory.clear();
                brewInventory.setItem(1,items.juice(recipe));
                var event = new BrewEvent(brewer,brewInventory,List.of(ItemStack.of(Material.AIR),
                        ItemStack.of(Material.SPLASH_POTION),ItemStack.of(Material.AIR)),1);
                local.onBrew(event);
                check(event.isCancelled(),"Native juice could be brewed");
            }
            brewInventory.clear();
            brewInventory.setItem(1,ItemStack.of(Material.POTION));
            var ordinary = new BrewEvent(brewer,brewInventory,List.of(ItemStack.of(Material.AIR),
                    ItemStack.of(Material.SPLASH_POTION),ItemStack.of(Material.AIR)),1);
            local.onBrew(ordinary);
            check(!ordinary.isCancelled(),"Ordinary brewing blocked");
            output.clear(); brewInventory.clear();
        } finally {
            inventory.clear();
            if(chest.getState() instanceof Chest c)c.getInventory().clear();
            if(brewer.getState() instanceof BrewingStand b)b.getInventory().clear();
            for(var block:List.of(fence,bottom,glass,chest,west,fire,brewer))block.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_JUICER_PASS (six native drinks, exact local/routed debit, full destinations, structure, permissions and brew guard)");
    }
    private static Player player(boolean permission) {
        return (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},(self,method,args)->{
            if(method.getName().equals("hasPermission"))return permission;
            if(method.getName().equals("sendActionBar"))return null;
            throw new AssertionError("Unexpected player call: "+method.getName());
        });
    }
    private static PlayerInteractEvent click(Player player,org.bukkit.block.Block fence,EquipmentSlot hand) {
        var event=new PlayerInteractEvent(player,Action.RIGHT_CLICK_BLOCK,null,fence,BlockFace.UP,hand);
        event.setUseInteractedBlock(Event.Result.ALLOW);
        event.setUseItemInHand(Event.Result.ALLOW);
        return event;
    }
    private static ItemStack[] copy(ItemStack[] items) {
        return Arrays.stream(items).map(s->s==null?null:s.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean ok,String message) {if(!ok)throw new AssertionError(message);}
}
