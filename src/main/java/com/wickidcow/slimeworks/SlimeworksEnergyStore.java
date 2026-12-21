package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Inactive, blocking reference writer for one SW-EU component. Dedicated
 * storage worker only. Never open on the tick thread. Only the logical energy
 * balances belong to this writer, not fuel, inventories or machine outputs.
 */
final class SlimeworksEnergyStore implements AutoCloseable {
    // Avoid opening a second descriptor in this JVM. On some filesystems
    // closing that descriptor would release the process's existing lock.
    private static final Set<Path> OPEN = ConcurrentHashMap.newKeySet();
    private final Path directory, file, staging, marker;
    private final FileChannel lock;
    private Reservation reserved;
    private FuelReservation fuel;
    private StagedSettlement staged;
    private State state;
    private byte[] image;
    private List<SlimeworksEnergyCheckpoint.Step> history;
    private boolean uncertain;

    record Chunk(UUID world, int x, int z) {}

    /** Same six-face boundary as discovery, computed once before attaching a watch. */
    static final class Footprint {
        private final State before;
        private final UUID world;
        private final HashSet<Position> blocks = new HashSet<>();
        private final HashSet<Chunk> chunks = new HashSet<>();

        Footprint(State before) {
            this.before = before;
            var nodes = before.nodes().values();
            world = nodes.iterator().next().world();
            for (var node : nodes) {
                var position = Position.of(node);
                blocks.add(position);
                blocks.addAll(position.neighbors());
            }
            for (var block : blocks) chunks.add(new Chunk(world, block.x() >> 4, block.z() >> 4));
        }

        State before() { return before; }
        UUID world() { return world; }
        Set<Chunk> chunks() { return Collections.unmodifiableSet(chunks); }
        Set<Position> blocks() { return Collections.unmodifiableSet(blocks); }
        boolean inWorld(UUID id) { return world.equals(id); }
        boolean inChunk(UUID id, int x, int z) { return inWorld(id) && chunks.contains(new Chunk(id, x, z)); }
        boolean contains(Position position) { return blocks.contains(position); }
    }

    /**
     * Single-use handoff between owner and disk worker. Do not hold the
     * writer monitor during world reads. Any denied or incomplete observation
     * leaves the durable pending image in place for reconciliation.
     */
    static final class Reservation {
        private final Ticket ticket;
        private enum Gate { SCHEDULED, WRITING, CANCELLING, OPEN, CHECKING, VERIFIED, REVOKED, PUBLISHING }
        private final AtomicReference<Gate> gate;
        private final Object ownerKey;

        private final Footprint footprint;

        // The last matching lifecycle notice is sticky, even across an unload/reload
        // or a replacement that restores the same material at the same coordinates.
        enum Notice { NONE, REVOKED, PUBLICATION_CLAIMED }
        private volatile Notice notice = Notice.NONE;

        private Reservation(Ticket ticket) {
            this(ticket, null, Gate.OPEN, new Footprint(ticket.before()));
        }

        static Reservation scheduled(Ticket ticket, Object ownerKey, Footprint footprint) {
            if (ticket.before() != footprint.before()) throw new IllegalArgumentException("Wrong energy footprint");
            return new Reservation(ticket, Objects.requireNonNull(ownerKey), Gate.SCHEDULED, footprint);
        }

        private Reservation(Ticket ticket, Object ownerKey, Gate initial, Footprint footprint) {
            this.ticket = ticket;
            this.ownerKey = ownerKey;
            gate = new AtomicReference<>(initial);
            this.footprint = footprint;
        }

        State before() { return ticket.before(); }
        Footprint footprint() { return footprint; }
        Notice notice() { return notice; }

        void worldUnavailable(UUID world) {
            if (footprint.inWorld(world)) revoke();
        }

        void chunkUnavailable(UUID world, int chunkX, int chunkZ) {
            if (footprint.inChunk(world, chunkX, chunkZ)) revoke();
        }

        void blockChanged(Position position) {
            if (footprint.contains(position)) revoke();
        }

        void revoke() {
            notice = invalidate() ? Notice.REVOKED : Notice.PUBLICATION_CLAIMED;
        }

        boolean revalidate(UUID liveEpoch, SlimeworksEnergyTopology.Reader live) {
            return revalidate(liveEpoch, live, null, () -> true);
        }

        boolean revalidate(UUID liveEpoch, SlimeworksEnergyTopology.Reader live, Object key, BooleanSupplier attach) {
            if (key != ownerKey || !gate.compareAndSet(Gate.OPEN, Gate.CHECKING)) return false;
            try {
                return ticket.pending().componentEpoch().equals(liveEpoch) && attach.getAsBoolean() &&
                        SlimeworksEnergyTickJournal.stillCurrent(ticket.pending(), ticket, live) &&
                        gate.compareAndSet(Gate.CHECKING, Gate.VERIFIED);
            } finally {
                gate.compareAndSet(Gate.CHECKING, Gate.REVOKED);
            }
        }

        /**
         * Call before releasing the owner on unload, replacement or authorization loss.
         * Never waits for disk. False means publication won the race, even if I/O later
         * fails. Fence the component until the outcome is reconciled. Never refund it.
         */
        boolean invalidate() {
            return gate.getAndUpdate(g -> switch (g) {
                case PUBLISHING -> Gate.PUBLISHING;
                case WRITING, CANCELLING -> Gate.CANCELLING;
                default -> Gate.REVOKED;
            }) != Gate.PUBLISHING;
        }

        boolean writingPending() {
            var current = gate.get();
            return current == Gate.WRITING || current == Gate.CANCELLING;
        }

        private boolean beginWrite() { return gate.compareAndSet(Gate.SCHEDULED, Gate.WRITING); }

        private boolean cancelledWrite() { return gate.get() == Gate.CANCELLING; }
        private boolean openAfterWrite() { return gate.compareAndSet(Gate.WRITING, Gate.OPEN); }

        private void endWrite() {
            // A concurrent veto must survive both successful and failed writes.
            gate.compareAndSet(Gate.WRITING, Gate.REVOKED);
            gate.compareAndSet(Gate.CANCELLING, Gate.REVOKED);
        }

        private boolean verified() { return gate.get() == Gate.VERIFIED; }
        private boolean beginPublication() { return gate.compareAndSet(Gate.VERIFIED, Gate.PUBLISHING); }
    }

    /** Worker-only handle. The staged bytes are private and confer no machine credit. */
    static final class StagedSettlement {
        private final State after;
        private final byte[] bytes;

        private StagedSettlement(State after, byte[] bytes) {
            this.after = after;
            this.bytes = bytes;
        }
    }

    /** Facts about one forced ledger update, never permission to run a machine. */
    static final class Receipt {
        private final Reservation reservation;
        private final State after;
        private final byte[] checkpointDigest;

        private Receipt(Reservation reservation, State after, byte[] image) {
            this.reservation = reservation;
            this.after = after;
            checkpointDigest = SlimeworksEnergyCheckpoint.digestOfValidatedImage(image);
        }

        Reservation reservation() { return reservation; }
        Ticket ticket() { return reservation.ticket; }
        State after() { return after; }
    }

    static SlimeworksEnergyStore create(Path directory, State initial) throws IOException {
        return new SlimeworksEnergyStore(directory, initial.componentEpoch(),
                SlimeworksEnergyCheckpoint.initial(initial), 0, false);
    }

    static SlimeworksEnergyStore reopen(Path directory, UUID epoch, long minimumRevision) throws IOException {
        if (minimumRevision < 0) throw new IllegalArgumentException("Invalid revision floor");
        return new SlimeworksEnergyStore(directory, epoch, null, minimumRevision, false);
    }

    /**
     * Worker-only readback after the old store releases its lock. Match the complete
     * transfer, since identical final balances can follow different before-images.
     * Success is historical evidence only. Never publish a machine output from it.
     */
    static void verifySettlement(Path directory, UUID epoch, long minimumRevision, Receipt receipt) throws IOException {
        if (!receipt.after().componentEpoch().equals(epoch)) throw new IOException("Wrong settlement owner");
        try (var reopened = reopen(directory, epoch, minimumRevision)) {
            if (!reopened.snapshot().equals(receipt.after()) ||
                    !Arrays.equals(receipt.checkpointDigest,
                            SlimeworksEnergyCheckpoint.digestOfValidatedImage(reopened.image)))
                throw new IOException("Settlement does not match the current checkpoint");
        }
    }

    record Recovered(Footprint footprint, SlimeworksEnergyFuel.Evidence fuel, String interruptedDigest) {}

    // A plain inspection never grants permission to finish a receipt. Capture
    // the exact mirrored prefix only for an unsealed, state-pinned operation.
    private Recovered recoveredFuel(SlimeworksEnergyRoster.Entry entry) throws IOException {
        var footprint = new Footprint(state);
        if (entry.fuelDigest() != null) {
            var bytes = readFuel();
            if (lock.size() == 0 || !entry.fuelDigest().equals(SlimeworksEnergyFuel.unitDigest(bytes)))
                throw new IOException("Missing or changed pinned fuel receipt");
            return new Recovered(footprint, recordedFuel(bytes), null);
        }
        if (lock.size() != 0) {
            try {
                var bytes = readFuel();
                var evidence = SlimeworksEnergyFuel.inspectEvidence(bytes, state, image);
                boolean eligible = entry.floorState() != null && entry.floor() == state.storeRevision()
                        && !(evidence instanceof SlimeworksEnergyFuel.Credit);
                return new Recovered(footprint, evidence, eligible ? SlimeworksEnergyFuel.unitDigest(bytes) : null);
            } catch (IOException ambiguous) {
                // Preserve the footprint even if neither copy is usable.
            }
        }
        return new Recovered(footprint, null, null);
    }

    private SlimeworksEnergyFuel.Evidence recordedFuel(byte[] bytes) throws IOException {
        var evidence = SlimeworksEnergyFuel.inspectEvidence(bytes, state, image);
        if (evidence instanceof SlimeworksEnergyFuel.Plan)
            throw new IOException("An intent alone is not a fuel receipt");
        return evidence;
    }

    interface FuelCheck<T> {
        T run(List<SlimeworksEnergyRoster.Entry> entries, Map<UUID, String> digests,
              List<State> states, Map<UUID, SlimeworksEnergyTickJournal.Intent> reservations) throws IOException;
    }

    static <T> T withFuelReceipts(Path root, SlimeworksEnergyRoster roster,
            Map<UUID, SlimeworksEnergyFuel.Evidence> observed, FuelCheck<T> check)
            throws IOException {
        return withCheckpoints(root, roster.read(), true, (stores, entries) -> {
            // An earlier roster may predate cross-component admission checks.
            var states = stores.stream().map(store -> store.state).toList();
            SlimeworksEnergyIndex.verifyIndependentOwners(states);
            var digests = new HashMap<UUID, String>();
            for (var store : stores) {
                var epoch = store.state.componentEpoch();
                if (store.lock.size() == 0) {
                    if (!Files.notExists(store.staging, LinkOption.NOFOLLOW_LINKS))
                        throw new IOException("Unmirrored energy staging file");
                    continue;
                }
                var bytes = store.readFuel();
                if (!store.recordedFuel(bytes).equals(observed.get(epoch)))
                    throw new IOException("Missing or inconsistent independent fuel receipt");
                digests.put(epoch, SlimeworksEnergyFuel.unitDigest(bytes));
            }
            if (digests.size() != observed.size()) throw new IOException("Unexpected fuel owner");
            var reservations = new HashMap<UUID, SlimeworksEnergyTickJournal.Intent>();
            for (var entry : entries) {
                var intent = entry.verifyPosting(observed.get(entry.epoch()));
                if (intent != null) reservations.put(entry.epoch(), intent);
            }
            for (var store : stores) store.verifyImage();
            return check.run(entries, digests, states, reservations);
        });
    }

    /**
     * Offline worker only. The independent inventory identifies every epoch in
     * this dedicated directory. Even a ready image may have an unresolved
     * physical write. Never interpret a sidecar as permission to resume work.
     */
    static List<Recovered> quarantineComponents(Path root, SlimeworksEnergyRoster roster) throws IOException {
        return withCheckpoints(root, roster.read(), true, (stores, entries) -> {
            var components = new ArrayList<Recovered>(stores.size());
            for (int i = 0; i < stores.size(); i++) {
                var store = stores.get(i);
                var entry = entries.get(i);
                var component = store.recoveredFuel(entry);
                entry.verifyPosting(component.fuel());
                components.add(component);
            }
            for (var store : stores) store.verifyImage();
            return List.copyOf(components);
        });
    }

    // Storage worker under the original authority lock. Recheck the complete
    // roster before claiming the append. No tile mutation, payout or unlock.
    static SlimeworksEnergyFuel.Credit finishSavedFuel(SlimeworksEnergyIndex.FuelRecovery request)
            throws IOException {
        return withCheckpoints(request.directory, request.roster.read(), true, (stores, entries) -> {
            SlimeworksEnergyIndex.verifyIndependentOwners(stores.stream().map(s -> s.state).toList());
            var plan = request.debit.plan();
            var operations = new HashSet<UUID>();
            SlimeworksEnergyStore target = null;
            for (int i = 0; i < stores.size(); i++) {
                var store = stores.get(i);
                var entry = entries.get(i);
                store.verifyImage();
                var component = store.recoveredFuel(entry);
                entry.verifyPosting(component.fuel());
                var operation = switch (component.fuel()) {
                    case SlimeworksEnergyFuel.Plan p -> p.operation();
                    case SlimeworksEnergyFuel.Debit d -> d.plan().operation();
                    case SlimeworksEnergyFuel.Credit c -> c.debit().plan().operation();
                    case null -> null;
                };
                if (operation != null && !operations.add(operation))
                    throw new IOException("Duplicate fuel operation across components");
                if (entry.epoch().equals(plan.input().epoch())) {
                    if (!request.digest.equals(component.interruptedDigest())
                            || !request.prefix.equals(component.fuel()))
                        throw new IOException("Changed or sealed fuel operation");
                    target = store;
                } else if (component.fuel() == null && (store.lock.size() != 0
                        || !Files.notExists(store.staging, LinkOption.NOFOLLOW_LINKS))) {
                    throw new IOException("Ambiguous sibling fuel operation");
                }
            }
            if (target == null || !request.claim()) throw new IOException("Missing or revoked saved debit");
            return target.appendSavedFuel(request.debit, request.prefix);
        });
    }

    private SlimeworksEnergyFuel.Credit appendSavedFuel(SlimeworksEnergyFuel.Debit debit,
            SlimeworksEnergyFuel.Evidence expected) throws IOException {
        var bytes = readFuel();
        if (expected instanceof SlimeworksEnergyFuel.Plan) {
            if (!Arrays.equals(bytes, SlimeworksEnergyFuel.encode(debit.plan(), image)))
                throw new IOException("Changed fuel intent");
            appendFuelEvidence(bytes.length, SlimeworksEnergyFuel.debitTrailer(debit, bytes));
            bytes = readFuel();
        }
        if (!debit.equals(SlimeworksEnergyFuel.inspectDebit(bytes, state, image)))
            throw new IOException("Changed saved debit");
        return appendCredit(debit, bytes);
    }

    interface PinUpdate {
        SlimeworksEnergyRoster install() throws IOException;
    }

    // A new floor would discard the old pin's evidence. Prove the old floor
    // AND the independently supplied target under the same locks before staging.
    static SlimeworksEnergyRoster advancePinnedOwners(Path root, SlimeworksEnergyRoster roster,
            List<State> proposed, PinUpdate update) throws IOException {
        return advancePinnedOwners(root, roster.read(), proposed, update);
    }

    static SlimeworksEnergyRoster finishPinnedAdvance(Path root, SlimeworksEnergyRoster roster,
            byte[] backup, List<State> proposed, PinUpdate update) throws IOException {
        return advancePinnedOwners(root, roster.readPredecessor(backup), proposed, update);
    }

    private static SlimeworksEnergyRoster advancePinnedOwners(Path root, List<SlimeworksEnergyRoster.Entry> predecessor,
            List<State> proposed, PinUpdate update) throws IOException {
        return withCheckpoints(root, predecessor, false, (stores, entries) -> {
            if (stores.size() != proposed.size()) throw new IOException("Changed energy owner count");
            for (int i = 0; i < stores.size(); i++) {
                if (!stores.get(i).state.equals(SlimeworksEnergyTickJournal.onRestart(proposed.get(i))))
                    throw new IOException("Proposed energy floor does not match the stored checkpoint");
            }
            for (var store : stores) store.verifyImage();
            return update.install();
        });
    }

    private interface LockedCheck<T> {
        T run(List<SlimeworksEnergyStore> stores, List<SlimeworksEnergyRoster.Entry> entries) throws IOException;
    }

    private static <T> T withCheckpoints(Path root, List<SlimeworksEnergyRoster.Entry> expected,
                                         boolean inspectOnly, LockedCheck<T> check) throws IOException {
        var allowed = new HashSet<String>();
        for (var entry : expected) {
            if (!inspectOnly && entry.fuelDigest() != null) throw new IOException("Pinned fuel remains quarantined");
            allowed.add(entry.epoch() + ".lock");
            allowed.add(entry.epoch() + ".swe");
            if (inspectOnly) {
                allowed.add(entry.epoch() + ".pending");
                if (entry.allocation() != null && entry.allocation().paid() != null)
                    allowed.add(entry.epoch() + ".sfq");
            }
        }
        return collectLocked(root.toRealPath(), expected, allowed, new ArrayList<>(expected.size()),
                inspectOnly, check);
    }

    // At most 32 frames. Retain all locks through verification and pin publication.
    private static <T> T collectLocked(Path directory, List<SlimeworksEnergyRoster.Entry> epochs,
            Set<String> allowed, List<SlimeworksEnergyStore> stores, boolean inspectOnly,
            LockedCheck<T> check) throws IOException {
        if (stores.size() < epochs.size()) {
            var next = epochs.get(stores.size());
            try (var store = new SlimeworksEnergyStore(directory, next.epoch(), null, next.floor(), inspectOnly, next)) {
                stores.add(store);
                return collectLocked(directory, epochs, allowed, stores, inspectOnly, check);
            }
        }
        // Each accepted name consumes one of at most 128 entries. Unknown files
        // abort immediately. A missing optional staging file never clears a hold.
        try (var files = Files.newDirectoryStream(directory)) {
            for (var path : files) {
                if (!allowed.remove(path.getFileName().toString()) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Unexpected energy recovery entry");
            }
        } catch (DirectoryIteratorException failed) {
            throw failed.getCause();
        }
        if (allowed.stream().anyMatch(name -> !name.endsWith(".pending") && !name.endsWith(".sfq")))
            throw new IOException("Incomplete energy recovery inventory");
        return check.run(stores, epochs);
    }

    /** One locked worker snapshot for restart diagnostics, with no writable handle. */
    static SlimeworksEnergyFuel.Evidence inspectFuelEvidence(Path directory, UUID epoch, long minimumRevision)
            throws IOException {
        if (minimumRevision < 0) throw new IllegalArgumentException("Invalid revision floor");
        try (var store = new SlimeworksEnergyStore(directory, epoch, null, minimumRevision, true)) {
            return SlimeworksEnergyFuel.inspectEvidence(store.readFuel(),
                    store.state, store.image);
        }
    }

    /** Worker-only inspection. Never return a writable store or a reusable reservation after restart. */
    static SlimeworksEnergyFuel.Plan inspectFuel(Path directory, UUID epoch, long minimumRevision) throws IOException {
        if (minimumRevision < 0) throw new IllegalArgumentException("Invalid revision floor");
        try (var store = new SlimeworksEnergyStore(directory, epoch, null, minimumRevision, true)) {
            return SlimeworksEnergyFuel.inspect(store.readFuel(),
                    store.state, store.image);
        }
    }

    /** Historical owner acknowledgement only. No evidence of a world save or permission to credit. */
    static SlimeworksEnergyFuel.Debit inspectFuelDebit(Path directory, UUID epoch, long minimumRevision)
            throws IOException {
        if (minimumRevision < 0) throw new IllegalArgumentException("Invalid revision floor");
        try (var store = new SlimeworksEnergyStore(directory, epoch, null, minimumRevision, true)) {
            return SlimeworksEnergyFuel.inspectDebit(store.readFuel(),
                    store.state, store.image);
        }
    }

    /** Read-only restart inspection, never permission to pay or remove the fence. */
    static SlimeworksEnergyFuel.Credit inspectFuelCredit(Path directory, UUID epoch, long minimumRevision)
            throws IOException {
        if (minimumRevision < 0) throw new IllegalArgumentException("Invalid revision floor");
        try (var store = new SlimeworksEnergyStore(directory, epoch, null, minimumRevision, true)) {
            return SlimeworksEnergyFuel.inspectCredit(store.readFuel(),
                    store.state, store.image);
        }
    }

    private SlimeworksEnergyStore(Path root, UUID epoch, byte[] initial, long floor, boolean inspectOnly)
            throws IOException {
        this(root, epoch, initial, floor, inspectOnly, null);
    }

    private SlimeworksEnergyStore(Path root, UUID epoch, byte[] initial, long floor, boolean inspectOnly,
                                  SlimeworksEnergyRoster.Entry owner) throws IOException {
        directory = root.toRealPath();
        file = directory.resolve(epoch + ".swe");
        staging = directory.resolve(epoch + ".pending");
        marker = directory.resolve(epoch + ".lock");
        // A missing image is never a request to mint the initial balances again.
        // Keep the marker across restarts. Only explicit provisioning creates it.
        if (!OPEN.add(marker)) throw new IOException("Component already open");
        FileChannel channel = null;
        boolean opened = false;
        try {
            channel = initial == null
                    ? FileChannel.open(marker, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
                    : FileChannel.open(marker, StandardOpenOption.CREATE_NEW,
                            StandardOpenOption.READ, StandardOpenOption.WRITE);
            lock = channel;
            if (lock.tryLock() == null) throw new IOException("Component already open");
            if (!inspectOnly && (lock.size() != 0 || !Files.notExists(staging, LinkOption.NOFOLLOW_LINKS)))
                throw new IOException("Uncertain staged write requires review");
            if (initial != null) {
                if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Existing component cannot be initialized");
                stage(initial);
                install();
            }
            image = read(file);
            var checkpoint = SlimeworksEnergyCheckpoint.decode(image, epoch);
            if (owner != null) owner.verifyCheckpoint(checkpoint);
            state = checkpoint.current();
            history = inspectOnly ? List.of() : checkpoint.completed();
            if (state.storeRevision() < floor) throw new IOException("Energy checkpoint rolled back");
            opened = true;
        } catch (OverlappingFileLockException busy) {
            throw new IOException("Component already open", busy);
        } finally {
            if (!opened) {
                try {
                    if (channel != null) channel.close();
                } finally {
                    OPEN.remove(marker);
                }
            }
        }
    }

    synchronized State snapshot() {
        if (uncertain || !lock.isOpen()) throw new IllegalStateException("Energy store unavailable");
        return state;
    }

    /** Only the indexed owner callback can claim the physical edit, after its final comparison. */
    static final class DebitPermit {
        private final Thread thread = Thread.currentThread();
        private final SlimeworksEnergyFuel.Prepared prepared;
        private boolean claimed;

        private DebitPermit(SlimeworksEnergyFuel.Prepared prepared) { this.prepared = prepared; }

        SlimeworksEnergyFuel.Plan plan() { return prepared.plan(); }

        boolean claim() {
            if (Thread.currentThread() != thread || !prepared.claimDebit()) return false;
            claimed = true;
            return true;
        }
    }

    /**
     * A forced intent supports one observation OR one indexed owner operation.
     * Neither path runs under the disk monitor or makes energy available.
     */
    static final class FuelReservation {
        private final SlimeworksEnergyFuel.Prepared prepared;
        private final AtomicReference<SlimeworksEnergyFuel.Debit> acknowledged = new AtomicReference<>();

        // Published to the owner only after both files pass the worker's readback.
        private volatile SlimeworksEnergyFuel.Debit recorded;

        private FuelReservation(SlimeworksEnergyFuel.Prepared prepared) { this.prepared = prepared; }

        void invalidate() { prepared.invalidate(); }

        boolean revalidate(SlimeworksEnergyFuel.Reader live) {
            return revalidate(live, null);
        }

        SlimeworksEnergyFuel.Prepared submission() { return prepared; }

        boolean debit(SlimeworksEnergyFuel.Reader live, Object ownerKey, SlimeworksEnergyFuel.Owner owner) {
            if (ownerKey == null || !check(live, ownerKey, true)) return false;
            var permit = new DebitPermit(prepared);
            try {
                var result = owner.compareAndDebit(permit);
                if (!permit.claimed || result == null || !prepared.plan().equals(result.plan())) return false;
                // A veto after the physical claim cannot undo an edit. Preserve the evidence.
                acknowledged.set(result);
                return true;
            } finally {
                prepared.abandonDebit();
            }
        }

        boolean revalidate(SlimeworksEnergyFuel.Reader live, Object ownerKey) {
            return check(live, ownerKey, false);
        }

        private boolean check(SlimeworksEnergyFuel.Reader live, Object ownerKey, boolean debit) {
            if (!prepared.beginCheck(ownerKey)) return false;
            try {
                return prepared.plan().current(live) && prepared.finishCheck(debit);
            } finally {
                prepared.abandonCheck();
            }
        }

        boolean confirmSave(Object key, SlimeworksEnergyTopology.Reader guarded, SlimeworksEnergyFuel.SavedOwner owner) {
            return prepared.confirmSave(key, recorded, guarded, owner);
        }
    }

    /**
     * Dedicated worker. The exclusive staging path fences both normal ledger
     * writes and older readers. Never rename a fuel intent over the SW-EU image.
     */
    synchronized FuelReservation reserveFuel(SlimeworksEnergyFuel.Prepared prepared) throws IOException {
        if (!prepared.claim()) throw new IOException("Fuel submission revoked or already used");
        var plan = prepared.plan();
        if (!snapshot().equals(plan.before())) throw new IOException("Stale fuel plan");
        var bytes = SlimeworksEnergyFuel.encode(plan, image);
        uncertain = true;
        verifyImage();
        stage(bytes);
        forceDirectory();
        verifyImage();
        appendWitness(0, bytes);
        if (!Arrays.equals(bytes, readFuel()))
            throw new IOException("Staged fuel intent changed");
        fuel = new FuelReservation(prepared);
        return fuel;
    }

    /** Dedicated worker. Consume evidence once even if persistence fails. Never replace the intent. */
    synchronized SlimeworksEnergyFuel.Debit recordFuelDebit(FuelReservation reservation) throws IOException {
        if (!lock.isOpen() || reservation == null || reservation != fuel)
            throw new IOException("Wrong fuel store or reservation");
        var debit = reservation.acknowledged.getAndSet(null);
        if (debit == null) throw new IOException("Missing or already submitted fuel debit");
        verifyImage();
        byte[] intent = SlimeworksEnergyFuel.encode(debit.plan(), image);
        if (!Arrays.equals(intent, readFuel()))
            throw new IOException("Fuel intent changed before debit receipt");
        appendFuelEvidence(intent.length, SlimeworksEnergyFuel.debitTrailer(debit, intent));
        var stored = SlimeworksEnergyFuel.inspectDebit(readFuel(),
                state, image);
        if (!debit.equals(stored)) throw new IOException("Stored fuel debit changed");
        reservation.recorded = stored;
        return stored;
    }

    /** Worker-only. Claim once, even on I/O failure. A later veto cannot authorize a refund or replay. */
    synchronized SlimeworksEnergyFuel.Credit recordFuelCredit(FuelReservation reservation) throws IOException {
        if (!lock.isOpen() || reservation == null || reservation != fuel || reservation.recorded == null ||
                !reservation.prepared.claimCredit()) throw new IOException("No confirmed fuel save");
        verifyImage();
        byte[] prefix = readFuel();
        var debit = SlimeworksEnergyFuel.inspectDebit(prefix, state, image);
        if (!debit.equals(reservation.recorded)) throw new IOException("Stored fuel debit changed before credit");
        return appendCredit(debit, prefix);
    }

    private SlimeworksEnergyFuel.Credit appendCredit(SlimeworksEnergyFuel.Debit debit, byte[] prefix)
            throws IOException {
        var credit = SlimeworksEnergyFuel.Credit.forDebit(debit);
        appendFuelEvidence(prefix.length, SlimeworksEnergyFuel.creditTrailer(credit, prefix));
        var stored = SlimeworksEnergyFuel.inspectCredit(readFuel(),
                state, image);
        if (!credit.equals(stored)) throw new IOException("Stored fuel credit changed");
        return stored;
    }

    // The existing marker survives a missing .pending file. Use the already locked
    // channel throughout: closing a second descriptor can drop the process lock.
    private void appendWitness(int offset, byte[] suffix) throws IOException {
        if (lock.size() != offset || offset + suffix.length > SlimeworksEnergyFuel.MAX_WITH_CREDIT)
            throw new IOException("Unexpected fuel witness length");
        var buffer = ByteBuffer.wrap(suffix);
        while (buffer.hasRemaining()) {
            if (lock.write(buffer, offset + buffer.position()) <= 0) throw new IOException("Incomplete fuel witness");
        }
        lock.force(true);
    }

    private byte[] readFuel() throws IOException {
        byte[] bytes = read(staging, SlimeworksEnergyFuel.MAX_WITH_CREDIT);
        if (bytes.length > SlimeworksEnergyFuel.MAX_WITH_CREDIT) throw new IOException("Oversized fuel file");
        if (SlimeworksEnergyFuel.legacyIntent(bytes)) {
            if (lock.size() != 0) throw new IOException("Legacy fuel file conflicts with witness");
            return bytes;
        }
        if (lock.size() != bytes.length) throw new IOException("Missing or incomplete fuel witness");
        var witness = ByteBuffer.allocate(bytes.length);
        while (witness.hasRemaining()) {
            if (lock.read(witness, witness.position()) <= 0) throw new IOException("Unreadable fuel witness");
        }
        if (!Arrays.equals(bytes, witness.array())) throw new IOException("Fuel evidence disagrees with witness");
        return bytes;
    }

    private void appendFuelEvidence(int expectedLength, byte[] trailer) throws IOException {
        // A crash between forces leaves disagreement, never an apparently older receipt.
        appendWitness(expectedLength, trailer);
        var suffix = ByteBuffer.wrap(trailer);
        try (var out = FileChannel.open(staging, StandardOpenOption.APPEND, LinkOption.NOFOLLOW_LINKS)) {
            if (out.size() != expectedLength) throw new IOException("Fuel evidence size changed");
            while (suffix.hasRemaining()) {
                if (out.write(suffix) <= 0) throw new IOException("Incomplete fuel receipt");
            }
            out.force(true);
        }
        forceDirectory();
        verifyImage();
    }

    synchronized Reservation reserve(Ticket ticket) throws IOException {
        var reservation = new Reservation(ticket);
        persistPending(reservation);
        return reservation;
    }

    /** Dedicated worker only. False never authorizes retry, even if the write completed. */
    boolean reserveScheduled(Reservation reservation) throws IOException {
        if (!reservation.beginWrite()) return false;
        try {
            synchronized (this) {
                if (reservation.cancelledWrite()) return false;
                persistPending(reservation);
                return reservation.openAfterWrite();
            }
        } finally {
            reservation.endWrite();
        }
    }

    private void persistPending(Reservation reservation) throws IOException {
        var ticket = reservation.ticket;
        if (snapshot().phase() != Phase.READY || !state.equals(ticket.before()) ||
                !ticket.equals(SlimeworksEnergyCheckpoint.canonical(state, ticket.pending().pending().tick())))
            throw new IOException("Stale or inconsistent energy proposal");
        byte[] pending = SlimeworksEnergyCheckpoint.transfer(ticket, -1, history);
        uncertain = true;
        verifyImage();
        stage(pending);
        install();
        state = ticket.pending();
        image = pending;
        reserved = reservation;
        uncertain = false;
    }

    synchronized Receipt settle(Ticket ticket, long newTopologyRevision) throws IOException {
        return commitSettlement(stageSettlement(ticket, newTopologyRevision));
    }

    synchronized StagedSettlement stageSettlement(Ticket ticket, long newTopologyRevision) throws IOException {
        if (snapshot().phase() != Phase.PENDING || reserved == null ||
                reserved.ticket != ticket || !reserved.verified())
            throw new IOException("No matching active reservation");
        State next = SlimeworksEnergyCheckpoint.settled(ticket, newTopologyRevision);
        byte[] bytes = SlimeworksEnergyCheckpoint.transfer(ticket, newTopologyRevision, history);
        uncertain = true;
        verifyImage();
        stage(bytes);
        staged = new StagedSettlement(next, bytes);
        return staged;
    }

    synchronized Receipt commitSettlement(StagedSettlement transfer) throws IOException {
        if (!lock.isOpen() || transfer == null || transfer != staged)
            throw new IOException("No matching staged settlement");
        staged = null;
        // A slow force can outlive an installation. Check both images again, then
        // arbitrate with the owner immediately before the atomic replacement.
        verifyImage();
        if (!Arrays.equals(transfer.bytes, read(staging))) throw new IOException("Staged energy changed");
        if (!reserved.beginPublication()) throw new IOException("Energy reservation revoked");
        install();
        state = transfer.after;
        image = transfer.bytes;
        history = SlimeworksEnergyCheckpoint.extend(history, reserved.ticket, state.topologyRevision());
        var receipt = new Receipt(reserved, state, image);
        reserved = null;
        uncertain = false;
        return receipt;
    }

    private void verifyImage() throws IOException {
        if (!Arrays.equals(image, read(file))) throw new IOException("Stored energy component changed");
    }

    private static byte[] read(Path path) throws IOException {
        return read(path, SlimeworksEnergyCheckpoint.MAX_BYTES);
    }

    private static byte[] read(Path path, int limit) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing energy checkpoint");
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            return input.readNBytes(limit + 1);
        }
    }

    private void stage(byte[] bytes) throws IOException {
        try (var out = FileChannel.open(staging, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            var buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) out.write(buffer);
            out.force(true);
        }
    }

    private void install() throws IOException {
        Files.move(staging, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        forceDirectory();
    }

    private void forceDirectory() throws IOException {
        try (var parent = FileChannel.open(directory, StandardOpenOption.READ)) {
            parent.force(true);
        }
    }

    @Override public synchronized void close() throws IOException {
        if (lock.isOpen()) {
            if (reserved != null) reserved.invalidate();
            if (fuel != null) fuel.invalidate();
            lock.close();
            OPEN.remove(marker);
        }
    }
}
