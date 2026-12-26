package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
import com.wickidcow.slimeworks.MagicWorkbenchRecipes;
import com.wickidcow.slimeworks.MinerTalismanListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class MinerTalismanStartupNativeChecks {
    private MinerTalismanStartupNativeChecks() {}
    static void verifyStartup(JavaPlugin addon,boolean enabled) {
        var items=new SlimeworksItems(addon);
        check(items.minerTalismansEnabled()==enabled,"Wrong Miner setting");
        var ids=List.of(MinerTalismanListener.ORDINARY,MinerTalismanListener.ENDER);
        for(var id:ids) check(RebarRegistry.ITEMS.getKeys().contains(id)==enabled,"Wrong Miner registry: "+id);
        var handlers=Arrays.stream(BlockDropItemEvent.getHandlerList().getRegisteredListeners())
                .filter(l->l.getPlugin()==addon && l.getListener() instanceof MinerTalismanListener).toList();
        check(handlers.size()==(enabled?1:0),"Wrong Miner handler count");
        if(enabled) check(handlers.getFirst().getPriority()==EventPriority.HIGHEST,"Wrong Miner priority");
        var permission=Bukkit.getPluginManager().getPermission(MinerTalismanListener.PERMISSION);
        check(permission!=null && permission.getDefault()==org.bukkit.permissions.PermissionDefault.FALSE,"Wrong Miner permission");
        var roots=RebarGuide.getRootPage().getButtons().stream().filter(PageButton.class::isInstance)
                .map(PageButton.class::cast).filter(x->x.getPage().getKey().getNamespace().equals("slimeworks")).toList();
        check(roots.size()==1,"Wrong guide root");
        var core=page(roots.getFirst().getPage(),0);
        var station=page(page(core,2),11);
        var catalog=((PageButton)station.getGui(null).getItem(4,4)).getPage();
        int base=26+(items.anvilTalismansEnabled()?2:0)+(items.magicianWiseTalismansEnabled()?4:0);
        int tierBase=7+(items.anvilTalismansEnabled()?1:0)+(items.magicianWiseTalismansEnabled()?2:0);
        check(buttons(catalog).size()==base+12+(enabled?2:0)+(items.remainingTalismansEnabled()?11:0),"Wrong recipe count");
        for(int tier=0;tier<2;tier++) {
            var category=page(core,14+tier);
            var key=new NamespacedKey("slimeworks","craft_"+ids.get(tier).getKey());
            check(buttons(category).size()==tierBase+(enabled?1:0)+(items.remainingTalismansEnabled()?5:0),"Wrong tier count");
            check(buttons(category).stream().filter(x->x.getPage().getKey().equals(key)).count()==(enabled?1:0) &&
                    buttons(catalog).stream().filter(x->x.getPage().getKey().equals(key)).count()==(enabled?1:0),"Wrong guide admission");
            if(enabled) {
                var entry=page(category,tierBase);
                check(entry==page(catalog,base+tier) && entry.getGui(null).getItem(7,5) instanceof PageButton link &&
                        link.getPage()==station,"Missing shared recipe/station link");
            }
        }
        check(MagicWorkbenchRecipes.catalog(items).stream().filter(x->ids.stream()
                .anyMatch(id->x.id().equals("craft_"+id.getKey()))).count()==(enabled?2:0),"Wrong recipe admission");
        addon.getLogger().info(enabled?"SLIMEWORKS_NATIVE_MINER_ENABLED_PASS":"SLIMEWORKS_NATIVE_MINER_DISABLED_PASS");
    }
    static void verifyOptInCrafts(JavaPlugin addon,Logger logger) throws Exception {
        var items=new SlimeworksItems(addon);
        var registered=HandlerList.getRegisteredListeners(addon).stream().map(RegisteredListener::getListener).distinct().toList();
        var station=registered.stream().filter(EnhancedCraftingListener.class::isInstance)
                .map(EnhancedCraftingListener.class::cast).findFirst().orElseThrow();
        var chests=registered.stream().filter(OutputChestSupport.class::isInstance)
                .map(OutputChestSupport.class::cast).findFirst().orElseThrow();
        var recipes=MagicWorkbenchRecipes.catalog(items);
        var first=recipes.stream().filter(x->x.id().equals("craft_miner_talisman")).findFirst().orElseThrow();
        var upgrade=recipes.stream().filter(x->x.id().equals("craft_ender_miner_talisman")).findFirst().orElseThrow();
        var m=items.lump(false,3);var e=items.lump(true,3);
        check(Arrays.equals(first.inputs(),new ItemStack[]{m,items.syntheticSapphire(),m,null,items.commonTalisman(),null,m,items.siftedOre(),m})
                && Arrays.equals(upgrade.inputs(),new ItemStack[]{e,null,e,null,items.minerTalismanTemplate(),null,e,null,e}),"Wrong exact Miner grids");
        check(first.output().equals(items.minerTalismanTemplate()) && upgrade.output().equals(items.enderMinerTalismanTemplate()) &&
                RebarItem.isRebarItem(first.output(),MinerTalismanListener.ORDINARY) &&
                RebarItem.isRebarItem(upgrade.output(),MinerTalismanListener.ENDER),"Wrong Miner output identity");
        var world=Bukkit.getWorlds().getFirst();
        var table=world.getBlockAt(48,world.getMinHeight()+115,40);
        var shelf=table.getRelative(BlockFace.WEST);var dispenser=table.getRelative(BlockFace.EAST);
        var chest=dispenser.getRelative(BlockFace.EAST);
        for(var block:List.of(table,shelf,dispenser,chest)) check(block.getType().isAir(),"Fixture would overwrite block");
        ItemStack crafted,upgraded;
        try {
            table.setType(Material.CRAFTING_TABLE,false);shelf.setType(Material.BOOKSHELF,false);
            dispenser.setType(Material.DISPENSER,false);
            Inventory input=((Dispenser)dispenser.getState()).getInventory();
            var common=recipes.getFirst();input.setContents(common.inputs());
            check(station.craftMagic(table)==Outcome.CRAFTED && common.output().equals(input.getItem(0)),"Common prerequisite failed");
            var grid=first.inputs();grid[4]=input.getItem(0).clone();input.setContents(grid);
            check(station.craftMagic(table)==Outcome.CRAFTED && first.output().equals(input.getItem(0)),"Miner craft failed");
            crafted=input.getItem(0).clone();
            for(int slot=1;slot<9;slot++) check(input.getItem(slot)==null,"Miner craft left inputs");
            check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && crafted.equals(input.getItem(0)),"Miner replay");
            var counterfeit=ItemStack.of(Material.EMERALD);counterfeit.setData(DataComponentTypes.ITEM_MODEL,Key.key(MinerTalismanListener.ORDINARY.toString()));
            var future=crafted.clone();future.editMeta(meta->meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
            for(var wrong:List.of(counterfeit,future,items.enderMinerTalismanTemplate(),items.commonTalisman())) {
                grid=upgrade.inputs();grid[4]=wrong;input.setContents(grid);var before=snapshot(input);
                check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(input)),"Wrong upgrade center admitted");
            }
            chest.setType(Material.CHEST,false);check(chests.markPlacedBlock(chest,items.outputChest()),"Output Chest marker failed");
            Inventory output=((Chest)chest.getState()).getInventory();
            grid=upgrade.inputs();grid[4]=crafted.clone();input.setContents(grid);
            for(int slot=0;slot<output.getSize();slot++) output.setItem(slot,ItemStack.of(Material.DIRT,64));
            var before=snapshot(input);var dest=snapshot(output);
            check(station.craftMagic(table)==Outcome.OUTPUT_BLOCKED && Arrays.equals(before,snapshot(input)) &&
                    Arrays.equals(dest,snapshot(output)),"Blocked Miner upgrade consumed inputs");
            output.clear();
            check(station.craftMagic(table)==Outcome.CRAFTED && input.isEmpty() && upgrade.output().equals(output.getItem(0)),"Routed Miner upgrade failed");
            upgraded=output.getItem(0).clone();
            for(int slot=1;slot<output.getSize();slot++) check(output.getItem(slot)==null,"Unexpected extra upgrade output");
            check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && upgraded.equals(output.getItem(0)),"Upgrade replay");
        } finally {
            if(dispenser.getState() instanceof Dispenser tile) tile.getInventory().clear();
            if(chest.getState() instanceof Chest tile) tile.getInventory().clear();
            chest.setType(Material.AIR,false);dispenser.setType(Material.AIR,false);shelf.setType(Material.AIR,false);table.setType(Material.AIR,false);
        }
        MinerTalismanNativeChecks.verifyInstalledUse(addon,items,crafted,upgraded,logger);
        logger.info("SLIMEWORKS_NATIVE_MINER_OPT_IN_PASS (installed guide/recipes, genuine progression, blocked output, replay, installed denial and crafted positive seams)");
    }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(x->x==null?null:x.clone()).toArray(ItemStack[]::new);
    }
    private static List<PageButton> buttons(GuidePage page) {
        return ((SimpleStaticGuidePage)page).getButtons().stream().filter(PageButton.class::isInstance).map(PageButton.class::cast).toList();
    }
    private static GuidePage page(GuidePage parent,int index) {return buttons(parent).get(index).getPage();}
    private static void check(boolean ok,String message) {if(!ok) throw new AssertionError(message);}
}
