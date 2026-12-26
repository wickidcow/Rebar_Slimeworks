package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Input;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Prepared;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Chunk;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.FuelReservation;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Footprint;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Receipt;
import com.wickidcow.slimeworks.SlimeworksEnergyStore.Reservation;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Reader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Inactive, owner-thread-only routing for pending SW-EU observations.
 * After startup handoff the worker sees only the atomic reservation gate. Removing an event
 * watch never clears a durable pending image or authorizes a replacement owner.
 */
final class SlimeworksEnergyIndex implements AutoCloseable {
    static final int MAX_RESERVATIONS = 32;
    static final int MAX_ATTEMPTS_PER_TICK = 4;
    static final int MAX_EXPLOSION_BLOCKS = 64;
    static final int MAX_PISTON_BLOCKS = 16;
    private final Object ownerKey = new Object();
    private long lastTick = -1;
    private int attempts;
    // Saved coal and furnace comparisons serialize multiple native snapshots.
    // One such attempt per index also counts toward the shared component cap.
    private final PoweredTickBudget furnaceBudget = new PoweredTickBudget(1);
    private int recoveryHolds; // Installed only at startup and never detached before close.
    private final Thread owner;
    private final boolean recovered;
    private final Map<UUID, Watch> epochs = new HashMap<>();
    private final Map<UUID, Watch> installations = new HashMap<>();
    private final Map<UUID, Set<Watch>> worlds = new HashMap<>();
    private final Map<Chunk, Set<Watch>> chunks = new HashMap<>();
    private final Map<Position, Set<Watch>> blocks = new HashMap<>();
    // Unlike the six-face block buckets, actual carrier positions never overlap.
    private final Map<Position, Watch> members = new HashMap<>();
    private final Map<Position, Watch> generators = new HashMap<>();
    private final SlimeworksEnergyPins.FuelSnapshot snapshot;
    private boolean closed;

    SlimeworksEnergyIndex() { this(Thread.currentThread(), false, null); }

    private SlimeworksEnergyIndex(Thread owner, boolean recovered, SlimeworksEnergyPins.FuelSnapshot snapshot) {
        this.snapshot = snapshot;
        this.recovered = recovered;
        this.owner = Objects.requireNonNull(owner);
    }

    /**
     * Build privately on the storage worker, then publish through a safe handoff
     * to the designated owner. No live callbacks, writable stores or release tokens.
     * Do not start a scheduler with a partial or empty fallback on recovery failure.
     */
    static SlimeworksEnergyIndex recoverQuarantined(Path directory, SlimeworksEnergyRoster roster,
                                                    Thread owner) throws IOException {
        return recoverQuarantined(directory, roster, owner, null);
    }

    static SlimeworksEnergyIndex recoverQuarantined(Path directory, SlimeworksEnergyRoster roster,
            Thread owner, SlimeworksEnergyPins authority) throws IOException {
        if (Thread.currentThread() == owner) throw new IllegalStateException("Recovery requires a storage worker");
        if (authority != null && authority.owner() != owner)
            throw new IllegalStateException("Wrong fuel recovery owner");
        var index = new SlimeworksEnergyIndex(owner, true, null);
        var root = directory.toRealPath();
        for (var component : SlimeworksEnergyStore.quarantineComponents(root, roster)) {
            var hold = index.attachRecovered(component.footprint(), component.fuel(), null);
            if (authority != null && component.interruptedDigest() != null)
                hold.interrupted = new InterruptedFuel(authority, roster, root, component.interruptedDigest());
        }
        return index;
    }

    static SlimeworksEnergyIndex recoverReviewed(SlimeworksEnergyPins.FuelSnapshot snapshot)
            throws IOException {
        var index = new SlimeworksEnergyIndex(snapshot.authority.owner(), true, snapshot);
        // Keep every fence, including owners without a fuel operation.
        for (var state : snapshot.states) {
            var epoch = state.componentEpoch();
            index.attachRecovered(new Footprint(state), snapshot.receipts.get(epoch), snapshot.reviews.get(epoch));
        }
        return index;
    }

    private Watch attachRecovered(Footprint footprint, SlimeworksEnergyFuel.Evidence fuel,
                                 SlimeworksEnergyPins.FuelReview review) throws IOException {
        var watch = new Watch(footprint, null);
        watch.recoveredFuel = fuel;
        watch.recoveredReview = review;
        watch.fenced = true;
        watch.revoke();
        // Original fence stays revoked. Later lifecycle notifications stop continuations too.
        watch.continuationStopped = false;
        if (!attach(watch, false)) throw new IOException("Conflicting energy recovery owners");
        recoveryHolds++;
        return watch;
    }

    // Storage worker only. Use the same admission rules as restart without attaching
    // to a live scheduler, reading the world or revoking any existing watch.
    static void verifyIndependentOwners(Iterable<State> owners) throws IOException {
        try (var trial = new SlimeworksEnergyIndex()) {
            for (var state : owners) {
                if (!trial.attach(new Watch(new Footprint(state), null), false))
                    throw new IOException("Conflicting energy roster owners");
            }
        }
    }

    /** One owner-side routing entry from FIFO admission through worker acknowledgement. */
    static final class Watch {
        private final Footprint footprint;
        private Reservation reservation;
        private Position generator;
        private boolean fuelOnly;
        private Prepared fuel;
        private SlimeworksEnergyFuel.Evidence recoveredFuel;
        private SlimeworksEnergyPins.FuelReview recoveredReview;
        private Watch comparison;
        private InterruptedFuel interrupted;
        private FuelRecovery recovery;
        private PostedRequest request;
        private ElectricFurnace.Request furnace;
        private ElectricFurnace.Owner furnaceOwner;
        private AtomicBoolean pendingRepair;
        private boolean orderStaged;
        private Object batchVisit;
        private boolean continuationStopped;
        private boolean revoked;
        private boolean fenced;

        private Watch(Footprint footprint, Reservation reservation) {
            this.footprint = footprint;
            this.reservation = reservation;
        }

        boolean revoked() { return revoked; }

        // A live callback may deliver an unload synchronously. Do not touch the
        // reader again after that callback returns, even if the revision looks unchanged.
        Reader guard(Reader live) {
            return new Reader() {
                @Override public long revision() { return revoked ? -1 : live.revision(); }
                @Override public Probe probe(Position position) {
                    return revoked ? Probe.unknown() : live.probe(position);
                }
            };
        }

        SlimeworksEnergyFuel.Reader guardFuel(SlimeworksEnergyFuel.Reader live) {
            var topology = guard(live);
            return new SlimeworksEnergyFuel.Reader() {
                @Override public long revision() { return topology.revision(); }
                @Override public Probe probe(Position position) { return topology.probe(position); }
                @Override public Input fuel(UUID id) { return revoked ? null : live.fuel(id); }
            };
        }

        // Only the gate crosses threads. An invalidation after a worker claim
        // still blocks owner continuation but cannot roll back a disk write.
        AtomicBoolean armRepair() {
            if (revoked || pendingRepair != null) throw new IllegalStateException("Invalid furnace watch");
            pendingRepair = new AtomicBoolean(true);
            return pendingRepair;
        }

        private void revoke() {
            if (pendingRepair != null) pendingRepair.set(false);
            revoked = true;
            continuationStopped = true;
            if (comparison != null) comparison.revoke();
            if (recovery != null) recovery.cancel();
            if (request != null) request.cancel();
            if (furnace != null) furnace.cancel();
            if (reservation != null) reservation.revoke();
            if (fuel != null) fuel.invalidate();
        }
    }

    /** Install the whole component and source watch before the first live callback. */
    Optional<Prepared> prepareFuel(State before, UUID operation, long tick, Input input,
                                   SlimeworksEnergyFuel.Reader reader) {
        requireOwner();
        if (!charge(tick, tick) || before == null || operation == null || input == null || reader == null ||
                !before.componentEpoch().equals(input.epoch())) return Optional.empty();
        var node = before.nodes().get(input.generator());
        if (node == null || node.kind() != SlimeworksEnergyNetwork.Kind.GENERATOR) return Optional.empty();
        var watch = observe(before).orElse(null);
        if (watch == null) return Optional.empty();
        watch.fuelOnly = true;
        watch.generator = Position.of(node);
        generators.put(watch.generator, watch);
        try {
            var result = SlimeworksEnergyFuel.prepare(before, operation, tick, input, watch.guardFuel(reader), ownerKey);
            if (watch.revoked || result.isEmpty()) return Optional.empty();
            watch.fuel = result.get();
            return result;
        } finally {
            // A live probe may have closed the index and cleared every bucket.
            if (watch.fuel == null) discard(watch);
        }
    }

    // Worker completions from many earlier ticks can arrive together. Charge the
    // current owner tick before taking a one-shot gate or making any live read.
    private Watch admitFuelCallback(long tick, FuelReservation reservation) {
        requireOwner();
        var submission = reservation.submission();
        var watch = epochs.get(submission.plan().before().componentEpoch());
        if (watch == null || watch.fuel != submission || watch.revoked || !charge(tick, tick)) return null;
        return watch;
    }

    /** A forced intent remains quarantined even when the owner observation succeeds. */
    boolean recheckFuel(long tick, FuelReservation reservation, SlimeworksEnergyFuel.Reader reader) {
        var watch = admitFuelCallback(tick, reservation);
        return watch != null && reservation.revalidate(watch.guardFuel(reader), ownerKey);
    }

    /** Alternative to the read-only recheck. Both compete for the same single-use gate. */
    boolean debitFuel(long tick, FuelReservation reservation, SlimeworksEnergyFuel.Owner owner) {
        var watch = admitFuelCallback(tick, reservation);
        return watch != null && reservation.debit(watch.guardFuel(owner), ownerKey, owner);
    }

    /** Budget a fresh bounded observation after the slot owner has independently saved the debit. */
    boolean confirmFuelSave(long tick, FuelReservation reservation, SlimeworksEnergyFuel.SavedOwner owner) {
        var watch = admitFuelCallback(tick, reservation);
        return watch != null && reservation.confirmSave(ownerKey, watch.guard(owner), owner);
    }

    /**
     * Compare a historical worker observation with an independent saved owner.
     * A match is diagnostic only. Never recreate a permit or release the disk fence.
     */
    boolean matchesSavedFuel(long tick, SlimeworksEnergyFuel.Evidence evidence,
                             SlimeworksEnergyFuel.SavedOwner owner) {
        return compareSavedFuel(tick, evidence, owner, SavedCheck.MATCH) != null;
    }

    /** Historical balance only, after a charged comparison against the same sealed recovery. */
    Optional<SlimeworksEnergyPins.FuelReview> reviewSavedFuel(long tick, SlimeworksEnergyFuel.Evidence evidence,
                                                             SlimeworksEnergyFuel.SavedOwner owner) {
        var hold = compareSavedFuel(tick, evidence, owner, SavedCheck.REVIEW);
        return hold == null ? Optional.empty() : Optional.of(hold.recoveredReview);
    }

    private record InterruptedFuel(SlimeworksEnergyPins authority, SlimeworksEnergyRoster roster,
                                   Path directory, String digest) {}

    /** Finishes evidence for an independently saved physical debit, never a permit to consume again. */
    static final class FuelRecovery {
        private enum Gate { OPEN, CHECKING, CLAIMED, CANCELLED }
        private final AtomicReference<Gate> gate = new AtomicReference<>(Gate.OPEN);
        final SlimeworksEnergyPins authority;
        final SlimeworksEnergyRoster roster;
        final Path directory;
        final String digest;
        final SlimeworksEnergyFuel.Evidence prefix;
        final SlimeworksEnergyFuel.Debit debit;

        private FuelRecovery(Watch hold, SlimeworksEnergyFuel.Debit debit) {
            authority = hold.interrupted.authority();
            roster = hold.interrupted.roster();
            directory = hold.interrupted.directory();
            digest = hold.interrupted.digest();
            prefix = hold.recoveredFuel;
            this.debit = debit;
        }

        boolean begin() { return gate.compareAndSet(Gate.OPEN, Gate.CHECKING); }
        boolean claim() { return gate.compareAndSet(Gate.CHECKING, Gate.CLAIMED); }
        private void cancel() { gate.getAndUpdate(g -> g == Gate.CLAIMED ? g : Gate.CANCELLED); }
    }

    /** The receipt and saved owner come from outside the checkpoint set. A
     * restored pre-debit stack or unavailable proof cannot authorize a retry. */
    Optional<FuelRecovery> prepareFuelRecovery(long tick, SlimeworksEnergyFuel.Debit saved,
                                               SlimeworksEnergyFuel.SavedOwner owner) {
        requireOwner();
        if (!recovered || saved == null || owner == null || !charge(tick, tick)
                || !furnaceBudget.tryAcquire(tick)) return Optional.empty();
        var plan = saved.plan();
        var hold = epochs.get(plan.input().epoch());
        if (hold == null || hold.interrupted == null || hold.continuationStopped || hold.comparison != null
                || hold.recovery != null || !(plan.equals(hold.recoveredFuel) || saved.equals(hold.recoveredFuel)))
            return Optional.empty();

        var comparison = new Watch(hold.footprint, null);
        hold.comparison = comparison;
        hold.generator = Position.of(plan.before().nodes().get(plan.input().generator()));
        generators.put(hold.generator, hold);
        try {
            if (!plan.matchesSaved(saved, comparison.guard(owner), owner, () -> !comparison.revoked))
                return Optional.empty();
            hold.recovery = new FuelRecovery(hold, saved);
            return Optional.of(hold.recovery);
        } finally {
            hold.comparison = null;
            if (hold.recovery == null) generators.remove(hold.generator, hold);
        }
    }

    // Immutable worker inputs plus a single atomic gate. No live readers cross the handoff.
    static final class PostedRequest {
        private enum Gate { OPEN, CHECKING, CLAIMED, CANCELLED }
        private final AtomicReference<Gate> gate = new AtomicReference<>(Gate.OPEN);
        final SlimeworksEnergyPins.FuelSnapshot snapshot;
        final UUID operation;
        final long tick;
        final boolean charge;

        private PostedRequest(SlimeworksEnergyPins.FuelSnapshot snapshot, UUID operation, long tick, boolean charge) {
            this.snapshot = snapshot;
            this.operation = operation;
            this.tick = tick;
            this.charge = charge;
        }

        boolean begin() { return gate.compareAndSet(Gate.OPEN, Gate.CHECKING); }
        boolean claim() { return gate.compareAndSet(Gate.CHECKING, Gate.CLAIMED); }
        private void cancel() { gate.getAndUpdate(g -> g == Gate.CLAIMED ? g : Gate.CANCELLED); }
    }

    /** Charge the owner tick separately from the durable component tick, which spans restarts. */
    Optional<PostedRequest> preparePostedTransfer(long ownerTick, long transferTick,
            SlimeworksEnergyFuel.Credit credit, SlimeworksEnergyFuel.SavedOwner owner) {
        var hold = compareSavedFuel(ownerTick, credit, owner, SavedCheck.CONTINUE);
        if (hold == null || hold.recoveredReview.postedBalance() != credit.after() ||
                hold.recoveredReview.reservation() != null || transferTick <= credit.debit().plan().tick())
            return Optional.empty();

        return requestTransfer(hold, credit, transferTick, false);
    }

    Optional<PostedRequest> prepareCapacitorCharge(long ownerTick, SlimeworksEnergyFuel.Credit credit,
                                                  SlimeworksEnergyFuel.SavedOwner owner) {
        var hold = compareSavedFuel(ownerTick, credit, owner, SavedCheck.CONTINUE);
        if (hold == null || hold.recoveredReview.capacitorsCharged()) return Optional.empty();
        var reservation = hold.recoveredReview.reservation();
        if (!SlimeworksEnergyRoster.stationaryCharge(credit, reservation)) return Optional.empty();
        return requestTransfer(hold, credit, reservation.tick(), true);
    }

    private Optional<PostedRequest> requestTransfer(Watch hold, SlimeworksEnergyFuel.Credit credit,
                                                    long transferTick, boolean charge) {
        // Keep the generator and all footprint notifications routed until close.
        // Any refusal or lost acknowledgement requires a fresh locked recovery.
        var plan = credit.debit().plan();
        hold.generator = Position.of(plan.before().nodes().get(plan.input().generator()));
        hold.request = new PostedRequest(snapshot, plan.operation(), transferTick, charge);
        generators.put(hold.generator, hold);
        return Optional.of(hold.request);
    }

    /** Seal the exact input separately, before payment. The owner must preserve this
     * snapshot across a save boundary before requesting a worker debit. */
    boolean stageFurnace(long tick, SlimeworksEnergyFuel.Credit credit, ElectricFurnace.Recipe recipe,
                         ElectricFurnace.Owner owner) {
        requireOwner();
        if (credit == null || recipe == null || !furnaceBudget.tryAcquire(tick)) return false;
        var hold = compareSavedFuel(tick, credit, owner, SavedCheck.CONTINUE);
        if (hold == null || hold.orderStaged || hold.recoveredReview.paidRecipe() != null)
            return false;
        var load = PoweredFurnaceBatch.recoverableConsumer(credit, hold.recoveredReview.reservation());
        if (load == null) return false;
        // Keep both carriers watched from before seal() through the save handoff,
        // even if the owner cannot acknowledge the tile update.
        var plan = credit.debit().plan();
        hold.generator = Position.of(plan.before().nodes().get(plan.input().generator()));
        generators.put(hold.generator, hold);
        hold.orderStaged = true;
        try {
            return owner.seal(load, recipe) && !hold.continuationStopped;
        } catch (RuntimeException unavailable) {
            hold.continuationStopped = true;
            return false;
        }
    }

    /** A paid receipt never authorizes a second edit, including after a fresh recovery. */
    Optional<ElectricFurnace.Request> prepareFurnace(long tick, SlimeworksEnergyFuel.Credit credit,
            ElectricFurnace.Recipe recipe, ElectricFurnace.Owner owner) {
        requireOwner();
        if (credit == null || recipe == null || credit.debit().plan().before().nodes().size() != 2
                || !furnaceBudget.tryAcquire(tick))
            return Optional.empty();
        var hold = compareSavedFuel(tick, credit, owner, SavedCheck.CONTINUE);
        if (hold == null || hold.orderStaged || hold.recoveredReview.paidRecipe() != null) return Optional.empty();
        var load = PoweredFurnaceBatch.recoverableConsumer(credit, hold.recoveredReview.reservation());
        if (load == null) return Optional.empty();
        var plan = credit.debit().plan();
        hold.generator = Position.of(plan.before().nodes().get(plan.input().generator()));
        generators.put(hold.generator, hold);
        var request = new ElectricFurnace.Request(ownerKey, snapshot, credit, load, recipe);
        hold.furnace = request;
        hold.furnaceOwner = owner;
        try {
            if (!hold.continuationStopped && owner.sealed(load, recipe) && request.open()) return Optional.of(request);
        } catch (RuntimeException unavailable) {
            // No worker claim. Keep the component fenced until a fresh recovery.
        }
        request.cancel();
        return Optional.empty();
    }

    boolean deliverFurnace(long tick, SlimeworksEnergyPins.Payment payment) {
        requireOwner();
        if (payment == null || !furnaceBudget.tryAcquire(tick) || !charge(tick, tick)) return false;
        var request = payment.request();
        var hold = epochs.get(request.credit.debit().plan().before().componentEpoch());
        return hold != null && hold.furnace == request && request.deliver(ownerKey, payment, hold.furnaceOwner);
    }

    /** Only a worker-verified paid snapshot can advance the closed batch. Keep its original
     * fence in place, including on idle, cancellation and ambiguous acknowledgements. */
    Optional<PoweredFurnaceBatch.Result> cycleFurnace(long tick, SlimeworksEnergyFuel.Credit credit,
                                                    PoweredFurnaceBatch.Owner live) {
        return cycleFurnace(tick, credit, live, () -> true);
    }

    Optional<PoweredFurnaceBatch.Result> cycleFurnace(long tick, SlimeworksEnergyFuel.Credit credit,
                                                    PoweredFurnaceBatch.Owner live, BooleanSupplier active) {
        requireOwner();
        if (closed || snapshot == null || credit == null || live == null
                || !furnaceBudget.tryAcquire(tick) || !charge(tick, tick)) return Optional.empty();
        var plan = credit.debit().plan();
        var hold = epochs.get(plan.before().componentEpoch());
        if (!plan.before().componentEpoch().equals(snapshot.batchEpoch) || hold == null
                || hold.batchVisit != null || hold.continuationStopped || hold.comparison != null
                || hold.request != null || hold.furnace != null || !credit.equals(hold.recoveredFuel))
            return Optional.empty();
        var batch = PoweredFurnaceBatch.paid(credit, hold.recoveredReview);
        if (batch == null) return Optional.empty();
        hold.generator = Position.of(batch.source());
        generators.put(hold.generator, hold);
        // A retained callback must stay invalid even inside a later visit to this pair.
        var visit = new Object();
        hold.batchVisit = visit;
        var failure = PoweredFurnaceBatch.Result.UNCERTAIN;
        try {
            BooleanSupplier current = () -> Thread.currentThread() == owner
                    && hold.batchVisit == visit && !hold.continuationStopped && !closed && active.getAsBoolean();
            boolean inspect = snapshot.batchProgress == null;
            var result = inspect ? live.inspectExhausted(batch, current)
                    : live.advance(batch, new PoweredFurnaceBatch.Visit(current, batch, snapshot.batchProgress));
            if (inspect && (!batch.exhausted().equals(result) || !current.getAsBoolean()))
                result = PoweredFurnaceBatch.Result.BLOCKED;
            if (!hold.continuationStopped && result != null) {
                if (result.advanced() || result.action() == PoweredFurnaceBatch.Action.IDLE) return Optional.of(result);
                if (result.action() == PoweredFurnaceBatch.Action.BLOCKED) failure = PoweredFurnaceBatch.Result.BLOCKED;
            }
        } catch (RuntimeException uncertain) {
            // Never repeat an uncertain tile update in this session.
        } finally {
            hold.batchVisit = null;
        }
        hold.continuationStopped = true;
        return Optional.of(failure);
    }

    /** Read-only recovery. Never reissue a payment even if the pre-smelt input survived. */
    Optional<ElectricFurnace.Review> reviewFurnace(long tick, SlimeworksEnergyFuel.Credit credit,
                                                 ElectricFurnace.Owner owner) {
        requireOwner();
        if (closed || owner == null || credit == null || snapshot == null
                || !furnaceBudget.tryAcquire(tick)) return Optional.empty();
        var plan = credit.debit().plan();
        var epoch = plan.before().componentEpoch();
        var row = snapshot.reviews.get(epoch);
        if (row == null || row.paidRecipe() == null || !credit.equals(snapshot.receipts.get(epoch)))
            return Optional.empty();
        var load = ElectricFurnace.consumer(credit, row.reservation());
        if (load == null) return Optional.empty();
        var marker = ElectricFurnace.marker(row.operation(), row.paidRecipe(), row.rosterSha256());
        var inspection = new SlimeworksEnergyFuel.SavedOwner() {
            ElectricFurnace.Evidence evidence = ElectricFurnace.Evidence.UNKNOWN;

            @Override public long revision() { return owner.revision(); }

            @Override public SlimeworksEnergyFuel.Debit savedDebit(UUID generator, int slot) {
                return owner.savedDebit(generator, slot);
            }

            @Override public Probe probe(Position position) {
                if (!position.equals(Position.of(load))) return owner.probe(position);
                evidence = owner.inspect(load, row.paidRecipe(), marker);
                return evidence == null || evidence == ElectricFurnace.Evidence.UNKNOWN
                        ? Probe.unknown() : Probe.node(load);
            }
        };
        var matched = compareSavedFuel(tick, credit, inspection, SavedCheck.REVIEW);
        return Optional.of(new ElectricFurnace.Review(row.operation(), load.installation(), row.paidRecipe(),
                row.reservation().consumedUnits(), matched == null ? ElectricFurnace.Evidence.UNKNOWN : inspection.evidence));
    }

    private enum SavedCheck { MATCH, REVIEW, CONTINUE }

    private Watch compareSavedFuel(long tick, SlimeworksEnergyFuel.Evidence evidence,
                                   SlimeworksEnergyFuel.SavedOwner owner, SavedCheck check) {
        requireOwner();
        if (evidence == null || owner == null || !charge(tick, tick)) return null;
        var debit = switch (evidence) {
            case SlimeworksEnergyFuel.Plan ignored -> null;
            case SlimeworksEnergyFuel.Debit recorded -> recorded;
            case SlimeworksEnergyFuel.Credit credit -> credit.debit();
        };
        if (debit == null) return null;
        var plan = debit.plan();
        // A recovered index accepts only the exact stage captured under the
        // checkpoint lock. The original hold stays revoked and occupies its slot.
        Watch hold = recovered ? epochs.get(plan.before().componentEpoch()) : null;
        if (check != SavedCheck.MATCH && (hold == null || hold.recoveredReview == null)) return null;
        // A fresh comparison can confirm historical evidence after an unload.
        // Only a fresh locked recovery can authorize more work on that component.
        if (check == SavedCheck.CONTINUE && hold.continuationStopped) return null;
        Watch watch;
        if (recovered) {
            if (hold == null || hold.recovery != null || hold.batchVisit != null || hold.comparison != null
                    || hold.request != null || hold.furnace != null || !evidence.equals(hold.recoveredFuel)) return null;
            watch = new Watch(hold.footprint, null);
            hold.comparison = watch;
        } else {
            if (epochs.size() >= MAX_RESERVATIONS) return null;
            watch = new Watch(new Footprint(plan.before()), null);
            if (!attach(watch, false)) return null;
        }
        try {
            watch.generator = Position.of(plan.before().nodes().get(plan.input().generator()));
            // A staged or cycling hold already forwards revocation to its comparison.
            // Borrow the route only when empty. Cleanup removes this watch by identity.
            generators.putIfAbsent(watch.generator, watch);
            if (!plan.matchesSaved(debit, watch.guard(owner), owner, () -> !watch.revoked)) return null;
            return hold == null ? watch : hold;
        } finally {
            if (hold == null) {
                discard(watch);
            } else {
                generators.remove(watch.generator, watch);
                hold.comparison = null;
            }
        }
    }

    /** Only a proven pre-worker cancellation can free this component for reuse. */
    boolean cancelFuel(Prepared submission) {
        requireOwner();
        var watch = epochs.get(submission.plan().before().componentEpoch());
        if (watch == null || watch.fuel != submission) return false;
        watch.revoke();
        if (!submission.cancelledBeforeWrite()) return false;
        detach(watch);
        return true;
    }

    boolean watchingFuel() {
        requireOwner();
        return !generators.isEmpty();
    }

    boolean watchingInventories() {
        requireOwner();
        // Active comparisons, staged orders, requests and batches retain a generator route.
        return epochs.size() > recoveryHolds || !generators.isEmpty();
    }

    void inventoryChanged(Position position) {
        requireOwner();
        var watch = members.get(position);
        if (watch == null) return;
        // A fuel-only proposal owns just its input. Transfer discovery, saved comparisons
        // and posted requests depend on the other carriers remaining idle as well.
        if (watch.fuelOnly && !watch.generator.equals(position)) return;
        watch.revoke();
    }

    void fuelChanged(Position source) {
        requireOwner();
        // A temporary comparison may own the generator route. Revoke through
        // the member so its recovery hold also loses permission to continue.
        if (generators.containsKey(source)) inventoryChanged(source);
    }

    Optional<Watch> observe(State before) {
        requireOwner();
        if (closed || epochs.size() >= MAX_RESERVATIONS) return Optional.empty();
        var watch = new Watch(new Footprint(before), null);
        return attach(watch) ? Optional.of(watch) : Optional.empty();
    }

    void discard(Watch watch) {
        requireOwner();
        if (!watch.fenced && watch.reservation == null && epochs.get(watch.footprint.before().componentEpoch()) == watch)
            detach(watch);
    }

    /** Promote in place. A stale handle cannot replace a new watch or bypass a prior notice. */
    Optional<Reservation> schedule(long tick, Ticket ticket, Watch watch) {
        requireOwner();
        if (watch.revoked || watch.reservation != null || ticket.before() != watch.footprint.before()
                || epochs.get(ticket.before().componentEpoch()) != watch || !charge(tick, ticket))
            return Optional.empty();
        watch.reservation = Reservation.scheduled(ticket, ownerKey, watch.footprint);
        return Optional.of(watch.reservation);
    }

    /** Direct scheduling charges even conflicting attempts before building a footprint. */
    Optional<Reservation> schedule(long tick, Ticket ticket) {
        requireOwner();
        if (!charge(tick, ticket)) return Optional.empty();
        var footprint = new Footprint(ticket.before());
        var reservation = Reservation.scheduled(ticket, ownerKey, footprint);
        return attach(new Watch(footprint, reservation)) ? Optional.of(reservation) : Optional.empty();
    }

    private boolean charge(long tick, Ticket ticket) {
        return charge(tick, ticket.pending().pending().tick());
    }

    private boolean charge(long tick, long proposedTick) {
        if (closed || tick < 0 || tick < lastTick) return false;
        if (tick > lastTick) {
            lastTick = tick;
            attempts = 0;
        }
        if (tick != proposedTick || attempts >= MAX_ATTEMPTS_PER_TICK) return false;
        attempts++;
        return true;
    }

    /** Only the original index can recheck a scheduled reservation after the worker returns. */
    boolean recheck(Reservation reservation, UUID epoch, Reader reader) {
        requireOwner();
        var watch = tracking(reservation);
        return watch != null && reservation.revalidate(epoch, watch.guard(reader), ownerKey, () -> true);
    }

    /** Low-level fixture path for reservations already persisted without scheduling. */
    boolean admit(Reservation reservation, UUID epoch, Reader reader) {
        requireOwner();
        if (tracking(reservation) != null) return false;
        boolean verified = false;
        try {
            var watch = new Watch(reservation.footprint(), reservation);
            verified = reservation.revalidate(epoch, watch.guard(reader), null, () -> attach(watch));
            return verified;
        } finally {
            if (!verified) cancel(reservation);
        }
    }

    private boolean attach(Watch watch) {
        return attach(watch, true);
    }

    // Historical diagnostics must yield to live work without revoking it.
    private boolean attach(Watch watch, boolean revokeConflicts) {
        if (closed) return false;
        var state = watch.footprint.before();
        // Check the entire proposal before inserting any keys. Two components can
        // share empty faces, but no node can occupy another component's boundary.
        boolean conflict = conflicts(epochs.get(state.componentEpoch()), revokeConflicts);
        for (var node : state.nodes().values()) {
            conflict |= conflicts(installations.get(node.installation()), revokeConflicts);
            for (var existing : blocks.getOrDefault(Position.of(node), Set.of()))
                conflict |= conflicts(existing, revokeConflicts);
        }
        if (conflict || epochs.size() >= MAX_RESERVATIONS) return false;

        epochs.put(state.componentEpoch(), watch);
        for (var node : state.nodes().values()) {
            installations.put(node.installation(), watch);
            members.put(Position.of(node), watch);
        }
        add(worlds, watch.footprint.world(), watch);
        for (var chunk : watch.footprint.chunks()) add(chunks, chunk, watch);
        for (var block : watch.footprint.blocks()) add(blocks, block, watch);
        return true;
    }

    private static boolean conflicts(Watch existing, boolean revoke) {
        if (existing == null) return false;
        if (revoke) existing.revoke();
        return true;
    }

    void blockChanged(Position position) {
        requireOwner();
        for (var r : blocks.getOrDefault(position, Set.of())) r.revoke();
    }

    /** Never truncate a blast at the budget or materialize an unbounded list of positions. */
    <T> void explosion(UUID world, List<T> affected, Function<T, Position> position) {
        requireOwner();
        if (!worlds.containsKey(world)) return;
        if (affected.size() > MAX_EXPLOSION_BLOCKS) {
            worldUnavailable(world);
            return;
        }
        for (T block : affected) {
            Position target = block == null ? null : position.apply(block);
            if (target == null || !world.equals(target.world())) {
                worldUnavailable(world);
                return;
            }
            blockChanged(target);
        }
    }

    /** Paper reports motion for moved blocks, but empty retracts can report the piston facing. */
    <T> void piston(Position base, boolean retract, int dx, int dy, int dz,
                    List<T> affected, Function<T, Position> position) {
        requireOwner();
        UUID world = base.world();
        if (!worlds.containsKey(world)) return;
        if (Math.abs((long) dx) + Math.abs((long) dy) + Math.abs((long) dz) != 1 ||
                affected.size() > MAX_PISTON_BLOCKS) {
            worldUnavailable(world);
            return;
        }

        blockChanged(base);
        // Empty retractions have no moved block to disambiguate the two possible head positions.
        if (!retract || affected.isEmpty()) blockChanged(offset(base, dx, dy, dz));
        if (retract) blockChanged(offset(base, -dx, -dy, -dz));
        for (T block : affected) {
            Position from = block == null ? null : position.apply(block);
            if (from == null || !world.equals(from.world())) {
                worldUnavailable(world);
                return;
            }
            blockChanged(from);
            // The event list can include broken blocks and off-axis slime attachments.
            blockChanged(offset(from, dx, dy, dz));
        }
    }

    private static Position offset(Position p, int dx, int dy, int dz) {
        return new Position(p.world(), p.x() + dx, p.y() + dy, p.z() + dz);
    }

    void chunkUnavailable(UUID world, int x, int z) {
        requireOwner();
        for (var r : chunks.getOrDefault(new Chunk(world, x, z), Set.of())) r.revoke();
    }

    void worldUnavailable(UUID world) {
        requireOwner();
        for (var r : worlds.getOrDefault(world, Set.of())) r.revoke();
    }

    /** Retain the original footprint for all admissions until this index closes. */
    void fence(Reservation reservation) {
        requireOwner();
        var watch = tracking(reservation);
        if (watch == null) return; // A reentrant shutdown may already have closed the index.
        watch.fenced = true;
        watch.revoke();
    }

    /** Keep the watch until an in-flight pending write returns. Publication still requires reconciliation. */
    boolean cancel(Reservation reservation) {
        requireOwner();
        var watch = tracking(reservation);
        if (watch == null || watch.fenced || !reservation.invalidate() || reservation.writingPending()) return false;
        detach(watch);
        return true;
    }

    /**
     * The ledger has already advanced. The owner still exposes the original generation
     * until acknowledgement, so compare its live carriers against the reserved inputs.
     * A mismatch can only veto release. Never undo or replay the durable transfer.
     */
    boolean complete(Receipt receipt, Supplier<UUID> liveEpoch, Reader reader) {
        requireOwner();
        var reservation = receipt.reservation();
        var watch = tracking(reservation);
        if (watch == null || watch.fenced || watch.revoked || reservation.notice() != Reservation.Notice.NONE)
            return false;

        // Claim the only release attempt before calling out. Even a recursive completion
        // with a different reader must not detach the watch during this observation.
        watch.fenced = true;
        var ticket = receipt.ticket();
        var epoch = ticket.before().componentEpoch();
        boolean released = false;
        try {
            if (!epoch.equals(liveEpoch.get()) || watch.revoked) return false;
            if (!SlimeworksEnergyTickJournal.stillCurrent(ticket.pending(), ticket, watch.guard(reader))
                    || watch.revoked) return false;
            if (!epoch.equals(liveEpoch.get()) || watch.revoked
                    || reservation.notice() != Reservation.Notice.NONE) return false;
            detach(watch);
            released = true;
            return true;
        } finally {
            if (!released) watch.revoke();
        }
    }

    private Watch tracking(Reservation r) {
        var watch = epochs.get(r.before().componentEpoch());
        return watch != null && watch.reservation == r ? watch : null;
    }

    private void detach(Watch r) {
        if (r.generator != null) generators.remove(r.generator, r);
        epochs.remove(r.footprint.before().componentEpoch(), r);
        for (var node : r.footprint.before().nodes().values()) {
            installations.remove(node.installation(), r);
            members.remove(Position.of(node), r);
        }
        remove(worlds, r.footprint.world(), r);
        for (var chunk : r.footprint.chunks()) remove(chunks, chunk, r);
        for (var block : r.footprint.blocks()) remove(blocks, block, r);
    }

    private static <K> void add(Map<K, Set<Watch>> map, K key, Watch r) {
        map.computeIfAbsent(key, ignored -> new HashSet<>()).add(r);
    }

    private static <K> void remove(Map<K, Set<Watch>> map, K key, Watch r) {
        var bucket = map.get(key);
        bucket.remove(r);
        if (bucket.isEmpty()) map.remove(key);
    }

    void requireOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Wrong energy index thread");
    }

    @Override public void close() {
        requireOwner();
        closed = true;
        for (var r : epochs.values()) r.revoke();
        generators.clear();
        epochs.clear();
        recoveryHolds = 0;
        installations.clear();
        members.clear();
        worlds.clear();
        chunks.clear();
        blocks.clear();
    }
}
