package com.wickidcow.slimeworks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Inactive reference model for atomic, two-endpoint Cargo admission and CAS.
 * No Bukkit, I/O, scheduling, or inventory access. NOT a durable store or a
 * trusted receipt issuer. Never attach this in-memory model to live Cargo.
 * A future persistent adapter must reproduce these invariants durably.
 */
final class CargoIntentLedger {
    static final int MAX_RECORDS = 1024;

    enum Result { APPLIED, CONFLICT, CAPACITY, STALE, INVALID }

    private record Position(UUID world, int x, int y, int z) {
        static Position of(CargoIntentJournal.Owner owner) {
            return new Position(owner.world(), owner.x(), owner.y(), owner.z());
        }
    }

    private final int capacity;
    private final Map<UUID, CargoIntentJournal.State> records = new HashMap<>();
    private final Set<Position> occupiedPositions = new HashSet<>();
    private final Set<UUID> occupiedInstallations = new HashSet<>();

    CargoIntentLedger(int capacity) {
        if (capacity < 1 || capacity > MAX_RECORDS)
            throw new IllegalArgumentException("Invalid Cargo ledger capacity");
        this.capacity = capacity;
    }

    /**
     * Reserve both positions AND both installation identities in one critical
     * section. No partial reservation on refusal. Terminal transaction IDs
     * remain tombstones; capacity exhaustion is explicit backpressure.
     */
    synchronized Result reserve(CargoIntentJournal.State prepared) {
        if (prepared == null || prepared.phase() != CargoIntentJournal.Phase.PREPARED)
            return Result.INVALID;
        if (records.containsKey(prepared.transaction()) ||
                busy(prepared.source()) || busy(prepared.destination()))
            return Result.CONFLICT;
        if (records.size() >= capacity) return Result.CAPACITY;
        records.put(prepared.transaction(), prepared);
        claim(prepared.source());
        claim(prepared.destination());
        return Result.APPLIED;
    }

    /** Bounded immutable snapshot in deterministic transaction-ID order.
     * Tombstones MUST be retained; never silently evict old transaction IDs.
     * An inactive persistent adapter can use this as its state input. */
    synchronized java.util.List<CargoIntentJournal.State> snapshot() {
        var ordered = new ArrayList<>(records.values());
        ordered.sort(Comparator.comparing(state -> state.transaction().toString()));
        return java.util.List.copyOf(ordered);
    }

    /** Clone the current in-memory state to validate a proposed CAS BEFORE
     * any future durable write; unlike crash recovery this retains IN_FLIGHT. */
    synchronized CargoIntentLedger copyActive() {
        return reconstruct(capacity, snapshot(), false);
    }

    /** Rebuild both position AND installation claims from all records. An
     * in-flight save is quarantined in MEMORY on restart; the original bytes
     * must be preserved by the storage adapter for an actual investigation. */
    static CargoIntentLedger restoreStopped(int capacity,
                                             java.util.List<CargoIntentJournal.State> saved) {
        return reconstruct(capacity, saved, true);
    }

    private static CargoIntentLedger reconstruct(int capacity,
                                                 java.util.List<CargoIntentJournal.State> saved,
                                                 boolean stopped) {
        var result = new CargoIntentLedger(capacity);
        if (saved == null || saved.size() > capacity)
            throw new IllegalArgumentException("Missing or over-capacity Cargo ledger snapshot");
        for (var value : saved) {
            if (value == null || result.records.containsKey(value.transaction()))
                throw new IllegalArgumentException("Duplicate or null Cargo transaction");
            var state = stopped && value.phase() == CargoIntentJournal.Phase.IN_FLIGHT
                    ? CargoIntentJournal.quarantine(value) : value;
            boolean terminal = state.phase() == CargoIntentJournal.Phase.DELIVERED ||
                    state.phase() == CargoIntentJournal.Phase.ABORTED;
            if (!terminal && (result.busy(state.source()) || result.busy(state.destination())))
                throw new IllegalArgumentException("Overlapping recovered Cargo ownership");
            result.records.put(state.transaction(), state);
            if (!terminal) {
                result.claim(state.source());
                result.claim(state.destination());
            }
        }
        return result;
    }

    synchronized CargoIntentJournal.State inspect(UUID transaction) {
        return records.get(transaction);
    }

    synchronized Result begin(CargoIntentJournal.State expected) {
        if (expected == null || expected.phase() != CargoIntentJournal.Phase.PREPARED)
            return Result.INVALID;
        if (!current(expected)) return Result.STALE;
        return replace(expected, CargoIntentJournal.begin(expected).pending());
    }

    synchronized Result abort(CargoIntentJournal.State expected) {
        if (expected == null || expected.phase() != CargoIntentJournal.Phase.PREPARED)
            return Result.INVALID;
        if (!current(expected)) return Result.STALE;
        return replace(expected, CargoIntentJournal.abortUnstarted(expected));
    }

    synchronized Result quarantine(CargoIntentJournal.State expected) {
        if (expected == null || expected.phase() != CargoIntentJournal.Phase.IN_FLIGHT)
            return Result.INVALID;
        if (!current(expected)) return Result.STALE;
        return replace(expected, CargoIntentJournal.quarantine(expected));
    }

    /**
     * Model only: the observation is NOT authenticated by this class.
     * A future real adapter must independently establish both receipts.
     */
    synchronized Result settle(CargoIntentJournal.State expected,
                               CargoIntentJournal.Ticket ticket,
                               CargoIntentJournal.Observation observation) {
        if (expected == null || ticket == null || observation == null ||
                expected.phase() != CargoIntentJournal.Phase.IN_FLIGHT)
            return Result.INVALID;
        if (!current(expected)) return Result.STALE;
        CargoIntentJournal.State next;
        try {
            next = CargoIntentJournal.settle(expected, ticket, observation);
        } catch (IllegalStateException mismatch) {
            return Result.INVALID;
        }
        return replace(expected, next);
    }

    private boolean current(CargoIntentJournal.State expected) {
        // Compare the entire immutable state, not just revision or transaction.
        return expected.equals(records.get(expected.transaction()));
    }

    private Result replace(CargoIntentJournal.State expected, CargoIntentJournal.State next) {
        records.put(expected.transaction(), next);
        if (next.phase() == CargoIntentJournal.Phase.ABORTED ||
                next.phase() == CargoIntentJournal.Phase.DELIVERED) {
            release(expected.source());
            release(expected.destination());
        }
        // Quarantine deliberately retains both claims, with no recovery API.
        return Result.APPLIED;
    }

    private boolean busy(CargoIntentJournal.Owner owner) {
        return occupiedPositions.contains(Position.of(owner)) ||
                occupiedInstallations.contains(owner.installation());
    }

    private void claim(CargoIntentJournal.Owner owner) {
        occupiedPositions.add(Position.of(owner));
        occupiedInstallations.add(owner.installation());
    }

    private void release(CargoIntentJournal.Owner owner) {
        occupiedPositions.remove(Position.of(owner));
        occupiedInstallations.remove(owner.installation());
    }
}
