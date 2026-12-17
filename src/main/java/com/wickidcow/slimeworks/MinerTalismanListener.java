package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

/** Opt-in Miner admission, modifying only an existing native drop proposal. */
public final class MinerTalismanListener implements Listener {
    public static final NamespacedKey ORDINARY=new NamespacedKey("slimeworks","miner_talisman");
    public static final NamespacedKey ENDER=new NamespacedKey("slimeworks","ender_miner_talisman");
    public static final String PERMISSION="slimeworks.talismans.miner.use";
    public static final int MAX_TRACKED_ATTEMPTS=4096;
    private static boolean active;
    // Paper event instances use object identity. Weak keys avoid retaining
    // completed events/players/orbs. Bound even plugin-retained event objects;
    // if saturated, simply decline new bonuses, never evict live attempts.
    private static final WeakHashMap<BlockDropItemEvent,Boolean> attempts=new WeakHashMap<>();
    private final ItemStack ordinary,ender;
    private final BiPredicate<Player,NamespacedKey> research;
    private final IntSupplier roll;
    private final Logger logger;
    private boolean reported;

    public MinerTalismanListener(SlimeworksItems items,Logger logger) {
        this(items,logger,(p,id)->Research.canPlayerUse(p,id,false),()->ThreadLocalRandom.current().nextInt(100));
    }

    /** Deterministic fixture seam; production registration is startup-gated. */
    public MinerTalismanListener(SlimeworksItems items,Logger logger,
                                BiPredicate<Player,NamespacedKey> research,IntSupplier roll) {
        ordinary=items.minerTalismanTemplate();
        ender=items.enderMinerTalismanTemplate();
        this.logger=Objects.requireNonNull(logger);
        this.research=Objects.requireNonNull(research);
        this.roll=Objects.requireNonNull(roll);
    }

    private enum Area { STORAGE, OFFHAND, ENDER_CHEST }
    private record Possession(Area area,Inventory inventory,int slot,NamespacedKey id,ItemStack item) {
        boolean unchanged(Player player) {
            if(inventory!=(area==Area.ENDER_CHEST?player.getEnderChest():player.getInventory())) return false;
            ItemStack current=area==Area.OFFHAND?((PlayerInventory)inventory).getItemInOffHand():inventory.getItem(slot);
            return item.equals(current);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onDrops(BlockDropItemEvent event) {
        if(!Bukkit.isPrimaryThread() || active || event==null || event.isCancelled()) return;
        active=true;
        try {
            if(attempts.containsKey(event)) return;
            var player=event.getPlayer();
            // Permissions default to false. Denied players must not pay
            // for native drop snapshots, tool metadata or inventory scans.
            // Authorization still checks permission after callbacks.
            if(player==null || !player.hasPermission(PERMISSION)) return;
            var plan=MinerTalismanDrops.plan(event);
            if(plan==null) return;
            var candidate=choose(player);
            if(candidate==null || !authorized(player,plan,candidate)) return;
            if(attempts.size()>=MAX_TRACKED_ATTEMPTS) return;
            // Claim the roll before callbacks. A miss or exception cannot
            // be retried by redispatching the same retained event instance.
            attempts.put(event,Boolean.TRUE);
            int value=roll.getAsInt();
            if(value<0 || value>=MinerTalismanDrops.CHANCE) return;
            if(!authorized(player,plan,candidate)) return;
            MinerTalismanDrops.apply(plan,value);
        } catch(RuntimeException failure) {
            if(!reported) {
                reported=true;
                logger.warning("Miner Talisman admission failed (first failure this startup): "+
                        failure.getClass().getSimpleName());
            }
        } finally {
            active=false;
        }
    }

    private boolean authorized(Player player,MinerTalismanDrops.Plan plan,Possession candidate) {
        return MinerTalismanDrops.isCurrent(plan) && player.hasPermission(PERMISSION) &&
                research.test(player,candidate.id()) && player.hasPermission(PERMISSION) &&
                candidate.unchanged(player) && MinerTalismanDrops.isCurrent(plan);
    }

    private Possession choose(Player player) {
        var inv=player.getInventory();
        var slots=inv.getStorageContents();
        if(slots.length!=36) return null;
        var off=inv.getItemInOffHand();
        var normal=find(slots,Area.STORAGE,inv,ORDINARY,ordinary);
        if(normal==null && matches(ordinary,off,ORDINARY))
            normal=new Possession(Area.OFFHAND,inv,-1,ORDINARY,off.clone());
        var upgraded=find(slots,Area.STORAGE,inv,ENDER,ender);
        if(upgraded==null && matches(ender,off,ENDER))
            upgraded=new Possession(Area.OFFHAND,inv,-1,ENDER,off.clone());
        if(!player.hasPermission(PERMISSION)) return null;
        if(normal!=null && research.test(player,ORDINARY)) return normal;
        if(upgraded==null) {
            var chest=player.getEnderChest();
            var contents=chest.getContents();
            if(contents.length!=27) return null;
            upgraded=find(contents,Area.ENDER_CHEST,chest,ENDER,ender);
        }
        return upgraded!=null && research.test(player,ENDER)?upgraded:null;
    }

    private static Possession find(ItemStack[] slots,Area area,Inventory inventory,NamespacedKey id,ItemStack template) {
        for(int slot=0;slot<slots.length;slot++)
            if(matches(template,slots[slot],id)) return new Possession(area,inventory,slot,id,slots[slot].clone());
        return null;
    }

    private static boolean matches(ItemStack template,ItemStack item,NamespacedKey id) {
        return item!=null && item.getAmount()>0 && item.getAmount()<=item.getMaxStackSize() &&
                template.isSimilar(item) && RebarItem.isRebarItem(item,id);
    }
}
