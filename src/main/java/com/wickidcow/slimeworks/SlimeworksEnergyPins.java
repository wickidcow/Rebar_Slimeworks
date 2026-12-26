package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Inactive, storage-worker-only authority for one quiescent checkpoint set.
 * Use a private trusted directory independent of the checkpoints. The digest
 * detects mismatches, not a coordinated restore of both files.
 */
record SlimeworksEnergyPins(Path directory, Thread owner) {
    // Explicit offline callers have exclusive control and no live watch.
    private static final BooleanSupplier OFFLINE = () -> true;
    private static final Set<Path> OPEN = ConcurrentHashMap.newKeySet();
    private static final HexFormat HEX = HexFormat.of();

    SlimeworksEnergyPins {
        directory = directory.toAbsolutePath();
        Objects.requireNonNull(owner);
    }

    // Only explicit first provisioning may create a directory or marker.
    SlimeworksEnergyRoster provision(List<State> owners) throws IOException {
        requireWorker();
        var prepared = SlimeworksEnergyRoster.prepare(owners);
        Files.createDirectory(directory);
        forceDirectory(directory.getParent());
        Files.createFile(directory.resolve("owners.lock"));
        return locked(root -> publish(root, prepared.install(root.resolve("next.swr"))));
    }

    SlimeworksEnergyRoster current() throws IOException {
        return locked(root -> {
            var current = readPin(root);
            current.read();
            return current;
        });
    }

    // Inspect only declared carriers and their immediate faces, even when a
    // reader reports an unexpected connection beyond the protected footprint.
    private static SlimeworksEnergyTopology.Reader restricted(SlimeworksEnergyFuel.SavedOwner owner,
            Set<SlimeworksEnergyTopology.Position> sites) {
        return new SlimeworksEnergyTopology.Reader() {
            @Override public long revision() { return owner.revision(); }

            @Override public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position pos) {
                var found = owner.probe(pos);
                if (!sites.contains(pos) && found.presence() != SlimeworksEnergyTopology.Presence.EMPTY)
                    return SlimeworksEnergyTopology.Probe.unknown();
                return found;
            }
        };
    }

    enum FurnaceRestart { REPAIR, DELIVERED, EXHAUSTED }

    /** Read-only startup evidence. Never a payment or a writer claim. */
    static final class FurnaceHold {
        private final SlimeworksEnergyPins authority;
        private final Path checkpoints;
        private final String digest;
        private final SlimeworksEnergyFuel.Credit receipt;
        private final Set<SlimeworksEnergyTopology.Position> sites;
        private final Path proof;
        private final SlimeworksEnergyNetwork.Node load;
        final ElectricFurnace.Recipe recipe;
        final SlimeworksEnergyRoster expectedPayment;
        final PoweredFurnaceBatch output;
        private final byte[] priorClaim;

        boolean inspectOnly() { return priorClaim != null; }

        private FurnaceHold(SlimeworksEnergyPins authority, Path checkpoints, String digest,
                            SlimeworksEnergyFuel.Credit receipt, Path proof, SlimeworksEnergyNetwork.Node load,
                            ElectricFurnace.Recipe recipe, SlimeworksEnergyRoster expectedPayment,
                            PoweredFurnaceBatch output, byte[] priorClaim) {
            this.output = output;
            this.priorClaim = priorClaim;
            this.expectedPayment = expectedPayment;
            this.proof = proof;
            this.load = load;
            this.recipe = recipe;
            this.authority = authority;
            this.checkpoints = checkpoints;
            this.digest = digest;
            this.receipt = receipt;
            sites = receipt.debit().plan().before().nodes().values().stream()
                    .map(SlimeworksEnergyTopology.Position::of).collect(Collectors.toUnmodifiableSet());
        }

        // Worker only. A crash between declaration and sealing leaves the pair blocked.
        void declare(ElectricFurnace.Recipe selected) throws IOException {
            if (recipe != null || selected == null) throw new IOException("Invalid order declaration");
            authority.locked(root -> {
                var current = readPin(root);
                if (!digest.equals(current.sha256()) || !Files.notExists(proof, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Furnace reservation changed");
                current.read();
                SlimeworksEnergyFurnaceProof.declare(root, proof, receipt.debit().plan().operation(), selected, digest);
                return null;
            });
        }

        // Called on the worker under the authority and checkpoint locks, just
        // before publication. Do not reopen the ledgers or wait for the owner.
        boolean permitsRepair(Path proofs) {
            if (expectedPayment == null) return true;
            try {
                var plan = receipt.debit().plan();
                var root = authority.directory.toRealPath();
                if (!proof.equals(SlimeworksEnergyFurnaceProof.file(proofs, root, checkpoints, plan.operation())))
                    return false;
                requireUnclaimed(root, checkpoints, plan.before().componentEpoch());
                verifyDeclaration(root);
                return true;
            } catch (IOException unavailable) {
                return false;
            }
        }

        private void verifyDeclaration(Path root) throws IOException {
            var plan = receipt.debit().plan();
            var image = SlimeworksEnergyFurnaceProof.readDeclared(root, proof, plan.operation(), recipe, digest);
            var original = new SlimeworksEnergyRoster(root.resolve("owners.swr"), digest);
            original.readPredecessor(image);
        }

        private void verifyBatch(Path root, SlimeworksEnergyRoster current, ElectricFurnace.Recipe paid)
                throws IOException {
            if (recipe != null && recipe != paid) throw new IOException("Changed furnace recipe");
            if (expectedPayment == null) return;
            if (!expectedPayment.equals(current)) throw new IOException("Changed furnace payment");
            verifyDeclaration(root);
            if (inspectOnly() && !java.util.Arrays.equals(priorClaim,
                    existingClaim(root, checkpoints, receipt, current)))
                throw new IOException("Changed exhausted furnace claim");
        }

        boolean matchesOutput(SlimeworksEnergyFuel.Credit saved, Supplier<String> chunkPin,
                              PoweredFurnaceBatch.Owner physical) {
            if (Thread.currentThread() != authority.owner || output == null || !receipt.equals(saved)
                    || chunkPin == null || physical == null || !digest.equals(chunkPin.get())) return false;
            BooleanSupplier current = () -> Thread.currentThread() == authority.owner && digest.equals(chunkPin.get());
            var expected = inspectOnly() ? output.exhausted() : output.next(1, 1, 0);
            if (expected.action() != PoweredFurnaceBatch.Action.IDLE) return false;
            var observed = inspectOnly() ? physical.inspectExhausted(output, current)
                    : physical.inspectDelivered(output, current);
            return expected.equals(observed) && current.getAsBoolean();
        }

        boolean accepts(ElectricFurnace.SavedOrder order) {
            return output == null && digest.equals(order.reservation) && receipt.equals(order.credit)
                    && (recipe == null || recipe == order.recipe);
        }

        boolean belongsTo(SlimeworksEnergyPins pins, Path directory) {
            return authority.equals(pins) && checkpoints.equals(directory.toAbsolutePath());
        }

        boolean matches(SlimeworksEnergyFuel.Credit saved, Supplier<String> chunkPin,
                        SlimeworksEnergyFuel.SavedOwner physical) {
            if (Thread.currentThread() != authority.owner || output != null || !receipt.equals(saved)
                    || chunkPin == null || physical == null) return false;
            var debit = receipt.debit();
            return debit.plan().matchesSaved(debit, restricted(physical, sites), physical,
                    () -> digest.equals(chunkPin.get()) && (recipe == null
                            || physical instanceof ElectricFurnace.Owner furnace && furnace.sealed(load, recipe)));
        }
    }

    // The owner retained this epoch and digest at reservation. Reconstruct neither
    // from the world nor from the current pin. No admission for a staged transition.
    FurnaceHold furnaceHold(Path checkpoints, UUID epoch, String expectedDigest, Path proofs,
                            ElectricFurnace.Recipe expectedRecipe) throws IOException {
        return locked(root -> {
            var current = readPin(root);
            if (!current.sha256().equals(expectedDigest)) throw new IOException("Unexpected furnace pin");
            var entries = current.read();
            var target = entries.stream().filter(entry -> entry.epoch().equals(epoch)).findFirst()
                    .orElseThrow(() -> new IOException("Unknown furnace component"));
            if (target.allocation() == null || target.allocation().settled())
                throw new IOException("Expected an unpaid furnace reservation");
            var recovered = SlimeworksEnergyStore.quarantineComponents(checkpoints, current);
            SlimeworksEnergyIndex.verifyIndependentOwners(recovered.stream()
                    .map(component -> component.footprint().before()).toList());
            for (var component : recovered) {
                if (!(component.fuel() instanceof SlimeworksEnergyFuel.Credit credit)) continue;
                var plan = credit.debit().plan();
                if (!plan.before().componentEpoch().equals(epoch)) continue;
                var load = ElectricFurnace.consumer(credit, target.verifyPosting(credit));
                var source = plan.before().nodes().get(plan.input().generator());
                if (load == null || !PoweredFurnaceBatch.pair(credit, source, load)) break;
                var proof = SlimeworksEnergyFurnaceProof.file(proofs, root, checkpoints, plan.operation());
                if (!Files.notExists(proof, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Furnace payment already attempted");
                SlimeworksEnergyFurnaceProof.verifyIntent(root, proof, plan.operation(), expectedRecipe, expectedDigest);
                return new FurnaceHold(this, checkpoints.toAbsolutePath(), expectedDigest, credit,
                        proof, load, expectedRecipe, null, null, null);
            }
            throw new IOException("Missing furnace pair or sealed reservation");
        });
    }

    private static void requireUnclaimed(Path root, Path checkpoints, UUID epoch) throws IOException {
        if (!Files.notExists(SlimeworksEnergyFurnaceClaim.file(root, epoch), LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(SlimeworksEnergyFurnaceClaim.file(checkpoints, epoch), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Furnace repair already claimed");
    }

    // Read-only comparison before enrollment. Never publish a pin or manufacture
    // a missing stage here. A lost reply can leave a clean, already paid roster.
    FurnaceHold furnaceRepairHold(Path checkpoints, UUID epoch, String digest, Path proofs,
                                  ElectricFurnace.Recipe recipe, List<SlimeworksEnergyFuel.Evidence> receipts)
            throws IOException {
        return paidFurnaceHold(checkpoints, epoch, digest, proofs, recipe, receipts, FurnaceRestart.REPAIR);
    }

    private static byte[] existingClaim(Path root, Path checkpoints, SlimeworksEnergyFuel.Credit credit,
                                        SlimeworksEnergyRoster paid) throws IOException {
        var plan = credit.debit().plan();
        var epoch = plan.before().componentEpoch();
        return SlimeworksEnergyFurnaceClaim.verified(SlimeworksEnergyFurnaceClaim.file(root, epoch),
                SlimeworksEnergyFurnaceClaim.file(checkpoints, epoch), epoch, plan.operation(), paid.sha256());
    }

    // The caller supplies the expected phase independently of the files and tiles.
    FurnaceHold paidFurnaceHold(Path checkpoints, UUID epoch, String digest, Path proofs,
                                ElectricFurnace.Recipe recipe, List<SlimeworksEnergyFuel.Evidence> receipts,
                                FurnaceRestart phase) throws IOException {
        requireWorker();
        if (phase == null || receipts == null || receipts.size() > SlimeworksEnergyIndex.MAX_RESERVATIONS)
            throw new IOException("Missing restart phase or invalid fuel evidence");
        var observed = observations(receipts);
        if (recipe == null || !(observed.get(epoch) instanceof SlimeworksEnergyFuel.Credit credit))
            throw new IOException("Missing furnace repair expectation");
        var plan = credit.debit().plan();
        var operation = plan.operation();
        uniqueCredit(observed, operation);
        // Routing hints only. locked() checks the selected layout again.
        var layout = !Files.notExists(directory.resolve("next.pin"), LinkOption.NOFOLLOW_LINKS)
                ? Layout.PINNED_UPDATE
                : Files.notExists(directory.resolve("next.swr"), LinkOption.NOFOLLOW_LINKS)
                        ? Layout.CLEAN : Layout.UNPINNED_PAYMENT;
        if (phase != FurnaceRestart.REPAIR && layout != Layout.CLEAN)
            throw new IOException("Output requires an active payment");
        return locked(layout, root -> {
            var active = readPin(root);
            var reserved = new SlimeworksEnergyRoster(active.file(), digest);
            var proof = SlimeworksEnergyFurnaceProof.file(proofs, root, checkpoints, operation);
            var image = SlimeworksEnergyFurnaceProof.readDeclared(root, proof, operation, recipe, digest);
            var paid = SlimeworksEnergyRoster.expectedPayment(active.file(),
                    reserved.readPredecessor(image), epoch, recipe);
            if (!active.equals(layout == Layout.CLEAN ? paid : reserved))
                throw new IOException("Unexpected furnace recovery pin");
            if (layout == Layout.PINNED_UPDATE && !paid.equals(readPin(root, root.resolve("next.pin"))))
                throw new IOException("Different proposed payment");
            var stage = root.resolve("next.swr");
            var candidate = paid;
            if (!Files.notExists(stage, LinkOption.NOFOLLOW_LINKS)) {
                reserved.read();
                candidate = new SlimeworksEnergyRoster(stage, paid.sha256());
            } else if (layout == Layout.UNPINNED_PAYMENT) {
                throw new IOException("Missing staged payment");
            }
            return SlimeworksEnergyStore.withFuelReceipts(checkpoints, candidate, observed,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                var load = PoweredFurnaceBatch.recoverableConsumer(credit, reservations.get(epoch));
                if (load == null) throw new IOException("Invalid furnace repair");
                byte[] prior = null;
                if (phase == FurnaceRestart.EXHAUSTED) prior = existingClaim(root, checkpoints, credit, paid);
                else requireUnclaimed(root, checkpoints, epoch);
                var output = phase == FurnaceRestart.REPAIR ? null : new PoweredFurnaceBatch(credit,
                        plan.before().nodes().get(plan.input().generator()), load, recipe,
                        ElectricFurnace.marker(operation, recipe, paid.sha256()));
                return new FurnaceHold(this, checkpoints.toAbsolutePath(), digest, credit, proof, load, recipe,
                        paid, output, prior);
            });
        });
    }

    /** Startup denial only. Withhold all payment and writable state, even after
     * the saved world independently corroborates the expected operation. */
    static final class StationaryHold {
        private final String digest;
        private final SlimeworksEnergyFuel.Credit receipt;
        private final Set<SlimeworksEnergyTopology.Position> sites;
        private final Set<SlimeworksEnergyStore.Chunk> chunks;

        private StationaryHold(String digest, SlimeworksEnergyFuel.Credit receipt) throws IOException {
            this.digest = digest;
            this.receipt = receipt;
            sites = SlimeworksEnergyTopology.stationaryDeclaration(receipt.debit().plan());
            if (sites.isEmpty()) throw new IOException("Invalid stationary protection footprint");
            // Only the occupied chunks persist charge evidence. Empty boundary probes do not.
            chunks = sites.stream().map(site -> new SlimeworksEnergyStore.Chunk(
                    site.world(), site.x() >> 4, site.z() >> 4)).collect(Collectors.toUnmodifiableSet());
        }

        // A matching chunk can still contain stale tiles. Bracket the physical
        // review with pin reads and never expand discovery past the declared sites.
        boolean matchesPhysical(Set<SlimeworksEnergyTopology.Position> declared, String savedPin,
                                SlimeworksEnergyFuel.Credit saved, Function<SlimeworksEnergyStore.Chunk, String> readPin,
                                SlimeworksEnergyFuel.SavedOwner owner) {
            if (owner == null || !matches(declared, savedPin, saved, readPin)) return false;
            var bounded = restricted(owner, sites);
            var debit = receipt.debit();
            return debit.plan().matchesSaved(debit, bounded, owner, () -> true)
                    && matches(declared, savedPin, saved, readPin);
        }

        boolean matches(Set<SlimeworksEnergyTopology.Position> declared, String savedPin,
                        SlimeworksEnergyFuel.Credit saved, Function<SlimeworksEnergyStore.Chunk, String> readPin) {
            if (!sites.equals(declared) || !digest.equals(savedPin) || !receipt.equals(saved)) return false;
            try {
                for (var chunk : chunks) {
                    if (!digest.equals(readPin.apply(chunk))) return false;
                }
                return true;
            } catch (RuntimeException unavailable) {
                return false;
            }
        }
    }

    // Keep the independently declared addresses protected throughout this read.
    // Supply the digest retained at acknowledgement. Never infer it from the store.
    StationaryHold stationaryHold(Path checkpoints, String expectedDigest) throws IOException {
        return locked(root -> {
            var current = readPin(root);
            if (!current.sha256().equals(expectedDigest)) throw new IOException("Unexpected stationary pin");
            var entries = current.read();
            if (entries.size() != 1 || entries.getFirst().allocation() == null
                    || !entries.getFirst().allocation().charged())
                throw new IOException("Expected one settled stationary network");
            // Recheck both receipt copies and replay the allocation under component locks.
            var recovered = SlimeworksEnergyStore.quarantineComponents(checkpoints, current);
            if (recovered.size() != 1 || !(recovered.getFirst().fuel() instanceof SlimeworksEnergyFuel.Credit credit))
                throw new IOException("Missing stationary fuel receipt");
            return new StationaryHold(expectedDigest, credit);
        });
    }

    SlimeworksEnergyIndex recover(Path checkpoints) throws IOException {
        return locked(root -> SlimeworksEnergyIndex.recoverQuarantined(checkpoints, readPin(root), owner, this));
    }

    /** Append only the missing evidence. The resulting credit remains isolated
     * until the separate sealing and posting checks have run. */
    SlimeworksEnergyFuel.Credit finishFuelRecovery(SlimeworksEnergyIndex.FuelRecovery request)
            throws IOException {
        requireWorker();
        if (request == null || request.authority != this || !request.begin())
            throw new IOException("Wrong or spent fuel recovery request");
        return locked(root -> {
            if (!request.roster.equals(readPin(root))) throw new IOException("Stale fuel recovery pin");
            return SlimeworksEnergyStore.finishSavedFuel(request);
        });
    }

    // A stale caller cannot advance even a disjoint component. Never infer
    // authorization to add, retire or move owners from updated snapshots.
    SlimeworksEnergyRoster advance(SlimeworksEnergyRoster expected, Path checkpoints, List<State> owners)
            throws IOException {
        return locked(root -> {
            var current = readPin(root);
            if (!current.equals(expected)) throw new IOException("Stale energy roster pin");
            var entries = current.read();
            var snapshot = checkedAdvance(entries, owners);
            return SlimeworksEnergyStore.advancePinnedOwners(checkpoints, current, snapshot,
                    () -> install(root, snapshot));
        });
    }

    // Even after owners.swr was replaced, verify checkpoint history against the
    // original pin. Matching the proposed final balances alone cannot prove it.
    SlimeworksEnergyRoster finishInterruptedAdvance(SlimeworksEnergyRoster expected, Path checkpoints,
            List<State> owners, byte[] predecessor) throws IOException {
        return finishInterrupted(expected, OFFLINE, (candidate, finish) -> {
            var entries = expected.readPredecessor(predecessor);
            var snapshot = checkedAdvance(entries, owners);
            candidate.verifyAdvance(snapshot);
            return SlimeworksEnergyStore.finishPinnedAdvance(checkpoints, expected, predecessor, snapshot, finish);
        });
    }

    private static List<State> checkedAdvance(List<SlimeworksEnergyRoster.Entry> entries, List<State> owners)
            throws IOException {
        var snapshot = SlimeworksEnergyRoster.orderedOwners(owners);
        if (snapshot.size() != entries.size()) throw new IOException("Changed energy owner count");
        boolean advanced = false;
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            var state = snapshot.get(i);
            entry.verify(state);
            advanced |= state.storeRevision() > entry.floor();
        }
        if (!advanced) throw new IOException("Energy revision floors did not advance");
        return snapshot;
    }

    // Explicit offline operation. Supply independent durable receipts, never
    // the result of inspecting the same checkpoint set during recovery.
    SlimeworksEnergyRoster sealFuel(SlimeworksEnergyRoster expected, Path checkpoints,
                                    List<SlimeworksEnergyFuel.Evidence> receipts) throws IOException {
        return locked(root -> {
            var current = readPin(root);
            if (!current.equals(expected)) throw new IOException("Stale energy roster pin");
            var observed = observations(receipts);
            return SlimeworksEnergyStore.withFuelReceipts(checkpoints, current, observed,
                    (entries, digests, states, reservations) ->
                    publish(root, SlimeworksEnergyRoster.sealFuel(root.resolve("next.swr"), entries, digests)));
        });
    }

    private static SlimeworksEnergyFuel.Debit debitOf(SlimeworksEnergyFuel.Evidence receipt) throws IOException {
        return switch (receipt) {
            case SlimeworksEnergyFuel.Debit d -> d;
            case SlimeworksEnergyFuel.Credit c -> c.debit();
            case null, default -> throw new IOException("Expected recorded fuel debit or credit");
        };
    }

    private static Map<UUID, SlimeworksEnergyFuel.Evidence> observations(List<SlimeworksEnergyFuel.Evidence> receipts)
            throws IOException {
        var observed = new HashMap<UUID, SlimeworksEnergyFuel.Evidence>();
        for (var receipt : receipts) {
            var debit = debitOf(receipt);
            if (observed.size() >= SlimeworksEnergyIndex.MAX_RESERVATIONS
                    || observed.put(debit.plan().before().componentEpoch(), receipt) != null)
                throw new IOException("Duplicate or excessive fuel owners");
        }
        if (observed.isEmpty() || observed.size() != receipts.size()) throw new IOException("Missing fuel receipts");
        return observed;
    }

    private static void requireSealed(List<SlimeworksEnergyRoster.Entry> entries, Map<UUID, String> digests)
            throws IOException {
        for (var entry : entries) {
            if (!Objects.equals(entry.fuelDigest(), digests.get(entry.epoch())))
                throw new IOException("Unsealed or changed fuel receipt");
        }
    }

    /** Offline CAS for one independently confirmed operation. The component remains quarantined. */
    SlimeworksEnergyRoster postCredit(SlimeworksEnergyRoster expected, Path checkpoints,
                                      List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation) throws IOException {
        return locked(root -> {
            var current = readPin(root);
            if (!current.equals(expected)) throw new IOException("Stale energy roster pin");
            var observed = observations(receipts);
            return SlimeworksEnergyStore.withFuelReceipts(checkpoints, current, observed,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                var target = uniqueCredit(observed, operation);
                return publish(root, SlimeworksEnergyRoster.postCredit(root.resolve("next.swr"), entries, target));
            });
        });
    }

    /** Offline worker only. Record a pending allocation, never an output or settlement. */
    SlimeworksEnergyRoster reservePostedTransfer(SlimeworksEnergyIndex.PostedRequest request) throws IOException {
        return publishTransfer(request, false);
    }

    SlimeworksEnergyRoster chargeCapacitors(SlimeworksEnergyIndex.PostedRequest request) throws IOException {
        return publishTransfer(request, true);
    }

    private SlimeworksEnergyRoster publishTransfer(SlimeworksEnergyIndex.PostedRequest request, boolean charge)
            throws IOException {
        requireWorker();
        if (request.charge != charge) throw new IOException("Wrong transfer stage");
        var snapshot = request.snapshot;
        if (!equals(snapshot.authority) || !request.begin()) throw new IOException("Invalid transfer request");
        return locked(root -> {
            var current = readPin(root);
            if (!current.equals(snapshot.pin)) throw new IOException("Stale posted energy pin");
            return SlimeworksEnergyStore.withFuelReceipts(snapshot.checkpoints, current, snapshot.receipts,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                var credit = uniqueCredit(snapshot.receipts, request.operation);
                var epoch = credit.debit().plan().before().componentEpoch();
                if (charge && !SlimeworksEnergyRoster.stationaryCharge(credit, reservations.get(epoch)))
                    throw new IOException("Expected a stationary capacitor reservation");
                var prepared = charge ? SlimeworksEnergyRoster.chargeCapacitors(entries, epoch)
                        : SlimeworksEnergyRoster.reservePosted(entries, credit, request.tick);
                // A late notice cannot retract a disk write. The reservation stays frozen either way.
                if (!request.claim()) throw new IOException("Revoked transfer request");
                return publish(root, prepared.install(root.resolve("next.swr")));
            });
        });
    }

    /** Issued only after the SWR v6 debit and pin have been forced and read back. */
    static final class Payment {
        private final ElectricFurnace.Request request;
        private final SlimeworksEnergyRoster pin;
        private final long units;

        private Payment(ElectricFurnace.Request request, SlimeworksEnergyRoster pin, long units) {
            this.request = request;
            this.pin = pin;
            this.units = units;
        }

        ElectricFurnace.Request request() { return request; }
        SlimeworksEnergyRoster pin() { return pin; }
        long units() { return units; }
    }

    Payment debitFurnace(ElectricFurnace.Request request, Path proofs) throws IOException {
        return debitFurnace(request, proofs, null);
    }

    Payment debitFurnace(ElectricFurnace.Request request, Path proofs, FurnaceHold order) throws IOException {
        requireWorker();
        var snapshot = request.snapshot;
        if (!equals(snapshot.authority) || !request.begin()) throw new IOException("Invalid furnace request");
        return locked(root -> {
            var current = readPin(root);
            if (!current.equals(snapshot.pin)) throw new IOException("Stale machine reservation");
            return SlimeworksEnergyStore.withFuelReceipts(snapshot.checkpoints, current, snapshot.receipts,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                var plan = request.credit.debit().plan();
                var epoch = plan.before().componentEpoch();
                var credit = uniqueCredit(snapshot.receipts, plan.operation());
                var intent = reservations.get(epoch);
                if (!credit.equals(request.credit)
                        || !request.load.equals(PoweredFurnaceBatch.recoverableConsumer(credit, intent))
                        || intent.consumedUnits() != request.step.energyDebit())
                    throw new IOException("Furnace does not own this allocation");
                var prepared = SlimeworksEnergyRoster.payFurnace(entries, epoch, request.recipe);
                var proof = SlimeworksEnergyFurnaceProof.file(proofs, root, snapshot.checkpoints, plan.operation());
                if (order != null && (order.expectedPayment != null || !order.belongsTo(this, snapshot.checkpoints)
                        || !order.proof.equals(proof)
                        || !order.receipt.equals(credit) || order.recipe != request.recipe
                        || !order.digest.equals(current.sha256())))
                    throw new IOException("Order does not match furnace payment");
                SlimeworksEnergyFurnaceProof.verifyIntent(root, proof, plan.operation(),
                        order == null ? null : order.recipe, current.sha256());
                var image = current.reservationImage(entries);
                if (!request.commit()) throw new IOException("Furnace request revoked");
                SlimeworksEnergyFurnaceProof.retain(proof, plan.operation(), request.recipe, image, order != null);
                if (!current.equals(readPin(root))) throw new IOException("Reservation changed during proof write");
                current.read();
                var pin = publish(root, prepared.install(root.resolve("next.swr")));
                return new Payment(request, pin, intent.consumedUnits());
            });
        });
    }

    private static SlimeworksEnergyFuel.Credit uniqueCredit(Map<UUID, SlimeworksEnergyFuel.Evidence> observed,
                                                              UUID operation) throws IOException {
        SlimeworksEnergyFuel.Credit target = null;
        for (var receipt : observed.values()) {
            if (!debitOf(receipt).plan().operation().equals(operation)) continue;
            if (target != null || !(receipt instanceof SlimeworksEnergyFuel.Credit credit))
                throw new IOException("Ambiguous operation or missing credit");
            target = credit;
        }
        if (target == null) throw new IOException("Unknown generator credit");
        return target;
    }

    /**
     * Finish an interrupted first or additional seal using a separately retained
     * pre-seal roster image. Never derive the predecessor from the proposed files.
     */
    SlimeworksEnergyRoster finishInterruptedSeal(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, byte[] predecessor) throws IOException {
        return finishInterrupted(expected, checkpoints, receipts, OFFLINE,
                (entries, digests, observed, reservations) -> expected.verifySeal(predecessor, entries, digests));
    }

    /**
     * Explicit offline completion with a complete staged pin, before or after the roster move.
     * Require the independently retained pre-post pin, operation and complete receipts.
     * Never replay a debit, create a balance or release any component.
     */
    SlimeworksEnergyRoster finishInterruptedPost(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation) throws IOException {
        return finishCreditUpdate(expected, checkpoints, receipts, operation, OptionalLong.empty());
    }

    /** Finish only the recorded reservation, using the independently retained logical tick. */
    SlimeworksEnergyRoster finishInterruptedReservation(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation, long transferTick) throws IOException {
        return finishCreditUpdate(expected, checkpoints, receipts, operation, OptionalLong.of(transferTick));
    }

    // Offline completion only. Rebuild the exact uncharged predecessor
    // after replaying all receipts and the staged capacitor allocation.
    SlimeworksEnergyRoster finishInterruptedCharge(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation) throws IOException {
        return finishInterrupted(expected, checkpoints, receipts, OFFLINE, (entries, digests, observed, reservations) -> {
            var credit = uniqueCredit(observed, operation);
            expected.verifyChargePredecessor(entries, credit.debit().plan().before().componentEpoch());
        });
    }

    /**
     * Offline confirmation after the final pin rename but before acknowledgement.
     * Supply the reservation digest retained before dispatch and independent receipts.
     * Return only a digest for review. Never finish a staged update or retry a charge.
     */
    String confirmPublishedCharge(String reservationDigest, Path checkpoints,
                                  List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation) throws IOException {
        requireWorker();
        if (reservationDigest == null || reservationDigest.length() != 64 || checkpoints == null
                || receipts == null || receipts.size() > SlimeworksEnergyIndex.MAX_RESERVATIONS || operation == null)
            throw new IOException("Missing or invalid charge expectation");
        var observed = observations(receipts);
        var credit = uniqueCredit(observed, operation);
        var epoch = credit.debit().plan().before().componentEpoch();
        return locked(root -> {
            var current = readPin(root);
            var reserved = new SlimeworksEnergyRoster(current.file(), reservationDigest);
            return SlimeworksEnergyStore.withFuelReceipts(checkpoints, current, observed,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                // Every allocation was replayed against its sealed input. Reversing just
                // this settlement must reproduce the complete trusted reservation image.
                reserved.verifyChargePredecessor(entries, epoch);
                // Activation may have stopped between the rename and the directory sync.
                forceDirectory(root);
                if (!current.equals(readPin(root))) throw new IOException("Charge pin changed during confirmation");
                current.read();
                return current.sha256();
            });
        });
    }

    private SlimeworksEnergyRoster finishCreditUpdate(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation, OptionalLong transferTick) throws IOException {
        return finishInterrupted(expected, checkpoints, receipts, OFFLINE, (entries, digests, observed, reservations) ->
                SlimeworksEnergyRoster.verifyFuelPredecessor(expected.sha256(), entries,
                        uniqueCredit(observed, operation), transferTick));
    }

    // The claim runs once under the owner and component locks, after the last
    // validation and before the first publication write. Never wait for the
    // tick thread here. A claimed repair still cannot authorize delivery.
    private static void claimPublication(BooleanSupplier claim) throws IOException {
        if (!claim.getAsBoolean()) throw new IOException("Furnace publication revoked");
    }

    // A successful rename can outlive the watch or the entire process. Only
    // reconciliation may acknowledge that result. Strict completion still
    // rejects replay, and neither operation grants a physical delivery permit.
    SlimeworksEnergyRoster reconcileSavedFurnace(ElectricFurnace.SavedOrder order, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, Path proofs, BooleanSupplier claim) throws IOException {
        requireWorker();
        // Routing hint only. Never fall back to confirmation after a failed write.
        if (!Files.notExists(directory.resolve("next.pin"), LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(directory.resolve("next.swr"), LinkOption.NOFOLLOW_LINKS))
            return finishSavedFurnace(order, checkpoints, receipts, proofs, claim);

        var observed = savedReceipts(order, receipts, claim);
        var plan = order.credit.debit().plan();
        var epoch = plan.before().componentEpoch();
        var proof = SlimeworksEnergyFurnaceProof.file(proofs, directory, checkpoints, plan.operation());
        return locked(root -> {
            var current = readPin(root);
            var reserved = new SlimeworksEnergyRoster(current.file(), order.reservation);
            return SlimeworksEnergyStore.withFuelReceipts(checkpoints, current, observed,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                if (PoweredFurnaceBatch.recoverableConsumer(order.credit, reservations.get(epoch)) == null)
                    throw new IOException("Unrecoverable furnace reservation");
                var image = SlimeworksEnergyFurnaceProof.readPayment(root, proof, plan.operation(),
                        order.recipe, order.reservation);
                var paid = SlimeworksEnergyRoster.expectedPayment(current.file(),
                        reserved.readPredecessor(image), epoch, order.recipe);
                if (!paid.equals(current)) throw new IOException("Different active furnace payment");
                // An interrupted activation may have moved the pin without syncing its directory.
                forceDirectory(root);
                if (!paid.equals(readPin(root))) throw new IOException("Payment changed during confirmation");
                paid.read();
                claimPublication(claim);
                return paid;
            });
        });
    }

    private static Map<UUID, SlimeworksEnergyFuel.Evidence> savedReceipts(ElectricFurnace.SavedOrder order,
            List<SlimeworksEnergyFuel.Evidence> receipts, BooleanSupplier claim) throws IOException {
        if (claim == null || order == null || receipts == null || receipts.size() > SlimeworksEnergyIndex.MAX_RESERVATIONS)
            throw new IOException("Missing saved order or invalid receipt count");
        var observed = observations(receipts);
        var operation = order.credit.debit().plan().operation();
        if (!order.credit.equals(uniqueCredit(observed, operation)))
            throw new IOException("Saved furnace order belongs to a different credit");
        return observed;
    }

    /** Complete storage publication only. Physical delivery still needs a fresh owner review. */
    SlimeworksEnergyRoster finishSavedFurnace(ElectricFurnace.SavedOrder order, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, Path proofs, BooleanSupplier claim) throws IOException {
        requireWorker();
        var observed = savedReceipts(order, receipts, claim);
        var operation = order.credit.debit().plan().operation();
        var expected = new SlimeworksEnergyRoster(directory.toRealPath().resolve("owners.swr"), order.reservation);
        return finishRecordedFurnace(expected, checkpoints, List.copyOf(observed.values()),
                operation, order.recipe, proofs, claim);
    }

    /** Read the worker's retained reservation. The caller must independently supply the pin and order. */
    SlimeworksEnergyRoster finishRecordedFurnace(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation, ElectricFurnace.Recipe recipe,
            Path proofs) throws IOException {
        return finishRecordedFurnace(expected, checkpoints, receipts, operation, recipe, proofs, OFFLINE);
    }

    private SlimeworksEnergyRoster finishRecordedFurnace(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation, ElectricFurnace.Recipe recipe,
            Path proofs, BooleanSupplier claim) throws IOException {
        requireWorker();
        var proof = SlimeworksEnergyFurnaceProof.file(proofs, directory, checkpoints, operation);
        // This is only a routing hint. Check the layout again under exclusive ownership.
        if (Files.notExists(directory.resolve("next.pin"), LinkOption.NOFOLLOW_LINKS)) {
            return locked(Layout.UNPINNED_PAYMENT, root -> {
                if (!readPin(root).equals(expected)) throw new IOException("Stale furnace reservation");
                var observed = observations(receipts);
                return SlimeworksEnergyStore.withFuelReceipts(checkpoints, expected, observed,
                        (entries, digests, states, reservations) -> {
                    requireSealed(entries, digests);
                    var credit = uniqueCredit(observed, operation);
                    var epoch = credit.debit().plan().before().componentEpoch();
                    if (PoweredFurnaceBatch.recoverableConsumer(credit, reservations.get(epoch)) == null)
                        throw new IOException("Unrecoverable furnace reservation");
                    var retained = SlimeworksEnergyFurnaceProof.readPayment(root, proof, operation,
                            recipe, expected.sha256());
                    if (!java.util.Arrays.equals(retained, expected.reservationImage(entries)))
                        throw new IOException("Furnace proof differs from active reservation");
                    var stage = SlimeworksEnergyRoster.expectedPayment(root.resolve("next.swr"), entries, epoch, recipe);
                    stage.read();
                    forceStagedFile(stage.file());
                    forceDirectory(root);
                    if (!readPin(root).equals(expected)) throw new IOException("Reservation changed during review");
                    expected.read();
                    stage.read();
                    claimPublication(claim);
                    // CREATE_NEW refuses any intervening pin. No tile permit is issued.
                    return publish(root, stage);
                });
            });
        }
        return finishInterruptedFurnace(expected, checkpoints, receipts, operation, recipe,
                () -> SlimeworksEnergyFurnaceProof.readPayment(directory, proof, operation, recipe, expected.sha256()),
                claim);
    }

    /** Offline only. Finish a complete staged debit without returning a delivery permit. */
    SlimeworksEnergyRoster finishInterruptedFurnace(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation, ElectricFurnace.Recipe recipe,
            byte[] predecessor) throws IOException {
        return finishInterruptedFurnace(expected, checkpoints, receipts, operation, recipe, () -> {
            if (!Files.notExists(SlimeworksEnergyFurnaceProof.order(directory, operation), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Declared order requires the stored payment proof");
            return predecessor;
        }, OFFLINE);
    }

    @FunctionalInterface
    private interface Predecessor {
        byte[] read() throws IOException;
    }

    private SlimeworksEnergyRoster finishInterruptedFurnace(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, UUID operation, ElectricFurnace.Recipe recipe,
            Predecessor predecessor, BooleanSupplier claim) throws IOException {
        return finishInterrupted(expected, checkpoints, receipts, claim, (entries, digests, observed, reservations) -> {
            var credit = uniqueCredit(observed, operation);
            var epoch = credit.debit().plan().before().componentEpoch();
            if (PoweredFurnaceBatch.recoverableConsumer(credit, reservations.get(epoch)) == null)
                throw new IOException("Unrecoverable furnace reservation");
            expected.verifyFurnaceDebit(predecessor.read(), entries, epoch, recipe);
        });
    }

    private interface Transition {
        void verify(List<SlimeworksEnergyRoster.Entry> entries, Map<UUID, String> digests,
                    Map<UUID, SlimeworksEnergyFuel.Evidence> observed,
                    Map<UUID, SlimeworksEnergyTickJournal.Intent> reservations) throws IOException;
    }

    private SlimeworksEnergyRoster finishInterrupted(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, BooleanSupplier claim, Transition transition) throws IOException {
        return finishInterrupted(expected, claim, (candidate, finish) -> {
            var observed = observations(receipts);
            return SlimeworksEnergyStore.withFuelReceipts(checkpoints, candidate, observed,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                // withFuelReceipts has already replayed every stored allocation against the sealed credit.
                transition.verify(entries, digests, observed, reservations);
                return finish.install();
            });
        });
    }

    private interface InterruptedUpdate {
        SlimeworksEnergyRoster verifyAndFinish(SlimeworksEnergyRoster candidate,
                SlimeworksEnergyStore.PinUpdate finish) throws IOException;
    }

    // The caller invokes finish only while holding every verified component lock.
    private SlimeworksEnergyRoster finishInterrupted(SlimeworksEnergyRoster expected, BooleanSupplier claim,
            InterruptedUpdate update) throws IOException {
        return locked(Layout.PINNED_UPDATE, root -> {
            if (!readPin(root).equals(expected)) throw new IOException("Stale predecessor pin");
            var pending = root.resolve("next.pin");
            var proposed = readPin(root, pending);
            var stage = root.resolve("next.swr");
            boolean needsMove = Files.isRegularFile(stage, LinkOption.NOFOLLOW_LINKS);
            if (!needsMove && !Files.notExists(stage, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Invalid staged energy roster");
            var candidate = needsMove ? new SlimeworksEnergyRoster(stage, proposed.sha256()) : proposed;
            return update.verifyAndFinish(candidate, () -> {
                // A complete pin may have reached the page cache before its force.
                forceStagedFile(pending);
                if (needsMove) forceStagedFile(stage);
                forceDirectory(root);
                if (!readPin(root).equals(expected) || !readPin(root, pending).equals(proposed))
                    throw new IOException("Interrupted roster changed during review");
                candidate.read();
                if (needsMove) {
                    // Never overwrite an absent or conflicting predecessor, even
                    // when the staged bytes describe the correct transition.
                    expected.read();
                    claimPublication(claim);
                    return replaceRoster(root, pending, candidate);
                }
                if (!Files.notExists(stage, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Unexpected staged energy roster");
                claimPublication(claim);
                return activate(root, pending, candidate);
            });
        });
    }

    // Diagnostic only. No writable State, new revision, permit or change to consumer rotation.
    record FuelReview(String rosterSha256, UUID operation, UUID generator, long tick, long completedTransfers,
                      long storedBefore, long isolatedUnits, long postedBalance, Map<UUID, Long> projectedBalances,
                      SlimeworksEnergyTickJournal.Intent reservation, ElectricFurnace.Recipe paidRecipe,
                      boolean capacitorsCharged) {
        FuelReview {
            projectedBalances = Map.copyOf(projectedBalances);
        }
    }

    /** Compare a complete independent receipt set with the sealed roster, under all owner locks. */
    Map<UUID, FuelReview> reviewFuel(SlimeworksEnergyRoster expected, Path checkpoints,
                                     List<SlimeworksEnergyFuel.Evidence> receipts) throws IOException {
        return reviewSnapshot(expected, checkpoints, receipts).reviews;
    }

    // A posting changes the pin without changing the receipt. Never join a review
    // to a second recovery by receipt equality alone.
    SlimeworksEnergyIndex recoverReviewedFuel(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts) throws IOException {
        return SlimeworksEnergyIndex.recoverReviewed(reviewSnapshot(expected, checkpoints, receipts));
    }

    SlimeworksEnergyIndex reviewFurnaceBatch(Path checkpoints, List<SlimeworksEnergyFuel.Evidence> receipts,
            SlimeworksEnergyFurnaceClaim claim, BooleanSupplier publication) throws IOException {
        return SlimeworksEnergyIndex.recoverReviewed(reviewSnapshot(current(), checkpoints, receipts,
                Objects.requireNonNull(claim), publication));
    }

    static final class FuelSnapshot {
        final UUID batchEpoch;
        final PoweredFurnaceBatch.Progress batchProgress;
        final SlimeworksEnergyPins authority;
        final SlimeworksEnergyRoster pin;
        final Path checkpoints;
        final List<State> states;
        final Map<UUID, SlimeworksEnergyFuel.Evidence> receipts;
        final Map<UUID, FuelReview> reviews;

        private FuelSnapshot(SlimeworksEnergyPins authority, SlimeworksEnergyRoster pin, Path checkpoints,
                             List<State> states, Map<UUID, SlimeworksEnergyFuel.Evidence> receipts,
                             Map<UUID, FuelReview> reviews, UUID batchEpoch, PoweredFurnaceBatch.Progress batchProgress) {
            this.batchEpoch = batchEpoch;
            this.batchProgress = batchProgress;
            this.authority = authority;
            this.pin = pin;
            this.checkpoints = checkpoints;
            this.states = List.copyOf(states);
            this.receipts = Map.copyOf(receipts);
            this.reviews = Map.copyOf(reviews);
        }
    }

    private FuelSnapshot reviewSnapshot(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts) throws IOException {
        return reviewSnapshot(expected, checkpoints, receipts, null, OFFLINE);
    }

    private FuelSnapshot reviewSnapshot(SlimeworksEnergyRoster expected, Path checkpoints,
            List<SlimeworksEnergyFuel.Evidence> receipts, SlimeworksEnergyFurnaceClaim claim,
            BooleanSupplier publication) throws IOException {
        return locked(root -> {
            var current = readPin(root);
            if (!current.equals(expected)) throw new IOException("Stale energy roster pin");
            var observed = observations(receipts);
            var directory = checkpoints.toRealPath();
            return SlimeworksEnergyStore.withFuelReceipts(directory, current, observed,
                    (entries, digests, states, reservations) -> {
                requireSealed(entries, digests);
                var result = new HashMap<UUID, FuelReview>();
                for (var entry : entries) {
                    if (entry.fuelDigest() == null) continue;

                    var receipt = observed.get(entry.epoch());
                    var plan = debitOf(receipt).plan();
                    long isolated = receipt instanceof SlimeworksEnergyFuel.Credit c ? c.units() : 0;
                    var generator = plan.input().generator();
                    var balances = new HashMap<UUID, Long>();
                    plan.before().nodes().forEach((id, node) -> balances.put(id, node.stored()));
                    // A debit alone contributes zero. Always start from the bound checkpoint.
                    balances.put(generator, Math.addExact(plan.storedBefore(), isolated));
                    var paid = entry.allocation() == null ? null : entry.allocation().paid();
                    boolean charged = entry.allocation() != null && entry.allocation().charged();
                    if (paid != null || charged) {
                        // Use absolute after-balances once. The posted amount remains historical.
                        balances.clear();
                        balances.putAll(reservations.get(entry.epoch()).after());
                    }
                    result.put(entry.epoch(), new FuelReview(current.sha256(), plan.operation(), generator,
                            plan.tick(), plan.before().completedTransfers(), plan.storedBefore(),
                            isolated, entry.postedBalance(), balances, reservations.get(entry.epoch()), paid, charged));
                }
                // Ordinary ledger snapshots never authorize physical batches, even
                // when they were captured just before the first admission.
                UUID epoch = null;
                PoweredFurnaceBatch.Progress progress = null;
                if (claim != null) {
                    epoch = claim.credit.debit().plan().before().componentEpoch();
                    if (claim.owner != owner || !claim.credit.equals(observed.get(epoch))
                            || PoweredFurnaceBatch.paid(claim.credit, result.get(epoch)) == null)
                        throw new IOException("Missing paid furnace batch");
                    if (claim.hold != null) claim.hold.verifyBatch(root, current, result.get(epoch).paidRecipe());
                    claimPublication(publication);
                    if (claim.acquire(root, directory, current.sha256())) progress = claim.progress;
                }
                return new FuelSnapshot(this, current, directory, states, observed, result, epoch, progress);
            });
        });
    }

    private static SlimeworksEnergyRoster readPin(Path root) throws IOException {
        return readPin(root, root.resolve("active.pin"));
    }

    private static SlimeworksEnergyRoster readPin(Path root, Path pin) throws IOException {
        if (!Files.isRegularFile(pin, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing energy pin");
        try (var input = Files.newInputStream(pin, LinkOption.NOFOLLOW_LINKS)) {
            var bytes = input.readNBytes(33);
            if (bytes.length != 32) throw new IOException("Invalid energy pin length");
            return new SlimeworksEnergyRoster(root.resolve("owners.swr"), HEX.formatHex(bytes));
        }
    }

    // Preserve staging evidence on failure. Publish the pin last, after the
    // roster replacement is durable. No copy/delete fallback or implicit retry.
    private static SlimeworksEnergyRoster install(Path root, List<State> snapshot) throws IOException {
        return publish(root, SlimeworksEnergyRoster.create(root.resolve("next.swr"), snapshot));
    }

    private static SlimeworksEnergyRoster publish(Path root, SlimeworksEnergyRoster staged) throws IOException {
        var pending = root.resolve("next.pin");
        var bytes = ByteBuffer.wrap(HEX.parseHex(staged.sha256()));
        try (var out = FileChannel.open(pending, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            while (bytes.hasRemaining()) {
                if (out.write(bytes) <= 0) throw new IOException("Incomplete energy pin write");
            }
            out.force(true);
        }
        forceDirectory(root);
        return replaceRoster(root, pending, staged);
    }

    private static void forceStagedFile(Path path) throws IOException {
        try (var file = FileChannel.open(path, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
            file.force(true);
        }
    }

    private static SlimeworksEnergyRoster replaceRoster(Path root, Path pending, SlimeworksEnergyRoster staged)
            throws IOException {
        Files.move(staged.file(), root.resolve("owners.swr"), StandardCopyOption.ATOMIC_MOVE);
        forceDirectory(root);
        return activate(root, pending, staged);
    }

    private static SlimeworksEnergyRoster activate(Path root, Path pending, SlimeworksEnergyRoster staged)
            throws IOException {
        Files.move(pending, root.resolve("active.pin"), StandardCopyOption.ATOMIC_MOVE);
        forceDirectory(root);
        var installed = readPin(root);
        if (!installed.sha256().equals(staged.sha256())) throw new IOException("Energy pin readback failed");
        installed.read();
        return installed;
    }

    private static void forceDirectory(Path path) throws IOException {
        try (var dir = FileChannel.open(path, StandardOpenOption.READ)) {
            dir.force(true);
        }
    }

    private void requireWorker() {
        if (Thread.currentThread() == owner) throw new IllegalStateException("Energy pins require a storage worker");
    }

    private interface Operation<T> {
        T run(Path root) throws IOException;
    }

    private <T> T locked(Operation<T> operation) throws IOException {
        return locked(Layout.CLEAN, operation);
    }

    private enum Layout { CLEAN, PINNED_UPDATE, UNPINNED_PAYMENT }

    private <T> T locked(Layout layout, Operation<T> operation) throws IOException {
        requireWorker();
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing pin directory");
        var root = directory.toRealPath();
        var marker = root.resolve("owners.lock");
        // Closing a second descriptor can release this process's existing lock.
        if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS) || !OPEN.add(marker))
            throw new IOException("Energy pin marker missing or busy");
        try (var channel = FileChannel.open(marker, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var lock = channel.tryLock()) {
            var pending = root.resolve("next.pin");
            var stage = root.resolve("next.swr");
            boolean valid = switch (layout) {
                case CLEAN -> Files.notExists(pending, LinkOption.NOFOLLOW_LINKS)
                        && Files.notExists(stage, LinkOption.NOFOLLOW_LINKS);
                case PINNED_UPDATE -> Files.isRegularFile(pending, LinkOption.NOFOLLOW_LINKS);
                case UNPINNED_PAYMENT -> Files.notExists(pending, LinkOption.NOFOLLOW_LINKS)
                        && Files.isRegularFile(stage, LinkOption.NOFOLLOW_LINKS);
            };
            if (lock == null || channel.size() != 0 || !valid)
                throw new IOException("Busy or interrupted energy pin update");
            return operation.run(root);
        } catch (OverlappingFileLockException busy) {
            throw new IOException("Energy pin already open", busy);
        } finally {
            OPEN.remove(marker);
        }
    }
}
