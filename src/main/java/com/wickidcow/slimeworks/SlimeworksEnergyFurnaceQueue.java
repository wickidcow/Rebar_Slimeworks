package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.PoweredFurnaceBatch.Action;
import com.wickidcow.slimeworks.PoweredFurnaceBatch.Result;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Evidence;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Footprint;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Owner-thread dispatcher for independent closed pairs. No ticking or polling on a storage worker. */
final class SlimeworksEnergyFurnaceQueue implements AutoCloseable {
    static final int LIMIT = 4;
    static final int PERIOD = 5;
    private final Thread owner = Thread.currentThread();
    private final Executor worker;
    private final Map<Credit, Footprint> enrolled = new LinkedHashMap<>();
    private final ArrayDeque<Job> waiting = new ArrayDeque<>();
    private final ArrayDeque<Job> ready = new ArrayDeque<>();
    final SlimeworksEnergyIndex observations = new SlimeworksEnergyIndex();
    private Job reading;
    private long last = -PERIOD;
    private boolean closed;

    SlimeworksEnergyFurnaceQueue(Executor worker) {
        this.worker = worker;
    }

    // Keep addresses reserved through idle and quarantine. Two pairs may share an
    // empty face, but neither can put a carrier on the other's observed boundary.
    boolean enroll(Credit credit) {
        if (Thread.currentThread() != owner || closed || enrolled.size() == LIMIT || credit == null) return false;
        var plan = credit.debit().plan();
        var state = plan.before();
        var source = state.nodes().get(plan.input().generator());
        if (state.nodes().size() != 2) return false;
        var load = state.nodes().values().stream().filter(n -> n != source).findFirst().orElseThrow();
        if (load.kind() != SlimeworksEnergyNetwork.Kind.CONSUMER
                || !PoweredFurnaceBatch.pair(credit, source, load)) return false;
        for (var entry : enrolled.entrySet()) {
            var other = entry.getValue();
            if (entry.getKey().debit().plan().operation().equals(plan.operation())
                    || other.before().componentEpoch().equals(state.componentEpoch())) return false;
            for (var node : state.nodes().values()) {
                if (other.before().nodes().containsKey(node.installation())
                        || other.contains(Position.of(node))) return false;
            }
        }
        enrolled.put(credit, new Footprint(state));
        return true;
    }

    boolean start(SlimeworksEnergyPins pins, Path checkpoints, List<Evidence> receipts, Credit credit,
                  PoweredFurnaceBatch.Owner live, Consumer<Result> done) {
        if (Thread.currentThread() != owner || closed || pins.owner() != owner || live == null || done == null
                || !enrolled.containsKey(credit) || receipts.size() > SlimeworksEnergyIndex.MAX_RESERVATIONS)
            return false;
        var immutable = List.copyOf(receipts);
        if (!immutable.contains(credit)) return false;
        // observe() revokes a conflicting watch. Reject duplicate starts before touching it.
        if (reading != null && reading.credit.equals(credit)) return false;
        for (var job : waiting) if (job.credit.equals(credit)) return false;
        for (var job : ready) if (job.credit.equals(credit)) return false;
        var watch = observations.observe(credit.debit().plan().before()).orElse(null);
        if (watch == null) return false;
        waiting.addLast(new Job(credit, watch, live, done, pins, checkpoints, immutable));
        return true;
    }

    boolean idle() {
        return reading == null && waiting.isEmpty() && ready.isEmpty();
    }

    /** One in-flight roster read, one new submission and at most one owner step per period. */
    void pulse(long tick) {
        if (Thread.currentThread() != owner || closed || tick < 0 || tick - last < PERIOD) return;
        last = tick;
        if (reading != null && reading.future.isDone()) {
            if (!reading.future.isCompletedExceptionally()) reading.index = reading.future.getNow(null);
            ready.addLast(reading);
            reading = null;
        }
        if (reading == null && !waiting.isEmpty()) {
            var next = waiting.removeFirst();
            if (next.watch.revoked()) {
                ready.addLast(next);
            } else {
                try {
                    next.future = CompletableFuture.supplyAsync(next::review, worker);
                    reading = next;
                } catch (RuntimeException rejected) {
                    ready.addLast(next);
                }
            }
        }
        // Keep the current job visible during callbacks so it cannot be re-entered.
        var job = ready.peekFirst();
        if (job == null) return;
        Result result = Result.BLOCKED;
        if (job.index != null && !job.watch.revoked()) {
            result = job.index.cycleFurnace(tick, job.credit, (batch, current) ->
                    job.live.advance(batch, () -> current.getAsBoolean() && !job.watch.revoked()))
                    .orElse(Result.BLOCKED);
        }
        if (closed) return;
        ready.removeFirst();
        if (job.watch.revoked()) result = Result.BLOCKED;
        if (result.action() != Action.IDLE && result.action() != Action.BLOCKED) {
            if (--job.left > 0) {
                ready.addLast(job);
                return;
            }
            result = Result.BLOCKED;
        }
        if (job.index != null) job.index.close();
        observations.discard(job.watch);
        job.done.accept(result);
    }

    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Wrong furnace owner");
        closed = true;
        observations.close();
        for (var job : ready) if (job.index != null) job.index.close();
        ready.clear();
        waiting.clear();
        // A late read returns only an inert snapshot. No async callback can publish it.
        reading = null;
        enrolled.clear();
    }

    private static final class Job {
        final Credit credit;
        final SlimeworksEnergyIndex.Watch watch;
        final PoweredFurnaceBatch.Owner live;
        final Consumer<Result> done;
        final SlimeworksEnergyPins pins;
        final Path checkpoints;
        final List<Evidence> receipts;
        CompletableFuture<SlimeworksEnergyIndex> future;
        SlimeworksEnergyIndex index;
        int left = 96; // 64 exchanges, 31 further burns and a terminal observation

        Job(Credit credit, SlimeworksEnergyIndex.Watch watch, PoweredFurnaceBatch.Owner live,
            Consumer<Result> done, SlimeworksEnergyPins pins, Path checkpoints, List<Evidence> receipts) {
            this.credit = credit;
            this.watch = watch;
            this.live = live;
            this.done = done;
            this.pins = pins;
            this.checkpoints = checkpoints;
            this.receipts = receipts;
        }

        SlimeworksEnergyIndex review() {
            try {
                return pins.recoverReviewedFuel(pins.current(), checkpoints, receipts);
            } catch (IOException unavailable) {
                return null;
            }
        }
    }
}
