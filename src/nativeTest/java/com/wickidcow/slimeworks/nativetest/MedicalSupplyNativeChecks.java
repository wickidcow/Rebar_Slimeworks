package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.MedicalSupplyListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;
import static com.wickidcow.slimeworks.MedicalSupplyListener.Result.*;

final class MedicalSupplyNativeChecks {
    private MedicalSupplyNativeChecks() {}

    static void run(SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var treatment = new MedicalSupplyListener(items, logger);
        var otherTreatment = new MedicalSupplyListener(items, logger);
        var f = new Fixture();
        var hook = new Hook(f.player);
        Bukkit.getPluginManager().registerEvents(hook, addon);
        try {
            f.reset(items.rag(), 8, 100);
            check(treatment.treat(f.player, f.hand()) == USED && f.health == 12 && f.fire == 0 &&
                    f.hand().getAmount() == 2 && hook.calls == 1, "Rag health/fire/debit");
            f.reset(items.bandage(), 6, 0);
            check(treatment.treat(f.player, f.hand()) == USED && f.health == 14 && f.hand().getAmount() == 2,
                    "Bandage healing");
            f.reset(items.splint(), 18, 80);
            check(treatment.treat(f.player, f.hand()) == USED && f.health == 20 && f.fire == 80,
                    "Splint clamp or unrelated fire effect");
            check(treatment.treat(f.player, f.hand()) == NO_BENEFIT && f.hand().getAmount()==2,
                    "Full health splint wasted");
            f.reset(items.rag(), 20, 40);
            int calls = hook.calls;
            check(treatment.treat(f.player, f.hand()) == USED && f.fire == 0 && f.health == 20 &&
                    hook.calls == calls && f.hand().getAmount() == 2, "Fire-only treatment");
            check(treatment.treat(f.player, f.hand()) == NO_BENEFIT && f.hand().getAmount()==2,
                    "No-benefit rag wasted");
            f.reset(items.bandage(), 10, 40);
            hook.action = e -> e.setCancelled(true);
            check(treatment.treat(f.player, f.hand()) == DENIED && f.health == 10 && f.fire == 40 &&
                    f.hand().getAmount()==3, "Cancelled regain consumed item or extinguished");
            hook.action = e -> e.setAmount(Double.NaN);
            check(treatment.treat(f.player, f.hand()) == DENIED && f.hand().getAmount()==3, "Invalid regain amount");
            hook.action = e -> e.setAmount(2);
            check(treatment.treat(f.player, f.hand()) == USED && f.health == 12 && f.hand().getAmount()==2,
                    "Reduced healing not honored");
            f.reset(items.bandage(), 5, 0);
            hook.action = e -> e.setAmount(100);
            check(treatment.treat(f.player, f.hand()) == USED && f.health == 13, "Increased amount exceeded supply");
            f.reset(items.rag(), 8, 0);
            hook.action = e -> {
                check(treatment.treat(f.player, f.hand()) == CHANGED, "Recursive treatment admitted");
                check(otherTreatment.treat(f.player, f.hand()) == CHANGED, "Cross-listener recursive treatment admitted");
                f.selected = 4;
            };
            check(treatment.treat(f.player, f.hand()) == CHANGED && f.health == 8 &&
                    f.storage.getItem(3).getAmount()==3, "Stale selected slot");
            hook.action = e -> {};
            f.reset(items.rag(), 8, 0);
            f.debitIgnored = true;
            check(treatment.treat(f.player, f.hand()) == FAILED && f.health == 8 &&
                    f.hand().getAmount()==3, "Ignored debit granted health");
            f.reset(items.rag(), 8, 0);
            f.failHealth = true;
            check(treatment.treat(f.player, f.hand()) == FAILED && f.health == 8 &&
                    f.hand().getAmount()==3, "Confirmed failed effect lost item");
            f.reset(items.rag(), 8, 0);
            f.throwAfterHeal = true;
            check(treatment.treat(f.player, f.hand()) == FAILED && f.health == 12 &&
                    f.hand().getAmount()==2, "Applied health refunded item");
            f.reset(items.rag(), 8, 0);
            f.permission=false;
            check(treatment.treat(f.player, f.hand()) == REJECTED, "Permission bypass");
            f.permission=true;
            f.mode=GameMode.CREATIVE;
            check(treatment.treat(f.player, f.hand()) == REJECTED, "Creative treatment admitted");
            f.mode=GameMode.SURVIVAL;
            var fake=ItemStack.of(Material.PAPER);
            fake.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:rag"));
            check(treatment.treat(f.player,fake)==REJECTED,"Model-only spoof accepted");
            var denied=f.click(EquipmentSlot.HAND);
            denied.setUseItemInHand(Event.Result.DENY);
            treatment.onInteract(denied);
            treatment.onInteract(f.click(EquipmentSlot.OFF_HAND));
            check(f.health==8 && f.hand().getAmount()==3,"Denied or offhand use consumed supply");
            var accepted=f.click(EquipmentSlot.HAND);
            treatment.onInteract(accepted);
            treatment.onInteract(accepted);
            check(f.health==12 && f.hand().getAmount()==2 && accepted.useItemInHand()==Event.Result.DENY,
                    "Valid or repeated interaction handling");
            check(f.storage.getItem(4).equals(ItemStack.of(Material.DIAMOND)), "Unrelated slot changed");
            f.reset(items.rag(), 8, 0);
            var reentrantClick = f.click(EquipmentSlot.HAND);
            hook.action = e -> {
                var nested = f.click(EquipmentSlot.HAND);
                otherTreatment.onInteract(nested);
                check(nested.useItemInHand() == Event.Result.DENY && f.health == 8 &&
                        f.hand().getAmount() == 3, "Cross-listener click credited or debited before outer treatment");
                reentrantClick.setCancelled(false);
            };
            treatment.onInteract(reentrantClick);
            check(reentrantClick.useItemInHand() == Event.Result.DENY && f.health == 12 &&
                    f.hand().getAmount() == 2, "Outer interaction cancellation or exact debit lost");
            hook.action = e -> {};

            var poison = new PotionEffect(PotionEffectType.POISON, 120, 1);
            var wither = new PotionEffect(PotionEffectType.WITHER, 80, 0);
            var speed = new PotionEffect(PotionEffectType.SPEED, 500, 1);
            f.reset(items.vitamins(), 8, 100);
            f.effects.put(PotionEffectType.POISON, poison);
            f.effects.put(PotionEffectType.WITHER, wither);
            f.effects.put(PotionEffectType.SPEED, speed);
            check(treatment.treat(f.player, f.hand()) == USED && f.health == 16 && f.fire == 0 &&
                    f.hand().getAmount() == 2 && f.effects.size() == 1 &&
                    speed.equals(f.effects.get(PotionEffectType.SPEED)), "Vitamins removed wrong effects");
            f.reset(items.vitamins(), 20, 0);
            f.effects.put(PotionEffectType.POISON, poison);
            f.refuseRemoval = true;
            check(treatment.treat(f.player, f.hand()) == DENIED &&
                    f.hand().getAmount() == 3 && poison.equals(f.effects.get(PotionEffectType.POISON)),
                    "Denied potion removal consumed Vitamins");
            f.refuseRemoval = false;
            check(treatment.treat(f.player, f.hand()) == USED &&
                    f.hand().getAmount() == 2 && f.effects.isEmpty(), "Poison-only treatment failed");
            var planting = new PlayerInteractEvent(f.player, Action.RIGHT_CLICK_BLOCK, f.hand(), null,
                    BlockFace.UP, EquipmentSlot.HAND);
            planting.setUseItemInHand(Event.Result.DEFAULT);
            treatment.onInteract(planting);
            check(planting.useItemInHand() == Event.Result.DENY && f.hand().getAmount()==2,
                    "Vitamins could fall through to vanilla planting");

            f.reset(items.medicine(), 10, 50);
            f.effects.put(PotionEffectType.WITHER, wither);
            var drink = f.click(EquipmentSlot.HAND);
            treatment.onInteract(drink);
            check(drink.useItemInHand() != Event.Result.DENY && f.hand().equals(items.medicine()) &&
                    f.health == 10, "Medicine did not defer to drinking");
            var alreadyDenied = new PlayerItemConsumeEvent(f.player, f.hand(), EquipmentSlot.HAND);
            alreadyDenied.setCancelled(true);
            treatment.onConsume(alreadyDenied);
            check(f.hand().equals(items.medicine()) && f.health == 10, "Cancelled drink gave treatment");
            var replaced = new PlayerItemConsumeEvent(f.player, f.hand(), EquipmentSlot.HAND);
            replaced.setReplacement(ItemStack.of(Material.DIAMOND));
            treatment.onConsume(replaced);
            check(replaced.isCancelled() && f.hand().equals(items.medicine()), "Foreign bottle replacement accepted");
            var consumed = new PlayerItemConsumeEvent(f.player, f.hand(), EquipmentSlot.HAND);
            hook.action = e -> {
                var nested = new PlayerItemConsumeEvent(f.player, f.hand(), EquipmentSlot.HAND);
                otherTreatment.onConsume(nested);
                check(nested.isCancelled() && f.hand().equals(items.medicine()) && f.health == 10,
                        "Nested drink credited or debited before outer treatment");
                consumed.setCancelled(false);
            };
            treatment.onConsume(consumed);
            hook.action = e -> {};
            check(consumed.isCancelled() && f.hand().equals(ItemStack.of(Material.GLASS_BOTTLE)) &&
                    f.health == 18 && f.fire == 0 && f.effects.isEmpty(), "Medicine debit or bottle return failed");
            treatment.onConsume(consumed);
            check(f.health == 18 && f.hand().equals(ItemStack.of(Material.GLASS_BOTTLE)), "Drink replay");
            f.reset(items.medicine(),20,0);
            var unnecessary = new PlayerItemConsumeEvent(f.player, f.hand(), EquipmentSlot.HAND);
            treatment.onConsume(unnecessary);
            check(unnecessary.isCancelled() && f.hand().equals(items.medicine()), "No-benefit drink wasted");
            f.effects.put(PotionEffectType.POISON, poison);
            f.refuseRemoval = true;
            var blocked = new PlayerItemConsumeEvent(f.player, f.hand(), EquipmentSlot.HAND);
            treatment.onConsume(blocked);
            check(blocked.isCancelled() && f.hand().equals(items.medicine()), "Denied cure refunded incorrectly");
            f.refuseRemoval = false;
            var modified = new PlayerItemConsumeEvent(f.player, ItemStack.of(Material.POTION), EquipmentSlot.HAND);
            treatment.onConsume(modified);
            check(modified.isCancelled() && f.hand().equals(items.medicine()), "Modified drink fell through");
            check(f.storage.getItem(4).equals(ItemStack.of(Material.DIAMOND)), "Advanced treatment touched unrelated slot");
        } finally {
            HandlerList.unregisterAll(hook);
            f.storage.clear();
        }
        logger.info("SLIMEWORKS_NATIVE_MEDICAL_SUPPLY_PASS (healing, fire, poison/wither, denied cures, drinking, bottle return, exact debit and conservative refund)");
    }

    private static final class Hook implements Listener {
        final Player player;
        int calls;
        Consumer<EntityRegainHealthEvent> action = e -> {};
        Hook(Player player) { this.player=player; }
        @EventHandler public void onRegain(EntityRegainHealthEvent event) {
            if (event.getEntity()==player) { calls++; action.accept(event); }
        }
    }

    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,9);
        final UUID id=UUID.randomUUID();
        final Player player;
        int selected=3,fire;
        double health,max=20;
        boolean permission=true,debitIgnored,failHealth,throwAfterHeal,refuseRemoval;
        final Map<PotionEffectType,PotionEffect> effects = new HashMap<>();
        GameMode mode=GameMode.SURVIVAL;

        Fixture() {
            var attribute=(AttributeInstance)Proxy.newProxyInstance(AttributeInstance.class.getClassLoader(),
                    new Class<?>[]{AttributeInstance.class},(self,method,args)->switch(method.getName()) {
                        case "getValue" -> max;
                        default -> throw new AssertionError("Unexpected attribute access: "+method.getName());
                    });
            var inventory=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->switch(method.getName()) {
                        case "getHeldItemSlot" -> selected;
                        case "getItem" -> args[0] instanceof EquipmentSlot hand ?
                                (hand == EquipmentSlot.HAND ? storage.getItem(selected) : null) :
                                storage.getItem((int)args[0]);
                        case "getItemInMainHand" -> storage.getItem(selected);
                        case "setItem" -> {
                            if (!debitIgnored) storage.setItem((int)args[0],(ItemStack)args[1]);
                            yield null;
                        }
                        default -> throw new AssertionError("Unexpected inventory access: "+method.getName());
                    });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()) {
                        case "getUniqueId" -> id;
                        case "getInventory" -> inventory;
                        case "isOnline" -> true;
                        case "isDead" -> false;
                        case "hasPermission" -> permission;
                        case "getGameMode" -> mode;
                        case "getAttribute" -> {
                            check(args[0]==Attribute.MAX_HEALTH,"Unexpected attribute");
                            yield attribute;
                        }
                        case "getHealth" -> health;
                        case "setHealth" -> {
                            if (failHealth) throw new IllegalStateException("test pre-write failure");
                            health=(double)args[0];
                            if (throwAfterHeal) throw new IllegalStateException("test post-write failure");
                            yield null;
                        }
                        case "getPotionEffect" -> effects.get(args[0]);
                        case "removePotionEffect" -> { if(!refuseRemoval) effects.remove(args[0]); yield null; }
                        case "getFireTicks" -> fire;
                        case "setFireTicks" -> {fire=(int)args[0]; yield null;}
                        case "hashCode" -> System.identityHashCode(self);
                        case "equals" -> self==args[0];
                        default -> throw new AssertionError("Unexpected player access: "+method.getName());
                    });
        }
        void reset(ItemStack stack,double health,int fire) {
            selected=3;this.health=health;this.fire=fire;
            debitIgnored=false;failHealth=false;throwAfterHeal=false;
            effects.clear(); refuseRemoval=false;
            storage.clear();storage.setItem(3,stack.asQuantity(Math.min(3,stack.getMaxStackSize())));storage.setItem(4,ItemStack.of(Material.DIAMOND));
        }
        ItemStack hand(){return storage.getItem(selected).clone();}
        PlayerInteractEvent click(EquipmentSlot slot) {
            var event=new PlayerInteractEvent(player,Action.RIGHT_CLICK_AIR,hand(),null,BlockFace.UP,slot);
            event.setUseItemInHand(Event.Result.DEFAULT);
            return event;
        }
    }
    private static void check(boolean valid,String reason){if(!valid)throw new AssertionError(reason);}
}
