package check;

import com.wickidcow.slimeworks.CoexistenceTransfer.Result;
import io.papermc.paper.event.block.BlockPreDispenseEvent;
import java.util.Arrays;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dropper;
import org.bukkit.block.Hopper;
import org.bukkit.block.data.Directional;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Two-client storage test only. No machine, world-switch or MVI coverage. */
public final class StockCheck extends JavaPlugin implements Listener {
    private Player peer, observer;
    private Handoff handoff;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Stock trial failed");
    }

    @Override public void onEnable() {
        check(Bukkit.getPort() == 25887 && "127.0.0.1".equals(Bukkit.getIp())
                && !Bukkit.getOnlineMode() && Bukkit.hasWhitelist());
        handoff = new Handoff(this, true);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        var p = event.getPlayer();
        if (p.getName().equals("SWLabPeer")) peer = p;
        else if (p.getName().equals("SWLabPlayer")) observer = p;
        else throw new AssertionError("Unknown player");
        p.setInvulnerable(true);
        if (observer != null && peer != null) Bukkit.getScheduler().runTaskLater(this, () -> {
            if ("withdraw".equals(System.getProperty("sw.fixture"))) test();
            else frames();
        }, 20);
    }

    private Player challenged;
    private int deaths, spawns;
    private boolean prevented, controlDeath;

    @EventHandler(priority = EventPriority.HIGHEST)
    public void death(PlayerDeathEvent event) {
        if (event.getEntity() != challenged) return;
        deaths++;
        prevented = event.isCancelled();
        // Rescue the control after measuring the guard. Never restore any items.
        if (controlDeath) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void spawn(ItemSpawnEvent event) {
        if (challenged != null) spawns++;
    }

    private void lethal(Player user, boolean pending) {
        check(user.isOnline() && !user.isDead() && user.isInvulnerable() && user.getGameMode() == GameMode.SURVIVAL);
        var before = ItemStack.serializeItemsAsBytes(user.getInventory().getContents());
        challenged = user;
        controlDeath = !pending;
        deaths = spawns = 0;
        try {
            user.setInvulnerable(false);
            user.setHealth(0);
        } finally {
            user.setInvulnerable(true);
            challenged = null;
        }
        getLogger().info("DEATH actor=" + user.getName() + " events=" + deaths + " prevented=" + prevented
                + " spawns=" + spawns + " health=" + user.getHealth());
        check(deaths == 1 && prevented == pending && spawns == 0 && !user.isDead() && user.getHealth() > 0);
        if (pending) check(user.getHealth() == 1.0);
        check(Arrays.equals(before, ItemStack.serializeItemsAsBytes(user.getInventory().getContents())));
    }

    private ItemFrame reserved, control;
    private int denied, allowed;

    @EventHandler(priority = EventPriority.MONITOR)
    public void interact(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getPlayer() == peer && event.getRightClicked() == reserved && event.isCancelled()) denied++;
        if (event.getPlayer() == observer && event.getRightClicked() == control && !event.isCancelled()) allowed++;
    }

    private ItemFrame frame(World world, int x, Player user) {
        var wall = world.getBlockAt(x,111,7);
        check(wall.isEmpty() && world.getBlockAt(x,111,8).isEmpty());
        wall.setType(Material.STONE, false);
        check(user.teleport(new Location(world, x + .5, 110, 9.5, 180, 0)));
        return world.spawn(new Location(world, x + .5, 111.5, 8.5), ItemFrame.class,
                entity -> check(entity.setFacingDirection(BlockFace.SOUTH, true)));
    }

    // Both clients try a real use-on-entity action before reading the receipt.
    // Only the observer gets a fresh control stack. Never set the peer's items.
    private void frames() {
        var world = Bukkit.getWorld("slimeworks");
        check(world.isChunkLoaded(0, 0) && observer.getInventory().isEmpty());
        var before = ItemStack.serializeItemsAsBytes(peer.getInventory().getContents());
        var held = peer.getInventory().getItem(7);
        int count = held == null ? 0 : held.getAmount();
        reserved = frame(world, 15, peer);
        control = frame(world, 14, observer);
        var stone = ItemStack.of(Material.STONE);
        observer.getInventory().setItem(7, stone.clone());
        Bukkit.getScheduler().runTaskLater(this, () -> {
            peer.sendActionBar(net.kyori.adventure.text.Component.text("sw-frame-" + reserved.getEntityId()));
            observer.sendActionBar(net.kyori.adventure.text.Component.text("sw-frame-" + control.getEntityId()));
        }, 5);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            getLogger().info("FRAME held=" + count + " denied=" + denied + " allowed=" + allowed
                    + " reserved=" + reserved.getItem() + " control=" + control.getItem());
            check(peer.isOnline() && observer.isOnline() && denied == 1 && allowed == 1);
            check(peer.getInventory().getHeldItemSlot() == 7 && reserved.getItem().isEmpty());
            check(Arrays.equals(before, ItemStack.serializeItemsAsBytes(peer.getInventory().getContents())));
            check(stone.equals(control.getItem()) && observer.getInventory().isEmpty());
            getLogger().info("FRAME PASS");
            reserved.remove();
            control.remove();
            world.getBlockAt(15,111,7).setType(Material.AIR, false);
            world.getBlockAt(14,111,7).setType(Material.AIR, false);
            lethal(peer, true);
            lethal(observer, false);
            challenge();
        }, 24);
    }

    private int pulls, pushes, protectedBreaks, blockedEjections, controlMoves;
    private Inventory controlTray;

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void moved(InventoryMoveItemEvent event) {
        if (controlTray != null && controlTray.equals(event.getSource())) controlMoves++;
    }

    private boolean target(Block b) {
        return b.getWorld().getName().equals("slimeworks") && b.getX() == 15 && b.getY() == 108 && b.getZ() == 8;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void search(HopperInventorySearchEvent event) {
        if (!target(event.getSearchBlock()) || event.getInventory() != null) return;
        if (event.getContainerType() == HopperInventorySearchEvent.ContainerType.SOURCE) pulls++;
        else pushes++;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void breaking(BlockBreakEvent event) {
        if (target(event.getBlock()) && event.isCancelled()) protectedBreaks++;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void dispensing(BlockPreDispenseEvent event) {
        if (target(event.getBlock()) && event.isCancelled()) blockedEjections++;
    }

    private Block place(World world, int x, int y, Material type, BlockFace facing) {
        var block = world.getBlockAt(x, y, 8);
        check(block.isEmpty());
        var data = (Directional) type.createBlockData();
        data.setFacing(facing);
        block.setBlockData(data, false);
        return block;
    }

    private static boolean only(Inventory inventory, ItemStack item) {
        var expected = new ItemStack[inventory.getSize()];
        expected[0] = item;
        return Arrays.equals(expected, inventory.getContents());
    }

    // Exercise native block operations while the two owners may disagree and
    // before the worker even reads the receipt. Use only the fresh stock seed.
    private void challenge() {
        var world = Bukkit.getWorld("slimeworks");
        check(world.isChunkLoaded(0, 0) && world.isChunkLoaded(1, 0));
        var block = world.getBlockAt(15,108,8);
        var dispenser = (Dispenser) block.getState();
        var source = dispenser.getInventory();
        var before = source.getContents();
        check(!observer.breakBlock(block) && protectedBreaks == 1);
        if (!source.isEmpty()) {
            dispenser.dispense();
            check(blockedEjections == 1);
        }
        var below = place(world, 15, 107, Material.HOPPER, BlockFace.DOWN);
        var across = place(world, 16, 108, Material.HOPPER, BlockFace.WEST);
        var above = place(world, 15, 109, Material.DROPPER, BlockFace.DOWN);
        var pull = ((Hopper) below.getState()).getInventory();
        var push = ((Hopper) across.getState()).getInventory();
        var dropper = (Dropper) above.getState();
        var stone = ItemStack.of(Material.STONE);
        var dirt = ItemStack.of(Material.DIRT);
        push.setItem(0, stone.clone());
        dropper.getInventory().setItem(0, dirt.clone());
        dropper.drop();
        check(only(dropper.getInventory(), dirt));

        // An unreserved dispenser must still receive a dropper insertion and feed a hopper.
        var control = place(world, 12, 108, Material.DISPENSER, BlockFace.NORTH);
        var sender = place(world, 12, 109, Material.DROPPER, BlockFace.DOWN);
        var receiver = place(world, 12, 107, Material.HOPPER, BlockFace.DOWN);
        controlTray = ((Dispenser) control.getState()).getInventory();
        var input = (Dropper) sender.getState();
        var sink = ((Hopper) receiver.getState()).getInventory();
        input.getInventory().setItem(0, dirt.clone());
        input.drop();
        check(input.getInventory().isEmpty() && only(controlTray, dirt));
        Bukkit.getScheduler().runTaskLater(this, () -> {
            check(pulls > 0 && pushes > 0 && pull.isEmpty() && only(push, stone));
            check(only(dropper.getInventory(), dirt) && controlTray.isEmpty() && only(sink, dirt));
            check(Arrays.equals(before, ((Dispenser) block.getState()).getInventory().getContents()));
            check(controlMoves == ("verify".equals(System.getProperty("sw.fixture")) ? 0 : 1));
            controlTray = null;
            getLogger().info("CUSTODY PASS controlMoves=" + controlMoves + " pulls=" + pulls + " pushes=" + pushes + " breaks=" + protectedBreaks
                    + " ejections=" + blockedEjections);
            push.clear();
            sink.clear();
            dropper.getInventory().clear();
            for (var fixture : new Block[]{below, across, above, control, sender, receiver})
                fixture.setType(Material.AIR, false);
            handoff.restore(peer, this::test);
        }, 24);
    }

    // Registered after Handoff at the same priority. Exercise a downstream veto
    // of a real number-key click after the before images have already passed.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void veto(InventoryClickEvent event) {
        if (!Boolean.getBoolean("sw.cancelClick") || event.getWhoClicked() != peer) return;
        check(event.getRawSlot() == handoff.slot() && event.getHotbarButton() == 7);
        event.setCancelled(true);
        getLogger().info("HANDOFF veto");
    }

    // The transfer slots are the only holes. Compare all other slots after
    // each restart, including the offhand and the separate ender inventory.
    private void surrounding(Inventory tray, boolean initialize) {
        boolean full = Boolean.getBoolean("sw.full");
        var bag = peer.getInventory();
        var chest = peer.getEnderChest();
        if (initialize) check(bag.isEmpty() && chest.isEmpty() && tray.isEmpty());
        for (var inv : new Inventory[]{bag, chest, tray}) {
            int length = inv.getStorageContents().length;
            for (int i = 0; i < length; i++) {
                if ((inv == bag && i == 7) || (inv == tray && i == handoff.slot())) continue;
                if (!full) {
                    check(inv.getItem(i) == null);
                    continue;
                }
                var type = inv == bag ? Material.STONE : inv == tray ? Material.DIRT : Material.BRICKS;
                var stack = ItemStack.of(type, 64);
                if (initialize) inv.setItem(i, stack.clone());
                check(stack.equals(inv.getItem(i)));
            }
        }
        for (var armor : bag.getArmorContents()) check(armor == null || armor.isEmpty());
        if (!full) {
            check(bag.getItemInOffHand().isEmpty());
            return;
        }
        var offhand = ItemStack.of(Material.COBBLESTONE, 64);
        if (initialize) bag.setItemInOffHand(offhand.clone());
        check(offhand.equals(bag.getItemInOffHand()));
    }

    // Simulate another writer in this disposable dispenser only. Occupy
    // the empty destination or change just the metadata of a stale copy.
    private ItemStack competing(boolean trayGlass) {
        var stack = trayGlass ? ItemStack.of(Material.GLASS, 8) : ItemStack.of(Material.GRAVEL, 64);
        check(stack.editMeta(meta -> meta.getPersistentDataContainer().set(new NamespacedKey(this, "competitor"),
                org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1)));
        return stack;
    }

    private void test() {
        var w = Bukkit.getWorld("slimeworks");
        boolean start = "withdraw".equals(System.getProperty("sw.fixture"));
        var block = w.getBlockAt(15,108,8);
        if (start) {
            check(block.isEmpty() && peer.getInventory().isEmpty() && observer.getInventory().isEmpty());
            block.setType(Material.DISPENSER, false);
            for (var user : new Player[]{observer,peer}) {
                int x = user == peer ? 15 : 14;
                w.getBlockAt(x,109,9).setType(Material.STONE, false);
                check(user.teleport(new Location(w,x + .5,110,9.5)));
            }
        }
        var tray = ((Dispenser) block.getState()).getInventory();
        int slot = handoff.slot();
        var glass = ItemStack.of(Material.GLASS,8);
        surrounding(tray, start);
        if (!start) {
            getLogger().info("Before review player=" + peer.getInventory().getItem(7) + " tray=" + tray.getItem(slot));
            check(observer.openInventory(tray) == null);
            // No transfer into another inventory while player and container may disagree.
            check(peer.openInventory(peer.getEnderChest()) == null);
            boolean verifying = "verify".equals(System.getProperty("sw.fixture"));
            boolean cutDuringReview = Boolean.getBoolean("sw.stopAfterClaim") || Boolean.getBoolean("sw.stopAfterWrite");
            boolean interfere = Boolean.getBoolean("sw.interfere");
            boolean splitGlass = glass.equals(peer.getInventory().getItem(7));
            if (Boolean.getBoolean("sw.interrupt") || (verifying && (cutDuringReview || interfere))) {
                boolean trayGlass = glass.equals(tray.getItem(slot)) || (interfere && competing(true).equals(tray.getItem(slot)));
                check(handoff.inspect(peer) == Result.QUARANTINE);
                check(peer.openInventory(tray) == null && observer.openInventory(tray) == null);
                check(java.util.Objects.equals(splitGlass ? glass : null, peer.getInventory().getItem(7)));
                var expected = interfere ? competing(trayGlass) : trayGlass ? glass : null;
                check(java.util.Objects.equals(expected, tray.getItem(slot)));
                check(handoff.inspect(peer) == Result.QUARANTINE);
                getLogger().info("STOCK quarantine held=" + splitGlass + " tray=" + trayGlass);
                getLogger().info("QUARANTINE PASS");
                Bukkit.shutdown();
                return;
            }
            handoff.recover(peer, held -> {
                var current = ((Dispenser) block.getState()).getInventory();
                check(!interfere);
                check(java.util.Objects.equals(held ? glass : null, peer.getInventory().getItem(7)));
                check(java.util.Objects.equals(held ? null : glass, current.getItem(slot)));
                surrounding(current, false);
                check(observer.isOnline() && observer.getInventory().isEmpty() && observer.getItemOnCursor().isEmpty());
                if (!verifying) {
                    check(peer.openInventory(peer.getEnderChest()) == null && observer.openInventory(current) == null);
                    if (Boolean.getBoolean("sw.stopAfterWrite")) {
                        // The correction is visible in memory. Leave the old chunk image on disk.
                        getLogger().info("CRASH-LAB reconcile before world save");
                        return;
                    }
                    w.save();
                    Bukkit.getScheduler().runTaskLater(this, () -> getLogger().info("CRASH-LAB reconcile"), 10);
                    return;
                }
                // The peer may use unrelated storage again only after this boot
                // confirmed the aligned pair against the existing decision.
                lethal(peer, false);
                check(peer.openInventory(peer.getEnderChest()) != null);
                peer.closeInventory();
                surrounding(current, false);
                getLogger().info(Boolean.getBoolean("sw.cancelClick") ? "VETO PASS" : "RECOVER PASS");
                Bukkit.shutdown();
            }, () -> {
                if (!interfere) return;
                check(!verifying && java.util.Objects.equals(splitGlass ? glass : null, tray.getItem(slot)));
                tray.setItem(slot, competing(splitGlass));
            }, () -> {
                check(interfere && !verifying && competing(splitGlass).equals(tray.getItem(slot)));
                check(java.util.Objects.equals(splitGlass ? glass : null, peer.getInventory().getItem(7)));
                check(handoff.inspect(peer) == Result.QUARANTINE && observer.openInventory(tray) == null);
                surrounding(tray, false);
                getLogger().info("CONFLICT PASS " + (splitGlass ? "metadata" : "occupied"));
                w.save();
                Bukkit.getScheduler().runTaskLater(this, () -> getLogger().info("CRASH-LAB reconcile"), 10);
            });
            return;
        }
        tray.setItem(slot, glass);
        Bukkit.getScheduler().runTaskLater(this, () -> handoff.begin(peer, glass, () -> {
            check(observer.isOnline() && observer.openInventory(tray) == null && observer.getInventory().isEmpty());
            handoff.checkpoint(() -> {
                check(observer.isOnline() && observer.openInventory(tray) == null);
                check(peer.openInventory(peer.getEnderChest()) == null);
                lethal(peer, true);
            });
        }),20);
    }
}
