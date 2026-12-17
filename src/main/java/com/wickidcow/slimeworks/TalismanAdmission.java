package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Bounded, read-only admission shared by supplemental core and future addon
 * talismans. A module supplies its own reviewed, registered templates and
 * native event proposal; this service does not register items or listeners.
 */
public final class TalismanAdmission {
    public record Spec(NamespacedKey ordinary,NamespacedKey ender,String permission,int chance) {
        public Spec {
            Objects.requireNonNull(ordinary);Objects.requireNonNull(ender);Objects.requireNonNull(permission);
            if(ordinary.equals(ender) || !"slimeworks".equals(ordinary.getNamespace()) ||
                    !"slimeworks".equals(ender.getNamespace()) ||
                    !permission.startsWith("slimeworks.") || permission.length()=="slimeworks.".length() ||
                    chance<1 || chance>100)
                throw new IllegalArgumentException("Invalid native talisman pair");
        }
        public NamespacedKey id(boolean upgraded){return upgraded?ender:ordinary;}
    }
    public record Supply(Spec spec,ItemStack ordinary,ItemStack ender) {
        public Supply {
            Objects.requireNonNull(spec);
            ordinary=Objects.requireNonNull(ordinary).clone();ender=Objects.requireNonNull(ender).clone();
            if(ordinary.getType()!=Material.EMERALD || ender.getType()!=Material.EMERALD)
                throw new IllegalArgumentException("Expected mapped Emerald talisman pair");
        }
        @Override public ItemStack ordinary(){return ordinary.clone();}
        @Override public ItemStack ender(){return ender.clone();}
    }
    public record Plan(BooleanSupplier current,IntPredicate apply) {
        public Plan {Objects.requireNonNull(current);Objects.requireNonNull(apply);}
    }
    private static final int MAX_TRACKED=4096,MAX_PAIRS=32;
    private final Map<Spec,Supply> supplies;
    // Shared across all instances and addon modules. Claim by ordinary ID,
    // not probability/permission, so a second spec cannot replay the pair.
    private static final WeakHashMap<Object,Set<NamespacedKey>> attempts=new WeakHashMap<>();
    private static boolean active;
    private final BiPredicate<Player,NamespacedKey> research;
    private final IntSupplier roll;
    private final Logger logger;
    private boolean reported;
    public TalismanAdmission(List<Supply> pairs,BiPredicate<Player,NamespacedKey> research,
                             IntSupplier roll,Logger logger) {
        if(pairs.isEmpty() || pairs.size()>MAX_PAIRS) throw new IllegalArgumentException("Invalid pair count");
        var bySpec=new HashMap<Spec,Supply>();
        var ids=new HashSet<NamespacedKey>();
        for(var supply:pairs) {
            if(!ids.add(supply.spec().ordinary()) || !ids.add(supply.spec().ender()) ||
                    bySpec.put(supply.spec(),supply)!=null) throw new IllegalArgumentException("Duplicate talisman identity");
        }
        supplies=Map.copyOf(bySpec);
        this.research=Objects.requireNonNull(research);this.roll=Objects.requireNonNull(roll);
        this.logger=Objects.requireNonNull(logger);
    }
    private enum Area { STORAGE,OFFHAND,ENDER }
    private record Possession(Area area,Inventory inventory,int slot,NamespacedKey id,ItemStack snapshot) {
        boolean unchanged(Player player) {
            if(inventory!=(area==Area.ENDER?player.getEnderChest():player.getInventory())) return false;
            var live=area==Area.OFFHAND?((PlayerInventory)inventory).getItemInOffHand():inventory.getItem(slot);
            return snapshot.equals(live);
        }
    }

    public boolean attempt(Spec spec,Object eventKey,Player player,Supplier<Plan> prepare) {
        if(!Bukkit.isPrimaryThread() || active || eventKey==null || player==null) return false;
        var supply=supplies.get(spec);
        if(supply==null) return false;
        active=true;
        try {
            var prior=attempts.get(eventKey);
            if((prior!=null && (prior.contains(spec.ordinary()) || prior.size()>=MAX_PAIRS)) ||
                    (prior==null && attempts.size()>=MAX_TRACKED)) return false;
            // Cheap permission/mode checks precede inventory snapshots and planning.
            if(!eligible(player) || !player.hasPermission(spec.permission())) return false;
            // Locate candidates before costly effect planning, but capture the
            // effect snapshot before research callbacks. At most 36 + 1 + 27
            // slot reads; no full inventory or Ender Chest scan on other events.
            var selection=capture(player,supply);
            if(selection==null) return false;
            var plan=prepare.get();
            if(plan==null) return false;
            // Claim the eligible proposal before calling external research code.
            // A denied, stale or throwing authorization cannot become a second
            // attempt through another listener instance for this same proposal.
            // Cheap unrelated/no-possession/invalid-plan events are not retained.
            attempts.computeIfAbsent(eventKey,key->new HashSet<>()).add(spec.ordinary());
            var candidate=choose(player,supply,selection);
            if(candidate==null || !authorized(spec,player,plan,candidate)) return false;
            int value=roll.getAsInt();
            if(value<0 || value>=spec.chance() || !authorized(spec,player,plan,candidate)) return false;
            return plan.apply().test(value);
        } catch(RuntimeException failure) {
            if(!reported) {reported=true;logger.warning("Slimeworks supplemental talisman admission failed (first runtime failure): "+
                    failure.getClass().getSimpleName());}
            return false;
        } finally {active=false;}
    }
    private boolean authorized(Spec spec,Player p,Plan plan,Possession candidate) {
        return eligible(p) && p.hasPermission(spec.permission()) && plan.current().getAsBoolean() &&
                research.test(p,candidate.id()) && p.hasPermission(spec.permission()) &&
                eligible(p) && candidate.unchanged(p) && plan.current().getAsBoolean();
    }
    private record Selection(Possession normal,Possession upgraded,boolean chestRead){}
    private Selection capture(Player player,Supply supply) {
        var inv=player.getInventory();var slots=inv.getStorageContents();
        if(slots.length!=36) return null;
        var off=inv.getItemInOffHand();
        Possession normal=null,upgraded=null;
        for(int slot=0;slot<slots.length;slot++) {
            var item=slots[slot];
            if(normal==null && matches(supply.ordinary,item,supply.spec().ordinary()))
                normal=new Possession(Area.STORAGE,inv,slot,supply.spec().ordinary(),item.clone());
            else if(upgraded==null && matches(supply.ender,item,supply.spec().ender()))
                upgraded=new Possession(Area.STORAGE,inv,slot,supply.spec().ender(),item.clone());
            if(normal!=null && upgraded!=null) break;
        }
        if(normal==null && matches(supply.ordinary,off,supply.spec().ordinary()))
            normal=new Possession(Area.OFFHAND,inv,-1,supply.spec().ordinary(),off.clone());
        if(upgraded==null && matches(supply.ender,off,supply.spec().ender()))
            upgraded=new Possession(Area.OFFHAND,inv,-1,supply.spec().ender(),off.clone());
        if(normal!=null || upgraded!=null) return new Selection(normal,upgraded,false);
        upgraded=chest(player,supply);
        return upgraded==null?null:new Selection(null,upgraded,true);
    }
    private Possession choose(Player player,Supply supply,Selection selection) {
        var normal=selection.normal();
        if(normal!=null && research.test(player,normal.id())) return normal;
        var upgraded=selection.upgraded();
        if(upgraded==null && !selection.chestRead()) upgraded=chest(player,supply);
        return upgraded!=null && research.test(player,upgraded.id())?upgraded:null;
    }
    private Possession chest(Player player,Supply supply) {
        var chest=player.getEnderChest();var contents=chest.getContents();
        if(contents.length!=27) return null;
        return find(contents,Area.ENDER,chest,supply.spec().ender(),supply.ender);
    }
    private static Possession find(ItemStack[] slots,Area area,Inventory inventory,NamespacedKey id,ItemStack template) {
        for(int slot=0;slot<slots.length;slot++) if(matches(template,slots[slot],id))
            return new Possession(area,inventory,slot,id,slots[slot].clone());
        return null;
    }
    private static boolean matches(ItemStack template,ItemStack item,NamespacedKey id) {
        return item!=null && item.getType()==Material.EMERALD && item.getAmount()>0 &&
                item.getAmount()<=item.getMaxStackSize() && template.isSimilar(item) && RebarItem.isRebarItem(item,id);
    }
    static boolean eligible(Player p) {
        return p.isOnline() && !p.isDead() && (p.getGameMode()==GameMode.SURVIVAL || p.getGameMode()==GameMode.ADVENTURE);
    }
}
