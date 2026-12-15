package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AddonTalismanReservations;
import com.wickidcow.slimeworks.AdvancedRuneListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
import com.wickidcow.slimeworks.MagicEyeGuard;
import com.wickidcow.slimeworks.MagicWorkbenchRecipes;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.RemainingTalismans;
import com.wickidcow.slimeworks.RemainingTalismans.Family;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TalismanAdmission;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Ageable;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Item;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.event.HandlerList;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** Test-only native fixtures; actual installed registry and workbench, synthetic player events. */
final class RemainingTalismanNativeChecks {
    private RemainingTalismanNativeChecks(){}
    static void verifyStartup(JavaPlugin addon,boolean enabled) {
        var items=new SlimeworksItems(addon);
        check(items.remainingTalismansEnabled()==enabled,"Wrong remaining talisman setting");
        var ids=RebarRegistry.ITEMS.getKeys();
        var reserved=AddonTalismanReservations.INFERNAL_PIGLIN;
        check(!ids.contains(reserved.ordinary()) && !ids.contains(reserved.ender()),"Future Infernal identities leaked");
        var distinct=new HashSet<NamespacedKey>();
        for(var family:Family.values()) {
            for(boolean ender:new boolean[]{false,true}) {
                var id=family.spec().id(ender);
                check(distinct.add(id) && !id.equals(reserved.ordinary()) && !id.equals(reserved.ender()),"Duplicate family ID");
                check(ids.contains(id)==enabled,"Wrong registry admission: "+id);
                if(enabled) {
                    var item=items.remainingTalismanTemplate(family,ender);
                    check(RebarItem.isRebarItem(item,id) && Key.key(id.toString()).equals(item.getData(DataComponentTypes.ITEM_MODEL)),
                            "Wrong native item identity: "+id);
                }
            }
            var permission=Bukkit.getPluginManager().getPermission(family.spec().permission());
            check(permission!=null && permission.getDefault()==org.bukkit.permissions.PermissionDefault.FALSE,"Permission must be explicit");
        }
        check(ids.contains(MagicEyeGuard.ID)==enabled,"Wrong Magic Eye admission");
        var installed=HandlerList.getRegisteredListeners(addon).stream().map(RegisteredListener::getListener).distinct().toList();
        check(installed.stream().filter(RemainingTalismans.class::isInstance).count()==(enabled?1:0) &&
                installed.stream().filter(MagicEyeGuard.class::isInstance).count()==1,"Wrong installed listener count");
        var roots=RebarGuide.getRootPage().getButtons().stream()
                .filter(PageButton.class::isInstance).map(PageButton.class::cast)
                .filter(x->x.getPage().getKey().getNamespace().equals("slimeworks")).toList();
        check(roots.size()==1,"Expected one installed Slimeworks root");
        var core=page(roots.getFirst().getPage(),0);
        var station=page(page(core,2),11);
        var catalog=((PageButton)station.getGui(null).getItem(4,4)).getPage();
        int recipeBase=26+(items.anvilTalismansEnabled()?2:0)+(items.magicianWiseTalismansEnabled()?4:0)+(items.minerTalismansEnabled()?2:0);
        int tierBase=7+(items.anvilTalismansEnabled()?1:0)+(items.magicianWiseTalismansEnabled()?2:0)+(items.minerTalismansEnabled()?1:0);
        check(buttons(catalog).size()==recipeBase+12+(enabled?11:0),"Wrong workbench count");
        var eyeKey=new NamespacedKey("slimeworks","craft_magic_eye_of_ender");
        var gadgets=page(core,12);
        check(buttons(gadgets).stream().filter(b->b.getPage().getKey().equals(eyeKey)).count()==(enabled?1:0),"Magic Eye guide gate");
        for(int tier=0;tier<2;tier++) {
            var category=page(core,14+tier);
            check(buttons(category).size()==tierBase+(enabled?5:0),"Wrong tier count");
            for(var family:Family.values()) {
                var key=new NamespacedKey("slimeworks","craft_"+family.spec().id(tier==1).getKey());
                check(buttons(category).stream().filter(b->b.getPage().getKey().equals(key)).count()==(enabled?1:0) &&
                        buttons(catalog).stream().filter(b->b.getPage().getKey().equals(key)).count()==(enabled?1:0),
                        "Wrong guide gate: "+key);
                if(enabled) {
                    var entry=page(category,tierBase+family.ordinal());
                    check(entry==page(catalog,recipeBase+1+family.ordinal()*2+tier) &&
                            entry.getGui(null).getItem(7,5) instanceof PageButton link && link.getPage()==station,
                            "Recipe must share its station page");
                }
            }
        }
        check(MagicWorkbenchRecipes.catalog(items).size()==recipeBase+(enabled?11:0),"Wrong catalog count");
        addon.getLogger().info(enabled?"SLIMEWORKS_NATIVE_REMAINING_TALISMANS_ENABLED_PASS":"SLIMEWORKS_NATIVE_REMAINING_TALISMANS_DISABLED_PASS");
    }

    static void verifyOptIn(JavaPlugin addon,Logger logger) {
        var items=new SlimeworksItems(addon);
        var registered=HandlerList.getRegisteredListeners(addon).stream().map(RegisteredListener::getListener).distinct().toList();
        var station=registered.stream().filter(EnhancedCraftingListener.class::isInstance)
                .map(EnhancedCraftingListener.class::cast).findFirst().orElseThrow();
        var chests=registered.stream().filter(OutputChestSupport.class::isInstance)
                .map(OutputChestSupport.class::cast).findFirst().orElseThrow();
        var recipes=MagicWorkbenchRecipes.catalog(items);
        var world=Bukkit.getWorlds().getFirst();
        var table=world.getBlockAt(52,world.getMinHeight()+115,40);
        var shelf=table.getRelative(BlockFace.WEST);var dispenser=table.getRelative(BlockFace.EAST);
        var chest=dispenser.getRelative(BlockFace.EAST);
        for(var block:List.of(table,shelf,dispenser,chest)) check(block.getType().isAir(),"Fixture would overwrite a block");
        var crafted=new EnumMap<Family,ItemStack[]>(Family.class);
        var upgrades=new EnumMap<Family,ItemStack[]>(Family.class);
        try {
            table.setType(Material.CRAFTING_TABLE,false);shelf.setType(Material.BOOKSHELF,false);
            dispenser.setType(Material.DISPENSER,false);
            Inventory input=((Dispenser)dispenser.getState()).getInventory();
            var eye=recipe(recipes,"magic_eye_of_ender");
            var eyeItem=local(station,table,input,eye.inputs(),eye.output());
            check(MagicEyeGuard.isEye(eyeItem) && !AdvancedRuneListener.allowsCraftingResult(
                    new ItemStack[]{eyeItem},ItemStack.of(Material.ENDER_CHEST)),"Magic Eye escaped vanilla transformation guard");
            for(var family:Family.values()) {
                var ordinary=recipe(recipes,family.spec().ordinary().getKey());
                var upgrade=recipe(recipes,family.spec().ender().getKey());
                var enderLump=items.lump(true,3);
                check(ordinary.output().equals(items.remainingTalismanTemplate(family,false)) &&
                        upgrade.output().equals(items.remainingTalismanTemplate(family,true)) &&
                        Arrays.equals(upgrade.inputs(),new ItemStack[]{enderLump,null,enderLump,null,ordinary.output(),null,enderLump,null,enderLump}),
                        "Incorrect recipe output/upgrade: "+family);
                // Each recipe carries a real crafted center prerequisite. Wizard
                // also uses two actual crafted Magic Eyes, not vanilla Eyes.
                ItemStack[] firstGrid=ordinary.inputs();
                String center=switch(family) {
                    case CAVEMAN -> "miner_talisman";case WHIRLWIND -> "traveller_talisman";
                    case WIZARD -> "magician_talisman";default -> "common_talisman";
                };
                var prerequisite=recipe(recipes,center);
                for(int copy=0;copy<2;copy++) {
                    var grid=ordinary.inputs();
                    grid[4]=local(station,table,input,prerequisite.inputs(),prerequisite.output());
                    if(family==Family.WIZARD) {
                        grid[3]=local(station,table,input,eye.inputs(),eye.output());
                        grid[5]=local(station,table,input,eye.inputs(),eye.output());
                    }
                    if(copy==0) {
                        int slot=0;while(grid[slot]!=null) slot++;
                        input.setContents(grid);
                        input.setItem(slot,ordinary.output().asQuantity(ordinary.output().getMaxStackSize()));
                        var before=snapshot(input);
                        check(station.craftMagic(table)==Outcome.OUTPUT_BLOCKED && Arrays.equals(before,snapshot(input)),
                                "Blocked local output consumed inputs: "+family);
                        var actual=local(station,table,input,grid,ordinary.output());
                        crafted.put(family,new ItemStack[]{actual,null});
                    } else {
                        var actual=local(station,table,input,grid,ordinary.output());
                        var upgradeGrid=upgrade.inputs();upgradeGrid[4]=actual;
                        upgrades.put(family,upgradeGrid);
                    }
                }
            }
            chest.setType(Material.CHEST,false);check(chests.markPlacedBlock(chest,items.outputChest()),"Output Chest marker failed");
            Inventory output=((Chest)chest.getState()).getInventory();
            for(var family:Family.values()) {
                var upgrade=recipe(recipes,family.spec().ender().getKey());
                var grid=upgrades.get(family);
                var fake=ItemStack.of(Material.EMERALD);
                fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(family.spec().ordinary().toString()));
                var future=grid[4].clone();
                future.editMeta(meta->meta.getPersistentDataContainer().set(new NamespacedKey("slimeworks","item_schema_version"),
                        PersistentDataType.INTEGER,2));
                for(var invalid:List.of(fake,future,upgrade.output(),items.commonTalisman())) {
                    var test=upgrade.inputs();test[4]=invalid;input.setContents(test);
                    var before=snapshot(input);
                    check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(input)) &&
                            output.isEmpty(),"Invalid upgrade center admitted: "+family);
                }
                input.setContents(grid);
                for(int slot=0;slot<output.getSize();slot++) output.setItem(slot,ItemStack.of(Material.DIRT,64));
                var before=snapshot(input);var dest=snapshot(output);
                check(station.craftMagic(table)==Outcome.OUTPUT_BLOCKED && Arrays.equals(before,snapshot(input)) &&
                        Arrays.equals(dest,snapshot(output)),"Blocked routed upgrade debited input: "+family);
                output.clear();
                check(station.craftMagic(table)==Outcome.CRAFTED && input.isEmpty() &&
                        upgrade.output().equals(output.getItem(0)),"Routed upgrade failed: "+family);
                var result=output.getItem(0).clone();crafted.get(family)[1]=result;
                check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && result.equals(output.getItem(0)),"Upgrade replay");
                for(int slot=1;slot<output.getSize();slot++) check(output.getItem(slot)==null,"Additional output");
                output.clear();
            }
        } finally {
            if(dispenser.getState() instanceof Dispenser tile)tile.getInventory().clear();
            if(chest.getState() instanceof Chest tile)tile.getInventory().clear();
            chest.setType(Material.AIR,false);dispenser.setType(Material.AIR,false);
            shelf.setType(Material.AIR,false);table.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_REMAINING_TALISMANS_OPT_IN_PASS (ten mapped items, exact station crafting, blocked outputs, genuine prerequisites, tier upgrade replay and reserved addon IDs)");
        verifyEffects(world,items,crafted,logger);
        MagicianTalismanNativeChecks.verifyWizard(items,crafted.get(Family.WIZARD)[0],crafted.get(Family.WIZARD)[1],logger);
        logger.info("SLIMEWORKS_NATIVE_REMAINING_TALISMANS_EFFECTS_PASS (all five family probabilities, native proposal conservation, bounded shared admission, projectile identity and Fortune IV/V)");
    }

    private static Recipe recipe(List<Recipe> recipes,String id) {
        return recipes.stream().filter(r->r.id().equals("craft_"+id)).findFirst().orElseThrow();
    }
    private static ItemStack local(EnhancedCraftingListener station,Block table,Inventory input,ItemStack[] grid,ItemStack expected) {
        input.setContents(grid);
        check(station.craftMagic(table)==Outcome.CRAFTED && expected.equals(input.getItem(0)),"Local craft failed: "+expected.getData(DataComponentTypes.ITEM_MODEL));
        for(int slot=1;slot<9;slot++)check(input.getItem(slot)==null,"Local craft left inputs");
        var result=input.getItem(0).clone();
        check(station.craftMagic(table)==Outcome.PATTERN_MISMATCH && result.equals(input.getItem(0)),"Local craft replay");
        return result;
    }

    private static void verifyEffects(World world,SlimeworksItems items,Map<Family,ItemStack[]> crafted,Logger logger) {
        var block=world.getBlockAt(60,world.getMinHeight()+120,60);
        check(block.getType().isAir(),"Effect fixture would overwrite block");
        var origin=block.getLocation().add(.5,.5,.5);
        var f=new Fixture(world,origin);
        int[] roll={0},rolls={0};
        var use=new RemainingTalismans(items,logger,(p,id)->true,()->{rolls[0]++;return roll[0];});
        var other=new RemainingTalismans(items,logger,(p,id)->true,()->{throw new AssertionError("Replay rolled");});
        var retained=new ArrayList<Object>();
        Item produce=null,seeds=null;Pig pig=null;Skeleton skeleton=null;
        try {
            // Verify shared chance, tier, exact identity and replay across instances.
            var supplies=Arrays.stream(Family.values()).map(family->new TalismanAdmission.Supply(
                    family.spec(),crafted.get(family)[0],crafted.get(family)[1])).toList();
            var generic=new TalismanAdmission(supplies,(p,id)->true,()->roll[0],logger);
            var duplicate=new TalismanAdmission(supplies,(p,id)->true,()->{throw new AssertionError("Shared replay");},logger);
            for(var family:Family.values()) {
                f.storage.clear();f.ender.clear();
                var normal=crafted.get(family)[0];var upgraded=crafted.get(family)[1];
                f.storage.setItem(0,normal.asQuantity(3));f.ender.setItem(1,upgraded);
                int[] effects={0};
                for(int value=0;value<100;value++) {
                    roll[0]=value;var key=new Object();retained.add(key);
                    boolean success=generic.attempt(family.spec(),key,f.player,()->new TalismanAdmission.Plan(()->true,v->{effects[0]++;return true;}));
                    check(success==(value<family.spec().chance()),"Wrong family chance: "+family);
                    check(!duplicate.attempt(family.spec(),key,f.player,()->new TalismanAdmission.Plan(()->true,v->true)),"Duplicate replay");
                }
                check(effects[0]==family.spec().chance() && normal.asQuantity(3).equals(f.storage.getItem(0)) &&
                        upgraded.equals(f.ender.getItem(1)),"Chance/possession conservation");
                roll[0]=0;f.storage.clear();f.ender.setItem(1,normal);
                check(!generic.attempt(family.spec(),new Object(),f.player,()->new TalismanAdmission.Plan(()->true,v->true)),"Tier I Ender Chest");
                f.ender.setItem(1,upgraded);
                check(generic.attempt(family.spec(),new Object(),f.player,()->new TalismanAdmission.Plan(()->true,v->true)),"Tier II Ender Chest");
                f.ender.clear();f.offhand=normal;
                check(generic.attempt(family.spec(),new Object(),f.player,()->new TalismanAdmission.Plan(()->true,v->true)),"Offhand");
                f.offhand=ItemStack.of(Material.AIR);
                var fake=ItemStack.of(Material.EMERALD);
                fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(family.spec().ordinary().toString()));
                f.storage.setItem(0,fake);
                check(!generic.attempt(family.spec(),new Object(),f.player,()->new TalismanAdmission.Plan(()->true,v->true)),"Model-only spoof");
                f.storage.setItem(0,normal);f.permission=false;
                check(!generic.attempt(family.spec(),new Object(),f.player,()->{throw new AssertionError("Denied prepared");}),"Permission denied");
                f.permission=true;
            }
            // The public addon admission boundary must not authorize Legacy or
            // foreign keys, even when a module supplies otherwise valid metadata.
            var spec=Family.HUNTER.spec();
            for(var invalid:List.of(
                    new NamespacedKey[]{new NamespacedKey("slimefun","hunter_talisman"),spec.ender()},
                    new NamespacedKey[]{spec.ordinary(),new NamespacedKey("rebar","ender_hunter_talisman")})) {
                boolean refused=false;
                try {new TalismanAdmission.Spec(invalid[0],invalid[1],spec.permission(),20);}
                catch(IllegalArgumentException expected){refused=true;}
                check(refused,"Foreign talisman namespace admitted");
            }
            boolean foreignPermissionRefused=false;
            try {new TalismanAdmission.Spec(spec.ordinary(),spec.ender(),"slimefun.talismans.hunter.use",20);}
            catch(IllegalArgumentException expected){foreignPermissionRefused=true;}
            check(foreignPermissionRefused,"Foreign permission admitted");

            f.storage.clear();f.ender.clear();
            var hunter=crafted.get(Family.HUNTER)[0];
            f.storage.setItem(0,hunter);
            int[] researchCalls={0},chanceCalls={0},applies={0};
            var plan=new TalismanAdmission.Plan(()->true,v->{applies[0]++;return true;});
            var denied=new TalismanAdmission(supplies,(p,id)->{researchCalls[0]++;return false;},
                    ()->{chanceCalls[0]++;return 0;},logger);
            var failed=new TalismanAdmission(supplies,(p,id)->{throw new IllegalStateException("fixture");},
                    ()->{chanceCalls[0]++;return 0;},logger);
            var stale=new TalismanAdmission(supplies,(p,id)->{f.storage.setItem(0,ItemStack.of(Material.DIRT));return true;},
                    ()->{chanceCalls[0]++;return 0;},logger);
            var retry=new TalismanAdmission(supplies,(p,id)->true,()->{chanceCalls[0]++;return 0;},logger);
            for(var admission:List.of(denied,failed,stale)) {
                f.storage.setItem(0,hunter);
                var key=new Object();retained.add(key);
                check(!admission.attempt(spec,key,f.player,()->plan),"Denied/fault/stale research applied");
                f.storage.setItem(0,hunter);
                check(!retry.attempt(spec,key,f.player,()->plan),"Research denial/fault/stale proposal replayed");
            }
            check(researchCalls[0]==1 && chanceCalls[0]==0 && applies[0]==0,
                    "Denied research consumed a chance or applied an effect");
            check(retry.attempt(spec,new Object(),f.player,()->plan) && chanceCalls[0]==1 && applies[0]==1 &&
                    hunter.equals(f.storage.getItem(0)),"Fresh proposal did not recover after refusal");

            f.storage.clear();f.ender.clear();
            // Farmer: existing crop item only; seeds unchanged.
            f.storage.setItem(0,crafted.get(Family.FARMER)[0]);
            block.setType(Material.WHEAT,false);
            var age=(Ageable)block.getBlockData();age.setAge(age.getMaximumAge());block.setBlockData(age,false);
            BlockState mature=block.getState();block.setType(Material.AIR,false);
            produce=world.dropItem(origin,ItemStack.of(Material.WHEAT,2));
            seeds=world.dropItem(origin,ItemStack.of(Material.WHEAT_SEEDS,3));
            produce.setPickupDelay(Integer.MAX_VALUE);seeds.setPickupDelay(Integer.MAX_VALUE);
            produce.setGravity(false);seeds.setGravity(false);
            for(int value:new int[]{0,19,20,99}) {
                roll[0]=value;produce.setItemStack(ItemStack.of(Material.WHEAT,2));
                var event=new BlockDropItemEvent(block,mature,f.player,new ArrayList<>(List.of(produce,seeds)));
                use.onHarvest(event);retained.add(event);
                check(produce.getItemStack().getAmount()==(value<20?4:2) &&
                        seeds.getItemStack().getAmount()==3 && event.getItems().size()==2 && !event.isCancelled(),"Farmer drop conservation");
                other.onHarvest(event);
            }
            roll[0]=0;produce.setItemStack(ItemStack.of(Material.WHEAT,2));
            var cancelled=new BlockDropItemEvent(block,mature,f.player,new ArrayList<>(List.of(produce,seeds)));
            cancelled.setCancelled(true);use.onHarvest(cancelled);
            check(produce.getItemStack().getAmount()==2,"Cancelled Farmer changed drops");
            block.setType(Material.WHEAT,false);
            age=(Ageable)block.getBlockData();age.setAge(0);block.setBlockData(age,false);
            var immature=block.getState();block.setType(Material.AIR,false);
            use.onHarvest(new BlockDropItemEvent(block,immature,f.player,new ArrayList<>(List.of(produce,seeds))));
            check(produce.getItemStack().getAmount()==2,"Immature crop admitted");
            seeds.remove();seeds=null;
            // Caveman: ore resource proposal, unchanged loot, no refresh.
            f.storage.setItem(0,crafted.get(Family.CAVEMAN)[0]);f.storage.setItem(4,ItemStack.of(Material.DIAMOND_PICKAXE));
            block.setType(Material.DIAMOND_ORE,false);var ore=block.getState();block.setType(Material.AIR,false);
            produce.setItemStack(ItemStack.of(Material.DIAMOND,2));
            for(int value:new int[]{0,49,50,99}) {
                roll[0]=value;f.effect=null;
                var event=new BlockDropItemEvent(block,ore,f.player,new ArrayList<>(List.of(produce)));
                use.onHarvest(event);retained.add(event);
                check((f.effect!=null)==(value<50) && produce.getItemStack().getAmount()==2,"Caveman chance/drop");
                other.onHarvest(event);
            }
            roll[0]=0;f.effect=new PotionEffect(PotionEffectType.HASTE,80,3);
            use.onHarvest(new BlockDropItemEvent(block,ore,f.player,new ArrayList<>(List.of(produce))));
            check(f.effect.getAmplifier()==3 && f.effect.getDuration()==80,"Existing Haste overwritten");
            produce.remove();produce=null;f.effect=null;
            // Hunter: natural mob type, native event list only. No XP change or gear.
            f.storage.setItem(0,crafted.get(Family.HUNTER)[0]);
            pig=world.spawn(origin,Pig.class,p->{p.setAI(false);p.setGravity(false);p.setAdult();p.setCanPickupItems(false);});
            var source=(DamageSource)Proxy.newProxyInstance(DamageSource.class.getClassLoader(),
                    new Class<?>[]{DamageSource.class},(self,method,args)->switch(method.getName()) {
                        case "getCausingEntity","getDirectEntity" -> f.player;
                        case "getDamageType" -> DamageType.PLAYER_ATTACK;
                        default -> throw new AssertionError("Unexpected source method: "+method.getName());
                    });
            for(int value:new int[]{0,19,20,99}) {
                roll[0]=value;
                var event=new EntityDeathEvent(pig,source,new ArrayList<>(List.of(ItemStack.of(Material.PORKCHOP,3))),7);
                use.onDeath(event);retained.add(event);
                check(event.getDrops().size()==1 && event.getDrops().getFirst().getAmount()==(value<20?6:3) &&
                        event.getDroppedExp()==7 && !event.isCancelled(),"Hunter drop/XP conservation");
                other.onDeath(event);
            }
            roll[0]=0;
            var foreign=new EntityDeathEvent(pig,source,new ArrayList<>(List.of(ItemStack.of(Material.DIAMOND))),7);
            use.onDeath(foreign);check(foreign.getDrops().getFirst().equals(ItemStack.of(Material.DIAMOND)),"Foreign mob drop multiplied");
            var mixed=new EntityDeathEvent(pig,source,new ArrayList<>(List.of(ItemStack.of(Material.PORKCHOP),ItemStack.of(Material.DIAMOND))),7);
            use.onDeath(mixed);check(mixed.getDrops().getFirst().getAmount()==1 && mixed.getDrops().size()==2,"Mixed mob contents changed");
            pig.setCanPickupItems(true);
            var carried=new EntityDeathEvent(pig,source,new ArrayList<>(List.of(ItemStack.of(Material.PORKCHOP))),7);
            use.onDeath(carried);check(carried.getDrops().getFirst().getAmount()==1,"Pickup-capable mob admitted");
            pig.remove();pig=null;
            // Whirlwind: same arrow, same hostile shooter, no ammo pickup.
            f.storage.setItem(0,crafted.get(Family.WHIRLWIND)[0]);
            skeleton=world.spawn(origin.clone().add(-2,0,0),Skeleton.class,mob->{mob.setAI(false);mob.setGravity(false);});
            for(int value:new int[]{0,59,60,99}) {
                roll[0]=value;
                var arrow=world.spawn(origin,Arrow.class);
                try {
                    arrow.setShooter(skeleton);arrow.setItemStack(ItemStack.of(Material.ARROW));
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                    arrow.setPierceLevel(0);arrow.setVelocity(new Vector(1,0,0));
                    var event=new ProjectileHitEvent(arrow,f.player);
                    use.onProjectile(event);retained.add(event);retained.add(arrow);
                    check(event.isCancelled()==(value<60) && arrow.getVelocity().getX()==(value<60?-1:1) &&
                            arrow.getShooter()==skeleton && arrow.getPickupStatus()==AbstractArrow.PickupStatus.DISALLOWED,
                            "Whirlwind changed shooter/pickup or wrong probability");
                    other.onProjectile(event);
                } finally {arrow.remove();}
            }
            var arrow=world.spawn(origin,Arrow.class);
            try {
                arrow.setShooter(skeleton);arrow.setItemStack(ItemStack.of(Material.ARROW));arrow.setVelocity(new Vector(1,0,0));
                arrow.setPickupStatus(AbstractArrow.PickupStatus.ALLOWED);
                roll[0]=0;var event=new ProjectileHitEvent(arrow,f.player);use.onProjectile(event);
                check(!event.isCancelled() && arrow.getVelocity().getX()==1,"Pickup-capable arrow admitted");
            } finally {arrow.remove();}
            check(crafted.get(Family.WHIRLWIND)[0].equals(f.storage.getItem(0)),"Reusable talisman consumed");
            java.lang.ref.Reference.reachabilityFence(retained);
        } finally {
            if(produce!=null)produce.remove();if(seeds!=null)seeds.remove();if(pig!=null)pig.remove();if(skeleton!=null)skeleton.remove();
            block.setType(Material.AIR,false);f.storage.clear();f.ender.clear();
        }
    }

    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,36),ender=Bukkit.createInventory(null,27);
        ItemStack offhand=ItemStack.of(Material.AIR);
        PotionEffect effect;boolean permission=true;final Player player;
        Fixture(World world,Location location) {
            var inv=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),new Class<?>[]{PlayerInventory.class},
                    (self,method,args)->switch(method.getName()) {
                        case "getStorageContents" -> storage.getContents();
                        case "getHeldItemSlot" -> 4;
                        case "getItem" -> storage.getItem((int)args[0]);
                        case "getItemInOffHand" -> offhand.clone();
                        default -> throw new AssertionError("Unexpected inventory method: "+method.getName());
                    });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()) {
                        case "getInventory" -> inv;case "getEnderChest" -> ender;
                        case "getWorld" -> world;case "getLocation" -> location.clone();
                        case "isOnline" -> true;case "isDead" -> false;case "getGameMode" -> GameMode.SURVIVAL;
                        case "hasPermission" -> permission;
                        case "getPotionEffect" -> effect;
                        case "addPotionEffect" -> {
                            var proposed=(PotionEffect)args[0];
                            check(proposed.getType()==PotionEffectType.HASTE && proposed.getAmplifier()==1 &&
                                    proposed.getDuration()==600,"Wrong Caveman buff");
                            effect=proposed;yield true;
                        }
                        default -> throw new AssertionError("Unexpected player method: "+method.getName());
                    });
        }
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(x->x==null?null:x.clone()).toArray(ItemStack[]::new);
    }
    private static List<PageButton> buttons(GuidePage page) {
        return ((SimpleStaticGuidePage)page).getButtons().stream().filter(PageButton.class::isInstance)
                .map(PageButton.class::cast).toList();
    }
    private static GuidePage page(GuidePage parent,int index){return buttons(parent).get(index).getPage();}
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
}
