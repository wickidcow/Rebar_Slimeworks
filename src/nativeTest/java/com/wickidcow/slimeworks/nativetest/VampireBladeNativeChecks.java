package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.*;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.*;
import org.bukkit.damage.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.logging.Logger;

/** CI-only native Paper test; synthetic player is not a connected client. */
final class VampireBladeNativeChecks {
    private VampireBladeNativeChecks() {}

    static void run(World world,SlimeworksItems items,JavaPlugin addon,Logger logger) {
        check(HandlerList.getRegisteredListeners(addon).stream()
                .filter(l->l.getListener() instanceof VampireBladeListener).count()==1,
                "Expected one installed Life Steal listener");
        var permission=Bukkit.getPluginManager().getPermission(VampireBladeListener.PERMISSION);
        check(permission!=null && permission.getDefault().getValue(false),
                "Life Steal permission must be declared");
        var blade=items.bladeOfVampires();
        var id=VampireBladeListener.ID;
        check(blade.getType()==Material.GOLDEN_SWORD && blade.getAmount()==1 &&
                RebarItem.isRebarItem(blade,id) &&
                Key.key(id.toString()).equals(blade.getData(DataComponentTypes.ITEM_MODEL)) &&
                blade.getEnchantments().equals(Map.of(Enchantment.FIRE_ASPECT,2,
                        Enchantment.SHARPNESS,2,Enchantment.UNBREAKING,4)) &&
                Integer.valueOf(1).equals(blade.getPersistentDataContainer().get(
                        new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER)),
                "Incorrect Blade model, schema or enchantments");
        craft(world,items,addon,logger);
        combat(world,items,logger);
        logger.info("SLIMEWORKS_NATIVE_VAMPIRE_BLADE_PASS (one native sword, Magic Workbench, 45/100 rolls, cap, forged/worn item, guarded permission, terminal research refusal, callback veto and replay)");
    }

    private static void craft(World world,SlimeworksItems items,JavaPlugin addon,Logger logger) {
        Block table=world.getBlockAt(88,world.getMinHeight()+84,88),
                source=table.getRelative(BlockFace.EAST),
                shelf=table.getRelative(BlockFace.WEST),
                box=source.getRelative(BlockFace.NORTH);
        check(table.getType().isAir() && source.getType().isAir() &&
                shelf.getType().isAir() && box.getType().isAir(),"Blade fixture would overwrite blocks");
        var recipe=VampireBladeRecipes.recipe(items);
        var skull=ItemStack.of(Material.WITHER_SKELETON_SKULL);
        var rod=ItemStack.of(Material.BLAZE_ROD);
        check(Arrays.equals(recipe.inputs(),new ItemStack[]{
                skull,null,skull,null,rod,null,null,null,null}),"Blade grid incorrect");
        table.setType(Material.CRAFTING_TABLE,false);
        source.setType(Material.DISPENSER,false);
        shelf.setType(Material.BOOKSHELF,false);
        var inv=((Dispenser)source.getState()).getInventory();
        var station=new EnhancedCraftingListener(items,logger);
        try {
            inv.setContents(recipe.inputs());
            check(station.craftMagic(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                    count(inv,recipe.output())==1 && occupied(inv)==1,"Blade craft or exact debit failed");
            var after=snapshot(inv);
            check(station.craftMagic(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(after,snapshot(inv)),"Blade replay duplicated output");
            inv.setContents(recipe.inputs());inv.setItem(2,ItemStack.of(Material.SKELETON_SKULL));
            refuse(station,table,inv);
            inv.setContents(recipe.inputs());inv.setItem(4,ItemStack.of(Material.STICK));
            refuse(station,table,inv);
            var renamed=ItemStack.of(Material.WITHER_SKELETON_SKULL);
            renamed.editMeta(m->m.displayName(net.kyori.adventure.text.Component.text("Modified")));
            inv.setContents(recipe.inputs());inv.setItem(0,renamed);refuse(station,table,inv);
            inv.setContents(recipe.inputs());inv.setItem(0,null);refuse(station,table,inv);
            box.setType(Material.CHEST,false);
            var chest=((Chest)box.getState()).getInventory();
            try {
                var support=new OutputChestSupport(addon,items);
                check(support.markPlacedBlock(box,items.outputChest()),"Missing native output marker");
                var routed=new EnhancedCraftingListener(items,logger,support);
                inv.setContents(doubled(recipe.inputs()));
                for(int slot=0;slot<chest.getSize();slot++)
                    chest.setItem(slot,ItemStack.of(Material.DIRT,64));
                var before=snapshot(inv);
                var destinationBefore=snapshot(chest);
                check(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                        Arrays.equals(before,snapshot(inv)) &&
                        Arrays.equals(destinationBefore,snapshot(chest)),
                        "Blocked output consumed blade ingredients");
                chest.clear();
                check(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        Arrays.equals(recipe.inputs(),snapshot(inv)) && count(chest,recipe.output())==1,
                        "First routed blade craft failed");
                check(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        inv.isEmpty() && count(chest,recipe.output())==2,
                        "Second routed blade craft did not conserve contents");
                check(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                        count(chest,recipe.output())==2,"Routed blade replay");
            } finally {chest.clear();box.setType(Material.AIR,false);}
        } finally {
            inv.clear();source.setType(Material.AIR,false);
            shelf.setType(Material.AIR,false);table.setType(Material.AIR,false);
        }
    }

    @SuppressWarnings("removal")
    private static void combat(World world,SlimeworksItems items,Logger logger) {
        var f=new Fixture(world,items.bladeOfVampires());
        var pig=world.spawn(world.getBlockAt(90,world.getMinHeight()+86,90).getLocation()
                .add(0.5,1,0.5),Pig.class,p->{p.setAI(false);p.setGravity(false);});
        int[] chance={0},rolls={0},regains={0},policy={0};
        Runnable[] rollHook={()->{}},researchHook={()->{}};
        var use=new VampireBladeListener(items,logger,(p,id)->{
            researchHook[0].run();return f.researched;
        },()->{rolls[0]++;rollHook[0].run();return chance[0];},heal->{
            regains[0]++;
            check(heal.getEntity()==f.player && heal.getAmount()>0 && heal.getAmount()<=4 &&
                    heal.getRegainReason()==EntityRegainHealthEvent.RegainReason.CUSTOM,
                    "Incorrect native regain proposal");
            switch(policy[0]){
                case 1 -> heal.setCancelled(true);
                case 2 -> heal.setAmount(8);
                case 3 -> heal.setAmount(1);
                case 4 -> f.hp++;
                case 5 -> f.hand=ItemStack.of(Material.DIRT);
                default -> {}
            }
        });
        var duplicate=new VampireBladeListener(items,logger,(p,id)->true,
                ()->{throw new AssertionError("Repeated event rolled");},
                heal->{throw new AssertionError("Repeated event healed");});
        var retained=new ArrayList<EntityDamageByEntityEvent>();
        try {
            for(int n=0;n<100;n++){
                f.hp=10;f.hand=items.bladeOfVampires();f.allowed=true;
                chance[0]=n;
                var e=hit(f.player,pig,5);
                retained.add(e);use.onDamage(e);
                check(f.hp==(n<45?14:10),"Incorrect Life Steal boundary "+n);
                duplicate.onDamage(e);
            }
            check(rolls[0]==100 && regains[0]==45,"45/100 probability or replay count incorrect");
            int before=rolls[0];
            f.hp=20;use.onDamage(hit(f.player,pig,5));
            check(rolls[0]==before,"Full health rolled");
            f.hp=18;chance[0]=0;
            use.onDamage(hit(f.player,pig,5));
            check(f.hp==20,"Life Steal exceeded health cap");
            f.hp=10;f.allowed=false;f.invReads=0;
            for(int i=0;i<256;i++) use.onDamage(hit(f.player,pig,5));
            check(f.invReads==0 && rolls[0]==before+1,"Denied hits scanned inventory or rolled");
            f.allowed=true;
            f.hand=ItemStack.of(Material.GOLDEN_SWORD);use.onDamage(hit(f.player,pig,5));
            var forged=ItemStack.of(Material.GOLDEN_SWORD);
            forged.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:blade_of_vampires"));
            for(var enchant:items.bladeOfVampires().getEnchantments().entrySet())
                forged.addUnsafeEnchantment(enchant.getKey(),enchant.getValue());
            f.hand=forged;use.onDamage(hit(f.player,pig,5));
            var extra=items.bladeOfVampires();
            extra.addUnsafeEnchantment(Enchantment.EFFICIENCY,1);
            f.hand=extra;use.onDamage(hit(f.player,pig,5));
            var future=items.bladeOfVampires();
            future.editMeta(m->m.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
            f.hand=future;use.onDamage(hit(f.player,pig,5));
            check(f.hp==10 && rolls[0]==before+1,"Forged or altered sword admitted");
            var worn=items.bladeOfVampires();
            var meta=(Damageable)worn.getItemMeta();meta.setDamage(1);worn.setItemMeta(meta);
            f.hand=worn;use.onDamage(hit(f.player,pig,5));
            check(f.hp==14 && rolls[0]==before+2,"Genuine damaged blade rejected");
            f.hand=items.bladeOfVampires();f.hp=10;f.researched=false;
            use.onDamage(hit(f.player,pig,5));
            check(f.hp==10 && rolls[0]==before+2,"Unresearched blade healed");
            f.researched=true;
            // Denied/throwing/stale research is terminal for the captured genuine hit,
            // even if a second instance has different research or probability callbacks.
            int refusedRolls=rolls[0],refusedRegains=regains[0];
            var deniedResearch=hit(f.player,pig,5);
            f.researched=false;
            use.onDamage(deniedResearch);
            f.researched=true;
            duplicate.onDamage(deniedResearch);
            var throwingResearch=hit(f.player,pig,5);
            researchHook[0]=()->{throw new IllegalStateException("Research unavailable");};
            use.onDamage(throwingResearch);
            researchHook[0]=()->{};
            duplicate.onDamage(throwingResearch);
            var staleResearch=hit(f.player,pig,5);
            researchHook[0]=()->f.hand=ItemStack.of(Material.DIRT);
            use.onDamage(staleResearch);
            researchHook[0]=()->{};f.hand=items.bladeOfVampires();
            duplicate.onDamage(staleResearch);
            check(f.hp==10 && rolls[0]==refusedRolls && regains[0]==refusedRegains,
                    "Research refusal retried a genuine hit or awarded healing");
            // Initial permission lookup is also an external callback. It must be
            // inside the guard and failure boundary, before any inventory read.
            f.invReads=0;
            f.permissionHook=()->{throw new IllegalStateException("Permission unavailable");};
            use.onDamage(hit(f.player,pig,5));
            check(f.invReads==0 && rolls[0]==refusedRolls && f.hp==10,
                    "Failing permission inspected held items or healed");
            var nestedPermission=hit(f.player,pig,5);
            f.permissionHook=()->{
                f.permissionHook=()->{};
                duplicate.onDamage(nestedPermission);
            };
            // Refuse at research so this case does not perturb the earlier roll counts.
            f.researched=false;
            use.onDamage(hit(f.player,pig,5));
            f.researched=true;
            check(f.hp==10 && rolls[0]==refusedRolls && regains[0]==refusedRegains,
                    "Initial permission callback escaped the shared guard");
            var cancelled=hit(f.player,pig,5);cancelled.setCancelled(true);
            use.onDamage(cancelled);
            use.onDamage(hit(f.player,pig,0));
            use.onDamage(new EntityDamageByEntityEvent(f.player,pig,
                    EntityDamageEvent.DamageCause.PROJECTILE,
                    DamageSource.builder(DamageType.ARROW).build(),5));
            check(f.hp==10 && rolls[0]==before+2,"Cancelled/zero/projectile damage healed");
            for(int mode=1;mode<=5;mode++){
                policy[0]=mode;f.hp=10;f.hand=items.bladeOfVampires();
                var e=hit(f.player,pig,5);
                use.onDamage(e);
                check(f.hp==(mode==3||mode==4?11:10),
                        "Invalid regain/callback outcome committed: "+mode);
                duplicate.onDamage(e);
            }
            policy[0]=0;f.hp=10;f.hand=items.bladeOfVampires();
            rollHook[0]=()->f.allowed=false;
            use.onDamage(hit(f.player,pig,5));
            check(f.hp==10,"Permission revocation admitted");
            f.allowed=true;rollHook[0]=()->f.slot=5;
            use.onDamage(hit(f.player,pig,5));
            check(f.hp==10,"Selected slot changed during roll");
            f.slot=4;rollHook[0]=()->{};
            var nested=hit(f.player,pig,5);
            researchHook[0]=()->duplicate.onDamage(nested);
            use.onDamage(hit(f.player,pig,5));
            check(f.hp==14,"Guard did not recover after callback");
            java.lang.ref.Reference.reachabilityFence(retained);
        } finally {pig.remove();}
    }

    @SuppressWarnings("removal")
    private static EntityDamageByEntityEvent hit(Player player,Pig pig,double amount) {
        return new EntityDamageByEntityEvent(player,pig,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).build(),amount);
    }
    private static final class Fixture {
        ItemStack hand;
        PlayerInventory inv;
        final Player player;
        double hp=10,max=20;
        int slot=4,invReads;
        boolean allowed=true,researched=true,online=true,dead;
        Runnable permissionHook=()->{};
        GameMode gameMode=GameMode.SURVIVAL;
        Fixture(World world,ItemStack blade) {
            hand=blade.clone();
            inv=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->switch(method.getName()){
                        case "getHeldItemSlot" -> slot;
                        case "getItemInMainHand" -> {invReads++;yield hand==null?null:hand.clone();}
                        default -> throw new AssertionError("Unexpected inventory access: "+method.getName());
                    });
            var attribute=(AttributeInstance)Proxy.newProxyInstance(AttributeInstance.class.getClassLoader(),
                    new Class<?>[]{AttributeInstance.class},(self,method,args)->switch(method.getName()){
                        case "getValue" -> max;
                        default -> throw new AssertionError("Unexpected attribute access: "+method.getName());
                    });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),
                    new Class<?>[]{Player.class},(self,method,args)->switch(method.getName()){
                        case "hasPermission" -> {permissionHook.run();yield allowed;}
                        case "getInventory" -> inv;
                        case "getWorld" -> world;
                        case "isOnline" -> online;
                        case "isDead" -> dead;
                        case "getGameMode" -> gameMode;
                        case "getHealth" -> hp;
                        case "getAttribute" -> attribute;
                        case "setHealth" -> {
                            double v=(double)args[0];
                            check(Double.isFinite(v) && v>=0 && v<=max,"Invalid health write");
                            hp=v;yield null;
                        }
                        default -> throw new AssertionError("Unexpected player access: "+method.getName());
                    });
        }
    }
    private static long occupied(Inventory inv) {
        return Arrays.stream(inv.getContents()).filter(s->s!=null&&!s.getType().isAir()).count();
    }
    private static int count(Inventory inv,ItemStack template) {
        return Arrays.stream(inv.getContents()).filter(s->s!=null && s.isSimilar(template))
                .mapToInt(ItemStack::getAmount).sum();
    }
    private static ItemStack[] doubled(ItemStack[] in) {
        return Arrays.stream(in).map(s->s==null?null:s.asQuantity(2)).toArray(ItemStack[]::new);
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(s->s==null?null:s.clone()).toArray(ItemStack[]::new);
    }
    private static void refuse(EnhancedCraftingListener station,Block table,Inventory inv) {
        var before=snapshot(inv);
        check(station.craftMagic(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                Arrays.equals(before,snapshot(inv)),"Invalid blade ingredient accepted");
    }
    private static void check(boolean valid,String reason) {if(!valid)throw new AssertionError(reason);}
}
