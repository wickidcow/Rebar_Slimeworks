package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

/** Bounded direct-melee lifesteal; no custom damage, scheduler or world scans. */
public final class VampireBladeListener implements Listener {
    public static final NamespacedKey ID=new NamespacedKey("slimeworks","blade_of_vampires");
    public static final String PERMISSION="slimeworks.weapons.vampire.use";
    public static final int CHANCE=45,MAX_ATTEMPTS=4096;
    private static boolean active;
    private static final WeakHashMap<EntityDamageByEntityEvent,Boolean> attempted=new WeakHashMap<>();
    private final ItemStack canonical;
    private final BiPredicate<Player,NamespacedKey> research;
    private final IntSupplier roll;
    private final Consumer<EntityRegainHealthEvent> notifyHealing;
    private final Logger logger;
    private boolean warned;

    public VampireBladeListener(SlimeworksItems items,Logger logger) {
        this(items,logger,(p,id)->Research.canPlayerUse(p,id,false),
                ()->ThreadLocalRandom.current().nextInt(100),
                event->Bukkit.getPluginManager().callEvent(event));
    }
    public VampireBladeListener(SlimeworksItems items,Logger logger,
                                BiPredicate<Player,NamespacedKey> research,IntSupplier roll,
                                Consumer<EntityRegainHealthEvent> notifyHealing) {
        canonical=Objects.requireNonNull(zeroWear(items.bladeOfVampires()),"Invalid blade template");
        this.logger=Objects.requireNonNull(logger);
        this.research=Objects.requireNonNull(research);
        this.roll=Objects.requireNonNull(roll);
        this.notifyHealing=Objects.requireNonNull(notifyHealing);
    }
    private record Snapshot(Player attacker,LivingEntity victim,World world,
                            PlayerInventory inventory,int slot,ItemStack blade,
                            double health,double maximum,double damage) {}

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if(!Bukkit.isPrimaryThread() || active || event==null || event.isCancelled() ||
                event.getCause()!=EntityDamageEvent.DamageCause.ENTITY_ATTACK ||
                !(event.getDamager() instanceof Player attacker)) return;
        active=true;
        try {
            // Guard permission-provider callbacks too; denied hits never inspect held items.
            if(attempted.containsKey(event) || !attacker.hasPermission(PERMISSION) ||
                    attempted.size()>=MAX_ATTEMPTS) return;
            var state=snapshot(event,attacker);
            if(state==null) return;
            // Claim a genuine eligible proposal before external research. A denial,
            // exception or stale result must not permit a retry via another listener.
            attempted.put(event,Boolean.TRUE);
            if(!authorized(event,state)) return;
            int chance=roll.getAsInt();
            if(chance<0 || chance>=CHANCE || !authorized(event,state)) return;
            double request=Math.min(4.0,state.maximum()-state.health());
            if(!(request>0)) return;
            var regain=new EntityRegainHealthEvent(attacker,request,
                    EntityRegainHealthEvent.RegainReason.CUSTOM);
            notifyHealing.accept(regain);
            if(regain.isCancelled() || regain.getEntity()!=attacker ||
                    !Double.isFinite(regain.getAmount()) || regain.getAmount()<=0.0 ||
                    regain.getAmount()>request || !authorized(event,state)) return;
            // Setter is never retried on an unknown plugin or native outcome.
            attacker.setHealth(Math.min(state.maximum(),state.health()+regain.getAmount()));
        } catch(RuntimeException failure) {
            if(!warned) {
                warned=true;
                logger.warning("Blade of Vampires admission failed; no retry (first runtime failure): "+
                        failure.getClass().getSimpleName());
            }
        } finally {active=false;}
    }
    private Snapshot snapshot(EntityDamageByEntityEvent event,Player attacker) {
        if(event.isCancelled() || event.getDamager()!=attacker ||
                !(event.getEntity() instanceof LivingEntity victim) || victim==attacker ||
                victim.isDead() || !Double.isFinite(event.getFinalDamage()) ||
                event.getFinalDamage()<=0.0 || !attacker.isOnline() || attacker.isDead() ||
                (attacker.getGameMode()!=GameMode.SURVIVAL && attacker.getGameMode()!=GameMode.ADVENTURE))
            return null;
        var world=attacker.getWorld();
        if(victim.getWorld()!=world) return null;
        var attribute=attacker.getAttribute(Attribute.MAX_HEALTH);
        if(attribute==null) return null;
        double maximum=attribute.getValue(),health=attacker.getHealth();
        if(!Double.isFinite(maximum) || !Double.isFinite(health) ||
                maximum<=0.0 || health<=0.0 || health>=maximum) return null;
        var inventory=attacker.getInventory();
        int slot=inventory.getHeldItemSlot();
        if(slot<0 || slot>8) return null;
        var blade=inventory.getItemInMainHand();
        if(!authentic(blade)) return null;
        return new Snapshot(attacker,victim,world,inventory,slot,blade.clone(),
                health,maximum,event.getFinalDamage());
    }
    private boolean authorized(EntityDamageByEntityEvent event,Snapshot s) {
        var player=s.attacker();
        return player.hasPermission(PERMISSION) && current(event,s) &&
                research.test(player,ID) && player.hasPermission(PERMISSION) &&
                current(event,s);
    }
    private boolean current(EntityDamageByEntityEvent event,Snapshot s) {
        var p=s.attacker();
        if(event.isCancelled() || event.getCause()!=EntityDamageEvent.DamageCause.ENTITY_ATTACK ||
                event.getDamager()!=p || event.getEntity()!=s.victim() ||
                !Double.isFinite(event.getFinalDamage()) ||
                Double.compare(event.getFinalDamage(),s.damage())!=0 ||
                !p.isOnline() || p.isDead() ||
                (p.getGameMode()!=GameMode.SURVIVAL && p.getGameMode()!=GameMode.ADVENTURE) ||
                p.getWorld()!=s.world() || s.victim().getWorld()!=s.world() ||
                s.victim().isDead() || p.getInventory()!=s.inventory() ||
                s.inventory().getHeldItemSlot()!=s.slot()) return false;
        var held=s.inventory().getItemInMainHand();
        if(!s.blade().equals(held) || !authentic(held)) return false;
        var attr=p.getAttribute(Attribute.MAX_HEALTH);
        return attr!=null && Double.compare(attr.getValue(),s.maximum())==0 &&
                Double.compare(p.getHealth(),s.health())==0;
    }
    private boolean authentic(ItemStack held) {
        return held!=null && held.getAmount()==1 && held.getMaxStackSize()==1 &&
                held.getType()==Material.GOLDEN_SWORD && RebarItem.isRebarItem(held,ID) &&
                canonical.equals(zeroWear(held));
    }
    /** Accept ordinary vanilla wear, but no other component or schema drift. */
    private static ItemStack zeroWear(ItemStack stack) {
        if(stack==null || stack.getType()!=Material.GOLDEN_SWORD ||
                !(stack.getItemMeta() instanceof Damageable meta)) return null;
        int wear=meta.getDamage();
        if(wear<0 || wear>=stack.getType().getMaxDurability()) return null;
        var normalized=stack.clone();
        meta.setDamage(0);
        normalized.setItemMeta(meta);
        return normalized;
    }
}
