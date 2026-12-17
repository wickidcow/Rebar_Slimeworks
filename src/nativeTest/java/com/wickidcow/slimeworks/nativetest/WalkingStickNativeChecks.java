package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.WalkingStickRecipes;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.logging.Logger;

/** Disposable native server fixture; not packaged into the installable JAR. */
final class WalkingStickNativeChecks {
    private WalkingStickNativeChecks() {}
    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        Block table=world.getBlockAt(76,world.getMinHeight()+78,76);
        Block dispenser=table.getRelative(BlockFace.DOWN), chestBlock=dispenser.getRelative(BlockFace.NORTH);
        require(table.getType().isAir() && dispenser.getType().isAir() && chestBlock.getType().isAir(),
                "Walking stick fixture would replace existing blocks");
        var grandma=items.grandmasWalkingStick();
        var grandpa=items.grandpasWalkingStick();
        NamespacedKey grandmaId=new NamespacedKey("slimeworks","grandmas_walking_stick");
        NamespacedKey grandpaId=new NamespacedKey("slimeworks","grandpas_walking_stick");
        assertStick(grandma,grandmaId,2);
        assertStick(grandpa,grandpaId,5);
        require(!grandma.isSimilar(grandpa) && !RebarItem.isRebarItem(grandma,grandpaId)
                && !RebarItem.isRebarItem(grandpa,grandmaId),"Walking stick schema collision");
        var fake=ItemStack.of(Material.STICK);
        fake.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:grandpas_walking_stick"));
        fake.addUnsafeEnchantment(Enchantment.KNOCKBACK,5);
        require(!RebarItem.isRebarItem(fake,grandpaId),"Model-and-enchantment spoof passed");
        var recipes=WalkingStickRecipes.catalog(items);
        require(recipes.size()==2,"Expected two native starter weapon recipes");
        var oak=ItemStack.of(Material.OAK_LOG);
        var leather=ItemStack.of(Material.LEATHER);
        ItemStack[] expectedGrandma={null,oak,null,null,oak,null,null,oak,null};
        ItemStack[] expectedGrandpa={leather,oak,leather,null,oak,null,null,oak,null};
        require(Arrays.equals(recipes.get(0).inputs(),expectedGrandma)
                && Arrays.equals(recipes.get(1).inputs(),expectedGrandpa),"Documented 3x3 shape mismatch");
        table.setType(Material.CRAFTING_TABLE,false);
        dispenser.setType(Material.DISPENSER,false);
        var inv=((Dispenser)dispenser.getState()).getInventory();
        var station=new EnhancedCraftingListener(items,logger);
        try {
            for (var recipe:recipes) {
                inv.setContents(recipe.inputs());
                var output=recipe.output();
                require(station.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED
                        && output.equals(inv.getItem(0)) && count(inv,output)==1,
                        "Walking stick craft must produce exactly one native item");
                var after=snapshot(inv);
                require(station.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH
                        && Arrays.equals(after,snapshot(inv)),"Exhausted recipe duplicated output");
                inv.setContents(recipe.inputs());
                inv.setItem(4,ItemStack.of(Material.SPRUCE_LOG));
                assertRefused(station,table,inv,"Wrong wood");
                inv.setContents(recipe.inputs());
                var modified=ItemStack.of(Material.OAK_LOG);
                modified.editMeta(meta->meta.displayName(net.kyori.adventure.text.Component.text("Custom Log")));
                inv.setItem(4,modified);
                assertRefused(station,table,inv,"Renamed wood");
                inv.setContents(recipe.inputs());
                var visual=ItemStack.of(Material.OAK_LOG);
                visual.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:grandmas_walking_stick"));
                inv.setItem(4,visual);
                assertRefused(station,table,inv,"Model-only wood");
                if (recipe.id().contains("grandpas")) {
                    inv.setContents(recipe.inputs());inv.setItem(0,null);
                    assertRefused(station,table,inv,"Missing leather");
                    inv.setContents(recipe.inputs());inv.setItem(2,ItemStack.of(Material.RABBIT_HIDE));
                    assertRefused(station,table,inv,"Wrong leather");
                }
                inv.setContents(doubled(recipe.inputs()));
                require(station.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED
                        && count(inv,output)==1,"Stacked inputs must produce one output per click");
            }
            chestBlock.setType(Material.CHEST,false);
            var chest=((Chest)chestBlock.getState()).getInventory();
            try {
                var support=new OutputChestSupport(addon,items);
                require(support.markPlacedBlock(chestBlock,items.outputChest()),"Native Output Chest marker failed");
                var routed=new EnhancedCraftingListener(items,logger,support);
                for (var recipe:recipes) {
                    inv.setContents(doubled(recipe.inputs()));
                    for(int slot=0;slot<chest.getSize();slot++)chest.setItem(slot,ItemStack.of(Material.DIRT,64));
                    var before=snapshot(inv);
                    var dest=snapshot(chest);
                    require(routed.craft(table)==EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED
                            && Arrays.equals(before,snapshot(inv)) && Arrays.equals(dest,snapshot(chest)),
                            "Blocked weapon output debited input");
                    chest.clear();
                    require(routed.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED
                            && Arrays.equals(recipe.inputs(),snapshot(inv)) && count(chest,recipe.output())==1,
                            "First routed walking stick craft failed");
                    require(routed.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED
                            && inv.isEmpty() && count(chest,recipe.output())==2,
                            "Second routed walking stick craft failed");
                    require(routed.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH
                            && count(chest,recipe.output())==2,"Routed replay duplicated output");
                    chest.clear();
                }
            } finally {chest.clear();chestBlock.setType(Material.AIR,false);}
        } finally {
            inv.clear();dispenser.setType(Material.AIR,false);table.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_WALKING_STICKS_PASS (two native weapons, exact shapes, spoof refusal, blocked routing and replay)");
    }
    private static void assertStick(ItemStack item,NamespacedKey id,int knockback) {
        require(item.getType()==Material.STICK && item.getAmount()==1 && RebarItem.isRebarItem(item,id)
                && Key.key(id.toString()).equals(item.getData(DataComponentTypes.ITEM_MODEL))
                && item.getEnchantmentLevel(Enchantment.KNOCKBACK)==knockback && item.getEnchantments().size()==1
                && Integer.valueOf(1).equals(item.getPersistentDataContainer().get(
                new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER)),
                "Incorrect native walking stick: "+id);
    }
    private static void assertRefused(EnhancedCraftingListener station,Block table,Inventory inv,String detail) {
        var before=snapshot(inv);
        require(station.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH
                && Arrays.equals(before,snapshot(inv)),detail+" accepted in walking stick recipe");
    }
    private static int count(Inventory inv,ItemStack target) {
        return Arrays.stream(inv.getContents()).filter(s->s!=null&&s.isSimilar(target))
                .mapToInt(ItemStack::getAmount).sum();
    }
    private static ItemStack[] doubled(ItemStack[] grid) {
        return Arrays.stream(grid).map(s->s==null?null:s.asQuantity(2)).toArray(ItemStack[]::new);
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(s->s==null?null:s.clone()).toArray(ItemStack[]::new);
    }
    private static void require(boolean yes,String why) {if(!yes)throw new AssertionError(why);}
}
