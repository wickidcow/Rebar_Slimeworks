package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/** One protected crop change per use. No region-wide growth, ticking or scans. */
public final class InfernalBonemealListener implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("slimeworks", "infernal_bonemeal");
    private static final String PERMISSION = "slimeworks.infernalbonemeal.use";
    private final ItemStack template;
    private final Logger logger;
    // Synchronous Paper-only transaction; callbacks must not reenter even via another listener.
    private static boolean active;

    public InfernalBonemealListener(SlimeworksItems items, Logger logger) {
        template = items.infernalBonemeal();
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (!nativeCarrier(item)) return;
        // Do not let a native or stale-schema meal fall through to ordinary bone meal.
        // Leave unrelated block interactions alone.
        boolean denied = event.useItemInHand() == Event.Result.DENY ||
                event.useInteractedBlock() == Event.Result.DENY;
        event.setUseItemInHand(Event.Result.DENY);
        Block crop = event.getClickedBlock();
        if (denied || event.getHand() != EquipmentSlot.HAND || crop == null ||
                crop.getType() != Material.NETHER_WART || !template.isSimilar(item)) return;
        event.setCancelled(true);
        try {
            grow(event.getPlayer(), crop, item.clone());
        } finally {
            event.setCancelled(true);
        }
    }

    private static boolean nativeCarrier(ItemStack item) {
        return item != null && item.getType() == Material.BONE_MEAL && RebarItem.isRebarItem(item, ID);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDispense(BlockDispenseEvent event) {
        if (event.getBlock().getType() == Material.DISPENSER && nativeCarrier(event.getItem()))
            event.setCancelled(true);
    }

    public enum Status { GROWN, REJECTED, MATURE, DENIED, CHANGED, COMMIT_FAILED }

    public Status grow(Player player, Block crop, ItemStack expected) {
        if (!Bukkit.isPrimaryThread() || expected == null || !template.isSimilar(expected) ||
                expected.getAmount() < 1 || expected.getAmount() > expected.getMaxStackSize() ||
                crop == null) return Status.REJECTED;
        if (active) return Status.CHANGED;
        expected = expected.clone();
        active = true;
        try {
            if (!permitted(player) || crop.getType() != Material.NETHER_WART ||
                    !(crop.getBlockData() instanceof Ageable current)) return Status.REJECTED;
            if (current.getAge() >= current.getMaximumAge()) return Status.MATURE;
            BlockData original = current.clone();
            Ageable next = (Ageable) current.clone();
            next.setAge(current.getAge() + 1);
            PlayerInventory inventory = player.getInventory();
            int slot = inventory.getHeldItemSlot();
            if (slot < 0 || slot > 8) return Status.REJECTED;
            ItemStack[] before = snapshot(inventory);
            if (before.length != 36 || !expected.equals(before[slot])) return Status.CHANGED;

            // Both cancellable hooks are dispatched before charging anything.
            // Reject changed proposals rather than apply unrelated plugin writes.
            BlockState proposed = crop.getState();
            proposed.setBlockData(next);
            BlockGrowEvent growth = new BlockGrowEvent(crop, proposed);
            Bukkit.getPluginManager().callEvent(growth);
            if (growth.isCancelled()) return Status.DENIED;
            if (!next.equals(proposed.getBlockData()) || !original.equals(crop.getBlockData()))
                return Status.CHANGED;
            var changes = new ArrayList<>(List.of(proposed));
            BlockFertilizeEvent fertilize = new BlockFertilizeEvent(crop, player, changes);
            Bukkit.getPluginManager().callEvent(fertilize);
            if (fertilize.isCancelled()) return Status.DENIED;
            if (!permitted(player) || changes.size() != 1 || changes.getFirst() != proposed ||
                    !next.equals(proposed.getBlockData()) || !original.equals(crop.getBlockData()) ||
                    slot != inventory.getHeldItemSlot() ||
                    !Arrays.equals(before, inventory.getStorageContents())) return Status.CHANGED;

            ItemStack[] after = before.clone();
            if (expected.getAmount() == 1) after[slot] = null;
            else {
                after[slot] = expected.clone();
                after[slot].setAmount(expected.getAmount() - 1);
            }
            if (!ExternalInventoryCommit.commitStorageOnly(inventory, before, after, logger,
                    "Infernal Bonemeal debit at " + crop.getLocation())) return Status.COMMIT_FAILED;
            // Charge before world mutation. If a write throws after it succeeds,
            // the observed crop state decides whether a refund is safe.
            try {
                if (permitted(player) && slot == inventory.getHeldItemSlot() &&
                        Arrays.equals(after, inventory.getStorageContents()) &&
                        original.equals(crop.getBlockData()) && proposed.update(false, false) &&
                        next.equals(crop.getBlockData())) return Status.GROWN;
            } catch (RuntimeException failure) {
                logger.warning("Infernal Bonemeal growth write failed: " + failure);
            }
            if (next.equals(crop.getBlockData())) return Status.GROWN;
            if (original.equals(crop.getBlockData()) && slot == inventory.getHeldItemSlot() &&
                    Arrays.equals(after, inventory.getStorageContents())) {
                if (ExternalInventoryCommit.commitStorageOnly(inventory, after, before, logger,
                        "Infernal Bonemeal refund at " + crop.getLocation())) return Status.COMMIT_FAILED;
            }
            logger.severe("SLIMEWORKS RECONCILIATION REQUIRED: uncertain Infernal Bonemeal debit at " + crop.getLocation());
            return Status.COMMIT_FAILED;
        } finally {
            active = false;
        }
    }

    private static boolean permitted(Player player) {
        return player.hasPermission(PERMISSION) && player.isOnline() && !player.isDead() &&
                (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
    }

    private static ItemStack[] snapshot(PlayerInventory inventory) {
        return Arrays.stream(inventory.getStorageContents()).map(s -> s == null ? null : s.clone())
                .toArray(ItemStack[]::new);
    }
}
