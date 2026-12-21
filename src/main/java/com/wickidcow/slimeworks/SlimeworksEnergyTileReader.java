package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Probe;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Paper adapter for provisioned dispenser carriers. Inactive.
 * The owner must supply a trusted immutable ledger snapshot and a nonblocking
 * epoch/installation authorization check. Neither a marker nor a matching
 * material by itself confers ownership. No store I/O on the server thread.
 */
final class SlimeworksEnergyTileReader implements SlimeworksEnergyTopology.Reader {
    private final World world;
    private final State ledger;
    private final LongSupplier generation;
    private final BiPredicate<UUID, Node> authorized;
    private final Map<Position, Node> indexed = new HashMap<>();

    SlimeworksEnergyTileReader(World world, State ledger, LongSupplier generation,
                              BiPredicate<UUID, Node> authorized) {
        this.world = Objects.requireNonNull(world);
        this.ledger = Objects.requireNonNull(ledger);
        this.generation = Objects.requireNonNull(generation);
        this.authorized = Objects.requireNonNull(authorized);
        for (Node node : ledger.nodes().values()) indexed.put(Position.of(node), node);
    }

    @Override public long revision() {
        if (!Bukkit.isPrimaryThread() || ledger.phase() == Phase.QUARANTINED ||
                Bukkit.getWorld(world.getUID()) != world) return -1;
        long observed = generation.getAsLong();
        return observed == ledger.topologyRevision() ? observed : -1;
    }

    @Override public Probe probe(Position pos) {
        if (!Bukkit.isPrimaryThread() || ledger.phase() == Phase.QUARANTINED ||
                !world.getUID().equals(pos.world()) || Bukkit.getWorld(pos.world()) != world)
            return Probe.unknown();
        Node expected = indexed.get(pos);
        if (pos.y() < world.getMinHeight() || pos.y() >= world.getMaxHeight())
            return expected == null ? Probe.empty() : Probe.unknown();

        int cx = pos.x() >> 4, cz = pos.z() >> 4;
        if (!accessible(cx, cz)) return Probe.unknown();
        // Check access again after the owner's callback, before fetching any block.
        if (expected != null && (!authorized.test(ledger.componentEpoch(), expected) ||
                !accessible(cx, cz))) return Probe.unknown();
        var block = world.getBlockAt(pos.x(), pos.y(), pos.z());
        if (block.getType() != Material.DISPENSER)
            return expected == null ? Probe.empty() : Probe.unknown();
        // Never silently truncate a component at an unindexed dispenser.
        if (expected == null || !PoweredTileOwnershipStore.matchesIdleInstallation(block, expected.installation()))
            return Probe.unknown();
        return Probe.node(expected);
    }

    /**
     * Separate view for one server-selected generator. The ordinary reader stays idle-only.
     * The owner supplies a monotonic, nonblocking slot revision and a fixed server rule yield.
     * Never register this view with the transfer scheduler.
     */
    SlimeworksEnergyFuel.Reader coal(UUID installation, int slot, LongSupplier slotRevision, long units) {
        Node generator = ledger.nodes().get(installation);
        if (ledger.phase() != Phase.READY || generator == null ||
                generator.kind() != SlimeworksEnergyNetwork.Kind.GENERATOR ||
                slot < 0 || slot >= 9 || units <= 0 || units > SlimeworksEnergyNetwork.MAX_UNITS)
            throw new IllegalArgumentException("Invalid coal source");
        return new Coal(generator, slot, Objects.requireNonNull(slotRevision), units);
    }

    /**
     * Inactive, exclusive owner only. All mutations must share this counter and the
     * owner must hold the installation throughout the non-yielding operation.
     * A successful result acknowledges memory only. Never infer a world save here.
     */
    SlimeworksEnergyFuel.Owner coalOwner(UUID id, int slot, AtomicLong version, long units) {
        var reader = coal(id, slot, version::get, units);
        var source = Position.of(ledger.nodes().get(id));
        return new SlimeworksEnergyFuel.Owner() {
            @Override public long revision() { return reader.revision(); }
            @Override public Probe probe(Position pos) { return reader.probe(pos); }
            @Override public SlimeworksEnergyFuel.Input fuel(UUID generator) { return reader.fuel(generator); }

            @Override public SlimeworksEnergyFuel.Debit compareAndDebit(SlimeworksEnergyStore.DebitPermit permit) {
                try {
                    var plan = permit.plan();
                    var input = plan.input();
                    if (!ledger.equals(plan.before()) || !input.equals(fuel(id))) return null;
                    int left = plan.remainingItems();
                    var debit = new SlimeworksEnergyFuel.Debit(plan, input.revision() + 1, left,
                            left == 0 ? "" : input.unitSha256());
                    byte[] marker = SlimeworksEnergyFuel.slotMarker(debit);
                    int cx = source.x() >> 4, cz = source.z() >> 4;
                    if (!accessible(cx, cz)) return null;
                    var block = world.getBlockAt(source.x(), source.y(), source.z());
                    return PoweredTileOwnershipStore.debitCoal(block, permit, debit, marker, version)
                            ? debit : null;
                } catch (RuntimeException | IOException uncertain) {
                    // A write may have happened. Leave the reservation quarantined.
                    return null;
                }
            }
        };
    }

    /**
     * Read-only post-save view. The trusted owner must independently supply the
     * persisted debit and a live mutation counter. A matching tile alone is never proof.
     */
    SlimeworksEnergyFuel.SavedOwner savedCoal(SlimeworksEnergyFuel.Debit expected,
                                              LongSupplier slotRevision,
                                              Supplier<SlimeworksEnergyFuel.Debit> persisted) throws IOException {
        var plan = expected.plan();
        var input = plan.input();
        if (revision() < 0 || !ledger.equals(plan.before()) || !"slimeworks:coal".equals(input.rule()) ||
                !input.unitSha256().equals(SlimeworksEnergyFuel.unitDigest(ItemStack.of(Material.COAL).serializeAsBytes())))
            throw new IllegalArgumentException("Wrong saved coal owner or rule");
        Objects.requireNonNull(slotRevision);
        Objects.requireNonNull(persisted);
        var generator = ledger.nodes().get(input.generator());
        var source = Position.of(generator);
        byte[] marker = SlimeworksEnergyFuel.slotMarker(expected);
        return new SlimeworksEnergyFuel.SavedOwner() {
            @Override public long revision() { return SlimeworksEnergyTileReader.this.revision(); }

            @Override public Probe probe(Position pos) {
                if (!source.equals(pos)) return SlimeworksEnergyTileReader.this.probe(pos);
                return savedDebit(input.generator(), input.slot()) == null ? Probe.unknown() : Probe.node(generator);
            }

            @Override public SlimeworksEnergyFuel.Debit savedDebit(UUID id, int slot) {
                try {
                    if (!input.generator().equals(id) || input.slot() != slot || revision() < 0 ||
                            !world.getUID().equals(source.world()) || source.y() < world.getMinHeight() ||
                            source.y() >= world.getMaxHeight()) return null;
                    int cx = source.x() >> 4, cz = source.z() >> 4;
                    if (!accessible(cx, cz) || !expected.equals(persisted.get()) ||
                            slotRevision.getAsLong() != expected.revision() ||
                            !authorized.test(ledger.componentEpoch(), generator) ||
                            revision() < 0 || !accessible(cx, cz)) return null;
                    var block = world.getBlockAt(source.x(), source.y(), source.z());
                    if (!PoweredTileOwnershipStore.matchesCoalDebit(block, expected, marker) ||
                            slotRevision.getAsLong() != expected.revision() ||
                            revision() < 0 || !accessible(cx, cz)) return null;
                    return expected;
                } catch (RuntimeException unavailable) {
                    return null;
                }
            }
        };
    }

    ElectricFurnace.SavedOrder savedOrder(SlimeworksEnergyFuel.Credit credit, UUID consumer,
            String reservation, LongSupplier slotRevision, Supplier<SlimeworksEnergyFuel.Debit> persisted) {
        if (!Bukkit.isPrimaryThread()) return null;
        return ElectricFurnace.capture(credit, consumer, reservation,
                recipe -> furnace(credit, consumer, recipe, slotRevision, persisted));
    }

    /** A paid smelt is restricted to one loaded generator and one isolated furnace.
     * No other topology reader accepts occupied consumers. */
    ElectricFurnace.Owner furnace(SlimeworksEnergyFuel.Credit credit, UUID consumer,
            ElectricFurnace.Recipe recipe, LongSupplier slotRevision,
            Supplier<SlimeworksEnergyFuel.Debit> persisted) throws IOException {
        var load = ledger.nodes().get(consumer);
        var saved = savedCoal(credit.debit(), slotRevision, persisted);
        if (ledger.nodes().size() != 2 || load == null || load.kind() != SlimeworksEnergyNetwork.Kind.CONSUMER
                || load.demand() != ElectricFurnace.COST || recipe == null)
            throw new IllegalArgumentException("Invalid furnace owner");
        var target = Position.of(load);
        var source = credit.debit().plan().input();
        String order = ElectricFurnace.pending(credit, load, recipe);
        return new ElectricFurnace.Owner() {
            @Override public long revision() { return saved.revision(); }

            @Override public SlimeworksEnergyFuel.Debit savedDebit(UUID generator, int slot) {
                return saved.savedDebit(generator, slot);
            }

            @Override public Probe probe(Position pos) {
                if (!target.equals(pos)) return saved.probe(pos);
                return ready(load, recipe) ? Probe.node(load) : Probe.unknown();
            }

            private boolean available() {
                return revision() >= 0 && world.getUID().equals(load.world())
                        && load.y() >= world.getMinHeight() && load.y() < world.getMaxHeight()
                        && accessible(load.x() >> 4, load.z() >> 4);
            }

            private boolean permitted(Node node, ElectricFurnace.Recipe rule) {
                return load.equals(node) && recipe == rule && available()
                        && authorized.test(ledger.componentEpoch(), load) && available();
            }

            @Override public boolean ready(Node node, ElectricFurnace.Recipe rule) {
                if (!permitted(node, rule)) return false;
                var block = world.getBlockAt(load.x(), load.y(), load.z());
                return PoweredTileOwnershipStore.readyToSmelt(block, load, recipe, null)
                        || PoweredTileOwnershipStore.readyToSmelt(block, load, recipe, order);
            }

            @Override public boolean sealed(Node node, ElectricFurnace.Recipe rule) {
                return permitted(node, rule) && PoweredTileOwnershipStore.readyToSmelt(
                        world.getBlockAt(load.x(), load.y(), load.z()), load, recipe, order);
            }

            @Override public boolean seal(Node node, ElectricFurnace.Recipe rule) {
                return permitted(node, rule) && PoweredTileOwnershipStore.sealOrder(
                        world.getBlockAt(load.x(), load.y(), load.z()), load, recipe, order);
            }

            @Override public ElectricFurnace.Evidence inspect(Node node, ElectricFurnace.Recipe rule, String marker) {
                if (!load.equals(node) || rule != recipe || !available()
                        || !authorized.test(ledger.componentEpoch(), load) || !available())
                    return ElectricFurnace.Evidence.UNKNOWN;
                var block = world.getBlockAt(load.x(), load.y(), load.z());
                if (PoweredTileOwnershipStore.matchesSmelt(block, load, recipe, marker))
                    return ElectricFurnace.Evidence.OUTPUT_PRESENT;
                return PoweredTileOwnershipStore.readyToSmelt(block, load, recipe, order)
                        ? ElectricFurnace.Evidence.INPUT_PRESENT : ElectricFurnace.Evidence.UNKNOWN;
            }

            @Override public boolean exchange(ElectricFurnace.Permit permit) {
                if (!sealed(permit.load(), permit.recipe())
                        || !credit.debit().equals(savedDebit(source.generator(), source.slot()))
                        || !available()) return false;
                return PoweredTileOwnershipStore.smelt(world.getBlockAt(load.x(), load.y(), load.z()), permit);
            }
        };
    }

    PoweredFurnaceBatch.Owner batchOwner(SlimeworksEnergyFuel.Credit credit, LongSupplier slotRevision,
            Supplier<SlimeworksEnergyFuel.Debit> persisted) throws IOException {
        var debit = credit.debit();
        // Check independent ledger, canonical coal and original slot ownership.
        savedCoal(debit, slotRevision, persisted);
        byte[] marker = SlimeworksEnergyFuel.slotMarker(debit);
        BiPredicate<PoweredFurnaceBatch, BooleanSupplier> allowed = (batch, current) -> {
            if (!current.getAsBoolean() || !credit.equals(batch.credit()) || revision() < 0)
                return false;
            // Occupied members are authenticated by the paired snapshot below.
            // Preserve the idle reader's fail-closed check on every external face.
            var boundary = new SlimeworksEnergyTopology.Reader() {
                @Override public long revision() {
                    return current.getAsBoolean() ? SlimeworksEnergyTileReader.this.revision() : -1;
                }

                @Override public Probe probe(Position pos) {
                    if (!current.getAsBoolean()) return Probe.unknown();
                    var node = indexed.get(pos);
                    if (node == null) return SlimeworksEnergyTileReader.this.probe(pos);
                    return pos.world().equals(world.getUID()) && pos.y() >= world.getMinHeight()
                            && pos.y() < world.getMaxHeight() && accessible(pos.x() >> 4, pos.z() >> 4)
                            && authorized.test(ledger.componentEpoch(), node) ? Probe.node(node) : Probe.unknown();
                }
            };
            var source = batch.source();
            var load = batch.load();
            var topology = SlimeworksEnergyTopology.discover(Position.of(source), boundary);
            if (topology.status() != SlimeworksEnergyTopology.Status.COMPLETE || topology.nodes().size() != 2
                    || !topology.nodes().contains(source) || !topology.nodes().contains(load)
                    || !current.getAsBoolean() || !debit.equals(persisted.get())
                    || slotRevision.getAsLong() != debit.revision() || boundary.revision() < 0
                    || !current.getAsBoolean() || !accessible(source.x() >> 4, source.z() >> 4))
                return false;
            return true;
        };
        return new PoweredFurnaceBatch.Owner() {
            @Override public PoweredFurnaceBatch.Result advance(PoweredFurnaceBatch batch, PoweredFurnaceBatch.Visit current) {
                if (!allowed.test(batch, current)) return PoweredFurnaceBatch.Result.BLOCKED;
                return PoweredTileOwnershipStore.advance(block(batch.source()), block(batch.load()),
                        batch, marker, current);
            }

            @Override public PoweredFurnaceBatch.Result inspectDelivered(PoweredFurnaceBatch batch, BooleanSupplier current) {
                if (!allowed.test(batch, current)) return PoweredFurnaceBatch.Result.BLOCKED;
                return PoweredTileOwnershipStore.inspectDelivered(block(batch.source()), block(batch.load()), batch, marker);
            }

            @Override public PoweredFurnaceBatch.Result inspectExhausted(PoweredFurnaceBatch batch, BooleanSupplier current) {
                if (!allowed.test(batch, current)) return PoweredFurnaceBatch.Result.BLOCKED;
                return PoweredTileOwnershipStore.inspectExhausted(block(batch.source()), block(batch.load()), batch, marker);
            }

            private org.bukkit.block.Block block(Node node) {
                return world.getBlockAt(node.x(), node.y(), node.z());
            }
        };
    }

    private final class Coal implements SlimeworksEnergyFuel.Reader {
        private final Node generator;
        private final Position source;
        private final int slot;
        private final LongSupplier slotRevision;
        private final long units;

        private Coal(Node generator, int slot, LongSupplier slotRevision, long units) {
            this.generator = generator;
            this.source = Position.of(generator);
            this.slot = slot;
            this.slotRevision = slotRevision;
            this.units = units;
        }

        @Override public long revision() { return SlimeworksEnergyTileReader.this.revision(); }

        @Override public Probe probe(Position pos) {
            if (!source.equals(pos)) return SlimeworksEnergyTileReader.this.probe(pos);
            return fuel(generator.installation()) == null ? Probe.unknown() : Probe.node(generator);
        }

        @Override public SlimeworksEnergyFuel.Input fuel(UUID id) {
            try {
                if (!generator.installation().equals(id) || revision() < 0 ||
                        !world.getUID().equals(source.world()) || source.y() < world.getMinHeight() ||
                        source.y() >= world.getMaxHeight()) return null;
                int cx = source.x() >> 4, cz = source.z() >> 4;
                if (!accessible(cx, cz)) return null;
                long version = slotRevision.getAsLong();
                if (version < 0 || version == Long.MAX_VALUE || !accessible(cx, cz) ||
                        !authorized.test(ledger.componentEpoch(), generator) ||
                        revision() < 0 || !accessible(cx, cz)) return null;
                var block = world.getBlockAt(source.x(), source.y(), source.z());
                var stack = PoweredTileOwnershipStore.isolatedFuel(block, id, slot);
                if (stack == null || stack.getType() != Material.COAL || stack.hasItemMeta() ||
                        stack.getAmount() < 1 || stack.getAmount() > stack.getMaxStackSize()) return null;
                // Compare the complete normalized native image, including non-Bukkit components.
                int count = stack.getAmount();
                stack.setAmount(1);
                byte[] image = stack.serializeAsBytes();
                if (!Arrays.equals(image, ItemStack.of(Material.COAL).serializeAsBytes()) ||
                        slotRevision.getAsLong() != version || revision() < 0 || !accessible(cx, cz)) return null;
                String digest = SlimeworksEnergyFuel.unitDigest(image);
                return new SlimeworksEnergyFuel.Input(ledger.componentEpoch(), id, slot, version,
                        count, digest, "slimeworks:coal", units);
            } catch (RuntimeException | IOException unavailable) {
                return null;
            }
        }
    }

    private boolean accessible(int cx, int cz) {
        return Bukkit.getWorld(world.getUID()) == world && Bukkit.isOwnedByCurrentRegion(world, cx, cz)
                && world.isChunkLoaded(cx, cz);
    }
}
