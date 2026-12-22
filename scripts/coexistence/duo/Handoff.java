package check;

import com.wickidcow.slimeworks.CoexistenceTransfer;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import com.wickidcow.slimeworks.CoexistenceTransfer.Result;
import com.wickidcow.slimeworks.CoexistenceTransferJournal;
import com.wickidcow.slimeworks.CoexistenceTransferGuard;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.Arrays;
import java.util.UUID;
import org.bukkit.*;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Single-use custody for the private loopback lab only. No live server registration. */
final class Handoff implements Listener {
    private static final NamespacedKey STAMP = new NamespacedKey("workshopcheck", "owner");
    private static final NamespacedKey ESCROW = new NamespacedKey("workshopcheck", "escrow");
    private static final NamespacedKey ARRIVAL = new NamespacedKey("slimeworks", "coexistence_arrival_v1");
    private final JavaPlugin plugin;
    private final boolean stockOnly;
    private final Thread owner = Thread.currentThread();
    private final Path directory;
    private CoexistenceTransferJournal journal;
    private UUID operation;
    private final boolean deposit = Boolean.getBoolean("sw.deposit");
    private final int slot = Boolean.getBoolean("sw.capacitor") ? 8 : 1;
    private static final UUID PEER = UUID.fromString("ac53b321-a9f5-30cf-9f68-c560fbbfc429");
    private boolean restoredDecision, settled;
    private Player peer;
    private CoexistenceTransferGuard guard;
    private boolean accepting;
    private InventoryClickEvent candidate;
    private CoexistenceTransfer.PendingSwap swap;
    private int clickTick;
    private boolean witnessed, cancelled;
    private Runnable finish;
    private String expected;

    Handoff(JavaPlugin plugin, boolean stockOnly) {
        this.plugin = plugin;
        directory = plugin.getDataFolder().toPath();
        this.stockOnly = stockOnly;
        if ("verify".equals(System.getProperty("sw.fixture")) || "reconcile".equals(System.getProperty("sw.fixture")))
            reserve();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void reserve() {
        var world = Bukkit.getWorld("slimeworks");
        require(guard == null && world != null, "missing or duplicate site");
        guard = new CoexistenceTransferGuard(world.getUID(), 15, 108, 8);
        Bukkit.getPluginManager().registerEvents(guard, plugin);
    }

    private void storage(Callable<CoexistenceTransferJournal> job, Consumer<CoexistenceTransferJournal> ready) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                var result = job.call();
                Bukkit.getScheduler().runTask(plugin, () -> ready.accept(result));
            } catch (Exception failure) {
                plugin.getLogger().severe("Handoff quarantined on worker: " + failure);
            }
        });
    }

    void restore(Runnable ready) {
        require(guard != null && journal == null, "unexpected restore");
        storage(() -> CoexistenceTransferJournal.open(directory, owner), saved -> {
            journal = saved;
            restoredDecision = saved.decided();
            operation = saved.operation();
            expected = saved.commitment();
            ready.run();
        });
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("Handoff quarantined: " + why);
    }

    // Match the UUID even before both clients have rejoined. A player-side copy can be stale too.
    private boolean pending(org.bukkit.entity.Entity actor) {
        return guard != null && !settled && PEER.equals(actor.getUniqueId());
    }

    @EventHandler public void drop(PlayerDropItemEvent e) {
        if (pending(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler public void pickup(EntityPickupItemEvent e) {
        if (pending(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler public void swap(PlayerSwapHandItemsEvent e) {
        if (pending(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler public void use(PlayerInteractEvent e) {
        if (pending(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler public void travel(PlayerTeleportEvent e) {
        if (pending(e.getPlayer()) && e.getTo() != null && e.getFrom().getWorld() != e.getTo().getWorld())
            e.setCancelled(true);
    }

    private boolean target(Inventory inventory) {
        return guard != null && inventory != null && inventory.getType() == InventoryType.DISPENSER
                && guard.protects(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void open(InventoryOpenEvent e) {
        if (target(e.getInventory()) ? (!accepting || e.getPlayer() != peer) : pending(e.getPlayer()))
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e) {
        if (target(e.getInventory()) || pending(e.getWhoClicked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void click(InventoryClickEvent e) {
        if (!target(e.getInventory())) {
            if (pending(e.getWhoClicked())) e.setCancelled(true);
            return;
        }
        if (!accepting || e.getWhoClicked() != peer || e.getClick() != ClickType.NUMBER_KEY
                || e.getAction() != InventoryAction.HOTBAR_SWAP
                || e.getHotbarButton() != 7 || e.getRawSlot() != slot || e.getInventory().getViewers().size() != 1) {
            e.setCancelled(true);
            return;
        }
        accepting = false;
        e.setCancelled(true);
        var d = tile();
        clickTick = Bukkit.getCurrentTick();
        swap = read(d).arm(clickTick, expected, peer.getPersistentDataContainer().get(STAMP, PersistentDataType.STRING),
                bytes(peer.getInventory().getItem(7)), d.getPersistentDataContainer().get(STAMP, PersistentDataType.STRING),
                bytes(d.getInventory().getItem(slot)));
        candidate = e;
        e.setCancelled(false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void decision(InventoryClickEvent event) {
        if (candidate != event) return;
        candidate = null;
        cancelled = event.isCancelled();
        if (cancelled) swap = null;
        Bukkit.getScheduler().runTask(plugin, this::finishClick);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void changed(PlayerInventorySlotChangeEvent event) {
        if (swap == null || event.getPlayer() != peer || event.getSlot() != 7) return;
        var pending = swap;
        swap = null;
        require(candidate == null && target(peer.getOpenInventory().getTopInventory()), "unexpected menu");
        var d = tile();
        var current = read(d);
        require(pending.confirm(Bukkit.getCurrentTick(), peer.getUniqueId(), event.getSlot(),
                bytes(event.getOldItemStack()), bytes(event.getNewItemStack()), current,
                peer.getPersistentDataContainer().get(STAMP, PersistentDataType.STRING), bytes(peer.getInventory().getItem(7)),
                d.getPersistentDataContainer().get(STAMP, PersistentDataType.STRING), bytes(d.getInventory().getItem(slot))),
                "unconfirmed exchange");
        // No slot or menu mutation inside Paper's inventory notification.
        if (!interrupted()) stamp(d, current, true);
        witnessed = true;
        plugin.getLogger().info("HANDOFF slot click=" + clickTick + " change=" + Bukkit.getCurrentTick()
                + " confirmed=" + !interrupted());
    }

    private boolean interrupted() {
        return stockOnly && Boolean.getBoolean("sw.interrupt");
    }

    // Menu close and fault injection run outside the inventory callback.
    // Neither can create missing confirmation stamps.
    private void finishClick() {
        var done = finish;
        finish = null;
        swap = null;
        require(done != null && cancelled == (stockOnly && Boolean.getBoolean("sw.cancelClick")), "click decision");
        require(cancelled != witnessed, "missing or unexpected slot notification");
        peer.closeInventory();
        var required = cancelled ? Result.UNCHANGED : interrupted() ? Result.QUARANTINE : Result.COMMITTED;
        require(observe() == required, "changed after notification");
        plugin.getLogger().info("HANDOFF checkpoint tick=" + Bukkit.getCurrentTick() + " state=" + required);
        done.run();
    }

    private Dispenser tile() {
        var w = Bukkit.getWorld("slimeworks");
        require(Bukkit.isPrimaryThread() && w != null && w.isChunkLoaded(0, 0)
                && peer.isOnline() && peer.getWorld() == w && peer.getItemOnCursor().isEmpty()
                && peer.getUniqueId().equals(PEER), "owner unavailable");
        var dispenser = (Dispenser) w.getBlockAt(15,108,8).getState(false);
        require((guard == null || target(dispenser.getInventory()))
                && dispenser.getLootTable() == null && !dispenser.isLocked(), "unavailable dispenser");
        return dispenser;
    }

    private static byte[] bytes(ItemStack item) {
        return item == null || item.isEmpty() ? null : item.serializeAsBytes();
    }

    private CoexistenceTransfer read(Dispenser tile) {
        var arrival = stockOnly ? "local-stock-only" :
                peer.getPersistentDataContainer().get(ARRIVAL, PersistentDataType.STRING);
        var route = new CoexistenceTransfer.Route(operation, tile.getWorld().getUID(), tile.getX(), tile.getY(),
                tile.getZ(), slot, peer.getUniqueId(), 7, arrival, deposit);
        var bag = peer.getInventory().getContents();
        var chest = peer.getEnderChest().getContents();
        var profile = Arrays.copyOf(bag, bag.length + chest.length);
        profile[7] = null;
        System.arraycopy(chest, 0, profile, bag.length, chest.length);
        var contents = tile.getInventory().getContents();
        contents[slot] = null;
        return new CoexistenceTransfer(route, tile.getPersistentDataContainer().get(ESCROW, PersistentDataType.BYTE_ARRAY),
                ItemStack.serializeItemsAsBytes(profile), ItemStack.serializeItemsAsBytes(contents));
    }

    private Result observe() {
        var d = tile();
        return read(d).review(expected, peer.getPersistentDataContainer().get(STAMP, PersistentDataType.STRING),
                bytes(peer.getInventory().getItem(7)), d.getPersistentDataContainer().get(STAMP, PersistentDataType.STRING),
                bytes(d.getInventory().getItem(slot)));
    }

    private void stamp(Dispenser d, CoexistenceTransfer transfer, boolean after) {
        peer.getPersistentDataContainer().set(STAMP, PersistentDataType.STRING, transfer.stamp(true, after));
        d.getPersistentDataContainer().set(STAMP, PersistentDataType.STRING, transfer.stamp(false, after));
        require(d.update(false, false), "mark tile");
    }

    void begin(Player player, ItemStack original, Runnable done) {
        peer = player;
        var d = tile();
        var source = d.getInventory();
        require(guard == null && expected == null && source.getViewers().isEmpty()
                && original.equals(source.getItem(slot)) && peer.getInventory().getItem(7) == null
                && !peer.getPersistentDataContainer().has(STAMP) && !d.getPersistentDataContainer().has(STAMP)
                && !d.getPersistentDataContainer().has(ESCROW)
                && !original.getPersistentDataContainer().has(new NamespacedKey("slimeworks","grid_charge_v1")), "initial stock");
        reserve();
        operation = UUID.randomUUID();
        // Set up the inverse trial from the same already produced stack, before the checkpoint.
        if (deposit) {
            source.clear(slot);
            peer.getInventory().setItem(7, original.clone());
        }
        d.getPersistentDataContainer().set(ESCROW, PersistentDataType.BYTE_ARRAY, original.serializeAsBytes());
        var transfer = read(d);
        expected = transfer.commitment();
        stamp(d, transfer, false);
        require(observe() == Result.UNCHANGED, "before");
        storage(() -> {
            Files.createDirectories(directory);
            return CoexistenceTransferJournal.prepare(directory, owner, transfer);
        }, saved -> {
            journal = saved;
            require(expected.equals(saved.commitment()) && observe() == Result.UNCHANGED, "preparation changed");
            // Lab fault injection only. Establish the two pre-swap images independently.
            peer.saveData();
            peer.getWorld().save();
            Bukkit.getScheduler().runTaskLater(plugin, () -> openTransfer(done), 10);
        });
    }

    private void openTransfer(Runnable done) {
        var source = tile().getInventory();
        require(source.getViewers().isEmpty() && observe() == Result.UNCHANGED, "stale preparation");
        finish = done;
        accepting = true;
        require(peer.openInventory(source) != null, "open denied");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (finish == null) return;
            accepting = false;
            finish = null;
            swap = null;
            candidate = null;
            peer.closeInventory();
            throw new AssertionError("Handoff quarantined: no click");
        }, 24);
    }

    Result inspect(Player player) {
        peer = player;
        require(guard != null && tile().getInventory().getViewers().isEmpty(), "observer");
        return journal.allow(observe());
    }

    // Assert the actual cut separately. Recovery must never consult the requested save mode.
    void requireCut(Player player, boolean verifying) {
        if (stockOnly && Boolean.getBoolean("sw.cancelClick")) {
            require(inspect(player) == Result.UNCHANGED, "cancelled exchange moved stock");
            return;
        }
        Result required = switch (System.getProperty("sw.save")) {
            case "player" -> verifying ? Result.COMMITTED : deposit ? Result.RETURN_ESCROW : Result.CLEAR_STALE_SLOT;
            case "world" -> verifying ? Result.UNCHANGED : deposit ? Result.CLEAR_STALE_SLOT : Result.RETURN_ESCROW;
            case "both" -> Result.COMMITTED;
            default -> throw new AssertionError("unknown cut");
        };
        require(inspect(player) == required, "unexpected save cut");
    }

    void recover(Player player, Consumer<Boolean> done) {
        recover(player, done, () -> {}, () -> { throw new AssertionError("Handoff quarantined: stale claim"); });
    }

    // Test-only interleaving between the durable decision and the physical comparison.
    void recover(Player player, Consumer<Boolean> done, Runnable afterClaim, Runnable rejected) {
        var decision = inspect(player);
        require(decision != Result.QUARANTINE, "conflict");
        var authority = journal;
        storage(() -> {
            if (!authority.decided()) return authority.claim(decision);
            authority.check();
            return authority;
        }, saved -> {
            require(journal == authority, "changed journal");
            journal = saved;
            plugin.getLogger().info("HANDOFF review " + decision + " previousClaim=" + authority.decided());
            if (stockOnly && Boolean.getBoolean("sw.stopAfterClaim")) {
                require(!authority.decided(), "already claimed");
                plugin.getLogger().info("CRASH-LAB reconcile");
                return;
            }
            afterClaim.run();
            if (decision == Result.CLEAR_STALE_SLOT || decision == Result.RETURN_ESCROW) {
                if (!correct(decision)) {
                    rejected.run();
                    return;
                }
            } else {
                require(inspect(player) == decision, "changed while claiming");
            }
            done.accept(settle());
        });
    }

    private boolean correct(Result decision) {
        var d = tile();
        var data = d.getPersistentDataContainer();
        var transfer = read(d);
        var tray = d.getInventory();
        var playerStamp = peer.getPersistentDataContainer().get(STAMP, PersistentDataType.STRING);
        var action = journal.consumeCorrection(transfer, playerStamp, bytes(peer.getInventory().getItem(7)),
                data.get(STAMP, PersistentDataType.STRING), bytes(tray.getItem(slot)));
        if (action != decision || !tray.getViewers().isEmpty()) return false;
        var item = decision == Result.RETURN_ESCROW
                ? ItemStack.deserializeBytes(data.get(ESCROW, PersistentDataType.BYTE_ARRAY)) : null;
        if (item != null && (item.isEmpty() || item.getAmount() > Math.min(item.getMaxStackSize(), tray.getMaxStackSize())
                || !Arrays.equals(bytes(item), data.get(ESCROW, PersistentDataType.BYTE_ARRAY)))) return false;
        if (observe() != action) return false;
        tray.setItem(slot, item);
        boolean after = transfer.stamp(true, true).equals(playerStamp);
        data.set(STAMP, PersistentDataType.STRING, transfer.stamp(false, after));
        require(d.update(false, false), "settlement");
        return true;
    }

    private boolean settle() {
        var result = observe();
        require(journal.decided() && journal.allow(result) != Result.QUARANTINE && observe() == result, "repeat review");
        // A claim proves exclusive authority, not persistence of a correction.
        // Keep the player isolated until a subsequent boot sees the aligned result.
        settled = restoredDecision;
        return (result == Result.COMMITTED) != deposit;
    }
}
