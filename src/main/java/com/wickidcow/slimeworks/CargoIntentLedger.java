package com.wickidcow.slimeworks;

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
