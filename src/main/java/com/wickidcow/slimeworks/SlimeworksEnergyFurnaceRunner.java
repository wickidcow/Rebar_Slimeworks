package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Evidence;
import com.wickidcow.slimeworks.SlimeworksEnergyFurnaceQueue.Layout;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static com.wickidcow.slimeworks.PoweredMachineLifecycleGuard.installed;
import static com.wickidcow.slimeworks.PoweredMachineLifecycleGuard.loadedWorld;

/**
 * Internal, explicitly enrolled pairs only. Protection lasts for the installation,
 * including while idle or quarantined. No discovery, chunk tickets or catch-up.
 */
final class SlimeworksEnergyFurnaceRunner implements Listener {
    private static SlimeworksEnergyFurnaceRunner enrolled;
    private final JavaPlugin plugin;
    private final Map<Layout, PoweredMachineLifecycleGuard> protections = new LinkedHashMap<>();
    private final SlimeworksEnergyFurnaceQueue queue;
    private final SlimeworksEnergyLifecycle lifecycle;
    private BukkitTask timer;

    private SlimeworksEnergyFurnaceRunner(JavaPlugin plugin) {
        this.plugin = plugin;
        queue = new SlimeworksEnergyFurnaceQueue(task -> Bukkit.getScheduler().runTaskAsynchronously(plugin, task));
        lifecycle = new SlimeworksEnergyLifecycle(queue.observations);
    }

    private static boolean accepts(JavaPlugin plugin) {
        return Bukkit.isPrimaryThread() && plugin != null && plugin.isEnabled()
                && (enrolled == null || enrolled.plugin == plugin);
    }

    /** Register known addresses before their chunk can tick. Never load it to inspect IDs. */
    static PoweredMachineLifecycleGuard beforeLoad(JavaPlugin plugin, Position generator, Position furnace) {
        if (!accepts(plugin)) return null;
        var pair = new Layout(generator, furnace);
        if (!pair.valid()) return null;
        var guard = PoweredMachineLifecycleGuard.beforeLoad(List.of(generator, furnace));
        return guard == null ? null : attach(plugin, pair, guard, queue -> queue.reserve(pair));
    }

    /** Fresh physical authentication is mandatory even for an already guarded pair. */
    static PoweredMachineLifecycleGuard enroll(JavaPlugin plugin, Credit credit) {
        if (!accepts(plugin) || credit == null) return null;
        var plan = credit.debit().plan();
        var nodes = plan.before().nodes();
        if (nodes.size() != 2) return null;
        var source = nodes.get(plan.input().generator());
        var load = nodes.values().stream().filter(n -> n.kind() == Kind.CONSUMER).findFirst().orElse(null);
        if (source == null || !PoweredFurnaceBatch.pair(credit, source, load)
                || !installed(source) || !installed(load)) return null;
        var pair = new Layout(Position.of(source), Position.of(load));
        if (enrolled != null && enrolled.protections.containsKey(pair)) return null;
        return attach(plugin, pair, new PoweredMachineLifecycleGuard(source, load), queue -> queue.enroll(credit));
    }

    // Leave the original guard in place on every outcome. The live reader
    // authenticates both installations, stock, permissions and the boundary.
    static PoweredMachineLifecycleGuard resume(JavaPlugin plugin, Credit credit,
            SlimeworksEnergyPins.FurnaceHold hold, Supplier<String> chunkPin, SlimeworksEnergyTileReader reader,
            LongSupplier revision, Supplier<SlimeworksEnergyFuel.Debit> persisted) {
        if (!accepts(plugin) || enrolled == null || credit == null || hold == null || reader == null) return null;
        var plan = credit.debit().plan();
        var nodes = plan.before().nodes();
        if (nodes.size() != 2) return null;
        var source = nodes.get(plan.input().generator());
        var load = nodes.values().stream().filter(n -> n.kind() == Kind.CONSUMER).findFirst().orElse(null);
        if (source == null || load == null) return null;
        var pair = new Layout(Position.of(source), Position.of(load));
        var owner = enrolled;
        var guard = owner.protections.get(pair);
        if (guard == null) return null;
        try {
            if (hold.output != null) {
                var batch = reader.batchOwner(credit, revision, persisted);
                return owner.queue.resumeOutput(credit, hold, chunkPin, batch) ? guard : null;
            }
            var physical = hold.recipe == null ? reader.savedCoal(credit.debit(), revision, persisted)
                    : reader.furnace(credit, load.installation(), hold.recipe, revision, persisted);
            return owner.queue.resume(credit, hold, chunkPin, physical) ? guard : null;
        } catch (IOException | RuntimeException unavailable) {
            return null;
        }
    }

    private static PoweredMachineLifecycleGuard attach(JavaPlugin plugin, Layout pair,
            PoweredMachineLifecycleGuard guard, Predicate<SlimeworksEnergyFurnaceQueue> admission) {
        boolean first = enrolled == null;
        var owner = first ? new SlimeworksEnergyFurnaceRunner(plugin) : enrolled;
        var events = Bukkit.getPluginManager();
        try {
            if (first) {
                events.registerEvents(owner.lifecycle, plugin);
                events.registerEvents(owner, plugin);
            }
            events.registerEvents(guard, plugin);
            if (!admission.test(owner.queue)) {
                HandlerList.unregisterAll(guard);
                if (first) owner.close();
                return null;
            }
            owner.protections.put(pair, guard);
            enrolled = owner;
            return guard;
        } catch (RuntimeException unavailable) {
            HandlerList.unregisterAll(guard);
            if (first) owner.close();
            throw unavailable;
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
        for (var guard : protections.values()) HandlerList.unregisterAll(guard);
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
            Predicate<SlimeworksEnergyFurnaceQueue> admission) {
        if (!accepts(plugin) || enrolled == null || !enrolled.queue.canSubmit(credit)) return false;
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
