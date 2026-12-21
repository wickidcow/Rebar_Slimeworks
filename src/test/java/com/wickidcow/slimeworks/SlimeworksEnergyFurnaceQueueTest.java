package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.PoweredFurnaceBatch.Action;
import com.wickidcow.slimeworks.PoweredFurnaceBatch.Result;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Debit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Input;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Plan;
import com.wickidcow.slimeworks.SlimeworksEnergyFurnaceJournal.Expected;
import com.wickidcow.slimeworks.SlimeworksEnergyFurnaceJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyFurnaceQueue.Layout;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyPins.FurnaceRestart;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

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
        final UUID epoch = UUID.randomUUID(), operation;
        final Node source, load;
        final Input coal;
        final Path checkpoints;
        final SlimeworksEnergyPins pins;
        ElectricFurnace.Recipe seal = ElectricFurnace.Recipe.GLASS;
        Debit saved;
        Credit credit;
        SlimeworksEnergyRoster reserved, paid;
        byte[] original;
        int burned = 1, completed;
        Result result;

        Pair(int x) throws Exception {
            this(x, UUID.randomUUID(), UUID.randomUUID());
        }

        Pair(int x, UUID operation, UUID generator) throws Exception {
            this.operation = operation;
            source = new Node(generator, world, x, 64, 4, Kind.GENERATOR, 0, 20, 0, 5, 0, 0);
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
            return recipe == seal && ready(n, recipe);
        }
        @Override public boolean exchange(ElectricFurnace.Permit permit) { return fail("Premature exchange"); }
        @Override public ElectricFurnace.Evidence inspect(Node n, ElectricFurnace.Recipe recipe, String marker) {
            return ElectricFurnace.Evidence.INPUT_PRESENT;
        }

        void reserveTransfer() throws Exception {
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
        }

        void pay() throws Exception {
            reserveTransfer();
            finishPayment();
        }

        SlimeworksEnergyPins.FurnaceHold hold(ElectricFurnace.Recipe recipe) throws Exception {
            return worker(() -> pins.furnaceHold(checkpoints, epoch, reserved.sha256(), root, recipe));
        }

        SlimeworksEnergyIndex paymentIndex() throws Exception {
            return worker(() -> pins.recoverReviewedFuel(pins.current(), checkpoints, List.of(credit)));
        }

        void finishPayment() throws Exception {
            try (var index = paymentIndex()) {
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

    private Layout layout(int x) {
        return new Layout(new Position(world, x, 64, 4), new Position(world, x + 1, 64, 4));
    }

    @Test
    void preloadedAddressesDenyWorkAndShareTheFourPairBudget() throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var hold = worker(() -> pair.pins.furnaceHold(pair.checkpoints, pair.epoch, pair.reserved.sha256(), root, null));
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            assertFalse(queue.canSubmit(pair.credit));
            assertFalse(pair.start(queue, new ArrayList<>()));
            assertFalse(pair.restore(queue, new ArrayList<>()));
            queue.pulse(0);
            assertTrue(reads.isEmpty());
            assertTrue(queue.idle());
            assertFalse(queue.reserve(layout(2)));
            assertFalse(queue.reserve(new Layout(Position.of(pair.load), Position.of(pair.source))));
            assertFalse(queue.reserve(layout(1)));
            assertFalse(queue.reserve(layout(4)));
            assertFalse(queue.enroll(new Pair(4).expected()));
            assertTrue(queue.enroll(new Pair(5).expected()));
            assertFalse(queue.reserve(layout(7)));
            assertTrue(queue.reserve(layout(8)));
            assertTrue(queue.reserve(layout(11)));
            assertFalse(queue.reserve(layout(18)));
            assertFalse(queue.enroll(new Pair(18).expected()));
            assertFalse(queue.enroll(pair.credit));
            assertTrue(queue.resume(pair.credit, hold, pair.reserved::sha256, pair));
            assertTrue(queue.canSubmit(pair.credit));
            assertFalse(worker(() -> queue.canSubmit(pair.credit)));
            assertFalse(queue.enroll(pair.credit));
            assertFalse(queue.reserve(layout(18)));
            pair.finishPayment();
            assertTrue(pair.start(queue, new ArrayList<>()));
        }
    }

    @Test
    void onlyAnExactLiveMatchCanLiftStartupDenial() throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var pin = pair.reserved.sha256();
        var hold = worker(() -> pair.pins.furnaceHold(pair.checkpoints, pair.epoch, pin, root, null));
        var replacement = new Pair(2);
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertFalse(queue.resume(pair.credit, hold, () -> fail("Unexpected physical review"), pair));
            assertTrue(queue.reserve(layout(2)));
            assertFalse(worker(() -> queue.resume(pair.credit, hold, () -> pin, pair)));
            assertFalse(queue.resume(pair.credit, null, () -> pin, pair));
            assertFalse(queue.resume(pair.credit, hold, () -> null, pair));
            assertFalse(queue.resume(replacement.expected(), hold, () -> pin, replacement));
            assertFalse(queue.resume(pair.credit, hold, () -> pin, replacement));
            var debit = pair.saved;
            pair.saved = null;
            assertFalse(queue.resume(pair.credit, hold, () -> pin, pair));
            pair.saved = debit;
            var observations = new ArrayDeque<>(List.of(pin, pin, "changed"));
            assertFalse(queue.resume(pair.credit, hold, observations::remove, pair));
            assertTrue(observations.isEmpty());
            assertFalse(queue.enroll(replacement.expected()));
            assertFalse(queue.canSubmit(pair.credit));
            assertTrue(queue.idle());
            assertTrue(reads.isEmpty());
            assertTrue(queue.resume(pair.credit, hold, () -> pin, pair));
            assertFalse(queue.resume(pair.credit, hold, () -> fail("Unexpected physical review"), pair));
            var receipts = List.<SlimeworksEnergyFuel.Evidence>of(pair.credit);
            assertFalse(queue.recover(pair.pins, root, receipts, pair.credit, root,
                    () -> fail("Wrong checkpoints reached capture"), result -> fail()));
            assertFalse(queue.recover(replacement.pins, pair.checkpoints, receipts, pair.credit, root,
                    () -> fail("Wrong authority reached capture"), result -> fail()));
            assertArrayEquals(pair.original, Files.readAllBytes(pair.reserved.file()));
        }
    }

    @Test
    void unavailableOrReentrantChecksNeverReleaseThePendingAddresses() throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var pin = pair.reserved.sha256();
        var hold = worker(() -> pair.pins.furnaceHold(pair.checkpoints, pair.epoch, pin, root, null));
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            var pins = new ArrayDeque<>(List.of(pin, pin));
            assertFalse(queue.resume(pair.credit, hold, pins::remove, pair));
            assertTrue(pins.isEmpty());
            assertFalse(queue.resume(pair.credit, hold, () -> {
                assertFalse(queue.resume(pair.credit, hold, () -> pin, pair));
                assertFalse(queue.reserve(layout(6)));
                return "stale";
            }, pair));
            assertFalse(queue.reserve(layout(2)));
            assertFalse(queue.resume(pair.credit, hold, () -> {
                queue.close();
                return pin;
            }, pair));
            assertFalse(queue.canSubmit(pair.credit));
            assertTrue(reads.isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pin", "epoch", "stage", "mirror", "paid"})
    void restartRequiresTheOwnersUnpaidReservation(String fault) throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        if (fault.equals("paid")) pair.finishPayment();
        if (fault.equals("stage")) Files.createFile(pair.pins.directory().resolve("next.swr"));
        if (fault.equals("mirror")) Files.write(pair.checkpoints.resolve(pair.epoch + ".pending"), new byte[]{1});
        var epoch = fault.equals("epoch") ? UUID.randomUUID() : pair.epoch;
        var pin = switch (fault) {
            case "paid" -> pair.paid.sha256();
            case "pin" -> "0".repeat(64);
            default -> pair.reserved.sha256();
        };
        assertThrows(IllegalStateException.class, () -> pair.pins.furnaceHold(pair.checkpoints, epoch, pin, root, null));
        var image = Files.readAllBytes(pair.reserved.file());
        worker(() -> assertThrows(IOException.class, () -> pair.pins.furnaceHold(pair.checkpoints, epoch, pin, root, null)));
        assertArrayEquals(image, Files.readAllBytes(pair.reserved.file()));
    }

    @Test
    void declaredOrderRequiresMatchingSealThroughoutReviewAndCannotBeSpentTwice() throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var idle = pair.hold(null);
        var glass = ElectricFurnace.Recipe.GLASS;
        assertThrows(IllegalStateException.class, () -> idle.declare(glass));
        worker(() -> {
            idle.declare(glass);
            assertThrows(IOException.class, () -> idle.declare(glass));
            return null;
        });
        var hold = pair.hold(glass);
        var pin = pair.reserved.sha256();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            pair.seal = null;
            assertFalse(queue.resume(pair.credit, hold, () -> pin, pair));
            pair.seal = ElectricFurnace.Recipe.STONE;
            assertFalse(queue.resume(pair.credit, hold, () -> pin, pair));
            pair.seal = glass;
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            assertFalse(queue.resume(pair.credit, hold, () -> {
                if (calls.incrementAndGet() == 3) pair.seal = null;
                return pin;
            }, pair));
            assertEquals(3, calls.get());
            assertFalse(queue.canSubmit(pair.credit));
            assertTrue(reads.isEmpty());
            assertArrayEquals(pair.original, Files.readAllBytes(pair.reserved.file()));
            pair.seal = glass;
            assertTrue(queue.resume(pair.credit, hold, () -> pin, pair));
            assertFalse(queue.resume(pair.credit, hold, () -> pin, pair));
            pair.seal = ElectricFurnace.Recipe.STONE;
            assertFalse(pair.restore(queue, new ArrayList<>()));
            pair.seal = glass;
            try (var index = pair.paymentIndex()) {
                var request = index.prepareFurnace(1, pair.credit, glass, pair).orElseThrow();
                var payment = worker(() -> pair.pins.debitFurnace(request, root, hold));
                assertEquals(5, payment.units());
                worker(() -> assertThrows(IOException.class, () -> pair.pins.debitFurnace(request, root, hold)));
                assertEquals(payment.pin(), worker(pair.pins::current));
            }
            assertTrue(pair.start(queue, new ArrayList<>()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "truncated", "extra", "changed", "alias", "link", "pin",
            "recipe", "empty", "proof", "directory", "bypass"})
    void damagedOrUnboundIntentCannotAuthorizePayment(String fault) throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var idle = pair.hold(null);
        var glass = ElectricFurnace.Recipe.GLASS;
        worker(() -> { idle.declare(glass); return null; });
        var hold = pair.hold(glass);
        var first = SlimeworksEnergyFurnaceProof.order(pair.pins.directory(), pair.operation);
        var second = SlimeworksEnergyFurnaceProof.order(root, pair.operation);
        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));
        var proof = root.resolve(pair.operation + ".sfp");
        var pin = pair.reserved.sha256();
        var proofs = fault.equals("directory") || fault.equals("bypass") ? Files.createDirectory(root.resolve("other")) : root;
        switch (fault) {
            case "missing" -> Files.delete(first);
            case "truncated" -> Files.write(second, new byte[]{1});
            case "extra" -> Files.write(first, new byte[]{0}, java.nio.file.StandardOpenOption.APPEND);
            case "changed" -> {
                var bytes = Files.readAllBytes(first);
                bytes[4] ^= 1;
                Files.write(first, bytes);
                Files.write(second, bytes);
            }
            case "alias", "link" -> {
                Files.delete(second);
                if (fault.equals("link")) Files.createSymbolicLink(second, first);
                else Files.createLink(second, first);
            }
            case "proof" -> Files.createFile(proof);
            case "recipe", "empty", "pin", "directory", "bypass" -> { }
            default -> fail();
        }
        var expected = switch (fault) {
            case "recipe" -> ElectricFurnace.Recipe.STONE;
            case "empty", "bypass" -> null;
            default -> glass;
        };
        worker(() -> assertThrows(IOException.class, () -> pair.pins.furnaceHold(pair.checkpoints, pair.epoch,
                fault.equals("pin") ? "0".repeat(64) : pin, proofs, expected)));
        try (var index = pair.paymentIndex()) {
            if (fault.equals("recipe")) pair.seal = ElectricFurnace.Recipe.STONE;
            var request = index.prepareFurnace(1, pair.credit, pair.seal, pair).orElseThrow();
            var supplied = switch (fault) {
                case "empty", "bypass" -> null;
                case "pin" -> idle;
                default -> hold;
            };
            worker(() -> assertThrows(IOException.class, () -> pair.pins.debitFurnace(request, proofs, supplied)));
            assertFalse(request.open());
        }
        assertArrayEquals(pair.original, Files.readAllBytes(pair.reserved.file()));
        assertEquals(pair.reserved, worker(pair.pins::current));
        if (fault.equals("proof")) assertEquals(0, Files.size(proof));
        else assertTrue(Files.notExists(proof));
        assertTrue(Files.notExists(pair.pins.directory().resolve("next.swr")));
    }

    private Pair declaredPayment(String phase) throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var idle = pair.hold(null);
        var glass = ElectricFurnace.Recipe.GLASS;
        worker(() -> { idle.declare(glass); return null; });
        var hold = pair.hold(glass);
        try (var index = pair.paymentIndex()) {
            var request = index.prepareFurnace(1, pair.credit, glass, pair).orElseThrow();
            pair.paid = worker(() -> pair.pins.debitFurnace(request, root, hold)).pin();
        }
        var directory = pair.pins.directory();
        var active = directory.resolve("active.pin");
        if (phase.equals("pinned") || phase.equals("unpin") || phase.equals("renamed")) {
            if (!phase.equals("unpin")) Files.move(active, directory.resolve("next.pin"));
            Files.write(active, java.util.HexFormat.of().parseHex(pair.reserved.sha256()));
            if (!phase.equals("renamed")) {
                Files.move(pair.paid.file(), directory.resolve("next.swr"));
                Files.write(pair.reserved.file(), pair.original);
            }
        }
        return pair;
    }

    private SlimeworksEnergyFurnaceJournal journal(Pair pair) throws IOException {
        return SlimeworksEnergyFurnaceJournal.create(pair.pins, root, pair.credit, pair.reserved.sha256(),
                ElectricFurnace.Recipe.GLASS);
    }

    private SlimeworksEnergyFurnaceJournal open(Pair pair, Phase phase) throws IOException {
        return SlimeworksEnergyFurnaceJournal.open(pair.pins, root, layout(2), pair.epoch, pair.reserved.sha256(),
                ElectricFurnace.Recipe.GLASS, phase);
    }

    @ParameterizedTest
    @ValueSource(strings = {"firstOutput", "batch"})
    void journalAllowsOnlyAcknowledgedBoundariesAndRejectsStaleOwners(String path) throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        assertThrows(IllegalStateException.class, () -> journal(pair));
        var initial = worker(() -> journal(pair));
        assertThrows(IllegalStateException.class, () -> initial.advance(pair.credit, Phase.SEALING));
        assertThrows(IllegalStateException.class, () -> open(pair, Phase.RESERVED));
        worker(() -> {
            assertThrows(IOException.class, () -> journal(pair));
            assertThrows(IOException.class, () -> initial.advance(pair.credit, Phase.PAID));
            var current = open(pair, Phase.RESERVED);
            var steps = path.equals("batch")
                    ? List.of(Phase.SEALING, Phase.SEALED, Phase.PAYING, Phase.PAID, Phase.RUNNING, Phase.EXHAUSTED)
                    : List.of(Phase.SEALING, Phase.SEALED, Phase.PAYING, Phase.PAID, Phase.DELIVERING,
                            Phase.DELIVERED, Phase.CONTINUING);
            for (var step : steps) {
                var previous = current;
                current = previous.advance(pair.credit, step);
                assertThrows(IOException.class, () -> previous.advance(pair.credit, step));
                assertThrows(IOException.class, () -> previous.verify(pair.credit));
                for (var attempt : Phase.values()) {
                    if (attempt == step && step.restart) {
                        current = open(pair, step);
                        current.verify(pair.credit);
                    } else assertThrows(IOException.class, () -> open(pair, attempt));
                }
            }
            assertArrayEquals(Files.readAllBytes(root.resolve("furnace.sfj")),
                    Files.readAllBytes(pair.pins.directory().resolve("furnace.sfj")));
            return null;
        });
    }

    private Expected provisionOrder(Pair pair, int x, Phase phase) throws Exception {
        pair.reserveTransfer();
        var directory = Files.createDirectory(root.resolve("order-" + pair.epoch));
        var recipe = ElectricFurnace.Recipe.GLASS;
        worker(() -> {
            var lease = SlimeworksEnergyFurnaceJournal.create(pair.pins, directory, pair.credit,
                    pair.reserved.sha256(), recipe);
            if (phase == Phase.SEALED) lease.advance(pair.credit, Phase.SEALING).advance(pair.credit, phase);
            return null;
        });
        return new Expected(pair.pins, directory, layout(x), pair.epoch, pair.reserved.sha256(), recipe, phase);
    }

    private final Thread siteOwner = Thread.currentThread();

    private SlimeworksEnergyFurnaceSites declare(List<Expected> orders) throws IOException {
        return SlimeworksEnergyFurnaceSites.declare(root, siteOwner, orders.stream().map(Expected::layout).toList());
    }

    private SlimeworksEnergyFurnaceSites provisionGroup(List<Expected> orders) throws IOException {
        var declaration = declare(orders);
        SlimeworksEnergyFurnaceJournal.sealSites(declaration, orders);
        return SlimeworksEnergyFurnaceSites.read(root, siteOwner);
    }

    @Test
    void startupValidatesAllDeclaredOrdersBeforeReturningAnyLease() throws Exception {
        var a = new Pair(2);
        var b = new Pair(5);
        var first = provisionOrder(a, 2, Phase.RESERVED);
        var second = provisionOrder(b, 5, Phase.RESERVED);
        var third = provisionOrder(new Pair(8), 8, Phase.RESERVED);
        var fourth = provisionOrder(new Pair(11), 11, Phase.RESERVED);
        var fifth = provisionOrder(new Pair(16), 16, Phase.RESERVED);
        var neighbor = provisionOrder(new Pair(4), 4, Phase.RESERVED);
        var orders = List.of(second, first, third, fourth);
        assertThrows(IllegalStateException.class, () -> declare(orders));
        assertThrows(IllegalStateException.class, () -> SlimeworksEnergyFurnaceSites.read(root, siteOwner));
        var sites = worker(() -> {
            assertThrows(IOException.class, () -> declare(List.of()));
            assertThrows(IOException.class, () -> declare(List.of(first, first)));
            assertThrows(IOException.class, () -> declare(List.of(first, neighbor)));
            assertThrows(IOException.class, () -> declare(List.of(first, second, third, fourth, fifth)));
            return provisionGroup(orders);
        });
        assertThrows(IllegalStateException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, orders));
        worker(() -> {
            assertThrows(IOException.class, () -> declare(orders));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, orders.reversed()));
            var group = SlimeworksEnergyFurnaceJournal.openAll(sites, orders);
            group.get(0).verify(b.credit);
            group.get(1).advance(a.credit, Phase.SEALING).advance(a.credit, Phase.SEALED);
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, orders));
            var sealed = new Expected(a.pins, first.directory(), first.layout(), a.epoch,
                    first.reservation(), first.recipe(), Phase.SEALED);
            var reopened = SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(second, sealed, third, fourth));
            reopened.get(1).verify(a.credit);
            reopened.get(0).verify(b.credit);
            return null;
        });
    }

    @Test
    void losingAnEntireOrderCannotShrinkTheCohort() throws Exception {
        var a = new Pair(2);
        var first = provisionOrder(a, 2, Phase.RESERVED);
        var second = provisionOrder(new Pair(18), 18, Phase.RESERVED);
        var orders = List.of(first, second);
        worker(() -> provisionGroup(orders));
        // Remove the order, authority and checkpoints from this temporary test installation.
        for (var folder : List.of(first.directory(), a.pins.directory(), a.checkpoints)) {
            try (var files = Files.walk(folder)) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
        worker(() -> {
            var sites = SlimeworksEnergyFurnaceSites.read(root, siteOwner);
            assertEquals(List.of(layout(2), layout(18)), sites.layouts());
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(second)));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, orders));
            assertThrows(IOException.class, () -> declare(List.of(second)));
            assertFalse(Files.exists(first.directory()));
            return null;
        });
    }

    @Test
    void replacementAtTheSameCoordinatesCannotInheritTheOriginalSeal() throws Exception {
        var first = provisionOrder(new Pair(2), 2, Phase.RESERVED);
        var replacement = provisionOrder(new Pair(2), 2, Phase.RESERVED);
        worker(() -> {
            var sites = provisionGroup(List.of(first));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(replacement)));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.sealSites(sites, List.of(first)));
            assertEquals(1, SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(first)).size());
            return null;
        });
    }

    @Test
    void interruptedProvisioningKeepsDenialAddressesButCannotResumeOrReseal() throws Exception {
        var order = provisionOrder(new Pair(2), 2, Phase.RESERVED);
        var orders = List.of(order);
        worker(() -> {
            var fresh = declare(orders);
            var reopened = SlimeworksEnergyFurnaceSites.read(root, siteOwner);
            assertEquals(List.of(layout(2)), reopened.layouts());
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(reopened, orders));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.sealSites(reopened, orders));
            SlimeworksEnergyFurnaceJournal.sealSites(fresh, orders);
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.sealSites(fresh, orders));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(reopened, orders));
            return null;
        });
    }

    @Test
    void provisioningCannotAdoptAnAlreadyAdvancedOrder() throws Exception {
        var orders = List.of(provisionOrder(new Pair(2), 2, Phase.SEALED));
        worker(() -> {
            var fresh = declare(orders);
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.sealSites(fresh, orders));
            var reopened = SlimeworksEnergyFurnaceSites.read(root, siteOwner);
            assertEquals(List.of(layout(2)), reopened.layouts());
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(reopened, orders));
            return null;
        });
    }

    @Test
    void busyDeclarationConsumesTheSealAttemptWithoutWriting() throws Exception {
        var orders = List.of(provisionOrder(new Pair(2), 2, Phase.RESERVED));
        var fresh = worker(() -> declare(orders));
        var file = root.resolve("furnace-sites.sfi");
        var before = Files.readAllBytes(file);
        try (var channel = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            worker(() -> assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.sealSites(fresh, orders)));
        }
        worker(() -> assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.sealSites(fresh, orders)));
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "count", "address", "seal", "torn", "long", "link", "other"})
    void siteLossOrSubstitutionRevokesEvenAnAdvancedLease(String damage) throws Exception {
        var a = new Pair(2);
        var orders = List.of(provisionOrder(a, 2, Phase.RESERVED));
        var sites = worker(() -> provisionGroup(orders));
        var lease = worker(() -> SlimeworksEnergyFurnaceJournal.openAll(sites, orders).getFirst()
                .advance(a.credit, Phase.SEALING).advance(a.credit, Phase.SEALED));
        var original = orders.getFirst();
        var sealed = new Expected(a.pins, original.directory(), original.layout(), a.epoch,
                original.reservation(), original.recipe(), Phase.SEALED);
        var path = root.resolve("furnace-sites.sfi");
        var bytes = Files.readAllBytes(path);
        switch (damage) {
            case "missing" -> Files.delete(path);
            case "link" -> {
                var target = Files.move(path, root.resolve("moved"));
                Files.createSymbolicLink(path, target);
            }
            case "other" -> {
                Files.move(path, root.resolve("old"));
                worker(() -> declare(orders));
            }
            case "long" -> Files.write(path, new byte[4096]);
            case "count" -> {
                bytes[20] = (byte) 255;
                Files.write(path, bytes);
            }
            case "torn" -> Files.write(path, java.util.Arrays.copyOf(bytes, bytes.length - 1));
            default -> {
                bytes[damage.equals("address") ? 40 : bytes.length - 1] ^= 1;
                Files.write(path, bytes);
            }
        }
        var intent = original.directory().resolve("furnace.sfe");
        var before = Files.readAllBytes(intent);
        worker(() -> {
            assertThrows(IOException.class, () -> lease.verify(a.credit));
            assertThrows(IOException.class, () -> lease.advance(a.credit, Phase.PAYING));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(sealed)));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(
                    SlimeworksEnergyFurnaceSites.read(root, siteOwner), List.of(sealed)));
            return null;
        });
        assertArrayEquals(before, Files.readAllBytes(intent));
    }

    @ParameterizedTest
    @ValueSource(strings = {"operation", "generator", "consumer"})
    void startupRefusesReusedIdentitiesAcrossDistantOrders(String shared) throws Exception {
        var a = new Pair(2);
        var b = switch (shared) {
            case "operation" -> new Pair(18, a.operation, UUID.randomUUID());
            case "generator" -> new Pair(18, UUID.randomUUID(), a.source.installation());
            case "consumer" -> new Pair(18, UUID.randomUUID(), a.load.installation());
            default -> throw new AssertionError();
        };
        var first = provisionOrder(a, 2, Phase.RESERVED);
        var second = provisionOrder(b, 18, Phase.RESERVED);
        worker(() -> {
            for (var order : List.of(first, second)) {
                SlimeworksEnergyFurnaceJournal.open(order.pins(), order.directory(), order.layout(), order.epoch(),
                        order.reservation(), order.recipe(), order.phase()).verify(order == first ? a.credit : b.credit);
            }
            var sites = declare(List.of(first, second));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.sealSites(sites, List.of(first, second)));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(first, second)));
            return null;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"gone", "short", "long", "phase", "foreign", "ahead", "behind", "rollback", "locked"})
    void independentIntentRejectsDamageOrRollbackWithoutRepair(String fault) throws Exception {
        var pair = new Pair(2);
        var first = provisionOrder(pair, 2, Phase.RESERVED);
        var other = provisionOrder(new Pair(8), 8, Phase.RESERVED);
        var file = first.directory().resolve("furnace.sfe");
        var primary = first.directory().resolve("furnace.sfj");
        var mirror = pair.pins.directory().resolve("furnace.sfj");
        var reserved = Files.readAllBytes(primary);
        var intent = Files.readAllBytes(file);
        var sites = worker(() -> provisionGroup(List.of(first, other)));
        var owner = worker(() -> SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(first, other)).getFirst());
        var current = worker(() -> owner.advance(pair.credit, Phase.SEALING).advance(pair.credit, Phase.SEALED));
        var sealed = new Expected(pair.pins, first.directory(), first.layout(), pair.epoch,
                first.reservation(), first.recipe(), Phase.SEALED);
        var bytes = Files.readAllBytes(file);
        switch (fault) {
            case "gone" -> Files.delete(file);
            case "short" -> Files.write(file, java.util.Arrays.copyOf(bytes, bytes.length - 1));
            case "long" -> Files.write(file, new byte[4096]);
            case "phase" -> {
                bytes[bytes.length - 1] = Phase.PAID.code;
                Files.write(file, bytes);
            }
            case "foreign" -> {
                var foreign = Files.readAllBytes(other.directory().resolve("furnace.sfe"));
                System.arraycopy(foreign, 0, bytes, 0, foreign.length);
                Files.write(file, bytes);
            }
            case "ahead" -> Files.write(file, new byte[]{Phase.PAYING.code}, java.nio.file.StandardOpenOption.APPEND);
            case "behind" -> Files.write(file, intent);
            case "rollback" -> {
                Files.write(primary, reserved);
                Files.write(mirror, reserved);
            }
            case "locked" -> {}
            default -> fail();
        }
        var before = Files.exists(file) ? Files.readAllBytes(file) : null;
        var saved = Files.readAllBytes(primary);
        try (var channel = fault.equals("locked") ? java.nio.channels.FileChannel.open(file,
                java.nio.file.StandardOpenOption.WRITE) : null;
             var lock = channel == null ? null : channel.lock()) {
            worker(() -> {
                assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(sealed, other)));
                assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.openAll(sites, List.of(first, other)));
                assertThrows(IOException.class, () -> current.advance(pair.credit, Phase.PAYING));
                assertThrows(IOException.class, () -> owner.advance(pair.credit, Phase.SEALING));
                return null;
            });
        }
        assertArrayEquals(before, Files.exists(file) ? Files.readAllBytes(file) : null);
        assertArrayEquals(saved, Files.readAllBytes(primary));
        assertArrayEquals(saved, Files.readAllBytes(mirror));
    }

    @Test
    void competingBatchAndDeliveryCannotBothClaimOnePaidOrder() throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        worker(() -> journal(pair).advance(pair.credit, Phase.SEALING).advance(pair.credit, Phase.SEALED)
                .advance(pair.credit, Phase.PAYING).advance(pair.credit, Phase.PAID));
        var gate = new CyclicBarrier(2);
        var attempts = new ArrayList<FutureTask<SlimeworksEnergyFurnaceJournal>>();
        for (var step : List.of(Phase.DELIVERING, Phase.RUNNING)) {
            // Opening also takes a nonblocking lock. Acquire the leases sequentially
            // so the contenders race only on the compare-and-append operation.
            var lease = worker(() -> open(pair, Phase.PAID));
            var attempt = new FutureTask<SlimeworksEnergyFurnaceJournal>(() -> {
                gate.await(5, TimeUnit.SECONDS);
                try {
                    return lease.advance(pair.credit, step);
                } catch (IOException refused) {
                    return null;
                }
            });
            attempts.add(attempt);
        }
        attempts.forEach(Thread::startVirtualThread);
        var delivery = attempts.get(0).get(10, TimeUnit.SECONDS);
        var batch = attempts.get(1).get(10, TimeUnit.SECONDS);
        assertNotEquals(delivery == null, batch == null);
        worker(() -> {
            assertThrows(IOException.class, () -> open(pair, Phase.PAID));
            var completed = delivery == null ? Phase.EXHAUSTED : Phase.DELIVERED;
            (delivery == null ? batch : delivery).advance(pair.credit, completed);
            open(pair, completed).verify(pair.credit);
            return null;
        });
    }

    @Test
    void journalRechecksIndependentWitnessAndPhysicalOwner() throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var wrong = new Pair(2).expected();
        worker(() -> {
            var owner = journal(pair);
            var glass = ElectricFurnace.Recipe.GLASS;
            var hash = pair.reserved.sha256();
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.open(pair.pins, root,
                    layout(6), pair.epoch, hash, glass, Phase.RESERVED));
            var reversed = new Layout(layout(2).furnace(), layout(2).generator());
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.open(pair.pins, root,
                    reversed, pair.epoch, hash, glass, Phase.RESERVED));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.open(pair.pins, root,
                    layout(2), UUID.randomUUID(), hash, glass, Phase.RESERVED));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.open(pair.pins, root,
                    layout(2), pair.epoch, "a1".repeat(32), glass, Phase.RESERVED));
            assertThrows(IOException.class, () -> SlimeworksEnergyFurnaceJournal.open(pair.pins, root,
                    layout(2), pair.epoch, hash, ElectricFurnace.Recipe.STONE, Phase.RESERVED));
            assertThrows(IOException.class, () -> owner.verify(wrong));
            assertThrows(IOException.class, () -> owner.advance(wrong, Phase.SEALING));
            open(pair, Phase.RESERVED).verify(pair.credit);
            return null;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"primary", "mirror", "torn", "split", "header", "checksum", "suffix",
            "hardlink", "symlink", "locked", "oversized"})
    void journalNeverRepairsAmbiguousCopiesOrUsesAStaleLease(String damage) throws Exception {
        var pair = new Pair(2);
        pair.reserveTransfer();
        var current = worker(() -> journal(pair).advance(pair.credit, Phase.SEALING)
                .advance(pair.credit, Phase.SEALED));
        var primary = root.resolve("furnace.sfj");
        var mirror = pair.pins.directory().resolve("furnace.sfj");
        var bytes = Files.readAllBytes(primary);
        switch (damage) {
            case "primary" -> Files.delete(primary);
            case "mirror" -> Files.delete(mirror);
            case "split" -> Files.write(primary, java.util.Arrays.copyOf(bytes, bytes.length - 33));
            case "hardlink", "symlink" -> {
                Files.delete(mirror);
                if (damage.equals("hardlink")) Files.createLink(mirror, primary);
                else Files.createSymbolicLink(mirror, primary);
            }
            case "locked" -> {}
            default -> {
                switch (damage) {
                    case "torn" -> bytes = java.util.Arrays.copyOf(bytes, bytes.length - 1);
                    case "header" -> bytes[100] ^= 1;
                    case "checksum" -> bytes[bytes.length - 1] ^= 1;
                    case "suffix" -> bytes = java.util.Arrays.copyOf(bytes, bytes.length + 1);
                    case "oversized" -> bytes = new byte[4096];
                    default -> fail();
                }
                Files.write(primary, bytes);
                Files.write(mirror, bytes);
            }
        }
        var first = Files.exists(primary) ? Files.readAllBytes(primary) : null;
        var second = Files.exists(mirror) ? Files.readAllBytes(mirror) : null;
        try (var file = damage.equals("locked") ? java.nio.channels.FileChannel.open(mirror,
                java.nio.file.StandardOpenOption.WRITE) : null;
             var lock = file == null ? null : file.lock()) {
            worker(() -> {
                assertThrows(IOException.class, () -> open(pair, Phase.SEALED));
                assertThrows(IOException.class, () -> current.advance(pair.credit, Phase.PAYING));
                assertThrows(IOException.class, () -> journal(pair));
                return null;
            });
        }
        assertArrayEquals(first, Files.exists(primary) ? Files.readAllBytes(primary) : null);
        assertArrayEquals(second, Files.exists(mirror) ? Files.readAllBytes(mirror) : null);
    }

    private SlimeworksEnergyPins.FurnaceHold outputHold(Pair pair, FurnaceRestart phase) throws IOException {
        return pair.pins.paidFurnaceHold(pair.checkpoints, pair.epoch, pair.reserved.sha256(),
                root, ElectricFurnace.Recipe.GLASS, List.of(pair.credit), phase);
    }

    private static final class OutputReader implements PoweredFurnaceBatch.Owner {
        Result observed;
        int inspections;

        @Override public Result advance(PoweredFurnaceBatch batch, PoweredFurnaceBatch.Visit current) {
            return fail("Output inspection reached a writer");
        }

        @Override public Result inspectDelivered(PoweredFurnaceBatch batch, BooleanSupplier current) {
            assertTrue(current.getAsBoolean());
            return observed;
        }

        @Override public Result inspectExhausted(PoweredFurnaceBatch batch, BooleanSupplier current) {
            assertTrue(current.getAsBoolean());
            inspections++;
            return observed;
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"unpin", "pinned", "renamed"})
    void outputCannotCompleteInterruptedPublication(String layout) throws Exception {
        var pair = declaredPayment(layout);
        var pin = pair.pins.directory().resolve("active.pin");
        var before = Files.readAllBytes(pin);
        for (var phase : List.of(FurnaceRestart.DELIVERED, FurnaceRestart.EXHAUSTED))
            worker(() -> assertThrows(IOException.class, () -> outputHold(pair, phase)));
        assertArrayEquals(before, Files.readAllBytes(pin));
    }

    @ParameterizedTest
    @ValueSource(strings = {"sealed", "advanced", "unchanged", "continue"})
    void firstOutputBindsProgressBeforeTheInitialWorkerRead(String mode) throws Exception {
        var pair = declaredPayment("active");
        worker(() -> assertThrows(IOException.class, () -> outputHold(pair, FurnaceRestart.EXHAUSTED)));
        var hold = worker(() -> outputHold(pair, FurnaceRestart.DELIVERED));
        var reader = new OutputReader();
        var writes = new ArrayList<Action>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            assertFalse(queue.resume(pair.credit, hold, pair.reserved::sha256, pair));
            reader.observed = Result.BLOCKED;
            assertFalse(queue.resumeOutput(pair.credit, hold, pair.reserved::sha256, reader));
            reader.observed = hold.output.exhausted();
            assertFalse(queue.resumeOutput(pair.credit, hold, pair.reserved::sha256, reader));
            reader.observed = hold.output.next(1, 1, 0);
            assertFalse(queue.resumeOutput(pair.credit, hold, pair.paid::sha256, reader));
            var pins = new ArrayDeque<>(List.of(pair.reserved.sha256(), pair.reserved.sha256(), "lost"));
            assertFalse(queue.resumeOutput(pair.credit, hold, pins::removeFirst, reader));
            assertTrue(queue.resumeOutput(pair.credit, hold, pair.reserved::sha256, reader));
            assertFalse(pair.restore(queue, new ArrayList<>()));
            switch (mode) {
                case "unchanged" -> assertEquals(reader.observed, readStock(queue, pair, 0, 1, 1, 0, writes));
                case "continue" -> {
                    assertEquals(hold.output.exhausted(), readStock(queue, pair, 0, 1, 1, 3, writes));
                    assertEquals(List.of(Action.SMELT, Action.BURN, Action.SMELT, Action.SMELT), writes);
                    return;
                }
                default -> {
                    int count = mode.equals("sealed") ? 0 : 2;
                    assertEquals(Result.BLOCKED, readStock(queue, pair, 0, 1, count, 0, writes));
                    assertFalse(queue.canSubmit(pair.credit));
                }
            }
            assertTrue(writes.isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"matching", "missing", "mirror", "both", "differentWriter", "proof", "order", "partial"})
    void completedRestartCannotAcquireOrReplaceAWriter(String fault) throws Exception {
        var pair = declaredPayment("active");
        var previous = new SlimeworksEnergyFurnaceClaim(pair.credit);
        var dir = pair.pins.directory();
        assertTrue(worker(() -> previous.acquire(dir, pair.checkpoints, pair.paid.sha256())));
        worker(() -> assertThrows(IOException.class, () -> outputHold(pair, FurnaceRestart.DELIVERED)));
        var hold = worker(() -> outputHold(pair, FurnaceRestart.EXHAUSTED));
        var primary = SlimeworksEnergyFurnaceClaim.file(dir, pair.epoch);
        var mirror = SlimeworksEnergyFurnaceClaim.file(pair.checkpoints, pair.epoch);
        var reader = new OutputReader();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            reader.observed = hold.output.next(1, 1, 0);
            assertFalse(queue.resumeOutput(pair.credit, hold, pair.reserved::sha256, reader));
            reader.observed = hold.output.exhausted();
            assertTrue(queue.resumeOutput(pair.credit, hold, pair.reserved::sha256, reader));
            assertFalse(pair.restore(queue, new ArrayList<>()));
            var replies = new ArrayList<Result>();
            assertTrue(queue.start(pair.pins, pair.checkpoints, List.of(pair.credit), pair.credit, reader, replies::add));
            queue.pulse(0);
            switch (fault) {
                case "matching" -> {}
                case "missing" -> Files.delete(primary);
                case "mirror" -> Files.delete(mirror);
                case "both", "differentWriter" -> {
                    Files.delete(primary);
                    Files.delete(mirror);
                    if (fault.equals("differentWriter")) {
                        var other = new SlimeworksEnergyFurnaceClaim(pair.credit);
                        assertTrue(worker(() -> other.acquire(dir, pair.checkpoints, pair.paid.sha256())));
                    }
                }
                case "proof" -> Files.delete(root.resolve(pair.operation + ".sfp"));
                case "order" -> Files.delete(SlimeworksEnergyFurnaceProof.order(dir, pair.operation));
                case "partial" -> reader.observed = hold.output.next(1, 1, 0);
                default -> fail();
            }
            var first = Files.exists(primary) ? Files.readAllBytes(primary) : null;
            var second = Files.exists(mirror) ? Files.readAllBytes(mirror) : null;
            var inspection = new SlimeworksEnergyFurnaceClaim(pair.credit, hold);
            assertFalse(worker(() -> inspection.acquire(dir, pair.checkpoints, pair.paid.sha256())));
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(5);
            assertEquals(List.of(fault.equals("matching") ? hold.output.exhausted() : Result.BLOCKED), replies);
            assertEquals(fault.equals("matching") || fault.equals("partial") ? 3 : 2, reader.inspections);
            assertArrayEquals(first, Files.exists(primary) ? Files.readAllBytes(primary) : null);
            assertArrayEquals(second, Files.exists(mirror) ? Files.readAllBytes(mirror) : null);
        }
    }

    private SlimeworksEnergyPins.FurnaceHold repairHold(Pair pair) throws IOException {
        return pair.pins.furnaceRepairHold(pair.checkpoints, pair.epoch, pair.reserved.sha256(),
                root, ElectricFurnace.Recipe.GLASS, List.of(pair.credit));
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "pinned", "unpin", "renamed"})
    void restartAllowsOnlyReconciliationUntilOwnerReceivesTheExactPayment(String phase) throws Exception {
        var pair = declaredPayment(phase);
        var active = pair.pins.directory().resolve("active.pin");
        var original = Files.readAllBytes(active);
        assertThrows(IllegalStateException.class, () -> repairHold(pair));
        var hold = worker(() -> repairHold(pair));
        assertArrayEquals(original, Files.readAllBytes(active));
        var turns = new ArrayList<Integer>();
        var replies = new ArrayList<SlimeworksEnergyRoster>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            assertFalse(queue.enroll(pair.credit));
            assertFalse(queue.resume(pair.credit, hold, pair.paid::sha256, pair));
            pair.seal = null;
            assertFalse(queue.resume(pair.credit, hold, pair.reserved::sha256, pair));
            pair.seal = ElectricFurnace.Recipe.GLASS;
            assertTrue(queue.resume(pair.credit, hold, pair.reserved::sha256, pair));
            assertFalse(pair.start(queue, turns));
            assertTrue(pair.restore(queue, replies));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            assertEquals(pair.paid, worker(pair.pins::current));
            queue.observations.chunkUnavailable(world, 0, 0);
            queue.pulse(5);
            assertNull(replies.removeFirst());
            assertFalse(pair.start(queue, turns));
            assertTrue(pair.restore(queue, replies));
            queue.pulse(10);
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(15);
            assertEquals(List.of(pair.paid), replies);
            assertTrue(turns.isEmpty());
            assertTrue(Files.notExists(SlimeworksEnergyFurnaceClaim.file(pair.pins.directory(), pair.epoch)));
            assertTrue(pair.start(queue, turns));
            queue.pulse(20);
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(25);
            assertEquals(List.of(2), turns);
            worker(() -> assertThrows(IOException.class, () -> repairHold(pair)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"proof", "declaration", "mirror"})
    void confirmedPaymentStillRequiresBothOrdersAndProofBeforeDelivery(String missing) throws Exception {
        var pair = declaredPayment("renamed");
        var directory = pair.pins.directory();
        var hold = worker(() -> repairHold(pair));
        var replies = new ArrayList<SlimeworksEnergyRoster>();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            assertTrue(queue.resume(pair.credit, hold, pair.reserved::sha256, pair));
            assertTrue(pair.restore(queue, replies));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(5);
            assertEquals(List.of(pair.paid), replies);
            assertTrue(pair.start(queue, turns));
            queue.pulse(10);
            Files.delete(switch (missing) {
                case "proof" -> root.resolve(pair.operation + ".sfp");
                case "declaration" -> SlimeworksEnergyFurnaceProof.order(directory, pair.operation);
                case "mirror" -> SlimeworksEnergyFurnaceProof.order(root, pair.operation);
                default -> throw new AssertionError(missing);
            });
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(15);
            assertEquals(Result.BLOCKED, pair.result);
            assertTrue(turns.isEmpty());
            assertEquals(pair.paid, worker(pair.pins::current));
            assertTrue(Files.notExists(SlimeworksEnergyFurnaceClaim.file(directory, pair.epoch)));
            assertTrue(Files.notExists(SlimeworksEnergyFurnaceClaim.file(pair.checkpoints, pair.epoch)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"proof", "declaration", "proposal", "missingStage", "replacedStage", "receipt",
            "claim", "mirrorClaim", "active", "legacy", "conflictingReservation"})
    void mismatchedRepairEvidenceCannotPublishOrCreateAWriter(String fault) throws Exception {
        var pair = declaredPayment("pinned");
        var directory = pair.pins.directory();
        var active = directory.resolve("active.pin");
        var pending = directory.resolve("next.pin");
        var stage = directory.resolve("next.swr");
        var proof = root.resolve(pair.operation + ".sfp");
        var hold = worker(() -> repairHold(pair));
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.reserve(layout(2)));
            assertTrue(queue.resume(pair.credit, hold, pair.reserved::sha256, pair));
            var replies = new ArrayList<SlimeworksEnergyRoster>();
            assertTrue(pair.restore(queue, replies));
            queue.pulse(0);
            switch (fault) {
                case "proof" -> Files.delete(proof);
                case "declaration" -> Files.delete(SlimeworksEnergyFurnaceProof.order(root, pair.operation));
                case "proposal" -> Files.write(pending, Files.readAllBytes(active));
                case "missingStage" -> Files.delete(stage);
                case "replacedStage" -> Files.write(stage, pair.original);
                case "receipt" -> Files.write(pair.checkpoints.resolve(pair.epoch + ".pending"), new byte[]{1});
                case "claim" -> Files.createFile(SlimeworksEnergyFurnaceClaim.file(directory, pair.epoch));
                case "mirrorClaim" -> Files.createFile(SlimeworksEnergyFurnaceClaim.file(pair.checkpoints, pair.epoch));
                case "active" -> Files.write(active, Files.readAllBytes(pending));
                case "conflictingReservation" -> Files.write(pair.reserved.file(), new byte[]{1});
                case "legacy" -> {
                    Files.delete(SlimeworksEnergyFurnaceProof.order(directory, pair.operation));
                    Files.delete(SlimeworksEnergyFurnaceProof.order(root, pair.operation));
                    var image = Files.readAllBytes(proof);
                    image[3] = 1;
                    Files.write(proof, image);
                }
                default -> fail();
            }
            var before = Files.readAllBytes(active);
            var proposed = Files.readAllBytes(pending);
            worker(() -> assertThrows(IOException.class, () -> repairHold(pair)));
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(5);
            assertNull(replies.removeFirst());
            assertFalse(pair.start(queue, new ArrayList<>()));
            assertTrue(reads.isEmpty());
            assertArrayEquals(before, Files.readAllBytes(active));
            assertArrayEquals(proposed, Files.readAllBytes(pending));
            assertEquals(fault.equals("claim"), Files.exists(SlimeworksEnergyFurnaceClaim.file(directory, pair.epoch)));
            assertEquals(fault.equals("mirrorClaim"),
                    Files.exists(SlimeworksEnergyFurnaceClaim.file(pair.checkpoints, pair.epoch)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "pinned", "unpin", "bothMissing"})
    void interruptedDeclaredPaymentCannotFallBackToAnOlderProof(String phase) throws Exception {
        var pair = declaredPayment(phase);
        var order = pair.capture();
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(pair.credit);
        var directory = pair.pins.directory();
        var active = directory.resolve("active.pin");
        var before = Files.readAllBytes(active);
        var mirror = SlimeworksEnergyFurnaceProof.order(root, pair.operation);
        Files.delete(mirror);
        if (phase.equals("bothMissing"))
            Files.delete(SlimeworksEnergyFurnaceProof.order(directory, pair.operation));
        worker(() -> assertThrows(IOException.class, () -> pair.pins.reconcileSavedFurnace(order, pair.checkpoints,
                receipts, root, () -> fail("Attempted publication"))));
        assertArrayEquals(before, Files.readAllBytes(active));
        assertTrue(Files.notExists(mirror));
        assertTrue(Files.notExists(SlimeworksEnergyFurnaceClaim.file(directory, pair.epoch)));
    }

    @Test
    void rejectInvalidLateOrReversedDeclarationsWithoutLosingTheGuard() throws Exception {
        var pair = new Pair(2);
        var queue = new SlimeworksEnergyFurnaceQueue(reads::add);
        var source = Position.of(pair.source);
        assertFalse(worker(() -> queue.reserve(layout(2))));
        assertFalse(queue.reserve(null));
        assertFalse(queue.reserve(new Layout(null, source)));
        assertFalse(queue.reserve(new Layout(source, source)));
        assertFalse(queue.reserve(new Layout(source, new Position(UUID.randomUUID(), 3, 64, 4))));
        assertFalse(queue.reserve(new Layout(source, new Position(world, 3, 65, 4))));
        assertFalse(queue.reserve(layout(15)));
        assertFalse(queue.reserve(layout(-1)));
        assertFalse(queue.reserve(layout(30_000_000)));
        assertTrue(queue.reserve(new Layout(Position.of(pair.load), source)));
        assertFalse(queue.enroll(pair.expected()));
        assertFalse(queue.reserve(layout(2)));
        queue.close();
        assertFalse(queue.reserve(layout(8)));
        assertFalse(queue.enroll(pair.expected()));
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
                return current.advance(1, completed, completed == 0 ? 0 : 1, (step, left) -> {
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

    @Test void onlyTheEnrollingThreadCanObtainAWriteReview() throws Exception {
        var pair = new Pair(2);
        pair.pay();
        var foreign = worker(() -> new SlimeworksEnergyFurnaceClaim(pair.credit));
        var failure = assertThrows(java.util.concurrent.ExecutionException.class, () -> worker(() ->
                pair.pins.reviewFurnaceBatch(pair.checkpoints, List.of(pair.credit), foreign, () -> true)));
        assertInstanceOf(java.io.IOException.class, failure.getCause());
        assertTrue(Files.notExists(pair.pins.directory().resolve(pair.epoch + ".sfq")));
        assertTrue(Files.notExists(pair.checkpoints.resolve(pair.epoch + ".sfq")));
    }

    @Test void unusedStaleVisitAndDuplicateSubmissionCannotMoveTheBaseline() throws Exception {
        var pair = new Pair(2);
        pair.pay();
        var claim = new SlimeworksEnergyFurnaceClaim(pair.credit);
        var retained = new ArrayList<PoweredFurnaceBatch.Visit>();
        PoweredFurnaceBatch.Update never = (step, left) -> fail("Unexpected update");
        for (int i = 0; i < 3; i++) {
            try (var index = worker(() -> pair.pins.reviewFurnaceBatch(pair.checkpoints, List.of(pair.credit),
                    claim, () -> true))) {
                int turn = i;
                var result = index.cycleFurnace(1, pair.credit, (batch, visit) -> {
                    if (turn == 0) {
                        retained.add(visit);
                        return Result.BLOCKED;
                    }
                    assertEquals(Result.BLOCKED, retained.getFirst().advance(1, 0, 0, never));
                    if (turn == 2) return visit.advance(1, 0, 0, never);
                    var idle = visit.advance(1, 1, 0, never);
                    assertEquals(Result.BLOCKED, visit.advance(1, 1, 1, never));
                    return idle;
                }).orElseThrow();
                assertEquals(switch (turn) {
                    case 0 -> Result.BLOCKED;
                    case 1 -> new Result(Action.IDLE, 1, 1, 5);
                    default -> Result.UNCERTAIN;
                }, result);
            }
        }
    }

    // Simulate a freshly constructed tile reader on every submission.
    private Result readStock(SlimeworksEnergyFurnaceQueue queue, Pair pair, int tick,
                             int burned, int completed, int queued, List<Action> writes) throws Exception {
        int[] stock = {burned, completed, queued};
        var outcomes = new ArrayList<Result>();
        assertTrue(queue.start(pair.pins, pair.checkpoints, List.of(pair.credit), pair.credit,
                (batch, current) -> current.advance(stock[0], stock[1], stock[2], (step, left) -> {
                    assertTrue(current.getAsBoolean());
                    writes.add(step.action());
                    stock[0] = step.burned();
                    stock[1] = step.completed();
                    stock[2] = left;
                    return true;
                }), outcomes::add));
        queue.pulse(tick);
        worker(() -> { reads.remove().run(); return null; });
        for (int turn = 1; turn <= 8 && !queue.idle(); turn++) queue.pulse(tick + turn * 5L);
        assertTrue(queue.idle());
        assertEquals(1, outcomes.size());
        return outcomes.getFirst();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sealed", "smelt", "burn", "skipped", "refill", "reducedQueue", "exhausted"})
    void freshReaderRejectsChangedStockAfterCleanIdle(String fault) throws Exception {
        var pair = new Pair(2);
        pair.pay();
        var writes = new ArrayList<Action>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(pair.credit));
            int completed = switch (fault) {
                case "sealed", "skipped" -> 1;
                case "exhausted", "reducedQueue" -> 4;
                default -> 2;
            };
            int queued = fault.equals("reducedQueue") ? 2 : 0;
            var idle = readStock(queue, pair, 0, completed == 4 ? 2 : 1, completed, queued, writes);
            assertEquals(Action.IDLE, idle.action());
            assertTrue(writes.isEmpty());
            var observed = switch (fault) {
                case "sealed" -> new int[]{1, 0, 0};
                case "smelt", "exhausted" -> new int[]{1, 1, 1};
                case "burn" -> new int[]{2, 2, 1};
                case "skipped" -> new int[]{1, 2, 0};
                case "refill" -> new int[]{1, 2, 2};
                case "reducedQueue" -> new int[]{2, 4, 1};
                default -> throw new AssertionError(fault);
            };
            var result = readStock(queue, pair, 50, observed[0], observed[1], observed[2], writes);
            assertTrue(writes.isEmpty(), "Changed stock reached a physical write: " + writes);
            assertEquals(Result.BLOCKED, result);
            assertFalse(pair.start(queue, new ArrayList<>()));
            assertFalse(pair.restore(queue, new ArrayList<>()));
        }
    }

    @Test void idleRemembersWritesButAdmitsTheFirstQueueAndIndependentPairs() throws Exception {
        var a = new Pair(2);
        var b = new Pair(6);
        a.pay();
        b.pay();
        var writes = new ArrayList<Action>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(a.credit));
            assertTrue(queue.enroll(b.credit));
            var first = new Result(Action.IDLE, 1, 1, 5);
            assertEquals(first, readStock(queue, a, 0, 1, 0, 0, writes));
            assertEquals(first, readStock(queue, a, 50, 1, 1, 0, writes));
            var full = new Result(Action.IDLE, 2, 4, 0);
            assertEquals(full, readStock(queue, a, 100, 1, 1, 3, writes));
            assertEquals(full, readStock(queue, a, 150, 2, 4, 0, writes));
            assertEquals(List.of(Action.RECOVER, Action.SMELT, Action.BURN, Action.SMELT, Action.SMELT), writes);
            writes.clear();
            assertEquals(Result.BLOCKED, readStock(queue, a, 200, 1, 2, 2, writes));
            assertTrue(writes.isEmpty());
            assertEquals(first, readStock(queue, b, 250, 1, 0, 0, writes));
            assertEquals(List.of(Action.RECOVER), writes);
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

    @ParameterizedTest
    @ValueSource(strings = {"beforeCallback", "lostReply", "afterBurn", "afterSmelt"})
    void aNewQueueCannotResumeAnInterruptedPhysicalAdmission(String cut) throws Exception {
        var pair = new Pair(2);
        pair.pay();
        var paid = Files.readAllBytes(pair.paid.file());
        try (var queue = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(queue.enroll(pair.credit));
            assertTrue(queue.start(pair.pins, pair.checkpoints, List.of(pair.credit), pair.credit,
                    (batch, current) -> switch (cut) {
                        case "afterBurn" -> batch.next(1, 2, 2);
                        case "afterSmelt" -> batch.next(1, 1, 3);
                        case "lostReply" -> throw new IllegalStateException("lost tile acknowledgement");
                        default -> fail("callback before dispatch");
                    }, result -> pair.result = result));
            queue.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            if (!cut.equals("beforeCallback")) queue.pulse(5);
            assertEquals(cut.equals("lostReply") ? Result.BLOCKED : null, pair.result);
        }
        // No state from the old queue or reader. The saved tiles could still
        // present the sealed order from before physical work started.
        pair.result = null;
        var turns = new ArrayList<Integer>();
        try (var fresh = new SlimeworksEnergyFurnaceQueue(reads::add)) {
            assertTrue(fresh.enroll(pair.credit));
            assertTrue(pair.start(fresh, turns));
            fresh.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            fresh.pulse(5);
            assertTrue(turns.isEmpty(), "replayed a physical exchange on restart");
            assertEquals(Result.BLOCKED, pair.result);
            assertTrue(fresh.idle());
        }
        assertArrayEquals(paid, Files.readAllBytes(pair.paid.file()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "missingMirror", "truncated", "oversize", "conflict", "alias",
            "wrongEpoch", "wrongPayment", "symlink"})
    void damagedClaimsNeverIssueOrRecreateAWriter(String damage) throws Exception {
        var pair = new Pair(2);
        pair.pay();
        var claim = new SlimeworksEnergyFurnaceClaim(pair.credit);
        try (var ignored = worker(() -> pair.pins.reviewFurnaceBatch(pair.checkpoints, List.of(pair.credit), claim, () -> true))) { }
        var primary = pair.pins.directory().resolve(pair.epoch + ".sfq");
        var mirror = pair.checkpoints.resolve(pair.epoch + ".sfq");
        var bytes = Files.readAllBytes(primary);
        assertEquals(84, bytes.length);
        assertArrayEquals(bytes, Files.readAllBytes(mirror));
        switch (damage) {
            case "absent" -> Files.delete(primary);
            case "missingMirror" -> Files.delete(mirror);
            case "truncated" -> Files.write(primary, java.util.Arrays.copyOf(bytes, 83));
            case "oversize" -> Files.write(mirror, java.util.Arrays.copyOf(bytes, 85));
            case "conflict" -> {
                bytes[83] ^= 1;
                Files.write(mirror, bytes);
            }
            case "alias", "symlink" -> {
                Files.delete(mirror);
                if (damage.equals("alias")) Files.createLink(mirror, primary);
                else Files.createSymbolicLink(mirror, primary);
            }
            case "wrongEpoch", "wrongPayment" -> {
                bytes[damage.equals("wrongEpoch") ? 4 : 36] ^= 1;
                Files.write(primary, bytes);
                Files.write(mirror, bytes);
            }
            default -> fail(damage);
        }
        for (var candidate : List.of(claim, new SlimeworksEnergyFurnaceClaim(pair.credit))) {
            var failure = assertThrows(java.util.concurrent.ExecutionException.class, () -> worker(() ->
                    pair.pins.reviewFurnaceBatch(pair.checkpoints, List.of(pair.credit), candidate, () -> true)));
            assertInstanceOf(java.io.IOException.class, failure.getCause());
        }
        if (damage.equals("absent")) assertFalse(Files.exists(primary));
        if (damage.equals("missingMirror")) assertFalse(Files.exists(mirror));
    }

    @ParameterizedTest
    @ValueSource(strings = {"spent", "partial", "advance", "revoked"})
    void anotherEnrollmentCanOnlyInspectExhaustedStock(String mode) throws Exception {
        var pair = new Pair(2);
        pair.pay();
        var turns = new ArrayList<Integer>();
        try (var first = new SlimeworksEnergyFurnaceQueue(reads::add);
             var second = new SlimeworksEnergyFurnaceQueue(reads::add);
             var earlier = worker(() -> pair.pins.recoverReviewedFuel(pair.paid, pair.checkpoints, List.of(pair.credit)))) {
            assertTrue(first.enroll(pair.credit));
            assertTrue(second.enroll(pair.credit));
            assertTrue(pair.start(first, turns));
            first.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            var primary = pair.pins.directory().resolve(pair.epoch + ".sfq");
            var saved = Files.readAllBytes(primary);
            assertTrue(earlier.cycleFurnace(1, pair.credit, (batch, current) -> fail("stale snapshot")).isEmpty());

            var inspections = new ArrayList<String>();
            var reader = new PoweredFurnaceBatch.Owner() {
                @Override public Result advance(PoweredFurnaceBatch batch, PoweredFurnaceBatch.Visit current) {
                    return fail("second writer");
                }
                @Override public Result inspectExhausted(PoweredFurnaceBatch batch, BooleanSupplier current) {
                    assertTrue(current.getAsBoolean());
                    inspections.add(batch.receipt());
                    if (mode.equals("revoked")) second.observations.inventoryChanged(Position.of(pair.load));
                    return switch (mode) {
                        case "partial" -> batch.next(1, 1, 0);
                        case "advance" -> batch.next(1, 1, 1);
                        default -> batch.next(2, 4, 0);
                    };
                }
            };
            var replies = new ArrayList<Result>();
            assertTrue(second.start(pair.pins, pair.checkpoints, List.of(pair.credit), pair.credit, reader, replies::add));
            second.pulse(0);
            worker(() -> { reads.remove().run(); return null; });
            second.pulse(5);
            assertEquals(1, inspections.size());
            assertEquals(List.of(mode.equals("spent") ? new Result(Action.IDLE, 2, 4, 0) : Result.BLOCKED), replies);
            assertTrue(second.idle());
            assertArrayEquals(saved, Files.readAllBytes(primary));
            first.pulse(5);
            assertEquals(List.of(2), turns);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"shutdown", "unload", "timeout", "rejection"})
    void abandonedWorkerCannotCreateAClaim(String reason) throws Exception {
        var pair = new Pair(2);
        pair.pay();
        var turns = new ArrayList<Integer>();
        try (var queue = new SlimeworksEnergyFurnaceQueue(task -> {
            reads.add(task);
            if (reason.equals("rejection")) throw new java.util.concurrent.RejectedExecutionException();
        })) {
            assertTrue(queue.enroll(pair.credit));
            assertTrue(pair.start(queue, turns));
            queue.pulse(0);
            switch (reason) {
                case "shutdown" -> queue.close();
                case "unload" -> queue.observations.chunkUnavailable(world, 0, 0);
                case "timeout" -> queue.pulse(600);
                case "rejection" -> assertEquals(Result.BLOCKED, pair.result);
                default -> fail(reason);
            }
            worker(() -> { reads.remove().run(); return null; });
            queue.pulse(605);
            assertTrue(turns.isEmpty());
            assertTrue(Files.notExists(pair.pins.directory().resolve(pair.epoch + ".sfq")));
            assertTrue(Files.notExists(pair.checkpoints.resolve(pair.epoch + ".sfq")));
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
