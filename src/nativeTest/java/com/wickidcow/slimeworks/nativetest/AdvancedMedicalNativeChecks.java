package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

import static com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome.*;

final class AdvancedMedicalNativeChecks {
    private AdvancedMedicalNativeChecks() {}
    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var recipes = AdvancedMedicalRecipes.catalog(items);
        var vitamins = items.vitamins();
        var medicine = items.medicine();
        check(recipes.size()==2 && medicine.getMaxStackSize()==1, "Expected two medical recipes and one-item medicine stack");
        check(Arrays.equals(recipes.get(0).inputs(), new ItemStack[]{items.tinCan(),ItemStack.of(Material.APPLE),
                ItemStack.of(Material.RED_MUSHROOM),ItemStack.of(Material.SUGAR),null,null,null,null,null}) &&
                recipes.get(0).output().equals(vitamins), "Vitamins grid");
        check(Arrays.equals(recipes.get(1).inputs(), new ItemStack[]{vitamins,ItemStack.of(Material.GLASS_BOTTLE),
                items.heavyCream(),null,null,null,null,null,null}) &&
                recipes.get(1).output().equals(medicine), "Medicine grid");
        for (var item : List.of(vitamins, medicine)) {
            var id = new NamespacedKey("slimeworks", item==vitamins ? "vitamins" : "medicine");
            check(RebarItem.isRebarItem(item,id) && Key.key(id.toString()).equals(item.getData(DataComponentTypes.ITEM_MODEL))
                    && item.isSimilar(RebarRegistry.ITEMS.getOrThrow(id).getOriginalTemplate()), "Wrong medical item identity");
        }
        check(vitamins.getType()==Material.NETHER_WART && medicine.getType()==Material.POTION &&
                medicine.getData(DataComponentTypes.CONSUMABLE)!=null, "Wrong medical carriers");

        var top=world.getBlockAt(54,world.getMinHeight()+78,54);
        var bottom=top.getRelative(BlockFace.DOWN);
        var chest=bottom.getRelative(BlockFace.EAST);
        var brew=top.getRelative(BlockFace.WEST);
        top.setType(Material.CRAFTING_TABLE,false);
        bottom.setType(Material.DISPENSER,false);
        Inventory inv=((Dispenser)bottom.getState()).getInventory();
        var local=new EnhancedCraftingListener(items,logger);
        try {
            for (var recipe:recipes) {
                inv.setContents(recipe.inputs());
                check(local.craft(top)==CRAFTED && inv.getItem(0).equals(recipe.output()), "Local medical craft");
                check(local.craft(top)==PATTERN_MISMATCH, "Medical recipe replay");
                inv.setContents(recipe.inputs());
                var fake=ItemStack.of(recipe.inputs()[0].getType());
                fake.setData(DataComponentTypes.ITEM_MODEL,recipe.inputs()[0].getData(DataComponentTypes.ITEM_MODEL));
                inv.setItem(0,fake);
                var before=copy(inv.getContents());
                check(local.craft(top)==PATTERN_MISMATCH && Arrays.equals(before,inv.getContents()), "Model-only ingredient accepted");
                inv.setContents(recipe.inputs());
                inv.setItem(4,recipe.output().asQuantity(recipe.output().getMaxStackSize()));
                before=copy(inv.getContents());
                check(local.craft(top)==OUTPUT_BLOCKED && Arrays.equals(before,inv.getContents()), "Full output consumed inputs");
            }

            chest.setType(Material.CHEST,false);
            var chests=new OutputChestSupport(addon,items);
            check(chests.markPlacedBlock(chest,items.outputChest()),"Output Chest setup");
            var out=((Chest)chest.getState()).getInventory();
            var routed=new EnhancedCraftingListener(items,logger,chests);
            try {
                for (var recipe:recipes) {
                    inv.setContents(recipe.inputs());
                    for(int i=0;i<out.getSize();i++)out.setItem(i,ItemStack.of(Material.DIRT,64));
                    var before=copy(inv.getContents());
                    var outBefore=copy(out.getContents());
                    check(routed.craft(top)==OUTPUT_BLOCKED && Arrays.equals(before,inv.getContents()) &&
                            Arrays.equals(outBefore,out.getContents()), "Routed medical backpressure");
                    out.clear();
                    check(routed.craft(top)==CRAFTED && inv.isEmpty() && recipe.output().equals(out.getItem(0)),
                            "Routed medical result");
                }
                // Follow genuinely crafted Tin Can -> Vitamins -> Medicine, and
                // actual dairy output, not only freshly generated templates.
                var canRecipe=DairyAndCanRecipes.catalog(items).getFirst();
                inv.setContents(canRecipe.inputs());out.clear();
                check(routed.craft(top)==CRAFTED && out.getItem(0).equals(items.tinCan().asQuantity(8)), "Tin Can chain");
                var craftedCan=out.getItem(0).asQuantity(1);
                var creamRecipe=DairyAndCanRecipes.catalog(items).get(1);
                inv.setContents(creamRecipe.inputs());out.clear();
                check(routed.craft(top)==CRAFTED && inv.getItem(0).equals(ItemStack.of(Material.BUCKET)), "Cream chain");
                var craftedCream=out.getItem(0).asQuantity(1);
                var vgrid=recipes.get(0).inputs();vgrid[0]=craftedCan;
                inv.setContents(vgrid);out.clear();
                check(routed.craft(top)==CRAFTED && vitamins.equals(out.getItem(0)), "Vitamins chain");
                var mgrid=recipes.get(1).inputs();mgrid[0]=out.getItem(0).clone();mgrid[2]=craftedCream;
                inv.setContents(mgrid);out.clear();
                check(routed.craft(top)==CRAFTED && medicine.equals(out.getItem(0)) && inv.isEmpty(), "Medicine chain");
            } finally {out.clear();}

            brew.setType(Material.BREWING_STAND,false);
            var brewer=((BrewingStand)brew.getState()).getInventory();
            var guard=new MedicalSupplyListener(items,logger);
            try {
                brewer.setItem(0,medicine);
                var medicineBrew=new BrewEvent(brew,brewer,List.of(),10);
                guard.onBrew(medicineBrew);
                check(medicineBrew.isCancelled(), "Medicine brewing not blocked");
                brewer.clear();
                brewer.setItem(3,vitamins);
                var vitaminsBrew=new BrewEvent(brew,brewer,List.of(),10);
                guard.onBrew(vitaminsBrew);
                check(vitaminsBrew.isCancelled(), "Vitamins used as vanilla brewing reagent");
                brewer.setItem(3,ItemStack.of(Material.NETHER_WART));
                var plainBrew=new BrewEvent(brew,brewer,List.of(),10);
                guard.onBrew(plainBrew);
                check(!plainBrew.isCancelled(), "Ordinary brewing blocked");
            } finally {brewer.clear();}
        } finally {
            inv.clear();brew.setType(Material.AIR,false);chest.setType(Material.AIR,false);
            bottom.setType(Material.AIR,false);top.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_ADVANCED_MEDICAL_PASS (native IDs, dependency progression, capacity and brewing guards)");
    }
    private static ItemStack[] copy(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(s->s==null?null:s.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid,String message) {if(!valid)throw new AssertionError(message);}
}
