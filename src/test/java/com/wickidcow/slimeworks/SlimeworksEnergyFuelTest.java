package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Debit;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Input;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Plan;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergyFuelTest {
    private static final UUID EPOCH = new UUID(1, 1), WORLD = new UUID(2, 2);
    private static final UUID GEN = new UUID(3, 3), LOAD = new UUID(4, 4), OP = new UUID(5, 5);
    private static final String DIGEST = "ab".repeat(32);
    @TempDir Path dir;

    private static Input input(int count, long revision, long units) {
        return new Input(EPOCH, GEN, 0, revision, count, DIGEST, "slimeworks:test_fuel", units);
    }

    private static Node generator(long stored) {
        return new Node(GEN, WORLD, -16, 64, 0, Kind.GENERATOR, stored, 20, 0, 5, 0, 0);
    }

    private static class Live implements SlimeworksEnergyFuel.Owner, SlimeworksEnergyFuel.SavedOwner {
        final Thread owner = Thread.currentThread();
        Node consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
        Node generator = generator(10);
        Input slot = input(1, 7, 10);
        long revision = 17;
        UUID expectedGenerator = GEN;
        int fuelReads;
        int probes;
        boolean loaded = true;
        Runnable during = () -> {};

        int calls;
        boolean foreignOperation;
        boolean skipClaim;
        SlimeworksEnergyStore.DebitPermit lastPermit;
        Runnable beforeDebit = () -> {};
        Runnable afterDebit = () -> {};

        Debit saved;
        int savedReads;
        Runnable onSavedRead = () -> {};

        @Override public Debit savedDebit(UUID generator, int slotIndex) {
            assertSame(owner, Thread.currentThread());
            assertEquals(GEN, generator);
            assertEquals(0, slotIndex);
            savedReads++;
            onSavedRead.run();
            if (saved == null) return null;
            var expected = saved.remaining() == 0 ? null
                    : input(saved.remaining(), saved.revision(), saved.plan().input().units());
            return java.util.Objects.equals(expected, slot) ? saved : null;
        }

        @Override public Debit compareAndDebit(SlimeworksEnergyStore.DebitPermit permit) {
            lastPermit = permit;
            Plan expected = permit.plan();
            assertSame(owner, Thread.currentThread());
            calls++;
            beforeDebit.run();
            if (!expected.input().equals(slot)) return null;
            if (skipClaim) return new Debit(expected, slot.revision() + 1, 0, "");
            if (!permit.claim()) return null;
            assertFalse(permit.claim());
            long next = slot.revision() + 1;
            slot = slot.count() == 1 ? null : input(slot.count() - 1, next, slot.units());
            afterDebit.run();
            var plan = foreignOperation
                    ? new Plan(expected.before(), UUID.randomUUID(), expected.tick(), expected.input()) : expected;
            return new Debit(plan, next, slot == null ? 0 : slot.count(), slot == null ? "" : slot.unitSha256());
        }

        @Override public long revision() { assertSame(owner, Thread.currentThread()); return revision; }

        @Override public Input fuel(UUID id) {
            assertSame(owner, Thread.currentThread());
            assertEquals(expectedGenerator, id);
            fuelReads++;
            return slot;
        }

        @Override public Probe probe(Position p) {
            assertSame(owner, Thread.currentThread());
            probes++;
            during.run();
            if (!loaded && p.x() < -16) return Probe.unknown();
            if (p.equals(Position.of(generator))) return Probe.node(generator);
            if (consumer != null && p.equals(Position.of(consumer))) return Probe.node(consumer);
            return Probe.empty();
        }

        State start() {
            return SlimeworksEnergyTickJournal.initialize(EPOCH,
                    SlimeworksEnergyTopology.discover(Position.of(generator), this));
        }

        SlimeworksEnergyFuel.Prepared prepare(State before) {
            return SlimeworksEnergyFuel.prepare(before, OP, 8, slot, this).orElseThrow();
        }
    }

    @Test void simultaneousWorkerReturnsShareTheCurrentTickBudget() throws Exception {
        int limit = SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK;
        var owners = new Live[limit + 2];
        var holds = new SlimeworksEnergyStore.FuelReservation[owners.length];
        var stores = new java.util.ArrayList<SlimeworksEnergyStore>();
        try (var index = new SlimeworksEnergyIndex()) {
            // Separate generators admitted over two ticks. All forced intents return together.
            for (int i = 0; i < owners.length; i++) {
                var live = new Live();
                owners[i] = live;
                var epoch = new UUID(10, i);
                var id = new UUID(11, i);
                live.expectedGenerator = id;
                live.consumer = null;
                live.generator = new Node(id, WORLD, i * 16, 64, 0, Kind.GENERATOR, 10, 20, 0, 5, 0, 0);
                live.slot = new Input(epoch, id, 0, 7, 1, DIGEST, "slimeworks:test_fuel", 10);
                var before = SlimeworksEnergyTickJournal.initialize(epoch,
                        SlimeworksEnergyTopology.discover(Position.of(live.generator), live));
                var prepared = index.prepareFuel(before, new UUID(12, i), 8 + i / limit, live.slot, live).orElseThrow();
                var store = SlimeworksEnergyStore.create(dir, before);
                stores.add(store);
                holds[i] = store.reserveFuel(prepared);
                live.probes = 0;
                live.fuelReads = 0;
            }
            for (int i = 0; i < limit; i++) {
                if (i % 2 == 0) assertTrue(index.recheckFuel(10, holds[i], owners[i]));
                else assertTrue(index.debitFuel(10, holds[i], owners[i]));
                assertTrue(owners[i].probes > 0);
            }
            var waiting = owners[limit];
            var unloading = owners[limit + 1];
            assertFalse(index.debitFuel(10, holds[limit], waiting));
            assertFalse(index.recheckFuel(10, holds[limit + 1], unloading));
            assertFalse(index.debitFuel(9, holds[limit], waiting));
            assertEquals(0, waiting.fuelReads);
            assertEquals(0, unloading.fuelReads);
            assertEquals(0, waiting.probes);
            assertEquals(0, waiting.calls);
            assertEquals(1, waiting.slot.count());
            assertEquals(0, unloading.probes);

            index.chunkUnavailable(WORLD, limit + 1, 0);
            assertFalse(index.recheckFuel(11, holds[limit + 1], unloading));
            assertEquals(0, unloading.probes);
            assertTrue(index.debitFuel(11, holds[limit], waiting));
            assertFalse(index.debitFuel(12, holds[limit], waiting));
            assertEquals(1, waiting.calls);
            assertNull(waiting.slot);
            assertEquals(0, stores.get(limit).recordFuelDebit(holds[limit]).remaining());
        } finally {
            for (var store : stores) store.close();
        }
    }

    @Test void isolatedOwnerCanRetireAfterDebitWithoutLosingWorkerEvidenceOrFundingCredit() throws Exception {
        for (int count : new int[]{4, 1}) {
            var root = Files.createDirectory(dir.resolve("isolated-" + count));
            var live = new Live();
            live.consumer = null;
            live.slot = input(count, 11, 10);
            var before = live.start();
            assertEquals(1, before.nodes().size());
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            var plan = prepared.plan();
            var expected = new Debit(plan, 12, count - 1, count == 1 ? "" : DIGEST);
            try (var worker = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var store = worker.submit(() -> SlimeworksEnergyStore.create(root, before)).get(5, TimeUnit.SECONDS);
                try {
                    var hold = worker.submit(() -> store.reserveFuel(prepared)).get(5, TimeUnit.SECONDS);
                    assertTrue(index.debitFuel(8, hold, live));
                    assertFalse(index.debitFuel(8, hold, live));
                    index.close();
                    live.saved = expected;
                    assertFalse(index.confirmFuelSave(9, hold, live));
                    worker.submit(() -> {
                        assertEquals(expected, store.recordFuelDebit(hold));
                        assertThrows(IOException.class, () -> store.recordFuelDebit(hold));
                        assertThrows(IOException.class, () -> store.recordFuelCredit(hold));
                        return null;
                    }).get(5, TimeUnit.SECONDS);
                } finally {
                    worker.submit(() -> { store.close(); return null; }).get(5, TimeUnit.SECONDS);
                }
                var receipt = worker.submit(() -> SlimeworksEnergyStore.inspectFuelEvidence(root, EPOCH, 0))
                        .get(5, TimeUnit.SECONDS);
                assertEquals(expected, receipt);
                try (var restarted = new SlimeworksEnergyIndex()) {
                    assertTrue(restarted.matchesSavedFuel(1, receipt, live));
                }
                assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
                assertEquals(1, live.calls);
                assertEquals(count - 1, live.slot == null ? 0 : live.slot.count());
                assertEquals(10, live.generator.stored());
            }
        }
    }

    @Test void restartComparesBothReceiptStagesWithoutReplayingOrUnfencing() throws Exception {
        for (int count : new int[]{1, 64}) {
            for (var stage : new String[]{"intent", "debit", "credit"}) {
                Path root = Files.createDirectory(dir.resolve(stage + count));
                var live = new Live();
                live.slot = input(count, 7, 10);
                var before = live.start();
                var pending = root.resolve(EPOCH + ".pending");
                var checkpoint = root.resolve(EPOCH + ".swe");
                SlimeworksEnergyFuel.Evidence expected;
                try (var index = new SlimeworksEnergyIndex();
                     var store = SlimeworksEnergyStore.create(root, before)) {
                    var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
                    var hold = store.reserveFuel(prepared);
                    assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelEvidence(root, EPOCH, 0));
                    // Even an exact physical edit with no durable debit is ambiguous.
                    assertTrue(index.debitFuel(8, hold, live));
                    expected = prepared.plan();
                    if (!stage.equals("intent")) {
                        live.saved = store.recordFuelDebit(hold);
                        expected = live.saved;
                        if (stage.equals("credit")) {
                            assertTrue(index.confirmFuelSave(9, hold, live));
                            expected = store.recordFuelCredit(hold);
                        }
                    }
                }
                byte[] original = Files.readAllBytes(checkpoint);
                byte[] evidence = Files.readAllBytes(pending);
                assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelEvidence(root, EPOCH, 1));
                var worker = new FutureTask<>(() -> SlimeworksEnergyStore.inspectFuelEvidence(root, EPOCH, 0));
                Thread.startVirtualThread(worker);
                var snapshot = worker.get(5, TimeUnit.SECONDS);
                assertEquals(expected, snapshot);
                live.savedReads = live.probes = 0;
                try (var restarted = new SlimeworksEnergyIndex()) {
                    boolean recorded = !stage.equals("intent");
                    assertEquals(recorded, restarted.matchesSavedFuel(1, snapshot, live));
                    assertEquals(recorded ? 2 : 0, live.savedReads);
                    assertEquals(recorded, live.probes > 0);
                    assertTrue(live.probes <= SlimeworksEnergyTopology.MAX_PROBES);
                    assertFalse(restarted.watchingFuel());
                }
                assertEquals(1, live.calls);
                assertEquals(count - 1, live.slot == null ? 0 : live.slot.count());
                assertEquals(10, live.generator.stored());
                assertArrayEquals(original, Files.readAllBytes(checkpoint));
                assertArrayEquals(evidence, Files.readAllBytes(pending));
                assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
            }
        }
    }

    @Test void originalFuelReceiptsRemainReadOnlyAndKeepTheirTileMarker() throws Exception {
        // Real SWF v1 intent, debit and credit captured from b34c5fb8 before changing the writer.
        byte[] bytes = java.util.Base64.getDecoder().decode(
                "U1dGAQAAAAAAAAAFAAAAAAAAAAUAAAAAAAAACAAAAAAAAAABAAAAAAAAAAEAAAAAAAAAAwAAAAAAAAADAAAAAAAA" +
                "AAAAAAAHAAAAAQBAYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFi" +
                "YWJhYmFiYWJhYgAUc2xpbWV3b3Jrczp0ZXN0X2Z1ZWwAAAAAAAAACgAAAAAAAAAAAAAACgAAAAAAAAAUICZ8Qf+y" +
                "0hDjM0qZKkIuxd7Kf6913kdvLWR5iUnJtgN/i9reikI5Q2Q0m4/aBQMJTUanPbY2HjP9KkP2wTzY+lNXRAEAAAAA" +
                "AAAACAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAOHocZAtZcllPwQgMPFdSDX4qsiBCApmgp3y" +
                "ecsSklc2U1dDAQAAAAAAAAAKAAAAAAAAAAoAAAAAAAAAFFaj91d/L896LO5v1GCToKiNfG2jHarCMW7Vk6BUXi5N");
        var live = new Live();
        var before = live.start();
        var plan = live.prepare(before).plan();
        var debit = new Debit(plan, 8, 0, "");
        assertEquals("ad9147bef24505156e054cc24ad6b3acce0cdaa62a2488473fae9cfe27e19134",
                java.util.HexFormat.of().formatHex(SlimeworksEnergyFuel.slotMarker(debit)));
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            assertEquals(before, store.snapshot());
        }
        var pending = dir.resolve(EPOCH + ".pending");
        for (int length : new int[]{256, 336, 396}) {
            byte[] original = Arrays.copyOf(bytes, length);
            Files.write(pending, original);
            var expected = switch (length) {
                case 256 -> plan;
                case 336 -> debit;
                default -> SlimeworksEnergyFuel.Credit.forDebit(debit);
            };
            assertEquals(expected, SlimeworksEnergyStore.inspectFuelEvidence(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
            assertEquals(0, Files.size(dir.resolve(EPOCH + ".lock")));
            assertArrayEquals(original, Files.readAllBytes(pending));
        }
    }

    @Test void losingTheEntirePendingFileCannotReopenOldBalances() throws Exception {
        for (String stage : new String[]{"intent", "debit", "credit"}) {
            var root = Files.createDirectory(dir.resolve(stage));
            var live = new Live();
            var before = live.start();
            try (var index = new SlimeworksEnergyIndex();
                 var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow());
                if (!stage.equals("intent")) {
                    assertTrue(index.debitFuel(8, hold, live));
                    live.saved = store.recordFuelDebit(hold);
                    if (stage.equals("credit")) {
                        assertTrue(index.confirmFuelSave(9, hold, live));
                        store.recordFuelCredit(hold);
                    }
                }
            }
            var checkpoint = root.resolve(EPOCH + ".swe");
            var original = Files.readAllBytes(checkpoint);
            var pending = root.resolve(EPOCH + ".pending");
            Files.delete(pending);
            assertThrows(IOException.class, () -> {
                try (var ignored = SlimeworksEnergyStore.reopen(root, EPOCH, 0)) {}
            }, stage);
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelEvidence(root, EPOCH, 0));
            assertTrue(Files.notExists(pending));
            assertArrayEquals(original, Files.readAllBytes(checkpoint));
        }
    }

    @Test void completeEarlierReceiptsCannotReplaceALaterFuelStage() throws Exception {
        var live = new Live();
        var before = live.start();
        var pending = dir.resolve(EPOCH + ".pending");
        var marker = dir.resolve(EPOCH + ".lock");
        byte[] intent, debit;
        SlimeworksEnergyFuel.Credit credit;
        try (var index = new SlimeworksEnergyIndex();
             var store = SlimeworksEnergyStore.create(dir, before)) {
            var hold = store.reserveFuel(index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow());
            intent = Files.readAllBytes(pending);
            assertTrue(index.debitFuel(8, hold, live));
            live.saved = store.recordFuelDebit(hold);
            debit = Files.readAllBytes(pending);
            assertTrue(index.confirmFuelSave(9, hold, live));
            credit = store.recordFuelCredit(hold);
        }
        var complete = Files.readAllBytes(pending);
        var witness = Files.readAllBytes(marker);
        for (var previous : new byte[][]{intent, debit}) {
            Files.write(pending, previous);
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelEvidence(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelDebit(dir, EPOCH, 0));
            assertArrayEquals(previous, Files.readAllBytes(pending));
            assertArrayEquals(witness, Files.readAllBytes(marker));
        }
        Files.write(pending, complete);
        var changed = witness.clone();
        changed[changed.length - 1] ^= 1;
        for (var bad : new byte[][]{new byte[0], intent, debit, changed,
                Arrays.copyOf(witness, witness.length - 1), new byte[SlimeworksEnergyFuel.MAX_WITH_CREDIT + 1]}) {
            Files.write(marker, bad);
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelCredit(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelEvidence(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
            assertArrayEquals(bad, Files.readAllBytes(marker));
            assertArrayEquals(complete, Files.readAllBytes(pending));
        }
        Files.write(marker, witness);
        assertEquals(credit, SlimeworksEnergyStore.inspectFuelCredit(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
    }

    @Test void restartRejectsEveryTornSuffixAndCorruptionWithoutDowngradingEvidence() throws Exception {
        var live = new Live();
        var before = live.start();
        var pending = dir.resolve(EPOCH + ".pending");
        int intentEnd, debitEnd;
        try (var index = new SlimeworksEnergyIndex();
             var store = SlimeworksEnergyStore.create(dir, before)) {
            var hold = store.reserveFuel(index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow());
            intentEnd = Math.toIntExact(Files.size(pending));
            assertTrue(index.debitFuel(8, hold, live));
            live.saved = store.recordFuelDebit(hold);
            debitEnd = Math.toIntExact(Files.size(pending));
            assertTrue(index.confirmFuelSave(9, hold, live));
            store.recordFuelCredit(hold);
        }
        var full = Files.readAllBytes(pending);
        var image = Files.readAllBytes(dir.resolve(EPOCH + ".swe"));
        for (int i = 0; i < full.length; i++) {
            var damaged = full.clone();
            damaged[i] ^= 1;
            assertThrows(IOException.class, () -> SlimeworksEnergyFuel.inspectEvidence(damaged, before, image));
            if (i == intentEnd || i == debitEnd) continue;
            var torn = Arrays.copyOf(full, i);
            assertThrows(IOException.class, () -> SlimeworksEnergyFuel.inspectEvidence(torn, before, image));
        }
        for (int length : new int[]{intentEnd + 1, debitEnd + 1, full.length + 1,
                SlimeworksEnergyFuel.MAX_WITH_CREDIT + 1}) {
            Files.write(pending, Arrays.copyOf(full, length));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelEvidence(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        }
    }

    private static <T> T worker(Callable<T> task) throws Exception {
        var future = new FutureTask<>(task);
        Thread.startVirtualThread(future);
        return future.get(5, TimeUnit.SECONDS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rollback", "replace", "missing", "torn", "intact"})
    void pinnedCreditRequiresTheExactMirroredReceipt(String mode) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var first = worker(pins::current);
        var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        var pending = root.resolve(EPOCH + ".pending");
        var marker = root.resolve(EPOCH + ".lock");
        var image = root.resolve(EPOCH + ".swe");
        var bytes = Files.readAllBytes(image);
        var full = Files.readAllBytes(pending);
        var sealed = worker(() -> pins.sealFuel(first, root, List.of(credit)));
        int trailer = SlimeworksEnergyFuel.MAX_WITH_CREDIT - SlimeworksEnergyFuel.MAX_WITH_DEBIT;
        var debit = Arrays.copyOf(full, full.length - trailer);
        switch (mode) {
            case "rollback" -> {
                Files.write(marker, debit);
                Files.write(pending, debit);
                assertEquals(live.saved, SlimeworksEnergyStore.inspectFuelEvidence(root, EPOCH, 0));
                // Even an independent observation matching the older bytes cannot downgrade the pin.
                assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                        () -> worker(() -> pins.reviewFuel(sealed, root, List.of(live.saved)))).getCause());
            }
            case "replace" -> {
                var other = new Plan(live.start(), UUID.randomUUID(), 8, live.saved.plan().input());
                var alternate = SlimeworksEnergyFuel.encode(other, bytes);
                Files.write(marker, alternate);
                Files.write(pending, alternate);
                assertEquals(other, SlimeworksEnergyStore.inspectFuelEvidence(root, EPOCH, 0));
            }
            case "missing" -> {
                Files.delete(pending);
                Files.write(marker, new byte[0]);
            }
            case "torn" -> Files.write(marker, debit);
            case "intact" -> { }
            default -> fail(mode);
        }
        var reopened = new SlimeworksEnergyPins(pins.directory(), Thread.currentThread());
        if (!mode.equals("intact")) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> reopened.reviewFuel(sealed, root, List.of(credit)))).getCause());
            var failure = assertThrows(ExecutionException.class, () -> worker(() -> reopened.recover(root)));
            assertInstanceOf(IOException.class, failure.getCause());
        } else {
            try (var index = worker(() -> reopened.recover(root))) {
                assertTrue(index.matchesSavedFuel(1, credit, live));
                assertTrue(index.observe(live.start()).isEmpty());
            }
        }
        assertEquals(sealed, worker(reopened::current));
        assertArrayEquals(bytes, Files.readAllBytes(image));
        assertEquals(1, live.calls);
        assertEquals(10, live.generator.stored());
    }

    @ParameterizedTest
    @ValueSource(strings = {"debit", "credit"})
    void sealedReviewPreservesTransferTurnAndNeverPaysOrReleases(String stage) throws Exception {
        var root = Files.createDirectory(dir.resolve("components"));
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var live = new Live();
        var initial = live.start();
        var first = worker(() -> pins.provision(List.of(initial)));
        var ticket = SlimeworksEnergyCheckpoint.canonical(initial, 8);
        SlimeworksEnergyFuel.Evidence receipt;
        try (var store = SlimeworksEnergyStore.create(root, initial);
             var index = new SlimeworksEnergyIndex()) {
            assertTrue(store.reserve(ticket).revalidate(EPOCH, live));
            var before = store.settle(ticket, 18).after();
            live.generator = before.nodes().get(GEN);
            live.revision = 18;
            var hold = store.reserveFuel(index.prepareFuel(before, OP, 9, live.slot, live).orElseThrow());
            assertTrue(index.debitFuel(9, hold, live));
            live.saved = store.recordFuelDebit(hold);
            if (stage.equals("credit")) {
                assertTrue(index.confirmFuelSave(10, hold, live));
                receipt = store.recordFuelCredit(hold);
            } else {
                receipt = live.saved;
            }
        }

        var expected = List.of(receipt);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.reviewFuel(first, root, expected))).getCause());
        var sealed = worker(() -> pins.sealFuel(first, root, expected));
        assertThrows(IllegalStateException.class, () -> pins.reviewFuel(sealed, root, expected));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.reviewFuel(first, root, expected))).getCause());
        SlimeworksEnergyFuel.Evidence wrong = stage.equals("credit")
                ? live.saved : SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.reviewFuel(sealed, root, List.of(wrong)))).getCause());

        var files = List.of(root.resolve(EPOCH + ".swe"), root.resolve(EPOCH + ".pending"),
                root.resolve(EPOCH + ".lock"), sealed.file(), pins.directory().resolve("active.pin"));
        var original = new ArrayList<byte[]>();
        for (var file : files) original.add(Files.readAllBytes(file));
        var review = worker(() -> pins.reviewFuel(sealed, root, expected));
        long isolated = stage.equals("credit") ? 10 : 0;
        assertEquals(Map.of(EPOCH, new SlimeworksEnergyPins.FuelReview(sealed.sha256(), OP, GEN, 9, 1,
                5, isolated, 0, Map.of(GEN, 5 + isolated, LOAD, 0L), null, null, false)), review);
        assertThrows(UnsupportedOperationException.class, review::clear);
        assertThrows(UnsupportedOperationException.class, () -> review.get(EPOCH).projectedBalances().clear());
        assertEquals(review, worker(() -> pins.reviewFuel(sealed, root, expected)));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 2));
        for (int i = 0; i < files.size(); i++) assertArrayEquals(original.get(i), Files.readAllBytes(files.get(i)));
        if (stage.equals("credit")) {
            var posted = worker(() -> pins.postCredit(sealed, root, expected, OP));
            var frozen = worker(() -> pins.reviewFuel(posted, root, expected)).get(EPOCH);
            assertEquals(15, frozen.postedBalance());
            assertEquals(1, frozen.completedTransfers());
            assertEquals(review.get(EPOCH).projectedBalances(), frozen.projectedBalances());
            try (var index = worker(() -> pins.recoverReviewedFuel(posted, root, expected))) {
                var request = index.preparePostedTransfer(1, 10, (SlimeworksEnergyFuel.Credit) receipt, live)
                        .orElseThrow();
                var reserved = worker(() -> pins.reservePostedTransfer(request));
                var pending = worker(() -> pins.reviewFuel(reserved, root, expected)).get(EPOCH);
                assertEquals(1, pending.completedTransfers());
                assertEquals(2, pending.reservation().storeRevision());
                assertEquals(frozen.projectedBalances(), pending.reservation().before());
                assertEquals(10, pending.reservation().after().get(GEN));
            }
        }
        assertEquals(1, live.calls);
    }

    @Test void fullRosterBindsOnlyTheObservedDebitWithoutChangingOwnerFloors() throws Exception {
        var live = new Live();
        live.slot = input(4, 7, 10);
        try (var ignored = recoverFuel(live, "full")) { }
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var first = worker(pins::current);
        var before = first.read();
        var root = dir.resolve("components");
        assertThrows(IllegalStateException.class, () -> pins.sealFuel(first, root, List.of(live.saved)));
        var sealed = worker(() -> pins.sealFuel(first, root, List.of(live.saved)));
        var after = sealed.read();
        assertNotEquals(first, sealed);
        assertEquals(32, after.size());
        assertEquals(3848, Files.size(sealed.file()));
        for (int i = 0; i < before.size(); i++) {
            var previous = before.get(i);
            var current = after.get(i);
            assertEquals(previous.epoch(), current.epoch());
            assertEquals(previous.floor(), current.floor());
            assertEquals(previous.installations(), current.installations());
            assertEquals(previous.floorState(), current.floorState());
            assertEquals(EPOCH.equals(current.epoch()), current.fuelDigest() != null);
        }
        try (var index = worker(() -> pins.recover(root))) {
            assertTrue(index.matchesSavedFuel(1, live.saved, live));
            assertTrue(index.observe(live.start()).isEmpty());
        }
        for (var expected : List.of(first, sealed)) {
            var refusal = assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.sealFuel(expected, root, List.of(live.saved))));
            assertInstanceOf(IOException.class, refusal.getCause());
        }
        assertEquals(sealed, worker(pins::current));
        assertEquals(3, live.slot.count());
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrongStage", "wrongOperation", "duplicate", "empty", "intent", "torn", "absent"})
    void failedSealLeavesBothAuthorityFilesUntouched(String fault) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "debit")) { }
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var root = dir.resolve("components");
        var first = worker(pins::current);
        var debit = live.saved;
        var plan = debit.plan();
        List<SlimeworksEnergyFuel.Evidence> observations = switch (fault) {
            case "wrongStage" -> List.of(SlimeworksEnergyFuel.Credit.forDebit(debit));
            case "wrongOperation" -> List.of(new Debit(new Plan(plan.before(), UUID.randomUUID(), 8, plan.input()),
                    debit.revision(), 0, ""));
            case "duplicate" -> List.of(debit, debit);
            case "empty" -> List.of();
            case "intent" -> List.of(plan);
            case "torn" -> {
                Files.write(root.resolve(EPOCH + ".lock"), new byte[]{1});
                yield List.of(debit);
            }
            case "absent" -> {
                Files.delete(root.resolve(EPOCH + ".pending"));
                Files.write(root.resolve(EPOCH + ".lock"), new byte[0]);
                yield List.of(debit);
            }
            default -> throw new AssertionError(fault);
        };
        var failure = assertThrows(ExecutionException.class, () -> worker(() -> pins.sealFuel(first, root, observations)));
        assertInstanceOf(IOException.class, failure.getCause());
        assertEquals(first, worker(pins::current));
        assertTrue(Files.notExists(pins.directory().resolve("next.swr")));
        assertTrue(Files.notExists(pins.directory().resolve("next.pin")));
    }

    @Test void losingBothFuelCopiesCannotReopenThePathToAnOrdinaryPinAdvance() throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "debit")) { }
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var root = dir.resolve("components");
        var first = worker(pins::current);
        var sealed = worker(() -> pins.sealFuel(first, root, List.of(live.saved)));
        Files.delete(root.resolve(EPOCH + ".pending"));
        Files.write(root.resolve(EPOCH + ".lock"), new byte[0]);
        var ticket = SlimeworksEnergyCheckpoint.canonical(live.start(), 9);
        Files.write(root.resolve(EPOCH + ".swe"), SlimeworksEnergyCheckpoint.transfer(ticket, -1));
        var refused = assertThrows(ExecutionException.class,
                () -> worker(() -> pins.advance(sealed, root, List.of(ticket.pending()))));
        assertInstanceOf(IOException.class, refused.getCause());
        assertEquals(sealed, worker(pins::current));

        // Even after the roster move, the predecessor still pins the lost debit.
        var backup = Files.readAllBytes(sealed.file());
        var proposal = List.of(ticket.pending());
        var staged = SlimeworksEnergyRoster.create(pins.directory().resolve("next.swr"), proposal);
        Files.move(staged.file(), sealed.file(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        var pending = pins.directory().resolve("next.pin");
        Files.write(pending, java.util.HexFormat.of().parseHex(staged.sha256()));
        var blocked = assertThrows(ExecutionException.class,
                () -> worker(() -> pins.finishInterruptedAdvance(sealed, root, proposal, backup)));
        assertInstanceOf(IOException.class, blocked.getCause());
        assertArrayEquals(java.util.HexFormat.of().parseHex(sealed.sha256()),
                Files.readAllBytes(pins.directory().resolve("active.pin")));
        assertArrayEquals(java.util.HexFormat.of().parseHex(staged.sha256()), Files.readAllBytes(pending));
    }

    // Recreate both durable boundaries from an actual publication. Preserve the
    // original backup separately so recovery cannot rely on the installed roster.
    private static void interruptSeal(SlimeworksEnergyPins pins, SlimeworksEnergyRoster before,
                                      byte[] backup, boolean moved) throws IOException {
        var active = pins.directory().resolve("active.pin");
        Files.move(active, pins.directory().resolve("next.pin"));
        Files.write(active, java.util.HexFormat.of().parseHex(before.sha256()));
        if (!moved) {
            Files.move(before.file(), pins.directory().resolve("next.swr"));
            Files.write(before.file(), backup);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interruptedFirstSealHasOneWinnerAndNeverReleasesAnOwner(boolean moved) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, moved ? "fullCredit" : "full")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var before = worker(pins::current);
        var backup = Files.readAllBytes(before.file());
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(
                moved ? SlimeworksEnergyFuel.Credit.forDebit(live.saved) : live.saved);
        var sealed = worker(() -> pins.sealFuel(before, root, receipts));
        var original = authorityImages(pins);
        var components = directoryImages(root);
        interruptSeal(pins, before, backup, moved);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.recover(root))).getCause());
        assertThrows(IllegalStateException.class, () -> pins.finishInterruptedSeal(before, root, receipts, backup));
        assertSingleWinner(() -> pins.finishInterruptedSeal(before, root, receipts, backup));
        assertEquals(original, authorityImages(pins));
        assertEquals(sealed, worker(pins::current));
        assertEquals(0, worker(() -> pins.reviewFuel(sealed, root, receipts)).get(EPOCH).postedBalance());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.finishInterruptedSeal(before, root, receipts, backup))).getCause());
        try (var held = worker(() -> pins.recover(root))) {
            assertTrue(held.observe(live.start()).isEmpty());
        }
        assertEquals(components, directoryImages(root));
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"noBackup", "wrongBackup", "oversize", "shortPin", "missingMirror",
            "wrongReceipt", "changedOriginal", "combinedPosting", "noNewSeal"})
    void rejectedSealCompletionPreservesAllEvidence(String fault) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var before = worker(pins::current);
        var backup = Files.readAllBytes(before.file());
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(SlimeworksEnergyFuel.Credit.forDebit(live.saved));
        var sealed = worker(() -> pins.sealFuel(before, root, receipts));
        // This successor has a valid pin, matching receipts and a legitimate posting.
        // A seal alone cannot authorize the additional change.
        if (fault.equals("combinedPosting")) worker(() -> pins.postCredit(sealed, root, receipts, OP));
        boolean replay = fault.equals("noNewSeal");
        var original = replay ? sealed : before;
        var image = replay ? Files.readAllBytes(sealed.file()) : backup;
        interruptSeal(pins, original, image, !fault.equals("changedOriginal"));
        switch (fault) {
            case "shortPin" -> Files.write(pins.directory().resolve("next.pin"), new byte[31]);
            case "missingMirror" -> Files.delete(root.resolve(EPOCH + ".pending"));
            case "changedOriginal" -> Files.write(before.file(), new byte[8]);
            case "wrongBackup" -> backup[backup.length - 1] ^= 1;
        }
        var supplied = switch (fault) {
            case "noBackup" -> null;
            case "oversize" -> new byte[5417];
            default -> image;
        };
        var evidence = fault.equals("wrongReceipt") ? List.<SlimeworksEnergyFuel.Evidence>of(live.saved) : receipts;
        var authority = authorityImages(pins);
        var components = directoryImages(root);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.finishInterruptedSeal(original, root, evidence, supplied))).getCause());
        assertEquals(authority, authorityImages(pins));
        assertEquals(components, directoryImages(root));
    }

    @Test void addingASecondReceiptCannotRemoveOrRewriteTheFirst() throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "full")) { }
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var root = dir.resolve("components");
        var original = worker(pins::current);
        var first = worker(() -> pins.sealFuel(original, root, List.of(live.saved)));
        var epoch = new UUID(7, 1);
        var image = Files.readAllBytes(root.resolve(epoch + ".swe"));
        var state = SlimeworksEnergyCheckpoint.restore(image, epoch);
        var input = new Input(epoch, new UUID(6, 1), 0, 5, 1, DIGEST, "slimeworks:test_fuel", 10);
        var plan = new Plan(state, new UUID(8, 1), 12, input);
        var second = new Debit(plan, 6, 0, "");
        var intent = SlimeworksEnergyFuel.encode(plan, image);
        var receipt = new java.io.ByteArrayOutputStream();
        receipt.write(intent);
        receipt.write(SlimeworksEnergyFuel.debitTrailer(second, intent));
        Files.write(root.resolve(epoch + ".lock"), receipt.toByteArray());
        Files.write(root.resolve(epoch + ".pending"), receipt.toByteArray());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.reviewFuel(first, root, List.of(live.saved, second)))).getCause());
        var missing = assertThrows(ExecutionException.class,
                () -> worker(() -> pins.sealFuel(first, root, List.of(second))));
        assertInstanceOf(IOException.class, missing.getCause());

        var pending = root.resolve(EPOCH + ".pending");
        var marker = root.resolve(EPOCH + ".lock");
        var saved = Files.readAllBytes(pending);
        Files.delete(pending);
        Files.write(marker, new byte[0]);
        var lost = assertThrows(ExecutionException.class,
                () -> worker(() -> pins.sealFuel(first, root, List.of(second))));
        assertInstanceOf(IOException.class, lost.getCause());
        assertEquals(first, worker(pins::current));
        Files.write(pending, saved);
        Files.write(marker, saved);
        var both = worker(() -> pins.sealFuel(first, root, List.of(second, live.saved)));
        assertEquals(2, both.read().stream().filter(row -> row.fuelDigest() != null).count());
        assertEquals(2, worker(() -> pins.reviewFuel(both, root, List.of(live.saved, second))).size());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.reviewFuel(both, root, List.of(live.saved)))).getCause());
        try (var index = worker(() -> pins.recover(root))) {
            assertTrue(index.matchesSavedFuel(1, live.saved, live));
            assertTrue(index.observe(state).isEmpty());
        }
    }

    private static void assertSingleWinner(Callable<SlimeworksEnergyRoster> action) throws Exception {
        var start = new CountDownLatch(1);
        Callable<Boolean> attempt = () -> {
            start.await();
            try {
                action.call();
                return true;
            } catch (IOException refused) {
                return false;
            }
        };
        var left = new FutureTask<>(attempt);
        var right = new FutureTask<>(attempt);
        Thread.startVirtualThread(left);
        Thread.startVirtualThread(right);
        start.countDown();
        assertNotEquals(left.get(5, TimeUnit.SECONDS), right.get(5, TimeUnit.SECONDS));
    }

    @Test void competingPostersCannotDoubleCreditOrAdvanceTheTransferTurn() throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var first = worker(pins::current);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(SlimeworksEnergyFuel.Credit.forDebit(live.saved));
        var sealed = worker(() -> pins.sealFuel(first, root, receipts));
        var files = List.of(root.resolve(EPOCH + ".swe"), root.resolve(EPOCH + ".pending"), root.resolve(EPOCH + ".lock"));
        var original = new ArrayList<byte[]>();
        for (var file : files) original.add(Files.readAllBytes(file));
        assertThrows(IllegalStateException.class, () -> pins.postCredit(sealed, root, receipts, OP));

        assertSingleWinner(() -> pins.postCredit(sealed, root, receipts, OP));

        // The successful writer lost its acknowledgement. Neither pin can authorize another posting.
        var restarted = new SlimeworksEnergyPins(pins.directory(), Thread.currentThread());
        var posted = worker(restarted::current);
        assertNotEquals(sealed, posted);
        for (var expected : List.of(sealed, posted)) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> restarted.postCredit(expected, root, receipts, OP))).getCause());
        }
        var review = worker(() -> restarted.reviewFuel(posted, root, receipts)).get(EPOCH);
        assertEquals(20, review.postedBalance());
        assertEquals(Map.of(GEN, 20L, LOAD, 0L), review.projectedBalances());
        assertEquals(0, review.completedTransfers());
        assertEquals(posted, worker(restarted::current));
        try (var index = worker(() -> restarted.recover(root))) {
            assertTrue(index.matchesSavedFuel(1, receipts.getFirst(), live));
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
        for (int i = 0; i < files.size(); i++) assertArrayEquals(original.get(i), Files.readAllBytes(files.get(i)));
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"debit", "unsealed", "unknown", "missing", "damaged", "interrupted"})
    void invalidPostingLeavesTheAuthorityUntouched(String mode) throws Exception {
        var live = new Live();
        boolean debitOnly = mode.equals("debit");
        try (var ignored = recoverFuel(live, debitOnly ? "debit" : "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var first = worker(pins::current);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(debitOnly
                ? live.saved : SlimeworksEnergyFuel.Credit.forDebit(live.saved));
        var current = mode.equals("unsealed") ? first : worker(() -> pins.sealFuel(first, root, receipts));
        var roster = Files.readAllBytes(current.file());
        var pin = pins.directory().resolve("active.pin");
        var digest = Files.readAllBytes(pin);
        if (mode.equals("missing")) Files.delete(root.resolve(EPOCH + ".pending"));
        if (mode.equals("damaged")) Files.write(root.resolve(EPOCH + ".lock"), new byte[]{1});
        if (mode.equals("interrupted")) Files.write(pins.directory().resolve("next.pin"), digest);
        var operation = mode.equals("unknown") ? UUID.randomUUID() : OP;
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.postCredit(current, root, receipts, operation))).getCause());
        assertArrayEquals(roster, Files.readAllBytes(current.file()));
        assertArrayEquals(digest, Files.readAllBytes(pin));
        assertTrue(Files.notExists(pins.directory().resolve("next.swr")));
        if (mode.equals("interrupted")) assertArrayEquals(digest, Files.readAllBytes(pins.directory().resolve("next.pin")));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 19, SlimeworksEnergyNetwork.MAX_UNITS + 1})
    void evenARehashedPostingMustMatchTheCredit(long forged) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(SlimeworksEnergyFuel.Credit.forDebit(live.saved));
        var sealed = worker(() -> pins.sealFuel(pins.current(), root, receipts));
        var posted = worker(() -> pins.postCredit(sealed, root, receipts, OP));
        var bytes = Files.readAllBytes(posted.file());
        java.nio.ByteBuffer.wrap(bytes).putLong(bytes.length - Long.BYTES, forged);
        Files.write(posted.file(), bytes);
        var digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
        Files.write(pins.directory().resolve("active.pin"), digest);
        var altered = new SlimeworksEnergyRoster(posted.file(), java.util.HexFormat.of().formatHex(digest));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.reviewFuel(altered, root, receipts))).getCause());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.recover(root))).getCause());
    }

    @ParameterizedTest
    @ValueSource(strings = {"posted", "reserved", "duplicate"})
    void laterSealsPreserveTheFirstPostingAndRejectReusedOperations(String mode) throws Exception {
        boolean duplicate = mode.equals("duplicate");
        var live = new Live();
        try (var ignored = recoverFuel(live, "fullCredit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        var sealed = worker(() -> pins.sealFuel(pins.current(), root, List.of(credit)));
        var posted = worker(() -> pins.postCredit(sealed, root, List.of(credit), OP));
        assertEquals(4104, Files.size(posted.file()));
        SlimeworksEnergyRoster expectedPin;
        if (mode.equals("reserved")) {
            try (var index = worker(() -> pins.recoverReviewedFuel(posted, root, List.of(credit)))) {
                var request = index.preparePostedTransfer(1, 9, credit, live).orElseThrow();
                expectedPin = worker(() -> pins.reservePostedTransfer(request));
            }
        } else {
            expectedPin = posted;
        }
        var previous = expectedPin.read();

        var epoch = new UUID(7, 1);
        var operation = duplicate ? OP : new UUID(8, 1);
        var second = recordSecondCredit(root, epoch, operation);
        var state = second.debit().plan().before();

        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(credit, second);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.postCredit(expectedPin, root, receipts, operation))).getCause());
        var backup = Files.readAllBytes(expectedPin.file());
        var both = worker(() -> pins.sealFuel(expectedPin, root, receipts));
        interruptSeal(pins, expectedPin, backup, mode.equals("reserved"));
        assertEquals(both, worker(() -> pins.finishInterruptedSeal(expectedPin, root, receipts, backup)));
        if (duplicate) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.postCredit(both, root, receipts, operation))).getCause());
            assertEquals(both, worker(pins::current));
            var held = worker(() -> pins.reviewFuel(both, root, receipts));
            assertEquals(20, held.get(EPOCH).postedBalance());
            assertEquals(0, held.get(epoch).postedBalance());
            return;
        }
        var updated = worker(() -> pins.postCredit(both, root, receipts, operation));
        // An interruption during the second posting must preserve the prior row exactly.
        var active = pins.directory().resolve("active.pin");
        var pending = pins.directory().resolve("next.pin");
        Files.move(active, pending);
        Files.write(active, java.util.HexFormat.of().parseHex(both.sha256()));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.finishInterruptedPost(both, root, receipts, OP))).getCause());
        assertEquals(updated, worker(() -> pins.finishInterruptedPost(both, root, receipts, operation)));
        var rows = updated.read();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).epoch().equals(epoch)) assertEquals(10, rows.get(i).postedBalance());
            else assertEquals(previous.get(i), rows.get(i));
        }
        var reviews = worker(() -> pins.reviewFuel(updated, root, receipts));
        assertEquals(20, reviews.get(EPOCH).postedBalance());
        assertEquals(10, reviews.get(epoch).postedBalance());
        assertEquals(mode.equals("reserved"), reviews.get(EPOCH).reservation() != null);
        if (mode.equals("reserved")) {
            // Both the predecessor and successor are v5. Completing the second
            // reservation cannot let the first operation claim its tick instead.
            var staged = SlimeworksEnergyRoster.reservePosted(rows, second, 13)
                    .install(pins.directory().resolve("next.swr"));
            Files.write(pending, java.util.HexFormat.of().parseHex(staged.sha256()));
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.finishInterruptedReservation(updated, root, receipts, OP, 9))).getCause());
            var completed = worker(() -> pins.finishInterruptedReservation(updated, root, receipts, operation, 13));
            var after = worker(() -> pins.reviewFuel(completed, root, receipts));
            assertEquals(reviews.get(EPOCH).reservation(), after.get(EPOCH).reservation());
            assertEquals(4, after.get(epoch).reservation().after().get(new UUID(9, 1)));
            assertEquals(6, after.get(epoch).reservation().after().get(new UUID(6, 1)));
            assertEquals(0, after.get(epoch).completedTransfers());
        }
        try (var index = worker(() -> pins.recover(root))) {
            assertTrue(index.observe(state).isEmpty());
            assertTrue(index.observe(live.start()).isEmpty());
        }
    }

    private static SlimeworksEnergyFuel.Credit recordSecondCredit(Path root, UUID epoch, UUID operation)
            throws IOException {
        var image = Files.readAllBytes(root.resolve(epoch + ".swe"));
        var state = SlimeworksEnergyCheckpoint.restore(image, epoch);
        var input = new Input(epoch, new UUID(6, 1), 0, 5, 1, DIGEST, "slimeworks:test_fuel", 10);
        var plan = new Plan(state, operation, 12, input);
        var debit = new Debit(plan, 6, 0, "");
        var second = SlimeworksEnergyFuel.Credit.forDebit(debit);
        var intent = SlimeworksEnergyFuel.encode(plan, image);
        var bytes = new java.io.ByteArrayOutputStream();
        bytes.write(intent);
        bytes.write(SlimeworksEnergyFuel.debitTrailer(debit, intent));
        bytes.write(SlimeworksEnergyFuel.creditTrailer(second, bytes.toByteArray()));
        Files.write(root.resolve(epoch + ".lock"), bytes.toByteArray());
        Files.write(root.resolve(epoch + ".pending"), bytes.toByteArray());
        return second;
    }

    private static SlimeworksEnergyRoster stagePost(SlimeworksEnergyPins pins, SlimeworksEnergyRoster previous,
                                                   SlimeworksEnergyFuel.Credit credit) throws IOException {
        var staged = SlimeworksEnergyRoster.postCredit(pins.directory().resolve("next.swr"), previous.read(), credit);
        Files.write(pins.directory().resolve("next.pin"), java.util.HexFormat.of().parseHex(staged.sha256()));
        return staged;
    }

    // Reproduce the state after the roster rename but before the active pin rename.
    private static void interruptPost(SlimeworksEnergyPins pins, SlimeworksEnergyRoster previous,
                                      SlimeworksEnergyFuel.Credit credit) throws IOException {
        var staged = stagePost(pins, previous, credit);
        Files.move(staged.file(), previous.file(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyOneWorkerCanFinishAnInterruptedPostingAndNeitherCanReleaseEnergy(boolean moved) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(credit);
        var sealed = worker(() -> pins.sealFuel(pins.current(), root, receipts));
        var staged = stagePost(pins, sealed, credit);
        var frozen = Files.readAllBytes(staged.file());
        if (moved) Files.move(staged.file(), sealed.file(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        var checkpoint = Files.readAllBytes(root.resolve(EPOCH + ".swe"));
        var mirror = Files.readAllBytes(root.resolve(EPOCH + ".pending"));
        var pending = pins.directory().resolve("next.pin");
        var digest = Files.readAllBytes(pending);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.recover(root))).getCause());
        assertThrows(IllegalStateException.class, () -> pins.finishInterruptedPost(sealed, root, receipts, OP));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.finishInterruptedReservation(sealed, root, receipts, OP, -1))).getCause());

        assertSingleWinner(() -> pins.finishInterruptedPost(sealed, root, receipts, OP));
        assertTrue(Files.notExists(pending));
        assertArrayEquals(digest, Files.readAllBytes(pins.directory().resolve("active.pin")));
        assertArrayEquals(frozen, Files.readAllBytes(sealed.file()));
        assertTrue(Files.notExists(staged.file()));
        assertArrayEquals(checkpoint, Files.readAllBytes(root.resolve(EPOCH + ".swe")));
        assertArrayEquals(mirror, Files.readAllBytes(root.resolve(EPOCH + ".pending")));
        assertArrayEquals(mirror, Files.readAllBytes(root.resolve(EPOCH + ".lock")));

        var restarted = new SlimeworksEnergyPins(pins.directory(), Thread.currentThread());
        var current = worker(restarted::current);
        assertEquals(20, worker(() -> restarted.reviewFuel(current, root, receipts)).get(EPOCH).postedBalance());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> restarted.finishInterruptedPost(sealed, root, receipts, OP))).getCause());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> restarted.postCredit(current, root, receipts, OP))).getCause());
        try (var index = worker(() -> restarted.recover(root))) {
            assertTrue(index.observe(live.start()).isEmpty());
            assertTrue(index.matchesSavedFuel(1, credit, live));
        }
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"damagedOwner", "damagedStage", "missingPin", "shortPin", "wrongDigest",
            "missingMirror", "forgedBalance", "wrongOperation", "busyComponent"})
    void unsafeStagedPostingPreservesBothRostersAndPins(String fault) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(credit);
        var sealed = worker(() -> pins.sealFuel(pins.current(), root, receipts));
        var staged = stagePost(pins, sealed, credit);
        var active = pins.directory().resolve("active.pin");
        var pending = pins.directory().resolve("next.pin");
        switch (fault) {
            case "damagedOwner" -> Files.write(sealed.file(), new byte[24]);
            case "damagedStage" -> Files.write(staged.file(), new byte[24]);
            case "missingPin" -> Files.delete(pending);
            case "shortPin" -> Files.write(pending, new byte[31]);
            case "wrongDigest" -> Files.write(pending, Files.readAllBytes(active));
            case "missingMirror" -> Files.delete(root.resolve(EPOCH + ".pending"));
            case "forgedBalance" -> {
                var bytes = Files.readAllBytes(staged.file());
                java.nio.ByteBuffer.wrap(bytes).putLong(bytes.length - Long.BYTES, credit.after() - 1);
                Files.write(staged.file(), bytes);
                Files.write(pending, java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
            }
        }
        var operation = "wrongOperation".equals(fault) ? UUID.randomUUID() : OP;
        var original = Files.readAllBytes(active);
        var digest = Files.exists(pending) ? Files.readAllBytes(pending) : null;
        var before = Files.readAllBytes(sealed.file());
        var after = Files.readAllBytes(staged.file());
        try (var channel = java.nio.channels.FileChannel.open(root.resolve(EPOCH + ".lock"),
                java.nio.file.StandardOpenOption.WRITE);
             var lock = "busyComponent".equals(fault) ? channel.lock() : null) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.finishInterruptedPost(sealed, root, receipts, operation))).getCause());
        }
        assertArrayEquals(original, Files.readAllBytes(active));
        if (digest == null) assertTrue(Files.notExists(pending));
        else assertArrayEquals(digest, Files.readAllBytes(pending));
        assertArrayEquals(before, Files.readAllBytes(sealed.file()));
        assertArrayEquals(after, Files.readAllBytes(staged.file()));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(pins::current)).getCause());
    }

    @ParameterizedTest
    @ValueSource(strings = {"stale", "wrongPredecessor", "unknown", "missingMirror", "debit", "shortPin",
            "changedRoster", "forgedBalance", "extraStage", "noPost", "busy", "duplicateReceipt"})
    void uncertainPostingCannotReplaceTheActivePin(String fault) throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(credit);
        var initial = worker(pins::current);
        var sealed = worker(() -> pins.sealFuel(initial, root, receipts));
        var active = pins.directory().resolve("active.pin");
        var pending = pins.directory().resolve("next.pin");
        if ("noPost".equals(fault)) Files.copy(active, pending);
        else interruptPost(pins, sealed, credit);
        // A valid v4 image must not allow one call to skip the v3 seal.
        if ("wrongPredecessor".equals(fault))
            Files.write(active, java.util.HexFormat.of().parseHex(initial.sha256()));
        if ("missingMirror".equals(fault)) Files.delete(root.resolve(EPOCH + ".pending"));
        if ("shortPin".equals(fault)) Files.write(pending, new byte[31]);
        if ("changedRoster".equals(fault)) Files.write(sealed.file(), new byte[24]);
        if ("forgedBalance".equals(fault)) {
            var bytes = Files.readAllBytes(sealed.file());
            java.nio.ByteBuffer.wrap(bytes).putLong(bytes.length - Long.BYTES, credit.after() - 1);
            Files.write(sealed.file(), bytes);
            Files.write(pending, java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        }
        if ("extraStage".equals(fault)) Files.copy(sealed.file(), pins.directory().resolve("next.swr"));
        var expected = "stale".equals(fault) || "wrongPredecessor".equals(fault) ? initial : sealed;
        var operation = "unknown".equals(fault) ? UUID.randomUUID() : OP;
        List<SlimeworksEnergyFuel.Evidence> observed = switch (fault) {
            case "debit" -> List.of(live.saved);
            case "duplicateReceipt" -> List.of(credit, credit);
            default -> receipts;
        };
        var original = Files.readAllBytes(active);
        var staged = Files.readAllBytes(pending);
        var roster = Files.readAllBytes(sealed.file());
        try (var channel = java.nio.channels.FileChannel.open(pins.directory().resolve("owners.lock"),
                java.nio.file.StandardOpenOption.WRITE);
             var lock = "busy".equals(fault) ? channel.lock() : null) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.finishInterruptedPost(expected, root, observed, operation))).getCause());
        }
        assertArrayEquals(original, Files.readAllBytes(active));
        assertArrayEquals(staged, Files.readAllBytes(pending));
        assertArrayEquals(roster, Files.readAllBytes(sealed.file()));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(pins::current)).getCause());
    }

    @ParameterizedTest
    @ValueSource(strings = {"intent", "debit", "intentLast", "debitLast", "full"})
    void savedFuelAfterInterruptionOnlyAppendsMissingReceipts(String stage) throws Exception {
        var live = new Live();
        boolean last = stage.endsWith("Last");
        if (!last) live.slot = input(4, 7, 10);
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        try (var ignored = recoverFuel(live, stage.replace("Last", ""))) { }
        var before = authorityImages(pins);
        var image = Files.readAllBytes(root.resolve(EPOCH + ".swe"));
        var prefix = Files.readAllBytes(root.resolve(EPOCH + ".lock"));
        var expected = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        try (var index = worker(() -> pins.recover(root))) {
            var request = index.prepareFuelRecovery(9, live.saved, live).orElseThrow();
            assertTrue(index.watchingFuel());
            assertTrue(index.prepareFuelRecovery(10, live.saved, live).isEmpty());
            assertThrows(IllegalStateException.class, () -> pins.finishFuelRecovery(request));
            assertEquals(expected, worker(() -> pins.finishFuelRecovery(request)));
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.finishFuelRecovery(request))).getCause());
            assertTrue(index.observe(live.saved.plan().before()).isEmpty());
        }
        var full = Files.readAllBytes(root.resolve(EPOCH + ".pending"));
        assertArrayEquals(prefix, Arrays.copyOf(full, prefix.length));
        assertArrayEquals(full, Files.readAllBytes(root.resolve(EPOCH + ".lock")));
        assertArrayEquals(image, Files.readAllBytes(root.resolve(EPOCH + ".swe")));
        assertEquals(before, authorityImages(pins));
        assertEquals(expected, SlimeworksEnergyStore.inspectFuelCredit(root, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
        var completed = directoryImages(root);
        try (var restart = worker(() -> pins.recover(root))) {
            assertTrue(restart.prepareFuelRecovery(0, live.saved, live).isEmpty());
            assertTrue(restart.matchesSavedFuel(1, expected, live));
        }
        assertEquals(completed, directoryImages(root));
        assertEquals(1, live.calls);
        assertEquals(last ? null : input(3, 8, 10), live.slot);
        var initial = worker(pins::current);
        var sealed = worker(() -> pins.sealFuel(initial, root, List.of(expected)));
        var row = worker(() -> pins.reviewFuel(sealed, root, List.of(expected))).get(EPOCH);
        assertEquals(0, row.postedBalance());
        assertEquals(10, row.isolatedUnits());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "torn", "corrupt", "credit", "noProof", "preimage", "changedSlot",
            "wrongOperation", "changedRevision", "unloaded", "unloadDuringRead", "denied", "sealed", "rawIndex"})
    void recoveryCannotInferAnItemDebitFromAFileOrCount(String fault) throws Exception {
        var live = new Live();
        live.slot = input(4, 7, 10);
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        try (var ignored = recoverFuel(live, fault)) { }
        var debit = live.saved;
        if (fault.equals("sealed")) worker(() -> pins.sealFuel(pins.current(), root, List.of(debit)));
        var files = directoryImages(root);
        var authority = authorityImages(pins);
        var owner = Thread.currentThread();
        try (var index = worker(() -> fault.equals("rawIndex")
                ? SlimeworksEnergyIndex.recoverQuarantined(root, pins.current(), owner) : pins.recover(root))) {
            switch (fault) {
                case "noProof" -> live.saved = null;
                case "preimage" -> live.slot = debit.plan().input();
                case "changedSlot" -> live.slot = input(2, 8, 10);
                case "wrongOperation" -> live.saved = new Debit(new Plan(debit.plan().before(),
                        UUID.randomUUID(), 8, debit.plan().input()), 8, 3, DIGEST);
                case "changedRevision" -> live.revision++;
                case "unloaded" -> live.loaded = false;
                case "unloadDuringRead" -> live.onSavedRead = () -> index.worldUnavailable(WORLD);
                case "denied" -> live.onSavedRead = () -> { throw new IllegalStateException(); };
            }
            var slot = live.slot;
            assertTrue(index.prepareFuelRecovery(1, debit, live).isEmpty());
            assertFalse(index.watchingFuel());
            assertEquals(slot, live.slot);
            assertEquals(1, live.calls);
        }
        assertEquals(files, directoryImages(root));
        assertEquals(authority, authorityImages(pins));
    }

    @ParameterizedTest
    @ValueSource(strings = {"close", "chunk", "fuel", "inventory", "otherOwner", "changedFile", "pinChanged",
            "changedStage", "unexpectedFile", "competingWriter"})
    void savedFuelRecoveryRechecksTheHandoffAndFencesEveryFailure(String fault) throws Exception {
        var live = new Live();
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        try (var ignored = recoverFuel(live, "debit")) { }
        try (var index = worker(() -> pins.recover(root))) {
            var request = index.prepareFuelRecovery(1, live.saved, live).orElseThrow();
            switch (fault) {
                case "close" -> index.close();
                case "chunk" -> index.chunkUnavailable(WORLD, -1, 0);
                case "fuel" -> index.fuelChanged(Position.of(live.generator));
                case "inventory" -> index.inventoryChanged(Position.of(live.consumer));
                case "changedFile" -> Files.write(root.resolve(EPOCH + ".lock"), new byte[0]);
                case "pinChanged" -> worker(() -> pins.sealFuel(pins.current(), root, List.of(live.saved)));
                case "changedStage" -> {
                    byte[] bytes = SlimeworksEnergyFuel.encode(live.saved.plan(), Files.readAllBytes(root.resolve(EPOCH + ".swe")));
                    for (String suffix : List.of(".pending", ".lock")) Files.write(root.resolve(EPOCH + suffix), bytes);
                }
                case "unexpectedFile" -> Files.createFile(root.resolve("foreign"));
            }
            var files = directoryImages(root);
            var authority = authorityImages(pins);
            var caller = fault.equals("otherOwner") ? new SlimeworksEnergyPins(pins.directory(), Thread.currentThread()) : pins;
            try (var busy = fault.equals("competingWriter") ? java.nio.channels.FileChannel.open(
                    root.resolve(EPOCH + ".lock"), java.nio.file.StandardOpenOption.WRITE) : null;
                 var lock = busy == null ? null : busy.lock()) {
                assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                        () -> worker(() -> caller.finishFuelRecovery(request))).getCause());
            }
            assertEquals(files, directoryImages(root));
            assertEquals(authority, authorityImages(pins));
            assertEquals(1, live.calls);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrongThread", "siblingTorn", "duplicateOperation"})
    void aSecondOwnerCannotRedirectOrReuseAnInterruptedDebit(String fault) throws Exception {
        var live = new Live();
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        try (var ignored = recoverFuel(live, "full")) { }
        if (fault.equals("wrongThread")) {
            var wrong = Thread.ofVirtual().unstarted(() -> {});
            assertInstanceOf(IllegalStateException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> SlimeworksEnergyIndex.recoverQuarantined(root, pins.current(), wrong, pins)))
                    .getCause());
            return;
        }
        try (var index = worker(() -> pins.recover(root))) {
            var request = index.prepareFuelRecovery(1, live.saved, live).orElseThrow();
            var sibling = new UUID(7, 1);
            var image = Files.readAllBytes(root.resolve(sibling + ".swe"));
            var state = SlimeworksEnergyCheckpoint.decode(image, sibling).current();
            var input = new Input(sibling, new UUID(6, 1), 0, 7, 1, DIGEST, "slimeworks:test_fuel", 10);
            var prefix = SlimeworksEnergyFuel.encode(new Plan(state, OP, 8, input), image);
            Files.write(root.resolve(sibling + ".lock"), prefix);
            if (fault.equals("duplicateOperation")) Files.write(root.resolve(sibling + ".pending"), prefix);
            var files = directoryImages(root);
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.finishFuelRecovery(request))).getCause());
            assertEquals(files, directoryImages(root));
            assertEquals(1, live.calls);
        }
    }

    @Test void savedFuelRecoveryBudgetIsSharedAndAStaleWorkerCannotAppendTwice() throws Exception {
        var live = new Live();
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        try (var ignored = recoverFuel(live, "intent")) { }
        try (var first = worker(() -> pins.recover(root)); var other = worker(() -> pins.recover(root))) {
            var proof = live.saved;
            live.saved = null;
            assertTrue(first.prepareFuelRecovery(1, proof, live).isEmpty());
            live.saved = proof;
            assertTrue(first.prepareFuelRecovery(1, proof, live).isEmpty());
            assertEquals(1, live.savedReads);
            var winner = first.prepareFuelRecovery(2, proof, live).orElseThrow();
            var stale = other.prepareFuelRecovery(1, proof, live).orElseThrow();
            worker(() -> pins.finishFuelRecovery(winner));
            var files = directoryImages(root);
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.finishFuelRecovery(stale))).getCause());
            assertEquals(files, directoryImages(root));
            assertEquals(1, live.calls);
        }
    }

    private SlimeworksEnergyIndex recoverFuel(Live live, String mode) throws Exception {
        var before = live.start();
        var root = Files.createDirectory(dir.resolve("components"));
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var owners = new ArrayList<State>();
        owners.add(before);
        if (mode.equals("full") || mode.equals("fullCredit") || mode.equals("fullIntent")) {
            for (int i = 1; i < SlimeworksEnergyIndex.MAX_RESERVATIONS; i++) {
                var id = new UUID(6, i);
                var node = new Node(id, WORLD, i * 4, 64, 0, Kind.GENERATOR, 0, 20, 0, 5, 0, 0);
                var nodes = Map.of(id, node);
                if (i == 1 && mode.equals("fullCredit")) {
                    var cap = new Node(new UUID(9, 1), WORLD, 5, 64, 0, Kind.CAPACITOR, 0, 8, 4, 3, 0, 0);
                    nodes = Map.of(id, node, cap.installation(), cap);
                }
                var extra = new State(new UUID(7, i), 0, -1, 17, before.phase(), nodes, null);
                owners.add(extra);
                SlimeworksEnergyStore.create(root, extra).close();
            }
        }
        worker(() -> pins.provision(owners));
        try (var index = new SlimeworksEnergyIndex();
             var store = SlimeworksEnergyStore.create(root, before)) {
            var hold = store.reserveFuel(index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow());
            assertTrue(index.debitFuel(8, hold, live));
            if (mode.equals("intent") || mode.equals("fullIntent")) {
                var plan = hold.submission().plan();
                live.saved = new Debit(plan, plan.input().revision() + 1, plan.remainingItems(),
                        plan.remainingItems() == 0 ? "" : plan.input().unitSha256());
            } else live.saved = store.recordFuelDebit(hold);
            if (mode.equals("credit") || mode.equals("fullCredit")) {
                assertTrue(index.confirmFuelSave(9, hold, live));
                store.recordFuelCredit(hold);
            }
        }
        var pending = root.resolve(EPOCH + ".pending");
        var marker = root.resolve(EPOCH + ".lock");
        switch (mode) {
            case "missing" -> Files.delete(pending);
            case "torn" -> Files.write(marker, Arrays.copyOf(Files.readAllBytes(marker), 12));
            case "corrupt" -> {
                var bytes = Files.readAllBytes(marker);
                bytes[bytes.length - 1] ^= 1;
                Files.write(marker, bytes);
                Files.write(pending, bytes);
            }
        }
        live.probes = live.savedReads = 0;
        return worker(() -> pins.recover(root));
    }

    @ParameterizedTest
    @ValueSource(strings = {"debit", "credit"})
    void recoveredReceiptRequiresItsExactStageAndNeverReleasesTheHold(String mode) throws Exception {
        var live = new Live();
        live.slot = input(4, 7, 10);
        try (var index = recoverFuel(live, mode)) {
            var debit = live.saved;
            var before = debit.plan().before();
            var credit = SlimeworksEnergyFuel.Credit.forDebit(debit);
            var expected = mode.equals("credit") ? credit : debit;
            var other = mode.equals("credit") ? debit : credit;
            var foreign = new Debit(new Plan(before, UUID.randomUUID(), 8, debit.plan().input()), 8, 3, DIGEST);
            assertFalse(index.matchesSavedFuel(1, foreign, live));
            assertFalse(index.matchesSavedFuel(1, other, live));
            assertEquals(0, live.savedReads);
            live.saved = foreign;
            assertFalse(index.matchesSavedFuel(1, expected, live));
            live.saved = debit;
            assertTrue(index.matchesSavedFuel(1, expected, live));
            assertEquals(3, live.savedReads);
            assertFalse(index.matchesSavedFuel(1, expected, live));
            assertEquals(3, live.savedReads);
            assertFalse(index.watchingFuel());
            assertTrue(index.observe(before).isEmpty());
            assertTrue(index.prepareFuel(before, UUID.randomUUID(), 2, live.slot, live).isEmpty());
            assertEquals(1, live.calls);
            assertEquals(3, live.slot.count());
            assertEquals(10, live.generator.stored());
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir.resolve("components"), EPOCH, 0));
    }

    private static final class Furnace extends Live implements ElectricFurnace.Owner {
        boolean ready = true;
        java.util.function.Predicate<ElectricFurnace.Recipe> sealMatches = recipe -> true;
        int writes;
        ElectricFurnace.Permit permit;
        Runnable beforeSeal = () -> {};
        Runnable beforeWrite = () -> {};
        Runnable afterWrite = () -> {};

        Furnace() {
            generator = generator(0);
            slot = new Input(EPOCH, GEN, 0, 7, 1, DIGEST, "slimeworks:coal", 10);
        }

        @Override public boolean ready(Node load, ElectricFurnace.Recipe recipe) {
            assertSame(owner, Thread.currentThread());
            return ready && load.equals(consumer);
        }

        @Override public boolean seal(Node load, ElectricFurnace.Recipe recipe) {
            beforeSeal.run();
            return ready(load, recipe);
        }

        @Override public boolean sealed(Node load, ElectricFurnace.Recipe recipe) {
            return ready(load, recipe) && sealMatches.test(recipe);
        }

        @Override public ElectricFurnace.Evidence inspect(Node load, ElectricFurnace.Recipe recipe, String marker) {
            assertSame(owner, Thread.currentThread());
            if (writes == 0) return ElectricFurnace.Evidence.INPUT_PRESENT;
            return permit.marker().equals(marker) ? ElectricFurnace.Evidence.OUTPUT_PRESENT
                    : ElectricFurnace.Evidence.UNKNOWN;
        }

        @Override public boolean exchange(ElectricFurnace.Permit permit) {
            assertSame(owner, Thread.currentThread());
            this.permit = permit;
            beforeWrite.run();
            if (!permit.claim()) return false;
            assertFalse(permit.claim());
            writes++;
            afterWrite.run();
            return true;
        }
    }

    private Posted reserveFurnace(Furnace live, String mode) throws Exception {
        var f = post(live, mode);
        try (var index = f.recover()) {
            var request = index.preparePostedTransfer(1, 9, f.credit, live).orElseThrow();
            var pin = worker(() -> f.pins.reservePostedTransfer(request));
            return new Posted(f.root, f.pins, f.sealed, pin, f.credit);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"stored", "borderX", "borderZ"})
    void unrecoverablePairsCannotStartNewPaymentsButOldDebitsRemainReadable(String mode) throws Exception {
        var live = new Furnace();
        switch (mode) {
            case "stored" -> live.generator = generator(10);
            case "borderX" -> live.consumer = new Node(LOAD, WORLD, -17, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
            case "borderZ" -> live.consumer = new Node(LOAD, WORLD, -16, 64, -1, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
            default -> fail(mode);
        }
        var f = reserveFurnace(live, "credit");
        var recipe = ElectricFurnace.Recipe.GLASS;
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        live.beforeSeal = () -> fail("Sealed an order that cannot recover");
        try (var index = f.recover()) {
            var row = index.reviewSavedFuel(1, f.credit, live).orElseThrow();
            assertEquals(live.consumer, ElectricFurnace.consumer(f.credit, row.reservation()));
            assertFalse(index.stageFurnace(2, f.credit, recipe, live));
            assertTrue(index.prepareFurnace(3, f.credit, recipe, live).isEmpty());
        }
        assertEquals(authority, authorityImages(f.pins));

        // Reproduce a v6 row allowed by the original writer without issuing a new payment.
        var old = SlimeworksEnergyRoster.payFurnace(f.pin.read(), EPOCH, recipe)
                .install(f.pins.directory().resolve("old.swr"));
        Files.move(old.file(), f.pin.file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.write(f.pins.directory().resolve("active.pin"), java.util.HexFormat.of().parseHex(old.sha256()));
        var historical = authorityImages(f.pins);
        try (var index = worker(() -> f.pins.recoverReviewedFuel(f.pins.current(), f.root, List.of(f.credit)))) {
            var review = index.reviewFurnace(1, f.credit, live).orElseThrow();
            assertEquals(recipe, review.recipe());
            assertEquals(ElectricFurnace.COST, review.unresolvedUnits());
            assertTrue(index.prepareFurnace(2, f.credit, recipe, live).isEmpty());
            assertTrue(index.cycleFurnace(3, f.credit, (batch, current) -> fail("Replayed old debit")).isEmpty());
        }
        assertEquals(historical, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertEquals(0, live.writes);
    }

    @ParameterizedTest
    @CsvSource({"true, fullCredit", "false, fullCredit", "true, fullIntent", "false, full"})
    void oneCoalPowersOneExactMachineEditAndLeavesFiveUnitsAcrossRecovery(boolean glass, String stage) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, stage);
        var recipe = glass ? ElectricFurnace.Recipe.GLASS : ElectricFurnace.Recipe.STONE;
        var files = directoryImages(f.root);
        try (var index = f.recover(); var competitor = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            var other = competitor.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            assertThrows(IllegalStateException.class, () -> f.pins.debitFurnace(request, dir));
            var payment = worker(() -> f.pins.debitFurnace(request, dir));
            assertEquals(5, payment.units());
            assertEquals(8 + 32 * 169, Files.size(payment.pin().file()));
            for (var rival : List.of(request, other))
                assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                        () -> worker(() -> f.pins.debitFurnace(rival, dir))).getCause());
            assertFalse(request.deliver(new Object(), payment, live));
            assertFalse(competitor.deliverFurnace(2, payment));
            assertTrue(index.deliverFurnace(2, payment));
            assertFalse(index.deliverFurnace(2, payment));
            assertEquals(OP + "/" + recipe.code + "/" + payment.pin().sha256(), live.permit.marker());
            assertFalse(live.permit.claim());
            var after = new Posted(f.root, f.pins, f.sealed, payment.pin(), f.credit);
            try (var reopened = after.recover()) {
                var row = reopened.reviewSavedFuel(1, f.credit, live).orElseThrow();
                assertEquals(recipe, row.paidRecipe());
                var observed = reopened.reviewFurnace(1, f.credit, live).orElseThrow();
                assertEquals(ElectricFurnace.Evidence.OUTPUT_PRESENT, observed.evidence());
                assertEquals(0, observed.unresolvedUnits());
                int probes = live.probes;
                for (int i = 0; i < 1000; i++) assertTrue(reopened.reviewFurnace(1, f.credit, live).isEmpty());
                assertEquals(probes, live.probes);
                assertEquals(Map.of(GEN, 5L, LOAD, 0L), row.projectedBalances());
                assertTrue(reopened.prepareFurnace(2, f.credit, recipe, live).isEmpty());
                assertTrue(reopened.preparePostedTransfer(2, 10, f.credit, live).isEmpty());
                assertFalse(reopened.deliverFurnace(2, payment));
            }
        }
        assertEquals(files, directoryImages(f.root));
        assertNull(live.slot);
        assertEquals(1, live.calls);
        assertEquals(1, live.writes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unload", "receiver", "generator", "closed", "corrupt", "busy"})
    void vetoBeforeFurnacePaymentCannotSpendTheReservation(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var files = authorityImages(f.pins);
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, ElectricFurnace.Recipe.STONE, live).orElseThrow();
            switch (fault) {
                case "unload" -> index.chunkUnavailable(WORLD, -1, 0);
                case "receiver" -> index.inventoryChanged(Position.of(live.consumer));
                case "generator" -> index.fuelChanged(Position.of(live.generator));
                case "closed" -> index.close();
                case "corrupt" -> Files.write(f.root.resolve(EPOCH + ".pending"), new byte[]{1});
                case "busy" -> { }
                default -> fail(fault);
            }
            try (var out = java.nio.channels.FileChannel.open(f.pins.directory().resolve("owners.lock"),
                    java.nio.file.StandardOpenOption.WRITE);
                 var lock = fault.equals("busy") ? out.lock() : null) {
                assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                        () -> worker(() -> f.pins.debitFurnace(request, dir))).getCause());
            }
            assertEquals(files, authorityImages(f.pins));
            assertTrue(Files.notExists(dir.resolve(OP + ".sfp")));
            assertEquals(0, live.writes);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"blocked", "receipt", "revision", "unload", "receiver", "close",
            "lastRead", "atWrite", "lostAck", "reentrant"})
    void lateFailureCannotRetryAChargedSmeltOrRefundCoal(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var recipe = ElectricFurnace.Recipe.GLASS;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            var payment = worker(() -> f.pins.debitFurnace(request, dir));
            switch (fault) {
                case "blocked" -> live.ready = false;
                case "receipt" -> live.saved = null;
                case "revision" -> live.revision++;
                case "unload" -> index.chunkUnavailable(WORLD, -1, 0);
                case "receiver" -> index.inventoryChanged(Position.of(live.consumer));
                case "close" -> index.close();
                case "lastRead" -> live.onSavedRead = () -> index.fuelChanged(Position.of(live.generator));
                case "atWrite" -> live.beforeWrite = () -> index.inventoryChanged(Position.of(live.consumer));
                case "lostAck" -> live.afterWrite = () -> { throw new IllegalStateException("lost acknowledgement"); };
                case "reentrant" -> live.beforeWrite = () -> assertFalse(index.deliverFurnace(2, payment));
                default -> fail(fault);
            }
            assertEquals(fault.equals("reentrant"), index.deliverFurnace(2, payment));
            live.ready = true;
            live.saved = f.credit.debit();
            live.revision = 17;
            live.onSavedRead = () -> {};
            assertFalse(index.deliverFurnace(3, payment));
            assertEquals(fault.equals("lostAck") || fault.equals("reentrant") ? 1 : 0, live.writes);
            assertNull(live.slot);
            var after = new Posted(f.root, f.pins, f.sealed, payment.pin(), f.credit);
            try (var restarted = after.recover()) {
                assertTrue(restarted.prepareFurnace(4, f.credit, recipe, live).isEmpty());
                assertEquals(recipe, restarted.reviewSavedFuel(4, f.credit, live).orElseThrow().paidRecipe());
                var observed = restarted.reviewFurnace(5, f.credit, live).orElseThrow();
                assertEquals(live.writes == 0 ? ElectricFurnace.Evidence.INPUT_PRESENT
                        : ElectricFurnace.Evidence.OUTPUT_PRESENT, observed.evidence());
                assertEquals(live.writes == 0 ? 5 : 0, observed.unresolvedUnits());
                live.onSavedRead = () -> restarted.inventoryChanged(Position.of(live.consumer));
                var changed = restarted.reviewFurnace(6, f.credit, live).orElseThrow();
                assertEquals(ElectricFurnace.Evidence.UNKNOWN, changed.evidence());
                assertEquals(5, changed.unresolvedUnits());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void reopenPaidLedgerAtEveryFuelAndOutputBoundaryWithinOneEnrollment(boolean glass) throws Exception {
        var live = new Furnace();
        live.slot = new Input(EPOCH, GEN, 0, 7, 4, DIGEST, "slimeworks:coal", 10);
        var f = reserveFurnace(live, "credit");
        var recipe = glass ? ElectricFurnace.Recipe.GLASS : ElectricFurnace.Recipe.STONE;
        try (var stage = f.recover()) {
            assertTrue(stage.stageFurnace(1, f.credit, recipe, live));
            assertTrue(stage.cycleFurnace(2, f.credit, (batch, current) -> fail("Not paid")).isEmpty());
        }
        Posted paid;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            var payment = worker(() -> f.pins.debitFurnace(request, dir));
            paid = new Posted(f.root, f.pins, f.sealed, payment.pin(), f.credit);
            // Stop after payment without delivering.
        }
        var claim = new SlimeworksEnergyFurnaceClaim(paid.credit);
        try (var ignored = paid.batch(claim)) { }
        var files = authorityImages(f.pins);
        int burned = 1, done = 0;
        for (var step : List.of("RECOVER", "SMELT", "BURN", "SMELT", "SMELT", "BURN",
                "SMELT", "SMELT", "BURN", "SMELT", "SMELT", "IDLE", "IDLE")) {
            int oldBurned = burned, oldDone = done;
            try (var reopened = paid.batch(claim)) {
                assertFalse(reopened.stageFurnace(0, paid.credit, recipe, live));
                PoweredFurnaceBatch.Owner owner = (batch, current) -> {
                    assertTrue(current.getAsBoolean());
                    assertEquals(recipe, batch.recipe());
                    assertEquals(OP + "/" + recipe.code + "/" + paid.pin.sha256(), batch.receipt());
                    return batch.next(oldBurned, oldDone, oldDone == 0 ? 0 : 8 - oldDone);
                };
                var result = reopened.cycleFurnace(1, paid.credit, owner).orElseThrow();
                assertEquals(step, result.action().name());
                if (step.equals("BURN")) burned++;
                if (step.equals("SMELT") || step.equals("RECOVER")) done++;
                assertEquals(done, result.completed());
                assertEquals(burned, result.burned());
                assertEquals(10L * burned - 5L * done, result.remaining());
                for (int i = 0; i < 1000; i++)
                    assertTrue(reopened.cycleFurnace(1, paid.credit, owner).isEmpty());
                reopened.inventoryChanged(Position.of(live.consumer));
                assertTrue(reopened.cycleFurnace(2, paid.credit, owner).isEmpty());
            }
        }
        assertEquals(8, done);
        assertEquals(4, burned);
        assertEquals(files, authorityImages(f.pins));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fuel", "input", "close", "saved"})
    void sealedOrderStaysWatchedAcrossOwnerCallbackAndSaveHandoff(String event) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var recipe = ElectricFurnace.Recipe.GLASS;
        try (var index = f.recover()) {
            assertFalse(index.watchingInventories());
            live.beforeSeal = () -> {
                assertTrue(index.watchingInventories());
                assertTrue(index.watchingFuel());
                switch (event) {
                    case "fuel" -> index.fuelChanged(Position.of(live.generator));
                    case "input" -> index.inventoryChanged(Position.of(live.consumer));
                    case "close" -> index.close();
                    case "saved" -> { }
                    default -> fail(event);
                }
            };
            assertEquals(event.equals("saved"), index.stageFurnace(1, f.credit, recipe, live));
            live.beforeSeal = () -> fail("Second seal");
            if (event.equals("saved")) {
                assertTrue(index.reviewSavedFuel(2, f.credit, live).isPresent());
                assertTrue(index.watchingFuel());
                assertTrue(index.watchingInventories());
            }
            assertFalse(index.stageFurnace(3, f.credit, recipe, live));
            assertTrue(index.prepareFurnace(4, f.credit, recipe, live).isEmpty());
            assertEquals(0, live.writes);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"review", "mismatch", "during", "close"})
    void batchReviewPreservesRoutingAndNeverRevivesAnEarlierVisit(String mode) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        Posted paid;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, ElectricFurnace.Recipe.GLASS, live).orElseThrow();
            var payment = worker(() -> f.pins.debitFurnace(request, dir));
            paid = new Posted(f.root, f.pins, f.sealed, payment.pin(), f.credit);
        }
        try (var index = paid.batch(new SlimeworksEnergyFurnaceClaim(paid.credit))) {
            var visits = new ArrayList<BooleanSupplier>();
            PoweredFurnaceBatch.Owner owner = (batch, current) -> {
                for (var old : visits) assertFalse(old.getAsBoolean());
                visits.add(current);
                assertTrue(current.getAsBoolean());
                return batch.next(1, 1, 0);
            };
            assertTrue(index.cycleFurnace(1, paid.credit, owner).isPresent());
            assertFalse(visits.getFirst().getAsBoolean());
            assertTrue(index.cycleFurnace(2, paid.credit, owner).isPresent());
            assertFalse(visits.getLast().getAsBoolean());
            switch (mode) {
                case "review" -> assertTrue(index.reviewFurnace(3, paid.credit, live).isPresent());
                case "mismatch" -> live.saved = null;
                case "during" -> live.onSavedRead = () -> index.fuelChanged(Position.of(live.generator));
                case "close" -> live.onSavedRead = index::close;
                default -> fail(mode);
            }
            if (!mode.equals("review")) assertTrue(index.reviewSavedFuel(3, paid.credit, live).isEmpty());
            assertEquals(!mode.equals("close"), index.watchingInventories());
            if (mode.equals("review") || mode.equals("mismatch")) index.fuelChanged(Position.of(live.generator));
            assertTrue(index.cycleFurnace(4, paid.credit, owner).isEmpty());
            assertEquals(2, visits.size());
        }
    }

    private static PoweredFurnaceBatch closedBatch() {
        var live = new Furnace();
        var coal = new Input(EPOCH, GEN, 0, 7, 32, DIGEST, "slimeworks:coal", 10);
        var before = SlimeworksEnergyTickJournal.initialize(EPOCH,
                SlimeworksEnergyTopology.discover(Position.of(live.generator), live));
        var debit = new Debit(new Plan(before, OP, 8, coal), 8, 31, DIGEST);
        return new PoweredFurnaceBatch(SlimeworksEnergyFuel.Credit.forDebit(debit), live.generator,
                live.consumer, ElectricFurnace.Recipe.GLASS, "paid");
    }

    @Test void aFullBurnWithNoRemainingInputIsNotAnIdleCheckpoint() {
        var batch = closedBatch();
        for (int coal = 2; coal <= 32; coal++) {
            int completed = (coal - 1) * 2;
            assertEquals(PoweredFurnaceBatch.Action.BURN, batch.next(coal - 1, completed, 1).action());
            assertEquals(PoweredFurnaceBatch.Action.SMELT, batch.next(coal, completed, 1).action());
            assertEquals(PoweredFurnaceBatch.Result.BLOCKED, batch.next(coal, completed, 0));
            assertEquals(PoweredFurnaceBatch.Action.IDLE, batch.next(coal, completed + 1, 0).action());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"fuelRollback", "outputRollback", "skip", "refill", "drain", "differentPin"})
    void individuallyValidImagesCannotReplaceAnActiveBatch(String change) {
        var batch = closedBatch();
        var progress = new PoweredFurnaceBatch.Progress();
        assertEquals(PoweredFurnaceBatch.Action.BURN,
                progress.advance(batch, 1, 2, 6, (next, queued) -> queued == 6).action());
        var observed = change.equals("differentPin") ? new PoweredFurnaceBatch(batch.credit(),
                batch.source(), batch.load(), batch.recipe(), "other") : batch;
        int burned = change.equals("fuelRollback") || change.equals("outputRollback") ? 1 : 2;
        int completed = switch (change) {
            case "outputRollback" -> 1;
            case "skip" -> 3;
            default -> 2;
        };
        int input = switch (change) {
            case "refill", "outputRollback" -> 7;
            case "drain", "skip" -> 5;
            default -> 6;
        };
        assertNotEquals(PoweredFurnaceBatch.Result.BLOCKED, observed.next(burned, completed, input));
        PoweredFurnaceBatch.Update never = (next, queued) -> fail("Wrote after " + change);
        assertEquals(PoweredFurnaceBatch.Result.BLOCKED,
                progress.advance(observed, burned, completed, input, never));
        assertEquals(PoweredFurnaceBatch.Result.BLOCKED, progress.advance(batch, 2, 2, 6, never));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void uncertainReadbackStopsTheCurrentOwner(boolean threw) {
        var batch = closedBatch();
        var progress = new PoweredFurnaceBatch.Progress();
        PoweredFurnaceBatch.Update uncertain = (next, queued) -> {
            assertEquals(0, queued);
            if (threw) throw new IllegalStateException("lost acknowledgement");
            return false;
        };
        if (threw) assertThrows(IllegalStateException.class, () -> progress.advance(batch, 1, 1, 1, uncertain));
        else assertEquals(PoweredFurnaceBatch.Result.UNCERTAIN, progress.advance(batch, 1, 1, 1, uncertain));
        assertEquals(PoweredFurnaceBatch.Result.BLOCKED,
                progress.advance(batch, 1, 1, 1, (next, queued) -> fail("Replayed uncertain smelt")));
    }

    @Test void largestClosedBatchRetainsExactCountsAcrossEveryVisit() {
        var batch = closedBatch();
        var progress = new PoweredFurnaceBatch.Progress();
        int burned = 1, completed = 1;
        for (int visit = 0; visit < 94; visit++) {
            var step = progress.advance(batch, burned, completed, 64 - completed, (next, queued) -> {
                assertEquals(64, queued + next.completed());
                assertEquals(10L * next.burned(), 5L * next.completed() + next.remaining());
                return true;
            });
            burned = step.burned();
            completed = step.completed();
        }
        assertEquals(new PoweredFurnaceBatch.Result(PoweredFurnaceBatch.Action.IDLE, 32, 64, 0),
                progress.advance(batch, burned, completed, 0, (next, queued) -> fail("Extra write")));
    }

    @Test void invalidCountsAndUncertainUpdatesStopTheBatch() throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, ElectricFurnace.Recipe.GLASS, live).orElseThrow();
            var payment = worker(() -> f.pins.debitFurnace(request, dir));
            var paid = new Posted(f.root, f.pins, f.sealed, payment.pin(), f.credit);
            try (var reopened = paid.batch(new SlimeworksEnergyFurnaceClaim(paid.credit))) {
                var result = reopened.cycleFurnace(1, paid.credit, (batch, current) -> {
                    for (var bad : List.of(batch.next(0, 1, 1), batch.next(2, 1, 1), batch.next(1, 3, 0),
                            batch.next(1, 1, 64), batch.next(1, 0, 1), batch.next(1, 2, -1)))
                        assertEquals(PoweredFurnaceBatch.Result.BLOCKED, bad);
                    assertEquals(PoweredFurnaceBatch.Action.IDLE, batch.next(1, 2, 1).action());
                    assertEquals(PoweredFurnaceBatch.Action.IDLE, batch.next(1, 1, 0).action());
                    throw new IllegalStateException("Lost update acknowledgement");
                }).orElseThrow();
                assertEquals(PoweredFurnaceBatch.Result.UNCERTAIN, result);
                assertTrue(reopened.cycleFurnace(2, paid.credit, (batch, current) -> fail("Retry")).isEmpty());
            }
        }
    }

    @Test void furnaceAndSavedProbesShareOneBudgetWithoutCatchUp() throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        try (var index = f.recover()) {
            for (int i = 0; i < SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK; i++)
                assertTrue(index.reviewSavedFuel(1, f.credit, live).isPresent());
            int probes = live.probes;
            var recipe = ElectricFurnace.Recipe.STONE;
            for (int i = 0; i < 10000; i++) assertTrue(index.prepareFurnace(1, f.credit, recipe, live).isEmpty());
            assertEquals(probes, live.probes);
            var request = index.prepareFurnace(200, f.credit, recipe, live).orElseThrow();
            var payment = worker(() -> f.pins.debitFurnace(request, dir));
            for (int i = 0; i < 3; i++) assertTrue(index.reviewSavedFuel(200, f.credit, live).isEmpty());
            assertFalse(index.deliverFurnace(200, payment));
            assertFalse(index.deliverFurnace(199, payment));
            assertEquals(0, live.writes);
            assertTrue(index.deliverFurnace(201, payment));
            assertEquals(1, live.writes);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrongFuel", "capacitor", "cost", "busy"})
    void invalidFurnaceInputCannotClaimAWorkerOrPay(String fault) throws Exception {
        var live = new Furnace();
        switch (fault) {
            case "wrongFuel" -> live.slot = input(1, 7, 10);
            case "capacitor" -> live.consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CAPACITOR, 0, 8, 5, 5, 0, 0);
            case "cost" -> live.consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 4, 0);
            case "busy" -> live.ready = false;
            default -> fail(fault);
        }
        var f = reserveFurnace(live, "credit");
        try (var index = f.recover()) {
            assertTrue(index.prepareFurnace(1, f.credit, ElectricFurnace.Recipe.GLASS, live).isEmpty());
            assertEquals(f.pin, worker(f.pins::current));
            assertEquals(0, live.writes);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missingDirectory", "authority", "checkpoint", "nested", "directoryLink", "fileLink",
            "partial", "orphan"})
    void paymentNeedsExclusiveIndependentProofStorage(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var target = dir.resolve(OP + ".sfp");
        var original = Files.readAllBytes(f.pin.file());
        var recipe = ElectricFurnace.Recipe.GLASS;
        var proofs = switch (fault) {
            case "missingDirectory" -> dir.resolve("absent");
            case "authority" -> f.pins.directory();
            case "checkpoint" -> f.root;
            case "nested" -> Files.createDirectory(f.pins.directory().resolve("nested"));
            case "directoryLink" -> Files.createSymbolicLink(dir.resolve("alias"), dir);
            case "fileLink" -> {
                Files.createSymbolicLink(target, f.pin.file());
                yield dir;
            }
            case "partial" -> {
                Files.write(target, new byte[]{1});
                yield dir;
            }
            case "orphan" -> {
                // The proof was forced but the worker stopped before staging a payment.
                SlimeworksEnergyFurnaceProof.retain(target, OP, recipe, original);
                yield dir;
            }
            default -> throw new AssertionError(fault);
        };
        var components = directoryImages(f.root);
        var existing = Files.exists(target) ? Files.readAllBytes(target) : null;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.debitFurnace(request, proofs))).getCause());
        }
        assertEquals(f.pin, worker(f.pins::current));
        assertArrayEquals(original, Files.readAllBytes(f.pin.file()));
        if (existing != null) assertArrayEquals(existing, Files.readAllBytes(target));
        else assertTrue(Files.notExists(proofs.resolve(OP + ".sfp")));
        assertEquals(components, directoryImages(f.root));
        assertEquals(0, live.writes);
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "partial", "oversized", "magic", "operation", "recipe", "roster", "link"})
    void damagedRetainedProofCannotActivateAnOtherwiseValidPayment(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var original = Files.readAllBytes(f.pin.file());
        var recipe = ElectricFurnace.Recipe.STONE;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            worker(() -> f.pins.debitFurnace(request, dir));
        }
        interruptSeal(f.pins, f.pin, original, true);
        var proof = dir.resolve(OP + ".sfp");
        var image = Files.readAllBytes(proof);
        switch (fault) {
            case "absent" -> Files.delete(proof);
            case "partial" -> Files.write(proof, Arrays.copyOf(image, 20));
            case "oversized" -> Files.write(proof, Arrays.copyOf(image, 21 + SlimeworksEnergyRoster.MAX_IMAGE_BYTES + 1));
            case "link" -> {
                var copy = Files.move(proof, dir.resolve("otherwise-valid"));
                Files.createSymbolicLink(proof, copy);
            }
            default -> {
                int offset = switch (fault) {
                    case "magic" -> 3;
                    case "operation" -> 4;
                    case "recipe" -> 20;
                    case "roster" -> image.length - 1;
                    default -> throw new AssertionError(fault);
                };
                image[offset] ^= 1;
                Files.write(proof, image);
            }
        }
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        var restarted = new SlimeworksEnergyPins(f.pins.directory(), Thread.currentThread());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                restarted.finishRecordedFurnace(f.pin, f.root, List.of(f.credit), OP, recipe, dir))).getCause());
        assertEquals(authority, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertEquals(0, live.writes);
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unsealed", "ambiguous", "changedSeal", "noDebit", "lostDebit", "changedGeneration",
            "unloaded", "changedConsumer", "wrongId", "invalidPin", "unavailable", "denied"})
    void savedOrderRequiresOneStableSealAndTheOriginalSavedGenerator(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        live.beforeSeal = () -> fail("Restart must not create a seal");
        live.sealMatches = recipe -> recipe == ElectricFurnace.Recipe.GLASS;
        switch (fault) {
            case "unsealed" -> live.sealMatches = recipe -> false;
            case "ambiguous" -> live.sealMatches = recipe -> true;
            case "changedSeal" -> live.during = () -> live.sealMatches = recipe -> false;
            case "noDebit" -> live.saved = null;
            case "lostDebit" -> live.during = () -> live.saved = null;
            case "changedGeneration" -> live.during = () -> live.revision++;
            case "unloaded" -> live.loaded = false;
            case "changedConsumer" -> live.during = () -> live.consumer = null;
            case "denied" -> live.sealMatches = recipe -> { throw new IllegalStateException(); };
        }
        var id = fault.equals("wrongId") ? GEN : LOAD;
        var pin = fault.equals("invalidPin") ? "z".repeat(64) : f.pin.sha256();
        assertNull(ElectricFurnace.capture(f.credit, id, pin, rule -> {
            if (fault.equals("unavailable") && rule == ElectricFurnace.Recipe.STONE) throw new IOException();
            return live;
        }));
        assertEquals(authority, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertEquals(1, live.calls);
        assertEquals(0, live.writes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missingProof", "changedProof", "missingCredit", "unpaid", "differentPayment",
            "busy", "tornStage", "tornPin", "revoked"})
    void confirmationCannotBypassEvidenceOrStartAnotherPayment(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var recipe = ElectricFurnace.Recipe.GLASS;
        var original = Files.readAllBytes(f.pin.file());
        var proof = dir.resolve(OP + ".sfp");
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            worker(() -> f.pins.debitFurnace(request, dir));
        }
        live.sealMatches = rule -> rule == recipe;
        var order = ElectricFurnace.capture(f.credit, LOAD, f.pin.sha256(), rule -> live);
        assertNotNull(order);
        var authority = f.pins.directory();
        switch (fault) {
            case "missingProof" -> Files.delete(proof);
            case "changedProof" -> {
                var bytes = Files.readAllBytes(proof);
                bytes[bytes.length - 1] ^= 1;
                Files.write(proof, bytes);
            }
            case "unpaid" -> {
                Files.write(f.pin.file(), original);
                Files.write(authority.resolve("active.pin"), java.util.HexFormat.of().parseHex(f.pin.sha256()));
            }
            case "differentPayment" -> {
                var entries = f.pin.readPredecessor(original);
                Files.delete(f.pin.file());
                var other = SlimeworksEnergyRoster.payFurnace(entries, EPOCH, ElectricFurnace.Recipe.STONE)
                        .install(f.pin.file());
                Files.write(authority.resolve("active.pin"), java.util.HexFormat.of().parseHex(other.sha256()));
            }
            case "tornStage" -> Files.write(authority.resolve("next.swr"), new byte[3]);
            case "tornPin" -> Files.write(authority.resolve("next.pin"), new byte[3]);
        }
        var before = authorityImages(f.pins);
        var components = directoryImages(f.root);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(fault.equals("missingCredit") ? f.credit.debit() : f.credit);
        try (var channel = java.nio.channels.FileChannel.open(f.root.resolve(EPOCH + ".lock"),
                java.nio.file.StandardOpenOption.WRITE);
             var lock = fault.equals("busy") ? channel.lock() : null) {
            var failure = assertThrows(ExecutionException.class, () -> worker(() ->
                    f.pins.reconcileSavedFurnace(order, f.root, receipts, dir, () -> {
                        assertEquals("revoked", fault);
                        return false;
                    })));
            var io = assertInstanceOf(IOException.class, failure.getCause());
            if (fault.equals("revoked")) assertEquals("Furnace publication revoked", io.getMessage());
        }
        assertEquals(before, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertEquals(0, live.writes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"beforePin", "beforeMove", "afterMove"})
    void unloadDuringLockedReviewVetoesPublicationWithoutLosingTheStage(String cut) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var original = Files.readAllBytes(f.pin.file());
        var recipe = ElectricFurnace.Recipe.GLASS;
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(f.credit);
        SlimeworksEnergyRoster paid;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            paid = worker(() -> f.pins.debitFurnace(request, dir)).pin();
        }
        interruptSeal(f.pins, f.pin, original, cut.equals("afterMove"));
        if (cut.equals("beforePin")) Files.delete(f.pins.directory().resolve("next.pin"));
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        var proof = Files.readAllBytes(dir.resolve(OP + ".sfp"));
        live.sealMatches = rule -> rule == recipe;
        var order = ElectricFurnace.capture(f.credit, LOAD, f.pin.sha256(), rule -> live);
        assertNotNull(order);
        try (var watches = new SlimeworksEnergyIndex()) {
            var before = f.credit.debit().plan().before();
            var watch = watches.observe(before).orElseThrow();
            var pending = watch.armRepair();
            var reviewing = new CountDownLatch(1);
            var resume = new CountDownLatch(1);
            var task = new FutureTask<>(() -> f.pins.finishSavedFurnace(order, f.root, receipts, dir, () -> {
                reviewing.countDown();
                try {
                    assertTrue(resume.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException stopped) {
                    throw new AssertionError(stopped);
                }
                return pending.compareAndSet(true, false);
            }));
            Thread.startVirtualThread(task);
            try {
                assertTrue(reviewing.await(10, TimeUnit.SECONDS));
                var load = before.nodes().get(LOAD);
                watches.chunkUnavailable(load.world(), load.x() >> 4, load.z() >> 4);
                assertFalse(pending.get());
            } finally {
                resume.countDown();
            }
            var failure = assertThrows(ExecutionException.class, () -> task.get(10, TimeUnit.SECONDS));
            assertEquals("Furnace publication revoked", assertInstanceOf(IOException.class, failure.getCause()).getMessage());
            assertEquals(authority, authorityImages(f.pins));
            assertEquals(components, directoryImages(f.root));
            assertArrayEquals(proof, Files.readAllBytes(dir.resolve(OP + ".sfp")));
            watches.discard(watch);
            var retry = watches.observe(before).orElseThrow().armRepair();
            var fresh = ElectricFurnace.capture(f.credit, LOAD, f.pin.sha256(), rule -> live);
            assertEquals(paid, worker(() -> f.pins.finishSavedFurnace(fresh, f.root, receipts, dir,
                    () -> retry.compareAndSet(true, false))));
            assertFalse(retry.get());
            assertEquals(paid, worker(f.pins::current));
            assertEquals(0, live.writes);
        }
    }

    @ParameterizedTest
    @CsvSource({"GLASS,false", "GLASS,true", "STONE,false", "STONE,true"})
    void savedOrderBindsRecipeCreditAndReservationBeforePublication(ElectricFurnace.Recipe recipe, boolean moved)
            throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var original = Files.readAllBytes(f.pin.file());
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(f.credit);
        SlimeworksEnergyRoster paid;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            paid = worker(() -> f.pins.debitFurnace(request, dir)).pin();
        }
        interruptSeal(f.pins, f.pin, original, moved);
        if (!moved) Files.delete(f.pins.directory().resolve("next.pin"));
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        live.sealMatches = rule -> rule != recipe;
        var mismatch = ElectricFurnace.capture(f.credit, LOAD, f.pin.sha256(), rule -> live);
        assertNotNull(mismatch);
        live.sealMatches = rule -> rule == recipe;
        var stale = ElectricFurnace.capture(f.credit, LOAD, f.sealed.sha256(), rule -> live);
        // A different physical debit can name the same operation. Checking the UUID alone
        // would publish the staged payment using the original worker receipts.
        var debit = f.credit.debit();
        var plan = debit.plan();
        live.saved = new Debit(new Plan(plan.before(), OP, plan.tick() + 1, plan.input()),
                debit.revision(), debit.remaining(), debit.unitSha256());
        var other = ElectricFurnace.capture(SlimeworksEnergyFuel.Credit.forDebit(live.saved),
                LOAD, f.pin.sha256(), rule -> live);
        assertNotNull(other);
        live.saved = debit;
        var order = ElectricFurnace.capture(f.credit, LOAD, f.pin.sha256(), rule -> live);
        assertNotNull(order);
        assertEquals(recipe, order.recipe);
        assertThrows(IllegalStateException.class, () -> f.pins.finishSavedFurnace(order, f.root, receipts, dir, () -> true));
        BooleanSupplier unexpected = () -> fail("Claim requested before validation");
        for (var invalid : List.of(stale, mismatch, other)) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                    f.pins.finishSavedFurnace(invalid, f.root, receipts, dir, unexpected))).getCause());
        }
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                f.pins.finishSavedFurnace(order, f.root, List.of(f.credit.debit()), dir, unexpected))).getCause());
        assertEquals(authority, authorityImages(f.pins));
        Callable<SlimeworksEnergyRoster> finish = () -> f.pins.finishSavedFurnace(order, f.root, receipts, dir, () -> true);
        assertSingleWinner(finish);
        assertEquals(paid, worker(f.pins::current));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(finish)).getCause());
        var confirmed = authorityImages(f.pins);
        for (var invalid : List.of(stale, mismatch, other)) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                    f.pins.reconcileSavedFurnace(invalid, f.root, receipts, dir, unexpected))).getCause());
        }
        assertEquals(paid, worker(() -> f.pins.reconcileSavedFurnace(order, f.root, receipts, dir, () -> true)));
        assertEquals(confirmed, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertEquals(1, live.calls);
        assertEquals(0, live.writes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"noStage", "tornStage", "otherRecipe", "proof", "mirror", "activePin",
            "activeRoster", "busy", "missingCredit", "tornPin", "afterRename", "link"})
    void missingPaymentPinRequiresExactUnmovedStageAndIndependentEvidence(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        var original = Files.readAllBytes(f.pin.file());
        var recipe = ElectricFurnace.Recipe.GLASS;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            worker(() -> f.pins.debitFurnace(request, dir));
        }
        interruptSeal(f.pins, f.pin, original, fault.equals("afterRename"));
        var pending = f.pins.directory().resolve("next.pin");
        var stage = f.pins.directory().resolve("next.swr");
        var proof = dir.resolve(OP + ".sfp");
        Files.delete(pending);
        switch (fault) {
            case "noStage" -> Files.delete(stage);
            case "tornStage" -> Files.write(stage, new byte[7]);
            case "otherRecipe" -> {
                Files.delete(stage);
                SlimeworksEnergyRoster.payFurnace(f.pin.read(), EPOCH, ElectricFurnace.Recipe.STONE).install(stage);
            }
            case "proof" -> {
                var image = Files.readAllBytes(proof);
                image[image.length - 1] ^= 1;
                Files.write(proof, image);
            }
            case "mirror" -> Files.delete(f.root.resolve(EPOCH + ".pending"));
            case "activePin" -> Files.write(f.pins.directory().resolve("active.pin"), new byte[32]);
            case "activeRoster" -> Files.write(f.pin.file(), new byte[1]);
            case "tornPin" -> Files.write(pending, new byte[31]);
            case "link" -> Files.createSymbolicLink(pending, dir.resolve("absent"));
        }
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        var retained = Files.readAllBytes(proof);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(fault.equals("missingCredit") ? live.saved : f.credit);
        try (var channel = java.nio.channels.FileChannel.open(f.root.resolve(EPOCH + ".lock"),
                java.nio.file.StandardOpenOption.WRITE);
             var lock = fault.equals("busy") ? channel.lock() : null) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                    f.pins.finishRecordedFurnace(f.pin, f.root, receipts, OP, recipe, dir))).getCause());
        }
        assertEquals(authority, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertArrayEquals(retained, Files.readAllBytes(proof));
        assertEquals(0, live.writes);
    }

    @ParameterizedTest
    @CsvSource({"GLASS,beforePin", "GLASS,beforeRename", "GLASS,afterRename",
            "STONE,beforePin", "STONE,beforeRename", "STONE,afterRename"})
    void interruptedFurnaceDebitPublishesOnlyItsOriginalCharge(ElectricFurnace.Recipe recipe, String boundary)
            throws Exception {
        boolean moved = boundary.equals("afterRename");
        var live = new Furnace();
        var f = reserveFurnace(live, moved ? "fullCredit" : "credit");
        var original = Files.readAllBytes(f.pin.file());
        var components = directoryImages(f.root);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(f.credit);
        SlimeworksEnergyRoster paid;
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, recipe, live).orElseThrow();
            paid = worker(() -> f.pins.debitFurnace(request, dir)).pin();
        }
        var proof = dir.resolve(OP + ".sfp");
        var retained = Files.readAllBytes(proof);
        assertEquals(21 + original.length, retained.length);
        assertArrayEquals(original, Arrays.copyOfRange(retained, 21, retained.length));
        var paidBytes = Files.readAllBytes(paid.file());
        interruptSeal(f.pins, f.pin, original, moved);
        if (boundary.equals("beforePin")) Files.delete(f.pins.directory().resolve("next.pin"));
        var restarted = new SlimeworksEnergyPins(f.pins.directory(), Thread.currentThread());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, f::recover).getCause());
        Callable<SlimeworksEnergyRoster> finish = () ->
                restarted.finishRecordedFurnace(f.pin, f.root, receipts, OP, recipe, dir);
        assertThrows(IllegalStateException.class, finish::call);
        assertSingleWinner(finish);
        assertEquals(paid, worker(restarted::current));
        assertArrayEquals(paidBytes, Files.readAllBytes(paid.file()));
        assertArrayEquals(retained, Files.readAllBytes(proof));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(finish)).getCause());
        try (var index = worker(() -> restarted.recoverReviewedFuel(paid, f.root, receipts))) {
            var row = index.reviewSavedFuel(1, f.credit, live).orElseThrow();
            assertEquals(recipe, row.paidRecipe());
            assertEquals(Map.of(GEN, 5L, LOAD, 0L), row.projectedBalances());
            assertEquals(5, index.reviewFurnace(2, f.credit, live).orElseThrow().unresolvedUnits());
            assertTrue(index.prepareFurnace(3, f.credit, recipe, live).isEmpty());
            assertTrue(index.preparePostedTransfer(4, 10, f.credit, live).isEmpty());
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertEquals(components, directoryImages(f.root));
        assertEquals(1, live.calls);
        assertEquals(0, live.writes);
        assertNull(live.slot);
    }

    @ParameterizedTest
    @ValueSource(strings = {"recipe", "operation", "wrongStage", "predecessor", "missingProof", "tornPin",
            "missingMirror", "unpaid", "unrecoverable", "stale", "busyOwner", "wrongActiveRoster", "otherTick"})
    void interruptedFurnaceDebitRequiresExactProofBeforeReplacingFiles(String fault) throws Exception {
        var live = new Furnace();
        if (fault.equals("unrecoverable")) live.generator = generator(10);
        var f = reserveFurnace(live, "credit");
        var original = Files.readAllBytes(f.pin.file());
        var stage = f.pins.directory().resolve("next.swr");
        var pending = f.pins.directory().resolve("next.pin");
        var active = f.pins.directory().resolve("active.pin");
        var reservation = f.pin.read();
        if (fault.equals("otherTick")) {
            // A valid allocation for the same five units, but not the one in the independent pin.
            var row = reservation.getFirst();
            var posted = new SlimeworksEnergyRoster.Entry(row.epoch(), row.floor(), row.installations(),
                    row.floorState(), row.fuelDigest(), row.postedBalance(), null);
            reservation = SlimeworksEnergyRoster.reservePosted(List.of(posted), f.credit, 10)
                    .install(dir.resolve("other.swr")).read();
        }
        var candidate = SlimeworksEnergyRoster.payFurnace(reservation, EPOCH, ElectricFurnace.Recipe.GLASS)
                .install(stage);
        Files.write(pending, java.util.HexFormat.of().parseHex(candidate.sha256()));
        switch (fault) {
            case "tornPin" -> Files.write(pending, new byte[31]);
            case "missingMirror" -> Files.delete(f.root.resolve(EPOCH + ".pending"));
            case "stale" -> Files.write(active, new byte[32]);
            case "wrongActiveRoster" -> Files.write(f.pin.file(), new byte[0]);
            case "unpaid" -> {
                Files.write(stage, original);
                Files.write(pending, Files.readAllBytes(active));
            }
            case "predecessor", "recipe" -> {
                Files.move(stage, f.pin.file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                if (fault.equals("predecessor")) original[original.length - 1] ^= 1;
            }
        }
        var proof = fault.equals("missingProof") ? null : original;
        var operation = fault.equals("operation") ? UUID.randomUUID() : OP;
        var recipe = fault.equals("recipe") ? ElectricFurnace.Recipe.STONE : ElectricFurnace.Recipe.GLASS;
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(fault.equals("wrongStage") ? live.saved : f.credit);
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        try (var channel = java.nio.channels.FileChannel.open(f.root.resolve(EPOCH + ".lock"),
                java.nio.file.StandardOpenOption.WRITE);
             var lock = fault.equals("busyOwner") ? channel.lock() : null) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                    f.pins.finishInterruptedFurnace(f.pin, f.root, receipts, operation, recipe, proof))).getCause());
        }
        assertEquals(authority, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, f::recover).getCause());
        assertEquals(0, live.writes);
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"beforeRename", "afterRename", "unknownRecipe", "missingDebit", "changedPin", "truncated"})
    void uncertainFurnacePaymentsDoNotReissueWorkOrAllowReservationCompletion(String fault) throws Exception {
        var live = new Furnace();
        var f = reserveFurnace(live, "credit");
        byte[] original = Files.readAllBytes(f.pin.file());
        try (var index = f.recover()) {
            var request = index.prepareFurnace(1, f.credit, ElectricFurnace.Recipe.GLASS, live).orElseThrow();
            worker(() -> f.pins.debitFurnace(request, dir));
        }
        var bytes = Files.readAllBytes(f.pin.file());
        var active = f.pins.directory().resolve("active.pin");
        switch (fault) {
            case "beforeRename", "afterRename" -> interruptSeal(f.pins, f.pin, original, fault.equals("afterRename"));
            case "unknownRecipe", "missingDebit" -> {
                bytes[bytes.length - 1] = (byte) (fault.equals("unknownRecipe") ? 127 : 0);
                Files.write(f.pin.file(), bytes);
                Files.write(active, java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
            }
            case "changedPin" -> Files.write(active, java.util.HexFormat.of().parseHex(f.pin.sha256()));
            case "truncated" -> Files.write(f.pin.file(), Arrays.copyOf(bytes, bytes.length - 1));
            default -> fail(fault);
        }
        var files = authorityImages(f.pins);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(f.pins::current)).getCause());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> f.pins.recover(f.root))).getCause());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> f.pins.finishInterruptedReservation(f.pin, f.root,
                        List.of(f.credit), OP, 9))).getCause());
        assertEquals(files, authorityImages(f.pins));
        assertEquals(0, live.writes);
        assertNull(live.slot);
    }

    private record Posted(Path root, SlimeworksEnergyPins pins, SlimeworksEnergyRoster sealed,
                          SlimeworksEnergyRoster pin, SlimeworksEnergyFuel.Credit credit) {
        SlimeworksEnergyIndex batch(SlimeworksEnergyFurnaceClaim claim) throws Exception {
            return worker(() -> pins.reviewFurnaceBatch(root, List.of(credit), claim, () -> true));
        }

        SlimeworksEnergyIndex recover() throws Exception {
            return worker(() -> pins.recoverReviewedFuel(pin, root, List.of(credit)));
        }
    }

    private Posted post(Live live, String mode) throws Exception {
        try (var ignored = recoverFuel(live, mode)) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        if (mode.equals("fullIntent") || mode.equals("full")) {
            try (var recovery = worker(() -> pins.recover(root))) {
                var request = recovery.prepareFuelRecovery(0, live.saved, live).orElseThrow();
                assertEquals(credit, worker(() -> pins.finishFuelRecovery(request)));
            }
        }
        var sealed = worker(() -> pins.sealFuel(pins.current(), root, List.of(credit)));
        try (var index = worker(() -> pins.recoverReviewedFuel(sealed, root, List.of(credit)))) {
            assertTrue(index.preparePostedTransfer(1, 9, credit, live).isEmpty());
        }
        var posted = worker(() -> pins.postCredit(sealed, root, List.of(credit), OP));
        return new Posted(root, pins, sealed, posted, credit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "replaced", "demand"})
    void postedReservationAndRestartReviewRequireTheOriginalConsumer(String change) throws Exception {
        var live = new Live();
        live.slot = input(4, 7, 10);
        var f = post(live, "credit");
        var original = live.consumer;
        var other = switch (change) {
            case "missing" -> null;
            case "replaced" -> new Node(UUID.randomUUID(), WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
            default -> new Node(LOAD, WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 4, 0);
        };
        SlimeworksEnergyRoster reserved;
        try (var index = f.recover()) {
            live.consumer = other;
            assertTrue(index.preparePostedTransfer(1, 11, f.credit, live).isEmpty());
            assertEquals(f.pin, worker(f.pins::current));
            live.consumer = original;
            assertNull(index.reviewSavedFuel(1, f.credit, live).orElseThrow().reservation());
            var request = index.preparePostedTransfer(1, 11, f.credit, live).orElseThrow();
            reserved = worker(() -> f.pins.reservePostedTransfer(request));
        }

        var files = authorityImages(f.pins);
        try (var index = worker(() -> f.pins.recoverReviewedFuel(reserved, f.root, List.of(f.credit)))) {
            live.consumer = other;
            assertTrue(index.reviewSavedFuel(1, f.credit, live).isEmpty());
            live.consumer = original;
            var row = index.reviewSavedFuel(1, f.credit, live).orElseThrow();
            assertEquals(20, row.postedBalance());
            assertEquals(Map.of(GEN, 15L, LOAD, 0L), row.reservation().after());
            assertEquals(List.of(new SlimeworksEnergyNetwork.Admission(LOAD, 5)), row.reservation().consumers());
            assertTrue(index.preparePostedTransfer(1, 12, f.credit, live).isEmpty());
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertEquals(files, authorityImages(f.pins));
        assertEquals(3, live.slot.count());
        assertEquals(1, live.calls);
    }

    private static SlimeworksEnergyRoster stageReservation(Posted f, long tick) throws IOException {
        var stage = SlimeworksEnergyRoster.reservePosted(f.pin.read(), f.credit, tick)
                .install(f.pins.directory().resolve("next.swr"));
        Files.write(f.pins.directory().resolve("next.pin"), java.util.HexFormat.of().parseHex(stage.sha256()));
        return stage;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interruptedReservationFinishesOnceWithoutReplayingTheTransfer(boolean moved) throws Exception {
        var live = new Live();
        live.generator = generator(0);
        live.slot = input(4, 7, 10);
        var f = post(live, "fullCredit");
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(f.credit);
        var stage = stageReservation(f, 9);
        var image = Files.readAllBytes(stage.file());
        if (moved) Files.move(stage.file(), f.pin.file(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        var checkpoint = Files.readAllBytes(f.root.resolve(EPOCH + ".swe"));
        var fuel = Files.readAllBytes(f.root.resolve(EPOCH + ".lock"));

        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, f::recover).getCause());
        assertThrows(IllegalStateException.class,
                () -> f.pins.finishInterruptedReservation(f.pin, f.root, receipts, OP, 9));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> f.pins.finishInterruptedPost(f.pin, f.root, receipts, OP))).getCause());
        assertSingleWinner(() -> f.pins.finishInterruptedReservation(f.pin, f.root, receipts, OP, 9));

        var restarted = new SlimeworksEnergyPins(f.pins.directory(), Thread.currentThread());
        var current = worker(restarted::current);
        assertEquals(stage.sha256(), current.sha256());
        assertArrayEquals(image, Files.readAllBytes(current.file()));
        assertTrue(Files.notExists(stage.file()));
        assertTrue(Files.notExists(f.pins.directory().resolve("next.pin")));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> restarted.finishInterruptedReservation(f.pin, f.root, receipts, OP, 9))).getCause());
        try (var index = worker(() -> restarted.recoverReviewedFuel(current, f.root, receipts))) {
            var row = index.reviewSavedFuel(1, f.credit, live).orElseThrow();
            assertEquals(10, row.postedBalance());
            assertEquals(0, row.completedTransfers());
            assertEquals(9, row.reservation().tick());
            assertEquals(5, row.reservation().consumedUnits());
            assertEquals(5, row.reservation().after().get(GEN));
            assertTrue(index.preparePostedTransfer(2, 10, f.credit, live).isEmpty());
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertArrayEquals(checkpoint, Files.readAllBytes(f.root.resolve(EPOCH + ".swe")));
        assertArrayEquals(fuel, Files.readAllBytes(f.root.resolve(EPOCH + ".lock")));
        assertArrayEquals(fuel, Files.readAllBytes(f.root.resolve(EPOCH + ".pending")));
        assertEquals(1, live.calls);
        assertEquals(3, live.slot.count());
    }

    @ParameterizedTest
    @ValueSource(strings = {"otherTick", "otherOperation", "wrongStage", "noReservation", "tornPin", "missingPin",
            "wrongPrevious", "changedAllocation", "missingMirror", "busyOwner", "missingRoster", "stale"})
    void interruptedReservationRequiresIndependentProofAndPreservesUncertainFiles(String fault) throws Exception {
        var live = new Live();
        var f = post(live, "credit");
        var staged = stageReservation(f, 9);
        var active = f.pins.directory().resolve("active.pin");
        var pending = f.pins.directory().resolve("next.pin");
        var expected = fault.equals("wrongPrevious") ? f.sealed : f.pin;
        switch (fault) {
            case "missingPin" -> Files.delete(pending);
            case "tornPin" -> Files.write(pending, new byte[31]);
            case "missingRoster" -> Files.delete(f.pin.file());
            case "missingMirror" -> Files.delete(f.root.resolve(EPOCH + ".pending"));
            case "stale" -> Files.write(active, new byte[32]);
            case "wrongPrevious" -> {
                // The candidate is valid, but the independently retained hash predates posting.
                Files.write(active, java.util.HexFormat.of().parseHex(f.sealed.sha256()));
                Files.move(staged.file(), f.pin.file(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            }
            case "changedAllocation" -> {
                var changed = Files.readAllBytes(staged.file());
                changed[changed.length - 1] ^= 1;
                Files.write(staged.file(), changed);
                Files.write(pending, java.security.MessageDigest.getInstance("SHA-256").digest(changed));
            }
            case "noReservation" -> {
                Files.delete(staged.file());
                Files.copy(f.pin.file(), staged.file());
                Files.write(pending, Files.readAllBytes(active));
            }
        }
        var original = authorityImages(f.pins);
        var operation = fault.equals("otherOperation") ? UUID.randomUUID() : OP;
        long tick = fault.equals("otherTick") ? 10 : 9;
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(fault.equals("wrongStage") ? live.saved : f.credit);
        try (var channel = java.nio.channels.FileChannel.open(f.root.resolve(EPOCH + ".lock"),
                java.nio.file.StandardOpenOption.WRITE);
             var lock = fault.equals("busyOwner") ? channel.lock() : null) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.finishInterruptedReservation(expected, f.root, receipts, operation, tick)))
                    .getCause());
        }
        assertEquals(original, authorityImages(f.pins));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(f.pins::current)).getCause());
        assertEquals(1, live.calls);
    }

    private static Map<Path, String> authorityImages(SlimeworksEnergyPins pins) throws IOException {
        return directoryImages(pins.directory());
    }

    private static Map<Path, String> directoryImages(Path directory) throws IOException {
        var result = new java.util.HashMap<Path, String>();
        try (var paths = Files.newDirectoryStream(directory)) {
            for (var path : paths) result.put(path, Files.isSymbolicLink(path)
                    ? "link " + Files.readSymbolicLink(path) : SlimeworksEnergyFuel.unitDigest(Files.readAllBytes(path)));
        }
        return result;
    }

    // One face-connected cable crosses x=-16/-17. The two buffers have
    // different input limits and the source can supply at most five units.
    private static final UUID CABLE = new UUID(4, 5), SECOND = new UUID(4, 6);

    private static class Charging extends Live {
        Node cable = new Node(CABLE, WORLD, -17, 64, 0, Kind.CABLE, 0, 0, 0, 0, 0, 0);
        Node second = new Node(SECOND, WORLD, -18, 64, 1, Kind.CAPACITOR, 1, 12, 3, 3, 0, 0);

        Charging() {
            generator = generator(0);
            slot = input(4, 7, 10);
            consumer = new Node(LOAD, WORLD, -18, 64, 0, Kind.CAPACITOR, 6, 8, 4, 3, 0, 0);
        }

        @Override public Probe probe(Position p) {
            var base = super.probe(p);
            if (!loaded) return base;
            if (Position.of(cable).equals(p)) return Probe.node(cable);
            if (Position.of(second).equals(p)) return Probe.node(second);
            return base;
        }
    }

    @Test void stationaryProtectionBindsAllAndOnlyTheDeclaredWorldPositions() {
        var live = new Charging();
        var plan = new Plan(live.start(), OP, 8, live.slot);
        var seen = new java.util.HashSet<UUID>();
        var sites = SlimeworksEnergyTopology.stationarySites(plan, node -> seen.add(node.installation()));
        assertEquals(plan.before().nodes().keySet(), seen);
        assertEquals(java.util.Set.of(Position.of(live.generator), Position.of(live.cable),
                Position.of(live.consumer), Position.of(live.second)), sites);
        assertFalse(sites.contains(new Position(OP, -18, 64, 1)));
        assertFalse(sites.contains(new Position(WORLD, -18, 65, 1)));
        assertThrows(UnsupportedOperationException.class, sites::clear);
        assertEquals(0, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"generator", "cable", "first", "second"})
    void oneUnavailableOrReplacedCarrierPreventsPartialProtection(String missing) {
        var live = new Charging();
        var plan = new Plan(live.start(), OP, 8, live.slot);
        var id = switch (missing) {
            case "generator" -> GEN;
            case "cable" -> CABLE;
            case "first" -> LOAD;
            default -> SECOND;
        };
        assertTrue(SlimeworksEnergyTopology.stationarySites(plan, node -> !node.installation().equals(id)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"noBuffer", "extraGenerator", "consumer", "gap", "diagonal", "oversized", "limit"})
    void malformedStationaryNetworksNeverReadTiles(String shape) {
        var live = new Charging();
        var nodes = new java.util.HashMap<>(live.start().nodes());
        switch (shape) {
            case "noBuffer" -> { nodes.remove(LOAD); nodes.remove(SECOND); }
            case "extraGenerator" -> nodes.put(SECOND,
                    new Node(SECOND, WORLD, -18, 64, 1, Kind.GENERATOR, 0, 10, 0, 5, 0, 0));
            case "consumer" -> nodes.put(SECOND,
                    new Node(SECOND, WORLD, -18, 64, 1, Kind.CONSUMER, 0, 0, 0, 0, 5, 0));
            case "gap" -> nodes.remove(CABLE);
            case "diagonal" -> nodes.put(SECOND,
                    new Node(SECOND, WORLD, -19, 64, 1, Kind.CAPACITOR, 0, 10, 5, 5, 0, 0));
            default -> {
                int count = SlimeworksEnergyTopology.MAX_STATIONARY_SITES + (shape.equals("limit") ? 0 : 1);
                while (nodes.size() < count) {
                    var id = new UUID(7, nodes.size());
                    nodes.put(id, new Node(id, WORLD, -18, 64, nodes.size() - 2, Kind.CABLE, 0, 0, 0, 0, 0, 0));
                }
            }
        }
        var state = new State(EPOCH, 0, -1, 17, SlimeworksEnergyTickJournal.Phase.READY, nodes, null);
        var reads = new ArrayList<UUID>();
        var sites = SlimeworksEnergyTopology.stationarySites(new Plan(state, OP, 8, live.slot),
                node -> reads.add(node.installation()));
        int expected = shape.equals("limit") ? nodes.size() : 0;
        assertEquals(expected, reads.size());
        assertEquals(expected, sites.size());
    }

    private Posted reserveCharge(Live live, String mode) throws Exception {
        var f = post(live, mode);
        try (var index = f.recover()) {
            assertTrue(index.prepareCapacitorCharge(0, f.credit, live).isEmpty());
            var request = index.preparePostedTransfer(1, 9, f.credit, live).orElseThrow();
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.chargeCapacitors(request))).getCause());
            var reserved = worker(() -> f.pins.reservePostedTransfer(request));
            return new Posted(f.root, f.pins, f.pin, reserved, f.credit);
        }
    }

    private void checkCharged(Posted f, Charging live) throws Exception {
        var pins = new SlimeworksEnergyPins(f.pins.directory(), Thread.currentThread());
        var pin = worker(pins::current);
        var images = authorityImages(pins);
        try (var index = worker(() -> pins.recoverReviewedFuel(pin, f.root, List.of(f.credit)))) {
            var row = index.reviewSavedFuel(1, f.credit, live).orElseThrow();
            assertTrue(row.capacitorsCharged());
            assertNull(row.paidRecipe());
            assertEquals(0L, row.completedTransfers());
            assertEquals(10L, row.postedBalance());
            assertEquals(9L, row.reservation().tick());
            assertEquals(0L, row.reservation().consumedUnits());
            assertEquals(Map.of(GEN, 10L, CABLE, 0L, LOAD, 6L, SECOND, 1L), row.reservation().before());
            assertEquals(Map.of(GEN, 5L, CABLE, 0L, LOAD, 8L, SECOND, 4L), row.projectedBalances());
            assertEquals(row.reservation().after(), row.projectedBalances());
            assertEquals(List.of(new SlimeworksEnergyNetwork.Flow(GEN, LOAD, 2),
                    new SlimeworksEnergyNetwork.Flow(GEN, SECOND, 3)), row.reservation().movements());
            assertTrue(index.prepareCapacitorCharge(2, f.credit, live).isEmpty());
            assertTrue(index.preparePostedTransfer(3, 10, f.credit, live).isEmpty());
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertEquals(1, live.calls);
        assertEquals(3, live.slot.count());
        assertEquals(images, authorityImages(pins));
    }

    private String settleForStartup(Posted f, Charging live) throws Exception {
        try (var index = f.recover()) {
            var charge = index.prepareCapacitorCharge(1, f.credit, live).orElseThrow();
            return worker(() -> f.pins.chargeCapacitors(charge)).sha256();
        }
    }

    @Test void lateProofMustMatchTheIndependentFootprintWithoutChangingProtection() throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        String pin = settleForStartup(f, live);
        var files = directoryImages(f.root);
        var authority = authorityImages(f.pins);
        var declared = new ArrayList<>(List.of(Position.of(live.generator), Position.of(live.cable),
                Position.of(live.consumer), Position.of(live.second)));
        var exact = SlimeworksEnergyTopology.stationaryFootprint(declared);
        var partial = SlimeworksEnergyTopology.stationaryFootprint(declared.subList(0, 3));
        declared.set(3, new Position(WORLD, -18, 65, 0));
        var shifted = SlimeworksEnergyTopology.stationaryFootprint(declared);
        declared.add(Position.of(live.second));
        var extra = SlimeworksEnergyTopology.stationaryFootprint(declared);
        declared.clear();
        int reads = live.probes;
        live.loaded = false;
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> f.pins.stationaryHold(f.root, f.pin.sha256()))).getCause());
        live.loaded = true;
        var hold = worker(() -> f.pins.stationaryHold(f.root, pin));
        for (var wrong : List.of(partial, shifted, extra)) {
            assertFalse(wrong.isEmpty());
            assertFalse(hold.matches(wrong, pin, f.credit, ignored -> fail("Premature chunk read")));
        }
        assertTrue(hold.matches(exact, pin, f.credit, ignored -> pin));
        assertEquals(4, exact.size());
        assertEquals(reads, live.probes);
        assertEquals(files, directoryImages(f.root));
        assertEquals(authority, authorityImages(f.pins));
        checkCharged(f, live);
    }

    @Test void eachOccupiedChunkMustReportTheSameSettledPinWithoutReplayingFuel() throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        String pin = settleForStartup(f, live);
        var authority = authorityImages(f.pins);
        var files = directoryImages(f.root);
        var hold = worker(() -> f.pins.stationaryHold(f.root, pin));
        var sites = java.util.Set.of(Position.of(live.generator), Position.of(live.cable),
                Position.of(live.consumer), Position.of(live.second));
        var occupied = java.util.Set.of(new SlimeworksEnergyStore.Chunk(WORLD, -1, 0),
                new SlimeworksEnergyStore.Chunk(WORLD, -2, 0));
        var seen = new java.util.HashSet<SlimeworksEnergyStore.Chunk>();
        assertTrue(hold.matches(sites, pin, f.credit, chunk -> {
            assertTrue(seen.add(chunk), "Duplicate chunk probe");
            return pin;
        }));
        assertEquals(occupied, seen);
        for (var behind : occupied) {
            assertFalse(hold.matches(sites, pin, f.credit, chunk -> behind.equals(chunk) ? null : pin));
            assertFalse(hold.matches(sites, pin, f.credit, chunk -> behind.equals(chunk) ? f.pin.sha256() : pin));
            assertFalse(hold.matches(sites, pin, f.credit, chunk -> {
                if (behind.equals(chunk)) throw new IllegalStateException("Chunk unavailable");
                return pin;
            }));
        }
        assertTrue(hold.matches(sites, pin, f.credit, ignored -> pin));
        assertEquals(files, directoryImages(f.root));
        assertEquals(authority, authorityImages(f.pins));
        checkCharged(f, live);
    }

    @ParameterizedTest
    @ValueSource(strings = {"exact", "missing", "rollback", "lateRollback", "unload", "revision",
            "replaced", "extended", "stalePin", "latePin", "exception"})
    void stationaryStartupChecksPhysicalStockAndBoundaryWithoutReplay(String fault) throws Exception {
        class Physical extends Charging {
            boolean extra;
            @Override public Probe probe(Position pos) {
                var found = super.probe(pos);
                if (extra && pos.x() >= -15) {
                    assertEquals(-15, pos.x(), "Discovery followed an undeclared branch");
                    return Probe.node(new Node(OP, WORLD, pos.x(), pos.y(), pos.z(), Kind.CABLE, 0, 0, 0, 0, 0, 0));
                }
                return found;
            }
        }
        var live = new Physical();
        var f = reserveCharge(live, "credit");
        String pin = settleForStartup(f, live);
        var hold = worker(() -> f.pins.stationaryHold(f.root, pin));
        var sites = SlimeworksEnergyTopology.stationaryDeclaration(f.credit.debit().plan());
        var files = directoryImages(f.root);
        var authority = authorityImages(f.pins);
        int reads = live.savedReads;
        int probes = live.probes;
        switch (fault) {
            case "missing" -> live.saved = null;
            case "rollback" -> live.slot = f.credit.debit().plan().input();
            case "lateRollback" -> live.during = () -> live.slot = f.credit.debit().plan().input();
            case "unload" -> live.loaded = false;
            case "revision" -> live.during = () -> live.revision++;
            case "replaced" -> live.second = new Node(OP, WORLD, -18, 64, 1, Kind.CAPACITOR, 1, 12, 3, 3, 0, 0);
            case "extended" -> live.extra = true;
            case "exception" -> live.onSavedRead = () -> { throw new IllegalStateException("Unavailable"); };
        }
        boolean matched = hold.matchesPhysical(sites, pin, f.credit, chunk -> {
            if (fault.equals("stalePin") || (fault.equals("latePin") && live.probes > probes)) return f.pin.sha256();
            return pin;
        }, live);
        assertEquals(fault.equals("exact"), matched);
        if (fault.equals("stalePin")) {
            assertEquals(reads, live.savedReads);
            assertEquals(probes, live.probes);
        }
        if (fault.equals("exact")) assertEquals(reads + 2, live.savedReads);
        assertTrue(live.probes - probes <= 1 + 6 * sites.size());
        assertEquals(1, live.calls);
        assertEquals(files, directoryImages(f.root));
        assertEquals(authority, authorityImages(f.pins));
    }

    @Test void startupDeniesExactSitesBeforeAnyTileReadWithoutReissuingCredit() throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        String pin = settleForStartup(f, live);
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        var pins = new SlimeworksEnergyPins(f.pins.directory(), Thread.currentThread());
        assertThrows(IllegalStateException.class, () -> pins.stationaryHold(f.root, pin));
        live.loaded = false;
        int reads = live.probes;
        var hold = worker(() -> pins.stationaryHold(f.root, pin));
        var expected = java.util.Set.of(Position.of(live.generator), Position.of(live.cable),
                Position.of(live.consumer), Position.of(live.second));
        assertFalse(hold.matches(expected, f.pin.sha256(), f.credit, ignored -> fail("Premature chunk read")));
        assertFalse(hold.matches(expected, pin, null, ignored -> fail("Premature chunk read")));
        var original = f.credit.debit().plan();
        var other = new Plan(original.before(), UUID.randomUUID(), original.tick(), original.input());
        var changed = SlimeworksEnergyFuel.Credit.forDebit(new Debit(other, 8, 3, DIGEST));
        assertFalse(hold.matches(expected, pin, changed, ignored -> fail("Premature chunk read")));
        assertTrue(hold.matches(expected, pin, f.credit, ignored -> pin));
        assertEquals(reads, live.probes);
        assertEquals(authority, authorityImages(pins));
        assertEquals(components, directoryImages(f.root));
        live.loaded = true;
        checkCharged(f, live);
    }

    @ParameterizedTest
    @ValueSource(strings = {"reserved", "stale", "empty", "null", "extra", "truncated", "pending",
            "missingMarker", "missingReceipt", "changedReceipt", "changedMirror", "rollback", "staged"})
    void ambiguousStartupCannotReturnPartialProtectionOrEditEvidence(String fault) throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        var owners = f.pins.directory();
        var oldRoster = Files.readAllBytes(owners.resolve("owners.swr"));
        String pin = fault.equals("reserved") ? f.pin.sha256() : settleForStartup(f, live);
        var expected = switch (fault) {
            case "stale" -> f.pin.sha256();
            case "empty" -> "";
            case "null" -> null;
            default -> pin;
        };
        var receipt = f.root.resolve(EPOCH + ".pending");
        var mirror = f.root.resolve(EPOCH + ".lock");
        switch (fault) {
            case "extra" -> Files.createFile(f.root.resolve("stray.swe"));
            case "truncated" -> Files.write(f.root.resolve(EPOCH + ".swe"), new byte[1]);
            case "pending" -> Files.createFile(owners.resolve("next.pin"));
            case "missingMarker" -> Files.delete(mirror);
            case "missingReceipt" -> Files.delete(receipt);
            case "changedReceipt", "changedMirror" -> {
                var target = fault.equals("changedMirror") ? mirror : receipt;
                var bytes = Files.readAllBytes(target);
                bytes[bytes.length - 1] ^= 1;
                Files.write(target, bytes);
            }
            case "rollback" -> Files.write(owners.resolve("owners.swr"), oldRoster);
            case "staged" -> Files.createFile(owners.resolve("next.swr"));
        }
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> f.pins.stationaryHold(f.root, expected))).getCause());
        assertEquals(authority, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"credit", "fullCredit"})
    void lostChargeAcknowledgementConfirmsOnlyThePublishedDigest(String mode) throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, mode);
        var before = f.pin.sha256();
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(f.credit);
        settleForStartup(f, live); // discard the result as if the caller never received it
        var owners = authorityImages(f.pins);
        var components = directoryImages(f.root);
        var fresh = new SlimeworksEnergyPins(f.pins.directory(), Thread.currentThread());
        assertThrows(IllegalStateException.class, () -> fresh.confirmPublishedCharge(before, f.root, receipts, OP));
        live.loaded = false;
        int probes = live.probes;
        var confirmed = worker(() -> fresh.confirmPublishedCharge(before, f.root, receipts, OP));
        assertNotEquals(before, confirmed);
        assertEquals(worker(fresh::current).sha256(), confirmed);
        assertEquals(confirmed, worker(() -> fresh.confirmPublishedCharge(before, f.root, receipts, OP)));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                fresh.finishInterruptedCharge(f.pin, f.root, receipts, OP))).getCause());
        assertEquals(probes, live.probes);
        assertEquals(owners, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        live.loaded = true;
        checkCharged(f, live);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anotherSealPreventsConfirmationEvenIfTheChargedRowStillMatches(boolean duplicate) throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "fullCredit");
        settleForStartup(f, live);
        var charged = worker(f.pins::current);
        var original = charged.read().stream().filter(e -> EPOCH.equals(e.epoch())).findFirst().orElseThrow();
        var second = recordSecondCredit(f.root, new UUID(7, 1), duplicate ? OP : new UUID(8, 1));
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(f.credit, second);
        var changed = worker(() -> f.pins.sealFuel(charged, f.root, receipts));
        assertTrue(changed.read().contains(original));
        var owners = authorityImages(f.pins);
        var components = directoryImages(f.root);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                f.pins.confirmPublishedCharge(f.pin.sha256(), f.root, receipts, OP))).getCause());
        assertEquals(owners, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
    }

    @ParameterizedTest
    @ValueSource(strings = {"uncharged", "wrongTick", "wrongOperation", "wrongCredit", "debit", "duplicate",
            "missing", "noDigest", "shortDigest", "posted", "current", "pending", "stage", "tornPin",
            "roster", "checkpoint", "receipt", "mirror", "busy"})
    void uncertainChargeConfirmationPreservesEveryFile(String fault) throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        var owners = f.pins.directory();
        var receipts = new ArrayList<SlimeworksEnergyFuel.Evidence>();
        receipts.add(f.credit);
        var expected = switch (fault) {
            case "wrongTick" -> {
                // A valid reservation for the same operation and amounts at another tick.
                var posted = f.pin.read().getFirst();
                var row = new SlimeworksEnergyRoster.Entry(posted.epoch(), posted.floor(), posted.installations(),
                        posted.floorState(), posted.fuelDigest(), posted.postedBalance(), null);
                yield SlimeworksEnergyRoster.reservePosted(List.of(row), f.credit, 10)
                        .install(dir.resolve("another.swr")).sha256();
            }
            case "noDigest" -> null;
            case "shortDigest" -> f.pin.sha256().substring(1);
            case "posted" -> f.sealed.sha256();
            default -> f.pin.sha256();
        };
        if (!fault.equals("uncharged")) settleForStartup(f, live);
        var digest = fault.equals("current") ? worker(f.pins::current).sha256() : expected;
        var operation = fault.equals("wrongOperation") ? UUID.randomUUID() : OP;
        switch (fault) {
            case "wrongCredit" -> {
                var plan = f.credit.debit().plan();
                var changed = new Plan(plan.before(), OP, plan.tick() + 1, plan.input());
                receipts.set(0, SlimeworksEnergyFuel.Credit.forDebit(new Debit(changed, 8, 3, DIGEST)));
            }
            case "debit" -> receipts.set(0, f.credit.debit());
            case "duplicate" -> receipts.add(f.credit);
            case "missing" -> receipts.clear();
            case "pending" -> Files.copy(owners.resolve("active.pin"), owners.resolve("next.pin"));
            case "stage" -> Files.copy(f.pin.file(), owners.resolve("next.swr"));
            case "tornPin" -> Files.write(owners.resolve("active.pin"), new byte[31]);
            case "roster" -> Files.write(f.pin.file(), new byte[1]);
            case "checkpoint" -> Files.write(f.root.resolve(EPOCH + ".swe"), new byte[1]);
            case "receipt" -> Files.delete(f.root.resolve(EPOCH + ".pending"));
            case "mirror" -> Files.write(f.root.resolve(EPOCH + ".lock"), new byte[1]);
        }
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        try (var channel = fault.equals("busy") ? java.nio.channels.FileChannel.open(
                owners.resolve("owners.lock"), java.nio.file.StandardOpenOption.WRITE) : null;
             var lock = channel == null ? null : channel.lock()) {
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                    f.pins.confirmPublishedCharge(digest, f.root, receipts, operation))).getCause());
        }
        assertEquals(authority, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        assertEquals(1, live.calls);
    }

    @Test void chargeBothBuffersOnceAcrossAChunkBoundary() throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "fullCredit");
        var checkpoint = Files.readAllBytes(f.root.resolve(EPOCH + ".swe"));
        try (var index = f.recover(); var stale = f.recover()) {
            var row = index.reviewSavedFuel(0, f.credit, live).orElseThrow();
            assertFalse(row.capacitorsCharged());
            assertEquals(row.reservation().before(), row.projectedBalances());
            var charge = index.prepareCapacitorCharge(1, f.credit, live).orElseThrow();
            var rival = stale.prepareCapacitorCharge(2, f.credit, live).orElseThrow();
            assertTrue(index.prepareCapacitorCharge(3, f.credit, live).isEmpty());
            assertThrows(IllegalStateException.class, () -> f.pins.chargeCapacitors(charge));
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.reservePostedTransfer(charge))).getCause());
            assertSingleWinner(() -> f.pins.chargeCapacitors(charge));
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.chargeCapacitors(rival))).getCause());
        }
        assertEquals(8 + 32 * 169, Files.size(f.pin.file()));
        checkCharged(f, live);
        assertArrayEquals(checkpoint, Files.readAllBytes(f.root.resolve(EPOCH + ".swe")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"unloaded", "replacement", "during", "cable", "buffer", "chunk", "world", "close", "receipt"})
    void capacitorChargeRequiresUnbrokenOwnership(String event) throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        var before = authorityImages(f.pins);
        try (var index = f.recover()) {
            if (event.equals("unloaded")) live.loaded = false;
            if (event.equals("replacement"))
                live.second = new Node(UUID.randomUUID(), WORLD, -18, 64, 1, Kind.CAPACITOR, 1, 12, 3, 3, 0, 0);
            if (event.equals("during")) live.onSavedRead = () -> index.chunkUnavailable(WORLD, -2, 0);
            var request = index.prepareCapacitorCharge(1, f.credit, live);
            if (List.of("unloaded", "replacement", "during").contains(event)) {
                assertTrue(request.isEmpty());
            } else {
                var charge = request.orElseThrow();
                switch (event) {
                    case "cable" -> index.blockChanged(Position.of(live.cable));
                    case "buffer" -> index.inventoryChanged(Position.of(live.second));
                    case "chunk" -> index.chunkUnavailable(WORLD, -2, 0);
                    case "world" -> index.worldUnavailable(WORLD);
                    case "close" -> index.close();
                    case "receipt" -> Files.delete(f.root.resolve(EPOCH + ".pending"));
                }
                assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                        () -> worker(() -> f.pins.chargeCapacitors(charge))).getCause());
            }
        }
        assertEquals(before, authorityImages(f.pins));
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"consumer", "otherGenerator", "torn", "wrongOperation", "missingPin", "changedDigest"})
    void invalidChargeCannotBePublishedOrCompleted(String fault) throws Exception {
        var live = new Charging();
        if (fault.equals("consumer"))
            live.second = new Node(SECOND, WORLD, -18, 64, 1, Kind.CONSUMER, 0, 0, 0, 0, 2, 0);
        if (fault.equals("otherGenerator"))
            live.second = new Node(SECOND, WORLD, -18, 64, 1, Kind.GENERATOR, 0, 10, 0, 1, 0, 0);
        var f = reserveCharge(live, "credit");
        if (fault.equals("consumer") || fault.equals("otherGenerator")) {
            try (var index = f.recover()) {
                assertTrue(index.prepareCapacitorCharge(1, f.credit, live).isEmpty());
            }
        }
        var stage = SlimeworksEnergyRoster.chargeCapacitors(f.pin.read(), EPOCH)
                .install(f.pins.directory().resolve("next.swr"));
        var image = Files.readAllBytes(stage.file());
        if (fault.equals("torn")) Files.write(stage.file(), Arrays.copyOf(image, image.length - 1));
        if (fault.equals("changedDigest")) {
            image[image.length - 2] ^= 1;
            Files.write(stage.file(), image);
        }
        if (!fault.equals("missingPin")) Files.write(f.pins.directory().resolve("next.pin"),
                java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.file())));
        var before = authorityImages(f.pins);
        var operation = fault.equals("wrongOperation") ? UUID.randomUUID() : OP;
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                f.pins.finishInterruptedCharge(f.pin, f.root, List.of(f.credit), operation))).getCause());
        assertEquals(before, authorityImages(f.pins));
    }

    @ParameterizedTest
    @ValueSource(strings = {"v6", "missing", "unknown", "unreserved", "wrongPin"})
    void capacitorMarkerIsVersionedAndRequiresTheExactPredecessor(String fault) throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        var stage = SlimeworksEnergyRoster.chargeCapacitors(f.pin.read(), EPOCH)
                .install(f.pins.directory().resolve("next.swr"));
        var image = Files.readAllBytes(stage.file());
        assertEquals(7, image[3]);
        assertEquals(128, Byte.toUnsignedInt(image[image.length - 1]));
        assertThrows(IOException.class, () -> SlimeworksEnergyRoster.payFurnace(stage.read(), EPOCH,
                ElectricFurnace.Recipe.GLASS));
        if (fault.equals("wrongPin")) {
            assertThrows(IOException.class, () -> f.sealed.verifyChargePredecessor(stage.read(), EPOCH));
            return;
        }
        switch (fault) {
            case "v6" -> image[3] = 6;
            case "missing" -> image[image.length - 1] = 0;
            case "unknown" -> image[image.length - 1] = 127;
            case "unreserved" -> {
                Arrays.fill(image, image.length - 41, image.length - 33, (byte) -1);
                Arrays.fill(image, image.length - 33, image.length - 1, (byte) 0);
            }
        }
        var hash = java.security.MessageDigest.getInstance("SHA-256").digest(image);
        var invalid = new SlimeworksEnergyRoster(stage.file(), java.util.HexFormat.of().formatHex(hash));
        assertThrows(IOException.class, () -> invalid.readPredecessor(image));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void completeOnlyThePinnedCapacitorChargeAfterInterruption(boolean moved) throws Exception {
        var live = new Charging();
        var f = reserveCharge(live, "credit");
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(f.credit);
        var stage = SlimeworksEnergyRoster.chargeCapacitors(f.pin.read(), EPOCH)
                .install(f.pins.directory().resolve("next.swr"));
        Files.write(f.pins.directory().resolve("next.pin"), java.util.HexFormat.of().parseHex(stage.sha256()));
        if (moved) Files.move(stage.file(), f.pin.file(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, f::recover).getCause());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> worker(() ->
                f.pins.finishInterruptedReservation(f.sealed, f.root, receipts, OP, 9))).getCause());
        assertSingleWinner(() -> f.pins.finishInterruptedCharge(f.pin, f.root, receipts, OP));
        assertEquals(stage.sha256(), worker(f.pins::current).sha256());
        checkCharged(f, live);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void postedEnergyCanBackOneFrozenTransferWithoutAdvancingRotation(boolean capacitor) throws Exception {
        var live = new Live();
        live.generator = generator(0);
        live.slot = input(4, 7, 10);
        if (capacitor) live.consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CAPACITOR, 2, 8, 4, 3, 0, 0);
        var f = post(live, "fullCredit");
        var files = List.of(f.root.resolve(EPOCH + ".swe"), f.root.resolve(EPOCH + ".pending"),
                f.root.resolve(EPOCH + ".lock"));
        var originals = new ArrayList<byte[]>();
        for (var file : files) originals.add(Files.readAllBytes(file));
        try (var index = f.recover(); var stale = f.recover()) {
            assertTrue(index.preparePostedTransfer(1, 8, f.credit, live).isEmpty());
            var request = index.preparePostedTransfer(1, 9, f.credit, live).orElseThrow();
            var rival = stale.preparePostedTransfer(2, 10, f.credit, live).orElseThrow();
            assertTrue(index.preparePostedTransfer(2, 10, f.credit, live).isEmpty());
            assertThrows(IllegalStateException.class, () -> f.pins.reservePostedTransfer(request));
            assertSingleWinner(() -> f.pins.reservePostedTransfer(request));
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.reservePostedTransfer(rival))).getCause());
            index.chunkUnavailable(WORLD, -1, 0);
            assertTrue(index.observe(live.start()).isEmpty());
        }
        var restarted = new SlimeworksEnergyPins(f.pins.directory(), Thread.currentThread());
        var pin = worker(restarted::current);
        assertNotEquals(f.pin, pin);
        assertEquals(8 + 32 * 168, Files.size(pin.file()));
        try (var index = worker(() -> restarted.recoverReviewedFuel(pin, f.root, List.of(f.credit)))) {
            var row = index.reviewSavedFuel(1, f.credit, live).orElseThrow();
            var intent = row.reservation();
            assertEquals(9, intent.tick());
            assertEquals(0, row.completedTransfers());
            assertEquals(10, row.postedBalance());
            assertEquals(Map.of(GEN, 10L, LOAD, capacitor ? 2L : 0L), intent.before());
            assertEquals(Map.of(GEN, capacitor ? 6L : 5L, LOAD, capacitor ? 6L : 0L), intent.after());
            assertEquals(List.of(new SlimeworksEnergyNetwork.Flow(GEN, LOAD, capacitor ? 4 : 5)), intent.movements());
            assertEquals(capacitor ? List.of() : List.of(new SlimeworksEnergyNetwork.Admission(LOAD, 5)),
                    intent.consumers());
            assertEquals(capacitor ? 0 : 5, intent.consumedUnits());
            assertTrue(index.preparePostedTransfer(2, 10, f.credit, live).isEmpty());
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertEquals(pin, worker(restarted::current));
        for (int i = 0; i < files.size(); i++) assertArrayEquals(originals.get(i), Files.readAllBytes(files.get(i)));
        assertEquals(0, live.generator.stored());
        assertEquals(3, live.slot.count());
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void unchangedReceiverInventoryNoticeVetoesSavedComparisonAndPostedClaim(boolean capacitor) throws Exception {
        var live = new Live();
        live.slot = input(4, 7, 10);
        if (capacitor) live.consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CAPACITOR, 2, 8, 4, 3, 0, 0);
        var f = post(live, "credit");
        var files = authorityImages(f.pins);
        var receiver = Position.of(live.consumer);
        try (var index = f.recover()) {
            live.savedReads = 0;
            live.onSavedRead = () -> {
                if (live.savedReads == 2) index.inventoryChanged(receiver);
            };
            assertTrue(index.preparePostedTransfer(1, 9, f.credit, live).isEmpty());
            assertEquals(2, live.savedReads);
            live.onSavedRead = () -> {};
            assertTrue(index.preparePostedTransfer(2, 9, f.credit, live).isEmpty());
            assertEquals(2, live.savedReads);
        }
        try (var index = f.recover()) {
            var request = index.preparePostedTransfer(2, 9, f.credit, live).orElseThrow();
            index.inventoryChanged(receiver);
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.reservePostedTransfer(request))).getCause());
            assertTrue(index.preparePostedTransfer(3, 9, f.credit, live).isEmpty());
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertEquals(files, authorityImages(f.pins));
        assertEquals(f.pin, worker(f.pins::current));
        assertEquals(3, live.slot.count());
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"chunk", "boundary", "world", "block", "conflict", "inventory", "fuel-read"})
    void restoredTopologyCannotRearmARevokedPosting(String notice) throws Exception {
        var live = new Live();
        var f = post(live, "credit");
        var authority = authorityImages(f.pins);
        var components = directoryImages(f.root);
        try (var index = f.recover()) {
            switch (notice) {
                case "chunk" -> index.chunkUnavailable(WORLD, -1, 0);
                case "boundary" -> index.chunkUnavailable(WORLD, -2, 0);
                case "world" -> index.worldUnavailable(WORLD);
                case "block" -> index.blockChanged(Position.of(live.generator));
                case "conflict" -> assertTrue(index.observe(live.start()).isEmpty());
                case "inventory" -> index.inventoryChanged(Position.of(live.consumer));
                case "fuel-read" -> {
                    live.onSavedRead = () -> index.fuelChanged(Position.of(live.generator));
                    assertTrue(index.preparePostedTransfer(1, 9, f.credit, live).isEmpty());
                    live.onSavedRead = () -> {};
                }
                default -> fail(notice);
            }
            // The same owners and amounts can be visible again after a reload.
            assertNull(index.reviewSavedFuel(1, f.credit, live).orElseThrow().reservation());
            int reads = live.savedReads;
            assertTrue(index.preparePostedTransfer(2, 9, f.credit, live).isEmpty());
            assertEquals(reads, live.savedReads);
            assertFalse(index.watchingFuel());
            assertTrue(index.observe(live.start()).isEmpty());
        }
        assertEquals(authority, authorityImages(f.pins));
        assertEquals(components, directoryImages(f.root));
        try (var fresh = f.recover()) {
            var request = fresh.preparePostedTransfer(3, 9, f.credit, live).orElseThrow();
            var reserved = worker(() -> f.pins.reservePostedTransfer(request));
            assertNotNull(reserved.read().getFirst().allocation());
        }
        assertEquals(components, directoryImages(f.root));
        assertEquals(1, live.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"fuel", "block", "chunk", "world", "shutdown", "conflict", "torn", "insufficient"})
    void invalidatedOrUnfundableRequestLeavesPostingUntouched(String fault) throws Exception {
        var live = new Live();
        if (fault.equals("insufficient"))
            live.consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 6, 0);
        var f = post(live, "credit");
        try (var index = f.recover()) {
            var request = index.preparePostedTransfer(1, 9, f.credit, live).orElseThrow();
            assertTrue(index.watchingFuel());
            switch (fault) {
                case "fuel" -> index.fuelChanged(Position.of(live.generator));
                case "block" -> index.blockChanged(Position.of(live.consumer));
                case "chunk" -> index.chunkUnavailable(WORLD, -2, 0);
                case "world" -> index.worldUnavailable(WORLD);
                case "shutdown" -> index.close();
                case "conflict" -> assertTrue(index.observe(live.start()).isEmpty());
                case "torn" -> Files.write(f.root.resolve(EPOCH + ".pending"), new byte[]{1});
            }
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.reservePostedTransfer(request))).getCause());
            assertEquals(f.pin, worker(f.pins::current));
            assertNull(f.pin.read().getFirst().allocation());
            assertTrue(index.observe(live.start()).isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"tick", "digest", "interrupted"})
    void changedOrInterruptedAllocationCannotPassAsAnOrdinaryPosting(String fault) throws Exception {
        var live = new Live();
        var f = post(live, "credit");
        SlimeworksEnergyRoster reserved;
        try (var index = f.recover()) {
            var request = index.preparePostedTransfer(1, 9, f.credit, live).orElseThrow();
            reserved = worker(() -> f.pins.reservePostedTransfer(request));
        }
        var active = f.pins.directory().resolve("active.pin");
        if (fault.equals("interrupted")) {
            Files.move(active, f.pins.directory().resolve("next.pin"));
            Files.write(active, java.util.HexFormat.of().parseHex(f.pin.sha256()));
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> f.pins.finishInterruptedPost(f.pin, f.root, List.of(f.credit), OP))).getCause());
        } else {
            var bytes = Files.readAllBytes(reserved.file());
            if (fault.equals("tick")) java.nio.ByteBuffer.wrap(bytes).putLong(bytes.length - 40, 10);
            else bytes[bytes.length - 1] ^= 1;
            Files.write(reserved.file(), bytes);
            Files.write(active, java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        }
        var preserved = Files.readAllBytes(reserved.file());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> f.pins.recover(f.root))).getCause());
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> f.pins.recoverReviewedFuel(f.pins.current(), f.root, List.of(f.credit)))).getCause());
        assertArrayEquals(preserved, Files.readAllBytes(reserved.file()));
        assertEquals(1, live.calls);
    }

    @Test void reviewedRecoveryBindsIdenticalCreditBytesToTheCapturedPosting() throws Exception {
        var live = new Live();
        live.slot = input(4, 7, 10);
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        try (var ordinary = recoverFuel(live, "fullCredit"); var fresh = new SlimeworksEnergyIndex()) {
            var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
            assertTrue(ordinary.reviewSavedFuel(1, credit, live).isEmpty());
            assertTrue(fresh.reviewSavedFuel(1, credit, live).isEmpty());
            assertEquals(0, live.savedReads + live.probes);
        }
        var credit = SlimeworksEnergyFuel.Credit.forDebit(live.saved);
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(credit);
        var sealed = worker(() -> pins.sealFuel(pins.current(), root, receipts));
        var pending = root.resolve(EPOCH + ".pending");
        var original = Files.readAllBytes(pending);
        try (var first = worker(() -> pins.recoverReviewedFuel(sealed, root, receipts))) {
            var posted = worker(() -> pins.postCredit(sealed, root, receipts, OP));
            assertArrayEquals(original, Files.readAllBytes(pending));
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> worker(() -> pins.recoverReviewedFuel(sealed, root, receipts))).getCause());
            var old = first.reviewSavedFuel(1, credit, live).orElseThrow();
            assertEquals(sealed.sha256(), old.rosterSha256());
            assertEquals(0, old.postedBalance());
            assertEquals(Map.of(GEN, 20L, LOAD, 0L), old.projectedBalances());
            try (var second = worker(() -> pins.recoverReviewedFuel(posted, root, receipts))) {
                var row = second.reviewSavedFuel(2, credit, live).orElseThrow();
                assertEquals(posted.sha256(), row.rosterSha256());
                assertEquals(20, row.postedBalance());
                assertEquals(old.projectedBalances(), row.projectedBalances());
                assertEquals(old, first.reviewSavedFuel(2, credit, live).orElseThrow());
                var before = live.saved.plan().before();
                var spare = new Node(new UUID(6, 100), WORLD, 400, 64, 0, Kind.GENERATOR, 0, 20, 0, 5, 0, 0);
                var extra = new State(new UUID(7, 100), 0, -1, 17, before.phase(),
                        Map.of(spare.installation(), spare), null);
                assertTrue(second.observe(extra).isEmpty(), "All 32 owners must remain fenced");
                assertTrue(second.observe(before).isEmpty());
                assertFalse(second.watchingFuel());
            }
            assertEquals(posted, worker(pins::current));
            assertArrayEquals(original, Files.readAllBytes(pending));
            assertEquals(10, live.generator.stored());
            assertEquals(3, live.slot.count());
            assertEquals(1, live.calls);
        }
    }

    @Test void reviewedDebitSharesTheComparisonBudgetAndCanBeRevokedOnTheLastRead() throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "debit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(live.saved);
        var sealed = worker(() -> pins.sealFuel(pins.current(), root, receipts));
        try (var index = worker(() -> pins.recoverReviewedFuel(sealed, root, receipts))) {
            var debit = live.saved;
            assertTrue(index.reviewSavedFuel(1, debit.plan(), live).isEmpty());
            assertTrue(index.reviewSavedFuel(1, SlimeworksEnergyFuel.Credit.forDebit(debit), live).isEmpty());
            assertEquals(0, live.savedReads + live.probes);
            live.onSavedRead = () -> {
                if (live.savedReads == 2) index.chunkUnavailable(WORLD, -2, 0);
            };
            assertTrue(index.reviewSavedFuel(1, debit, live).isEmpty());
            assertEquals(2, live.savedReads);
            assertTrue(index.matchesSavedFuel(1, debit, live));
            assertTrue(index.reviewSavedFuel(1, debit, live).isEmpty());
            assertEquals(4, live.savedReads);
            var row = index.reviewSavedFuel(2, debit, live).orElseThrow();
            assertEquals(0, row.isolatedUnits());
            assertEquals(0, row.postedBalance());
            assertEquals(Map.of(GEN, 10L, LOAD, 0L), row.projectedBalances());
            assertFalse(index.watchingFuel());
            assertTrue(index.observe(debit.plan().before()).isEmpty());
        }
    }

    @Test void reviewedRecoveryRejectsUnsealedMismatchedOrDamagedEvidenceBeforeWorldAccess() throws Exception {
        var live = new Live();
        try (var ignored = recoverFuel(live, "credit")) { }
        var root = dir.resolve("components");
        var pins = new SlimeworksEnergyPins(dir.resolve("owners"), Thread.currentThread());
        var receipts = List.<SlimeworksEnergyFuel.Evidence>of(SlimeworksEnergyFuel.Credit.forDebit(live.saved));
        var first = worker(pins::current);
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.recoverReviewedFuel(first, root, receipts))).getCause());
        var sealed = worker(() -> pins.sealFuel(first, root, receipts));
        assertThrows(IllegalStateException.class, () -> pins.recoverReviewedFuel(sealed, root, receipts));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.recoverReviewedFuel(sealed, root, List.of(live.saved)))).getCause());
        var pending = root.resolve(EPOCH + ".pending");
        Files.write(pending, new byte[]{1});
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                () -> worker(() -> pins.recoverReviewedFuel(sealed, root, receipts))).getCause());
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(pending));
        assertEquals(0, live.savedReads + live.probes);
    }

    @Test void dormantRecoveryDoesNotMaskAnIndependentTransferWatch() throws Exception {
        var live = new Live();
        try (var index = recoverFuel(live, "debit")) {
            assertFalse(index.watchingInventories());
            var spare = new Node(new UUID(6, 100), WORLD, 400, 64, 0, Kind.GENERATOR, 0, 20, 0, 5, 0, 0);
            var extra = new State(new UUID(7, 100), 0, -1, 17, live.saved.plan().before().phase(),
                    Map.of(spare.installation(), spare), null);
            var watch = index.observe(extra).orElseThrow();
            assertTrue(index.watchingInventories());
            index.inventoryChanged(Position.of(spare));
            assertTrue(watch.revoked());
            index.discard(watch);
            assertFalse(index.watchingInventories());
            live.onSavedRead = () -> assertTrue(index.watchingInventories());
            assertTrue(index.matchesSavedFuel(1, live.saved, live));
            assertFalse(index.watchingInventories());
        }
    }

    @Test void fullQuarantineCanCheckFuelWithoutBorrowingOrEvictingASlot() throws Exception {
        var live = new Live();
        try (var index = recoverFuel(live, "full")) {
            var before = live.saved.plan().before();
            var spare = new Node(new UUID(6, 100), WORLD, 400, 64, 0, Kind.GENERATOR, 0, 20, 0, 5, 0, 0);
            var extra = new State(new UUID(7, 100), 0, -1, 17, before.phase(),
                    Map.of(spare.installation(), spare), null);
            assertTrue(index.observe(extra).isEmpty());
            assertTrue(index.matchesSavedFuel(1, live.saved, live));
            assertTrue(index.observe(extra).isEmpty());
            assertTrue(index.observe(before).isEmpty());
            assertFalse(index.watchingFuel());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "torn", "corrupt"})
    void damagedRecoveryRetainsHoldWithoutConsultingTheOwner(String fault) throws Exception {
        var live = new Live();
        try (var index = recoverFuel(live, fault)) {
            assertFalse(index.matchesSavedFuel(1, live.saved, live));
            assertEquals(0, live.savedReads + live.probes);
            assertTrue(index.observe(live.saved.plan().before()).isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"unload", "last-read", "conflict", "shutdown", "nested"})
    void recoveredComparisonRemainsRevocableWithoutDetachingTheHold(String mode) throws Exception {
        var live = new Live();
        try (var index = recoverFuel(live, "debit")) {
            var before = live.saved.plan().before();
            live.onSavedRead = () -> {
                assertTrue(index.watchingFuel());
                if (live.savedReads != 2) return;
                switch (mode) {
                    case "unload" -> index.chunkUnavailable(WORLD, -2, 0);
                    case "last-read" -> index.fuelChanged(Position.of(live.generator));
                    case "conflict" -> assertTrue(index.observe(before).isEmpty());
                    case "shutdown" -> index.close();
                    case "nested" -> assertFalse(index.matchesSavedFuel(1, live.saved, live));
                }
            };
            assertEquals(mode.equals("nested"), index.matchesSavedFuel(1, live.saved, live));
            assertEquals(2, live.savedReads);
            assertFalse(index.watchingFuel());
            assertTrue(index.observe(before).isEmpty());
            live.onSavedRead = () -> {};
            assertEquals(!mode.equals("shutdown"), index.matchesSavedFuel(2, live.saved, live));
            assertTrue(index.observe(before).isEmpty());
        }
    }

    @Test void restartWatchRejectsChangesEvenOnFinalReadAndAlwaysDetaches() {
        for (var mode : new String[]{"missing", "foreign", "refill", "unload", "boundary", "changed",
                "last-read", "unavailable", "close"}) {
            var live = new Live();
            var plan = new Plan(live.start(), OP, 8, live.slot);
            var debit = new Debit(plan, 8, 0, "");
            live.slot = null;
            live.saved = debit;
            var index = new SlimeworksEnergyIndex();
            switch (mode) {
                case "missing" -> live.saved = null;
                case "foreign" -> live.saved = new Debit(new Plan(plan.before(), UUID.randomUUID(), 8,
                        plan.input()), 8, 0, "");
                case "refill" -> live.slot = input(1, 9, 10);
                case "unload" -> live.during = () -> index.chunkUnavailable(WORLD, -2, 0);
                case "boundary" -> live.loaded = false;
                case "changed" -> live.during = () -> live.saved = null;
                case "last-read" -> live.onSavedRead = () -> {
                    if (live.savedReads == 2) index.fuelChanged(Position.of(live.generator));
                };
                case "unavailable" -> live.onSavedRead = () -> { throw new IllegalStateException("busy"); };
                case "close" -> live.during = index::close;
            }
            assertFalse(index.matchesSavedFuel(1, debit, live), mode);
            if (mode.equals("last-read")) assertEquals(2, live.savedReads);
            assertFalse(index.watchingFuel());
            assertEquals(0, live.calls);
            index.close();
        }
    }

    @Test void restartSharesOwnerBudgetAndYieldsToAnActiveReservation() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var active = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        live.saved = new Debit(active.plan(), 8, 0, "");
        assertFalse(index.matchesSavedFuel(8, live.saved, live));
        assertTrue(index.watchingFuel());
        assertEquals(0, live.savedReads);
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var hold = store.reserveFuel(active);
            assertTrue(index.debitFuel(8, hold, live));
            assertEquals(live.saved, store.recordFuelDebit(hold));
        }
        index.close();
        try (var restarted = new SlimeworksEnergyIndex()) {
            var foreign = new FutureTask<>(() -> restarted.matchesSavedFuel(1, live.saved, live));
            Thread.startVirtualThread(foreign);
            assertInstanceOf(IllegalStateException.class,
                    assertThrows(ExecutionException.class, () -> foreign.get(5, TimeUnit.SECONDS)).getCause());
            for (int i = 0; i < SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK; i++)
                assertTrue(restarted.matchesSavedFuel(1, live.saved, live));
            int reads = live.savedReads;
            assertFalse(restarted.matchesSavedFuel(1, live.saved, live));
            assertFalse(restarted.matchesSavedFuel(0, live.saved, live));
            assertEquals(reads, live.savedReads);
            assertTrue(restarted.matchesSavedFuel(2, live.saved, live));
        }
    }

    @Test void tileMarkerBindsOperationSlotRemainderAndGeneratorGeneration() throws IOException {
        var live = new Live();
        var before = live.start();
        var fuel = input(4, 7, 10);
        var plan = new Plan(before, OP, 8, fuel);
        byte[] marker = markerFor(plan);
        assertEquals(32, marker.length);
        assertArrayEquals(marker, markerFor(new Plan(live.start(), OP, 8, fuel)));
        var otherSlot = new Input(EPOCH, GEN, 1, 7, 4, DIGEST, fuel.rule(), 10);
        live.revision++;
        for (Plan changed : new Plan[]{
                new Plan(before, UUID.randomUUID(), 8, fuel),
                new Plan(before, OP, 9, fuel),
                new Plan(before, OP, 8, otherSlot),
                new Plan(before, OP, 8, input(1, 7, 10)),
                new Plan(before, OP, 8, input(4, 8, 10)),
                new Plan(before, OP, 8, input(4, 7, 9)),
                new Plan(live.start(), OP, 8, fuel)}) {
            assertFalse(Arrays.equals(marker, markerFor(changed)));
        }
        live.revision--;
        live.generator = new Node(GEN, WORLD, -14, 64, 0, Kind.GENERATOR, 10, 20, 0, 5, 0, 0);
        assertFalse(Arrays.equals(marker, markerFor(new Plan(live.start(), OP, 8, fuel))));
    }

    private static byte[] markerFor(Plan plan) throws IOException {
        return SlimeworksEnergyFuel.slotMarker(new Debit(plan, plan.input().revision() + 1,
                plan.remainingItems(), plan.remainingItems() == 0 ? "" : plan.input().unitSha256()));
    }

    @Test void savedDebitCreatesOneIsolatedCreditAndNeverOpensTheComponent() throws Exception {
        for (int count : new int[]{1, 64}) {
            var root = Files.createDirectory(dir.resolve("credit-" + count));
            var live = new Live();
            live.slot = input(count, 7, 10);
            var before = live.start();
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            var checkpoint = root.resolve(EPOCH + ".swe");
            byte[] initial;
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                initial = Files.readAllBytes(checkpoint);
                var hold = store.reserveFuel(prepared);
                assertTrue(index.debitFuel(8, hold, live));
                assertFalse(index.confirmFuelSave(9, hold, live));
                assertEquals(0, live.savedReads);
                live.saved = store.recordFuelDebit(hold);
                assertThrows(IOException.class, () -> store.recordFuelCredit(hold));
                assertFalse(new SlimeworksEnergyIndex().confirmFuelSave(9, hold, live));
                int probes = live.probes;
                assertTrue(index.confirmFuelSave(9, hold, live));
                assertTrue(live.probes > probes && live.probes - probes <= SlimeworksEnergyTopology.MAX_PROBES);
                assertFalse(index.confirmFuelSave(9, hold, live));
                assertEquals(2, live.savedReads);
                var credit = store.recordFuelCredit(hold);
                assertEquals(new SlimeworksEnergyFuel.Credit(live.saved, 10, 10, 20), credit);
                assertThrows(IOException.class, () -> store.recordFuelCredit(hold));
                assertThrows(IllegalStateException.class, store::snapshot);
                assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelCredit(root, EPOCH, 0));
            }
            assertEquals(live.saved, SlimeworksEnergyStore.inspectFuelCredit(root, EPOCH, 0).debit());
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelCredit(root, EPOCH, 1));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
            assertArrayEquals(initial, Files.readAllBytes(checkpoint));
            assertEquals(10, live.generator.stored());
            assertEquals(1, live.calls);
            assertTrue(index.watchingFuel());
        }
    }

    @Test void missingReplacedOrRevokedSaveDoesNotSurviveARetry() throws Exception {
        for (var mode : new String[]{"missing", "wrong-operation", "refilled", "changed", "unloaded",
                "exception", "veto-during-read", "veto-during-probe", "veto-before-write", "shutdown"}) {
            var root = Files.createDirectory(dir.resolve(mode));
            var live = new Live();
            var before = live.start();
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                assertTrue(index.debitFuel(8, hold, live));
                var debit = store.recordFuelDebit(hold);
                live.saved = debit;
                switch (mode) {
                    case "missing" -> live.saved = null;
                    case "wrong-operation" -> live.saved = new Debit(
                            new Plan(before, UUID.randomUUID(), 8, prepared.plan().input()), 8, 0, "");
                    case "refilled" -> live.slot = input(1, 9, 10);
                    case "changed" -> live.during = () -> live.saved = null;
                    case "unloaded" -> live.loaded = false;
                    case "exception" -> live.onSavedRead = () -> { throw new IllegalStateException("busy"); };
                    case "veto-during-read" -> live.onSavedRead = () -> index.fuelChanged(Position.of(live.generator));
                    case "veto-during-probe" -> live.during = () -> index.chunkUnavailable(WORLD, -1, 0);
                    case "veto-before-write", "shutdown" -> {
                        assertTrue(index.confirmFuelSave(9, hold, live));
                        if (mode.equals("shutdown")) index.close();
                        else index.fuelChanged(Position.of(live.generator));
                    }
                }
                assertFalse(index.confirmFuelSave(9, hold, live), mode);
                if (mode.startsWith("veto-during")) assertEquals(1, live.savedReads);
                live.slot = null;
                live.saved = debit;
                live.loaded = true;
                live.during = live.onSavedRead = () -> {};
                assertFalse(index.confirmFuelSave(10, hold, live), mode);
                assertThrows(IOException.class, () -> store.recordFuelCredit(hold), mode);
            }
            assertEquals(live.saved, SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelCredit(root, EPOCH, 0));
        }
    }

    @Test void creditRequiresOwnerBudgetAndOnlyOneCompetingWorkerCanAppend() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, before);
             var other = SlimeworksEnergyStore.create(Files.createDirectory(dir.resolve("other")), before)) {
            var hold = store.reserveFuel(prepared);
            assertTrue(index.debitFuel(8, hold, live));
            live.saved = store.recordFuelDebit(hold);
            var foreign = new FutureTask<>(() -> index.confirmFuelSave(9, hold, live));
            Thread.startVirtualThread(foreign);
            assertInstanceOf(IllegalStateException.class,
                    assertThrows(ExecutionException.class, () -> foreign.get(5, TimeUnit.SECONDS)).getCause());
            for (int i = 0; i < SlimeworksEnergyIndex.MAX_ATTEMPTS_PER_TICK; i++)
                assertTrue(index.prepareFuel(before, OP, 9, null, live).isEmpty());
            assertFalse(index.confirmFuelSave(9, hold, live));
            assertEquals(0, live.savedReads);
            assertTrue(index.confirmFuelSave(10, hold, live));
            assertThrows(IOException.class, () -> other.recordFuelCredit(hold));

            var start = new CountDownLatch(1);
            Callable<Boolean> attempt = () -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try {
                    store.recordFuelCredit(hold);
                    return true;
                } catch (IOException lost) {
                    return false;
                }
            };
            var first = new FutureTask<>(attempt);
            var second = new FutureTask<>(attempt);
            Thread.startVirtualThread(first);
            Thread.startVirtualThread(second);
            start.countDown();
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        }
        assertEquals(live.saved, SlimeworksEnergyStore.inspectFuelCredit(dir, EPOCH, 0).debit());
    }

    @Test void creditWorkerChecksBothFilesAndBurnsTheClaimOnMismatch() throws Exception {
        for (var extension : new String[]{".swe", ".pending"}) {
            var root = Files.createDirectory(dir.resolve(extension));
            var live = new Live();
            var before = live.start();
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                assertTrue(index.debitFuel(8, hold, live));
                live.saved = store.recordFuelDebit(hold);
                assertTrue(index.confirmFuelSave(9, hold, live));
                var path = root.resolve(EPOCH + extension);
                byte[] original = Files.readAllBytes(path);
                var changed = original.clone();
                changed[changed.length - 1] ^= 1;
                Files.write(path, changed);
                assertThrows(IOException.class, () -> store.recordFuelCredit(hold));
                assertArrayEquals(changed, Files.readAllBytes(path));
                Files.write(path, original);
                assertThrows(IOException.class, () -> store.recordFuelCredit(hold));
            }
            assertEquals(live.saved, SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 0));
        }
    }

    @Test void incompleteDamagedOrTransplantedCreditNeverPassesInspection() throws Exception {
        var live = new Live();
        var before = live.start();
        var checkpoint = SlimeworksEnergyCheckpoint.initial(before);
        var plan = live.prepare(before).plan();
        var debit = new Debit(plan, 8, 0, "");
        var credit = SlimeworksEnergyFuel.Credit.forDebit(debit);
        assertThrows(IllegalArgumentException.class, () -> new SlimeworksEnergyFuel.Credit(debit, 9, 11, 20));
        byte[] intent = SlimeworksEnergyFuel.encode(plan, checkpoint);
        byte[] prefix = join(intent, SlimeworksEnergyFuel.debitTrailer(debit, intent));
        byte[] trailer = SlimeworksEnergyFuel.creditTrailer(credit, prefix);
        byte[] bytes = join(prefix, trailer);
        assertEquals(credit, SlimeworksEnergyFuel.inspectCredit(bytes, before, checkpoint));
        for (int i = prefix.length; i < bytes.length; i++) {
            byte[] partial = Arrays.copyOf(bytes, i);
            assertThrows(IOException.class, () -> SlimeworksEnergyFuel.inspectCredit(partial, before, checkpoint));
            var damaged = bytes.clone();
            damaged[i] ^= 1;
            assertThrows(IOException.class, () -> SlimeworksEnergyFuel.inspectCredit(damaged, before, checkpoint));
        }
        var other = new Plan(before, UUID.randomUUID(), 8, plan.input());
        var otherIntent = SlimeworksEnergyFuel.encode(other, checkpoint);
        var otherPrefix = join(otherIntent, SlimeworksEnergyFuel.debitTrailer(new Debit(other, 8, 0, ""), otherIntent));
        for (var invalid : new byte[][]{join(otherPrefix, trailer), join(bytes, trailer),
                new byte[SlimeworksEnergyFuel.MAX_WITH_CREDIT + 1]})
            assertThrows(IOException.class, () -> SlimeworksEnergyFuel.inspectCredit(invalid, before, checkpoint));
    }

    private static byte[] join(byte[] first, byte[] second) {
        byte[] both = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, both, first.length, second.length);
        return both;
    }

    @Test void forcedOwnerDebitIsSingleUseAndNeverPaysTheGenerator() throws Exception {
        for (int count : new int[]{1, 64}) {
            var root = Files.createDirectory(dir.resolve("stack-" + count));
            var live = new Live();
            live.slot = input(count, 7, 10);
            var before = live.start();
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            var expected = new Debit(prepared.plan(), 8, count - 1, count == 1 ? "" : DIGEST);
            var checkpoint = root.resolve(EPOCH + ".swe");
            byte[] initial;
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                initial = Files.readAllBytes(checkpoint);
                var hold = store.reserveFuel(prepared);
                assertThrows(IOException.class, () -> store.recordFuelDebit(hold));
                assertFalse(new SlimeworksEnergyIndex().debitFuel(8, hold, live));
                live.afterDebit = () -> {
                    assertFalse(index.debitFuel(8, hold, live), "No reentrant debit");
                    index.chunkUnavailable(WORLD, -1, 0);
                };
                assertTrue(index.debitFuel(8, hold, live));
                assertEquals(1, live.calls);
                assertEquals(count == 1 ? null : input(count - 1, 8, 10), live.slot);
                assertFalse(index.cancelFuel(prepared));
                assertFalse(index.recheckFuel(8, hold, live));
                assertFalse(index.debitFuel(8, hold, live));
                var worker = new FutureTask<>(() -> store.recordFuelDebit(hold));
                Thread.startVirtualThread(worker);
                assertEquals(expected, worker.get(5, TimeUnit.SECONDS));
                assertThrows(IOException.class, () -> store.recordFuelDebit(hold));
                assertThrows(IllegalStateException.class, store::snapshot);
                assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 0));
            }
            assertEquals(expected, SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 1));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
            assertArrayEquals(initial, Files.readAllBytes(checkpoint));
            assertEquals(10, live.generator.stored());
        }
    }

    @Test void finalDebitClaimIsOwnerScopedRevocableAndCannotEscapeTheCallback() throws Exception {
        for (String mode : new String[]{"withdraw", "unclaimed", "throw", "wrong-thread"}) {
            var root = Files.createDirectory(dir.resolve(mode));
            var live = new Live();
            var before = live.start();
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                live.beforeDebit = () -> {
                    switch (mode) {
                        case "withdraw" -> index.worldUnavailable(WORLD);
                        case "unclaimed" -> live.skipClaim = true;
                        case "throw" -> throw new IllegalStateException("lost owner");
                        case "wrong-thread" -> {
                            var claim = new FutureTask<>(live.lastPermit::claim);
                            Thread.startVirtualThread(claim);
                            try {
                                assertFalse(claim.get(5, TimeUnit.SECONDS));
                            } catch (Exception error) {
                                throw new AssertionError(error);
                            }
                        }
                    }
                };
                if (mode.equals("throw")) assertThrows(IllegalStateException.class, () -> index.debitFuel(8, hold, live));
                else assertEquals(mode.equals("wrong-thread"), index.debitFuel(8, hold, live));
                assertFalse(live.lastPermit.claim());
                assertFalse(index.debitFuel(8, hold, live));
                assertEquals(1, live.calls);
                if (mode.equals("wrong-thread")) {
                    assertNull(live.slot);
                    assertEquals(0, store.recordFuelDebit(hold).remaining());
                } else {
                    assertEquals(input(1, 7, 10), live.slot);
                    assertThrows(IOException.class, () -> store.recordFuelDebit(hold));
                }
            }
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
        }
    }

    @Test void staleRevokedAndUncertainDebitsCannotBeRetriedOrRecorded() throws Exception {
        for (String mode : new String[]{"probe", "slot", "read-only", "cas", "throw", "foreign"}) {
            var root = Files.createDirectory(dir.resolve(mode));
            var live = new Live();
            var before = live.start();
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                switch (mode) {
                    case "probe" -> live.during = () -> index.worldUnavailable(WORLD);
                    case "slot" -> live.slot = input(1, 8, 10);
                    case "read-only" -> assertTrue(index.recheckFuel(8, hold, live));
                    case "cas" -> live.beforeDebit = () -> live.slot = input(1, 8, 10);
                    case "throw" -> live.afterDebit = () -> { throw new IllegalStateException("Lost reply"); };
                    case "foreign" -> live.foreignOperation = true;
                    default -> fail(mode);
                }
                if (mode.equals("throw")) assertThrows(IllegalStateException.class, () -> index.debitFuel(8, hold, live));
                else assertFalse(index.debitFuel(8, hold, live), mode);
                assertFalse(index.debitFuel(8, hold, live));
                assertEquals(switch (mode) {
                    case "cas", "throw", "foreign" -> 1;
                    default -> 0;
                }, live.calls, mode);
                if (mode.equals("cas")) assertEquals(input(1, 8, 10), live.slot);
                if (mode.equals("throw")) assertNull(live.slot, "Never refund an uncertain debit");
                assertThrows(IOException.class, () -> store.recordFuelDebit(hold));
            }
            assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
        }
    }

    @Test void rejectsIncorrectRemainderMetadataAndSlotRevision() {
        var live = new Live();
        var before = live.start();
        var plan = new Plan(before, OP, 8, input(3, 7, 10));
        assertThrows(IllegalArgumentException.class, () -> new Debit(plan, 7, 2, DIGEST));
        assertThrows(IllegalArgumentException.class, () -> new Debit(plan, 9, 2, DIGEST));
        assertThrows(IllegalArgumentException.class, () -> new Debit(plan, 8, 1, DIGEST));
        assertThrows(IllegalArgumentException.class, () -> new Debit(plan, 8, 2, "ac".repeat(32)));
        var last = new Plan(before, OP, 8, live.slot);
        assertThrows(IllegalArgumentException.class, () -> new Debit(last, 8, 0, DIGEST));
        assertThrows(IllegalArgumentException.class, () -> new Debit(last, 8, 0, null));
    }

    @Test void onlyTheSubmittingStoreCanAppendOneReceiptAcrossCompetingWorkers() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        var otherRoot = Files.createDirectory(dir.resolve("other"));
        try (var store = SlimeworksEnergyStore.create(dir, before);
             var other = SlimeworksEnergyStore.create(otherRoot, before)) {
            var hold = store.reserveFuel(prepared);
            other.reserveFuel(live.prepare(before));
            var offThread = new FutureTask<>(() -> index.debitFuel(8, hold, live));
            Thread.startVirtualThread(offThread);
            var rejected = assertThrows(ExecutionException.class,
                    () -> offThread.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalStateException.class, rejected.getCause());
            assertEquals(0, live.calls);
            assertTrue(index.debitFuel(8, hold, live));
            assertThrows(IOException.class, () -> other.recordFuelDebit(hold));

            var start = new CountDownLatch(1);
            Callable<Boolean> attempt = () -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try {
                    store.recordFuelDebit(hold);
                    return true;
                } catch (IOException lost) {
                    return false;
                }
            };
            var first = new FutureTask<>(attempt);
            var second = new FutureTask<>(attempt);
            Thread.startVirtualThread(first);
            Thread.startVirtualThread(second);
            start.countDown();
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        }
        assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuelDebit(dir, EPOCH, 0).plan());
        assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(otherRoot, EPOCH, 0));
    }

    @Test void changedDiskEvidenceBlocksReceiptEvenIfLaterRestored() throws Exception {
        for (String file : new String[]{".pending", ".swe"}) {
            var root = Files.createDirectory(dir.resolve(file));
            var live = new Live();
            var before = live.start();
            var index = new SlimeworksEnergyIndex();
            var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                assertTrue(index.debitFuel(8, hold, live));
                var path = root.resolve(EPOCH + file);
                var initial = Files.readAllBytes(path);
                var changed = initial.clone();
                changed[0] ^= 1;
                Files.write(path, changed);
                assertThrows(IOException.class, () -> store.recordFuelDebit(hold));
                assertArrayEquals(changed, Files.readAllBytes(path));
                Files.write(path, initial);
                assertThrows(IOException.class, () -> store.recordFuelDebit(hold));
                assertNull(live.slot);
            }
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelDebit(root, EPOCH, 0));
        }
    }

    @Test void partialCorruptOrTransplantedReceiptNeverProvesConsumption() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        var path = dir.resolve(EPOCH + ".pending");
        int split;
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var hold = store.reserveFuel(prepared);
            split = Files.readAllBytes(path).length;
            assertTrue(index.debitFuel(8, hold, live));
            store.recordFuelDebit(hold);
        }
        byte[] bytes = Files.readAllBytes(path);
        byte[] checkpoint = Files.readAllBytes(dir.resolve(EPOCH + ".swe"));
        for (int i = split; i < bytes.length; i++) {
            byte[] partial = Arrays.copyOf(bytes, i);
            assertThrows(IOException.class, () -> SlimeworksEnergyFuel.inspectDebit(partial, before, checkpoint));
            byte[] damaged = bytes.clone();
            damaged[i] ^= 1;
            assertThrows(IOException.class, () -> SlimeworksEnergyFuel.inspectDebit(damaged, before, checkpoint));
        }
        var other = SlimeworksEnergyFuel.encode(new Plan(before, UUID.randomUUID(), 8, prepared.plan().input()), checkpoint);
        assertEquals(split, other.length);
        System.arraycopy(other, 0, bytes, 0, split);
        for (var invalid : new byte[][]{bytes, Arrays.copyOf(bytes, split + 1),
                new byte[SlimeworksEnergyFuel.MAX_WITH_DEBIT + 1]}) {
            Files.write(path, invalid);
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuelDebit(dir, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
            assertArrayEquals(invalid, Files.readAllBytes(path));
        }
    }

    @Test void fuelWatchCoversDiscoveryAndBoundaryUntilPreWriteCancellation() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        live.probes = 0;
        live.during = () -> index.fuelChanged(Position.of(live.generator));
        assertTrue(index.prepareFuel(before, OP, 8, live.slot, live).isEmpty());
        assertEquals(1, live.probes);
        assertFalse(index.watchingFuel());

        live.during = () -> {};
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        index.fuelChanged(Position.of(live.consumer));
        index.inventoryChanged(Position.of(live.consumer));
        assertFalse(prepared.cancelledBeforeWrite());
        index.chunkUnavailable(WORLD, -2, 0); // empty face at x = -17
        assertTrue(prepared.cancelledBeforeWrite());
        assertTrue(index.cancelFuel(prepared));
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertTrue(Files.notExists(dir.resolve(EPOCH + ".pending")));
            assertEquals(before, store.snapshot());
        }
        var next = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        assertFalse(index.cancelFuel(prepared));
        assertTrue(index.watchingFuel());
        index.close();
        assertTrue(next.cancelledBeforeWrite());
        assertFalse(index.watchingFuel());
    }

    @Test void transfersAndFuelShareComponentOwnershipAndTickBudget() throws IOException {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var transfer = SlimeworksEnergyCheckpoint.canonical(before, 8);
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        assertTrue(index.schedule(8, transfer).isEmpty());
        assertTrue(prepared.cancelledBeforeWrite());
        assertTrue(index.cancelFuel(prepared));

        var payment = index.schedule(8, transfer).orElseThrow();
        live.probes = 0;
        assertTrue(index.prepareFuel(before, OP, 8, live.slot, live).isEmpty());
        assertTrue(index.cancel(payment));
        assertTrue(index.prepareFuel(before, OP, 8, live.slot, live).isEmpty());
        assertEquals(0, live.probes);
        assertTrue(index.cancelFuel(index.prepareFuel(before, OP, 9, live.slot, live).orElseThrow()));
    }

    @Test void onlySchedulingIndexCanRecheckAndNoRecheckCanReleasePendingFuel() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var worker = new FutureTask<>(() -> store.reserveFuel(prepared));
            Thread.startVirtualThread(worker);
            var hold = worker.get(5, TimeUnit.SECONDS);
            assertFalse(hold.revalidate(live));
            assertFalse(new SlimeworksEnergyIndex().recheckFuel(8, hold, live));
            assertTrue(index.recheckFuel(8, hold, live));
            assertFalse(index.recheckFuel(8, hold, live));
            assertFalse(index.cancelFuel(prepared));
            assertTrue(index.watchingFuel());
            assertTrue(index.observe(before).isEmpty());
        }
        index.close();
        assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
    }

    @Test void withdrawalEvenWithAnIdenticalReplacementVetoesWorkerResult() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var hold = store.reserveFuel(prepared);
            live.probes = 0;
            live.during = () -> index.fuelChanged(Position.of(live.generator));
            assertFalse(index.recheckFuel(8, hold, live));
            assertEquals(1, live.probes);
            live.during = () -> {};
            assertFalse(index.recheckFuel(8, hold, live));
            assertFalse(index.cancelFuel(prepared));
            assertTrue(index.watchingFuel());
        }
        assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
    }

    @Test void failedWorkerClaimedWriteRemainsFenced() throws Exception {
        var live = new Live();
        var before = live.start();
        var index = new SlimeworksEnergyIndex();
        var prepared = index.prepareFuel(before, OP, 8, live.slot, live).orElseThrow();
        var stage = dir.resolve(EPOCH + ".pending");
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            Files.writeString(stage, "interrupted");
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            index.worldUnavailable(WORLD);
            assertFalse(index.cancelFuel(prepared));
            assertFalse(prepared.cancelledBeforeWrite());
            assertTrue(index.observe(before).isEmpty());
            assertEquals("interrupted", Files.readString(stage));
        }
    }

    @Test void oneItemFitsExactlyWithoutChangingTheSourceOrAllocatingEnergy() throws Exception {
        var live = new Live();
        var before = live.start();
        var prepared = live.prepare(before);
        var plan = prepared.plan();
        assertEquals(10, plan.storedBefore());
        assertEquals(20, plan.proposedAfter());
        assertEquals(0, plan.remainingItems());
        var file = dir.resolve(EPOCH + ".swe");
        byte[] initial;
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            initial = Files.readAllBytes(file);
            var worker = new FutureTask<>(() -> store.reserveFuel(prepared));
            Thread.startVirtualThread(worker);
            var hold = worker.get(5, TimeUnit.SECONDS);
            assertArrayEquals(initial, Files.readAllBytes(file));
            assertTrue(Files.size(dir.resolve(EPOCH + ".pending")) <= SlimeworksEnergyFuel.MAX_BYTES);
            assertThrows(IllegalStateException.class, store::snapshot);
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertThrows(IllegalStateException.class, () -> store.reserveFuel(live.prepare(before)));
            var transfer = SlimeworksEnergyCheckpoint.canonical(before, 8);
            assertThrows(IllegalStateException.class, () -> store.reserve(transfer));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
            assertTrue(hold.revalidate(live));
            assertFalse(hold.revalidate(live));
            assertEquals(1, live.slot.count());
            assertEquals(10, live.generator.stored());
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        assertEquals(plan, SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 1));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        assertArrayEquals(initial, Files.readAllBytes(file));
    }

    @Test void refusesOverfillWrongRoleAndUncertainBoundaryBeforeWriting() {
        var live = new Live();
        var before = live.start();
        assertThrows(IllegalArgumentException.class, () -> input(0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> input(65, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> input(1, Long.MAX_VALUE, 1));
        assertThrows(IllegalArgumentException.class, () -> input(1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> input(1, 1, Long.MAX_VALUE));
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, input(1, 7, 11), live).isEmpty());
        var wrong = new Input(EPOCH, LOAD, 0, 7, 1, DIGEST, "slimeworks:test_fuel", 10);
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, wrong, live).isEmpty());
        live.generator = generator(20);
        assertTrue(SlimeworksEnergyFuel.prepare(live.start(), OP, 8, live.slot, live).isEmpty());
        live.generator = generator(10);
        live.loaded = false;
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, live.slot, live).isEmpty());
        live.loaded = true;
        live.during = () -> live.slot = input(1, 8, 10);
        assertTrue(SlimeworksEnergyFuel.prepare(before, OP, 8, live.slot, live).isEmpty());
    }

    @Test void recheckIsRevocableSingleUseAndBounded() throws Exception {
        for (String fault : new String[]{"slot", "digest", "yield", "count", "epoch", "replacement", "balance",
                "unload", "veto", "early-veto", "closed", "revision", "error"}) {
            var live = new Live();
            var before = live.start();
            var prepared = live.prepare(before);
            var plan = prepared.plan();
            var root = Files.createDirectory(dir.resolve(fault));
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                live.probes = 0;
                switch (fault) {
                    case "slot" -> live.slot = input(1, 8, 10);
                    case "digest" -> live.slot = new Input(EPOCH, GEN, 0, 7, 1, "cd".repeat(32), live.slot.rule(), 10);
                    case "yield" -> live.slot = input(1, 7, 9);
                    case "count" -> live.slot = input(2, 7, 10);
                    case "epoch" -> live.slot = new Input(OP, GEN, 0, 7, 1, DIGEST, live.slot.rule(), 10);
                    case "replacement" -> live.generator = new Node(OP, WORLD, -16, 64, 0, Kind.GENERATOR, 10, 20, 0, 5, 0, 0);
                    case "balance" -> live.generator = generator(9);
                    case "unload" -> live.loaded = false;
                    case "veto" -> live.during = hold::invalidate;
                    case "early-veto" -> prepared.invalidate();
                    case "closed" -> store.close();
                    case "revision" -> live.during = () -> live.revision++;
                    case "error" -> live.during = () -> { throw new IllegalStateException(); };
                    default -> fail(fault);
                }
                assertFalse(hold.revalidate(live), fault);
                assertTrue(live.probes <= SlimeworksEnergyTopology.MAX_PROBES);
                assertFalse(hold.revalidate(new Live()));
            }
            assertEquals(plan, SlimeworksEnergyStore.inspectFuel(root, EPOCH, 0));
        }
    }

    @Test void sourceMustRemainTheSameThroughoutTheOwnerRecheck() throws Exception {
        var coal = new Input(EPOCH, GEN, 4, 11, 4, DIGEST, "slimeworks:coal", 10);
        for (String change : new String[]{"moved", "rule", "denied", "reinserted"}) {
            var live = new Live();
            live.slot = coal;
            var before = live.start();
            var prepared = live.prepare(before);
            var root = Files.createDirectory(dir.resolve(change));
            try (var store = SlimeworksEnergyStore.create(root, before)) {
                var hold = store.reserveFuel(prepared);
                live.during = () -> live.slot = switch (change) {
                    case "moved" -> new Input(EPOCH, GEN, 5, 11, 4, DIGEST, coal.rule(), 10);
                    case "rule" -> new Input(EPOCH, GEN, 4, 11, 4, DIGEST, "slimeworks:other", 10);
                    case "denied" -> null;
                    case "reinserted" -> new Input(EPOCH, GEN, 4, 12, 4, DIGEST, coal.rule(), 10);
                    default -> throw new AssertionError(change);
                };
                assertFalse(hold.revalidate(live), change);
                live.during = () -> {};
                live.slot = coal;
                assertFalse(hold.revalidate(live), "Cannot retry after a slot change");
            }
            assertEquals(prepared.plan(), SlimeworksEnergyStore.inspectFuel(root, EPOCH, 0));
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(root, EPOCH, 0));
        }
    }

    @Test void vetoBeforeWorkerEntryLeavesNoEvidenceOrBalanceChange() throws Exception {
        var live = new Live();
        var before = live.start();
        var prepared = live.prepare(before);
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            prepared.invalidate();
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertTrue(Files.notExists(dir.resolve(EPOCH + ".pending")));
            assertEquals(before, store.snapshot());
        }
        try (var reopened = SlimeworksEnergyStore.reopen(dir, EPOCH, 0)) {
            assertEquals(before, reopened.snapshot());
        }
    }

    @Test void competingStagingFileIsNeverReplaced() throws Exception {
        var live = new Live();
        var before = live.start();
        var stage = dir.resolve(EPOCH + ".pending");
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            Files.writeString(stage, "interrupted");
            assertThrows(IOException.class, () -> store.reserveFuel(live.prepare(before)));
            assertThrows(IllegalStateException.class, store::snapshot);
        }
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertEquals("interrupted", Files.readString(stage));
    }

    @Test void staleFuelCannotOverwritePowerTransferOrSpendTheSameTick() throws Exception {
        var live = new Live();
        var before = live.start();
        var prepared = live.prepare(before);
        var stale = live.prepare(before);
        var transfer = SlimeworksEnergyCheckpoint.canonical(before, 8);
        try (var store = SlimeworksEnergyStore.create(dir, before)) {
            var reservation = store.reserve(transfer);
            assertThrows(IOException.class, () -> store.reserveFuel(prepared));
            assertTrue(reservation.revalidate(EPOCH, live));
            var after = store.settle(transfer, 18).after();
            assertThrows(IOException.class, () -> store.reserveFuel(stale));
            assertThrows(IllegalArgumentException.class, () -> new Plan(after, OP, 8, live.slot));
            assertEquals(after, store.snapshot());
            assertEquals(1, after.completedTransfers());
        }
    }

    @Test void corruptOversizedOrMismatchedImagesNeverClearTheFence() throws Exception {
        var live = new Live();
        live.slot = input(64, 7, 5);
        var before = live.start();
        var prepared = live.prepare(before);
        var plan = prepared.plan();
        assertEquals(63, plan.remainingItems());
        try (var store = SlimeworksEnergyStore.create(dir, before)) { store.reserveFuel(prepared); }
        var pending = dir.resolve(EPOCH + ".pending");
        var bytes = Files.readAllBytes(pending);
        var corrupt = bytes.clone();
        corrupt[corrupt.length - 1] ^= 1;
        for (var invalid : new byte[][]{corrupt, new byte[3], new byte[SlimeworksEnergyFuel.MAX_BYTES + 1]}) {
            Files.write(pending, invalid);
            assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
            assertArrayEquals(invalid, Files.readAllBytes(pending));
        }
        Files.write(pending, bytes);
        // A different, valid component image with identical generator, epoch and
        // revisions must fail even though the proposed fuel arithmetic still fits.
        live.consumer = new Node(LOAD, WORLD, -15, 64, 0, Kind.CONSUMER, 0, 0, 0, 0, 4, 0);
        var replaced = live.start();
        assertEquals(plan.proposedAfter(), live.prepare(replaced).plan().proposedAfter());
        Files.write(dir.resolve(EPOCH + ".swe"), SlimeworksEnergyCheckpoint.initial(replaced));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.inspectFuel(dir, EPOCH, 0));
        assertThrows(IOException.class, () -> SlimeworksEnergyStore.reopen(dir, EPOCH, 0));
        assertArrayEquals(bytes, Files.readAllBytes(pending));
    }
}
