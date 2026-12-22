package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.CoexistenceTransfer.Result;
import com.wickidcow.slimeworks.CoexistenceTransfer.Route;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.wickidcow.slimeworks.CoexistenceTransfer.Result.*;
import static java.nio.file.StandardOpenOption.WRITE;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceTransferJournalTest {
    @TempDir Path folder;
    private final Thread owner = Thread.currentThread();

    private static CoexistenceTransfer transfer(boolean deposit) {
        var route = new Route(UUID.randomUUID(), UUID.randomUUID(), 15, 108, 8, 1,
                UUID.randomUUID(), 7, "dedicated", deposit);
        return new CoexistenceTransfer(route, new byte[]{8, 11}, new byte[]{1}, new byte[]{2});
    }

    private static <T> T worker(Callable<T> job) throws Exception {
        var task = new FutureTask<>(job);
        Thread.ofPlatform().start(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private CoexistenceTransferJournal prepare() throws IOException {
        return CoexistenceTransferJournal.prepare(folder, owner, transfer(false));
    }

    private CoexistenceTransferJournal open() throws IOException {
        return CoexistenceTransferJournal.open(folder, owner);
    }

    private Path intent() { return folder.resolve("transfer.intent"); }
    private Path claim() { return folder.resolve("transfer.claim"); }

    private record Site(UUID operation, UUID world, UUID player) {
        CoexistenceTransfer view(int slot, boolean deposit, String arrival) {
            var route = new Route(operation, world, 15, 108, 8, slot, player, 7, arrival, deposit);
            // Both target slots look empty. Only the slot bound by the intent can match.
            return new CoexistenceTransfer(route, new byte[]{8, 11}, new byte[]{1}, new byte[]{2});
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void identifiesEitherSlotFromTheIntentEvenWhenBothOwnersAreEmpty(boolean deposit) throws Exception {
        for (int slot : new int[]{1, 8}) {
            var site = new Site(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            var root = Files.createDirectory(folder.resolve("slot-" + slot));
            worker(() -> CoexistenceTransferJournal.prepare(root, owner, site.view(slot, deposit, "dedicated")));
            var saved = worker(() -> CoexistenceTransferJournal.open(root, owner));
            assertEquals(deposit, saved.deposit());
            var first = site.view(1, saved.deposit(), "dedicated");
            var last = site.view(8, saved.deposit(), "dedicated");
            assertEquals(slot, saved.resolveSlot(first, last).orElseThrow());
            assertFalse(saved.decided());
            assertFalse(Files.exists(root.resolve("transfer.claim")));
            var current = slot == 1 ? first : last;
            assertEquals(RETURN_ESCROW, current.review(saved.commitment(),
                    current.stamp(true, deposit), null, current.stamp(false, !deposit), null));
            worker(() -> saved.claim(RETURN_ESCROW));
            var decided = worker(() -> CoexistenceTransferJournal.open(root, owner));
            assertEquals(slot, decided.resolveSlot(first, last).orElseThrow());
            assertEquals(QUARANTINE, decided.allow(RETURN_ESCROW));
            assertEquals(QUARANTINE, consume(decided, current, RETURN_ESCROW));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsIncompleteOrUnrelatedViewsWithoutSpendingTheIntent(boolean deposit) throws Exception {
        var site = new Site(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var first = site.view(1, deposit, "dedicated");
        var last = site.view(8, deposit, "dedicated");
        var saved = worker(() -> CoexistenceTransferJournal.prepare(folder, owner, first));
        byte[] original = Files.readAllBytes(intent());
        assertTrue(worker(() -> saved.resolveSlot(first, last)).isEmpty());
        assertTrue(saved.resolveSlot(first, null).isEmpty());
        assertTrue(saved.resolveSlot(null, last).isEmpty());
        assertTrue(saved.resolveSlot(last, first).isEmpty());
        assertTrue(saved.resolveSlot(first, first).isEmpty());
        var unrelated = new Site(UUID.randomUUID(), site.world(), site.player());
        assertTrue(saved.resolveSlot(first, unrelated.view(8, deposit, "dedicated")).isEmpty());
        assertTrue(saved.resolveSlot(first, site.view(8, !deposit, "dedicated")).isEmpty());
        assertTrue(saved.resolveSlot(site.view(1, deposit, "other profile"), last).isEmpty());
        var moved = new Site(site.operation(), UUID.randomUUID(), site.player());
        assertTrue(saved.resolveSlot(moved.view(1, deposit, "dedicated"), moved.view(8, deposit, "dedicated")).isEmpty());
        var stranger = new Site(site.operation(), site.world(), UUID.randomUUID());
        assertTrue(saved.resolveSlot(stranger.view(1, deposit, "dedicated"), last).isEmpty());
        assertTrue(saved.resolveSlot(first, site.view(6, deposit, "dedicated")).isEmpty());
        assertArrayEquals(original, Files.readAllBytes(intent()));
        assertFalse(Files.exists(claim()));
    }

    @Test
    void diskOperationsRejectTheOwnerThread() throws Exception {
        assertThrows(IllegalStateException.class, this::prepare);
        assertFalse(Files.exists(intent()));
        var journal = worker(this::prepare);
        assertThrows(IllegalStateException.class, this::open);
        assertThrows(IllegalStateException.class, journal::check);
        assertThrows(IllegalStateException.class, () -> journal.claim(COMMITTED));
        assertFalse(Files.exists(claim()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyTheChosenAlignedStateCanPassOnLaterBoots(boolean deposit) throws Exception {
        worker(() -> {
            for (var result : new Result[]{COMMITTED, UNCHANGED, CLEAR_STALE_SLOT, RETURN_ESCROW}) {
                var root = Files.createDirectory(folder.resolve(result.name()));
                var tx = transfer(deposit);
                CoexistenceTransferJournal.prepare(root, owner, tx);
                var restored = CoexistenceTransferJournal.open(root, owner);
                assertEquals(tx.operation(), restored.operation());
                assertEquals(tx.commitment(), restored.commitment());
                assertFalse(restored.decided());
                assertEquals(result, restored.allow(result));
                var chosen = restored.claim(result);
                assertTrue(chosen.decided());
                assertThrows(IOException.class, restored::check);
                assertThrows(IOException.class, () -> restored.claim(result));
                var next = CoexistenceTransferJournal.open(root, owner);
                next.check();
                boolean after = result == COMMITTED || (deposit ? result == RETURN_ESCROW : result == CLEAR_STALE_SLOT);
                var expected = after ? COMMITTED : UNCHANGED;
                for (var observed : Result.values()) {
                    assertEquals(observed == expected ? expected : QUARANTINE, next.allow(observed));
                    assertThrows(IOException.class, () -> next.claim(observed));
                }
                assertEquals(QUARANTINE, next.allow(null));
            }
            return null;
        });
    }

    private static Result consume(CoexistenceTransferJournal journal, CoexistenceTransfer tx, Result action) {
        boolean occupied = action == CLEAR_STALE_SLOT;
        boolean after = occupied != tx.deposit();
        byte[] stock = occupied ? new byte[]{8, 11} : null;
        return journal.consumeCorrection(tx, tx.stamp(true, after), stock, tx.stamp(false, !after), stock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyTheClaimWinnerCanUseTheExactSplitOnce(boolean deposit) throws Exception {
        for (var action : new Result[]{CLEAR_STALE_SLOT, RETURN_ESCROW, COMMITTED, UNCHANGED}) {
            var root = Files.createDirectory(folder.resolve(action.name()));
            var tx = transfer(deposit);
            var initial = worker(() -> CoexistenceTransferJournal.prepare(root, owner, tx));
            var claimed = worker(() -> initial.claim(action));
            var reopened = worker(() -> CoexistenceTransferJournal.open(root, owner));
            var split = action == CLEAR_STALE_SLOT || action == RETURN_ESCROW ? action
                    : (action == COMMITTED) == deposit ? RETURN_ESCROW : CLEAR_STALE_SLOT;
            assertEquals(QUARANTINE, consume(initial, tx, split));
            assertEquals(QUARANTINE, consume(reopened, tx, split));
            assertEquals(action == split ? split : QUARANTINE, consume(claimed, tx, split));
            assertEquals(QUARANTINE, consume(claimed, tx, split));
            assertEquals(QUARANTINE, claimed.allow(split));
            worker(() -> { claimed.check(); return null; });
        }
    }

    private enum Conflict { THREAD, MISSING, ROUTE, PROFILE, TRAY, HELD, SLOT, STAMP, OPPOSITE }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aFailedLastComparisonCannotBeRetriedAfterRestoringTheOldView(boolean deposit) throws Exception {
        var route = new Route(UUID.randomUUID(), UUID.randomUUID(), 15, 108, 8, 1,
                UUID.randomUUID(), 7, "dedicated", deposit);
        byte[] stack = {8, 11}, bag = {1}, tray = {2}, changed = {8, 12};
        var tx = new CoexistenceTransfer(route, stack, bag, tray);
        for (var action : new Result[]{CLEAR_STALE_SLOT, RETURN_ESCROW}) {
            boolean occupied = action == CLEAR_STALE_SLOT;
            var held = occupied ? stack : null;
            var playerStamp = tx.stamp(true, occupied != deposit);
            var tileStamp = tx.stamp(false, occupied == deposit);
            for (var fault : Conflict.values()) {
                var root = Files.createDirectory(folder.resolve(action.name() + fault));
                var journal = worker(() -> CoexistenceTransferJournal.prepare(root, owner, tx).claim(action));
                var result = switch (fault) {
                    case THREAD -> worker(() -> consume(journal, tx, action));
                    case MISSING -> journal.consumeCorrection(null, playerStamp, held, tileStamp, held);
                    case ROUTE -> consume(journal, transfer(deposit), action);
                    case PROFILE -> consume(journal, new CoexistenceTransfer(route, stack, changed, tray), action);
                    case TRAY -> consume(journal, new CoexistenceTransfer(route, stack, bag, changed), action);
                    case HELD -> journal.consumeCorrection(tx, playerStamp, changed, tileStamp, held);
                    case SLOT -> journal.consumeCorrection(tx, playerStamp, held, tileStamp, changed);
                    case STAMP -> journal.consumeCorrection(tx, playerStamp, held, null, held);
                    case OPPOSITE -> consume(journal, tx, occupied ? RETURN_ESCROW : CLEAR_STALE_SLOT);
                };
                assertEquals(QUARANTINE, result, fault.name());
                assertEquals(QUARANTINE, consume(journal, tx, action), fault.name());
                assertEquals(QUARANTINE, consume(worker(() -> CoexistenceTransferJournal.open(root, owner)), tx, action));
            }
        }
    }

    @Test
    void unconfirmedEvidenceNeverCreatesOrReplacesAuthority() throws Exception {
        worker(() -> {
            assertThrows(IOException.class, this::open);
            var journal = prepare();
            byte[] original = Files.readAllBytes(intent());
            assertThrows(IOException.class, this::prepare);
            assertThrows(IOException.class, () -> journal.claim(QUARANTINE));
            assertThrows(IOException.class, () -> journal.claim(null));
            assertArrayEquals(original, Files.readAllBytes(intent()));
            assertFalse(Files.exists(claim()));
            return null;
        });
    }

    @Test
    void simultaneousWorkersCanOnlySpendOneClaim() throws Exception {
        worker(this::prepare);
        var barrier = new CyclicBarrier(2);
        Callable<Boolean> attempt = () -> {
            var journal = open();
            barrier.await(5, TimeUnit.SECONDS);
            try {
                return journal.claim(RETURN_ESCROW).decided();
            } catch (IOException rejected) {
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(attempt);
            var b = pool.submit(attempt);
            assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }
        assertEquals(UNCHANGED, worker(this::open).allow(UNCHANGED));
        assertArrayEquals(Files.readAllBytes(intent()), Files.readAllBytes(claim()));
    }

    @Test
    void busyIntentAfterReservationLeavesAnUnspendablePair() throws Exception {
        worker(() -> {
            var journal = prepare();
            var before = Files.readAllBytes(intent());
            try (var file = FileChannel.open(intent(), WRITE); var lock = file.lock()) {
                assertThrows(IOException.class, () -> journal.claim(CLEAR_STALE_SLOT));
            }
            assertArrayEquals(before, Files.readAllBytes(intent()));
            assertTrue(Files.exists(claim()));
            assertThrows(IOException.class, this::open);
            assertThrows(IOException.class, () -> journal.claim(CLEAR_STALE_SLOT));
            assertThrows(IOException.class, this::prepare);
            return null;
        });
    }

    @Test
    void tornAppendRollbackOrMissingCopyCannotAuthorizeReplay() throws Exception {
        worker(() -> {
            var journal = prepare();
            var original = Files.readAllBytes(intent());
            journal.claim(COMMITTED);
            var complete = Files.readAllBytes(intent());
            for (var path : new Path[]{intent(), claim()}) {
                for (int n = 0; n < complete.length; n++) {
                    Files.write(path, Arrays.copyOf(complete, n));
                    assertThrows(IOException.class, this::open);
                }
                Files.write(path, Arrays.copyOf(complete, complete.length + 1));
                assertThrows(IOException.class, this::open);
                Files.delete(path);
                assertThrows(IOException.class, this::open);
                assertThrows(IOException.class, this::prepare);
                Files.write(path, complete);
            }
            Files.write(intent(), original);
            assertThrows(IOException.class, () -> journal.claim(COMMITTED));
            return null;
        });
    }

    @Test
    void matchingButCorruptedRecordsAreRejected() throws Exception {
        worker(() -> {
            var journal = prepare();
            var original = Files.readAllBytes(intent());
            for (int n = 0; n < original.length; n++) {
                var copy = original.clone();
                copy[n] ^= 1;
                Files.write(intent(), copy);
                assertThrows(IOException.class, this::open);
            }
            Files.write(intent(), original);
            journal.claim(UNCHANGED);
            var complete = Files.readAllBytes(intent());
            for (int n = original.length; n < complete.length; n++) {
                var copy = complete.clone();
                copy[n] ^= 1;
                Files.write(intent(), copy);
                Files.write(claim(), copy);
                assertThrows(IOException.class, this::open);
            }
            return null;
        });
    }

    @Test
    void validForeignIntentCannotBeSpentByAStaleWorker() throws Exception {
        worker(() -> {
            var journal = prepare();
            var root = Files.createDirectory(folder.resolve("other"));
            var other = CoexistenceTransferJournal.prepare(root, owner, transfer(false));
            Files.write(intent(), Files.readAllBytes(root.resolve("transfer.intent")));
            assertThrows(IOException.class, () -> journal.claim(CLEAR_STALE_SLOT));
            assertEquals(other.operation(), open().operation());
            assertFalse(Files.exists(claim()));
            return null;
        });
    }

    @Test
    void linkedCopiesDoNotProveIndependentWrites() throws Exception {
        worker(() -> {
            prepare().claim(RETURN_ESCROW);
            Files.delete(claim());
            Files.createSymbolicLink(claim(), intent());
            assertThrows(IOException.class, this::open);
            Files.delete(claim());
            Files.createLink(claim(), intent());
            assertThrows(IOException.class, this::open);
            return null;
        });
    }
}
