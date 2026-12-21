package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.PoweredFurnaceBatch.Action;
import com.wickidcow.slimeworks.PoweredFurnaceBatch.Result;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Debit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Input;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Plan;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergyFurnaceQueueTest {
    @TempDir Path root;
    private final UUID world = UUID.randomUUID();
    private final ArrayDeque<Runnable> reads = new ArrayDeque<>();

    private static <T> T worker(Callable<T> call) throws Exception {
        var task = new FutureTask<>(call);
        Thread.startVirtualThread(task);
        return task.get(5, TimeUnit.SECONDS);
    }

    // Real independent store and pin files. Only physical inventory and authorization are simulated.
    private final class Pair implements SlimeworksEnergyFuel.Owner, ElectricFurnace.Owner {
        final UUID epoch = UUID.randomUUID(), operation = UUID.randomUUID();
        final Node source, load;
        final Input coal;
        final Path checkpoints;
        final SlimeworksEnergyPins pins;
        Debit saved;
        Credit credit;
        SlimeworksEnergyRoster reserved, paid;
        byte[] original;
        int burned = 1, completed;
        Result result;

        Pair(int x) throws Exception {
            source = new Node(UUID.randomUUID(), world, x, 64, 4, Kind.GENERATOR, 0, 20, 0, 5, 0, 0);
            load = new Node(UUID.randomUUID(), world, x + 1, 64, 4, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
            coal = new Input(epoch, source.installation(), 0, 7, 2, "ab".repeat(32), "slimeworks:coal", 10);
            checkpoints = Files.createDirectory(root.resolve(epoch.toString()));
            pins = new SlimeworksEnergyPins(root.resolve("pins-" + epoch), Thread.currentThread());
        }

        private SlimeworksEnergyTickJournal.State state() {
            return SlimeworksEnergyTickJournal.initialize(epoch,
                    SlimeworksEnergyTopology.discover(Position.of(source), this));
        }

        Credit expected() {
            return Credit.forDebit(new Debit(new Plan(state(), operation, 8, coal), 8, 1, coal.unitSha256()));
        }

        @Override public long revision() { return 17; }
        @Override public Probe probe(Position p) {
            if (Position.of(source).equals(p)) return Probe.node(source);
            if (Position.of(load).equals(p)) return Probe.node(load);
            return Probe.empty();
        }
        @Override public Input fuel(UUID generator) { return saved == null ? coal : null; }
        @Override public Debit compareAndDebit(SlimeworksEnergyStore.DebitPermit permit) {
            assertTrue(permit.claim());
            return saved = new Debit(permit.plan(), 8, 1, coal.unitSha256());
        }
        @Override public Debit savedDebit(UUID generator, int slot) {
            return generator.equals(source.installation()) && slot == 0 ? saved : null;
        }
        @Override public boolean ready(Node n, ElectricFurnace.Recipe recipe) { return load.equals(n); }
        @Override public boolean seal(Node n, ElectricFurnace.Recipe recipe) { return ready(n, recipe); }
        @Override public boolean sealed(Node n, ElectricFurnace.Recipe recipe) {
            return recipe == ElectricFurnace.Recipe.GLASS && ready(n, recipe);
        }
        @Override public boolean exchange(ElectricFurnace.Permit permit) { return fail("Premature exchange"); }
        @Override public ElectricFurnace.Evidence inspect(Node n, ElectricFurnace.Recipe recipe, String marker) {
            return ElectricFurnace.Evidence.INPUT_PRESENT;
        }

        void pay() throws Exception {
            var before = state();
            worker(() -> pins.provision(List.of(before)));
            try (var index = new SlimeworksEnergyIndex(); var store = SlimeworksEnergyStore.create(checkpoints, before)) {
                var hold = store.reserveFuel(index.prepareFuel(before, operation, 8, coal, this).orElseThrow());
                assertTrue(index.debitFuel(8, hold, this));
                assertEquals(saved, store.recordFuelDebit(hold));
                assertTrue(index.confirmFuelSave(9, hold, this));
                credit = store.recordFuelCredit(hold);
            }
            var receipts = List.<SlimeworksEnergyFuel.Evidence>of(credit);
            var sealed = worker(() -> pins.sealFuel(pins.current(), checkpoints, receipts));
            var posted = worker(() -> pins.postCredit(sealed, checkpoints, receipts, operation));
            try (var index = worker(() -> pins.recoverReviewedFuel(posted, checkpoints, receipts))) {
                var request = index.preparePostedTransfer(1, 9, credit, this).orElseThrow();
                reserved = worker(() -> pins.reservePostedTransfer(request));
                original = Files.readAllBytes(reserved.file());
            }
            try (var index = worker(() -> pins.recoverReviewedFuel(pins.current(), checkpoints, receipts))) {
                var request = index.prepareFurnace(1, credit, ElectricFurnace.Recipe.GLASS, this).orElseThrow();
                paid = worker(() -> pins.debitFurnace(request, root)).pin();
            }
        }

        void interrupt() throws Exception {
            pay();
            var active = pins.directory().resolve("active.pin");
            Files.move(active, pins.directory().resolve("next.pin"));
            Files.write(active, java.util.HexFormat.of().parseHex(reserved.sha256()));
            Files.move(paid.file(), pins.directory().resolve("next.swr"));
            Files.write(reserved.file(), original);
        }

        ElectricFurnace.SavedOrder capture() {
            assertSame(pins.owner(), Thread.currentThread());
            return ElectricFurnace.capture(credit, load.installation(), reserved.sha256(), recipe -> this);
        }

        boolean restore(SlimeworksEnergyFurnaceQueue queue, List<SlimeworksEnergyRoster> results) {
            return queue.recover(pins, checkpoints, List.of(credit), credit, root, this::capture, pin -> {
                assertSame(pins.owner(), Thread.currentThread());
                results.add(pin);
            });
        }

        boolean start(SlimeworksEnergyFurnaceQueue queue, List<Integer> turns) {
            return queue.start(pins, checkpoints, List.of(credit), credit, (batch, current) -> {
                assertSame(pins.owner(), Thread.currentThread());
                assertTrue(current.getAsBoolean());
                assertEquals(credit, batch.credit());
                assertEquals(load, batch.load());
                turns.add(source.x());
                var step = batch.next(burned, completed, completed == 0 ? 0 : 4 - completed);
                burned = step.burned();
                completed = step.completed();
                return step;
            }, outcome -> {
                assertNull(result);
                result = outcome;
            });
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"generator", "furnace", "face", "chunk", "world", "expiry", "shutdown"})
    void pendingRepairLosesItsWorkerClaimEvenBeforeAnotherPulse(String event) throws Exception {
        var pair = new Pair(2);
        pair.interrupt();
        var replies = new ArrayList<SlimeworksEnergyRoster>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertFalse(pair.restore(queue, replies));
            assertTrue(queue.enroll(pair.credit));
            assertTrue(pair.restore(queue, replies));
            queue.pulse(0);
            assertEquals(1, reads.size());
            switch (event) {
                case "generator" -> queue.observations.inventoryChanged(Position.of(pair.source));
                case "furnace" -> queue.observations.inventoryChanged(Position.of(pair.load));
                case "face" -> queue.observations.blockChanged(new Position(world, 4, 64, 4));
                case "chunk" -> queue.observations.chunkUnavailable(world, 0, 0);
                case "world" -> queue.observations.worldUnavailable(world);
                case "expiry" -> queue.pulse(600);
                case "shutdown" -> queue.close();
            }
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(605);
            assertTrue(queue.idle());
            if (event.equals("shutdown")) assertTrue(replies.isEmpty());
            else {
                assertEquals(1, replies.size());
                assertNull(replies.getFirst());
            }
            assertArrayEquals(pair.original, Files.readAllBytes(pair.reserved.file()));
            var staged = new SlimeworksEnergyRoster(pair.pins.directory().resolve("next.swr"), pair.paid.sha256());
            assertNotNull(staged.read());
            assertArrayEquals(java.util.HexFormat.of().parseHex(pair.paid.sha256()),
                    Files.readAllBytes(pair.pins.directory().resolve("next.pin")));
            assertEquals(0, pair.completed);
        }
    }

    @Test void rejectedRepairCannotRunLaterEvenIfTheExecutorKeptIt() throws Exception {
        var pair = new Pair(2);
        pair.interrupt();
        var replies = new ArrayList<SlimeworksEnergyRoster>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(task -> {
            reads.add(task);
            throw new java.util.concurrent.RejectedExecutionException();
        })) {
            assertTrue(queue.enroll(pair.credit));
            assertTrue(pair.restore(queue, replies));
            queue.pulse(0);
            assertEquals(1, replies.size());
            assertNull(replies.getFirst());
            worker(() -> { reads.remove().run(); return null; });
            assertArrayEquals(pair.original, Files.readAllBytes(pair.reserved.file()));
            assertTrue(queue.idle());
        }
    }

    @Test void captureIsWatchedAndCannotReenterOrSubstituteAnotherPair() throws Exception {
        var a = new Pair(2);
        var b = new Pair(34);
        a.interrupt();
        b.interrupt();
        var replies = new ArrayList<SlimeworksEnergyRoster>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertFalse(queue.recover(a.pins, a.checkpoints, List.of(a.credit), a.credit, root, b::capture, replies::add));
            assertFalse(queue.recover(a.pins, a.checkpoints, List.of(a.credit), a.credit, root,
                    () -> { throw new IllegalStateException("lost owner"); }, replies::add));
            assertFalse(queue.recover(a.pins, a.checkpoints, List.of(a.credit), a.credit, root, () -> {
                assertFalse(a.restore(queue, replies));
                var order = a.capture();
                queue.observations.chunkUnavailable(world, 0, 0);
                return order;
            }, replies::add));
            assertTrue(queue.idle());
            assertTrue(a.restore(queue, replies));
            assertFalse(a.restore(queue, replies));
            assertFalse(a.start(queue, new ArrayList<>()));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            assertTrue(replies.isEmpty());
            queue.pulse(5);
            assertEquals(List.of(a.paid), replies);
            assertEquals(a.paid, worker(a.pins::current));
            assertEquals(0, a.completed);
            assertArrayEquals(b.original, Files.readAllBytes(b.reserved.file()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"unload", "timeout", "shutdown"})
    void lostPublicationReplyCanBeConfirmedByFreshReviewOnly(String loss) throws Exception {
        var pair = new Pair(2);
        pair.interrupt();
        var replies = new ArrayList<SlimeworksEnergyRoster>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(pair.credit));
            assertTrue(pair.restore(queue, replies));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            assertEquals(pair.paid, worker(pair.pins::current));
            switch (loss) {
                case "unload" -> queue.observations.chunkUnavailable(world, 0, 0);
                case "timeout" -> queue.pulse(600);
                case "shutdown" -> queue.close();
            }
            queue.pulse(605);
            if (loss.equals("shutdown")) assertTrue(replies.isEmpty());
            else {
                assertEquals(1, replies.size());
                assertNull(replies.getFirst());
            }
        }
        var active = pair.pins.directory().resolve("active.pin");
        var pin = Files.readAllBytes(active);
        var roster = Files.readAllBytes(pair.paid.file());
        var proof = Files.readAllBytes(root.resolve(pair.operation + ".sfp"));
        replies.clear();
        try (var restart = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(restart.enroll(pair.credit));
            assertTrue(pair.restore(restart, replies));
            restart.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            assertTrue(replies.isEmpty());
            restart.pulse(5);
            assertEquals(List.of(pair.paid), replies);
            assertTrue(restart.idle());
            assertEquals(0, pair.completed);
            assertNull(pair.result);
            assertArrayEquals(pin, Files.readAllBytes(active));
            assertArrayEquals(roster, Files.readAllBytes(pair.paid.file()));
            assertArrayEquals(proof, Files.readAllBytes(root.resolve(pair.operation + ".sfp")));
            assertEquals(pair.paid, worker(pair.pins::current));
        }
    }

    @Test void revokedCompletedRepairCannotContinueAndIndependentPairCanFinish() throws Exception {
        var a = new Pair(2);
        var b = new Pair(34);
        a.interrupt();
        b.interrupt();
        var replies = new ArrayList<SlimeworksEnergyRoster>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.enroll(b.credit));
            assertTrue(a.restore(queue, replies));
            assertTrue(b.restore(queue, replies));
            queue.pulse(0);
            assertEquals(1, reads.size());
            queue.pulse(5);
            assertEquals(2, reads.size());
            worker(() -> { reads.removeLast().run(); return null; });
            queue.pulse(10);
            assertEquals(List.of(b.paid), replies);
            worker(() -> { reads.remove().run(); return null; });
            queue.observations.inventoryChanged(Position.of(a.load));
            queue.pulse(15);
            assertEquals(2, replies.size());
            assertNull(replies.getLast());
            assertEquals(a.paid, worker(a.pins::current));
            assertEquals(0, a.completed + b.completed);
            assertTrue(queue.idle());
            var turns = new ArrayList<Integer>();
            assertTrue(a.start(queue, turns));
            queue.pulse(20);
            assertTrue(turns.isEmpty());
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(25);
            assertEquals(List.of(2), turns);
        }
    }

    @Test void disjointPairsShareOneSubmissionAndOneFairStepPerPeriodWithoutPoolingFuel() throws Exception {
        var a = new Pair(2);
        var b = new Pair(6);
        a.pay();
        b.pay();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.enroll(b.credit));
            assertTrue(a.start(queue, turns));
            assertTrue(b.start(queue, turns));
            for (long tick = 0; tick < 80 && !queue.idle(); tick += 5) {
                int before = turns.size();
                queue.pulse(tick);
                if (!reads.isEmpty()) {
                    assertEquals(1, reads.size());
                    worker(() -> { reads.remove().run(); return null; });
                }
                queue.pulse(tick);
                queue.pulse(tick + 4);
                assertTrue(turns.size() <= before + 1);
                if (tick < 15) assertFalse(a.start(queue, turns));
            }
            assertTrue(queue.idle());
            assertEquals(List.of(2, 2, 6, 2, 6, 2, 6, 2, 6, 2, 6, 6), turns);
            assertEquals(new Result(Action.IDLE, 2, 4, 0), a.result);
            assertEquals(a.result, b.result);
        }
    }

    @Test void slowReviewCannotStarveAnIndependentPaidPairOrPublishAfterExpiry() throws Exception {
        var a = new Pair(2);
        var b = new Pair(34);
        a.pay();
        b.pay();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.enroll(b.credit));
            assertTrue(a.start(queue, turns));
            assertTrue(b.start(queue, turns));
            queue.pulse(0);
            assertEquals(1, reads.size());
            queue.pulse(5);
            assertEquals(2, reads.size());
            worker(() -> { reads.removeLast().run(); return null; });
            for (int tick = 10; tick <= 35; tick += 5) queue.pulse(tick);
            assertEquals(new Result(Action.IDLE, 2, 4, 0), b.result);
            assertEquals(List.of(34, 34, 34, 34, 34, 34), turns);
            assertNull(a.result);
            queue.pulse(600);
            assertEquals(Result.BLOCKED, a.result);
            assertTrue(queue.idle());
            assertFalse(queue.enroll(new Pair(3).expected()));

            // Retry with identical evidence. The old result must never satisfy this watch.
            a.result = null;
            assertTrue(a.start(queue, turns));
            queue.pulse(605);
            assertEquals(1, reads.size());
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(610);
            assertEquals(6, turns.size());
            assertNull(a.result);
            assertEquals(1, reads.size());
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(615);
            assertEquals(2, turns.getLast());
        }
    }

    @Test void twoConcurrentCompletionsStillUseOneOwnerTurnPerPeriod() throws Exception {
        var a = new Pair(2);
        var b = new Pair(6);
        a.pay();
        b.pay();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.enroll(b.credit));
            assertTrue(a.start(queue, turns));
            assertTrue(b.start(queue, turns));
            queue.pulse(0);
            queue.pulse(5);
            var first = Thread.startVirtualThread(reads.remove());
            var second = Thread.startVirtualThread(reads.remove());
            first.join(5000);
            second.join(5000);
            assertFalse(first.isAlive());
            assertFalse(second.isAlive());
            assertTrue(turns.isEmpty());
            for (int tick = 10; tick <= 65; tick += 5) {
                queue.pulse(tick);
                queue.pulse(tick + 4);
                assertEquals(tick / 5 - 1, turns.size());
            }
            assertEquals(List.of(2, 6, 2, 6, 2, 6, 2, 6, 2, 6, 2, 6), turns);
            assertEquals(new Result(Action.IDLE, 2, 4, 0), a.result);
            assertEquals(a.result, b.result);
            assertTrue(queue.idle());
        }
    }

    @Test void deadlineWinsEvenWhenTheWorkerFinishedBeforeTheLatePulse() throws Exception {
        var a = new Pair(2);
        a.pay();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(a.start(queue, turns));
            queue.pulse(25);
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(625);
            assertEquals(Result.BLOCKED, a.result);
            assertTrue(turns.isEmpty());
            assertTrue(queue.idle());
        }
    }

    @Test void twoStallsBoundWorkerUseEvenThroughUnloadAndRetry() throws Exception {
        var a = new Pair(2);
        var b = new Pair(34);
        var c = new Pair(66);
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            for (var pair : List.of(a, b, c)) {
                pair.credit = pair.expected();
                assertTrue(queue.enroll(pair.credit));
                assertTrue(pair.start(queue, turns));
            }
            queue.pulse(50);
            queue.pulse(55);
            queue.observations.chunkUnavailable(world, 0, 0);
            queue.pulse(60);
            assertEquals(Result.BLOCKED, a.result);
            a.result = null;
            assertTrue(a.start(queue, turns));
            for (int tick = 65; tick <= 645; tick += 5) queue.pulse(tick);
            assertNull(b.result);
            assertNull(c.result);
            queue.pulse(650);
            queue.pulse(655);
            assertEquals(Result.BLOCKED, b.result);
            assertEquals(Result.BLOCKED, c.result);
            assertNull(a.result);
            queue.pulse(665);
            assertEquals(Result.BLOCKED, a.result);
            assertEquals(2, reads.size());
            assertTrue(turns.isEmpty());
            assertTrue(queue.idle());
        }
    }

    @Test void sharedPinOrCheckpointWaitsWithoutBlockingAnUnrelatedReview() throws Exception {
        var a = new Pair(2);
        var b = new Pair(6);
        var c = new Pair(10);
        var d = new Pair(34);
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            for (var pair : List.of(a, b, c, d)) {
                pair.credit = pair.expected();
                assertTrue(queue.enroll(pair.credit));
            }
            assertTrue(a.start(queue, turns));
            var pinAlias = new SlimeworksEnergyPins(a.pins.directory().resolve("."), Thread.currentThread());
            assertTrue(queue.start(pinAlias, b.checkpoints, List.of(b.credit), b.credit,
                    (batch, current) -> fail(), result -> b.result = result));
            assertTrue(queue.start(c.pins, a.checkpoints.resolve("."), List.of(c.credit), c.credit,
                    (batch, current) -> fail(), result -> c.result = result));
            assertTrue(d.start(queue, turns));
            queue.pulse(0);
            queue.pulse(5);
            assertEquals(2, reads.size());
            worker(() -> { reads.removeLast().run(); return null; });
            queue.pulse(10);
            assertEquals(Result.BLOCKED, d.result);
            assertNull(b.result);
            assertNull(c.result);
            assertEquals(1, reads.size());
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(15);
            assertEquals(Result.BLOCKED, a.result);
            assertEquals(1, reads.size());
            queue.pulse(20);
            assertEquals(2, reads.size());
        }
    }

    @Test void waitingUnloadAndLateShutdownReadCannotPublish() throws Exception {
        var a = new Pair(2);
        var b = new Pair(34);
        a.pay();
        b.pay();
        var turns = new ArrayList<Integer>();
        var queue = new SlimeworksEnergyFurnaceQueue(reads::add);
        try (queue) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.enroll(b.credit));
            assertTrue(a.start(queue, turns));
            assertTrue(b.start(queue, turns));
            queue.pulse(0);
            queue.observations.chunkUnavailable(world, 2, 0);
            queue.pulse(500);
            assertEquals(Result.BLOCKED, b.result);
            assertTrue(turns.isEmpty());
            assertEquals(1, reads.size());
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(505);
            assertTrue(reads.isEmpty());
            assertEquals(List.of(2), turns);
            b.result = null;
            assertTrue(b.start(queue, turns));
            queue.pulse(510);
            assertEquals(1, reads.size());
        }
        worker(() -> { reads.remove().run(); return null; });
        queue.pulse(520);
        assertTrue(queue.idle());
        assertNull(a.result);
        assertNull(b.result);
        assertEquals(List.of(2, 2), turns);
    }

    @Test void failedReviewDoesNotReleaseTheGuardOrStopAnotherPaidPair() throws Exception {
        var a = new Pair(2);
        var b = new Pair(6);
        a.credit = a.expected(); // No matching pin or payment on disk.
        b.pay();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.enroll(b.credit));
            assertTrue(a.start(queue, turns));
            assertTrue(b.start(queue, turns));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(5);
            assertEquals(Result.BLOCKED, a.result);
            assertFalse(queue.enroll(new Pair(3).expected()));
            worker(() -> { reads.remove().run(); return null; });
            for (int tick = 10; tick <= 35; tick += 5) queue.pulse(tick);
            assertEquals(List.of(6, 6, 6, 6, 6, 6), turns);
            assertEquals(new Result(Action.IDLE, 2, 4, 0), b.result);
            assertTrue(queue.idle());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"recover", "burn", "smelt", "throw", "unload", "rollback", "nested", "between"})
    void uncertainStockCannotBeReadmittedWithAFreshOwner(String fault) throws Exception {
        var pair = new Pair(2);
        var other = new Pair(6);
        pair.pay();
        other.pay();
        var paid = Files.readAllBytes(pair.paid.file());
        var progress = new PoweredFurnaceBatch.Progress();
        var writes = new ArrayList<Action>();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(pair.credit));
            assertTrue(queue.enroll(other.credit));
            assertTrue(queue.start(pair.pins, pair.checkpoints, List.of(pair.credit), pair.credit, (batch, current) -> {
                int completed = switch (fault) {
                    case "recover" -> 0;
                    case "burn" -> 2;
                    default -> 1;
                };
                // Rollback presents the old, internally valid stock on the second visit.
                return progress.advance(batch, 1, completed, completed == 0 ? 0 : 1, (step, left) -> {
                    assertTrue(current.getAsBoolean());
                    writes.add(step.action());
                    if (fault.equals("throw")) throw new IllegalStateException("lost acknowledgement");
                    if (fault.equals("nested")) {
                        queue.pulse(10);
                        assertTrue(current.getAsBoolean(), "nested pulse retired a pending write");
                    }
                    if (fault.equals("unload")) queue.observations.chunkUnavailable(world, 0, 0);
                    return fault.equals("unload") || fault.equals("rollback") || fault.equals("between");
                });
            }, result -> {
                assertEquals(Result.BLOCKED, result);
                pair.result = result;
                assertFalse(pair.start(queue, turns), "fresh reader admitted inside completion");
            }));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(5);
            if (fault.equals("between")) {
                assertNull(pair.result);
                queue.observations.chunkUnavailable(world, 0, 0);
            }
            queue.pulse(10);
            assertEquals(Result.BLOCKED, pair.result);
            var expected = switch (fault) {
                case "recover" -> Action.RECOVER;
                case "burn" -> Action.BURN;
                default -> Action.SMELT;
            };
            assertEquals(List.of(expected), writes);
            assertFalse(pair.start(queue, turns));
            assertFalse(queue.recover(pair.pins, pair.checkpoints, List.of(pair.credit), pair.credit,
                    root, () -> fail("recaptured uncertain stock"), pin -> fail("repaired uncertain stock")));
            assertFalse(queue.enroll(pair.credit));
            assertTrue(queue.idle());
            assertTrue(reads.isEmpty());
            assertTrue(other.start(queue, turns));
            queue.pulse(15);
            worker(() -> { reads.remove().run(); return null; });
            for (int tick = 20; tick <= 45; tick += 5) queue.pulse(tick);
            assertEquals(new Result(Action.IDLE, 2, 4, 0), other.result);
            assertEquals(List.of(6, 6, 6, 6, 6, 6), turns);
            assertArrayEquals(paid, Files.readAllBytes(pair.paid.file()));
        }
    }

    @Test void refusalBeforeAWriteAndCleanIdleAllowFreshReviews() throws Exception {
        var pair = new Pair(2);
        pair.pay();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(pair.credit));
            for (int tick : List.of(0, 10, 20)) {
                var expected = tick == 0 ? Result.BLOCKED : new Result(Action.IDLE, 1, 1, 5);
                pair.result = null;
                assertTrue(queue.start(pair.pins, pair.checkpoints, List.of(pair.credit), pair.credit,
                        (batch, current) -> tick == 0 ? Result.BLOCKED : batch.next(1, 1, 0),
                        result -> pair.result = result));
                queue.pulse(tick);
                worker(() -> { reads.remove().run(); return null; });
                queue.pulse(tick + 5);
                assertEquals(expected, pair.result);
                assertTrue(queue.idle());
            }
        }
    }

    @Test void revokeWhileAdvancingInvalidatesTheLiveClaimAndDoesNotRepeatIt() throws Exception {
        var a = new Pair(2);
        a.pay();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.start(a.pins, a.checkpoints, List.of(a.credit), a.credit, (batch, current) -> {
                assertTrue(current.getAsBoolean());
                assertFalse(a.start(queue, new ArrayList<>()));
                queue.observations.blockChanged(Position.of(a.load));
                assertFalse(current.getAsBoolean());
                return batch.next(1, 0, 0);
            }, outcome -> a.result = outcome));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(5);
            assertEquals(Result.BLOCKED, a.result);
            assertTrue(queue.idle());
        }
    }

    @Test void enrollmentRejectsSharedFacesAndOverCapacityWithoutDisplacingOwners() throws Exception {
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            var first = new Pair(2).expected();
            assertTrue(queue.enroll(first));
            assertFalse(queue.enroll(first));
            assertFalse(queue.enroll(new Pair(3).expected()));
            assertFalse(queue.enroll(new Pair(4).expected()));
            assertTrue(queue.enroll(new Pair(5).expected()));
            assertTrue(queue.enroll(new Pair(8).expected()));
            assertTrue(queue.enroll(new Pair(11).expected()));
            assertFalse(queue.enroll(new Pair(18).expected()));
        }
    }
}
