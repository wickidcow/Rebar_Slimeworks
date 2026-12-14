package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.logging.Logger;

/** Opt-in nonconsuming enchant-table bonus; never edits equipment directly. */
public final class MagicianTalismanListener implements Listener {
    public static final NamespacedKey ORDINARY=new NamespacedKey("slimeworks","magician_talisman");
    public static final NamespacedKey ENDER=new NamespacedKey("slimeworks","ender_magician_talisman");
    public static final String PERMISSION="slimeworks.talismans.magician.use";
    public static final int MAX_TRACKED_ATTEMPTS=4096;
    private static boolean active;
    // Bound weak event keys; no eviction of live attempts and no scheduled cleanup.
    private static final WeakHashMap<EnchantItemEvent,Boolean> attempts=new WeakHashMap<>();
    private final ItemStack ordinary,ender;
    private final MagicianTalismanEnchantment enchantments=new MagicianTalismanEnchantment();
    private final BiPredicate<Player,NamespacedKey> research;
    private final IntSupplier roll;
    private final IntUnaryOperator choose;
    private final Logger logger;
    private boolean reported;

    public MagicianTalismanListener(SlimeworksItems items,Logger logger) {
        this(items,logger,(p,id)->Research.canPlayerUse(p,id,false),
                ()->ThreadLocalRandom.current().nextInt(100),bound->ThreadLocalRandom.current().nextInt(bound));
    }

    /** Deterministic fixture seam; not installed in the default plugin. */
    public MagicianTalismanListener(SlimeworksItems items,Logger logger,BiPredicate<Player,NamespacedKey> research,
                                   IntSupplier roll,IntUnaryOperator choose) {
        ordinary=items.magicianTalismanTemplate();
        ender=items.enderMagicianTalismanTemplate();
        this.logger=Objects.requireNonNull(logger);
        this.research=Objects.requireNonNull(research);
        this.roll=Objects.requireNonNull(roll);
        this.choose=Objects.requireNonNull(choose);
    }

    private enum Area { STORAGE, OFFHAND, ENDER_CHEST }
    private record Possession(Area area,Inventory inventory,int slot,NamespacedKey id,ItemStack item) {
        boolean unchanged(Player player) {
            if(inventory!=(area==Area.ENDER_CHEST?player.getEnderChest():player.getInventory())) return false;
            var current=area==Area.OFFHAND?((PlayerInventory)inventory).getItemInOffHand():inventory.getItem(slot);
            return item.equals(current);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onEnchant(EnchantItemEvent event) {
        if(!Bukkit.isPrimaryThread() || active || event==null || event.isCancelled()) return;
        active=true;
        try {
            if(attempts.containsKey(event)) return;
            var player=event.getEnchanter();
            // Enchantment-registry offer analysis is unnecessary for
            // denied players. Preserve later independent authorization
            // and the snapshot-before-research ordering.
            if(player==null || !player.hasPermission(PERMISSION)) return;
            var plan=enchantments.plan(event);
            if(plan==null) return;
            var candidate=possess(player);
            if(candidate==null || !authorized(player,plan,candidate) || attempts.size()>=MAX_TRACKED_ATTEMPTS) return;
            attempts.put(event,Boolean.TRUE);
            int value=roll.getAsInt();
            if(value<0 || value>=MagicianTalismanEnchantment.CHANCE ||
                    !authorized(player,plan,candidate)) return;
            int choice=choose.applyAsInt(plan.choices().size());
            if(choice<0 || choice>=plan.choices().size() || !authorized(player,plan,candidate)) return;
            enchantments.apply(plan,value,choice);
        } catch(RuntimeException failure) {
            if(!reported) {
                reported=true;
                logger.warning("Magician Talisman admission failed (first failure this startup): "+
                        failure.getClass().getSimpleName());
            }
        } finally {active=false;}
    }

    private boolean authorized(Player player,MagicianTalismanEnchantment.Plan plan,Possession candidate) {
        return enchantments.isCurrent(plan) && player.hasPermission(PERMISSION) &&
                research.test(player,candidate.id()) && player.hasPermission(PERMISSION) &&
                candidate.unchanged(player) && enchantments.isCurrent(plan);
    }

    private Possession possess(Player player) {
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
