package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Evidence;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Internal, explicitly enrolled owner only. Protection lasts for the installation,
 * including while idle or quarantined. No discovery, chunk tickets or catch-up.
 */
final class SlimeworksEnergyFurnaceRunner implements Listener {
    private static SlimeworksEnergyFurnaceRunner enrolled;
    private final JavaPlugin plugin;
    private final Credit credit;
    private final PoweredMachineLifecycleGuard protection;
    private final SlimeworksEnergyIndex observations = new SlimeworksEnergyIndex();
    private final SlimeworksEnergyLifecycle lifecycle = new SlimeworksEnergyLifecycle(observations);
    private SlimeworksEnergyIndex.Watch active;

    private SlimeworksEnergyFurnaceRunner(JavaPlugin plugin, Credit credit, Node source, Node load) {
        this.plugin = plugin;
        this.credit = credit;
        protection = new PoweredMachineLifecycleGuard(source, load);
    }

    /** Server-side expectation, supplied before dispatching even the first storage job.
     * Only a fresh physical match may protect addresses. No payment authority is issued. */
    static PoweredMachineLifecycleGuard enroll(JavaPlugin plugin, Credit credit) {
        if (!Bukkit.isPrimaryThread() || !plugin.isEnabled() || credit == null || enrolled != null)
            return null;
        var plan = credit.debit().plan();
        var nodes = plan.before().nodes();
        if (nodes.size() != 2) return null;
        var source = nodes.get(plan.input().generator());
        var load = nodes.values().stream().filter(n -> n.kind() == Kind.CONSUMER).findFirst().orElse(null);
        if (!PoweredFurnaceBatch.pair(credit, source, load) || !installed(source) || !installed(load)) return null;
        var owner = new SlimeworksEnergyFurnaceRunner(plugin, credit, source, load);
        var events = Bukkit.getPluginManager();
        try {
            events.registerEvents(owner.protection, plugin);
            events.registerEvents(owner.lifecycle, plugin);
            events.registerEvents(owner, plugin);
            enrolled = owner;
            return owner.protection;
        } catch (RuntimeException unavailable) {
            owner.close();
            throw unavailable;
        }
    }

    private static boolean installed(Node node) {
        var world = Bukkit.getWorld(node.world());
        int x = node.x() >> 4, z = node.z() >> 4;
        if (world == null || node.y() < world.getMinHeight() || node.y() >= world.getMaxHeight()
                || !world.isChunkLoaded(x, z) || !Bukkit.isOwnedByCurrentRegion(world, x, z)) return false;
        try {
            return node.installation().equals(PoweredTileOwnershipStore.readInstallation(
                    world.getBlockAt(node.x(), node.y(), node.z())));
        } catch (IllegalStateException unavailable) {
            return false;
        }
    }

    @EventHandler
    public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == plugin) close();
    }

    private void close() {
        observations.close();
        HandlerList.unregisterAll(lifecycle);
        HandlerList.unregisterAll(protection);
        HandlerList.unregisterAll(this);
        if (enrolled == this) enrolled = null;
    }

    static boolean start(JavaPlugin plugin, SlimeworksEnergyPins pins, Path checkpoints,
            List<Evidence> receipts, Credit credit, PoweredFurnaceBatch.Owner live,
            Consumer<PoweredFurnaceBatch.Result> done) {
        if (!Bukkit.isPrimaryThread() || !plugin.isEnabled() || pins.owner() != Thread.currentThread()
                || live == null || done == null || credit == null) return false;
        var owner = enrolled;
        if (owner == null || owner.plugin != plugin || owner.active != null || !owner.credit.equals(credit)
                || receipts.size() > SlimeworksEnergyIndex.MAX_RESERVATIONS) return false;
        var immutable = List.copyOf(receipts);
        if (!immutable.contains(credit)) return false;
        // Watch the pair and every neighboring face before the worker handoff.
        var watch = owner.observations.observe(credit.debit().plan().before()).orElseThrow();
        owner.active = watch;
        try {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                SlimeworksEnergyIndex recovered;
                try {
                    recovered = pins.recoverReviewedFuel(pins.current(), checkpoints, immutable);
                } catch (IOException | RuntimeException failure) {
                    Bukkit.getScheduler().runTask(plugin, () -> owner.finish(done, PoweredFurnaceBatch.Result.BLOCKED));
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> owner.run(recovered, watch, live, done));
            });
            return true;
        } catch (RuntimeException unavailable) {
            owner.observations.discard(watch);
            owner.active = null;
            return false;
        }
    }

    private void run(SlimeworksEnergyIndex index, SlimeworksEnergyIndex.Watch watch,
            PoweredFurnaceBatch.Owner live, Consumer<PoweredFurnaceBatch.Result> done) {
        PoweredFurnaceBatch.Owner guarded = (batch, current) -> live.advance(batch,
                () -> current.getAsBoolean() && active == watch && !watch.revoked());
        try {
            new BukkitRunnable() {
                // At most 64 outputs, 31 further burns and a terminal observation.
                private int left = 96;

                @Override public void run() {
                    var result = watch.revoked() ? PoweredFurnaceBatch.Result.BLOCKED
                            : index.cycleFurnace(Bukkit.getCurrentTick(), credit, guarded)
                                    .orElse(PoweredFurnaceBatch.Result.BLOCKED);
                    if (!watch.revoked() && result.action() != PoweredFurnaceBatch.Action.IDLE
                            && result.action() != PoweredFurnaceBatch.Action.BLOCKED && --left > 0) return;
                    cancel();
                    index.close();
                    finish(done, watch.revoked() || left == 0 ? PoweredFurnaceBatch.Result.BLOCKED : result);
                }
            }.runTaskTimer(plugin, 1, 5);
        } catch (RuntimeException failure) {
            index.close();
            finish(done, PoweredFurnaceBatch.Result.BLOCKED);
        }
    }

    private void finish(Consumer<PoweredFurnaceBatch.Result> done, PoweredFurnaceBatch.Result result) {
        observations.discard(active);
        active = null;
        done.accept(result);
    }
}
