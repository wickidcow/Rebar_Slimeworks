package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyIndex.Watch;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Receipt;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Reader;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Inactive, owner-thread scheduler for logical SW-EU only. Supply one dedicated event index
 * and a nonblocking executor that rejects explicitly. Store lifetime belongs to its worker.
 * A settled ledger receipt never authorizes a machine output.
 */
final class SlimeworksEnergyScheduler implements AutoCloseable {
    static final int MAX_COMPONENTS = SlimeworksEnergyIndex.MAX_RESERVATIONS;
    static final int MAX_STARTS = SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK;
    static final int MAX_COMPLETIONS = 4;

    enum Status { DEFERRED, SETTLED, FENCED }
    record Result(UUID epoch, Status status, Receipt receipt, Exception failure) {}

    /** Remaining includes workers still inside storage and terminal results not yet collected. */
    record Drain(List<Result> results, int remaining) {
        Drain { results = List.copyOf(results); }
    }

    /** All live reads, including authentication, stay on the owner. Never enqueue a precomputed plan. */
    record Request(State before, Reader reader, Supplier<UUID> liveEpoch, long nextRevision,
                   SlimeworksEnergyStore store) {
        Request {
            Objects.requireNonNull(before);
            Objects.requireNonNull(reader);
            Objects.requireNonNull(liveEpoch);
            Objects.requireNonNull(store);
        }

        UUID epoch() { return before.componentEpoch(); }
    }

    private record Waiting(Request request, Watch watch) {}

    private final Thread owner = Thread.currentThread();
    private final SlimeworksEnergyIndex index;
    private final Executor worker;
    private final ArrayDeque<Waiting> waiting = new ArrayDeque<>();
    private final Map<Write, Request> running = new HashMap<>();
    // Shutdown retains only logical evidence. Never retain the owner's live readers for a slow worker.
    private final ArrayDeque<UUID> deferred = new ArrayDeque<>();
    private final Set<Write> draining = new HashSet<>();
    // One single-use worker callback per running watch, including rejected submissions.
    private final Queue<Write> completed = new ConcurrentLinkedQueue<>();
    private final Set<UUID> epochs = new HashSet<>();
    private final Set<UUID> installations = new HashSet<>();
    private final Set<Position> positions = new HashSet<>();
    private long lastTick = -1;
    private boolean ticking;
    private boolean closed;

    SlimeworksEnergyScheduler(SlimeworksEnergyIndex index, Executor worker) {
        this.index = Objects.requireNonNull(index);
        index.requireOwner();
        this.worker = Objects.requireNonNull(worker);
    }

    /** One turn per submission. Repeated offers cannot displace another component or refresh its turn. */
    boolean offer(Request request) {
        requireOwner();
        var state = request.before();
        if (closed || ticking || epochs.size() >= MAX_COMPONENTS || epochs.contains(request.epoch())
                || state.phase() != Phase.READY || request.nextRevision() <= state.topologyRevision()) return false;
        for (var node : state.nodes().values()) {
            var at = Position.of(node);
            if (installations.contains(node.installation()) || positions.contains(at)
                    || at.neighbors().stream().anyMatch(positions::contains)) return false;
        }
        var watch = index.observe(state);
        if (watch.isEmpty()) return false;
        epochs.add(request.epoch());
        installations.addAll(state.nodes().keySet());
        for (var node : state.nodes().values()) positions.add(Position.of(node));
        waiting.addLast(new Waiting(request, watch.get()));
        return true;
    }

    List<Result> tick(long tick) {
        requireOwner();
        if (closed || ticking || tick <= lastTick) return List.of();
        lastTick = tick;
        ticking = true;
        try {
            var results = new ArrayList<Result>();
            // Freeze the wave first. A fast settlement or synchronous rejection cannot
            // spend a second completion turn for the same component in this tick.
            var wave = new ArrayList<Write>(MAX_COMPLETIONS);
            while (wave.size() < MAX_COMPLETIONS) {
                var write = completed.poll();
                if (write == null) break;
                wave.add(write);
            }
            for (var write : wave) {
                // An earlier owner callback may have closed us with this result already off the queue.
                if (closed) completed.add(write);
                else finish(write, results);
            }
            for (int i = 0; !closed && i < MAX_STARTS && !waiting.isEmpty(); i++)
                start(waiting.removeFirst(), tick, results);
            return List.copyOf(results);
        } finally {
            ticking = false;
        }
    }

    private void start(Waiting entry, long tick, List<Result> results) {
        var request = entry.request();
        var watch = entry.watch();
        Optional<Ticket> ticket;
        try {
            ticket = watch.revoked() ? Optional.empty() : prepare(request, watch, tick);
        } catch (RuntimeException unavailable) {
            index.discard(watch);
            release(request, results, null, unavailable);
            return;
        }
        var reservation = ticket.flatMap(plan -> index.schedule(tick, plan, watch));
        if (reservation.isEmpty()) {
            index.discard(watch);
            release(request, results, null, null);
            return;
        }
        dispatch(request, reservation.get(), ticket.orElseThrow(), false);
    }

    private Optional<Ticket> prepare(Request request, Watch watch, long tick) {
        var state = request.before();
        if (tick <= state.lastSettledTick() || !request.epoch().equals(request.liveEpoch().get()) || closed)
            return Optional.empty();
        var seed = Position.of(state.nodes().values().iterator().next());
        var reader = watch.guard(request.reader());
        var plan = SlimeworksEnergyPreflight.propose(seed, reader, tick, state.completedTransfers());
        if (closed || plan.status() != SlimeworksEnergyPreflight.Status.PLANNED) return Optional.empty();
        var ticket = SlimeworksEnergyTickJournal.prepare(state, plan.candidate(), reader);
        return ticket.isPresent() && !watch.revoked() && request.epoch().equals(request.liveEpoch().get()) && !closed
                ? ticket : Optional.empty();
    }

    private void finish(Write write, List<Result> results) {
        var watch = write.watch;
        // Claim this outcome before calling out. Reentrant close leaves this result
        // to the current tick and takes ownership only of the other writes.
        var request = running.remove(write);
        if (request == null) return;
        Exception failure = write.failure;
        // The worker alone can establish that it never entered the store. Once reservation
        // I/O was attempted, a false return or exception cannot prove the checkpoint stayed ready.
        if (!write.settlement && !write.attempted && index.cancel(watch)) {
            release(request, results, null, failure);
            return;
        }
        if (write.attempted && failure == null && watch.notice() == Reservation.Notice.NONE) {
            try {
                var epoch = request.liveEpoch().get();
                if (write.settlement) {
                    if (request.epoch().equals(epoch) && !closed && index.complete(write.receipt)) {
                        release(request, results, write.receipt, null);
                        return;
                    }
                } else if (index.recheck(watch, epoch, request.reader())
                        && request.epoch().equals(request.liveEpoch().get()) && !closed
                        && watch.notice() == Reservation.Notice.NONE) {
                    dispatch(request, watch, write.ticket, true);
                    return;
                }
            } catch (RuntimeException unavailable) {
                failure = unavailable;
            }
        }
        // Even an exception can follow a successful atomic move. Keep all ownership keys
        // fenced for reconciliation regardless of whether the event watch can be detached.
        index.cancel(watch);
        results.add(new Result(request.epoch(), Status.FENCED, write.receipt, failure));
    }

    private void release(Request request, List<Result> results, Receipt receipt, Exception failure) {
        epochs.remove(request.epoch());
        for (var node : request.before().nodes().values()) {
            installations.remove(node.installation());
            positions.remove(Position.of(node));
        }
        results.add(new Result(request.epoch(), receipt == null ? Status.DEFERRED : Status.SETTLED, receipt, failure));
    }

    private void dispatch(Request request, Reservation watch, Ticket ticket, boolean settlement) {
        var write = new Write(owner, completed, request.store(), watch, ticket, request.nextRevision(), settlement);
        running.put(write, request);
        try {
            worker.execute(write);
        } catch (RuntimeException rejected) {
            write.stopBeforeEntry(rejected);
        }
    }

    /** No world reader or owner callbacks on this side of the handoff. Queue insertion publishes the result. */
    private static final class Write implements Runnable {
        private final Thread owner;
        private final Queue<Write> completed;
        private final SlimeworksEnergyStore store;
        private final Reservation watch;
        private final Ticket ticket;
        private final long revision;
        private final boolean settlement;
        private final AtomicBoolean claimed = new AtomicBoolean();
        private boolean attempted;
        private Receipt receipt;
        private Exception failure;

        private Write(Thread owner, Queue<Write> completed, SlimeworksEnergyStore store,
                      Reservation watch, Ticket ticket, long revision, boolean settlement) {
            this.owner = owner;
            this.completed = completed;
            this.store = store;
            this.watch = watch;
            this.ticket = ticket;
            this.revision = revision;
            this.settlement = settlement;
        }

        private void stopBeforeEntry(RuntimeException rejected) {
            if (!claimed.compareAndSet(false, true)) return;
            failure = rejected;
            completed.add(this);
        }

        @Override public void run() {
            if (!claimed.compareAndSet(false, true)) return;
            try {
                if (Thread.currentThread() == owner) throw new IllegalStateException("Inline energy write refused");
                if (watch.notice() == Reservation.Notice.NONE) {
                    attempted = true;
                    if (settlement) receipt = store.settle(ticket, revision);
                    else if (!store.reserveScheduled(watch)) throw new IOException("Energy reservation refused");
                }
            } catch (IOException | RuntimeException failed) {
                failure = failed;
            }
            completed.add(this);
        }
    }

    private void requireOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Wrong energy scheduler thread");
    }

    /**
     * Stop admission and revoke the index without waiting for a disk monitor. Claim
     * queued jobs before the executor can discard them. A worker that won the claim
     * must still report its own outcome, even if publication already won the race.
     */
    @Override public void close() {
        requireOwner();
        if (closed) return;
        closed = true;
        index.close();
        while (!waiting.isEmpty()) deferred.addLast(waiting.removeFirst().request().epoch());
        draining.addAll(running.keySet());
        running.clear();
        for (var write : draining) write.stopBeforeEntry(null);
        epochs.clear();
        installations.clear();
        positions.clear();
    }

    /** Poll only after close and outside tick. Empty results alone do not mean drained. */
    Drain drain() {
        requireOwner();
        if (!closed || ticking) throw new IllegalStateException("Energy scheduler has not stopped");
        var results = new ArrayList<Result>(MAX_COMPLETIONS);
        while (results.size() < MAX_COMPLETIONS) {
            var write = completed.poll();
            if (write == null) break;
            if (!draining.remove(write)) throw new IllegalStateException("Unexpected energy completion");
            // A settlement task always follows a durable reservation. Even a cancelled
            // settlement must remain fenced. Only a skipped initial write is safe to defer.
            var status = write.settlement || write.attempted ? Status.FENCED : Status.DEFERRED;
            results.add(new Result(write.ticket.before().componentEpoch(), status, write.receipt, write.failure));
        }
        while (results.size() < MAX_COMPLETIONS && !deferred.isEmpty())
            results.add(new Result(deferred.removeFirst(), Status.DEFERRED, null, null));
        return new Drain(results, draining.size() + deferred.size());
    }
}
