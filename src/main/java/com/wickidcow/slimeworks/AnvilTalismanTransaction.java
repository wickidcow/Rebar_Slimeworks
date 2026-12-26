package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.logging.Logger;

/**
 * Guarded pre-break transaction. Not registered by the installation yet.
 * Never inserts or replaces the damaged tool: the only equipment write is
 * the original event item's DAMAGE component. Paper primary thread only.
 */
public final class AnvilTalismanTransaction implements Listener {
    public static final String PERMISSION = "slimeworks.talismans.anvil.use";
    public enum Status { REPAIRED, INVALID, DENIED, CHANGED, DEBIT_FAILED, RECONCILIATION_REQUIRED }
    private static boolean active;
    private final ItemStack ordinary, ender;
    private final BiPredicate<Player,NamespacedKey> research;
    private final Logger logger;
    private boolean admissionFailureReported;

    public AnvilTalismanTransaction(SlimeworksItems items, Logger logger) {
        this(items,logger,(p,id)->Research.canPlayerUse(p,id,false));
    }

    /** Deterministic research seam for disposable native fixtures. */
    public AnvilTalismanTransaction(SlimeworksItems items,Logger logger,
                                    BiPredicate<Player,NamespacedKey> research) {
        ordinary=items.anvilTalismanTemplate();
        ender=items.enderAnvilTalismanTemplate();
        this.research=Objects.requireNonNull(research);
        this.logger=Objects.requireNonNull(logger);
    }

    private enum Area { STORAGE, OFFHAND, ENDER_CHEST }

    private record Possession(Area area,Inventory inventory,int slot,NamespacedKey id,ItemStack before) {
        boolean current(Player player) {
            return inventory==(area==Area.ENDER_CHEST?player.getEnderChest():player.getInventory());
        }
        ItemStack read() {
            return area==Area.OFFHAND?((PlayerInventory)inventory).getItemInOffHand():inventory.getItem(slot);
        }
        void write(ItemStack item) {
            var copy=item==null?null:item.clone();
            if(area==Area.OFFHAND) ((PlayerInventory)inventory).setItemInOffHand(copy);
            else inventory.setItem(slot,copy);
        }
    }

    /**
     * PlayerItemDamageEvent supplies an item, not a slot. Admit only a
     * unique exact match among storage/offhand that is currently in a hand.
     * Equality alone is not proof of native reference identity; verify the
     * repaired hand after editing the event item, before cancelling damage.
     */
    private record Tool(PlayerInventory inventory,int selected,boolean offhand,ItemStack before,ItemStack after) {
        static Tool capture(Player player,AnvilTalismanRepair.Plan plan) {
            var inv=player.getInventory();
            int selected=inv.getHeldItemSlot();
            if(selected<0 || selected>8) return null;
            var before=plan.before();
            var off=inv.getItemInOffHand();
            boolean main=before.equals(inv.getItem(selected)), other=before.equals(off);
            if(main==other || count(inv,before)!=1) return null;
            return new Tool(inv,selected,other,before,plan.after());
        }
        ItemStack read() {
            return offhand?inventory.getItemInOffHand():inventory.getItem(selected);
        }
        boolean matchesHand(Player player,ItemStack expected) {
            return player.getInventory()==inventory && inventory.getHeldItemSlot()==selected &&
                    expected.equals(read());
        }
        boolean uniqueBefore(Player player) {
            return matchesHand(player,before) && count(inventory,before)==1;
        }
        private static int count(PlayerInventory inv,ItemStack item) {
            var contents=inv.getStorageContents();
            if(contents.length!=36) return -1;
            int matches=0;
            for(var current:contents) if(item.equals(current)) matches++;
            if(item.equals(inv.getItemInOffHand())) matches++;
            return matches;
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onWear(PlayerItemDamageEvent event) {
        attempt(event);
    }

    public Status attempt(PlayerItemDamageEvent event) {
        if(!Bukkit.isPrimaryThread() || active || event==null || event.isCancelled()) return Status.DENIED;
        active=true;
        try {
            Player player=event.getPlayer();
            if(!eligible(player)) return Status.DENIED;
            ItemStack original=event.getItem();
            var plan=AnvilTalismanRepair.plan(original,event.getDamage());
            if(plan==null) return Status.INVALID;
            var tool=Tool.capture(player,plan);
            if(tool==null) return Status.INVALID;
            var candidate=choose(player,tool.inventory());
            if(candidate==null) return Status.DENIED;
            if(!confirm(player,event,original,plan,tool,candidate,candidate.before())) return Status.CHANGED;
            return spend(player,event,original,plan,tool,candidate);
        } catch(RuntimeException failure) {
            if(!admissionFailureReported) {
                admissionFailureReported=true;
                logger.warning("Anvil Talisman pre-debit admission failed (first failure this startup): "+
                        failure.getClass().getSimpleName());
            }
            return Status.DENIED;
        } finally {
            active=false;
        }
    }

    private Possession choose(Player player,PlayerInventory inventory) {
        var storage=inventory.getStorageContents();
        if(storage.length!=36) return null;
        var offhand=inventory.getItemInOffHand();
        var first=find(storage,Area.STORAGE,inventory,AnvilTalismanRepair.ORDINARY,ordinary);
        if(first==null && matches(ordinary,offhand,AnvilTalismanRepair.ORDINARY))
            first=new Possession(Area.OFFHAND,inventory,-1,AnvilTalismanRepair.ORDINARY,offhand.clone());
        var second=find(storage,Area.STORAGE,inventory,AnvilTalismanRepair.ENDER,ender);
        if(second==null && matches(ender,offhand,AnvilTalismanRepair.ENDER))
            second=new Possession(Area.OFFHAND,inventory,-1,AnvilTalismanRepair.ENDER,offhand.clone());
        if(!player.hasPermission(PERMISSION) || !eligible(player)) return null;
        if(first!=null && research.test(player,first.id())) return first;
        if(second==null) {
            var chest=player.getEnderChest();
            var contents=chest.getContents();
            if(contents.length!=27) return null;
            second=find(contents,Area.ENDER_CHEST,chest,AnvilTalismanRepair.ENDER,ender);
        }
        return second!=null && research.test(player,second.id())?second:null;
    }

    private boolean confirm(Player player,PlayerItemDamageEvent event,ItemStack original,
                            AnvilTalismanRepair.Plan plan,Tool tool,Possession candidate,ItemStack expected) {
        return eligible(player) && !event.isCancelled() && player.hasPermission(PERMISSION) &&
                research.test(player,candidate.id()) && player.hasPermission(PERMISSION) &&
                eligible(player) && !event.isCancelled() && event.getItem()==original &&
                event.getDamage()==plan.incoming() && tool.before().equals(original) &&
                tool.uniqueBefore(player) && candidate.current(player) &&
                same(expected,candidate.read());
    }

    private Status spend(Player player,PlayerItemDamageEvent event,ItemStack original,
                         AnvilTalismanRepair.Plan plan,Tool tool,Possession candidate) {
        ItemStack remainder=candidate.before().getAmount()==1?null:
                candidate.before().asQuantity(candidate.before().getAmount()-1);
        boolean repairStarted=false;
        try {
            candidate.write(remainder);
            if(!candidate.current(player) || !same(remainder,candidate.read()) ||
                    !confirm(player,event,original,plan,tool,candidate,remainder))
                return refund(player,candidate,remainder,Status.CHANGED);
            // After this boundary a tool write may have taken effect. Do not
            // refund, replace or resurrect equipment on an uncertain result.
            repairStarted=true;
            if(!AnvilTalismanRepair.repairOriginal(original,event.getDamage(),plan) ||
                    !tool.matchesHand(player,tool.after()) || !candidate.current(player) ||
                    !same(remainder,candidate.read()))
                return uncertain("repair or debit not observed in the original slot");
            event.setCancelled(true);
            if(!event.isCancelled()) return uncertain("damage cancellation not observed");
            return Status.REPAIRED;
        } catch(RuntimeException failure) {
            logger.warning("Anvil Talisman debit/repair failed: "+failure);
            return repairStarted?uncertain("original tool write may have acted"):
                    refund(player,candidate,remainder,Status.DEBIT_FAILED);
        }
    }

    private Status refund(Player player,Possession candidate,ItemStack remainder,Status cleanFailure) {
        try {
            if(!player.isOnline() || player.isDead() || !candidate.current(player))
                return uncertain("player or source inventory changed before refund");
            var current=candidate.read();
            if(same(candidate.before(),current)) return cleanFailure;
            if(same(remainder,current)) {
                try { candidate.write(candidate.before()); }
                catch(RuntimeException failure) { logger.warning("Anvil Talisman refund write failed: "+failure); }
                if(candidate.current(player) && same(candidate.before(),candidate.read())) return cleanFailure;
            }
        } catch(RuntimeException failure) {
            logger.warning("Anvil Talisman refund read failed: "+failure);
        }
        return uncertain("source slot changed or refund unverified");
    }

    private Status uncertain(String reason) {
        logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Anvil Talisman): "+reason+
                "; do not automatically grant a replacement tool or talisman");
        return Status.RECONCILIATION_REQUIRED;
    }

    private static Possession find(ItemStack[] contents,Area area,Inventory inventory,NamespacedKey id,ItemStack template) {
        for(int slot=0;slot<contents.length;slot++)
            if(matches(template,contents[slot],id)) return new Possession(area,inventory,slot,id,contents[slot].clone());
        return null;
    }
    private static boolean matches(ItemStack template,ItemStack item,NamespacedKey id) {
        return item!=null && item.getAmount()>0 && item.getAmount()<=item.getMaxStackSize() &&
                template.isSimilar(item) && RebarItem.isRebarItem(item,id);
    }
    private static boolean same(ItemStack expected,ItemStack observed) {
        return expected==null?observed==null||observed.getType().isAir():expected.equals(observed);
    }
    private static boolean eligible(Player player) {
        return player.isOnline() && !player.isDead() &&
                (player.getGameMode()==GameMode.SURVIVAL || player.getGameMode()==GameMode.ADVENTURE);
    }
}
