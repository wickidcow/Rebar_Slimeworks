package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AdvancedRuneListener;
import com.wickidcow.slimeworks.AnvilTalismanRepair;
import com.wickidcow.slimeworks.AnvilTalismanTransaction;
import com.wickidcow.slimeworks.AnvilTalismanTransaction.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.logging.Logger;

/** Late disposable fixture using native inventory mirrors, not a connected player. */
final class AnvilTalismanTransactionNativeChecks {
    private AnvilTalismanTransactionNativeChecks() {}

    static void run(SlimeworksItems items,Logger logger) {
        var first=items.anvilTalismanTemplate();
        var second=items.enderAnvilTalismanTemplate();
        check(!RebarRegistry.ITEMS.getKeys().contains(AnvilTalismanRepair.ORDINARY) &&
                !RebarRegistry.ITEMS.getKeys().contains(AnvilTalismanRepair.ENDER),"Unfinished Anvil items registered");
        // After all ordinary registry/guide checks. Not in the installation JAR's
        // registry initialization; no saved-world items created by this fixture.
        RebarItem.register(RebarItem.class,first.clone());
        RebarItem.register(RebarItem.class,second.clone());
        check(RebarItem.isRebarItem(first,AnvilTalismanRepair.ORDINARY) &&
                RebarItem.isRebarItem(second,AnvilTalismanRepair.ENDER),"Late fixture identity missing");
        var worn=ItemStack.of(Material.DIAMOND_PICKAXE);
        worn.addEnchantment(Enchantment.EFFICIENCY,4);
        worn.addEnchantment(Enchantment.MENDING,1);
        worn.editMeta(meta->{
            meta.displayName(Component.text("Exact Anvil transaction"));
            meta.lore(List.of(Component.text("Keep all components")));
        });
        int max=worn.getData(DataComponentTypes.MAX_DAMAGE);
        worn.setData(DataComponentTypes.DAMAGE,max-1);
        worn=new AdvancedRuneListener(items,size->0).apply(worn,items.soulboundRune()).target();
        check(worn!=null && AdvancedRuneListener.isBound(worn),"Bound tool prerequisite missing");
        final ItemStack tool=worn.clone();
        var repaired=tool.clone();
        repaired.setData(DataComponentTypes.DAMAGE,0);
        var f=new Fixture();
        boolean[] researched={true,true};
        Runnable[] researchHook={()->{}};
        var use=new AnvilTalismanTransaction(items,logger,(p,id)->{
            researchHook[0].run();
            return researched[id.equals(AnvilTalismanRepair.ORDINARY)?0:1];
        });
        var other=new AnvilTalismanTransaction(items,logger,(p,id)->true);
        try {
            // Real Paper inventory wrappers mirror native items; the synthetic
            // player exposes them without fabricating equipment replacements.
            for(int count:new int[]{2,1}) {
                f.reset(tool);
                f.storage.setItem(0,first.asQuantity(count));
                f.storage.setItem(1,second);
                f.ender.setItem(0,second);
                f.storage.setItem(7,ItemStack.of(Material.DIAMOND,9));
                var event=f.damageMain(1);
                check(use.attempt(event)==Status.REPAIRED && event.isCancelled() &&
                        repaired.equals(f.storage.getItem(4)) && AdvancedRuneListener.isBound(f.storage.getItem(4)) &&
                        same(count==1?null:first.asQuantity(count-1),f.storage.getItem(0)) &&
                        second.equals(f.storage.getItem(1)) && second.equals(f.ender.getItem(0)) &&
                        ItemStack.of(Material.DIAMOND,9).equals(f.storage.getItem(7)) && f.writes==1,
                        "Main-hand repair/debit changed equipment or unrelated slots");
                check(use.attempt(event)==Status.DENIED && use.attempt(f.damageMain(1))==Status.INVALID &&
                        f.writes==1 && repaired.equals(f.storage.getItem(4)),"Repair replay consumed another talisman");
            }
            // A different already-repaired copy does not make the uniquely
            // worn source ambiguous. Do not require uniqueness of the result.
            f.reset(tool); f.storage.setItem(0,first); f.storage.setItem(8,repaired);
            check(use.attempt(f.damageMain(1))==Status.REPAIRED &&
                    repaired.equals(f.storage.getItem(4)) && repaired.equals(f.storage.getItem(8)) &&
                    f.storage.getItem(0)==null && f.writes==1,
                    "Equal pristine tool incorrectly invalidated a unique worn source");
            f.reset(tool);
            f.off.setItem(0,first);
            check(use.attempt(f.damageMain(1))==Status.REPAIRED &&
                    repaired.equals(f.storage.getItem(4)) && same(null,f.off.getItem(0)),
                    "Offhand talisman final debit failed");
            f.reset(null);
            f.off.setItem(0,tool);
            f.storage.setItem(0,first);
            check(use.attempt(f.damageOff(1))==Status.REPAIRED &&
                    repaired.equals(f.off.getItem(0)) && f.storage.getItem(0)==null,
                    "Offhand tool repair failed");
            f.reset(tool);
            f.ender.setItem(2,first);
            check(use.attempt(f.damageMain(1))==Status.DENIED && first.equals(f.ender.getItem(2)) &&
                    tool.equals(f.storage.getItem(4)),"Tier I activated in Ender Chest");
            f.ender.setItem(2,second.asQuantity(2));
            check(use.attempt(f.damageMain(1))==Status.REPAIRED && repaired.equals(f.storage.getItem(4)) &&
                    second.equals(f.ender.getItem(2)),"Tier II Ender Chest debit failed");
            f.reset(null);
            f.off.setItem(0,tool);
            f.ender.setItem(2,second);
            check(use.attempt(f.damageOff(1))==Status.REPAIRED && repaired.equals(f.off.getItem(0)) &&
                    f.ender.getItem(2)==null,"Ender final debit/offhand tool failed");
            f.reset(tool);
            f.storage.setItem(0,second);
            check(use.attempt(f.damageMain(1))==Status.REPAIRED && f.storage.getItem(0)==null,
                    "Carried Tier II failed");
            var fake=ItemStack.of(Material.EMERALD);
            fake.setData(DataComponentTypes.ITEM_MODEL,Key.key(AnvilTalismanRepair.ORDINARY.toString()));
            var future=first.clone();
            future.editMeta(meta->meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),PersistentDataType.INTEGER,2));
            var renamed=first.clone();
            renamed.editMeta(meta->meta.displayName(Component.text("Modified talisman")));
            for(var invalid:List.of(fake,future,renamed,items.commonTalisman(),items.angelTalisman(),ItemStack.of(Material.EMERALD))) {
                f.reset(tool); f.storage.setItem(0,invalid);
                var event=f.damageMain(1);
                check(use.attempt(event)==Status.DENIED && !event.isCancelled() &&
                        invalid.equals(f.storage.getItem(0)) && f.writes==0 && tool.equals(f.storage.getItem(4)),
                        "Counterfeit or wrong family was consumed");
            }
            f.reset(tool); f.storage.setItem(0,first);
            f.off.setItem(0,tool);
            check(use.attempt(f.damageMain(1))==Status.INVALID && f.writes==0,
                    "Ambiguous matching hands admitted");
            f.off.clear();
            f.storage.setItem(8,tool);
            check(use.attempt(f.damageMain(1))==Status.INVALID && f.writes==0,
                    "Ambiguous equal storage tool admitted");
            f.storage.setItem(8,null);
            f.selected=5;
            check(use.attempt(new PlayerItemDamageEvent(f.player,f.storage.getItem(4),1,1))==Status.INVALID &&
                    f.writes==0,"Unheld tool admitted");
            f.selected=4;
            f.permission=false;
            check(use.attempt(f.damageMain(1))==Status.DENIED,"Permission denial admitted");
            f.permission=true; researched[0]=false;
            check(use.attempt(f.damageMain(1))==Status.DENIED,"Research denial admitted");
            researched[0]=true;
            f.mode=GameMode.CREATIVE;
            check(use.attempt(f.damageMain(1))==Status.DENIED,"Creative admitted");
            f.mode=GameMode.SPECTATOR;
            check(use.attempt(f.damageMain(1))==Status.DENIED,"Spectator admitted");
            f.mode=GameMode.SURVIVAL; f.online=false;
            check(use.attempt(f.damageMain(1))==Status.DENIED,"Offline player admitted");
            f.online=true; f.dead=true;
            check(use.attempt(f.damageMain(1))==Status.DENIED,"Dead player admitted");
            f.dead=false;
            var cancelled=f.damageMain(1); cancelled.setCancelled(true);
            check(use.attempt(cancelled)==Status.DENIED && f.writes==0 &&
                    first.equals(f.storage.getItem(0)) && tool.equals(f.storage.getItem(4)),
                    "Denied preflight changed inventory");
            // Ordinary wear is not charged.
            var near=tool.clone(); near.setData(DataComponentTypes.DAMAGE,max-2);
            f.reset(near); f.storage.setItem(0,first);
            check(use.attempt(f.damageMain(1))==Status.INVALID && f.writes==0,"Nonterminal wear consumed");

            for(int count:new int[]{2,1}) {
                var before=first.asQuantity(count);
                for(int failure=0;failure<6;failure++) {
                    f.reset(tool); f.storage.setItem(0,before);
                    var event=f.damageMain(1);
                    int mode=failure;
                    f.afterWrite=()->{
                        switch(mode) {
                            case 0 -> f.permission=false;
                            case 1 -> researched[0]=false;
                            case 2 -> f.selected=5;
                            case 3 -> event.setDamage(2);
                            case 4 -> event.setCancelled(true);
                            case 5 -> throw new IllegalStateException("Injected post-debit failure");
                            default -> throw new AssertionError("Unexpected fault mode");
                        }
                    };
                    var expected=failure==5?Status.DEBIT_FAILED:Status.CHANGED;
                    check(use.attempt(event)==expected && before.equals(f.storage.getItem(0)) &&
                            tool.equals(f.storage.getItem(4)) && (failure==4 || !event.isCancelled()),
                            "Pre-repair failure did not conserve exact inputs: "+count+"/"+failure);
                    f.permission=true; researched[0]=true;
                }
                f.reset(tool); f.storage.setItem(0,before);
                f.beforeWrite=()->{throw new IllegalStateException("Injected pre-debit failure");};
                check(use.attempt(f.damageMain(1))==Status.DEBIT_FAILED &&
                        before.equals(f.storage.getItem(0)) && tool.equals(f.storage.getItem(4)),
                        "Pre-write failure changed inventory");
                f.reset(tool); f.storage.setItem(0,before);
                f.afterWrite=()->f.storage.setItem(0,ItemStack.of(Material.DIAMOND));
                check(use.attempt(f.damageMain(1))==Status.RECONCILIATION_REQUIRED &&
                        ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(0)) &&
                        tool.equals(f.storage.getItem(4)),"Refund overwrote foreign debit slot");
            }
            f.reset(tool); f.storage.setItem(0,first);
            f.afterWrite=()->f.storage.setItem(4,ItemStack.of(Material.DIAMOND));
            var changed=f.damageMain(1);
            check(use.attempt(changed)==Status.CHANGED && first.equals(f.storage.getItem(0)) &&
                    ItemStack.of(Material.DIAMOND).equals(f.storage.getItem(4)) && !changed.isCancelled(),
                    "Changed tool was repaired or replaced");
            f.reset(tool); f.storage.setItem(0,first);
            f.afterWrite=()->f.online=false;
            check(use.attempt(f.damageMain(1))==Status.RECONCILIATION_REQUIRED &&
                    f.storage.getItem(0)==null && tool.equals(f.storage.getItem(4)),
                    "Disconnected player got speculative refund");
            f.online=true;
            f.reset(tool); f.storage.setItem(0,first);
            f.afterWrite=()->f.replaceInventory=true;
            check(use.attempt(f.damageMain(1))==Status.RECONCILIATION_REQUIRED &&
                    f.storage.getItem(0)==null && tool.equals(f.storage.getItem(4)) &&
                    f.replacementWrites==0,"Refund targeted replaced inventory");
            f.reset(tool); f.storage.setItem(0,first);
            var nested=f.damageMain(1);
            researchHook[0]=()->check(other.attempt(nested)==Status.DENIED,"Reentrant research repair admitted");
            f.afterWrite=()->check(other.attempt(nested)==Status.DENIED,"Reentrant debit admitted");
            check(use.attempt(f.damageMain(1))==Status.REPAIRED && f.writes==1 &&
                    !nested.isCancelled() && repaired.equals(f.storage.getItem(4)),
                    "Reentry changed tool or spent twice");
            researchHook[0]=()->{};
            // A public event can contain a detached but equal stack. The
            // observed inventory must confirm repair; never copy it into place
            // or refund once the original event item write may have happened.
            f.reset(tool); f.storage.setItem(0,first);
            var detached=new PlayerItemDamageEvent(f.player,tool.clone(),1,1);
            check(use.attempt(detached)==Status.RECONCILIATION_REQUIRED &&
                    !detached.isCancelled() && tool.equals(f.storage.getItem(4)) &&
                    f.storage.getItem(0)==null && f.writes==1,
                    "Detached event caused equipment replacement, cancellation or speculative refund");
            f.reset(tool); f.storage.setItem(0,first);
            check(use.attempt(f.damageMain(1))==Status.REPAIRED && repaired.equals(f.storage.getItem(4)),
                    "Guard did not recover after uncertain repair");
        } finally { f.storage.clear(); f.ender.clear(); f.off.clear(); }
        logger.info("SLIMEWORKS_NATIVE_ANVIL_TRANSACTION_PASS (native slot mirrors, exact tool and talisman debit, tiers, ambiguity, reentry, refund and uncertain-event conservation)");
    }

    private static final class Fixture {
        final Inventory storage=Bukkit.createInventory(null,36),ender=Bukkit.createInventory(null,27),
                off=Bukkit.createInventory(null,9);
        int selected=4,writes,replacementWrites;
        boolean permission=true,online=true,dead,replaceInventory;
        GameMode mode=GameMode.SURVIVAL;
        Runnable beforeWrite=()->{},afterWrite=()->{};
        final PlayerInventory inventory,replacement;
        final Player player;
        Fixture() {
            inventory=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->switch(method.getName()) {
                case "getHeldItemSlot" -> selected;
                case "getStorageContents" -> storage.getContents();
                case "getItem" -> storage.getItem((int)args[0]);
                case "getItemInOffHand" -> off.getItem(0);
                case "setItem","setItemInOffHand" -> {
                    var prior=beforeWrite; beforeWrite=()->{}; prior.run();
                    if(method.getName().equals("setItem")) storage.setItem((int)args[0],(ItemStack)args[1]);
                    else off.setItem(0,(ItemStack)args[0]);
                    writes++;
                    var hook=afterWrite; afterWrite=()->{}; hook.run();
                    yield null;
                }
                default -> throw new AssertionError("Unexpected inventory method: "+method.getName());
            });
            replacement=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},(self,method,args)->{
                        replacementWrites++;
                        throw new AssertionError("Unexpected replacement inventory access: "+method.getName());
                    });
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()) {
                case "getInventory" -> replaceInventory?replacement:inventory;
                case "getEnderChest" -> ender;
                case "hasPermission" -> permission;
                case "isOnline" -> online;
                case "isDead" -> dead;
                case "getGameMode" -> mode;
                default -> throw new AssertionError("Unexpected player method: "+method.getName());
            });
        }
        void reset(ItemStack tool) {
            storage.clear(); ender.clear(); off.clear();
            storage.setItem(4,tool==null?null:tool.clone());
            selected=4; writes=0; replacementWrites=0;
            replaceInventory=false; permission=true; online=true; dead=false; mode=GameMode.SURVIVAL;
            beforeWrite=()->{}; afterWrite=()->{};
        }
        PlayerItemDamageEvent damageMain(int amount) {
            return new PlayerItemDamageEvent(player,storage.getItem(4),amount,amount);
        }
        PlayerItemDamageEvent damageOff(int amount) {
            return new PlayerItemDamageEvent(player,off.getItem(0),amount,amount);
        }
    }
    private static boolean same(ItemStack expected,ItemStack observed) {
        return expected==null?observed==null||observed.getType().isAir():expected.equals(observed);
    }
    private static void check(boolean ok,String reason) {if(!ok) throw new AssertionError(reason);}
}
