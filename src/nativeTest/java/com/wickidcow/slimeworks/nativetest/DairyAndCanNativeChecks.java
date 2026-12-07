package com.wickidcow.slimeworks.nativetest;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

import static com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome.*;

final class DairyAndCanNativeChecks {
    private DairyAndCanNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var recipes = DairyAndCanRecipes.catalog(items);
        check(recipes.size() == 4, "Wrong dairy recipe count");
        var tin = items.ingot(MetalResource.TIN);
        var milk = ItemStack.of(Material.MILK_BUCKET);
        var bucket = ItemStack.of(Material.BUCKET);
        var cream = items.heavyCream();
        var salt = items.salt();
        ItemStack[][] grids = {
                {tin,tin,tin,tin,null,tin,tin,tin,tin},
                {milk,null,null,null,null,null,null,null,null},
                {milk,salt,null,null,null,null,null,null,null},
                {cream,salt,null,null,null,null,null,null,null}
        };
        ItemStack[] yields = {items.tinCan().asQuantity(8), cream.asQuantity(2), items.cheese(), items.butter()};
        String[] ids = {"can","heavy_cream","cheese","butter"};
        Material[] carriers = {Material.PLAYER_HEAD,Material.SNOWBALL,Material.PLAYER_HEAD,Material.PLAYER_HEAD};
        for(int i=0;i<4;i++) {
            var id = new NamespacedKey("slimeworks",ids[i]);
            check(recipes.get(i).id().equals("craft_"+ids[i]) &&
                    Arrays.equals(recipes.get(i).inputs(),grids[i]) && recipes.get(i).output().equals(yields[i]),
                    "Wrong dairy/can grid or yield");
            check(yields[i].getType()==carriers[i] && RebarItem.isRebarItem(yields[i],id) &&
                    Key.key(id.toString()).equals(yields[i].getData(DataComponentTypes.ITEM_MODEL)) &&
                    yields[i].isSimilar(RebarRegistry.ITEMS.getOrThrow(id).getOriginalTemplate()),
                    "Wrong dairy/can native identity");
        }

        var top = world.getBlockAt(55,world.getMinHeight()+77,55);
        var dispenser = top.getRelative(BlockFace.DOWN);
        var chest = dispenser.getRelative(BlockFace.EAST);
        top.setType(Material.CRAFTING_TABLE,false);
        dispenser.setType(Material.DISPENSER,false);
        Inventory inv=((Dispenser)dispenser.getState()).getInventory();
        var local=new EnhancedCraftingListener(items,logger);
        try {
            for (int i=0;i<4;i++) {
                inv.setContents(copy(grids[i]));
                check(local.craft(top)==CRAFTED,"Local recipe failed "+ids[i]);
                boolean dairy = i==1 || i==2;
                var expected = new ItemStack[9];
                if(dairy) {expected[0]=bucket; expected[1]=yields[i];}
                else expected[0]=yields[i];
                check(Arrays.equals(expected, inv.getContents()),"Wrong local output or container remainder");
                check(local.craft(top)==PATTERN_MISMATCH && Arrays.equals(expected,inv.getContents()),
                        "Exhausted recipe replayed");
                inv.setContents(copy(grids[i]));
                var spoof=ItemStack.of(grids[i][0].getType());
                spoof.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Foreign ingredient")));
                inv.setItem(0,spoof);
                var before=copy(inv.getContents());
                check(local.craft(top)==PATTERN_MISMATCH && Arrays.equals(before,inv.getContents()),"Spoof accepted");
            }

            inv.setContents(copy(grids[1]));
            inv.setItem(1,cream.asQuantity(cream.getMaxStackSize()));
            var before=copy(inv.getContents());
            check(local.craft(top)==OUTPUT_BLOCKED && Arrays.equals(before,inv.getContents()),
                    "Full cream stack consumed milk");
            inv.setContents(copy(grids[1]));
            inv.setItem(1,cream.asQuantity(2));
            check(local.craft(top)==CRAFTED && bucket.equals(inv.getItem(0)) &&
                    cream.asQuantity(4).equals(inv.getItem(1)), "Repeat cream stack or bucket incorrect");

            chest.setType(Material.CHEST,false);
            var chests=new OutputChestSupport(addon,items);
            check(chests.markPlacedBlock(chest,items.outputChest()),"Output Chest setup failed");
            Inventory output=((Chest)chest.getState()).getInventory();
            var routed=new EnhancedCraftingListener(items,logger,chests);
            try {
                for(int i=0;i<4;i++) {
                    inv.setContents(copy(grids[i]));
                    for(int slot=0;slot<output.getSize();slot++) output.setItem(slot,ItemStack.of(Material.DIRT,64));
                    before=copy(inv.getContents());
                    var outputBefore=copy(output.getContents());
                    check(routed.craft(top)==OUTPUT_BLOCKED && Arrays.equals(before,inv.getContents()) &&
                            Arrays.equals(outputBefore,output.getContents()),"Blocked routed dairy craft wrote state");
                    output.clear();
                    check(routed.craft(top)==CRAFTED && yields[i].equals(output.getItem(0)),"Routed yield mismatch");
                    var remaining=new ItemStack[9];
                    if(i==1||i==2)remaining[0]=bucket;
                    check(Arrays.equals(remaining,inv.getContents()),"Routed remainder mismatch");
                }
                // Use the actually crafted cream in the next recipe.
                inv.setContents(copy(grids[1]));output.clear();
                check(routed.craft(top)==CRAFTED,"Dependency cream craft");
                var crafted=output.getItem(0).clone();
                output.clear();inv.clear();
                inv.setItem(0,crafted);inv.setItem(1,salt.asQuantity(2));
                check(routed.craft(top)==CRAFTED && routed.craft(top)==CRAFTED && inv.isEmpty() &&
                        items.butter().asQuantity(2).equals(output.getItem(0)),"Actual cream -> butter progression");
            } finally {output.clear();}

            // Same real native dispenser and marked output chest; exercise
            // every new food, exact quantities, spoofing and backpressure.
            var jerkyRecipes = JerkyRecipes.catalog(items);
            check(jerkyRecipes.size() == 6, "Wrong jerky family size");
            var kinds = JerkyRecipes.Kind.values();
            Inventory jerkyOutput = ((Chest)chest.getState()).getInventory();
            var jerkyRouted = new EnhancedCraftingListener(items,logger,new OutputChestSupport(addon,items));
            try {
                for (int i=0; i<kinds.length; i++) {
                    var kind = kinds[i];
                    var recipe = jerkyRecipes.get(i);
                    ItemStack meat = ItemStack.of(kind.carrier());
                    ItemStack result = items.jerky(kind);
                    var id = new NamespacedKey("slimeworks",kind.id());
                    var food = result.getData(DataComponentTypes.FOOD);
                    check(result.getType()==kind.carrier() && RebarItem.isRebarItem(result,id) &&
                            Key.key(id.toString()).equals(result.getData(DataComponentTypes.ITEM_MODEL)) &&
                            result.isSimilar(RebarRegistry.ITEMS.getOrThrow(id).getOriginalTemplate()),
                            "Wrong native jerky identity");
                    check(food != null && food.nutrition()==meat.getData(DataComponentTypes.FOOD).nutrition() &&
                            food.saturation()==20.0f && food.canAlwaysEat() &&
                            java.util.Objects.equals(meat.getData(DataComponentTypes.CONSUMABLE),
                                    result.getData(DataComponentTypes.CONSUMABLE)),
                            "Jerky must use normal native consumption with increased saturation");
                    var grid = new ItemStack[]{salt,meat,null,null,null,null,null,null,null};
                    check(recipe.id().equals("craft_"+kind.id()) && Arrays.equals(grid,recipe.inputs()) &&
                            result.equals(recipe.output()),"Wrong jerky grid or output");
                    inv.setContents(copy(grid));
                    check(local.craft(top)==CRAFTED && result.equals(inv.getItem(0)) &&
                            Arrays.stream(inv.getContents()).filter(java.util.Objects::nonNull).count()==1,
                            "Local jerky debit or yield incorrect");
                    check(local.craft(top)==PATTERN_MISMATCH,"Jerky output used as vanilla input");
                    inv.setContents(copy(grid));
                    inv.setItem(0,ItemStack.of(Material.SUGAR));
                    var spoofed = copy(inv.getContents());
                    check(local.craft(top)==PATTERN_MISMATCH && Arrays.equals(spoofed,inv.getContents()),
                            "Plain sugar accepted as salt");
                    inv.setContents(copy(grid)); inv.setItem(1,result);
                    var recycled = copy(inv.getContents());
                    check(local.craft(top)==PATTERN_MISMATCH && Arrays.equals(recycled,inv.getContents()),
                            "Native jerky accepted as plain meat");
                    inv.setContents(copy(grid));
                    for(int slot=0;slot<jerkyOutput.getSize();slot++) jerkyOutput.setItem(slot,ItemStack.of(Material.DIRT,64));
                    var debitBefore = copy(inv.getContents());
                    var outputBefore = copy(jerkyOutput.getContents());
                    check(jerkyRouted.craft(top)==OUTPUT_BLOCKED && Arrays.equals(debitBefore,inv.getContents()) &&
                            Arrays.equals(outputBefore,jerkyOutput.getContents()),"Blocked jerky output consumed ingredients");
                    jerkyOutput.clear();
                    inv.setItem(0,salt.asQuantity(2)); inv.setItem(1,meat.asQuantity(2));
                    check(jerkyRouted.craft(top)==CRAFTED && jerkyRouted.craft(top)==CRAFTED && inv.isEmpty() &&
                            result.asQuantity(2).equals(jerkyOutput.getItem(0)), "Repeated jerky output or exact debit failed");
                }
            } finally { jerkyOutput.clear(); }

            var guard = new HeavyCreamGuard();
            Player player = (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)-> { throw new AssertionError("Unexpected player access "+method.getName()); });
            Projectile projectile = (Projectile)Proxy.newProxyInstance(Projectile.class.getClassLoader(),
                    new Class<?>[]{Projectile.class},(self,method,args)-> { throw new AssertionError("Unexpected projectile access"); });
            for (var item : List.of(cream, ItemStack.of(Material.SNOWBALL))) {
                boolean nativeCream = item.isSimilar(cream);
                for(var hand : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
                    var click = new PlayerInteractEvent(player,Action.RIGHT_CLICK_AIR,item.clone(),null,BlockFace.UP,hand);
                    click.setUseItemInHand(Event.Result.DEFAULT);
                    guard.onInteract(click);
                    check((click.useItemInHand()==Event.Result.DENY)==nativeCream,"Wrong cream hand guard");
                }
                var launch=new PlayerLaunchProjectileEvent(player,item.clone(),projectile);
                guard.onLaunch(launch);
                check(launch.isCancelled()==nativeCream,"Wrong cream launch guard");
                var dispense=new BlockDispenseEvent(dispenser,item.clone(),new Vector());
                guard.onDispense(dispense);
                check(dispense.isCancelled()==nativeCream,"Wrong cream dispenser guard");
            }
            inv.clear();
            dispenser.setType(Material.DROPPER,false);
            var drop=new BlockDispenseEvent(dispenser,cream.clone(),new Vector());
            guard.onDispense(drop);
            check(!drop.isCancelled(),"Ordinary dropper transport blocked");
        } finally {
            if(dispenser.getType()==Material.DISPENSER) inv.clear();
            chest.setType(Material.AIR,false);dispenser.setType(Material.AIR,false);top.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_DAIRY_CAN_PASS (4 dairy/can and 6 jerky recipes, food components, exact buckets, local/routed capacity, dependency and projectile guards)");
    }
    private static ItemStack[] copy(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(s->s==null?null:s.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid,String message) {if(!valid)throw new AssertionError(message);}
}
