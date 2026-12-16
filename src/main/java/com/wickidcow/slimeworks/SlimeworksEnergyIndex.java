package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyStore.Chunk;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Footprint;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Receipt;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Reader;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Inactive, owner-thread-only routing for pending SW-EU observations.
 * The storage worker sees only the atomic reservation gate. Removing an event
 * watch never clears a durable pending image or authorizes a replacement owner.
 */
final class SlimeworksEnergyIndex implements AutoCloseable {
    static final int MAX_RESERVATIONS = 32;
    static final int MAX_ATTEMPTS_PER_TICK = 4;
    private final Object ownerKey = new Object();
    private long lastTick = -1;
    private int attempts;
    private final Thread owner = Thread.currentThread();
    private final Map<UUID, Watch> epochs = new HashMap<>();
    private final Map<UUID, Watch> installations = new HashMap<>();
    private final Map<UUID, Set<Watch>> worlds = new HashMap<>();
    private final Map<Chunk, Set<Watch>> chunks = new HashMap<>();
    private final Map<Position, Set<Watch>> blocks = new HashMap<>();
    private boolean closed;

    /** One owner-side routing entry from FIFO admission through worker acknowledgement. */
    static final class Watch {
        private final Footprint footprint;
        private Reservation reservation;
        private boolean revoked;

        private Watch(Footprint footprint, Reservation reservation) {
            this.footprint = footprint;
            this.reservation = reservation;
        }

        boolean revoked() { return revoked; }

        // A live callback may deliver an unload synchronously. Do not touch the
        // reader again after that callback returns, even if the revision looks unchanged.
        Reader guard(Reader live) {
            return new Reader() {
                @Override public long revision() { return revoked ? -1 : live.revision(); }
                @Override public Probe probe(Position position) {
                    return revoked ? Probe.unknown() : live.probe(position);
                }
            };
        }

        private void revoke() {
            revoked = true;
            if (reservation != null) reservation.revoke();
        }
    }

    Optional<Watch> observe(State before) {
        requireOwner();
        if (closed || epochs.size() >= MAX_RESERVATIONS) return Optional.empty();
        var watch = new Watch(new Footprint(before), null);
        return attach(watch) ? Optional.of(watch) : Optional.empty();
    }

    void discard(Watch watch) {
        requireOwner();
        if (watch.reservation == null && epochs.get(watch.footprint.before().componentEpoch()) == watch)
            detach(watch);
    }

    /** Promote in place. A stale handle cannot replace a new watch or bypass a prior notice. */
    Optional<Reservation> schedule(long tick, Ticket ticket, Watch watch) {
        requireOwner();
        if (watch.revoked || watch.reservation != null || ticket.before() != watch.footprint.before()
                || epochs.get(ticket.before().componentEpoch()) != watch || !charge(tick, ticket))
            return Optional.empty();
        watch.reservation = Reservation.scheduled(ticket, ownerKey, watch.footprint);
        return Optional.of(watch.reservation);
    }

    /** Direct scheduling charges even conflicting attempts before building a footprint. */
    Optional<Reservation> schedule(long tick, Ticket ticket) {
        requireOwner();
        if (!charge(tick, ticket)) return Optional.empty();
        var footprint = new Footprint(ticket.before());
        var reservation = Reservation.scheduled(ticket, ownerKey, footprint);
        return attach(new Watch(footprint, reservation)) ? Optional.of(reservation) : Optional.empty();
    }

    private boolean charge(long tick, Ticket ticket) {
        if (closed || tick < 0 || tick < lastTick) return false;
        if (tick > lastTick) {
            lastTick = tick;
            attempts = 0;
        }
        if (tick != ticket.pending().pending().tick() || attempts >= MAX_ATTEMPTS_PER_TICK) return false;
        attempts++;
        return true;
    }

    /** Only the original index can recheck a scheduled reservation after the worker returns. */
    boolean recheck(Reservation reservation, UUID epoch, Reader reader) {
        requireOwner();
        var watch = tracking(reservation);
        return watch != null && reservation.revalidate(epoch, watch.guard(reader), ownerKey, () -> true);
    }

    /** Low-level fixture path for reservations already persisted without scheduling. */
    boolean admit(Reservation reservation, UUID epoch, Reader reader) {
        requireOwner();
        if (tracking(reservation) != null) return false;
        boolean verified = false;
        try {
            var watch = new Watch(reservation.footprint(), reservation);
            verified = reservation.revalidate(epoch, watch.guard(reader), null, () -> attach(watch));
            return verified;
        } finally {
            if (!verified) cancel(reservation);
        }
    }

    private boolean attach(Watch watch) {
        if (closed) return false;
        var state = watch.footprint.before();
        // Check the entire proposal before inserting any keys. Two components can
        // share empty faces, but no node can occupy another component's boundary.
        boolean conflict = revokeConflict(epochs.get(state.componentEpoch()));
        for (var node : state.nodes().values()) {
            conflict |= revokeConflict(installations.get(node.installation()));
            for (var existing : blocks.getOrDefault(Position.of(node), Set.of()))
                conflict |= revokeConflict(existing);
        }
        if (conflict || epochs.size() >= MAX_RESERVATIONS) return false;

        epochs.put(state.componentEpoch(), watch);
        for (var id : state.nodes().keySet()) installations.put(id, watch);
        add(worlds, watch.footprint.world(), watch);
        for (var chunk : watch.footprint.chunks()) add(chunks, chunk, watch);
        for (var block : watch.footprint.blocks()) add(blocks, block, watch);
        return true;
    }

    private static boolean revokeConflict(Watch existing) {
        if (existing == null) return false;
        existing.revoke();
        return true;
    }

    void blockChanged(Position position) {
        requireOwner();
        for (var r : blocks.getOrDefault(position, Set.of())) r.revoke();
    }

    void chunkUnavailable(UUID world, int x, int z) {
        requireOwner();
        for (var r : chunks.getOrDefault(new Chunk(world, x, z), Set.of())) r.revoke();
    }

    void worldUnavailable(UUID world) {
        requireOwner();
        for (var r : worlds.getOrDefault(world, Set.of())) r.revoke();
    }

    /** Keep the watch until an in-flight pending write returns. Publication still requires reconciliation. */
    boolean cancel(Reservation reservation) {
        requireOwner();
        var watch = tracking(reservation);
        if (watch == null || !reservation.invalidate() || reservation.writingPending()) return false;
        detach(watch);
        return true;
    }

    /** Late revocation or uncertain publication requires separate reconciliation. */
    boolean complete(Receipt receipt) {
        requireOwner();
        var reservation = receipt.reservation();
        var watch = tracking(reservation);
        if (watch == null || reservation.notice() != Reservation.Notice.NONE) return false;
        detach(watch);
        return true;
    }

    private Watch tracking(Reservation r) {
        var watch = epochs.get(r.before().componentEpoch());
        return watch != null && watch.reservation == r ? watch : null;
    }

    private void detach(Watch r) {
        epochs.remove(r.footprint.before().componentEpoch(), r);
        for (var id : r.footprint.before().nodes().keySet()) installations.remove(id, r);
        remove(worlds, r.footprint.world(), r);
        for (var chunk : r.footprint.chunks()) remove(chunks, chunk, r);
        for (var block : r.footprint.blocks()) remove(blocks, block, r);
    }

    private static <K> void add(Map<K, Set<Watch>> map, K key, Watch r) {
        map.computeIfAbsent(key, ignored -> new HashSet<>()).add(r);
    }

    private static <K> void remove(Map<K, Set<Watch>> map, K key, Watch r) {
        var bucket = map.get(key);
        bucket.remove(r);
        if (bucket.isEmpty()) map.remove(key);
    }

    void requireOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Wrong energy index thread");
    }

    @Override public void close() {
        requireOwner();
        closed = true;
        for (var r : epochs.values()) r.revoke();
        epochs.clear();
        installations.clear();
        worlds.clear();
        chunks.clear();
        blocks.clear();
    }
}
