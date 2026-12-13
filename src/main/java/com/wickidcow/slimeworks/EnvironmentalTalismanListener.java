package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.logging.Logger;

/** Shared event-only consumable protection. Paper primary thread; no tick scans. */
public final class EnvironmentalTalismanListener implements Listener {
    public static final int DURATION = 3600;
    // Single guard across all families and listener instances.
    private static boolean active;
    public enum Family {
        FIRE(EntityDamageEvent.DamageCause.FIRE_TICK,"firefighter","fire_talisman",PotionEffectType.FIRE_RESISTANCE),
        WATER(EntityDamageEvent.DamageCause.DROWNING,"waterbreather","water_talisman",PotionEffectType.WATER_BREATHING),
        LAVA(EntityDamageEvent.DamageCause.LAVA,"lavawalker","lava_talisman",PotionEffectType.FIRE_RESISTANCE);
        private final EntityDamageEvent.DamageCause cause;
        private final String permission;
        private final NamespacedKey ordinary, ender;
        private final PotionEffectType effect;
        Family(EntityDamageEvent.DamageCause cause,String name,String id,PotionEffectType effect) {
            this.cause=cause;
            this.permission="slimeworks.talismans."+name+".use";
            this.ordinary=new NamespacedKey("slimeworks",id);
            this.ender=new NamespacedKey("slimeworks","ender_"+id);
            this.effect=effect;
        }
        public EntityDamageEvent.DamageCause cause() { return cause; }
        public String permission() { return permission; }
        public NamespacedKey ordinaryId() { return ordinary; }
        public NamespacedKey enderId() { return ender; }
        public PotionEffectType effect() { return effect; }
    }
    private record Supply(Family family,ItemStack ordinary,ItemStack ender) {}
    private final Map<EntityDamageEvent.DamageCause,Supply> supplies;
    private final Logger logger;
    private final BiPredicate<Player,NamespacedKey> research;

    public EnvironmentalTalismanListener(SlimeworksItems items,Logger logger) {
        this(items,logger,(p,id)->Research.canPlayerUse(p,id,false));
    }

    /** Deterministic research seam for disposable native fixtures. */
    public EnvironmentalTalismanListener(SlimeworksItems items,Logger logger,
                                           BiPredicate<Player,NamespacedKey> research) {
        supplies=Map.of(
                Family.FIRE.cause(),new Supply(Family.FIRE,items.fireTalisman(),items.enderFireTalisman()),
                Family.WATER.cause(),new Supply(Family.WATER,items.waterTalisman(),items.enderWaterTalisman()),
                Family.LAVA.cause(),new Supply(Family.LAVA,items.lavaTalisman(),items.enderLavaTalisman()));
        this.logger=Objects.requireNonNull(logger);
        this.research=Objects.requireNonNull(research);
    }

    private enum Area { STORAGE,OFFHAND,ENDER_CHEST }

    private record Possession(Area area,Inventory inventory,int slot,NamespacedKey id,ItemStack before) {
        boolean current(Player p) {
            return inventory == (area==Area.ENDER_CHEST ? p.getEnderChest() : p.getInventory());
        }
        ItemStack read() {
            return area==Area.OFFHAND ? ((PlayerInventory)inventory).getItemInOffHand() : inventory.getItem(slot);
        }
        void write(ItemStack item) {
            ItemStack copy=item==null?null:item.clone();
            if (area==Area.OFFHAND) ((PlayerInventory)inventory).setItemInOffHand(copy);
            else inventory.setItem(slot,copy);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onDamage(EntityDamageEvent event) {
        if (!Bukkit.isPrimaryThread() || active || !(event.getEntity() instanceof Player player)) return;
        Supply supply=supplies.get(event.getCause());
        if (supply==null) return;
        active=true;
        try {
            Family family=supply.family();
            if (!eligible(player,event,family)) return;
            // Capture exact candidate snapshots before authorization callbacks.
            Possession candidate=choose(player,event,supply);
            if (candidate==null || !authorized(player,event,family,candidate) ||
                    !candidate.current(player) || !same(candidate.before(),candidate.read())) return;
            spend(player,event,family,candidate);
        } catch (RuntimeException failure) {
            logger.warning("Environmental Talisman authorization failed: "+failure);
        } finally {
            active=false;
        }
    }

    private Possession choose(Player player,EntityDamageEvent event,Supply supply) {
        Family family=supply.family();
        var inventory=player.getInventory();
        var storage=inventory.getStorageContents();
        if (storage.length!=36) return null;
        var offhand=inventory.getItemInOffHand();
        var ordinary=find(storage,Area.STORAGE,inventory,family.ordinaryId(),supply.ordinary());
        if (ordinary==null && matches(supply.ordinary(),offhand))
            ordinary=new Possession(Area.OFFHAND,inventory,-1,family.ordinaryId(),offhand.clone());
        var carriedEnder=find(storage,Area.STORAGE,inventory,family.enderId(),supply.ender());
        if (carriedEnder==null && matches(supply.ender(),offhand))
            carriedEnder=new Possession(Area.OFFHAND,inventory,-1,family.enderId(),offhand.clone());
        if (!player.hasPermission(family.permission()) || !eligible(player,event,family)) return null;
        // If a carried ordinary item is authorized, don't silently switch
        // to another item after it changes. The caller rechecks its snapshot.
        if (ordinary!=null && research.test(player,ordinary.id())) return ordinary;
        if (carriedEnder==null) {
            var chest=player.getEnderChest();
            var contents=chest.getContents();
            if (contents.length!=27) return null;
            carriedEnder=find(contents,Area.ENDER_CHEST,chest,family.enderId(),supply.ender());
        }
        return carriedEnder!=null && research.test(player,carriedEnder.id()) ? carriedEnder : null;
    }

    private boolean authorized(Player player,EntityDamageEvent event,Family family,Possession candidate) {
        return eligible(player,event,family) && player.hasPermission(family.permission()) &&
                research.test(player,candidate.id()) && player.hasPermission(family.permission()) &&
                eligible(player,event,family);
    }

    private void spend(Player player,EntityDamageEvent event,Family family,Possession candidate) {
        ItemStack after=candidate.before().getAmount()==1?null:
                candidate.before().asQuantity(candidate.before().getAmount()-1);
        boolean effectStarted=false;
        try {
            candidate.write(after);
            if (!candidate.current(player) || !same(after,candidate.read()) ||
                    !authorized(player,event,family,candidate) ||
                    !candidate.current(player) || !same(after,candidate.read())) {
                refund(player,candidate,after);
                return;
            }
            effectStarted=true;
            boolean applied=player.addPotionEffect(new PotionEffect(family.effect(),DURATION,0));
            var observed=player.getPotionEffect(family.effect());
            if (!applied && observed==null) {
                // An explicit native rejection with no observed effect is
                // refundable only to the same attributable inventory slot.
                refund(player,candidate,after);
                return;
            }
            if (applied && observed!=null && observed.getDuration()!=0 && player.isOnline() && !player.isDead() &&
                    candidate.current(player) && same(after,candidate.read())) {
                // Native effect now owns subsequent protection; do not
                // mutate health, air supply, fire ticks or future damage.
                event.setCancelled(true);
                return;
            }
            uncertain("native effect/debit not confirmed");
        } catch (RuntimeException failure) {
            logger.warning("Environmental Talisman activation failed: "+failure);
            if (effectStarted) uncertain("effect dispatch may have acted");
            else refund(player,candidate,after);
        }
    }

    private void refund(Player player,Possession candidate,ItemStack after) {
        try {
            if (!player.isOnline() || player.isDead() || !candidate.current(player)) {
                uncertain("player or source inventory changed before refund");
                return;
            }
            var current=candidate.read();
            if (same(candidate.before(),current)) return;
            if (same(after,current)) {
                try { candidate.write(candidate.before()); }
                catch (RuntimeException failure) {
                    logger.warning("Environmental Talisman refund write failed: "+failure);
                }
                if (candidate.current(player) && same(candidate.before(),candidate.read())) return;
            }
        } catch (RuntimeException failure) {
            logger.warning("Environmental Talisman refund failed: "+failure);
        }
        uncertain("slot changed or refund not verified");
    }

    private void uncertain(String reason) {
        logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Environmental Talisman): "+reason+
                "; no automatic additional item grant");
    }

    private static Possession find(ItemStack[] contents,Area area,Inventory inventory,
                                   NamespacedKey id,ItemStack template) {
        for (int slot=0;slot<contents.length;slot++)
            if (matches(template,contents[slot]))
                return new Possession(area,inventory,slot,id,contents[slot].clone());
        return null;
    }

    private static boolean matches(ItemStack template,ItemStack item) {
        return item!=null && item.getAmount()>0 && item.getAmount()<=item.getMaxStackSize() && template.isSimilar(item);
    }

    private static boolean same(ItemStack expected,ItemStack observed) {
        return expected==null?observed==null||observed.getType().isAir():expected.equals(observed);
    }

    private static boolean eligible(Player player,EntityDamageEvent event,Family family) {
        return !event.isCancelled() && event.getCause()==family.cause() &&
                Double.isFinite(event.getFinalDamage()) && event.getFinalDamage()>0 &&
                player.isOnline() && !player.isDead() &&
                (player.getGameMode()==GameMode.SURVIVAL || player.getGameMode()==GameMode.ADVENTURE) &&
                (family!=Family.FIRE || player.getFireTicks()>0) && player.getPotionEffect(family.effect())==null;
    }
}
