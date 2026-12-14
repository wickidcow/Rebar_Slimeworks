package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AdvancedRuneListener;
import com.wickidcow.slimeworks.AnvilTalismanRepair;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.event.entity.EntityDamageItemEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Disposable native durability comparison; no production handler is installed. */
final class AnvilTalismanNativeChecks {
    private AnvilTalismanNativeChecks() {}

    static void run(World world,SlimeworksItems items,JavaPlugin harness) {
        for (var template:List.of(items.anvilTalismanTemplate(),items.enderAnvilTalismanTemplate())) {
            check(template.getType()==Material.EMERALD && template.getAmount()==1 &&
                    Integer.valueOf(1).equals(template.getPersistentDataContainer().get(
                            new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER)),
                    "Invalid reserved Anvil Talisman template");
        }
        check(Key.key("slimeworks:anvil_talisman").equals(items.anvilTalismanTemplate().getData(DataComponentTypes.ITEM_MODEL)) &&
                Key.key("slimeworks:ender_anvil_talisman").equals(items.enderAnvilTalismanTemplate().getData(DataComponentTypes.ITEM_MODEL)),
                "Reserved Anvil models did not match owner pack");
        var pick=ItemStack.of(Material.DIAMOND_PICKAXE);
        pick.addEnchantment(Enchantment.EFFICIENCY,4);
        pick.addEnchantment(Enchantment.MENDING,1);
        pick.editMeta(meta->{
            meta.displayName(Component.text("Native repair test"));
            meta.lore(List.of(Component.text("Retain original metadata")));
        });
        int max=pick.getData(DataComponentTypes.MAX_DAMAGE);
        pick.setData(DataComponentTypes.DAMAGE,max-1);
        var before=pick.clone();
        var plan=AnvilTalismanRepair.plan(pick,1);
        check(plan!=null && before.equals(pick) && plan.before().equals(before),
                "Break preflight changed source or rejected exact boundary");
        var repaired=before.clone();
        repaired.setData(DataComponentTypes.DAMAGE,0);
        check(repaired.equals(plan.after()),"Plan changed more than durability");
        var altered=plan.after();
        altered.setAmount(2);
        check(repaired.equals(plan.after()),"Plan exposes mutable internal snapshot");
        var stale=before.clone();
        stale.editMeta(meta->meta.displayName(Component.text("Changed")));
        var staleBefore=stale.clone();
        check(!AnvilTalismanRepair.repairOriginal(stale,1,plan) && stale.equals(staleBefore) &&
                !AnvilTalismanRepair.repairOriginal(pick,2,plan) && pick.equals(before),
                "Stale tool or changed damage was overwritten");
        check(AnvilTalismanRepair.repairOriginal(pick,1,plan) && pick.equals(repaired) &&
                !AnvilTalismanRepair.repairOriginal(pick,1,plan),"Original repair or replay conservation failed");
        var near=before.clone();
        near.setData(DataComponentTypes.DAMAGE,max-2);
        check(AnvilTalismanRepair.plan(near,1)==null && AnvilTalismanRepair.plan(near,2)!=null &&
                AnvilTalismanRepair.plan(near,Integer.MAX_VALUE)!=null &&
                AnvilTalismanRepair.plan(before,0)==null && AnvilTalismanRepair.plan(before,-1)==null &&
                AnvilTalismanRepair.plan(repaired,Integer.MAX_VALUE)==null,
                "Nonbreaking, invalid or overflow durability proposal mishandled");
        var customMax=before.clone();
        customMax.setData(DataComponentTypes.MAX_DAMAGE,max+1);
        var model=before.clone();
        model.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:unknown_tool"));
        var unbreakable=before.clone();
        unbreakable.editMeta(meta->meta.setUnbreakable(true));
        var foreign=before.clone();
        foreign.editMeta(meta->meta.getPersistentDataContainer().set(
                new NamespacedKey("fixture","power_charge"),PersistentDataType.INTEGER,1));
        var futureBinding=before.clone();
        futureBinding.editMeta(meta->meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks","soulbound_schema"),PersistentDataType.INTEGER,2));
        var broken=before.clone();
        broken.setData(DataComponentTypes.DAMAGE,max);
        for (var invalid:List.of(before.asQuantity(2),customMax,model,unbreakable,foreign,futureBinding,broken,
                items.infusedElytra(),items.stormStaffTemplate(),ItemStack.of(Material.STICK))) {
            var unchanged=invalid.clone();
            check(AnvilTalismanRepair.plan(invalid,Integer.MAX_VALUE)==null && unchanged.equals(invalid),
                    "Unsupported equipment admitted or mutated: "+invalid.getType());
        }
        // Preserve the exact legitimate binding, enchantments and metadata, not
        // just the carrier material. Use the already implemented native rune.
        var bound=new AdvancedRuneListener(items,size->0).apply(before,items.soulboundRune()).target();
        check(bound!=null && AdvancedRuneListener.isBound(bound),"Soulbound prerequisite failed");
        var boundPlan=AnvilTalismanRepair.plan(bound,1);
        var expectedBound=bound.clone();
        expectedBound.setData(DataComponentTypes.DAMAGE,0);
        check(boundPlan!=null && expectedBound.equals(boundPlan.after()) &&
                AdvancedRuneListener.isBound(boundPlan.after()),"Plan lost Soulbound or enchantments");

        // Native Paper calls the real durability pipeline for an equipped
        // disposable mob. No synthetic event-only success claim: require a
        // normal wear control, an actual break control and surviving repair.
        Zombie subject=world.spawn(new Location(world,8.5,world.getMinHeight()+100,8.5),
                Zombie.class,z->{z.setAI(false);z.setGravity(false);z.setCanPickupItems(false);});
        final class Probe implements Listener {
            int events,repairs;
            boolean protect;
            @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
            public void onWear(EntityDamageItemEvent event) {
                if (event.getEntity()!=subject) return;
                events++;
                if (!protect) return;
                var proposal=AnvilTalismanRepair.plan(event.getItem(),event.getDamage());
                check(proposal!=null,"Native terminal event did not expose original worn item");
                check(AnvilTalismanRepair.repairOriginal(event.getItem(),event.getDamage(),proposal),
                        "Native event item repair failed");
                event.setCancelled(true);
                repairs++;
            }
        }
        var probe=new Probe();
        Bukkit.getPluginManager().registerEvents(probe,harness);
        try {
            var equipment=subject.getEquipment();
            check(equipment!=null,"Native fixture equipment unavailable");
            equipment.setItemInMainHand(near.clone());
            subject.damageItemStack(EquipmentSlot.HAND,1);
            check(probe.events==1 && before.equals(equipment.getItemInMainHand()),
                    "Native ordinary wear control failed");
            subject.damageItemStack(EquipmentSlot.HAND,1);
            check(probe.events==2 && equipment.getItemInMainHand().isEmpty(),
                    "Native terminal break control failed");
            equipment.setItemInMainHand(bound.clone());
            probe.protect=true;
            subject.damageItemStack(EquipmentSlot.HAND,1);
            check(probe.events==3 && probe.repairs==1 && expectedBound.equals(equipment.getItemInMainHand()) &&
                    AdvancedRuneListener.isBound(equipment.getItemInMainHand()),
                    "In-place event repair did not preserve original equipped item");
            probe.protect=false;
            subject.damageItemStack(EquipmentSlot.HAND,1);
            var worn=expectedBound.clone();
            worn.setData(DataComponentTypes.DAMAGE,1);
            check(probe.events==4 && probe.repairs==1 && worn.equals(equipment.getItemInMainHand()),
                    "Repaired item did not resume normal native durability");
        } finally {
            HandlerList.unregisterAll(probe);
            subject.remove();
        }
        harness.getLogger().info("SLIMEWORKS_NATIVE_ANVIL_REPAIR_PREFLIGHT_PASS (exact terminal boundary, metadata and Soulbound, native wear/break controls, in-place repair without item replacement)");
    }

    private static void check(boolean ok,String reason) { if(!ok) throw new AssertionError(reason); }
}
