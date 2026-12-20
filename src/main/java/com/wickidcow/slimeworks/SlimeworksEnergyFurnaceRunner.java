package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Evidence;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Internal, explicitly enrolled pairs only. Protection lasts for the installation,
 * including while idle or quarantined. No discovery, chunk tickets or catch-up.
 */
final class SlimeworksEnergyFurnaceRunner implements Listener {
    private static SlimeworksEnergyFurnaceRunner enrolled;
    private final JavaPlugin plugin;
    private final List<PoweredMachineLifecycleGuard> protections = new ArrayList<>();
    private final SlimeworksEnergyFurnaceQueue queue;
    private final SlimeworksEnergyLifecycle lifecycle;
    private BukkitTask timer;

    private SlimeworksEnergyFurnaceRunner(JavaPlugin plugin) {
        this.plugin = plugin;
        queue = new SlimeworksEnergyFurnaceQueue(task -> Bukkit.getScheduler().runTaskAsynchronously(plugin, task));
        lifecycle = new SlimeworksEnergyLifecycle(queue.observations);
    }

    /** Server-side expectation, supplied before dispatching even the first storage job.
     * Only a fresh physical match may protect addresses. No payment authority is issued. */
    static PoweredMachineLifecycleGuard enroll(JavaPlugin plugin, Credit credit) {
        if (!Bukkit.isPrimaryThread() || !plugin.isEnabled() || credit == null || (enrolled != null && enrolled.plugin != plugin))
            return null;
        var plan = credit.debit().plan();
        var nodes = plan.before().nodes();
        if (nodes.size() != 2) return null;
        var source = nodes.get(plan.input().generator());
        var load = nodes.values().stream().filter(n -> n.kind() == Kind.CONSUMER).findFirst().orElse(null);
        if (!PoweredFurnaceBatch.pair(credit, source, load) || !installed(source) || !installed(load)) return null;
        boolean first = enrolled == null;
        var owner = first ? new SlimeworksEnergyFurnaceRunner(plugin) : enrolled;
        var guard = new PoweredMachineLifecycleGuard(source, load);
        var events = Bukkit.getPluginManager();
        try {
            if (first) {
                events.registerEvents(owner.lifecycle, plugin);
                events.registerEvents(owner, plugin);
            }
            events.registerEvents(guard, plugin);
            if (!owner.queue.enroll(credit)) {
                HandlerList.unregisterAll(guard);
                if (first) owner.close();
                return null;
            }
            owner.protections.add(guard);
            enrolled = owner;
            return guard;
        } catch (RuntimeException unavailable) {
            HandlerList.unregisterAll(guard);
            if (first) owner.close();
            throw unavailable;
        }
    }

    private static World loadedWorld(Node node) {
        var world = Bukkit.getWorld(node.world());
        int x = node.x() >> 4, z = node.z() >> 4;
        if (world == null || node.y() < world.getMinHeight() || node.y() >= world.getMaxHeight()
                || !world.isChunkLoaded(x, z) || !Bukkit.isOwnedByCurrentRegion(world, x, z)) return null;
        return world;
    }

    private static boolean installed(Node node) {
        var world = loadedWorld(node);
        if (world == null) return false;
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
        stopTimer();
        queue.close();
        HandlerList.unregisterAll(lifecycle);
        for (var guard : protections) HandlerList.unregisterAll(guard);
        protections.clear();
        HandlerList.unregisterAll(this);
        if (enrolled == this) enrolled = null;
    }

    static boolean start(JavaPlugin plugin, SlimeworksEnergyPins pins, Path checkpoints,
            List<Evidence> receipts, Credit credit, PoweredFurnaceBatch.Owner live,
            Consumer<PoweredFurnaceBatch.Result> done) {
        return submit(plugin, credit, queue -> queue.start(pins, checkpoints, receipts, credit, live, done));
    }

    static boolean recover(JavaPlugin plugin, SlimeworksEnergyPins pins, Path checkpoints,
            List<Evidence> receipts, Credit credit, Path proofs, Supplier<ElectricFurnace.SavedOrder> capture,
            Consumer<SlimeworksEnergyRoster> restored) {
        return submit(plugin, credit, queue -> queue.recover(pins, checkpoints, receipts, credit, proofs, capture, restored));
    }

    private static boolean submit(JavaPlugin plugin, Credit credit,
            java.util.function.Predicate<SlimeworksEnergyFurnaceQueue> admission) {
        if (!Bukkit.isPrimaryThread() || !plugin.isEnabled() || credit == null
                || enrolled == null || enrolled.plugin != plugin)
            return false;
        // Enrollment requires both carriers in one chunk and survives unload. Refuse
        // offline retries before allocating a timer, watch or storage slot. The
        // live owner must still recheck both installations at the physical step.
        var plan = credit.debit().plan();
        var generator = plan.before().nodes().get(plan.input().generator());
        if (generator == null || loadedWorld(generator) == null) return false;
        var owner = enrolled;
        if (owner.timer == null) {
            try {
                owner.timer = Bukkit.getScheduler().runTaskTimer(plugin, owner::pulse, 1,
                        SlimeworksEnergyFurnaceQueue.PERIOD);
            } catch (RuntimeException unavailable) {
                return false;
            }
        }
        try {
            return admission.test(owner.queue);
        } finally {
            if (owner.queue.idle()) owner.stopTimer();
        }
    }

    private void pulse() {
        try {
            queue.pulse(Integer.toUnsignedLong(Bukkit.getCurrentTick()));
        } finally {
            if (queue.idle()) stopTimer();
        }
    }

    private void stopTimer() {
        if (timer != null) timer.cancel();
        timer = null;
    }
}
