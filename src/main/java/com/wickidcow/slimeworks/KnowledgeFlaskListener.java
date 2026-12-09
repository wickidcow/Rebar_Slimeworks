package com.wickidcow.slimeworks;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.util.Arrays;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.function.Predicate;

/** Manual XP/item exchange; no dropped orbs, background tasks or player scans. */
public final class KnowledgeFlaskListener implements Listener {
    public static final int REDEEM_POINTS = 7;
    public enum Status { SUCCESS, INPUT_MISSING, INSUFFICIENT_XP, OUTPUT_BLOCKED, INVALID_STATE, CHANGED, COMMIT_FAILED }
    // One synchronous XP exchange across listener instances. Paper primary thread only.
    private static boolean active;
    private static final NamespacedKey EMPTY_KEY = new NamespacedKey("slimeworks", "flask_of_knowledge");
    private static final NamespacedKey FILLED_KEY = new NamespacedKey("slimeworks", "filled_flask_of_knowledge");
    private final ItemStack empty;
    private final ItemStack filled;
    private final Logger logger;

    public KnowledgeFlaskListener(SlimeworksItems items, Logger logger) {
        this.empty = Objects.requireNonNull(items).flaskOfKnowledge();
        this.filled = items.filledFlask();
        this.logger = Objects.requireNonNull(logger);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() ||
                (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        ItemStack hand = event.getItem();
        if (!flaskCarrier(hand)) return;
        // Paper can deny interacted-block use on a right-click-air event where
        // there is no block. Respect item use denial on both event types.
        boolean denied = event.useItemInHand() == Event.Result.DENY ||
                (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY);
        // Native filled flasks must not fall through to vanilla XP-bottle throwing.
        event.setUseItemInHand(Event.Result.DENY);
        if (denied || event.getHand() != EquipmentSlot.HAND ||
                (!empty.isSimilar(hand) && !filled.isSimilar(hand))) return;
        event.setCancelled(true);
        try {
            Player player = event.getPlayer();
            ItemStack expected = hand.clone();
            boolean filling = empty.isSimilar(expected);
            Status status = exchange(player, expected);
            player.sendActionBar(Component.text(switch (status) {
                case SUCCESS -> filling ? "Flask filled: one experience level spent" : "Flask redeemed: seven experience points";
                case INPUT_MISSING -> "Hold an authentic Slimeworks flask";
                case INSUFFICIENT_XP -> "At least one experience level required";
                case OUTPUT_BLOCKED -> "No room for filled flask; experience unchanged";
                case INVALID_STATE -> "Flask requires survival/adventure, permission and valid player state";
                case CHANGED -> "Held item or experience changed; retry";
                case COMMIT_FAILED -> "Flask exchange failed; inspect inventory and XP";
            }, status == Status.SUCCESS ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        } finally {
            // Authorization callbacks must not reopen the vanilla item-use path.
            event.setCancelled(true);
        }
    }

    // Identity, not display metadata or schema version, determines whether
    // vanilla carrier use is unsafe. Only exact current templates may exchange.
    private static boolean filledCarrier(ItemStack stack) {
        return stack != null && stack.getType() == Material.EXPERIENCE_BOTTLE &&
                RebarItem.isRebarItem(stack, FILLED_KEY);
    }

    private static boolean flaskCarrier(ItemStack stack) {
        return filledCarrier(stack) || (stack != null && stack.getType() == Material.GLASS_BOTTLE &&
                RebarItem.isRebarItem(stack, EMPTY_KEY));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onLaunch(PlayerLaunchProjectileEvent event) {
        if (filledCarrier(event.getItemStack())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDispense(BlockDispenseEvent event) {
        // Dispensers can throw XP bottles or fill glass bottles; droppers
        // merely transport items and must remain usable.
        if (event.getBlock().getType() == Material.DISPENSER && flaskCarrier(event.getItem()))
            event.setCancelled(true);
    }

    private record Experience(int level, float progress, int points) {
        static Experience read(Player player) {
            return new Experience(player.getLevel(), player.getExp(), player.calculateTotalExperiencePoints());
        }
        boolean valid() {
            return level >= 0 && Float.isFinite(progress) && progress >= 0 && progress < 1 && points >= 0;
        }
    }

    public Status exchange(Player player, ItemStack expectedHand) {
        if (!Bukkit.isPrimaryThread()) return Status.INVALID_STATE;
        if (expectedHand == null || (!empty.isSimilar(expectedHand) && !filled.isSimilar(expectedHand)))
            return Status.INPUT_MISSING;
        if (active) return Status.CHANGED;
        ItemStack expected = expectedHand.clone();
        active = true;
        try {
            return exchangeClaimed(player, expected);
        } finally {
            active = false;
        }
    }

    private static boolean usable(Player player) {
        GameMode mode = player.getGameMode();
        return player.isOnline() && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE);
    }

    private Status exchangeClaimed(Player player, ItemStack expectedHand) {
        boolean filling = empty.isSimilar(expectedHand);
        if (!usable(player)) return Status.INVALID_STATE;
        PlayerInventory inventory = player.getInventory();
        int held = inventory.getHeldItemSlot();
        ItemStack[] before = copy(inventory.getStorageContents());
        if (before.length != 36 || held < 0 || held > 8) return Status.INVALID_STATE;
        if (!Objects.equals(before[held], expectedHand)) return Status.CHANGED;
        if (!player.hasPermission("slimeworks.knowledgeflask.use")) return Status.INVALID_STATE;
        if (!usable(player) || inventory.getHeldItemSlot() != held ||
                !Arrays.equals(before, inventory.getStorageContents())) return Status.CHANGED;
        int limit = inventory.getMaxStackSize();
        for (ItemStack stack : before) {
            if (stack != null && !stack.getType().isAir() &&
                    (stack.getAmount() < 1 || stack.getAmount() > Math.min(limit, stack.getMaxStackSize())))
                return Status.INVALID_STATE;
        }
        Experience xpBefore = Experience.read(player);
        if (!xpBefore.valid()) return Status.INVALID_STATE;
        if (filling && xpBefore.level() < 1) return Status.INSUFFICIENT_XP;
        if (!filling && xpBefore.points() > Integer.MAX_VALUE - REDEEM_POINTS) return Status.INVALID_STATE;
        ItemStack[] after = copy(before);
        if (after[held].getAmount() == 1) after[held] = null;
        else after[held].setAmount(after[held].getAmount() - 1);
        if (filling && !OutputChestSupport.insertResult(after, filled, limit, true))
            return Status.OUTPUT_BLOCKED;

        if (!usable(player) || inventory.getHeldItemSlot() != held ||
                !Arrays.equals(before, inventory.getStorageContents()) ||
                !xpBefore.equals(Experience.read(player))) return Status.CHANGED;

        // Charge XP before crediting a filled flask; debit the flask before
        // crediting XP. On failure, undo the credit before refunding the debit.
        boolean creditAttempted = false;
        try {
            if (filling) {
                player.setLevel(xpBefore.level() - 1);
                player.setExp(xpBefore.progress());
                Experience xpAfter = Experience.read(player);
                if (!matchesFillDebit(xpBefore, xpAfter))
                    throw new IllegalStateException("Experience debit not confirmed");
                if (!usable(player) || inventory.getHeldItemSlot() != held ||
                        !Arrays.equals(before, inventory.getStorageContents()))
                    throw new IllegalStateException("Storage changed during experience debit");
                creditAttempted = true;
                inventory.setStorageContents(copy(after));
                if (!Arrays.equals(after, inventory.getStorageContents()))
                    throw new IllegalStateException("Filled flask credit not confirmed");
                if (!xpAfter.equals(Experience.read(player)))
                    throw new IllegalStateException("Experience changed during filled flask credit");
            } else {
                inventory.setStorageContents(copy(after));
                if (!Arrays.equals(after, inventory.getStorageContents()))
                    throw new IllegalStateException("Flask debit not confirmed");
                if (!usable(player) || inventory.getHeldItemSlot() != held ||
                        !xpBefore.equals(Experience.read(player)))
                    throw new IllegalStateException("Player or experience changed during flask debit");
                creditAttempted = true;
                int wanted = xpBefore.points() + REDEEM_POINTS;
                player.setExperienceLevelAndProgress(wanted);
                if (player.calculateTotalExperiencePoints() != wanted)
                    throw new IllegalStateException("Experience credit not confirmed");
                if (!Arrays.equals(after, inventory.getStorageContents()))
                    throw new IllegalStateException("Inventory changed during XP credit");
            }
            return Status.SUCCESS;
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS flask exchange failed: " + failure);
            boolean safe;
            if (filling) {
                safe = !creditAttempted || restoreStorage(inventory, before, after);
                if (safe) safe = restoreXP(player, xpBefore, current -> matchesFillDebit(xpBefore, current));
            } else {
                safe = !creditAttempted || restoreXP(player, xpBefore,
                        current -> current.valid() && current.points() == xpBefore.points() + REDEEM_POINTS);
                if (safe) safe = restoreStorage(inventory, before, after);
            }
            if (!safe) logger.severe("SLIMEWORKS RECONCILIATION REQUIRED (Flask of Knowledge): " +
                    "credit rollback unconfirmed or debit restoration failed; inspect player XP and storage before refunding.");
            return Status.COMMIT_FAILED;
        }
    }

    private static boolean matchesFillDebit(Experience before, Experience current) {
        return current.valid() && current.level() == before.level() - 1 &&
                Float.compare(current.progress(), before.progress()) == 0 &&
                before.points() - (long) current.points() >= REDEEM_POINTS;
    }

    // Restore only states we can attribute to this exchange. Unknown or unreadable
    // state is not permission to overwrite an inventory or refund an uncertain credit.
    private boolean restoreStorage(PlayerInventory inventory, ItemStack[] expected, ItemStack[] attempted) {
        try {
            ItemStack[] current = inventory.getStorageContents();
            if (Arrays.equals(expected, current)) return true;
            if (!Arrays.equals(attempted, current)) return false;
        } catch (RuntimeException failure) { logger.severe("Flask storage read failed: " + failure); return false; }
        try { inventory.setStorageContents(copy(expected)); }
        catch (RuntimeException failure) { logger.severe("Flask storage rollback write failed: " + failure); }
        try { return Arrays.equals(expected, inventory.getStorageContents()); }
        catch (RuntimeException failure) { logger.severe("Flask storage rollback check failed: " + failure); return false; }
    }

    private boolean restoreXP(Player player, Experience expected, Predicate<Experience> attempted) {
        try {
            Experience current = Experience.read(player);
            if (expected.equals(current)) return true;
            if (!attempted.test(current)) return false;
        } catch (RuntimeException failure) { logger.severe("Flask XP read failed: " + failure); return false; }
        try {
            player.setLevel(expected.level());
            player.setExp(expected.progress());
        } catch (RuntimeException failure) { logger.severe("Flask XP rollback write failed: " + failure); }
        try { return expected.equals(Experience.read(player)); }
        catch (RuntimeException failure) { logger.severe("Flask XP rollback check failed: " + failure); return false; }
    }

    private static ItemStack[] copy(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
}
