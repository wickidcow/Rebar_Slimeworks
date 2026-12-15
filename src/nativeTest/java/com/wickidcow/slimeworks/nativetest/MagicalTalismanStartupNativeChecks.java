package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
import com.wickidcow.slimeworks.MagicWorkbenchRecipes;
import com.wickidcow.slimeworks.MagicianTalismanListener;
import com.wickidcow.slimeworks.WiseTalismanListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class MagicalTalismanStartupNativeChecks {
    private MagicalTalismanStartupNativeChecks() {}

    static void verifyStartup(JavaPlugin addon,boolean enabled) {
        check(addon!=null && addon.isEnabled(),"Expected installed Slimeworks");
        var items=new SlimeworksItems(addon);
        check(items.magicianWiseTalismansEnabled()==enabled,"Wrong Magician/Wise setting");
        var ids=List.of(MagicianTalismanListener.ORDINARY,MagicianTalismanListener.ENDER,
                WiseTalismanListener.ORDINARY,WiseTalismanListener.ENDER);
        var keys=RebarRegistry.ITEMS.getKeys();
        for(var id:ids) check(keys.contains(id)==enabled,"Wrong registry admission: "+id);
        var magician=Arrays.stream(EnchantItemEvent.getHandlerList().getRegisteredListeners())
                .filter(l->l.getPlugin()==addon && l.getListener() instanceof MagicianTalismanListener).toList();
        var wise=Arrays.stream(PlayerExpChangeEvent.getHandlerList().getRegisteredListeners())
                .filter(l->l.getPlugin()==addon && l.getListener() instanceof WiseTalismanListener).toList();
        check(magician.size()==(enabled?1:0) && wise.size()==(enabled?1:0),"Wrong installed handler count");
        if(enabled) check(magician.getFirst().getPriority()==EventPriority.HIGHEST &&
                wise.getFirst().getPriority()==EventPriority.HIGHEST,"Wrong installed priority");
        for(var name:List.of(MagicianTalismanListener.PERMISSION,WiseTalismanListener.PERMISSION)) {
            var permission=Bukkit.getPluginManager().getPermission(name);
            check(permission!=null && permission.getDefault()==org.bukkit.permissions.PermissionDefault.FALSE,
                    "Expected explicit permission: "+name);
        }
        var roots=RebarGuide.getRootPage().getButtons().stream()
                .filter(PageButton.class::isInstance).map(PageButton.class::cast)
                .filter(b->b.getPage().getKey().getNamespace().equals("slimeworks")).toList();
        check(roots.size()==1,"Expected one Slimeworks guide root");
        var core=page(roots.getFirst().getPage(),0);
        var station=page(page(core,2),11);
        var catalog=((PageButton)station.getGui(null).getItem(4,4)).getPage();
        int baseRecipe=26+(items.anvilTalismansEnabled()?2:0);
        int baseTier=7+(items.anvilTalismansEnabled()?1:0);
        check(buttons(catalog).size()==baseRecipe+12+(enabled?4:0)+(items.minerTalismansEnabled()?2:0)+(items.remainingTalismansEnabled()?11:0),"Wrong installed Magic Workbench catalog size");
        for(int tier=0;tier<2;tier++) {
            var category=page(core,14+tier);
            check(buttons(category).size()==baseTier+(enabled?2:0)+(items.minerTalismansEnabled()?1:0)+(items.remainingTalismansEnabled()?5:0),"Wrong installed tier size");
            for(int family=0;family<2;family++) {
                var id=ids.get(2*family+tier);
                var key=new NamespacedKey("slimeworks","craft_"+id.getKey());
                check(buttons(catalog).stream().filter(b->b.getPage().getKey().equals(key)).count()==(enabled?1:0) &&
                        buttons(category).stream().filter(b->b.getPage().getKey().equals(key)).count()==(enabled?1:0),
                        "Unexpected guide entry: "+key);
                if(enabled) {
                    var entry=page(category,baseTier+family);
                    check(entry==page(catalog,baseRecipe+2*family+tier) && entry.getKey().equals(key) &&
                            entry.getGui(null).getItem(7,5) instanceof PageButton stationLink &&
                            stationLink.getPage()==station,"Recipe pages not shared with station");
                }
            }
        }
        check(MagicWorkbenchRecipes.catalog(items).stream().filter(recipe->ids.stream()
                .anyMatch(id->recipe.id().equals("craft_"+id.getKey()))).count()==(enabled?4:0),
                "Recipe exposure did not match startup setting");
        addon.getLogger().info(enabled?"SLIMEWORKS_NATIVE_MAGICIAN_WISE_ENABLED_PASS":
                "SLIMEWORKS_NATIVE_MAGICIAN_WISE_DISABLED_PASS");
    }

    static void verifyOptInCrafts(JavaPlugin addon,Logger logger) throws Exception {
        var items=new SlimeworksItems(addon);
        check(items.magicianWiseTalismansEnabled(),"Expected opt-in");
        var registered=HandlerList.getRegisteredListeners(addon).stream()
                .map(RegisteredListener::getListener).distinct().toList();
        var stations=registered.stream().filter(EnhancedCraftingListener.class::isInstance)
                .map(EnhancedCraftingListener.class::cast).toList();
        var chests=registered.stream().filter(OutputChestSupport.class::isInstance)
                .map(OutputChestSupport.class::cast).toList();
        check(stations.size()==1 && chests.size()==1,"Expected installed workbench and output chest");
        var station=stations.getFirst();
        var recipes=MagicWorkbenchRecipes.catalog(items);
        int index=26+(items.anvilTalismansEnabled()?2:0);
        var magician=recipes.get(index);
        var enderMagician=recipes.get(index+1);
        var wise=recipes.get(index+2);
        var enderWise=recipes.get(index+3);
        var e3=items.lump(true,3);var m3=items.lump(false,3);
        var glass=items.magicalGlass();var flask=items.flaskOfKnowledge();
        var tableItem=ItemStack.of(Material.ENCHANTING_TABLE);
        var common=items.commonTalisman();
        var mag=items.magicianTalismanTemplate();var xp=items.wiseTalismanTemplate();
        assertGrid(magician,MagicianTalismanListener.ORDINARY,mag,
                e3,tableItem,e3,null,common,null,e3,tableItem,e3);
        assertGrid(enderMagician,MagicianTalismanListener.ENDER,items.enderMagicianTalismanTemplate(),
                e3,null,e3,null,mag,null,e3,null,e3);
        assertGrid(wise,WiseTalismanListener.ORDINARY,xp,m3,glass,m3,flask,mag,flask,m3,glass,m3);
        assertGrid(enderWise,WiseTalismanListener.ENDER,items.enderWiseTalismanTemplate(),
                e3,null,e3,null,xp,null,e3,null,e3);
        var world=Bukkit.getWorlds().getFirst();
        var table=world.getBlockAt(48,world.getMinHeight()+115,40);
        var shelf=table.getRelative(BlockFace.WEST);
        var dispenser=table.getRelative(BlockFace.EAST);
        var chest=dispenser.getRelative(BlockFace.EAST);
        for(var block:List.of(table,shelf,dispenser,chest))
            check(block.getType().isAir(),"Fixture would overwrite block: "+block.getLocation());
        ItemStack craftedMagician,craftedWise,craftedEnderMagician,craftedEnderWise;
        try {
            table.setType(Material.CRAFTING_TABLE,false);
            shelf.setType(Material.BOOKSHELF,false);
            dispenser.setType(Material.DISPENSER,false);
            Inventory input=((Dispenser)dispenser.getState()).getInventory();
            // Full-grid Wise with two of every ingredient leaves no result slot.
            // Verify zero mutation, not merely failure of recipe recognition.
            input.setContents(Arrays.stream(wise.inputs()).map(stack->stack.asQuantity(2))
                    .toArray(ItemStack[]::new));
            var before=snapshot(input);
            check(station.craftMagic(table)==Outcome.OUTPUT_BLOCKED && Arrays.equals(before,snapshot(input)),
                    "Full Wise grid consumed inputs");
            for(var invalid:List.of(ItemStack.of(Material.EMERALD),common,items.enderMagicianTalismanTemplate())) {
                var grid=wise.inputs();grid[4]=invalid;input.setContents(grid);before=snapshot(input);
                check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(input)),
                        "Wrong Wise prerequisite admitted");
            }
            var fake=ItemStack.of(Material.EMERALD);
            fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(MagicianTalismanListener.ORDINARY.toString()));
            var future=mag.clone();
            future.editMeta(meta->meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
            for(var invalid:List.of(fake,future)) {
                var grid=wise.inputs();grid[4]=invalid;input.setContents(grid);before=snapshot(input);
                check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(input)),
                        "Counterfeit Wise prerequisite admitted");
            }
            // The full progression uses the actual preceding craft result each time.
            craftedMagician=localMagician(station,table,input,recipes.getFirst(),magician);
            var forWise=localMagician(station,table,input,recipes.getFirst(),magician);
            var wiseGrid=wise.inputs();wiseGrid[4]=forWise;
            craftedWise=local(station,table,input,wiseGrid,wise.output());
            var forEnderMagician=localMagician(station,table,input,recipes.getFirst(),magician);
            var forEnderWise=localMagician(station,table,input,recipes.getFirst(),magician);
            var secondWiseGrid=wise.inputs();secondWiseGrid[4]=forEnderWise;
            var wisePrerequisite=local(station,table,input,secondWiseGrid,wise.output());

            // The shared Tier II shape must discriminate the exact two
            // genuine tier-I identities; malformed and already upgraded
            // centers never craft. Both upgrades route to the native chest.
            chest.setType(Material.CHEST,false);
            check(chests.getFirst().markPlacedBlock(chest,items.outputChest()),"Output Chest marker failed");
            Inventory output=((Chest)chest.getState()).getInventory();
            var magGrid=enderMagician.inputs();magGrid[4]=forEnderMagician;
            var xpGrid=enderWise.inputs();xpGrid[4]=wisePrerequisite;
            for(var invalid:List.of(fake,future,items.enderMagicianTalismanTemplate(),items.enderWiseTalismanTemplate())) {
                var grid=enderMagician.inputs();grid[4]=invalid;input.setContents(grid);
                before=snapshot(input);var dest=snapshot(output);
                check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(input)) &&
                        Arrays.equals(dest,snapshot(output)),"Invalid upgrade center admitted");
            }
            for(int family=0;family<2;family++) {
                var grid=family==0?magGrid:xpGrid;
                input.setContents(grid);
                for(int slot=0;slot<output.getSize();slot++) output.setItem(slot,ItemStack.of(Material.DIRT,64));
                before=snapshot(input);var dest=snapshot(output);
                check(station.craftMagic(table)==Outcome.OUTPUT_BLOCKED && Arrays.equals(before,snapshot(input)) &&
                        Arrays.equals(dest,snapshot(output)),"Blocked upgrade debited an inventory");
                output.clear();
            }
            craftedEnderMagician=routed(station,table,input,output,magGrid,enderMagician.output());
            craftedEnderWise=routed(station,table,input,output,xpGrid,enderWise.output());
        } finally {
            if(dispenser.getState() instanceof Dispenser tile) tile.getInventory().clear();
            if(chest.getState() instanceof Chest tile) tile.getInventory().clear();
            chest.setType(Material.AIR,false);dispenser.setType(Material.AIR,false);
            shelf.setType(Material.AIR,false);table.setType(Material.AIR,false);
        }
        MagicianTalismanNativeChecks.verifyInstalledUse(addon,items,craftedMagician,craftedEnderMagician,logger);
        WiseTalismanAdmissionNativeChecks.verifyInstalledUse(addon,items,craftedWise,craftedEnderWise,logger);
        logger.info("SLIMEWORKS_NATIVE_MAGICIAN_WISE_OPT_IN_PASS (installed guide, four exact recipes, actual crafted progression, blocked/routed outputs, handler denial and positive seams)");
    }

    private static ItemStack localMagician(EnhancedCraftingListener station,Block table,Inventory input,
                                          Recipe common,Recipe magician) {
        var prerequisite=local(station,table,input,common.inputs(),common.output());
        var grid=magician.inputs();grid[4]=prerequisite;
        return local(station,table,input,grid,magician.output());
    }

    private static ItemStack local(EnhancedCraftingListener station,Block table,Inventory input,
                                   ItemStack[] grid,ItemStack expected) {
        input.setContents(grid);
        check(station.craftMagic(table)==Outcome.CRAFTED && expected.equals(input.getItem(0)),
                "Local progression craft failed: "+expected.getType());
        for(int slot=1;slot<9;slot++) check(input.getItem(slot)==null,"Local craft left input");
        var result=input.getItem(0).clone();
        check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && result.equals(input.getItem(0)),
                "Local craft replay");
        return result;
    }

    private static ItemStack routed(EnhancedCraftingListener station,Block table,Inventory input,Inventory output,
                                    ItemStack[] grid,ItemStack expected) {
        output.clear();input.setContents(grid);
        check(station.craftMagic(table)==Outcome.CRAFTED && input.isEmpty() &&
                expected.equals(output.getItem(0)),"Routed upgrade failed");
        for(int slot=1;slot<output.getSize();slot++) check(output.getItem(slot)==null,"Unexpected additional output");
        var result=output.getItem(0).clone();
        check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && result.equals(output.getItem(0)),
                "Routed upgrade replay");
        output.clear();return result;
    }

    private static void assertGrid(Recipe recipe,NamespacedKey id,ItemStack output,ItemStack... grid) {
        check(recipe.id().equals("craft_"+id.getKey()) && recipe.output().equals(output) &&
                Arrays.equals(recipe.inputs(),grid) && RebarItem.isRebarItem(output,id) &&
                Key.key(id.toString()).equals(output.getData(DataComponentTypes.ITEM_MODEL)),"Wrong recipe: "+id);
    }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(item->item==null?null:item.clone()).toArray(ItemStack[]::new);
    }
    private static List<PageButton> buttons(GuidePage page) {
        return ((SimpleStaticGuidePage)page).getButtons().stream().filter(PageButton.class::isInstance)
                .map(PageButton.class::cast).toList();
    }
    private static GuidePage page(GuidePage parent,int index) {return buttons(parent).get(index).getPage();}
    private static void check(boolean ok,String message) {if(!ok) throw new AssertionError(message);}
}
