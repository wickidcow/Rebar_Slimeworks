package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.PoweredFurnaceBatch.Action;
import com.wickidcow.slimeworks.PoweredFurnaceBatch.Result;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Evidence;
import com.wickidcow.slimeworks.SlimeworksEnergyPins.FurnaceHold;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Footprint;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owner-thread dispatcher for independent closed pairs. No ticking or polling on a storage worker. */
final class SlimeworksEnergyFurnaceQueue implements AutoCloseable {
    static final int LIMIT = 4;
    static final int PERIOD = 5;
    private static final int MAX_READS = 2;
    private static final int REVIEW_TICKS = 600;
    private final Thread owner = Thread.currentThread();
    private final Executor worker;
    private record Enrollment(Footprint footprint, SlimeworksEnergyFurnaceClaim claim) {}
    private final Map<Credit, Enrollment> enrolled = new LinkedHashMap<>();
    private final HashSet<Layout> pending = new HashSet<>();
    // A sealed, paid input may request reconciliation only. A worker finishing
    // after its watch was revoked cannot release the pair for physical work.
    private final HashSet<Credit> repairOnly = new HashSet<>();
    // A replacement reader must never retry a lost physical acknowledgement.
    private final HashSet<Credit> quarantined = new HashSet<>();
    private final ArrayDeque<Job> waiting = new ArrayDeque<>();
    private final ArrayDeque<Job> ready = new ArrayDeque<>();
    final SlimeworksEnergyIndex observations = new SlimeworksEnergyIndex();
    private final List<Read> reading = new ArrayList<>(MAX_READS);
    private long last = -PERIOD;
    private boolean closed;
    private boolean capturing;
    private boolean dispatching;

    SlimeworksEnergyFurnaceQueue(Executor worker) {
        this.worker = worker;
    }

    // Ordered owner configuration can only deny access. It does not identify an
    // installation or grant a storage watch, a fuel credit or a worker slot.
    record Layout(Position generator, Position furnace) {
        boolean valid() {
            return generator != null && furnace != null
                    && (generator.x() >> 4) == (furnace.x() >> 4)
                    && (generator.z() >> 4) == (furnace.z() >> 4)
                    && !SlimeworksEnergyTopology.stationaryFootprint(List.of(generator, furnace)).isEmpty();
        }

        boolean touches(Position site) {
            return generator.equals(site) || furnace.equals(site)
                    || generator.neighbors().contains(site) || furnace.neighbors().contains(site);
        }
    }

    // Share the installed-pair budget, including while a read fails or stalls.
    // Two pairs may share an empty face but cannot occupy each other's boundary.
    private boolean available(Layout pair) {
        if (pending.size() + enrolled.size() >= LIMIT) return false;
        for (var other : pending) {
            if (other.touches(pair.generator) || other.touches(pair.furnace)) return false;
        }
        for (var other : enrolled.values()) {
            if (other.footprint.contains(pair.generator) || other.footprint.contains(pair.furnace)) return false;
        }
        return true;
    }

    boolean reserve(Layout pair) {
        return Thread.currentThread() == owner && !closed && !capturing && pair != null && pair.valid()
                && available(pair) && pending.add(pair);
    }

    boolean enroll(Credit credit) {
        return admit(credit, null, null);
    }

    boolean resume(Credit credit, FurnaceHold hold, Supplier<String> chunkPin,
                   SlimeworksEnergyFuel.SavedOwner physical) {
        return hold != null && admit(credit, hold, () -> hold.matches(credit, chunkPin, physical));
    }

    boolean resumeOutput(Credit credit, FurnaceHold hold, Supplier<String> chunkPin, PoweredFurnaceBatch.Owner physical) {
        return hold != null && admit(credit, hold, () -> hold.matchesOutput(credit, chunkPin, physical));
    }

    private boolean admit(Credit credit, FurnaceHold hold, BooleanSupplier review) {
        if (Thread.currentThread() != owner || closed || capturing || credit == null) return false;
        var plan = credit.debit().plan();
        var state = plan.before();
        var source = state.nodes().get(plan.input().generator());
        if (source == null || state.nodes().size() != 2) return false;
        var load = state.nodes().values().stream().filter(n -> n != source).findFirst().orElseThrow();
        if (load.kind() != SlimeworksEnergyNetwork.Kind.CONSUMER
                || !PoweredFurnaceBatch.pair(credit, source, load)) return false;
        var pair = new Layout(Position.of(source), Position.of(load));
        // Fresh installation cannot bypass startup review, even with identical addresses.
        if (hold == null ? !available(pair) : !pending.contains(pair)) return false;
        for (var entry : enrolled.entrySet()) {
            var other = entry.getValue().footprint;
            if (entry.getKey().debit().plan().operation().equals(plan.operation())
                    || other.before().componentEpoch().equals(state.componentEpoch())) return false;
            for (var node : state.nodes().values()) {
                if (other.before().nodes().containsKey(node.installation())) return false;
            }
        }
        if (hold != null) {
            // Do not call the world for unknown or duplicate claims. The owner
            // may shut down while checking access, but cannot reenter admission.
            capturing = true;
            try {
                if (!review.getAsBoolean() || closed) return false;
            } catch (RuntimeException unavailable) {
                return false;
            } finally {
                capturing = false;
            }
        }
        var claim = new SlimeworksEnergyFurnaceClaim(credit, hold);
        if (hold != null && hold.expectedPayment != null && hold.output == null) repairOnly.add(credit);
        enrolled.put(credit, new Enrollment(new Footprint(state), claim));
        pending.remove(pair);
        return true;
    }

    boolean canSubmit(Credit credit) {
        return Thread.currentThread() == owner && !closed && enrolled.containsKey(credit)
                && !quarantined.contains(credit);
    }

    boolean start(SlimeworksEnergyPins pins, Path checkpoints, List<Evidence> receipts, Credit credit,
                  PoweredFurnaceBatch.Owner live, Consumer<Result> done) {
        if (!canSubmit(credit) || repairOnly.contains(credit) || live == null || done == null) return false;
        return enqueue(pins, checkpoints, receipts, credit, live, done, null);
    }

    // Quiescent restart only. Always start a separate reviewed batch for physical work.
    boolean recover(SlimeworksEnergyPins pins, Path checkpoints, List<Evidence> receipts, Credit credit,
                    Path proofs, Supplier<ElectricFurnace.SavedOrder> capture, Consumer<SlimeworksEnergyRoster> restored) {
        if (proofs == null || capture == null || restored == null) return false;
        return enqueue(pins, checkpoints, receipts, credit, null, null, new Restart(proofs, capture, restored));
    }

    // Owner-only input. Drop the supplier immediately after capture.
    private record Restart(Path proofs, Supplier<ElectricFurnace.SavedOrder> capture,
                           Consumer<SlimeworksEnergyRoster> restored) {}

    private boolean enqueue(SlimeworksEnergyPins pins, Path checkpoints, List<Evidence> receipts, Credit credit,
            PoweredFurnaceBatch.Owner live, Consumer<Result> done, Restart restart) {
        if (!canSubmit(credit) || capturing || pins == null || pins.owner() != owner || checkpoints == null
                || receipts == null || receipts.size() > SlimeworksEnergyIndex.MAX_RESERVATIONS) return false;
        var hold = enrolled.get(credit).claim.hold;
        if (hold != null && (!hold.belongsTo(pins, checkpoints) || restart != null && hold.output != null))
            return false;
        var immutable = List.copyOf(receipts);
        if (!immutable.contains(credit)) return false;
        // observe() revokes a conflicting watch. Reject duplicate starts before touching it.
        for (var job : waiting) if (job.credit.equals(credit)) return false;
        for (var job : ready) if (job.credit.equals(credit)) return false;
        var watch = observations.observe(credit.debit().plan().before()).orElse(null);
        if (watch == null) return false;
        Repair repair = null;
        if (restart != null) {
            capturing = true;
            try {
                var order = restart.capture.get();
                if (closed || watch.revoked() || order == null || !credit.equals(order.credit)
                        || hold != null && !hold.accepts(order)) return false;
                repair = new Repair(order, restart.proofs);
            } catch (RuntimeException unavailable) {
                return false;
            } finally {
                capturing = false;
                if (repair == null) observations.discard(watch);
            }
        }
        waiting.addLast(new Job(new Review(credit, pins, checkpoints, immutable, repair, enrolled.get(credit).claim,
                watch.armRepair()),
                watch, live, done,
                restart == null ? null : restart.restored));
        return true;
    }

    boolean idle() {
        // An abandoned worker has no callbacks. Reap its result on the next dispatch.
        return !capturing && waiting.isEmpty() && ready.isEmpty();
    }

    // Waiting includes submitted jobs. Drop an invalid watch even when storage never returns.
    private void collect(long tick) {
        for (var it = waiting.iterator(); it.hasNext();) {
            var job = it.next();
            if (job.since < 0) job.since = tick;
            if (job.watch.revoked() || tick - job.since >= REVIEW_TICKS) {
                job.review.cancel();
                it.remove();
                ready.addLast(job);
            }
        }
        for (var it = reading.iterator(); it.hasNext();) {
            var read = it.next();
            if (!read.future.isDone()) continue;
            it.remove();
            var outcome = read.future.isCompletedExceptionally() ? null : read.future.getNow(null);
            // Match this submission by identity. A retry can have identical receipts.
            Job recipient = null;
            for (var job : waiting) if (job.review == read.review) recipient = job;
            if (recipient == null) {
                if (outcome != null && outcome.index != null) outcome.index.close();
            } else {
                waiting.remove(recipient);
                if (outcome != null) {
                    recipient.index = outcome.index;
                    recipient.pin = outcome.pin;
                }
                ready.addLast(recipient);
            }
        }
    }

    private void submitOne() {
        if (reading.size() == MAX_READS) return;
        for (var it = waiting.iterator(); it.hasNext();) {
            var job = it.next();
            var review = job.review;
            if (reading.stream().anyMatch(read -> read.review.conflicts(review))) continue;
            try {
                // Never capture the live owner, watch or completion callback in the worker.
                reading.add(new Read(review, CompletableFuture.supplyAsync(review::recover, worker)));
            } catch (RuntimeException rejected) {
                review.cancel();
                it.remove();
                ready.addLast(job);
            }
            return;
        }
    }

    /** At most one new submission and one owner step per period, even after a stall. */
    void pulse(long tick) {
        if (Thread.currentThread() != owner || closed || dispatching || tick < 0 || tick - last < PERIOD) return;
        // A nested pulse must not retire the head before its physical acknowledgement.
        dispatching = true;
        try {
            last = tick;
            dispatch(tick);
        } finally {
            dispatching = false;
        }
    }

    private void dispatch(long tick) {
        collect(tick);
        submitOne();
        var job = ready.peekFirst();
        if (job == null) return;
        if (job.restored != null) {
            ready.removeFirst();
            observations.discard(job.watch);
            var restored = job.watch.revoked() ? null : job.pin;
            if (repairOnly.contains(job.credit)) {
                if (job.review.claim.hold.expectedPayment.equals(restored)) repairOnly.remove(job.credit);
                else restored = null;
            }
            job.restored.accept(restored);
            return;
        }
        // Keep the batch visible during physical callbacks so it cannot be re-entered.
        Result result = Result.BLOCKED;
        if (job.index != null && !job.watch.revoked()) {
            result = job.index.cycleFurnace(tick, job.credit, job.live, () -> !job.watch.revoked())
                    .orElse(Result.BLOCKED);
        }
        if (closed) return;
        ready.removeFirst();
        if (result.advanced()) {
            job.steps++;
            if (!job.watch.revoked() && job.steps < Job.MAX_VISITS) {
                ready.addLast(job);
                return;
            }
        }
        if (job.watch.revoked() || result.action() != Action.IDLE) {
            // Only a refusal before any physical work is safe to retry. A
            // later refusal can mean stock rolled back to a plausible old step.
            if (job.steps > 0 || result.action() != Action.BLOCKED) quarantined.add(job.credit);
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
        // A claimed repair may complete on disk. It cannot deliver or call back after shutdown.
        reading.clear();
        enrolled.clear();
        pending.clear();
        repairOnly.clear();
        quarantined.clear();
    }

    private record Read(Review review, CompletableFuture<Outcome> future) {}
    private record Outcome(SlimeworksEnergyIndex index, SlimeworksEnergyRoster pin) {}
    private record Repair(ElectricFurnace.SavedOrder order, Path proofs) {}

    private record Review(Credit credit, SlimeworksEnergyPins pins, Path checkpoints, List<Evidence> receipts,
                          Repair repair, SlimeworksEnergyFurnaceClaim claim, AtomicBoolean pending) {
        boolean conflicts(Review other) {
            // No filesystem lookups on the tick thread. Storage locks still guard real paths.
            return credit.equals(other.credit)
                    || pins.directory().normalize().equals(other.pins.directory().normalize())
                    || checkpoints.toAbsolutePath().normalize().equals(other.checkpoints.toAbsolutePath().normalize());
        }

        void cancel() {
            pending.set(false);
        }

        Outcome recover() {
            try {
                if (!pending.get()) return null;
                if (repair != null) {
                    return new Outcome(null, pins.reconcileSavedFurnace(repair.order, checkpoints, receipts,
                            repair.proofs, () -> pending.get()
                                    && (claim.hold == null || claim.hold.permitsRepair(repair.proofs))
                                    && pending.compareAndSet(true, false)));
                }
                return new Outcome(pins.reviewFurnaceBatch(checkpoints, receipts, claim,
                        () -> pending.compareAndSet(true, false)), null);
            } catch (IOException unavailable) {
                return null;
            }
        }
    }

    private static final class Job {
        final Review review;
        final Credit credit;
        final SlimeworksEnergyIndex.Watch watch;
        final PoweredFurnaceBatch.Owner live;
        final Consumer<Result> done;
        final Consumer<SlimeworksEnergyRoster> restored;
        SlimeworksEnergyRoster pin;
        long since = -1;
        SlimeworksEnergyIndex index;
        static final int MAX_VISITS = 96; // 64 exchanges, 31 further burns and a terminal observation
        int steps;

        Job(Review review, SlimeworksEnergyIndex.Watch watch, PoweredFurnaceBatch.Owner live, Consumer<Result> done,
            Consumer<SlimeworksEnergyRoster> restored) {
            this.review = review;
            this.credit = review.credit;
            this.watch = watch;
            this.live = live;
            this.done = done;
            this.restored = restored;
        }
    }
}
