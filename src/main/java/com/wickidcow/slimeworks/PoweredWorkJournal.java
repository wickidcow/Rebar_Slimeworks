package com.wickidcow.slimeworks;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Pure, versioned work-order transaction protocol for a future powered machine.
 * No energy API, inventory mutation, scheduler or persistence adapter is wired.
 *
 * The owning-thread integration MUST durably commit each pending state before
 * attempting its external debit/credit, then compare-and-swap the expected
 * revision before adopting a confirmed result. An uncertain write must never
 * be retried automatically; restart instead quarantines such orders.
 */
final class PoweredWorkJournal {
    static final int SCHEMA_VERSION = 1;
    private static final Pattern RECIPE_ID = Pattern.compile("slimeworks:[a-z0-9_./-]{1,96}");

    private PoweredWorkJournal() {}

    enum Phase { ACTIVE, DEBIT_PENDING, OUTPUT_READY, CREDIT_PENDING, DELIVERED, QUARANTINED }

    record State(int schemaVersion, String reservationId, String recipeId, long revision,
                 PoweredCycle cycle, Phase phase) {
        State {
            if (schemaVersion != SCHEMA_VERSION || reservationId == null ||
                    recipeId == null || !RECIPE_ID.matcher(recipeId).matches() ||
                    revision < 0 || cycle == null || phase == null) {
                throw new IllegalArgumentException("Invalid powered work state");
            }
            try {
                if (!UUID.fromString(reservationId).toString().equals(reservationId))
                    throw new IllegalArgumentException("Noncanonical work reservation ID");
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Invalid work reservation ID", invalid);
            }
            if (switch (phase) {
                case ACTIVE, DEBIT_PENDING -> cycle.complete();
                case OUTPUT_READY, CREDIT_PENDING, DELIVERED -> !cycle.complete();
                case QUARANTINED -> false;
            }) throw new IllegalArgumentException("Powered phase/progress mismatch");
            // These are protocol revisions, not an independent storage version.
            // Each completed step has exactly two committed transitions. Pending
            // debit/credit and its quarantined form retain the same odd revision;
            // confirmed delivery adds the final second transition. Refuse saved
            // states that could not have been produced by this protocol.
            long expectedRevision = 2L * cycle.completedSteps() + switch (phase) {
                case ACTIVE, OUTPUT_READY -> 0;
                case DEBIT_PENDING, CREDIT_PENDING, QUARANTINED -> 1;
                case DELIVERED -> 2;
            };
            if (revision != expectedRevision)
                throw new IllegalArgumentException("Powered revision/progress mismatch");
        }
        Snapshot snapshot() {
            return new Snapshot(schemaVersion, reservationId, recipeId, revision,
                    cycle.totalSteps(), cycle.completedSteps(), cycle.energyPerStep(), phase.name());
        }
    }

    /** Strict primitive-only record for an eventual durable storage adapter. */
    record Snapshot(int schemaVersion, String reservationId, String recipeId, long revision,
                    int totalSteps, int completedSteps, long energyPerStep, String phase) {}

    record StepTicket(State before, State pending, PoweredCycle next, long energyDebit) {
        StepTicket {
            Objects.requireNonNull(before);
            Objects.requireNonNull(pending);
            Objects.requireNonNull(next);
            if (before.phase() != Phase.ACTIVE || pending.phase() != Phase.DEBIT_PENDING ||
                    !before.reservationId().equals(pending.reservationId()) ||
                    !before.recipeId().equals(pending.recipeId()) ||
                    !before.cycle().equals(pending.cycle()) ||
                    pending.revision() != nextRevision(before.revision()) ||
                    next.completedSteps() != before.cycle().completedSteps() + 1 ||
                    next.totalSteps() != before.cycle().totalSteps() ||
                    next.energyPerStep() != before.cycle().energyPerStep() ||
                    energyDebit != next.energyPerStep())
                throw new IllegalArgumentException("Invalid step ticket");
        }
    }

    record DeliveryTicket(State before, State pending) {
        DeliveryTicket {
            Objects.requireNonNull(before);
            Objects.requireNonNull(pending);
            if (before.phase() != Phase.OUTPUT_READY || pending.phase() != Phase.CREDIT_PENDING ||
                    !before.reservationId().equals(pending.reservationId()) ||
                    !before.recipeId().equals(pending.recipeId()) ||
                    !before.cycle().equals(pending.cycle()) ||
                    pending.revision() != nextRevision(before.revision()))
                throw new IllegalArgumentException("Invalid delivery ticket");
        }
    }

    static State start(UUID reservationId, String recipeId, int totalSteps, long energyPerStep) {
        Objects.requireNonNull(reservationId, "reservationId");
        return new State(SCHEMA_VERSION, reservationId.toString(), recipeId, 0,
                new PoweredCycle(totalSteps, 0, energyPerStep), Phase.ACTIVE);
    }

    /** Restore only reachable known-schema states; in-flight work becomes quarantined. */
    static State restore(Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        Phase phase;
        try {
            phase = Phase.valueOf(snapshot.phase());
        } catch (RuntimeException malformed) {
            throw new IllegalArgumentException("Unknown powered work phase", malformed);
        }
        var state = new State(snapshot.schemaVersion(), snapshot.reservationId(), snapshot.recipeId(),
                snapshot.revision(),
                new PoweredCycle(snapshot.totalSteps(), snapshot.completedSteps(), snapshot.energyPerStep()), phase);
        if (phase == Phase.DEBIT_PENDING || phase == Phase.CREDIT_PENDING)
            return withPhase(state, Phase.QUARANTINED);
        return state;
    }

    /** Pure preflight. Caller must first persist ticket.pending() before energy debit. */
    static Optional<StepTicket> prepareStep(State current, long availableEnergy, boolean outputReady) {
        Objects.requireNonNull(current, "current");
        if (availableEnergy < 0) throw new IllegalArgumentException("Negative available energy");
        if (current.phase() != Phase.ACTIVE) return Optional.empty();
        var plan = current.cycle().plan(availableEnergy, outputReady);
        if (plan.status() != PoweredCycle.Status.ADVANCE) return Optional.empty();
        var pending = advancePhase(current, Phase.DEBIT_PENDING);
        return Optional.of(new StepTicket(current, pending, plan.next(), plan.energyDebit()));
    }

    /**
     * The future energy adapter must supply a verified *actual debit receipt*.
     * A cached Rebar isPowered flag is NOT a receipt. This method never debits.
     * This is a pure projection: retaining the same pending value permits the
     * same result again. Only the owning store's compare-and-swap can authorize
     * a transition once; this method is not a one-use receipt or a live read.
     */
    static State confirmStep(State persistedPending, StepTicket ticket, long actualDebited) {
        Objects.requireNonNull(persistedPending);
        Objects.requireNonNull(ticket);
        if (!persistedPending.equals(ticket.pending()) || actualDebited != ticket.energyDebit())
            throw new IllegalStateException("Stale step or unverified energy debit");
        return new State(SCHEMA_VERSION, persistedPending.reservationId(), persistedPending.recipeId(),
                nextRevision(persistedPending.revision()), ticket.next(),
                ticket.next().complete() ? Phase.OUTPUT_READY : Phase.ACTIVE);
    }

    /** Output preflight only. Caller must persist pending before the first credit attempt. */
    static Optional<DeliveryTicket> prepareDelivery(State current, boolean outputReady) {
        Objects.requireNonNull(current);
        if (current.phase() != Phase.OUTPUT_READY || !outputReady) return Optional.empty();
        return Optional.of(new DeliveryTicket(current, advancePhase(current, Phase.CREDIT_PENDING)));
    }

    /**
     * The future inventory adapter must prove exact debit/credit conservation.
     * If it cannot establish success, quarantine and require reconciliation.
     * Retained pending values can repeat this pure projection. The owning store
     * must reject a stale compare-and-swap before any external delivery attempt.
     */
    static State confirmDelivery(State persistedPending, DeliveryTicket ticket, boolean exactCreditConfirmed) {
        Objects.requireNonNull(persistedPending);
        Objects.requireNonNull(ticket);
        if (!persistedPending.equals(ticket.pending()))
            throw new IllegalStateException("Stale or replayed delivery");
        if (!exactCreditConfirmed) return withPhase(persistedPending, Phase.QUARANTINED);
        return advancePhase(persistedPending, Phase.DELIVERED);
    }

    /** Abort an uncertain debit without ever refunding or replaying it. */
    static State quarantine(State pending) {
        Objects.requireNonNull(pending);
        if (pending.phase() != Phase.DEBIT_PENDING && pending.phase() != Phase.CREDIT_PENDING)
            throw new IllegalStateException("Only uncertain work can be quarantined");
        return withPhase(pending, Phase.QUARANTINED);
    }

    private static State withPhase(State state, Phase phase) {
        return new State(state.schemaVersion(), state.reservationId(), state.recipeId(),
                state.revision(), state.cycle(), phase);
    }

    private static State advancePhase(State state, Phase phase) {
        return new State(state.schemaVersion(), state.reservationId(), state.recipeId(),
                nextRevision(state.revision()), state.cycle(), phase);
    }

    private static long nextRevision(long revision) {
        if (revision == Long.MAX_VALUE) throw new IllegalStateException("Work revision exhausted");
        return revision + 1;
    }
}
