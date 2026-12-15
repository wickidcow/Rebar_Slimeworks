package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.Map;
import java.util.logging.Logger;

/** Actual Paper dispenser/rebar recipe fixture; no connected player. */
final class CobaltPickaxeNativeChecks {
    private CobaltPickaxeNativeChecks() {}

    static void run(World world,SlimeworksItems items,JavaPlugin addon,Logger logger) {
        var id=new NamespacedKey("slimeworks","cobalt_pickaxe");
        var pickaxe=items.cobaltPickaxe();
        require(pickaxe.getType()==Material.IRON_PICKAXE &&
                pickaxe.getAmount()==1 && pickaxe.getMaxStackSize()==1 &&
                RebarItem.isRebarItem(pickaxe,id) &&
                Key.key(id.toString()).equals(pickaxe.getData(DataComponentTypes.ITEM_MODEL)) &&
                pickaxe.getEnchantments().equals(Map.of(Enchantment.EFFICIENCY,6,Enchantment.UNBREAKING,10)) &&
                Integer.valueOf(1).equals(pickaxe.getPersistentDataContainer().get(
                        new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER)),
                "Cobalt Pickaxe native schema/model/enchants are incorrect");
        var fake=ItemStack.of(Material.IRON_PICKAXE);
        fake.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:cobalt_pickaxe"));
        fake.addUnsafeEnchantment(Enchantment.EFFICIENCY,6);
        fake.addUnsafeEnchantment(Enchantment.UNBREAKING,10);
        require(!RebarItem.isRebarItem(fake,id),"Model-only pickaxe spoof passed native identity");

        var recipe=CobaltPickaxeRecipe.recipe(items);
        ItemStack cobalt=items.cobalt(),nickel=items.nickel();
        require(Arrays.equals(recipe.inputs(),new ItemStack[]{
                cobalt,cobalt,cobalt,null,nickel,null,null,nickel,null}),
                "Cobalt Pickaxe recipe grid changed");
        Block top=world.getBlockAt(81,world.getMinHeight()+96,101);
        Block base=top.getRelative(BlockFace.DOWN);
        Block north=base.getRelative(BlockFace.NORTH);
        require(top.getType().isAir() && base.getType().isAir() && north.getType().isAir(),
                "Cobalt native test cannot replace existing blocks");
        top.setType(Material.CRAFTING_TABLE,false);
        base.setType(Material.DISPENSER,false);
        var input=((Dispenser)base.getState()).getInventory();
        var station=new EnhancedCraftingListener(items,logger);
        try {
            input.setContents(recipe.inputs());
            require(station.craft(top)==EnhancedCraftingListener.Outcome.CRAFTED &&
                    count(input,pickaxe)==1 && occupied(input)==1,
                    "Local Cobalt craft failed one-item conservation");
            var after=snapshot(input);
            require(station.craft(top)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(after,snapshot(input)),"Local Cobalt craft replayed");
            input.setContents(recipe.inputs());
            input.setItem(0,ItemStack.of(Material.IRON_INGOT));
            refuse(station,top,input,"Plain iron instead of Cobalt");
            input.setContents(recipe.inputs());
            input.setItem(0,nickel);
            refuse(station,top,input,"Nickel swapped into Cobalt position");
            var renamed=cobalt.clone();
            renamed.editMeta(m->m.displayName(net.kyori.adventure.text.Component.text("Altered")));
            input.setContents(recipe.inputs());input.setItem(1,renamed);
            refuse(station,top,input,"Renamed Cobalt");
            var modelOnly=ItemStack.of(cobalt.getType());
            modelOnly.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:cobalt_ingot"));
            input.setContents(recipe.inputs());input.setItem(2,modelOnly);
            refuse(station,top,input,"Model-only Cobalt");
            var unknown=nickel.clone();
            unknown.editMeta(m->m.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
            input.setContents(recipe.inputs());input.setItem(4,unknown);
            refuse(station,top,input,"Unknown Nickel schema");
            input.setContents(recipe.inputs());input.setItem(7,ItemStack.of(Material.STICK));
            refuse(station,top,input,"Plain Stick handle");
            input.setContents(recipe.inputs());input.setItem(6,ItemStack.of(Material.DIRT));
            refuse(station,top,input,"Required-empty slot");

            north.setType(Material.CHEST,false);
            var output=((Chest)north.getState()).getInventory();
            try {
                var chests=new OutputChestSupport(addon,items);
                require(chests.markPlacedBlock(north,items.outputChest()),"Native Output Chest marker failed");
                var routed=new EnhancedCraftingListener(items,logger,chests);
                input.setContents(doubled(recipe.inputs()));
                for(int i=0;i<output.getSize();i++)output.setItem(i,ItemStack.of(Material.DIRT,64));
                var before=snapshot(input);
                var destination=snapshot(output);
                require(routed.craft(top)==EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                        Arrays.equals(before,snapshot(input)) &&
                        Arrays.equals(destination,snapshot(output)),
                        "Blocked Cobalt output debited ingredients");
                output.clear();
                require(routed.craft(top)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        Arrays.equals(recipe.inputs(),snapshot(input)) && count(output,pickaxe)==1,
                        "First routed Cobalt tool craft failed");
                require(routed.craft(top)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        input.isEmpty() && count(output,pickaxe)==2 && occupied(output)==2,
                        "Second nonstackable Cobalt output failed");
                require(routed.craft(top)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                        count(output,pickaxe)==2,"Exhausted routed Cobalt recipe replayed");
            } finally {
                output.clear();north.setType(Material.AIR,false);
            }
        } finally {
            input.clear();base.setType(Material.AIR,false);top.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_COBALT_PICKAXE_PASS (mapped schema, vanilla enchantments, exact grid, spoof refusal, routed backpressure, nonstackable output and replay)");
    }
    private static void refuse(EnhancedCraftingListener station,Block top,Inventory input,String detail) {
        var before=snapshot(input);
        require(station.craft(top)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                Arrays.equals(before,snapshot(input)),detail+" admitted");
    }
    private static ItemStack[] doubled(ItemStack[] input) {
        return Arrays.stream(input).map(x->x==null?null:x.asQuantity(2)).toArray(ItemStack[]::new);
    }
    private static ItemStack[] snapshot(Inventory input) {
        return Arrays.stream(input.getContents()).map(x->x==null?null:x.clone()).toArray(ItemStack[]::new);
    }
    private static int count(Inventory inv,ItemStack template) {
        return Arrays.stream(inv.getContents()).filter(x->x!=null && x.isSimilar(template))
                .mapToInt(ItemStack::getAmount).sum();
    }
    private static long occupied(Inventory input) {
        return Arrays.stream(input.getContents()).filter(x->x!=null&&!x.getType().isAir()).count();
    }
    private static void require(boolean valid,String detail) {
        if(!valid)throw new AssertionError(detail);
    }
}
