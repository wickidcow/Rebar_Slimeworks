package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PoweredWorkJournalTest {
    private static final UUID RESERVATION = UUID.fromString("f65bc891-c3d4-4e99-8519-f1d687e85810");

    private static PoweredWorkJournal.State initial(int steps) {
        return PoweredWorkJournal.start(RESERVATION, "slimeworks:electric_furnace", steps, 7);
    }

    @Test
    void oneEnergyDebitPerConfirmedStepAndNoPlanMutation() {
        var original = initial(3);
        assertEquals(PoweredWorkJournal.Phase.ACTIVE, original.phase());
        assertTrue(PoweredWorkJournal.prepareStep(original, 100, false).isEmpty());
        assertTrue(PoweredWorkJournal.prepareStep(original, 6, true).isEmpty());
        assertEquals(0, original.cycle().completedSteps());

        var first = PoweredWorkJournal.prepareStep(original, 7, true).orElseThrow();
        assertEquals(7, first.energyDebit());
        assertEquals(PoweredWorkJournal.Phase.DEBIT_PENDING, first.pending().phase());
        assertEquals(original.cycle(), first.pending().cycle());
        assertEquals(1, first.pending().revision());
        assertEquals(0, original.revision());
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmStep(original, first, 7));
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmStep(first.pending(), first, 6));

        var once = PoweredWorkJournal.confirmStep(first.pending(), first, 7);
        assertEquals(2, once.revision());
        assertEquals(1, once.cycle().completedSteps());
        assertEquals(PoweredWorkJournal.Phase.ACTIVE, once.phase());
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmStep(once, first, 7));
        assertTrue(PoweredWorkJournal.prepareStep(first.pending(), 7, true).isEmpty());
        assertEquals(0, original.cycle().completedSteps());
        assertTrue(PoweredWorkJournal.prepareDelivery(once, true).isEmpty());

        var second = PoweredWorkJournal.prepareStep(once, 7, true).orElseThrow();
        var twice = PoweredWorkJournal.confirmStep(second.pending(), second, 7);
        var third = PoweredWorkJournal.prepareStep(twice, 7, true).orElseThrow();
        var complete = PoweredWorkJournal.confirmStep(third.pending(), third, 7);
        assertEquals(PoweredWorkJournal.Phase.OUTPUT_READY, complete.phase());
        assertEquals(3, complete.cycle().completedSteps());
        assertEquals(6, complete.revision());
        assertTrue(PoweredWorkJournal.prepareStep(complete, 100, true).isEmpty());
        assertTrue(PoweredWorkJournal.prepareDelivery(complete, false).isEmpty());
    }

    @Test
    void deliveryConfirmationRequiresCurrentStateAndQuarantinesUnprovenCredit() {
        var first = PoweredWorkJournal.prepareStep(initial(1), 7, true).orElseThrow();
        var complete = PoweredWorkJournal.confirmStep(first.pending(), first, 7);
        var delivery = PoweredWorkJournal.prepareDelivery(complete, true).orElseThrow();
        assertEquals(PoweredWorkJournal.Phase.CREDIT_PENDING, delivery.pending().phase());
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmDelivery(complete, delivery, true));
        var quarantined = PoweredWorkJournal.confirmDelivery(delivery.pending(), delivery, false);
        assertEquals(PoweredWorkJournal.Phase.QUARANTINED, quarantined.phase());
        assertTrue(PoweredWorkJournal.prepareDelivery(quarantined, true).isEmpty());
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmDelivery(quarantined, delivery, true));

        var delivered = PoweredWorkJournal.confirmDelivery(delivery.pending(), delivery, true);
        assertEquals(PoweredWorkJournal.Phase.DELIVERED, delivered.phase());
        assertEquals(4, delivered.revision());
        assertTrue(PoweredWorkJournal.prepareDelivery(delivered, true).isEmpty());
        assertTrue(PoweredWorkJournal.prepareStep(delivered, 100, true).isEmpty());
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmDelivery(delivered, delivery, true));
    }

    @Test
    void restartsQuarantineUncertainTransactionsAndRejectUnknownSchemas() {
        var original = initial(2);
        assertEquals(original, PoweredWorkJournal.restore(original.snapshot()));
        var step = PoweredWorkJournal.prepareStep(original, 7, true).orElseThrow();
        var recovered = PoweredWorkJournal.restore(step.pending().snapshot());
        assertEquals(PoweredWorkJournal.Phase.QUARANTINED, recovered.phase());
        assertEquals(step.pending().revision(), recovered.revision());
        assertTrue(PoweredWorkJournal.prepareStep(recovered, 7, true).isEmpty());
        assertEquals(recovered, PoweredWorkJournal.restore(recovered.snapshot()));

        var complete = PoweredWorkJournal.confirmStep(step.pending(), step, 7);
        var last = PoweredWorkJournal.prepareStep(complete, 7, true).orElseThrow();
        var ready = PoweredWorkJournal.confirmStep(last.pending(), last, 7);
        assertEquals(ready, PoweredWorkJournal.restore(ready.snapshot()));
        var credit = PoweredWorkJournal.prepareDelivery(ready, true).orElseThrow();
        assertEquals(PoweredWorkJournal.Phase.QUARANTINED,
                PoweredWorkJournal.restore(credit.pending().snapshot()).phase());

        var snap = ready.snapshot();
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.restore(
                new PoweredWorkJournal.Snapshot(2, snap.reservationId(), snap.recipeId(),
                        snap.revision(), snap.totalSteps(), snap.completedSteps(), snap.energyPerStep(), snap.phase())));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.restore(
                new PoweredWorkJournal.Snapshot(1, snap.reservationId(), snap.recipeId(),
                        snap.revision(), snap.totalSteps(), snap.completedSteps(), snap.energyPerStep(), "FUTURE_PHASE")));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.restore(
                new PoweredWorkJournal.Snapshot(1, snap.reservationId(), snap.recipeId(),
                        snap.revision(), snap.totalSteps(), snap.completedSteps()-1, snap.energyPerStep(), snap.phase())));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.restore(
                new PoweredWorkJournal.Snapshot(1, "bad-id", snap.recipeId(),
                        snap.revision(), snap.totalSteps(), snap.completedSteps(), snap.energyPerStep(), snap.phase())));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.restore(
                new PoweredWorkJournal.Snapshot(1, snap.reservationId(), "minecraft:stone",
                        snap.revision(), snap.totalSteps(), snap.completedSteps(), snap.energyPerStep(), snap.phase())));
    }

    @Test
    void malformedReservationsAndOverflowFailBeforeStateChange() {
        assertThrows(NullPointerException.class, () -> PoweredWorkJournal.start(null, "slimeworks:recipe", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.start(RESERVATION, "slimeworks:Bad", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.start(RESERVATION, "slimeworks:bad key", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.start(RESERVATION, "slimeworks:", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.start(RESERVATION, "slimeworks:machine", 3, Long.MAX_VALUE));
        var state = initial(1);
        assertThrows(IllegalArgumentException.class, () -> PoweredWorkJournal.prepareStep(state, -1, true));
        assertThrows(IllegalStateException.class, () -> PoweredWorkJournal.quarantine(state));
        var pending = PoweredWorkJournal.prepareStep(state, 7, true).orElseThrow();
        assertEquals(PoweredWorkJournal.Phase.QUARANTINED, PoweredWorkJournal.quarantine(pending.pending()).phase());
        assertThrows(IllegalArgumentException.class, () -> new PoweredWorkJournal.State(
                1, state.reservationId(), state.recipeId(), Long.MAX_VALUE,
                state.cycle(), PoweredWorkJournal.Phase.ACTIVE));
    }

    @Test
    void restoreRejectsUnreachableRevisionsAcrossEveryPhase() {
        var reachable = new ArrayList<PoweredWorkJournal.State>();
        var current = initial(3);
        reachable.add(current);
        for (int i = 0; i < 3; i++) {
            var step = PoweredWorkJournal.prepareStep(current, 7, true).orElseThrow();
            reachable.add(step.pending());
            reachable.add(PoweredWorkJournal.quarantine(step.pending()));
            current = PoweredWorkJournal.confirmStep(step.pending(), step, 7);
            reachable.add(current);
        }
        var delivery = PoweredWorkJournal.prepareDelivery(current, true).orElseThrow();
        reachable.add(delivery.pending());
        reachable.add(PoweredWorkJournal.quarantine(delivery.pending()));
        reachable.add(PoweredWorkJournal.confirmDelivery(delivery.pending(), delivery, true));

        for (var state : reachable) {
            var snapshot = state.snapshot();
            var restored = PoweredWorkJournal.restore(snapshot);
            var expected = switch (state.phase()) {
                case DEBIT_PENDING, CREDIT_PENDING -> PoweredWorkJournal.quarantine(state);
                default -> state;
            };
            assertEquals(expected, restored);
            assertEquals(restored, PoweredWorkJournal.restore(restored.snapshot()));

            for (long invalidRevision : new long[]{-1, 0, snapshot.revision() - 1,
                    snapshot.revision() + 1, Long.MAX_VALUE}) {
                if (invalidRevision == snapshot.revision()) continue;
                var invalid = new PoweredWorkJournal.Snapshot(snapshot.schemaVersion(),
                        snapshot.reservationId(), snapshot.recipeId(), invalidRevision,
                        snapshot.totalSteps(), snapshot.completedSteps(),
                        snapshot.energyPerStep(), snapshot.phase());
                assertThrows(IllegalArgumentException.class,
                        () -> PoweredWorkJournal.restore(invalid),
                        "Accepted unreachable revision for " + snapshot.phase());
            }
        }
    }

    @Test
    void retainedPendingValuesRepeatPureResultsAndNeedOwningStoreCompareAndSwap() {
        var step = PoweredWorkJournal.prepareStep(initial(1), 7, true).orElseThrow();
        var complete = PoweredWorkJournal.confirmStep(step.pending(), step, 7);
        // A saved Java value is not an authoritative read or a single-use token.
        // The storage owner, not this pure protocol, must consume the transition.
        assertEquals(complete, PoweredWorkJournal.confirmStep(step.pending(), step, 7));
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmStep(complete, step, 7));

        var delivery = PoweredWorkJournal.prepareDelivery(complete, true).orElseThrow();
        var delivered = PoweredWorkJournal.confirmDelivery(delivery.pending(), delivery, true);
        assertEquals(delivered,
                PoweredWorkJournal.confirmDelivery(delivery.pending(), delivery, true));
        assertThrows(IllegalStateException.class,
                () -> PoweredWorkJournal.confirmDelivery(delivered, delivery, true));
    }

    @Test
    void largestReachableRevisionKeepsExactLongArithmetic() {
        int total = Integer.MAX_VALUE;
        var almostComplete = PoweredWorkJournal.restore(new PoweredWorkJournal.Snapshot(
                1, RESERVATION.toString(), "slimeworks:machine", 2L * (total - 1),
                total, total - 1, 1, "ACTIVE"));
        var step = PoweredWorkJournal.prepareStep(almostComplete, 1, true).orElseThrow();
        var complete = PoweredWorkJournal.confirmStep(step.pending(), step, 1);
        assertEquals(4_294_967_294L, complete.revision());
        assertEquals(total, complete.cycle().completedSteps());
        assertEquals(complete, PoweredWorkJournal.restore(complete.snapshot()));

        var delivery = PoweredWorkJournal.prepareDelivery(complete, true).orElseThrow();
        assertEquals(4_294_967_295L, delivery.pending().revision());
        assertEquals(4_294_967_295L,
                PoweredWorkJournal.restore(delivery.pending().snapshot()).revision());
        var delivered = PoweredWorkJournal.confirmDelivery(delivery.pending(), delivery, true);
        assertEquals(4_294_967_296L, delivered.revision());
        assertEquals(delivered, PoweredWorkJournal.restore(delivered.snapshot()));
    }

    @Test
    void smallStateSpaceHasExactEnergyProgressAndStrictRestartQuarantine() {
        for (int total = 1; total <= 16; total++) {
            for (int rate = 1; rate <= 8; rate++) {
                var state = PoweredWorkJournal.start(RESERVATION, "slimeworks:machine", total, rate);
                for (int step = 0; step < total; step++) {
                    assertTrue(PoweredWorkJournal.prepareStep(state, rate - 1L, true).isEmpty());
                    var ticket = PoweredWorkJournal.prepareStep(state, rate, true).orElseThrow();
                    assertEquals(rate, ticket.energyDebit());
                    assertEquals(PoweredWorkJournal.Phase.QUARANTINED,
                            PoweredWorkJournal.restore(ticket.pending().snapshot()).phase());
                    state = PoweredWorkJournal.confirmStep(ticket.pending(), ticket, rate);
                    assertEquals(step + 1, state.cycle().completedSteps());
                    assertEquals((step + 1L) * rate, (long) state.cycle().completedSteps() * rate);
                    assertEquals(2L * (step + 1), state.revision());
                }
                assertEquals(PoweredWorkJournal.Phase.OUTPUT_READY, state.phase());
                assertEquals(state, PoweredWorkJournal.restore(state.snapshot()));
            }
        }
    }
}
