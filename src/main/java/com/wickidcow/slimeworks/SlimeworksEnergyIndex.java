package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyStore.Chunk;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Receipt;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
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
    private final Map<UUID, Reservation> epochs = new HashMap<>();
    private final Map<UUID, Reservation> installations = new HashMap<>();
    private final Map<UUID, Set<Reservation>> worlds = new HashMap<>();
    private final Map<Chunk, Set<Reservation>> chunks = new HashMap<>();
    private final Map<Position, Set<Reservation>> blocks = new HashMap<>();
    private boolean closed;

    /**
     * Charge even conflicting attempts before building a footprint. The caller supplies
     * the owner clock independently of the proposed transfer. Never queue old tickets.
     */
    Optional<Reservation> schedule(long tick, Ticket ticket) {
        requireOwner();
        if (closed || tick < 0 || tick < lastTick) return Optional.empty();
        if (tick > lastTick) {
            lastTick = tick;
            attempts = 0;
        }
        if (tick != ticket.pending().pending().tick() || attempts >= MAX_ATTEMPTS_PER_TICK) return Optional.empty();
        attempts++;
        var reservation = Reservation.scheduled(ticket, ownerKey);
        return attach(reservation) ? Optional.of(reservation) : Optional.empty();
    }

    /** Only the original index can recheck a scheduled reservation after the worker returns. */
    boolean recheck(Reservation reservation, UUID epoch, Reader reader) {
        requireOwner();
        return tracked(reservation) && reservation.revalidate(epoch, reader, ownerKey, () -> true);
    }

    /** Low-level fixture path for reservations already persisted without scheduling. */
    boolean admit(Reservation reservation, UUID epoch, Reader reader) {
        requireOwner();
        if (tracked(reservation)) return false;
        boolean verified = false;
        try {
            verified = reservation.revalidate(epoch, reader, null, () -> attach(reservation));
            return verified;
        } finally {
            if (!verified) cancel(reservation);
        }
    }

    private boolean attach(Reservation reservation) {
        if (closed) return false;
        var state = reservation.before();
        // Check the entire proposal before inserting any keys. Two components can
        // share empty faces, but no node can occupy another component's boundary.
        boolean conflict = revokeConflict(epochs.get(state.componentEpoch()));
        for (var node : state.nodes().values()) {
            conflict |= revokeConflict(installations.get(node.installation()));
            for (var existing : blocks.getOrDefault(Position.of(node), Set.of()))
                conflict |= revokeConflict(existing);
        }
        if (conflict || epochs.size() >= MAX_RESERVATIONS) return false;

        epochs.put(state.componentEpoch(), reservation);
        for (var id : state.nodes().keySet()) installations.put(id, reservation);
        add(worlds, reservation.world(), reservation);
        for (var chunk : reservation.chunks()) add(chunks, chunk, reservation);
        for (var block : reservation.blocks()) add(blocks, block, reservation);
        return true;
    }

    private static boolean revokeConflict(Reservation existing) {
        if (existing == null) return false;
        existing.revoke();
        return true;
    }

    void blockChanged(Position position) {
        requireOwner();
        for (var r : blocks.getOrDefault(position, Set.of())) r.blockChanged(position);
    }

    void chunkUnavailable(UUID world, int x, int z) {
        requireOwner();
        for (var r : chunks.getOrDefault(new Chunk(world, x, z), Set.of())) r.chunkUnavailable(world, x, z);
    }

    void worldUnavailable(UUID world) {
        requireOwner();
        for (var r : worlds.getOrDefault(world, Set.of())) r.worldUnavailable(world);
    }

    /** Keep the watch until an in-flight pending write returns. Publication still requires reconciliation. */
    boolean cancel(Reservation reservation) {
        requireOwner();
        if (!tracked(reservation) || !reservation.invalidate() || reservation.writingPending()) return false;
        detach(reservation);
        return true;
    }

    /** Late revocation or uncertain publication requires separate reconciliation. */
    boolean complete(Receipt receipt) {
        requireOwner();
        var reservation = receipt.reservation();
        if (!tracked(reservation) || reservation.notice() != Reservation.Notice.NONE) return false;
        detach(reservation);
        return true;
    }

    private boolean tracked(Reservation r) {
        return epochs.get(r.before().componentEpoch()) == r;
    }

    private void detach(Reservation r) {
        epochs.remove(r.before().componentEpoch(), r);
        for (var id : r.before().nodes().keySet()) installations.remove(id, r);
        remove(worlds, r.world(), r);
        for (var chunk : r.chunks()) remove(chunks, chunk, r);
        for (var block : r.blocks()) remove(blocks, block, r);
    }

    private static <K> void add(Map<K, Set<Reservation>> map, K key, Reservation r) {
        map.computeIfAbsent(key, ignored -> new HashSet<>()).add(r);
    }

    private static <K> void remove(Map<K, Set<Reservation>> map, K key, Reservation r) {
        var bucket = map.get(key);
        bucket.remove(r);
        if (bucket.isEmpty()) map.remove(key);
    }

    private void requireOwner() {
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
