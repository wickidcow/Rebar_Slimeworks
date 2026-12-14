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
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.logging.Logger;

/** Shared event-only environmental and combat consumables. Paper primary thread; no tick scans. */
public final class EnvironmentalTalismanListener implements Listener {
    public static final int DURATION = 3600;
    // Single guard across all families and listener instances.
    private static boolean active;
    public enum Family {
        FIRE(EntityDamageEvent.DamageCause.FIRE_TICK,"firefighter","fire_talisman",PotionEffectType.FIRE_RESISTANCE),
        WATER(EntityDamageEvent.DamageCause.DROWNING,"waterbreather","water_talisman",PotionEffectType.WATER_BREATHING),
        LAVA(EntityDamageEvent.DamageCause.LAVA,"lavawalker","lava_talisman",PotionEffectType.FIRE_RESISTANCE),
        WARRIOR(EntityDamageEvent.DamageCause.ENTITY_ATTACK,"warrior","warrior_talisman",PotionEffectType.STRENGTH,3600,2,100,false),
        KNIGHT(EntityDamageEvent.DamageCause.ENTITY_ATTACK,"knight","knight_talisman",PotionEffectType.REGENERATION,100,3,30,false);
        private final EntityDamageEvent.DamageCause cause;
        private final String permission;
        private final NamespacedKey ordinary, ender;
        private final PotionEffectType effect;
        private final int duration, amplifier, chance;
        private final boolean cancelsDamage;
        Family(EntityDamageEvent.DamageCause cause,String name,String id,PotionEffectType effect) {
            this(cause,name,id,effect,DURATION,0,100,true);
        }
        Family(EntityDamageEvent.DamageCause cause,String name,String id,PotionEffectType effect,
               int duration,int amplifier,int chance,boolean cancelsDamage) {
            this.cause=cause;
            this.duration=duration;
            this.amplifier=amplifier;
            this.chance=chance;
            this.cancelsDamage=cancelsDamage;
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
        public int duration() { return duration; }
        public int amplifier() { return amplifier; }
        public int chance() { return chance; }
        public boolean cancelsDamage() { return cancelsDamage; }
        boolean accepts(EntityDamageEvent.DamageCause actual) {
            if (cancelsDamage) return actual==cause;
            return actual==EntityDamageEvent.DamageCause.ENTITY_ATTACK ||
                    actual==EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK ||
                    actual==EntityDamageEvent.DamageCause.PROJECTILE;
        }
    }
    private record Supply(Family family,ItemStack ordinary,ItemStack ender) {}
    private final Map<EntityDamageEvent.DamageCause,List<Supply>> supplies;
    private final Logger logger;
    private final BiPredicate<Player,NamespacedKey> research;
    private final IntSupplier roll;
    private boolean admissionFailureReported;

    public EnvironmentalTalismanListener(SlimeworksItems items,Logger logger) {
        this(items,logger,(p,id)->Research.canPlayerUse(p,id,false));
    }

    /** Deterministic research seam for disposable native fixtures. */
    public EnvironmentalTalismanListener(SlimeworksItems items,Logger logger,
                                           BiPredicate<Player,NamespacedKey> research) {
        this(items,logger,research,()->ThreadLocalRandom.current().nextInt(100));
    }

    /** Deterministic chance seam for the disposable native fixture. */
    public EnvironmentalTalismanListener(SlimeworksItems items,Logger logger,
                                           BiPredicate<Player,NamespacedKey> research,IntSupplier roll) {
        var combat=List.of(new Supply(Family.WARRIOR,items.warriorTalisman(),items.enderWarriorTalisman()),
                new Supply(Family.KNIGHT,items.knightTalisman(),items.enderKnightTalisman()));
        supplies=Map.of(
                Family.FIRE.cause(),List.of(new Supply(Family.FIRE,items.fireTalisman(),items.enderFireTalisman())),
                Family.WATER.cause(),List.of(new Supply(Family.WATER,items.waterTalisman(),items.enderWaterTalisman())),
                Family.LAVA.cause(),List.of(new Supply(Family.LAVA,items.lavaTalisman(),items.enderLavaTalisman())),
                EntityDamageEvent.DamageCause.ENTITY_ATTACK,combat,
                EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK,combat,
                EntityDamageEvent.DamageCause.PROJECTILE,combat);
        this.logger=Objects.requireNonNull(logger);
        this.research=Objects.requireNonNull(research);
        this.roll=Objects.requireNonNull(roll);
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
        var triggered=supplies.get(event.getCause());
        if (triggered==null) return;
        active=true;
        try {
            for (Supply supply:triggered) {
                Family family=supply.family();
                // Always-installed: skip inventory and potion queries for
                // denied families. Post-callback/debit authorization remains.
                if (!player.hasPermission(family.permission()) || !eligible(player,event,family)) continue;
                // Capture exact candidate snapshots before authorization callbacks.
                Possession candidate=choose(player,event,supply);
                if (candidate==null || !authorized(player,event,family,candidate) ||
                        !candidate.current(player) || !same(candidate.before(),candidate.read())) continue;
                if (family.chance()<100) {
                    int value=roll.getAsInt();
                    if (value<0 || value>=family.chance()) continue;
                    if (!authorized(player,event,family,candidate) || !candidate.current(player) ||
                            !same(candidate.before(),candidate.read())) continue;
                }
                // A failed or uncertain debit/effect stops this dispatch rather
                // than attempting another family over potentially changed state.
                if (!spend(player,event,family,candidate)) return;
            }
        } catch (RuntimeException failure) {
            // Only pre-debit admission/chance failures reach this catch. Keep
            // transaction and reconciliation diagnostics below unsuppressed.
            if (!admissionFailureReported) {
                admissionFailureReported=true;
                logger.warning("Environmental Talisman admission failed (first failure this startup): "
                        +failure.getClass().getSimpleName());
            }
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

    private boolean spend(Player player,EntityDamageEvent event,Family family,Possession candidate) {
        ItemStack after=candidate.before().getAmount()==1?null:
                candidate.before().asQuantity(candidate.before().getAmount()-1);
        boolean effectStarted=false;
        try {
            candidate.write(after);
            if (!candidate.current(player) || !same(after,candidate.read()) ||
                    !authorized(player,event,family,candidate) ||
                    !candidate.current(player) || !same(after,candidate.read())) {
                refund(player,candidate,after);
                return false;
            }
            effectStarted=true;
            boolean applied=player.addPotionEffect(new PotionEffect(family.effect(),family.duration(),family.amplifier()));
            var observed=player.getPotionEffect(family.effect());
            if (!applied && observed==null) {
                // An explicit native rejection with no observed effect is
                // refundable only to the same attributable inventory slot.
                refund(player,candidate,after);
                return false;
            }
            if (applied && confirmsEffect(family,observed) && player.isOnline() && !player.isDead() &&
                    candidate.current(player) && same(after,candidate.read())) {
                // Environmental effects protect the initiating tick.
                // Combat buffs never cancel, reduce or replace the hit.
                if (family.cancelsDamage()) event.setCancelled(true);
                return true;
            }
            uncertain("native effect/debit not confirmed");
        } catch (RuntimeException failure) {
            logger.warning("Environmental Talisman activation failed: "+failure);
            if (effectStarted) uncertain("effect dispatch may have acted");
            else refund(player,candidate,after);
        }
        return false;
    }

    // Plugins can adjust native potion proposals. Accept a matching effect
    // of at least the requested strength with positive or infinite duration;
    // a weaker/expired observation is uncertain, not an attributable refund.
    private static boolean confirmsEffect(Family family,PotionEffect observed) {
        return observed!=null && family.effect().equals(observed.getType()) &&
                observed.getAmplifier()>=family.amplifier() &&
                (observed.getDuration()>0 || observed.getDuration()==-1);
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
        return !event.isCancelled() && family.accepts(event.getCause()) &&
                Double.isFinite(event.getFinalDamage()) && event.getFinalDamage()>0 &&
                player.isOnline() && !player.isDead() &&
                (player.getGameMode()==GameMode.SURVIVAL || player.getGameMode()==GameMode.ADVENTURE) &&
                (family!=Family.FIRE || player.getFireTicks()>0) && player.getPotionEffect(family.effect())==null;
    }
}
