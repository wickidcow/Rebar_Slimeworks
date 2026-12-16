package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.wickidcow.slimeworks.CargoIntentLedger.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class CargoIntentLedgerTest {
    private final UUID world = UUID.randomUUID();
    private final CargoIntentJournal.Owner a = owner(1), b = owner(2), c = owner(3), d = owner(4);

    private CargoIntentJournal.Owner owner(int x) {
        return new CargoIntentJournal.Owner(world, x, 64, 0, UUID.randomUUID());
    }

    private CargoIntentJournal.State plan(CargoIntentJournal.Owner from, CargoIntentJournal.Owner to) {
        return CargoIntentJournal.prepare(UUID.randomUUID(), from, to, new byte[32], 3);
    }

    private CargoIntentJournal.Observation observation(CargoIntentJournal.State p, boolean exact) {
        return new CargoIntentJournal.Observation(p.transaction(), p.source().installation(),
                p.destination().installation(), p.planSha256(), p.amount(), exact, exact, exact);
    }

    @Test
    void eitherEndpointRoleAndReplacementPositionConflictWithoutPartialClaim() {
        var ledger = new CargoIntentLedger(8);
        var first = plan(a, b);
        assertEquals(APPLIED, ledger.reserve(first));
        assertEquals(CONFLICT, ledger.reserve(plan(c, a)));
        assertEquals(CONFLICT, ledger.reserve(plan(b, d)));
        assertEquals(CONFLICT, ledger.reserve(plan(owner(1), d)));
        var relocated = new CargoIntentJournal.Owner(world, 5, 64, 0, b.installation());
        assertEquals(CONFLICT, ledger.reserve(plan(relocated, d)));
        assertEquals(APPLIED, ledger.reserve(plan(c, d)));
    }

    @Test
    void completeStateCasRejectsStaleOrAlteredTicketAndRetainsTombstone() {
        var ledger = new CargoIntentLedger(4);
        var p = plan(a, b);
        assertEquals(APPLIED, ledger.reserve(p));
        var altered = CargoIntentJournal.prepare(p.transaction(), a, b, new byte[32], 4);
        assertEquals(STALE, ledger.begin(altered));
        assertEquals(p, ledger.inspect(p.transaction()));
        assertEquals(APPLIED, ledger.begin(p));
        assertEquals(STALE, ledger.begin(p));
        assertEquals(STALE, ledger.abort(p));
        var ticket = CargoIntentJournal.begin(p);
        var pending = ticket.pending();
        assertEquals(INVALID, ledger.settle(pending, CargoIntentJournal.begin(plan(a,b)), observation(p,true)));
        assertEquals(pending, ledger.inspect(p.transaction()));
        assertEquals(APPLIED, ledger.settle(pending, ticket, observation(p,true)));
        assertEquals(STALE, ledger.settle(pending, ticket, observation(p,true)));
        assertEquals(CargoIntentJournal.Phase.DELIVERED, ledger.inspect(p.transaction()).phase());
        assertEquals(CONFLICT, ledger.reserve(p));
        assertEquals(APPLIED, ledger.reserve(plan(b,a)));
    }

    @Test
    void quarantineRetainsBothClaimsAndCannotBeAbortedOrReplayed() {
        var ledger = new CargoIntentLedger(8);
        var p = plan(a,b);
        var ticket = CargoIntentJournal.begin(p);
        assertEquals(APPLIED, ledger.reserve(p));
        assertEquals(APPLIED, ledger.begin(p));
        assertEquals(APPLIED, ledger.settle(ticket.pending(), ticket, observation(p,false)));
        var stopped = ledger.inspect(p.transaction());
        assertEquals(CargoIntentJournal.Phase.QUARANTINED, stopped.phase());
        assertEquals(CONFLICT, ledger.reserve(plan(c,a)));
        assertEquals(CONFLICT, ledger.reserve(plan(b,d)));
        assertEquals(INVALID, ledger.abort(stopped));
        assertEquals(STALE, ledger.settle(ticket.pending(), ticket, observation(p,true)));
        assertEquals(APPLIED, ledger.reserve(plan(c,d)));
    }

    @Test
    void abortReleasesClaimsButNeverReusesTransactionOrEvictsTombstones() {
        assertThrows(IllegalArgumentException.class, () -> new CargoIntentLedger(0));
        assertThrows(IllegalArgumentException.class, () -> new CargoIntentLedger(1025));
        var ledger = new CargoIntentLedger(2);
        var p = plan(a,b);
        assertEquals(APPLIED, ledger.reserve(p));
        assertEquals(APPLIED, ledger.abort(p));
        assertEquals(STALE, ledger.abort(p));
        assertEquals(CONFLICT, ledger.reserve(p));
        var next = plan(a,b);
        assertEquals(APPLIED, ledger.reserve(next));
        assertEquals(APPLIED, ledger.abort(next));
        var rejected = plan(c,d);
        assertEquals(CAPACITY, ledger.reserve(rejected));
        assertNull(ledger.inspect(rejected.transaction()));
        assertEquals(CargoIntentJournal.Phase.ABORTED, ledger.inspect(p.transaction()).phase());
    }

    @Test
    void simultaneousOppositeDirectionClaimsHaveExactlyOneWinner() throws Exception {
        var ledger = new CargoIntentLedger(8);
        var forward = plan(a,b);
        var reverse = plan(b,a);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> { start.await(); return ledger.reserve(forward); });
            var second = pool.submit(() -> { start.await(); return ledger.reserve(reverse); });
            start.countDown();
            var x = first.get(5, TimeUnit.SECONDS);
            var y = second.get(5, TimeUnit.SECONDS);
            assertTrue((x == APPLIED && y == CONFLICT) || (y == APPLIED && x == CONFLICT));
            var winner = x == APPLIED ? forward : reverse;
            var loser = x == APPLIED ? reverse : forward;
            assertNull(ledger.inspect(loser.transaction()));
            assertEquals(APPLIED, ledger.abort(winner));
            assertEquals(APPLIED, ledger.reserve(loser));
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void restartRebuildsBothClaimsAndQuarantinesPendingWithoutImplicitRefund() {
        var first = plan(a, b);
        var next = plan(c, d);
        var pending = CargoIntentJournal.begin(first).pending();
        var stopped = CargoIntentLedger.restoreStopped(5, java.util.List.of(pending, next));
        assertEquals(CargoIntentJournal.Phase.QUARANTINED,
                stopped.inspect(first.transaction()).phase());
        assertEquals(next, stopped.inspect(next.transaction()));
        assertEquals(CONFLICT, stopped.reserve(plan(b, d)));
        assertEquals(CONFLICT, stopped.reserve(plan(owner(1), owner(4))));
        assertEquals(STALE, stopped.settle(pending, CargoIntentJournal.begin(first),
                observation(first, true)));
        assertEquals(CargoIntentJournal.Phase.QUARANTINED,
                stopped.inspect(first.transaction()).phase());

        // A live staged clone must NOT perform restart quarantine while
        // applying a new in-memory proposal before an fsynced checkpoint.
        var active = new CargoIntentLedger(5);
        assertEquals(APPLIED, active.reserve(first));
        assertEquals(APPLIED, active.begin(first));
        assertEquals(pending, active.copyActive().inspect(first.transaction()));
    }

    @Test
    void corruptRecoveredOwnershipAndTransactionIdsAreNotPartiallyAdopted() {
        var aToB = plan(a,b);
        var cToD = plan(c,d);
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentLedger.restoreStopped(4, java.util.List.of(aToB,aToB)));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentLedger.restoreStopped(4, java.util.List.of(aToB,plan(b,c))));
        var movedInstallation = new CargoIntentJournal.Owner(world, 9,64,0, b.installation());
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentLedger.restoreStopped(4, java.util.List.of(aToB,plan(movedInstallation,d))));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentLedger.restoreStopped(1, java.util.List.of(aToB,cToD)));
        assertThrows(IllegalArgumentException.class,
                () -> CargoIntentLedger.restoreStopped(4, null));
        assertEquals(java.util.List.of(), CargoIntentLedger.restoreStopped(4,
                java.util.List.of()).snapshot());

        var completed = CargoIntentJournal.abortUnstarted(aToB);
        var restored = CargoIntentLedger.restoreStopped(2, java.util.List.of(completed,cToD));
        assertEquals(CargoIntentJournal.Phase.ABORTED, restored.inspect(aToB.transaction()).phase());
        assertEquals(CONFLICT, restored.reserve(aToB));
        assertEquals(CONFLICT, restored.reserve(plan(c,a)));
        assertEquals(2, restored.snapshot().size());
    }

}
