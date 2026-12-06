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
    private final int budget, colorInterval, maxTracked;
    private final boolean enabled;
    private final LinkedHashMap<Block, RebarBlock> queue = new LinkedHashMap<>();
    private BukkitTask task;
    private boolean capacityWarning, closed;

    public RainbowAnimation(JavaPlugin plugin, int budget, int colorInterval, int maxTracked, boolean enabled) {
        this.plugin = plugin;
        this.maxTracked = Math.clamp(maxTracked, 1, 16384);
        this.budget = Math.clamp(budget, 1, 256);
        this.colorInterval = Math.clamp(colorInterval, 5, 1200);
        this.enabled = enabled;
    }
    @EventHandler public void onPlace(RebarBlockPlaceEvent event) { track(event.getRebarBlock()); }
    @EventHandler public void onLoad(RebarBlockLoadEvent event) { track(event.getRebarBlock()); }
    @EventHandler public void onUnload(RebarBlockUnloadEvent event) { untrack(event.getRebarBlock()); }
    @EventHandler public void onBreak(RebarBlockBreakEvent event) { untrack(event.getRebarBlock()); }

    public void track(RebarBlock block) {
        if (!enabled || closed || !supports(block)) return;
        Block position = block.getBlock();
        // No overflow backlog: native identity and break drops remain independent of animation.
        if (!queue.containsKey(position) && queue.size() >= maxTracked) {
            if (!capacityWarning) {
                capacityWarning = true;
                plugin.getLogger().warning("Rainbow animation capacity reached (" + maxTracked
                        + "); additional blocks remain static until a future load/place with room.");
            }
            return;
        }
        queue.put(position, block);
        if (task == null)
            task = Bukkit.getScheduler().runTaskTimer(plugin,
                    () -> step(Math.floorDiv(Bukkit.getCurrentTick(), colorInterval)), 5L, 5L);
    }

    public void untrack(RebarBlock block) {
        if (!supports(block)) return;
        // A delayed unload/break for an older instance must not remove a
        // newly loaded replacement at the same physical position.
        if (queue.get(block.getBlock()) == block) queue.remove(block.getBlock());
        stopIfEmpty();
    }

    public int step(int phase) {
        int count = Math.min(budget, queue.size()), processed = 0;
        for (int i = 0; i < count; i++) {
            var entry = queue.firstEntry();
            if (entry == null) break;
            processed++;
            Block block = entry.getKey();
            RebarBlock rainbow = entry.getValue();
            // Rotate the existing entry before touching Bukkit. Keep its capacity slot reserved
            // and never reinsert an entry removed/replaced by a synchronous lifecycle callback.
            queue.putLast(block, rainbow);
            try {
                if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) ||
                        BlockStorage.get(block) != rainbow || !advance(rainbow, phase))
                    queue.remove(block, rainbow);
            } catch (RuntimeException failure) {
                queue.remove(block, rainbow);
                plugin.getLogger().warning("Rainbow update disabled at " + block.getLocation() + ": " + failure.getMessage());
            }
        }
        stopIfEmpty();
        return processed;
    }

    private static boolean supports(RebarBlock block) {
        return block instanceof RainbowBlock || block instanceof RainbowShapeBlock;
    }

    private static boolean advance(RebarBlock block, int phase) {
        if (block instanceof RainbowBlock rainbow) return rainbow.updateColor(phase);
        return block instanceof RainbowShapeBlock shape && shape.advanceColor(phase);
    }

    public int trackedCount() { return queue.size(); }
    public boolean running() { return task != null && !task.isCancelled(); }

    private void stopIfEmpty() {
        if (queue.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }
    @Override public void close() { closed = true; queue.clear(); stopIfEmpty(); }
}
