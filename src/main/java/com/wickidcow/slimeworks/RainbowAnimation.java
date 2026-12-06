package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.event.RebarBlockPlaceEvent;
import io.github.pylonmc.rebar.event.RebarBlockLoadEvent;
import io.github.pylonmc.rebar.event.RebarBlockUnloadEvent;
import io.github.pylonmc.rebar.event.RebarBlockBreakEvent;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import java.util.LinkedHashMap;

/** Single event-fed bounded task. No world scan, per-block timer or forced chunk loads. */
public final class RainbowAnimation implements Listener, AutoCloseable {
    private final JavaPlugin plugin;
    private final int budget, colorInterval;
    private final boolean enabled;
    private final LinkedHashMap<Block, RainbowBlock> queue = new LinkedHashMap<>();
    private BukkitTask task;

    public RainbowAnimation(JavaPlugin plugin, int budget, int colorInterval, boolean enabled) {
        this.plugin = plugin;
        this.budget = Math.clamp(budget, 1, 256);
        this.colorInterval = Math.clamp(colorInterval, 5, 1200);
        this.enabled = enabled;
    }
    @EventHandler public void onPlace(RebarBlockPlaceEvent event) { track(event.getRebarBlock()); }
    @EventHandler public void onLoad(RebarBlockLoadEvent event) { track(event.getRebarBlock()); }
    @EventHandler public void onUnload(RebarBlockUnloadEvent event) { untrack(event.getRebarBlock()); }
    @EventHandler public void onBreak(RebarBlockBreakEvent event) { untrack(event.getRebarBlock()); }

    public void track(RebarBlock block) {
        if (!enabled || !(block instanceof RainbowBlock rainbow)) return;
        queue.put(rainbow.getBlock(), rainbow);
        if (task == null)
            task = Bukkit.getScheduler().runTaskTimer(plugin,
                    () -> step(Math.floorDiv(Bukkit.getCurrentTick(), colorInterval)), 5L, 5L);
    }

    public void untrack(RebarBlock block) {
        if (!(block instanceof RainbowBlock rainbow)) return;
        queue.remove(rainbow.getBlock(), rainbow);
        stopIfEmpty();
    }

    public int step(int phase) {
        int count = Math.min(budget, queue.size()), processed = 0;
        for (int i = 0; i < count; i++) {
            var entry = queue.pollFirstEntry();
            if (entry == null) break;
            processed++;
            Block block = entry.getKey();
            RainbowBlock rainbow = entry.getValue();
            try {
                if (block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) &&
                        BlockStorage.get(block) == rainbow && rainbow.updateColor(phase))
                    queue.put(block, rainbow);
            } catch (RuntimeException failure) {
                plugin.getLogger().warning("Rainbow update disabled at " + block.getLocation() + ": " + failure.getMessage());
            }
        }
        stopIfEmpty();
        return processed;
    }

    public int trackedCount() { return queue.size(); }
    public boolean running() { return task != null && !task.isCancelled(); }

    private void stopIfEmpty() {
        if (queue.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }
    @Override public void close() { queue.clear(); stopIfEmpty(); }
}
