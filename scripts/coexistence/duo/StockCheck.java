package check;

import com.wickidcow.slimeworks.CoexistenceTransfer.Result;
import org.bukkit.*;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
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
            else handoff.restore(this::test);
        }, 20);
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
        var glass = ItemStack.of(Material.GLASS,8);
        if (!start) {
            getLogger().info("Before review player=" + peer.getInventory().getItem(7) + " tray=" + tray.getItem(1));
            check(observer.openInventory(tray) == null);
            // No transfer into another inventory while player and container may disagree.
            check(peer.openInventory(peer.getEnderChest()) == null);
            boolean verifying = "verify".equals(System.getProperty("sw.fixture"));
            boolean deposit = Boolean.getBoolean("sw.deposit");
            if (Boolean.getBoolean("sw.interrupt") || (verifying && Boolean.getBoolean("sw.stopAfterClaim"))) {
                var save = System.getProperty("sw.save");
                boolean playerGlass = deposit == save.equals("world");
                boolean trayGlass = deposit != save.equals("player");
                check(handoff.inspect(peer) == Result.QUARANTINE);
                check(peer.openInventory(tray) == null && observer.openInventory(tray) == null);
                check(java.util.Objects.equals(playerGlass ? glass : null, peer.getInventory().getItem(7)));
                check(java.util.Objects.equals(trayGlass ? glass : null, tray.getItem(1)));
                check(handoff.inspect(peer) == Result.QUARANTINE);
                getLogger().info("QUARANTINE PASS");
                Bukkit.shutdown();
                return;
            }
            handoff.requireCut(peer, verifying);
            handoff.recover(peer, held -> {
                check(held == (!"world".equals(System.getProperty("sw.save")) != deposit));
                var current = ((Dispenser) block.getState()).getInventory();
                check(held ? glass.equals(peer.getInventory().getItem(7)) && current.isEmpty()
                        : peer.getInventory().isEmpty() && glass.equals(current.getItem(1)));
                check(observer.isOnline() && observer.getInventory().isEmpty() && observer.getItemOnCursor().isEmpty());
                if (!verifying) {
                    w.save();
                    Bukkit.getScheduler().runTaskLater(this, () -> getLogger().info("CRASH-LAB reconcile"), 10);
                    return;
                }
                getLogger().info("RECOVER PASS");
                Bukkit.shutdown();
            });
            return;
        }
        tray.setItem(1, glass);
        Bukkit.getScheduler().runTaskLater(this, () -> handoff.begin(peer, glass, () -> {
            check(observer.isOnline() && observer.openInventory(tray) == null && observer.getInventory().isEmpty());
            switch (System.getProperty("sw.save")) {
                case "player" -> peer.saveData();
                case "world" -> w.save();
                case "both" -> { peer.saveData(); w.save(); }
                default -> throw new AssertionError("unknown cut");
            }
            Bukkit.getScheduler().runTaskLater(this, () -> getLogger().info("CRASH-LAB withdraw"), 10);
        }),20);
    }
}
