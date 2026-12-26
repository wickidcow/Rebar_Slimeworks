package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.IntSupplier;

/** Reusable sprint-start buff; no movement listener, scheduled scan, or inventory debit. */
public final class TravellerTalismanListener implements Listener {
    public static final String PERMISSION = "slimeworks.talismans.traveller.use";
    public static final NamespacedKey TRAVELLER = new NamespacedKey("slimeworks","traveller_talisman");
    public static final NamespacedKey ENDER = new NamespacedKey("slimeworks","ender_traveller_talisman");
    public static final int DURATION = 3600;
    private static boolean active; // Paper primary thread; covers all callback boundaries.
    private final ItemStack ordinary, ender;
    private final BiPredicate<Player,NamespacedKey> research;
    private final IntSupplier roll;
    private boolean admissionFailureReported;

    public TravellerTalismanListener(SlimeworksItems items) {
        this(items,(p,id)->Research.canPlayerUse(p,id,false),()->ThreadLocalRandom.current().nextInt(100));
    }

    /** Deterministic disposable native-fixture seam. */
    public TravellerTalismanListener(SlimeworksItems items,BiPredicate<Player,NamespacedKey> research,IntSupplier roll) {
        ordinary=items.travellerTalisman();
        ender=items.enderTravellerTalisman();
        this.research=Objects.requireNonNull(research);
        this.roll=Objects.requireNonNull(roll);
    }

    private enum Area { STORAGE, OFFHAND, ENDER_CHEST }
    private record Possession(Area area,Inventory inventory,int slot,NamespacedKey id,ItemStack snapshot) {
        boolean unchanged(Player p) {
            if (inventory!=(area==Area.ENDER_CHEST?p.getEnderChest():p.getInventory())) return false;
            ItemStack current=area==Area.OFFHAND?((PlayerInventory)inventory).getItemInOffHand():inventory.getItem(slot);
            return snapshot.equals(current);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onSprint(PlayerToggleSprintEvent event) {
        if (!Bukkit.isPrimaryThread() || active || !event.isSprinting() || event.isCancelled()) return;
        active=true;
        try {
            Player player=event.getPlayer();
            // Sprint toggles can be frequent; reject denied players before
            // potion status and inventory reads, then revalidate callbacks.
            if (!player.hasPermission(PERMISSION) || !eligible(player,event)) return;
            var inventory=player.getInventory();
            var storage=inventory.getStorageContents();
            if (storage.length!=36) return;
            var offhand=inventory.getItemInOffHand();
            var candidate=find(storage,Area.STORAGE,inventory,TRAVELLER,ordinary);
            if (candidate==null && matches(ordinary,offhand))
                candidate=new Possession(Area.OFFHAND,inventory,-1,TRAVELLER,offhand.clone());
            var carriedEnder=find(storage,Area.STORAGE,inventory,ENDER,ender);
            if (carriedEnder==null && matches(ender,offhand))
                carriedEnder=new Possession(Area.OFFHAND,inventory,-1,ENDER,offhand.clone());
            if (!player.hasPermission(PERMISSION) || !eligible(player,event)) return;
            if (candidate==null || !research.test(player,candidate.id())) {
                candidate=carriedEnder;
                if (candidate==null) {
                    var chest=player.getEnderChest();
                    var contents=chest.getContents();
                    if (contents.length!=27) return;
                    candidate=find(contents,Area.ENDER_CHEST,chest,ENDER,ender);
                }
                if (candidate==null || !research.test(player,candidate.id())) return;
            }
            if (!player.hasPermission(PERMISSION) || !eligible(player,event) || !candidate.unchanged(player)) return;
            int value=roll.getAsInt();
            if (value<0 || value>=60 || !eligible(player,event) || !candidate.unchanged(player)) return;
            if (!player.hasPermission(PERMISSION) || !research.test(player,candidate.id()) ||
                    !player.hasPermission(PERMISSION) || !eligible(player,event) || !candidate.unchanged(player)) return;
            // Native potion admission and its cancellable event own the effect.
            // Never force a rejected effect, retry, or alter the sprint proposal.
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,DURATION,0));
        } catch (RuntimeException failure) {
            if (!admissionFailureReported) {
                admissionFailureReported=true;
                Bukkit.getLogger().warning("Slimeworks Traveller Talisman activation failed (first failure this startup): "
                        +failure.getClass().getSimpleName());
            }
        } finally {
            active=false;
        }
    }

    private static Possession find(ItemStack[] slots,Area area,Inventory inventory,NamespacedKey id,ItemStack template) {
        for(int slot=0;slot<slots.length;slot++)
            if(matches(template,slots[slot])) return new Possession(area,inventory,slot,id,slots[slot].clone());
        return null;
    }

    private static boolean matches(ItemStack template,ItemStack item) {
        return item!=null && item.getAmount()>0 && item.getAmount()<=item.getMaxStackSize() && template.isSimilar(item);
    }

    private static boolean eligible(Player player,PlayerToggleSprintEvent event) {
        return !event.isCancelled() && event.isSprinting() && player.isOnline() && !player.isDead() &&
                (player.getGameMode()==GameMode.SURVIVAL || player.getGameMode()==GameMode.ADVENTURE) &&
                player.getPotionEffect(PotionEffectType.SPEED)==null;
    }
}
