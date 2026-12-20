package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Evidence;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Internal, explicitly enrolled owner only. No automatic discovery or chunk tickets.
 * One shared runner may be active. No backlog, catch-up or polling of idle machines.
 */
final class SlimeworksEnergyFurnaceRunner {
    private static boolean active;

    private SlimeworksEnergyFurnaceRunner() {}

    static boolean start(JavaPlugin plugin, SlimeworksEnergyPins pins, Path checkpoints,
            List<Evidence> receipts, Credit credit, PoweredFurnaceBatch.Owner live,
            Consumer<PoweredFurnaceBatch.Result> done) {
        if (!Bukkit.isPrimaryThread() || !plugin.isEnabled() || active || pins.owner() != Thread.currentThread()
                || live == null || done == null || credit == null) return false;
        var immutable = List.copyOf(receipts);
        if (!immutable.contains(credit)) return false;
        active = true;
        try {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                SlimeworksEnergyIndex recovered;
                try {
                    recovered = pins.recoverReviewedFuel(pins.current(), checkpoints, immutable);
                } catch (IOException | RuntimeException failure) {
                    Bukkit.getScheduler().runTask(plugin, () -> finish(done, PoweredFurnaceBatch.Result.BLOCKED));
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> run(plugin, recovered, credit, live, done));
            });
            return true;
        } catch (RuntimeException unavailable) {
            active = false;
            return false;
        }
    }

    private static void run(JavaPlugin plugin, SlimeworksEnergyIndex index, Credit credit,
            PoweredFurnaceBatch.Owner live, Consumer<PoweredFurnaceBatch.Result> done) {
        var listener = new SlimeworksEnergyLifecycle(index);
        try {
            Bukkit.getPluginManager().registerEvents(listener, plugin);
            new BukkitRunnable() {
                // At most 64 outputs, 31 further burns and a terminal observation.
                private int left = 96;

                @Override public void run() {
                    var result = index.cycleFurnace(Bukkit.getCurrentTick(), credit, live)
                            .orElse(PoweredFurnaceBatch.Result.BLOCKED);
                    if (result.action() != PoweredFurnaceBatch.Action.IDLE
                            && result.action() != PoweredFurnaceBatch.Action.BLOCKED && --left > 0) return;
                    cancel();
                    HandlerList.unregisterAll(listener);
                    index.close();
                    finish(done, left == 0 ? PoweredFurnaceBatch.Result.BLOCKED : result);
                }
            }.runTaskTimer(plugin, 1, 5);
        } catch (RuntimeException failure) {
            HandlerList.unregisterAll(listener);
            index.close();
            finish(done, PoweredFurnaceBatch.Result.BLOCKED);
        }
    }

    private static void finish(Consumer<PoweredFurnaceBatch.Result> done, PoweredFurnaceBatch.Result result) {
        active = false;
        done.accept(result);
    }
}
