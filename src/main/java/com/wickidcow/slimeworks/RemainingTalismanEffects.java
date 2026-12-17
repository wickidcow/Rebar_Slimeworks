package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Independent conservative effect proposals; no alternate delivery path. */
final class RemainingTalismanEffects {
    private RemainingTalismanEffects(){}
    private static final int MAX_DROPS=8;
    private static final NamespacedKey REFLECTED=new NamespacedKey("slimeworks","whirlwind_reflected");
    private record Crop(Material produce,Set<Material> extras){}
    private static final Map<Material,Crop> CROPS=Map.of(
            Material.WHEAT,new Crop(Material.WHEAT,Set.of(Material.WHEAT_SEEDS)),
            Material.CARROTS,new Crop(Material.CARROT,Set.of()),
            Material.POTATOES,new Crop(Material.POTATO,Set.of(Material.POISONOUS_POTATO)),
            Material.BEETROOTS,new Crop(Material.BEETROOT,Set.of(Material.BEETROOT_SEEDS)),
            Material.NETHER_WART,new Crop(Material.NETHER_WART,Set.of()));
    // Restrict to mobs without inventories/gear acquisition; never double
    // arbitrary event drops or items a mob was carrying. Reject mixed
    // unexpected contents rather than trying to infer custom provenance.
    private static final Map<EntityType,Set<Material>> HUNTER=Map.ofEntries(
            Map.entry(EntityType.COW,Set.of(Material.BEEF,Material.COOKED_BEEF,Material.LEATHER)),
            Map.entry(EntityType.PIG,Set.of(Material.PORKCHOP,Material.COOKED_PORKCHOP)),
            Map.entry(EntityType.CHICKEN,Set.of(Material.CHICKEN,Material.COOKED_CHICKEN,Material.FEATHER)),
            Map.entry(EntityType.SHEEP,Set.of(Material.MUTTON,Material.COOKED_MUTTON)),
            Map.entry(EntityType.RABBIT,Set.of(Material.RABBIT,Material.COOKED_RABBIT,Material.RABBIT_HIDE,Material.RABBIT_FOOT)),
            Map.entry(EntityType.SPIDER,Set.of(Material.STRING,Material.SPIDER_EYE)),
            Map.entry(EntityType.CAVE_SPIDER,Set.of(Material.STRING,Material.SPIDER_EYE)),
            Map.entry(EntityType.CREEPER,Set.of(Material.GUNPOWDER)),
            Map.entry(EntityType.SLIME,Set.of(Material.SLIME_BALL)),
            Map.entry(EntityType.MAGMA_CUBE,Set.of(Material.MAGMA_CREAM)),
            Map.entry(EntityType.BLAZE,Set.of(Material.BLAZE_ROD)),
            Map.entry(EntityType.GHAST,Set.of(Material.GHAST_TEAR,Material.GUNPOWDER)),
            Map.entry(EntityType.SQUID,Set.of(Material.INK_SAC)),
            Map.entry(EntityType.GLOW_SQUID,Set.of(Material.GLOW_INK_SAC)));
    static boolean isCrop(Material type){return CROPS.containsKey(type);}
    static boolean isHunterMob(EntityType type){return HUNTER.containsKey(type);}
    private static boolean plain(ItemStack stack) {
        return stack!=null && !stack.getType().isAir() && stack.getAmount()>0 && stack.getAmount()<=stack.getMaxStackSize() &&
                ItemStack.of(stack.getType()).isSimilar(stack);
    }
    private static boolean doubles(ItemStack item){return plain(item) && 2L*item.getAmount()<=item.getMaxStackSize();}
    private static boolean empty(ItemStack stack){return stack==null || stack.getType().isAir();}
    private static boolean nearby(Location loc,Location origin) {
        return loc!=null && loc.getWorld()==origin.getWorld() &&
                Double.isFinite(loc.getX()) && Double.isFinite(loc.getY()) && Double.isFinite(loc.getZ()) &&
                Math.abs(loc.getX()-origin.getX())<=1.5 && Math.abs(loc.getY()-origin.getY())<=1.5 &&
                Math.abs(loc.getZ()-origin.getZ())<=1.5;
    }

    static TalismanAdmission.Plan caveman(BlockDropItemEvent event) {
        var original=MinerTalismanDrops.plan(event);
        var p=event.getPlayer();
        if(original==null || p.getPotionEffect(PotionEffectType.HASTE)!=null) return null;
        return new TalismanAdmission.Plan(()->MinerTalismanDrops.isCurrent(original) &&
                p.getPotionEffect(PotionEffectType.HASTE)==null,roll->
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE,600,1)));
    }

    private record CropSnapshot(String state,PlayerInventory inventory,int selected,ItemStack tool,
                                List<Item> entities,List<ItemStack> stacks,List<Location> locations,int index){}
    private static CropSnapshot cropSnapshot(BlockDropItemEvent event) {
        if(event.isCancelled()) return null;
        var p=event.getPlayer();var block=event.getBlock();var state=event.getBlockState();
        var crop=CROPS.get(state.getType());
        if(crop==null || !(state.getBlockData() instanceof Ageable age) || age.getAge()!=age.getMaximumAge() ||
                block.getWorld()!=p.getWorld() || state.getWorld()!=p.getWorld() || !state.getBlock().equals(block) ||
                !block.getWorld().isChunkLoaded(block.getX()>>4,block.getZ()>>4) || !block.getType().isAir()) return null;
        var inv=p.getInventory();
        int held=inv.getHeldItemSlot();
        if(held<0 || held>8) return null;
        var tool=inv.getItem(held);
        if(!empty(tool)) {
            var plain=ItemStack.of(tool.getType());
            if(RebarItem.isRebarItem(tool) || StormStaffCharge.reserved(tool) ||
                    !tool.getPersistentDataContainer().getKeys().isEmpty() ||
                    !Objects.equals(tool.getData(DataComponentTypes.ITEM_MODEL),plain.getData(DataComponentTypes.ITEM_MODEL)) ||
                    !Objects.equals(tool.getData(DataComponentTypes.CUSTOM_MODEL_DATA),plain.getData(DataComponentTypes.CUSTOM_MODEL_DATA)))
                return null;
        }
        var list=event.getItems();
        if(list.isEmpty() || list.size()>MAX_DROPS) return null;
        var entities=new java.util.ArrayList<Item>();
        var stacks=new java.util.ArrayList<ItemStack>();
        var locations=new java.util.ArrayList<Location>();
        var origin=block.getLocation().add(.5,.5,.5);
        int selected=-1;
        for(var item:list) {
            if(item==null || item.isDead() || entities.contains(item) || item.getWorld()!=p.getWorld() ||
                    !nearby(item.getLocation(),origin)) return null;
            var stack=item.getItemStack();
            if(!plain(stack)) return null;
            if(stack.getType()==crop.produce()) {
                if(selected!=-1 || !doubles(stack)) return null;
                selected=entities.size();
            } else if(!crop.extras().contains(stack.getType())) return null;
            entities.add(item);stacks.add(stack.clone());locations.add(item.getLocation().clone());
        }
        return selected<0?null:new CropSnapshot(state.getBlockData().getAsString(),inv,held,
                empty(tool)?null:tool.clone(),List.copyOf(entities),List.copyOf(stacks),List.copyOf(locations),selected);
    }
    static TalismanAdmission.Plan farmer(BlockDropItemEvent event) {
        var before=cropSnapshot(event);
        if(before==null) return null;
        return new TalismanAdmission.Plan(()->sameCrop(before,cropSnapshot(event)),roll->{
            if(!sameCrop(before,cropSnapshot(event))) return false;
            var item=before.entities().get(before.index());
            var stack=before.stacks().get(before.index());
            var result=stack.asQuantity(stack.getAmount()*2);
            item.setItemStack(result);
            return result.equals(item.getItemStack());
        });
    }

    private static boolean sameCrop(CropSnapshot a,CropSnapshot b) {
        return b!=null && a.inventory()==b.inventory() && a.selected()==b.selected() &&
                Objects.equals(a.tool(),b.tool()) && a.state().equals(b.state()) && a.index()==b.index() &&
                a.entities().equals(b.entities()) && a.stacks().equals(b.stacks()) && a.locations().equals(b.locations());
    }

    private static boolean validHunter(EntityDeathEvent event,Player p) {
        var mob=event.getEntity();
        if(event.isCancelled() || !HUNTER.containsKey(mob.getType()) || mob.getWorld()!=p.getWorld() ||
                event.getDamageSource().getCausingEntity()!=p || mob instanceof InventoryHolder ||
                mob.getCanPickupItems() || !mob.getPersistentDataContainer().getKeys().isEmpty() ||
                mob instanceof org.bukkit.entity.Ageable age && !age.isAdult()) return false;
        var equipment=mob.getEquipment();
        return equipment==null || (empty(equipment.getItemInMainHand()) && empty(equipment.getItemInOffHand()) &&
                Arrays.stream(equipment.getArmorContents()).allMatch(RemainingTalismanEffects::empty));
    }
    static TalismanAdmission.Plan hunter(EntityDeathEvent event,Player p) {
        if(!validHunter(event,p)) return null;
        var list=event.getDrops();
        // One original stack only: no partial multi-slot commits.
        if(list.size()!=1) return null;
        var item=list.getFirst();
        if(!doubles(item) || !HUNTER.get(event.getEntityType()).contains(item.getType())) return null;
        var before=item.clone();
        int xp=event.getDroppedExp();
        java.util.function.BooleanSupplier current=()->validHunter(event,p) &&
                event.getDrops()==list && list.size()==1 && before.equals(list.getFirst()) && event.getDroppedExp()==xp;
        return new TalismanAdmission.Plan(current,roll->{
            if(!current.getAsBoolean()) return false;
            var result=before.asQuantity(before.getAmount()*2);
            list.set(0,result);
            return list.size()==1 && result.equals(list.getFirst());
        });
    }

    private record ArrowSnapshot(Arrow arrow,AbstractSkeleton shooter,Vector velocity,Location location){}
    private static ArrowSnapshot arrowSnapshot(ProjectileHitEvent event,Player p) {
        if(event.isCancelled() || event.getHitEntity()!=p || event.getHitBlock()!=null ||
                !(event.getEntity() instanceof Arrow arrow) || !arrow.isValid() || arrow.isDead() ||
                arrow.getWorld()!=p.getWorld() || !(arrow.getShooter() instanceof AbstractSkeleton shooter) ||
                shooter.getWorld()!=p.getWorld() || arrow.getPierceLevel()!=0 ||
                arrow.getPickupStatus()!=AbstractArrow.PickupStatus.DISALLOWED ||
                !arrow.getPersistentDataContainer().getKeys().isEmpty() ||
                !ItemStack.of(Material.ARROW).isSimilar(arrow.getItemStack())) return null;
        var v=arrow.getVelocity();
        if(!Double.isFinite(v.getX()) || !Double.isFinite(v.getY()) || !Double.isFinite(v.getZ()) ||
                v.lengthSquared()<.01 || v.lengthSquared()>16) return null;
        var location=arrow.getLocation();
        var target=p.getLocation();
        if(location.getWorld()!=target.getWorld() || location.distanceSquared(target)>16 ||
                !arrow.getWorld().isChunkLoaded(location.getBlockX()>>4,location.getBlockZ()>>4)) return null;
        return new ArrowSnapshot(arrow,shooter,v.clone(),location.clone());
    }
    static TalismanAdmission.Plan whirlwind(ProjectileHitEvent event,Player p) {
        var before=arrowSnapshot(event,p);
        if(before==null) return null;
        return new TalismanAdmission.Plan(()->before.equals(arrowSnapshot(event,p)),roll->{
            if(!before.equals(arrowSnapshot(event,p))) return false;
            var arrow=before.arrow();
            // Mark before mutation: a partial write cannot become another
            // reflection. No shooter reassignment, pickup grant or new entity.
            arrow.getPersistentDataContainer().set(REFLECTED,PersistentDataType.BYTE,(byte)1);
            var reversed=before.velocity().clone().multiply(-1);
            arrow.setVelocity(reversed);
            if(arrow.getVelocity().distanceSquared(reversed)>1e-8) return false;
            event.setCancelled(true);
            return event.isCancelled();
        });
    }
}
