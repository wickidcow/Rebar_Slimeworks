package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Disposable real Paper tile test of the installed, inactive empty-install
 * rollback and saved coal/furnace checks. The last boot verifies the paid
 * inventory and marker before retiring the two disposable tiles.
 */
final class PoweredEmptyInstallationNativeChecks {
    private static final Class<?> STORE = ProductionInternals.type("PoweredTileOwnershipStore");
    private static final Class<?> PROVISION = ProductionInternals.type("PoweredTileOwnershipStore$Provision");
    private static final NamespacedKey SAVED_OWNER =
            new NamespacedKey("slimeworksnativechecks", "powered_empty_owner_v1");
    private static final NamespacedKey INSTALLATION =
            new NamespacedKey("slimeworks", "powered_installation_v1");
    private static final NamespacedKey CLAIM =
            new NamespacedKey("slimeworks", "powered_intake_claim_v1");
    private static final NamespacedKey SAVED_FUEL =
            new NamespacedKey("slimeworksnativechecks", "generator_fuel_v1");
    static final int X = 93, Z_RESTART = 140;
    private static final int Z_NOW = 139, Z_FUEL = 141;

    private PoweredEmptyInstallationNativeChecks() {}

    static void stage(World world, Logger logger) {
        Block now = target(world, Z_NOW), saved = target(world, Z_RESTART);
        require(now.getType().isAir() && saved.getType().isAir(),
                "Empty installation test must not replace an existing block");
        require(!saved.getChunk().getPersistentDataContainer().has(SAVED_OWNER),
                "Previous empty-install evidence still exists");
        now.setType(Material.DISPENSER, false);
        saved.setType(Material.DISPENSER, false);
        try {
            UUID first = newInstallation(now);
            UUID persisted = newInstallation(saved);
            var energy = EnergyTileNativeChecks.verify(now, first, saved, persisted);
            require("STALE".equals(withdraw(now, UUID.randomUUID())) &&
                    first.equals(installed(now)),
                    "Foreign UUID removed a different installation");

            var inv = ((Dispenser) now.getState()).getInventory();
            inv.setItem(0, ItemStack.of(Material.DIAMOND));
            require(!energy.getAsBoolean(), "Occupied generator accepted by idle reader");
            require("STALE".equals(withdraw(now, first)) &&
                    inv.getItem(0).getType() == Material.DIAMOND,
                    "Occupied installation cleared its marker or deleted items");
            inv.clear();

            var foreign = new NamespacedKey("otheraddon", "storage_owner");
            var tile = (Dispenser) now.getState();
            tile.getPersistentDataContainer().set(foreign,
                    PersistentDataType.STRING, "must-survive");
            require(tile.update(false, false), "Could not stage foreign owner metadata");
            require(!energy.getAsBoolean(), "Foreign-owned generator accepted by idle reader");
            require("STALE".equals(withdraw(now, first)) &&
                    "must-survive".equals(((Dispenser) now.getState())
                            .getPersistentDataContainer().get(foreign, PersistentDataType.STRING)),
                    "Foreign tile metadata was removed during rollback");
            tile = (Dispenser) now.getState();
            tile.getPersistentDataContainer().remove(foreign);
            require(tile.update(false, false), "Could not restore clean unclaimed tile");

            require("APPLIED".equals(withdraw(now, first)) &&
                    ((Dispenser) now.getState()).getPersistentDataContainer().getKeys().isEmpty() &&
                    ((Dispenser) now.getState()).getInventory().isEmpty(),
                    "Pristine owner rollback did not remove exactly the installation marker");
            require("STALE".equals(withdraw(now, first)),
                    "Repeated empty-install withdrawal was allowed");
            UUID second = newInstallation(now);
            require(!energy.getAsBoolean(), "Replacement generator inherited old energy");
            require(!second.equals(first) &&
                    "STALE".equals(withdraw(now, first)) &&
                    second.equals(installed(now)) &&
                    "APPLIED".equals(withdraw(now, second)),
                    "Old token withdrew a later installation at the same position");

            // Wrong primitive type must never be decoded as an empty marker.
            tile = (Dispenser) now.getState();
            tile.getPersistentDataContainer().set(
                    INSTALLATION, PersistentDataType.INTEGER, 99);
            require(tile.update(false, false), "Could not stage wrong-typed owner marker");
            require("STALE".equals(withdraw(now, second)) &&
                    Integer.valueOf(99).equals(((Dispenser) now.getState())
                            .getPersistentDataContainer().get(INSTALLATION,
                                    PersistentDataType.INTEGER)),
                    "Corrupt installation marker was silently erased");
            saved.getChunk().getPersistentDataContainer().set(
                    SAVED_OWNER, PersistentDataType.STRING, persisted.toString());
            require(persisted.equals(installed(saved)) &&
                    ((Dispenser) saved.getState()).getInventory().isEmpty(),
                    "Saved installation was not a pristine and distinct tile");
        } finally {
            now.setType(Material.AIR, false);
            // Leave the pristine second owner for clean restart.
        }
        Block generator = target(world, Z_FUEL);
        var chunk = saved.getChunk().getPersistentDataContainer();
        require(generator.getType().isAir() && !chunk.has(SAVED_FUEL), "Occupied coal fixture");
        generator.setType(Material.DISPENSER, false);
        UUID id = newInstallation(generator), epoch = UUID.randomUUID();
        ((Dispenser) generator.getState()).getInventory().setItem(4, ItemStack.of(Material.COAL, 4));
        String digest = EnergyTileNativeChecks.verifyCoal(generator, id, saved, installed(saved), epoch);
        chunk.set(SAVED_FUEL, PersistentDataType.STRING, id + "/" + epoch + "/" + digest);
        logger.info("SLIMEWORKS_NATIVE_ENERGY_COAL_STAGED");
        logger.info("SLIMEWORKS_NATIVE_POWERED_EMPTY_WITHDRAW_STAGED (foreign, filled, corrupt and replay refusal)");
    }

    static void verifyClaimProtected(Block claimed, UUID owner) {
        var tile = (Dispenser) claimed.getState();
        var beforePdc = tile.getPersistentDataContainer()
                .get(CLAIM, PersistentDataType.BYTE_ARRAY);
        require(beforePdc != null && beforePdc.length > 0,
                "Expected a real claim in the protected rollback test");
        var inv = tile.getInventory();
        ItemStack[] before = copy(inv.getContents());
        require("STALE".equals(withdraw(claimed, owner)) &&
                Arrays.equals(beforePdc, ((Dispenser) claimed.getState())
                        .getPersistentDataContainer().get(CLAIM, PersistentDataType.BYTE_ARRAY)),
                "Claimed tile lost ownership despite reserved ingredients");
        // Even if some other plugin has emptied the real inventory, the
        // immutable claim marker takes priority over any empty-slot guess.
        try {
            inv.clear();
            require("STALE".equals(withdraw(claimed, owner)) &&
                    Arrays.equals(beforePdc, ((Dispenser) claimed.getState())
                            .getPersistentDataContainer().get(CLAIM,
                                    PersistentDataType.BYTE_ARRAY)),
                    "Claimed but now-empty tile was incorrectly released");
        } finally {
            inv.setContents(before);
        }
        require(Arrays.equals(before, inv.getContents()) &&
                owner.equals(installed(claimed)),
                "Rollback test changed an existing machine's owner or source");
    }

    static void verifyRestart(World world, Logger logger) {
        Block saved = target(world, Z_RESTART);
        require(saved.getType() == Material.DISPENSER,
                "Pristine unclaimed installation did not survive saved-world restart");
        var chunk = saved.getChunk().getPersistentDataContainer();
        String expected = chunk.get(SAVED_OWNER, PersistentDataType.STRING);
        require(expected != null, "Missing prior-JVM owner evidence");
        UUID original = UUID.fromString(expected);
        require(original.equals(installed(saved)) &&
                ((Dispenser) saved.getState()).getInventory().isEmpty() &&
                ((Dispenser) saved.getState()).getPersistentDataContainer().getKeys().size() == 1,
                "Save/restart changed the empty machine installation");

        Block generator = target(world, Z_FUEL);
        String[] evidence = chunk.getOrDefault(SAVED_FUEL, PersistentDataType.STRING, "").split("/");
        require(evidence.length == 3 && generator.getType() == Material.DISPENSER &&
                installed(generator).toString().equals(evidence[0]), "Generator owner changed across restart");
        UUID id = UUID.fromString(evidence[0]);
        String digest = EnergyTileNativeChecks.verifyCoal(generator, id, saved, original, UUID.fromString(evidence[1]));
        require(digest.equals(evidence[2]), "Normalized fuel changed across restart");
        ((Dispenser) generator.getState()).getInventory().setItem(4, null);
        require("APPLIED".equals(withdraw(generator, id)), "Fuel fixture did not retire cleanly");
        generator.setType(Material.AIR, false);
        chunk.remove(SAVED_FUEL);
        logger.info("SLIMEWORKS_NATIVE_ENERGY_COAL_RESTART_PASS");

        Block peer = target(world, Z_NOW);
        require(peer.getType().isAir(), "Restart energy fixture must not replace a block");
        peer.setType(Material.DISPENSER, false);
        try {
            UUID peerId = newInstallation(peer);
            var energy = EnergyTileNativeChecks.verify(peer, peerId, saved, original);
            require("APPLIED".equals(withdraw(peer, peerId)) && !energy.getAsBoolean(),
                    "Withdrawn generator retained its energy ownership");
        } finally {
            peer.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_ENERGY_TILE_RESTART_PASS");

        require("APPLIED".equals(withdraw(saved, original)) &&
                ((Dispenser) saved.getState()).getPersistentDataContainer().getKeys().isEmpty(),
                "Loaded but unclaimed installation could not be withdrawn after restart");
        UUID replacement = newInstallation(saved);
        require(!replacement.equals(original) &&
                "STALE".equals(withdraw(saved, original)) &&
                replacement.equals(installed(saved)),
                "Previous JVM's owner token was accepted after reprovisioning");
        require("APPLIED".equals(withdraw(saved, replacement)),
                "New installation could not be cleanly released");
        chunk.remove(SAVED_OWNER);
        saved.setType(Material.AIR, false);
        logger.info("SLIMEWORKS_NATIVE_POWERED_EMPTY_WITHDRAW_RESTART_PASS (saved owner, no claim, old token rejected)");
    }

    // A fresh test JVM may start outside the saved fixture chunk. Ask Paper for
    // that single existing chunk before taking the shared ticket. Never generate it.
    static void whenDebitChunkReady(org.bukkit.plugin.java.JavaPlugin plugin, Runnable start) {
        World world = org.bukkit.Bukkit.getWorlds().getFirst();
        int x = X >> 4, z = Z_RESTART >> 4;
        if (world.isChunkLoaded(x, z)) {
            start.run();
            return;
        }
        world.getChunkAtAsync(x, z, false).thenAccept(chunk -> {
            if (!org.bukkit.Bukkit.isPrimaryThread() || chunk == null || !plugin.isEnabled()
                    || chunk.getWorld() != world || chunk.getX() != x || chunk.getZ() != z)
                throw new AssertionError("Saved debit fixture unavailable");
            start.run();
        }).exceptionally(failure -> {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
            return null;
        });
    }

    // Both debit tiles, the consumer and all their faces lie inside this one fixture chunk.
    // Do not acquire a ticket for a missing chunk or remove another test's ticket.
    static Runnable retainDebitChunk(World world, org.bukkit.plugin.java.JavaPlugin plugin) {
        int x = X >> 4, z = Z_RESTART >> 4;
        if (!world.isChunkLoaded(x, z) || !world.addPluginChunkTicket(x, z, plugin))
            throw new AssertionError("Cannot retain the loaded debit fixture");
        return () -> require(world.removePluginChunkTicket(x, z, plugin), "Lost debit fixture ticket");
    }

    static void reservationWitness(FuelReceiptNativeChecks site, World world, String digest, boolean restart) {
        require(world.isChunkLoaded(site.blockX >> 4, Z_RESTART >> 4), "Missing reservation witness chunk");
        var chunk = world.getChunkAt(site.blockX >> 4, Z_RESTART >> 4).getPersistentDataContainer();
        var key = site.key("reserved_roster_v5");
        if (restart) {
            // Retain the independent pin across the order save and the interrupted payment.
            require(digest.equals(chunk.get(key, PersistentDataType.STRING)), "World and reservation pin disagree");
        } else {
            require(!chunk.has(key), "Existing reservation witness");
            chunk.set(key, PersistentDataType.STRING, digest);
        }
    }

    private static Block debitTarget(FuelReceiptNativeChecks site, World world) {
        require(world.isChunkLoaded(site.blockX >> 4, Z_RESTART >> 4), "Missing furnace chunk");
        return world.getBlockAt(site.blockX, world.getMaxHeight() - 25, Z_RESTART);
    }

    // The world witness is stored separately from the worker file. Both chunk
    // metadata and tile contents still share a save, so this tests clean restart only.
    static FuelReceiptNativeChecks.Trial debitFixture(FuelReceiptNativeChecks site, World world, int count, boolean restart) {
        Block block = debitTarget(site, world).getRelative(count == 4 ? -5 : -2, 0, 0);
        Block load = count == 4 ? block.getRelative(-1, 0, 0) : null;
        var key = site.key("saved_coal_" + count);
        var chunk = block.getChunk().getPersistentDataContainer();
        String digest = (String) ProductionInternals.invokeStatic(ProductionInternals.type("SlimeworksEnergyFuel"),
                "unitDigest", new Class<?>[]{byte[].class}, ItemStack.of(Material.COAL).serializeAsBytes());
        if (!restart) {
            require(block.getType().isAir() && !chunk.has(key), "Occupied debit fixture");
            block.setType(Material.DISPENSER, false);
            UUID id = newInstallation(block), epoch = UUID.randomUUID(), operation = UUID.randomUUID();
            if (load != null) {
                require(load.getType().isAir(), "Occupied reservation consumer");
                load.setType(Material.DISPENSER, false);
            }
            UUID consumer = load == null ? null : newInstallation(load);
            return EnergyTileNativeChecks.prepareDebit(block, id, epoch, operation, load, consumer, count, digest, false, () -> {
                require("STALE".equals(withdraw(block, id)), "Debited generator released as empty");
                chunk.set(key, PersistentDataType.STRING, id + "/" + epoch + "/" + operation +
                        (consumer == null ? "" : "/" + consumer));
            });
        }
        String[] proof = chunk.getOrDefault(key, PersistentDataType.STRING, "").split("/");
        require(proof.length == (load == null ? 3 : 4) && block.getType() == Material.DISPENSER &&
                installed(block).toString().equals(proof[0]), "Saved generator identity lost");
        UUID consumer = load == null ? null : UUID.fromString(proof[3]);
        if (load != null) require(load.getType() == Material.DISPENSER && consumer.equals(installed(load)),
                "Saved consumer identity lost");
        return EnergyTileNativeChecks.prepareDebit(block, UUID.fromString(proof[0]), UUID.fromString(proof[1]),
                UUID.fromString(proof[2]), load, consumer, count, digest, true, () -> {
                    if (load != null) {
                        require(consumer.equals(installed(load)) && ((Dispenser) load.getState()).getInventory().isEmpty(),
                                "Reservation changed the consumer");
                        return; // Paid smelt and its later restart check own this pair.
                    }
                    // Preserve the debit-only fixture for the independent receipt set on every boot.
                    require(((Dispenser) block.getState()).getInventory().isEmpty(), "Unexpected debit remainder");
                });
    }

    static void checkSmelt(FuelReceiptNativeChecks site, World world, String stagedPin) {
        Block generator = debitTarget(site, world).getRelative(-5, 0, 0);
        Block load = generator.getRelative(-1, 0, 0);
        var chunk = generator.getChunk().getPersistentDataContainer();
        var key = site.key("saved_coal_4");
        var witness = site.key("paid_smelt");
        var marker = new NamespacedKey("slimeworks", "powered_smelt_v1");
        var proof = chunk.getOrDefault(key, PersistentDataType.STRING, "").split("/");
        require(proof.length == 4 && installed(generator).toString().equals(proof[0])
                && installed(load).toString().equals(proof[3]), "Changed furnace installations");
        String pin = stagedPin == null ? chunk.get(witness, PersistentDataType.STRING) : stagedPin;
        var tile = (Dispenser) load.getState();
        require(pin != null && pin.length() == 64 && (proof[2] + "/1/" + pin).equals(
                tile.getPersistentDataContainer().get(marker, PersistentDataType.STRING)), "Wrong smelt receipt");
        var furnace = tile.getSnapshotInventory();
        var fuel = ((Dispenser) generator.getState()).getSnapshotInventory();
        for (int slot = 0; slot < 9; slot++) {
            if (slot == 4) {
                require(ItemStack.of(Material.GLASS).equals(furnace.getItem(slot))
                        && ItemStack.of(Material.COAL, 3).equals(fuel.getItem(slot)), "Smelt did not conserve items");
            } else {
                require((furnace.getItem(slot) == null || furnace.getItem(slot).isEmpty())
                        && (fuel.getItem(slot) == null || fuel.getItem(slot).isEmpty()), "Unexpected smelt output");
            }
        }
        if (stagedPin != null) {
            if (chunk.has(witness))
                require(pin.equals(chunk.get(witness, PersistentDataType.STRING)), "Conflicting saved smelt pin");
            else chunk.set(witness, PersistentDataType.STRING, pin);
        }
    }

    static void completedBatch(FuelReceiptNativeChecks site, World world, boolean cleanup) {
        Block generator = debitTarget(site, world).getRelative(-5, 0, 0);
        Block load = generator.getRelative(-1, 0, 0);
        var furnace = ((Dispenser) load.getState()).getSnapshotInventory();
        require(((Dispenser) generator.getState()).getSnapshotInventory().isEmpty(), "Fuel remains");
        for (int slot = 0; slot < 9; slot++) {
            var item = furnace.getItem(slot);
            require(slot == 4 ? ItemStack.of(Material.GLASS, 8).equals(item)
                    : item == null || item.isEmpty(), "Batch inventory drift");
        }
        if (!cleanup) return;
        var chunk = generator.getChunk().getPersistentDataContainer();
        for (var name : java.util.List.of("saved_coal_4", "saved_coal_1", "paid_smelt"))
            chunk.remove(site.key(name));
        load.setType(Material.AIR, false);
        generator.setType(Material.AIR, false);
        debitTarget(site, world).getRelative(-2, 0, 0).setType(Material.AIR, false);
    }

    static UUID newInstallation(Block block) {
        Object provision = ProductionInternals.invokeStatic(
                STORE, "provisionFresh", new Class<?>[]{Block.class}, block);
        require(PROVISION == provision.getClass(), "Wrong production provisioning class");
        require("APPLIED".equals(ProductionInternals.invoke(
                        provision, "outcome", new Class<?>[0]).toString()),
                "Could not provision a fresh empty test tile");
        return (UUID) ProductionInternals.invoke(provision,
                "installation", new Class<?>[0]);
    }

    private static String withdraw(Block block, UUID uuid) {
        return ProductionInternals.invokeStatic(STORE, "withdrawEmptyInstallation",
                new Class<?>[]{Block.class, UUID.class}, block, uuid).toString();
    }

    private static UUID installed(Block block) {
        return (UUID) ProductionInternals.invokeStatic(STORE, "readInstallation",
                new Class<?>[]{Block.class}, block);
    }

    private static ItemStack[] copy(ItemStack[] source) {
        return Arrays.stream(source).map(x -> x == null ? null : x.clone())
                .toArray(ItemStack[]::new);
    }

    private static Block target(World world, int z) {
        return world.getBlockAt(X, world.getMaxHeight() - 25, z);
    }

    private static void require(boolean allowed, String message) {
        if (!allowed) throw new AssertionError(message);
    }
}
