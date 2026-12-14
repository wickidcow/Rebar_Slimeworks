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

import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.IntSupplier;

/** Event-only, nonconsuming fall protection; no scheduled inventory scans. */
public final class AngelTalismanListener implements Listener {
    public static final String PERMISSION = "slimeworks.talismans.angel.use";
    public static final NamespacedKey ANGEL = new NamespacedKey("slimeworks", "angel_talisman");
    public static final NamespacedKey ENDER = new NamespacedKey("slimeworks", "ender_angel_talisman");
    private static boolean active; // Paper primary thread; guard authorization callbacks.
    private final ItemStack angel, ender;
    private final BiPredicate<Player, NamespacedKey> research;
    private final IntSupplier roll;
    private boolean admissionFailureReported; // Bound repeated callback failure logging to one warning per listener.

    public AngelTalismanListener(SlimeworksItems items) {
        this(items, (p,id) -> Research.canPlayerUse(p,id,false),
                () -> ThreadLocalRandom.current().nextInt(100));
    }

    /** Deterministic native-fixture seam; no random-state or possession cache. */
    public AngelTalismanListener(SlimeworksItems items, BiPredicate<Player, NamespacedKey> research,
                                  IntSupplier roll) {
        angel = items.angelTalisman();
        ender = items.enderAngelTalisman();
        this.research = Objects.requireNonNull(research);
        this.roll = Objects.requireNonNull(roll);
    }

    private enum Area { STORAGE, OFFHAND, ENDER_CHEST }
    private record Possession(Area area, int slot, NamespacedKey id, ItemStack snapshot) {
        boolean unchanged(Player player) {
            ItemStack current = switch (area) {
                case STORAGE -> player.getInventory().getItem(slot);
                case OFFHAND -> player.getInventory().getItemInOffHand();
                case ENDER_CHEST -> player.getEnderChest().getItem(slot);
            };
            return snapshot.equals(current);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!Bukkit.isPrimaryThread() || active || event.getCause() != EntityDamageEvent.DamageCause.FALL ||
                !(event.getEntity() instanceof Player player)) return;
        active = true;
        try {
            // Denied falls must not scan storage/Ender Chest. Preserve the
            // independent later permission and research checks.
            if (!player.hasPermission(PERMISSION) || !eligible(player,event)) return;
            var inventory = player.getInventory();
            var storage = inventory.getStorageContents();
            if (storage.length != 36) return;
            var offhand = inventory.getItemInOffHand();
            // At most 36 storage slots and one offhand for each tier, plus 27
            // Ender Chest slots for Tier II if a carried talisman is not admitted.
            Possession candidate = find(storage, Area.STORAGE, ANGEL, angel);
            if (candidate == null && matches(angel,offhand))
                candidate = new Possession(Area.OFFHAND, -1, ANGEL, offhand.clone());
            if (!player.hasPermission(PERMISSION) || !eligible(player,event)) return;
            if (candidate == null || !research.test(player,candidate.id())) {
                candidate = find(storage, Area.STORAGE, ENDER, ender);
                if (candidate == null && matches(ender,offhand))
                    candidate = new Possession(Area.OFFHAND, -1, ENDER, offhand.clone());
                if (candidate == null) {
                    var contents = player.getEnderChest().getContents();
                    if (contents.length != 27) return;
                    candidate = find(contents, Area.ENDER_CHEST, ENDER, ender);
                }
                if (candidate == null || !research.test(player,candidate.id())) return;
            }
            if (!player.hasPermission(PERMISSION) || !eligible(player,event) || !candidate.unchanged(player)) return;
            // One roll per eligible damage dispatch regardless of item count,
            // stack size or simultaneous possession of both tiers.
            int chance = roll.getAsInt();
            if (chance < 0 || chance >= 75 || !eligible(player,event) || !candidate.unchanged(player)) return;
            // No cancellation on withdrawn permission/research, even if a callback
            // during the chance decision changed admission. Keep the original item.
            if (player.hasPermission(PERMISSION) && research.test(player,candidate.id()) &&
                    player.hasPermission(PERMISSION) && eligible(player,event) && candidate.unchanged(player))
                event.setCancelled(true);
        } catch (RuntimeException failure) {
            // Read-only admission: never retry, grant protection, or touch inventory on failure.
            if (!admissionFailureReported) {
                admissionFailureReported = true;
                Bukkit.getLogger().warning("Slimeworks Angel Talisman admission failed; no protection granted "
                        + "(first failure this startup): " + failure.getClass().getSimpleName());
            }
        } finally {
            active = false;
        }
    }

    private static Possession find(ItemStack[] contents, Area area, NamespacedKey id, ItemStack template) {
        for (int slot = 0; slot < contents.length; slot++)
            if (matches(template,contents[slot]))
                return new Possession(area,slot,id,contents[slot].clone());
        return null;
    }

    private static boolean matches(ItemStack template, ItemStack item) {
        return item != null && item.getAmount() > 0 && item.getAmount() <= item.getMaxStackSize() &&
                template.isSimilar(item);
    }

    private static boolean eligible(Player player, EntityDamageEvent event) {
        return !event.isCancelled() && Double.isFinite(event.getFinalDamage()) && event.getFinalDamage() > 0 &&
                player.isOnline() && !player.isDead() &&
                (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
    }
}
