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
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.logging.Logger;

/** One consumable for one native potion admission; event-only, Paper primary thread. */
public final class FirefighterTalismanListener implements Listener {
    public static final String PERMISSION = "slimeworks.talismans.firefighter.use";
    public static final NamespacedKey FIRE = new NamespacedKey("slimeworks", "fire_talisman");
    public static final NamespacedKey ENDER = new NamespacedKey("slimeworks", "ender_fire_talisman");
    public static final int DURATION = 3600;
    private static boolean active;
    private final ItemStack fire, ender;
    private final Logger logger;
    private final BiPredicate<Player, NamespacedKey> research;

    public FirefighterTalismanListener(SlimeworksItems items, Logger logger) {
        this(items, logger, (p,id) -> Research.canPlayerUse(p,id,false));
    }

    /** Research seam for deterministic disposable native tests. */
    public FirefighterTalismanListener(SlimeworksItems items, Logger logger,
                                       BiPredicate<Player, NamespacedKey> research) {
        this.fire = items.fireTalisman();
        this.ender = items.enderFireTalisman();
        this.logger = Objects.requireNonNull(logger);
        this.research = Objects.requireNonNull(research);
    }

    private enum Area { STORAGE, OFFHAND, ENDER_CHEST }

    private record Possession(Area area, int slot, NamespacedKey id, ItemStack before) {
        ItemStack read(Player player) {
            return switch (area) {
                case STORAGE -> player.getInventory().getItem(slot);
                case OFFHAND -> player.getInventory().getItemInOffHand();
                case ENDER_CHEST -> player.getEnderChest().getItem(slot);
            };
        }
        void write(Player player, ItemStack item) {
            ItemStack copy = item == null ? null : item.clone();
            switch (area) {
                case STORAGE -> player.getInventory().setItem(slot, copy);
                case OFFHAND -> player.getInventory().setItemInOffHand(copy);
                case ENDER_CHEST -> player.getEnderChest().setItem(slot, copy);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        // Contact damage and lava belong to other mechanics; only ongoing
        // burning damage triggers this talisman. No work on unrelated events.
        if (!Bukkit.isPrimaryThread() || active || event.getCause() != EntityDamageEvent.DamageCause.FIRE_TICK ||
                !(event.getEntity() instanceof Player player)) return;
        active = true;
        try {
            if (!eligible(player,event) || !player.hasPermission(PERMISSION)) return;
            Possession candidate = choose(player);
            if (candidate == null || !authorized(player,event,candidate) ||
                    !same(candidate.before(), candidate.read(player))) return;
            spend(player,event,candidate);
        } catch (RuntimeException failure) {
            logger.warning("Firefighter Talisman authorization failed: " + failure);
        } finally {
            active = false;
        }
    }

    private Possession choose(Player player) {
        var inventory = player.getInventory();
        var storage = inventory.getStorageContents();
        if (storage.length != 36) return null;
        var offhand = inventory.getItemInOffHand();
        // Prefer the ordinary tier when both are carried. Only Tier II
        // may be selected from the Ender Chest.
        Possession candidate = find(storage, Area.STORAGE, FIRE, fire);
        if (candidate == null && matches(fire,offhand))
            candidate = new Possession(Area.OFFHAND,-1,FIRE,offhand.clone());
        if (candidate != null && research.test(player,FIRE)) return candidate;
        candidate = find(storage, Area.STORAGE, ENDER, ender);
        if (candidate == null && matches(ender,offhand))
            candidate = new Possession(Area.OFFHAND,-1,ENDER,offhand.clone());
        if (candidate == null) {
            var contents = player.getEnderChest().getContents();
            if (contents.length != 27) return null;
            candidate = find(contents, Area.ENDER_CHEST, ENDER, ender);
        }
        return candidate != null && research.test(player,ENDER) ? candidate : null;
    }

    private boolean authorized(Player player, EntityDamageEvent event, Possession candidate) {
        return eligible(player,event) && player.hasPermission(PERMISSION) &&
                research.test(player,candidate.id()) && eligible(player,event);
    }

    private void spend(Player player, EntityDamageEvent event, Possession candidate) {
        ItemStack after = candidate.before().getAmount() == 1 ? null :
                candidate.before().asQuantity(candidate.before().getAmount()-1);
        boolean effectStarted = false;
        try {
            candidate.write(player,after);
            if (!same(after,candidate.read(player)) || !authorized(player,event,candidate) ||
                    !same(after,candidate.read(player))) {
                refund(player,candidate,after);
                return;
            }
            effectStarted = true;
            boolean applied = player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE,DURATION,0));
            var observed = player.getPotionEffect(PotionEffectType.FIRE_RESISTANCE);
            if (!applied && observed == null) {
                // Explicit native rejection with no observed effect. Refund
                // only the exact original slot if the debit remains attributable.
                refund(player,candidate,after);
                return;
            }
            if (applied && observed != null && observed.getDuration() != 0 &&
                    same(after,candidate.read(player))) {
                // The native effect is now present. Suppress this initiating
                // burn tick only; subsequent immunity is owned by Minecraft.
                event.setCancelled(true);
                return;
            }
            uncertain("native effect/debit not confirmed");
        } catch (RuntimeException failure) {
            logger.warning("Firefighter Talisman activation failed: " + failure);
            if (effectStarted) uncertain("effect dispatch may have acted");
            else refund(player,candidate,after);
        }
    }

    private void refund(Player player, Possession candidate, ItemStack after) {
        try {
            if (!player.isOnline()) {
                uncertain("player disconnected before refund");
                return;
            }
            var current = candidate.read(player);
            if (same(candidate.before(),current)) return;
            if (same(after,current)) {
                try { candidate.write(player,candidate.before()); }
                catch (RuntimeException failure) {
                    logger.warning("Firefighter Talisman refund write failed: " + failure);
                }
                if (same(candidate.before(),candidate.read(player))) return;
            }
        } catch (RuntimeException failure) {
            logger.warning("Firefighter Talisman refund failed: " + failure);
        }
        uncertain("slot changed or refund not verified");
    }

    private void uncertain(String reason) {
        logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Firefighter Talisman): " + reason +
                "; no automatic additional item grant");
    }

    private static Possession find(ItemStack[] contents, Area area, NamespacedKey id, ItemStack template) {
        for (int slot=0;slot<contents.length;slot++)
            if (matches(template,contents[slot])) return new Possession(area,slot,id,contents[slot].clone());
        return null;
    }
    private static boolean matches(ItemStack template, ItemStack item) {
        return item != null && item.getAmount()>0 && item.getAmount()<=item.getMaxStackSize() &&
                template.isSimilar(item);
    }
    private static boolean same(ItemStack expected, ItemStack observed) {
        return expected == null ? observed == null || observed.getType().isAir() : expected.equals(observed);
    }
    private static boolean eligible(Player player, EntityDamageEvent event) {
        return !event.isCancelled() && Double.isFinite(event.getFinalDamage()) && event.getFinalDamage()>0 &&
                player.isOnline() && !player.isDead() &&
                (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE) &&
                player.getFireTicks()>0 && player.getPotionEffect(PotionEffectType.FIRE_RESISTANCE)==null;
    }
}
