package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

/** One listener for the five remaining native families; addon specs stay separate. */
public final class RemainingTalismans implements Listener {
    public enum Family {
        HUNTER("Hunter",20,"20% chance to double one eligible natural mob resource stack; no equipment"),
        FARMER("Farmer",20,"20% chance to double mature vanilla crop produce, not seeds"),
        CAVEMAN("Caveman",50,"50% chance of Haste II for 30 seconds on eligible ore mining"),
        WHIRLWIND("Whirlwind",60,"60% chance to deflect an eligible hostile-mob arrow without spawning one"),
        WIZARD("Wizard",100,"Proposes Fortune IV or V on eligible pickaxes; may lower another enchantment");
        private final String title,description;
        private final TalismanAdmission.Spec spec;
        Family(String title,int chance,String description) {
            this.title=title;this.description=description;
            String stem=name().toLowerCase(Locale.ROOT);
            spec=new TalismanAdmission.Spec(new NamespacedKey("slimeworks",stem+"_talisman"),
                    new NamespacedKey("slimeworks","ender_"+stem+"_talisman"),
                    "slimeworks.talismans."+stem+".use",chance);
        }
        public String title(){return title;}
        public String description(){return description;}
        public TalismanAdmission.Spec spec(){return spec;}
    }
    private final TalismanAdmission admission;
    private final MagicianTalismanEnchantment enchantments=new MagicianTalismanEnchantment();
    public RemainingTalismans(SlimeworksItems items,Logger logger) {
        this(items,logger,(p,id)->Research.canPlayerUse(p,id,false),()->ThreadLocalRandom.current().nextInt(100));
    }
    public RemainingTalismans(SlimeworksItems items,Logger logger,BiPredicate<Player,NamespacedKey> research,IntSupplier roll) {
        admission=new TalismanAdmission(Arrays.stream(Family.values())
                .map(f->new TalismanAdmission.Supply(f.spec(),items.remainingTalismanTemplate(f,false),
                        items.remainingTalismanTemplate(f,true))).toList(),research,roll,logger);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onHarvest(BlockDropItemEvent event) {
        if(!Bukkit.isPrimaryThread() || event.isCancelled()) return;
        var type=event.getBlockState().getType();
        if(MinerTalismanDrops.isOre(type))
            admission.attempt(Family.CAVEMAN.spec(),event,event.getPlayer(),()->RemainingTalismanEffects.caveman(event));
        else if(RemainingTalismanEffects.isCrop(type))
            admission.attempt(Family.FARMER.spec(),event,event.getPlayer(),()->RemainingTalismanEffects.farmer(event));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onDeath(EntityDeathEvent event) {
        if(!Bukkit.isPrimaryThread() || event.isCancelled() ||
                !RemainingTalismanEffects.isHunterMob(event.getEntityType()) ||
                !(event.getDamageSource().getCausingEntity() instanceof Player p)) return;
        admission.attempt(Family.HUNTER.spec(),event,p,()->RemainingTalismanEffects.hunter(event,p));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onProjectile(ProjectileHitEvent event) {
        if(!Bukkit.isPrimaryThread() || event.isCancelled() ||
                !(event.getHitEntity() instanceof Player p) || !(event.getEntity() instanceof Arrow)) return;
        admission.attempt(Family.WHIRLWIND.spec(),event.getEntity(),p,()->RemainingTalismanEffects.whirlwind(event,p));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onEnchant(EnchantItemEvent event) {
        if(!Bukkit.isPrimaryThread() || event.isCancelled() ||
                !event.getItem().getType().name().endsWith("_PICKAXE")) return;
        admission.attempt(Family.WIZARD.spec(),event,event.getEnchanter(),()->{
            var plan=enchantments.planWizard(event);
            return plan==null?null:new TalismanAdmission.Plan(
                    ()->enchantments.isCurrent(plan),value->enchantments.applyWizard(plan,value));
        });
    }
}
