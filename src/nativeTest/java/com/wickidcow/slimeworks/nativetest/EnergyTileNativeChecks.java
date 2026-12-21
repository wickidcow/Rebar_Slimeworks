package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.ExplosionResult;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.wickidcow.slimeworks.nativetest.ProductionInternals.*;

/** Synthetic SW-EU balances on disposable Paper dispensers. Only disposable test fuel is consumed. */
final class EnergyTileNativeChecks {
    private static final Class<?> NODE = type("SlimeworksEnergyNetwork$Node");
    private static final Class<?> KIND = type("SlimeworksEnergyNetwork$Kind");
    private static final Class<?> POSITION = type("SlimeworksEnergyTopology$Position");
    private static final Class<?> READER = type("SlimeworksEnergyTopology$Reader");
    private static final Class<?> JOURNAL = type("SlimeworksEnergyTickJournal");
    private static final Class<?> STATE = type("SlimeworksEnergyTickJournal$State");
    private static final Class<?> PHASE = type("SlimeworksEnergyTickJournal$Phase");
    private static final Class<?> TICKET = type("SlimeworksEnergyTickJournal$Ticket");

    private EnergyTileNativeChecks() {}

    static BooleanSupplier verify(Block source, UUID sourceId, Block load, UUID loadId) {
        UUID epoch = UUID.randomUUID();
        var nodes = Map.of(sourceId, node(source, sourceId, true), loadId, node(load, loadId, false));
        Object state = construct(STATE, new Class<?>[]{UUID.class, long.class, long.class, long.class,
                        PHASE, Map.class, type("SlimeworksEnergyTickJournal$Intent")},
                epoch, 0L, -1L, 7L, constant(PHASE, "READY"), nodes, null);
        var allowed = new AtomicBoolean(true);
        var version = new AtomicLong(7);
        BiPredicate<UUID, Object> permits = (id, node) ->
                allowed.get() && epoch.equals(id) && nodes.containsValue(node);
        Object reader = construct(type("SlimeworksEnergyTileReader"),
                new Class<?>[]{World.class, STATE, LongSupplier.class, BiPredicate.class},
                source.getWorld(), state, (LongSupplier) version::get, permits);
        Object seed = invokeStatic(POSITION, "of", new Class<?>[]{NODE}, nodes.get(sourceId));
        Object proposal = invokeStatic(type("SlimeworksEnergyPreflight"), "propose",
                new Class<?>[]{POSITION, READER, long.class}, seed, reader, 1L);
        Object candidate = invoke(proposal, "candidate", new Class<?>[0]);
        if (candidate == null) throw new AssertionError("Loaded energy pair refused: " + proposal);
        var prepared = (Optional<?>) invokeStatic(JOURNAL, "prepare",
                new Class<?>[]{STATE, candidate.getClass(), READER}, state, candidate, reader);
        Object ticket = prepared.orElseThrow(() -> new AssertionError("No idle-tile proposal"));
        Object pending = invoke(ticket, "pending", new Class<?>[0]);
        BooleanSupplier current = () -> (boolean) invokeStatic(JOURNAL, "stillCurrent",
                new Class<?>[]{STATE, TICKET, READER}, pending, ticket, reader);
        if (!current.getAsBoolean()) throw new AssertionError("Idle energy pair changed");
        verifyLifecycle(source, load, ticket, epoch, reader);
        allowed.set(false);
        if (current.getAsBoolean()) throw new AssertionError("Revoked owner accepted");
        allowed.set(true);
        version.incrementAndGet();
        if (current.getAsBoolean()) throw new AssertionError("Stale topology accepted");
        // A separate reader with the original generation tests physical replacement
        // independently of the generation guard.
        Object physical = construct(type("SlimeworksEnergyTileReader"),
                new Class<?>[]{World.class, STATE, LongSupplier.class, BiPredicate.class},
                source.getWorld(), pending, (LongSupplier) () -> 7L, permits);
        BooleanSupplier unchanged = () -> (boolean) invokeStatic(JOURNAL, "stillCurrent",
                new Class<?>[]{STATE, TICKET, READER}, pending, ticket, physical);
        if (!unchanged.getAsBoolean()) throw new AssertionError("Pending tile pair lost its owner");

        // Probe an ungenerated, distant chunk directly. Never create it for the test.
        var world = source.getWorld();
        int x = -1_000_001, z = 1_000_001;
        if (world.isChunkLoaded(x >> 4, z >> 4)) throw new AssertionError("Expected unloaded probe");
        Object far = construct(POSITION, new Class<?>[]{UUID.class, int.class, int.class, int.class},
                world.getUID(), x, source.getY(), z);
        Object probe = invoke(physical, "probe", new Class<?>[]{POSITION}, far);
        if (!"UNKNOWN".equals(invoke(probe, "presence", new Class<?>[0]).toString()) ||
                world.isChunkLoaded(x >> 4, z >> 4)) throw new AssertionError("Unloaded energy probe was unsafe");
        return unchanged;
    }

    /** Exercise the installed fuel reader on actual inventory snapshots, including after a JVM restart. */
    static String verifyCoal(Block source, UUID sourceId, Block load, UUID loadId, UUID epoch) {
        var nodes = Map.of(sourceId, node(source, sourceId, true), loadId, node(load, loadId, false));
        Object state = construct(STATE, new Class<?>[]{UUID.class, long.class, long.class, long.class,
                        PHASE, Map.class, type("SlimeworksEnergyTickJournal$Intent")},
                epoch, 0L, -1L, 7L, constant(PHASE, "READY"), nodes, null);
        var allowed = new AtomicBoolean(true);
        var version = new AtomicLong(11);
        BiPredicate<UUID, Object> permits = (id, node) ->
                allowed.get() && epoch.equals(id) && nodes.containsValue(node);
        Object idle = construct(type("SlimeworksEnergyTileReader"),
                new Class<?>[]{World.class, STATE, LongSupplier.class, BiPredicate.class},
                source.getWorld(), state, (LongSupplier) () -> 7L, permits);
        Object seed = invokeStatic(POSITION, "of", new Class<?>[]{NODE}, nodes.get(sourceId));
        Object probe = invoke(idle, "probe", new Class<?>[]{POSITION}, seed);
        if (!"UNKNOWN".equals(invoke(probe, "presence", new Class<?>[0]).toString()))
            throw new AssertionError("Fuel leaked into ordinary idle transfer discovery");

        Object reader = invoke(idle, "coal", new Class<?>[]{UUID.class, int.class, LongSupplier.class, long.class},
                sourceId, 4, (LongSupplier) version::get, 10L);
        Object input = invoke(reader, "fuel", new Class<?>[]{UUID.class}, sourceId);
        if (input == null || invoke(reader, "fuel", new Class<?>[]{UUID.class}, loadId) != null)
            throw new AssertionError("Coal source did not match the selected generator");
        var fuelReader = type("SlimeworksEnergyFuel$Reader");
        var prepared = (Optional<?>) invokeStatic(type("SlimeworksEnergyFuel"), "prepare",
                new Class<?>[]{STATE, UUID.class, long.class, input.getClass(), fuelReader},
                state, UUID.randomUUID(), 8L, input, reader);
        Object plan = invoke(prepared.orElseThrow(), "plan", new Class<?>[0]);
        BooleanSupplier current = () -> (boolean) invoke(plan, "current", new Class<?>[]{fuelReader}, reader);
        if (!current.getAsBoolean() || !Integer.valueOf(3).equals(invoke(plan, "remainingItems", new Class<?>[0])) ||
                !Long.valueOf(20).equals(invoke(plan, "proposedAfter", new Class<?>[0])))
            throw new AssertionError("One-of-four coal projection failed");

        verifyFuelWatch(source, load, state, input, reader);
        var inventory = ((Dispenser) source.getState()).getInventory();
        var original = ItemStack.of(Material.COAL, 4);
        if (!original.equals(inventory.getItem(4))) throw new AssertionError("Fuel probe changed inventory");
        allowed.set(false);
        if (current.getAsBoolean()) throw new AssertionError("Revoked generator authorized fuel");
        allowed.set(true);
        inventory.setItem(4, ItemStack.of(Material.COAL, 3));
        Object smaller = invoke(reader, "fuel", new Class<?>[]{UUID.class}, sourceId);
        if (current.getAsBoolean() || smaller == null ||
                !invoke(input, "unitSha256", new Class<?>[0]).equals(invoke(smaller, "unitSha256", new Class<?>[0])))
            throw new AssertionError("Stack count must be separate from per-unit identity");
        var custom = original.clone();
        custom.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("otheraddon", "fuel"), PersistentDataType.STRING, "foreign"));
        inventory.setItem(4, custom);
        if (invoke(reader, "fuel", new Class<?>[]{UUID.class}, sourceId) != null ||
                !custom.equals(inventory.getItem(4))) throw new AssertionError("Custom fuel accepted or changed");
        inventory.setItem(4, original.clone());
        inventory.setItem(8, ItemStack.of(Material.COAL));
        if (current.getAsBoolean()) throw new AssertionError("Shared inventory accepted");
        inventory.setItem(8, null);
        if (!current.getAsBoolean()) throw new AssertionError("Controlled fuel fixture did not reset");
        version.incrementAndGet();
        if (current.getAsBoolean()) throw new AssertionError("Slot reuse accepted an old fuel plan");
        if (!Arrays.equals(original.serializeAsBytes(), inventory.getItem(4).serializeAsBytes()))
            throw new AssertionError("Coal image changed");
        return (String) invoke(input, "unitSha256", new Class<?>[0]);
    }

    private static void verifyFuelWatch(Block source, Block load, Object state, Object input, Object reader) {
        var indexType = type("SlimeworksEnergyIndex");
        Object index = construct(indexType, new Class<?>[0]);
        var listener = (Listener) construct(type("SlimeworksEnergyLifecycle"), new Class<?>[]{indexType}, index);
        var fuel = ((Dispenser) source.getState()).getInventory();
        var other = ((Dispenser) load.getState()).getInventory();
        var cancelled = new InventoryMoveItemEvent(fuel, ItemStack.of(Material.COAL), other, false);
        cancelled.setCancelled(true);
        try {
            Bukkit.getPluginManager().registerEvents(listener, Bukkit.getPluginManager().getPlugin("SlimeworksNativeChecks"));
            long tick = 20;
            for (Event event : List.of(new InventoryMoveItemEvent(fuel, ItemStack.of(Material.COAL), other, false),
                    new InventoryMoveItemEvent(other, ItemStack.of(Material.COAL), fuel, true),
                    new BlockDispenseEvent(source, ItemStack.of(Material.COAL), new Vector()),
                    new BlockExplodeEvent(source, source.getState(), List.of(), 1, ExplosionResult.DESTROY),
                    new BlockPistonExtendEvent(source.getRelative(0, 2, 0), List.of(), BlockFace.DOWN),
                    new ChunkUnloadEvent(source.getChunk(), true))) {
                var result = (Optional<?>) invoke(index, "prepareFuel",
                        new Class<?>[]{STATE, UUID.class, long.class, input.getClass(), type("SlimeworksEnergyFuel$Reader")},
                        state, UUID.randomUUID(), tick++, input, reader);
                var prepared = result.orElseThrow(() -> new AssertionError("Missing fuel watch"));
                deliver(listener, cancelled);
                deliver(listener, new BlockDispenseEvent(load, ItemStack.of(Material.COAL), new Vector()));
                if ((boolean) invoke(prepared, "cancelledBeforeWrite", new Class<?>[0]))
                    throw new AssertionError("Cancelled or unrelated event revoked fuel");
                deliver(listener, event);
                if (!(boolean) invoke(prepared, "cancelledBeforeWrite", new Class<?>[0]) ||
                        !(boolean) invoke(index, "cancelFuel", new Class<?>[]{prepared.getClass()}, prepared))
                    throw new AssertionError("Fuel survived " + event.getEventName());
            }
        } finally {
            HandlerList.unregisterAll(listener);
            invoke(index, "close", new Class<?>[0]);
        }
    }

    private static void verifyLifecycle(Block source, Block load, Object ticket, UUID epoch, Object reader) {
        var player = PoweredMachineLifecycleNativeChecks.player();
        var receiver = ((Dispenser) load.getState()).getInventory();
        var external = Bukkit.createInventory(null, 9);
        var cancelledMove = new InventoryMoveItemEvent(external, ItemStack.of(Material.COAL), receiver, true);
        cancelledMove.setCancelled(true);
        var cancelled = new WorldUnloadEvent(source.getWorld());
        cancelled.setCancelled(true);
        var above = source.getRelative(0, 1, 0);
        var outside = source.getRelative(0, 2, 0);
        var beyond = source.getRelative(0, 3, 0);
        var cancelledPush = new BlockPistonExtendEvent(beyond, List.of(outside), BlockFace.DOWN);
        cancelledPush.setCancelled(true);
        var cancelledPull = new BlockPistonRetractEvent(outside, List.of(), BlockFace.DOWN);
        cancelledPull.setCancelled(true);
        var unrelatedPush = new BlockPistonExtendEvent(outside, List.of(beyond), BlockFace.UP);
        var cancelledBlast = new EntityExplodeEvent(player, outside.getLocation(), List.of(load),
                1, ExplosionResult.DESTROY);
        cancelledBlast.setCancelled(true);
        var unrelatedBlast = new BlockExplodeEvent(outside, outside.getState(), List.of(outside),
                1, ExplosionResult.DESTROY);
        // Only the second replacement intersects the observed six-face boundary.
        var multi = new BlockMultiPlaceEvent(List.of(outside.getState(), above.getState()), source,
                ItemStack.of(Material.OAK_DOOR), player, true, EquipmentSlot.HAND);
        var oversized = new BlockMultiPlaceEvent(Collections.nCopies(17, outside.getState()), source,
                ItemStack.of(Material.OAK_DOOR), player, true, EquipmentSlot.HAND);
        var denied = new BlockPlaceEvent(above, above.getState(), source, ItemStack.of(Material.STONE),
                player, false, EquipmentSlot.HAND);
        var reservationType = type("SlimeworksEnergyStore$Reservation");
        var indexType = type("SlimeworksEnergyIndex");
        Object index = construct(indexType, new Class<?>[0]);
        var listener = (Listener) construct(type("SlimeworksEnergyLifecycle"), new Class<?>[]{indexType}, index);
        var manager = Bukkit.getPluginManager();
        try {
            manager.registerEvents(listener, manager.getPlugin("SlimeworksNativeChecks"));
            // Exercise the queue window with the same visible tiles and unchanged revision.
            var watchType = type("SlimeworksEnergyIndex$Watch");
            var state = invoke(ticket, "before", new Class<?>[0]);
            var observe = new Class<?>[]{STATE};
            var promote = new Class<?>[]{long.class, TICKET, watchType};
            var queued = ((Optional<?>) invoke(index, "observe", observe, state)).orElseThrow();
            deliver(listener, new ChunkUnloadEvent(source.getChunk(), true));
            if (!((boolean) invoke(queued, "revoked", new Class<?>[0])) ||
                    ((Optional<?>) invoke(index, "schedule", promote, 1L, ticket, queued)).isPresent())
                throw new AssertionError("Queued energy observation survived chunk unload");
            invoke(index, "discard", new Class<?>[]{watchType}, queued);

            var fresh = ((Optional<?>) invoke(index, "observe", observe, state)).orElseThrow();
            deliver(listener, cancelled);
            deliver(listener, denied);
            deliver(listener, new BlockBreakEvent(outside, player));
            var scheduled = (Optional<?>) invoke(index, "schedule", promote, 1L, ticket, fresh);
            Object waiting = scheduled.orElseThrow(() -> new AssertionError("Idle energy scheduling failed"));
            deliver(listener, multi);
            if (!"REVOKED".equals(invoke(waiting, "notice", new Class<?>[0]).toString()) ||
                    !(boolean) invoke(index, "cancel", new Class<?>[]{reservationType}, waiting))
                throw new AssertionError("Queued energy watch missed a placement");

            // The other endpoint has no world location. Only the consumer can revoke these moves.
            for (Event event : List.of(new InventoryMoveItemEvent(external, ItemStack.of(Material.COAL), receiver, true),
                    new InventoryMoveItemEvent(receiver, ItemStack.of(Material.COAL), external, false),
                    new BlockDispenseEvent(load, ItemStack.of(Material.COAL), new Vector()),
                    new BlockPistonExtendEvent(beyond, List.of(outside), BlockFace.DOWN),
                    new BlockPistonRetractEvent(outside, List.of(), BlockFace.DOWN),
                    new BlockPistonRetractEvent(beyond, List.of(above), BlockFace.UP),
                    new BlockPistonExtendEvent(outside, Collections.nCopies(17, beyond), BlockFace.UP),
                    new BlockExplodeEvent(outside, outside.getState(), List.of(outside, above),
                            1, ExplosionResult.DESTROY),
                    new EntityExplodeEvent(player, outside.getLocation(), List.of(outside, load),
                            1, ExplosionResult.DESTROY),
                    new EntityExplodeEvent(player, outside.getLocation(), Collections.nCopies(65, outside),
                            1, ExplosionResult.DESTROY),
                    new ChunkUnloadEvent(source.getChunk(), true),
                    new WorldUnloadEvent(source.getWorld()), new BlockBreakEvent(source, player), multi, oversized)) {
                // No disk on the server thread. JUnit exercises real writer-issued reservations.
                Object reservation = construct(reservationType, new Class<?>[]{TICKET}, ticket);
                if (!(boolean) invoke(index, "admit", new Class<?>[]{reservationType, UUID.class, READER},
                        reservation, epoch, reader)) throw new AssertionError("Idle energy admission failed");
                deliver(listener, cancelled);
                deliver(listener, cancelledMove);
                deliver(listener, cancelledBlast);
                deliver(listener, cancelledPush);
                deliver(listener, cancelledPull);
                deliver(listener, unrelatedPush);
                deliver(listener, unrelatedBlast);
                deliver(listener, denied);
                deliver(listener, new BlockBreakEvent(outside, player));
                if (!"NONE".equals(invoke(reservation, "notice", new Class<?>[0]).toString()))
                    throw new AssertionError("Cancelled or unrelated event revoked reservation");
                deliver(listener, event);
                if (!"REVOKED".equals(invoke(reservation, "notice", new Class<?>[0]).toString()))
                    throw new AssertionError("Energy reservation survived " + event.getEventName());
                if (!(boolean) invoke(index, "cancel", new Class<?>[]{reservationType}, reservation))
                    throw new AssertionError("Revoked watch was not retired");
            }
        } finally {
            HandlerList.unregisterAll(listener);
            invoke(index, "close", new Class<?>[0]);
        }
    }

    /** Only dispatch to the fixture listener. Never tell other plugins that a real chunk unloaded. */
    private static void deliver(Listener listener, Event event) {
        for (var handler : event.getHandlers().getRegisteredListeners()) {
            if (handler.getListener() != listener) continue;
            try {
                handler.callEvent(event);
                return;
            } catch (EventException failed) {
                throw new AssertionError("Energy lifecycle callback failed", failed);
            }
        }
        throw new AssertionError("Missing handler for " + event.getEventName());
    }

    /** Exercise the installed debit path on disposable tiles. Only the saved pair can attempt a smelt. */
    static FuelReceiptNativeChecks.Trial prepareDebit(Block block, UUID id, UUID epoch, UUID operation,
            Block load, UUID consumer, int count, String digest, boolean restart, Runnable finish) {
        return prepareDebit(block, id, epoch, operation, load, consumer, count, digest, restart, !restart, finish);
    }

    static FuelReceiptNativeChecks.Trial prepareDebit(Block block, UUID id, UUID epoch, UUID operation,
            Block load, UUID consumer, int count, String digest, boolean restart, boolean initialize, Runnable finish) {
        return prepareDebit(block, id, epoch, operation, load, consumer, count, digest, restart, initialize, finish, null);
    }

    static FuelReceiptNativeChecks.Trial prepareDebit(Block block, UUID id, UUID epoch, UUID operation,
            Block load, UUID consumer, int count, String digest, boolean restart, boolean initialize, Runnable finish,
            UUID cable) {
        var generator = node(block, id, true, consumer == null ? 10L : 0L);
        Map<UUID, Object> nodes;
        if (cable != null) {
            nodes = Map.of(id, generator, cable, bufferNode(block.getRelative(-1, 0, 0), cable, false),
                    consumer, bufferNode(load, consumer, true));
        } else {
            nodes = consumer == null ? Map.of(id, generator) : Map.of(id, generator, consumer, node(load, consumer, false));
        }
        Object ledger = construct(STATE, new Class<?>[]{UUID.class, long.class, long.class, long.class,
                        PHASE, Map.class, type("SlimeworksEnergyTickJournal$Intent")},
                epoch, 0L, -1L, 7L, constant(PHASE, "READY"), nodes, null);
        var allowed = new AtomicBoolean(true);
        BiPredicate<UUID, Object> permits = (owner, node) ->
                allowed.get() && epoch.equals(owner) && nodes.containsValue(node);
        Object idle = construct(type("SlimeworksEnergyTileReader"),
                new Class<?>[]{World.class, STATE, LongSupplier.class, BiPredicate.class},
                block.getWorld(), ledger, (LongSupplier) () -> 7L, permits);
        Object input = construct(type("SlimeworksEnergyFuel$Input"),
                new Class<?>[]{UUID.class, UUID.class, int.class, long.class, int.class,
                        String.class, String.class, long.class},
                epoch, id, 4, 11L, count, digest, "slimeworks:coal", 10L);
        Object plan = construct(type("SlimeworksEnergyFuel$Plan"),
                new Class<?>[]{STATE, UUID.class, long.class, input.getClass()}, ledger, operation, 8L, input);
        Object debit = construct(type("SlimeworksEnergyFuel$Debit"),
                new Class<?>[]{plan.getClass(), long.class, int.class, String.class},
                plan, 12L, count - 1, count == 1 ? "" : digest);
        if (initialize) {
            var inventory = ((Dispenser) block.getState()).getInventory();
            inventory.setItem(4, ItemStack.of(Material.COAL, count));
            for (String mode : List.of("revoked", "slot", "extra", "count")) {
                exerciseRefusal(block, id, count, ledger, input, idle, allowed, mode);
            }
        }
        var version = new AtomicLong(11);
        Object index = restart ? null : construct(type("SlimeworksEnergyIndex"), new Class<?>[0]);
        Object owner = invoke(idle, "coalOwner", new Class<?>[]{UUID.class, int.class, AtomicLong.class, long.class},
                id, 4, version, 10L);
        Object submission = restart ? null : ((Optional<?>) invoke(index, "prepareFuel",
                new Class<?>[]{STATE, UUID.class, long.class, input.getClass(), type("SlimeworksEnergyFuel$Reader")},
                ledger, operation, 8L, input, owner)).orElseThrow();
        // Inject a test-only save acknowledgement for the partial stack. The empty
        // stack remains debit-only. Neither test supplies a production save barrier.
        Object expected = count == 4 ? construct(type("SlimeworksEnergyFuel$Credit"),
                new Class<?>[]{debit.getClass(), long.class, long.class, long.class}, debit, 0L, 10L, 10L) : debit;
        var transfer = consumer == null ? null : new FuelReceiptNativeChecks.Transfer(consumer, load, idle, recovered -> {
            if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4))
                throw new AssertionError("Reservation chunk unloaded");
            checkStock(block, 3, 2);
            var inventory = ((Dispenser) load.getState()).getInventory();
            if (!inventory.isEmpty()) throw new AssertionError("Consumer was not empty");
            Object saved = invoke(idle, "savedCoal", new Class<?>[]{debit.getClass(), LongSupplier.class, Supplier.class},
                    debit, (LongSupplier) () -> 12L, (Supplier<Object>) () -> debit);
            long tick = Bukkit.getCurrentTick();
            Supplier<Optional<?>> request = () -> (Optional<?>) invoke(recovered, "preparePostedTransfer",
                    new Class<?>[]{long.class, long.class, expected.getClass(), type("SlimeworksEnergyFuel$SavedOwner")},
                    tick, restart ? 12L : 11L, expected, saved);
            if (!restart) {
                for (int slot = 0; slot < inventory.getSize(); slot++)
                    inventory.setItem(slot, ItemStack.of(Material.DIAMOND, 64));
                if (request.get().isPresent()) throw new AssertionError("Full consumer accepted");
                for (var stack : inventory.getContents())
                    if (!ItemStack.of(Material.DIAMOND, 64).equals(stack))
                        throw new AssertionError("Full consumer changed");
                inventory.clear();
            }
            // Prove that a replay refusal cannot pass simply because the saved reader is stale.
            var row = (Optional<?>) invoke(recovered, "reviewSavedFuel",
                    new Class<?>[]{long.class, type("SlimeworksEnergyFuel$Evidence"), type("SlimeworksEnergyFuel$SavedOwner")},
                    tick, expected, saved);
            if (row.isEmpty()) throw new AssertionError("Saved credit unavailable before reservation check");
            var result = request.get();
            checkStock(block, 3, 2);
            if (!inventory.isEmpty()) throw new AssertionError("Transfer produced physical output");
            return result;
        });
        return new FuelReceiptNativeChecks.Trial(epoch, id, ledger, submission, debit, expected, transfer, evidence -> {
            if (Bukkit.getWorld(block.getWorld().getUID()) != block.getWorld() ||
                    !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4))
                throw new AssertionError("Debit fixture unloaded during worker handoff");
            if (!restart) {
                var signature = new Class<?>[]{long.class, evidence.getClass(), type("SlimeworksEnergyFuel$Owner")};
                if (!(boolean) invoke(index, "debitFuel", signature, 9L, evidence, owner) ||
                        (boolean) invoke(index, "debitFuel", signature, 9L, evidence, owner) || version.get() != 12)
                    throw new AssertionError("Forced reservation did not debit exactly once");
                checkStock(block, count - 1, 2);
            }
            checkDebit(block, id, count, generator, idle, allowed, plan, debit,
                    restart ? (FuelReceiptNativeChecks.Review) evidence : null);
            finish.run();
        }, restart || count != 4 ? null : hold -> {
            Object saved = invoke(idle, "savedCoal", new Class<?>[]{debit.getClass(), LongSupplier.class, Supplier.class},
                    debit, (LongSupplier) version::get, (Supplier<Object>) () -> debit);
            var signature = new Class<?>[]{long.class, hold.getClass(), type("SlimeworksEnergyFuel$SavedOwner")};
            if (!(boolean) invoke(index, "confirmFuelSave", signature, 10L, hold, saved) ||
                    (boolean) invoke(index, "confirmFuelSave", signature, 10L, hold, saved))
                throw new AssertionError("Expected one confirmation for the marked partial stack");
            checkStock(block, count - 1, 2);
        }, () -> {
            if (index != null) invoke(index, "close", new Class<?>[0]);
        });
    }

    private static void checkDebit(Block block, UUID id, int count, Object generator, Object idle,
                                   AtomicBoolean allowed, Object plan, Object debit,
                                   FuelReceiptNativeChecks.Review recovered) {
        var key = new NamespacedKey("slimeworks", "powered_fuel_debit_v1");
        Object seed = invokeStatic(POSITION, "of", new Class<?>[]{NODE}, generator);
        Object probe = invoke(idle, "probe", new Class<?>[]{POSITION}, seed);
        if (!"UNKNOWN".equals(invoke(probe, "presence", new Class<?>[0]).toString()))
            throw new AssertionError("Debit marker admitted to idle discovery");
        var revision = new AtomicLong(12);
        var proof = new AtomicBoolean(false);
        Object saved = invoke(idle, "savedCoal", new Class<?>[]{debit.getClass(), LongSupplier.class, Supplier.class},
                debit, (LongSupplier) revision::get, (Supplier<Object>) () -> proof.get() ? debit : null);
        var signature = new Class<?>[]{UUID.class, int.class};
        BooleanSupplier matches = () -> debit.equals(invoke(saved, "savedDebit", signature, id, 4));
        if (matches.getAsBoolean()) throw new AssertionError("Tile alone proved a saved debit");
        if (recovered == null) return;
        Object receipt = recovered.trial().expected();
        Object index = recovered.index();
        long tick = Bukkit.getCurrentTick();
        var review = new Class<?>[]{long.class, type("SlimeworksEnergyFuel$Evidence"),
                type("SlimeworksEnergyFuel$SavedOwner")};
        Supplier<Optional<?>> balance = () -> (Optional<?>) invoke(index, "reviewSavedFuel", review, tick, receipt, saved);
        if (balance.get().isPresent()) throw new AssertionError("Restart accepted a tile without save proof");
        proof.set(true);
        Object row = balance.get().orElseThrow(() -> new AssertionError("Missing saved generator review"));
        recovered.checkBalance(row, count == 4 ? 10L : 0L);
        revision.incrementAndGet();
        if (balance.get().isPresent()) throw new AssertionError("Restart accepted a newer slot revision");
        revision.set(12);
        if (((Optional<?>) invoke(index, "reviewSavedFuel", review, tick, count == 4 ? debit : plan, saved)).isPresent())
            throw new AssertionError("Earlier receipt stage accepted");
        if ((boolean) invoke(index, "watchingFuel", new Class<?>[0]))
            throw new AssertionError("Restart left a fuel watch attached");
        Object component = invokeStatic(type("SlimeworksEnergyTopology"), "discover",
                new Class<?>[]{POSITION, READER}, seed, saved);
        if (!matches.getAsBoolean() || !"COMPLETE".equals(invoke(component, "status", new Class<?>[0]).toString()))
            throw new AssertionError("Saved coal debit did not survive restart for count " + count);
        if (invoke(saved, "savedDebit", signature, id, 3) != null ||
                invoke(saved, "savedDebit", signature, UUID.randomUUID(), 4) != null)
            throw new AssertionError("Debit accepted for wrong slot or owner");
        allowed.set(false);
        if (matches.getAsBoolean()) throw new AssertionError("Revoked debit authorized");
        allowed.set(true);
        revision.incrementAndGet();
        if (matches.getAsBoolean()) throw new AssertionError("Stale slot revision accepted");
        revision.set(12);
        var inventory = ((Dispenser) block.getState()).getInventory();
        inventory.setItem(0, ItemStack.of(Material.COAL));
        if (matches.getAsBoolean()) throw new AssertionError("Shared inventory accepted");
        inventory.setItem(0, null);
        inventory.setItem(4, ItemStack.of(Material.COAL, count));
        if (matches.getAsBoolean()) throw new AssertionError("Refilled slot accepted");
        inventory.setItem(4, count == 1 ? null : ItemStack.of(Material.COAL, count - 1));
        if (!matches.getAsBoolean()) throw new AssertionError("Restored debit fixture unavailable");
        var tile = (Dispenser) block.getState();
        byte[] marker = tile.getPersistentDataContainer().get(key, PersistentDataType.BYTE_ARRAY);
        marker[0] ^= 1;
        tile.getPersistentDataContainer().set(key, PersistentDataType.BYTE_ARRAY, marker);
        if (!tile.update(false, false) || matches.getAsBoolean())
            throw new AssertionError("Changed debit marker accepted");
        marker[0] ^= 1;
        tile.getPersistentDataContainer().set(key, PersistentDataType.BYTE_ARRAY, marker);
        if (!tile.update(false, false) || !matches.getAsBoolean())
            throw new AssertionError("Could not restore disposable debit marker");
    }

    private static void exerciseRefusal(Block block, UUID id, int count,
                                      Object ledger, Object input, Object idle, AtomicBoolean allowed, String mode) {
        var version = new AtomicLong(11);
        Object owner = invoke(idle, "coalOwner", new Class<?>[]{UUID.class, int.class, AtomicLong.class, long.class},
                id, 4, version, 10L);
        Object index = construct(type("SlimeworksEnergyIndex"), new Class<?>[0]);
        var inventory = ((Dispenser) block.getState()).getInventory();
        try {
            var prepared = (Optional<?>) invoke(index, "prepareFuel",
                    new Class<?>[]{STATE, UUID.class, long.class, input.getClass(), type("SlimeworksEnergyFuel$Reader")},
                    ledger, UUID.randomUUID(), 8L, input, owner);
            // Only veto cases simulate a reservation. The actual decrement requires a forced intent.
            Object submission = prepared.orElseThrow();
            if (!(boolean) invoke(submission, "claim", new Class<?>[0])) throw new AssertionError("Claim refused");
            Object hold = construct(type("SlimeworksEnergyStore$FuelReservation"),
                    new Class<?>[]{submission.getClass()}, submission);
            switch (mode) {
                case "revoked" -> allowed.set(false);
                case "slot" -> version.incrementAndGet();
                case "extra" -> inventory.setItem(0, ItemStack.of(Material.DIAMOND));
                case "count" -> inventory.setItem(4, ItemStack.of(Material.COAL, count + 1));
            }
            var signature = new Class<?>[]{long.class, hold.getClass(), type("SlimeworksEnergyFuel$Owner")};
            long before = version.get();
            if ((boolean) invoke(index, "debitFuel", signature, 8L, hold, owner) ||
                    (boolean) invoke(index, "debitFuel", signature, 8L, hold, owner))
                throw new AssertionError("Incorrect debit or replay: " + mode);
            if (version.get() != before) throw new AssertionError("Veto advanced revision");
            checkStock(block, count + (mode.equals("count") ? 1 : 0), 1);
            if (mode.equals("extra")) {
                if (!ItemStack.of(Material.DIAMOND).equals(inventory.getItem(0)))
                    throw new AssertionError("Unrelated stock changed");
                inventory.setItem(0, null);
            }
            if (mode.equals("count")) inventory.setItem(4, ItemStack.of(Material.COAL, count));
        } finally {
            allowed.set(true);
            invoke(index, "close", new Class<?>[0]);
        }
    }

    private static void checkStock(Block block, int expected, int keys) {
        var tile = (Dispenser) block.getState();
        var stock = tile.getInventory().getItem(4);
        if ((expected == 0 ? stock != null && !stock.isEmpty() : !ItemStack.of(Material.COAL, expected).equals(stock)) ||
                tile.getPersistentDataContainer().getKeys().size() != keys)
            throw new AssertionError("Incorrect generator stock or marker");
    }

    private static Object bufferNode(Block block, UUID id, boolean capacitor) {
        return construct(NODE, new Class<?>[]{UUID.class, UUID.class, int.class, int.class, int.class,
                        KIND, long.class, long.class, long.class, long.class, long.class, int.class},
                id, block.getWorld().getUID(), block.getX(), block.getY(), block.getZ(),
                constant(KIND, capacitor ? "CAPACITOR" : "CABLE"), capacitor ? 2L : 0L, capacitor ? 8L : 0L,
                capacitor ? 4L : 0L, capacitor ? 3L : 0L, 0L, 0);
    }

    private static Object node(Block block, UUID id, boolean generator) {
        return node(block, id, generator, generator ? 10L : 0L);
    }

    private static Object node(Block block, UUID id, boolean generator, long stored) {
        return construct(NODE, new Class<?>[]{UUID.class, UUID.class, int.class, int.class, int.class,
                        KIND, long.class, long.class, long.class, long.class, long.class, int.class},
                id, block.getWorld().getUID(), block.getX(), block.getY(), block.getZ(),
                constant(KIND, generator ? "GENERATOR" : "CONSUMER"),
                stored, generator ? 20L : 0L, 0L, generator ? 6L : 0L, generator ? 0L : 5L, 0);
    }

    private static Object constant(Class<?> type, String name) {
        for (Object value : type.getEnumConstants()) if (name.equals(value.toString())) return value;
        throw new AssertionError("Missing enum member " + name);
    }
}
