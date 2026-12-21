package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.TileState;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Single-tile, owning-main-thread compare-and-replace gate for input ownership.
 *
 * This is an internal, inactive adapter. Bukkit TileState.update() and reading
 * its PDC afterward are NOT durable disk acknowledgements, and do not provide
 * atomicity with separate inventory, chunk, or energy writes. A reported
 * UNCERTAIN write must not be rolled back or retried automatically.
 *
 * A genuine future placement path must assign a fresh installation UUID; a
 * changed block/UUID may not inherit a prior reservation.
 */
final class PoweredTileOwnershipStore {
    private static final NamespacedKey INSTALLATION =
            new NamespacedKey("slimeworks", "powered_installation_v1");
    private static final NamespacedKey CLAIM =
            new NamespacedKey("slimeworks", "powered_intake_claim_v1");

    private static final NamespacedKey FUEL_DEBIT =
            new NamespacedKey("slimeworks", "powered_fuel_debit_v1");

    private PoweredTileOwnershipStore() {}

    enum Outcome { APPLIED, STALE, INVALID, UNCERTAIN }

    /** UUID is exposed only after a fresh physical tile read verifies it. */
    record Provision(Outcome outcome, UUID installation) {
        Provision {
            Objects.requireNonNull(outcome);
            if ((outcome == Outcome.APPLIED) != (installation != null))
                throw new IllegalArgumentException("Unverified installation identity");
        }
    }

    /**
     * Test-only first step for a freshly placed, EMPTY real Dispenser tile.
     * The installation UUID is generated here, never imported from an item,
     * recipe, old claim, client tag or user-selected value.
     *
     * No token is returned on failed or uncertain updates. An uncertain tile
     * must be inspected/reconciled, never re-provisioned automatically.
     */
    static Provision provisionFresh(Block block) {
        Dispenser state = rawDispenser(block);
        if (state == null) return new Provision(Outcome.INVALID, null);
        var pdc = state.getPersistentDataContainer();
        // Refuse all foreign, previous or one-sided PDC state. An owner
        // adoption/migration path needs explicit separately reviewed logic.
        if (!pdc.getKeys().isEmpty()) return new Provision(Outcome.STALE, null);
        for (ItemStack item : state.getInventory().getContents())
            if (item != null && !item.getType().isAir())
                return new Provision(Outcome.STALE, null);

        UUID fresh = UUID.randomUUID();
        pdc.set(INSTALLATION, PersistentDataType.STRING, fresh.toString());
        try {
            if (!state.update(false, false)) return new Provision(Outcome.UNCERTAIN, null);
            Dispenser after = rawDispenser(block);
            if (after == null) return new Provision(Outcome.UNCERTAIN, null);
            var saved = after.getPersistentDataContainer();
            return saved.getKeys().size() == 1 &&
                    fresh.toString().equals(saved.get(INSTALLATION, PersistentDataType.STRING))
                    ? new Provision(Outcome.APPLIED, fresh)
                    : new Provision(Outcome.UNCERTAIN, null);
        } catch (RuntimeException uncertain) {
            return new Provision(Outcome.UNCERTAIN, null);
        }
    }

    /**
     * Withdraw ONLY a pristine, never-claimed machine installation. This is
     * intended for a future cancelled/aborted placement, before any work or
     * player item transaction. Once a claim, any item, or foreign tile key is
     * present, the machine must use explicit reconciled retirement instead.
     *
     * This is not a break, refund, item restoration or disk durability
     * acknowledgement. On UNCERTAIN, preserve the tile and investigate;
     * never retry blindly. No live listener invokes this prototype.
     */
    static Outcome withdrawEmptyInstallation(Block block, UUID expectedInstallation) {
        if (expectedInstallation == null) return Outcome.INVALID;
        Dispenser state = rawDispenser(block);
        if (state == null) return Outcome.INVALID;
        try {
            var pdc = state.getPersistentDataContainer();
            // Exactly one known typed marker must exist; no abandoned claim,
            // wrong-typed PDC, or third-party block metadata is cleared.
            if (pdc.getKeys().size() != 1 ||
                    !pdc.has(INSTALLATION, PersistentDataType.STRING) ||
                    !expectedInstallation.toString().equals(
                            pdc.get(INSTALLATION, PersistentDataType.STRING)) ||
                    !state.getInventory().isEmpty()) return Outcome.STALE;
            pdc.remove(INSTALLATION);
            if (!state.update(false, false)) return Outcome.UNCERTAIN;

            // A successful Bukkit update may still have changed live state
            // through callbacks. Fresh readback can confirm only in-memory
            // removal; it cannot promise the tile or its inventory was fsynced.
            Dispenser after = rawDispenser(block);
            if (after == null || !after.getPersistentDataContainer().getKeys().isEmpty() ||
                    !after.getInventory().isEmpty()) return Outcome.UNCERTAIN;
            return Outcome.APPLIED;
        } catch (RuntimeException uncertain) {
            return Outcome.UNCERTAIN;
        }
    }

    /** The prototype energy reader accepts only idle, single-marker tiles.
     * Reject locks and viewers without opening a menu, populating loot or adopting a claim. */
    static boolean matchesIdleInstallation(Block block, UUID expected) {
        Dispenser state = unclaimed(block, expected);
        return state != null && !state.isLocked() && state.getInventory().getViewers().isEmpty()
                && state.getSnapshotInventory().isEmpty();
    }

    private static Dispenser unclaimed(Block block, UUID expected) {
        Dispenser state = rawDispenser(block);
        if (state == null || expected == null || state.getLootTable() != null) return null;
        var keys = state.getPersistentDataContainer();
        return keys.getKeys().size() == 1 && keys.has(INSTALLATION, PersistentDataType.STRING) &&
                expected.toString().equals(keys.get(INSTALLATION, PersistentDataType.STRING)) ? state : null;
    }

    private static final NamespacedKey ORDER =
            new NamespacedKey("slimeworks", "powered_order_v1");
    private static final NamespacedKey BATCH =
            new NamespacedKey("slimeworks", "powered_batch_v1");
    private static final NamespacedKey SMELT =
            new NamespacedKey("slimeworks", "powered_smelt_v1");

    // A damaged tile may have lost its installation ID. Never pass its remaining
    // receipt or reserved stock to a manual crafting recipe.
    static boolean hasEnergyReceipt(PersistentDataContainer data) {
        return data.has(FUEL_DEBIT) || data.has(ORDER) || data.has(SMELT) || data.has(BATCH);
    }

    private static boolean atMachine(Block block, SlimeworksEnergyNetwork.Node load) {
        return load.world().equals(block.getWorld().getUID()) && load.x() == block.getX()
                && load.y() == block.getY() && load.z() == block.getZ();
    }

    private static boolean exactSingle(Dispenser tile, Material material) {
        var item = isolatedFuel(tile, ElectricFurnace.SLOT);
        return item != null && item.getAmount() == 1 && item.getType() == material && !item.hasItemMeta()
                && Arrays.equals(item.serializeAsBytes(), ItemStack.of(material).serializeAsBytes());
    }

    private static Dispenser furnaceInput(Block block, SlimeworksEnergyNetwork.Node load,
                                          ElectricFurnace.Recipe recipe, String order) {
        if (!atMachine(block, load)) return null;
        var tile = order == null ? unclaimed(block, load.installation()) : batchTile(block, load);
        if (tile == null) return null;
        var pdc = tile.getPersistentDataContainer();
        if (order != null && (pdc.getKeys().size() != 2 ||
                !order.equals(pdc.get(ORDER, PersistentDataType.STRING)))) return null;
        return exactSingle(tile, furnaceMaterial(recipe)) ? tile : null;
    }

    private static Material furnaceMaterial(ElectricFurnace.Recipe recipe) {
        return switch (recipe) {
            case GLASS -> Material.SAND;
            case STONE -> Material.COBBLESTONE;
        };
    }

    static boolean readyToSmelt(Block block, SlimeworksEnergyNetwork.Node load,
                                ElectricFurnace.Recipe recipe, String order) {
        return furnaceInput(block, load, recipe, order) != null;
    }

    static boolean sealOrder(Block block, SlimeworksEnergyNetwork.Node load,
                             ElectricFurnace.Recipe recipe, String order) {
        if (readyToSmelt(block, load, recipe, order)) return true;
        var tile = furnaceInput(block, load, recipe, null);
        if (tile == null) return false;
        tile.getPersistentDataContainer().set(ORDER, PersistentDataType.STRING, order);
        return tile.update(false, false) && readyToSmelt(block, load, recipe, order);
    }

    // A single snapshot replacement avoids a gap between extracting an input and
    // inserting the result. Uncertain writes never authorize a second attempt.
    static boolean smelt(Block block, ElectricFurnace.Permit permit) {
        var load = permit.load();
        var tile = furnaceInput(block, load, permit.recipe(), permit.pending());
        if (tile == null) return false;
        tile.getSnapshotInventory().setItem(ElectricFurnace.SLOT, ItemStack.of(furnaceOutput(permit.recipe())));
        tile.getPersistentDataContainer().remove(ORDER);
        tile.getPersistentDataContainer().set(SMELT, PersistentDataType.STRING, permit.marker());
        if (!permit.claim() || !tile.update(false, false)) return false;
        return matchesSmelt(block, load, permit.recipe(), permit.marker());
    }

    private static Material furnaceOutput(ElectricFurnace.Recipe recipe) {
        return switch (recipe) {
            case GLASS -> Material.GLASS;
            case STONE -> Material.STONE;
        };
    }

    static boolean matchesSmelt(Block block, SlimeworksEnergyNetwork.Node load,
                                ElectricFurnace.Recipe recipe, String marker) {
        if (!atMachine(block, load)) return false;
        var saved = rawDispenser(block);
        if (saved == null || saved.getLootTable() != null || !exactSingle(saved, furnaceOutput(recipe))) return false;
        var keys = saved.getPersistentDataContainer();
        return keys.getKeys().size() == 2
                && load.installation().toString().equals(keys.get(INSTALLATION, PersistentDataType.STRING))
                && marker.equals(keys.get(SMELT, PersistentDataType.STRING));
    }

    private static Dispenser batchTile(Block block, SlimeworksEnergyNetwork.Node node) {
        if (!atMachine(block, node)) return null;
        var tile = rawDispenser(block);
        if (tile == null || tile.getLootTable() != null || tile.isLocked()
                || !tile.getInventory().getViewers().isEmpty()
                || !node.installation().toString().equals(
                        tile.getPersistentDataContainer().get(INSTALLATION, PersistentDataType.STRING))) return null;
        return tile;
    }

    private static final int QUEUE = 3;

    private static int plain(ItemStack stack, Material material) {
        if (stack == null || stack.isEmpty()) return 0;
        int count = stack.getAmount();
        if (stack.getType() != material || count < 1 || count > 64 || stack.hasItemMeta()) return -1;
        return Arrays.equals(stack.serializeAsBytes(), ItemStack.of(material, count).serializeAsBytes()) ? count : -1;
    }

    private static boolean isolated(Dispenser tile, int main, int queue) {
        var slots = tile.getSnapshotInventory();
        // Paper 26.3 reports 99 for the container. plain() and next() independently
        // cap both vanilla material stacks and the complete batch at 64.
        if (slots.getSize() != 9 || slots.getMaxStackSize() < 64) return false;
        for (int i = 0; i < 9; i++) {
            if (i == main || i == queue) continue;
            var other = slots.getItem(i);
            if (other != null && !other.isEmpty()) return false;
        }
        return true;
    }

    private record Stock(Dispenser generator, Dispenser furnace, int burned, int completed, int queued) {}

    private static Stock stock(Block source, Block load, PoweredFurnaceBatch batch, byte[] debit) {
        var generator = batchTile(source, batch.source());
        var furnace = batchTile(load, batch.load());
        var input = batch.credit().debit().plan().input();
        if (generator == null || furnace == null || !isolated(generator, input.slot(), -1)
                || !isolated(furnace, ElectricFurnace.SLOT, QUEUE)) return null;
        var fuel = generator.getPersistentDataContainer();
        var work = furnace.getPersistentDataContainer();
        int coal = plain(generator.getSnapshotInventory().getItem(input.slot()), Material.COAL);
        int burned = input.count() - coal;
        if (coal < 0 || burned < 1 || !Arrays.equals(debit, fuel.get(FUEL_DEBIT, PersistentDataType.BYTE_ARRAY))
                || fuel.getKeys().size() != (burned == 1 ? 2 : 3)
                || (burned > 1 && !(batch.receipt() + "/" + burned).equals(
                        fuel.get(BATCH, PersistentDataType.STRING)))) return null;

        var slots = furnace.getSnapshotInventory();
        if (work.has(ORDER)) {
            var order = ElectricFurnace.pending(batch.credit(), batch.load(), batch.recipe());
            if (work.getKeys().size() != 2 || !order.equals(work.get(ORDER, PersistentDataType.STRING))
                    || !exactSingle(furnace, furnaceMaterial(batch.recipe()))) return null;
            return new Stock(generator, furnace, burned, 0, 0);
        }
        int completed = plain(slots.getItem(ElectricFurnace.SLOT), furnaceOutput(batch.recipe()));
        int queued = plain(slots.getItem(QUEUE), furnaceMaterial(batch.recipe()));
        if (completed < 1 || queued < 0 || completed + queued > 64
                || !batch.receipt().equals(work.get(SMELT, PersistentDataType.STRING))
                || work.getKeys().size() != (completed == 1 ? 2 : 3)
                || (completed > 1 && !(batch.receipt() + "/" + completed + "/" + queued).equals(
                        work.get(BATCH, PersistentDataType.STRING)))) return null;
        return new Stock(generator, furnace, burned, completed, queued);
    }

    static PoweredFurnaceBatch.Result inspectDelivered(Block source, Block load, PoweredFurnaceBatch batch, byte[] debit) {
        var saved = stock(source, load, batch, debit);
        return saved != null && saved.burned() == 1 && saved.completed() == 1 && saved.queued() == 0
                ? batch.next(1, 1, 0) : PoweredFurnaceBatch.Result.BLOCKED;
    }

    // A previous enrollment may have stopped anywhere. Only report a fully
    // exhausted pair, without constructing a write callback or modifying a tile.
    static PoweredFurnaceBatch.Result inspectExhausted(Block source, Block load, PoweredFurnaceBatch batch, byte[] debit) {
        var saved = stock(source, load, batch, debit);
        if (saved == null || saved.queued() != 0) return PoweredFurnaceBatch.Result.BLOCKED;
        var expected = batch.exhausted();
        return expected.burned() == saved.burned() && expected.completed() == saved.completed()
                ? expected : PoweredFurnaceBatch.Result.BLOCKED;
    }

    /** Each counter is saved with the inventory it describes. Never edit both
     * carriers, restore snapshots or infer success from update() alone. */
    static PoweredFurnaceBatch.Result advance(Block source, Block load, PoweredFurnaceBatch batch,
            byte[] debit, PoweredFurnaceBatch.Visit current) {
        var before = stock(source, load, batch, debit);
        if (before == null || !current.getAsBoolean()) return PoweredFurnaceBatch.Result.BLOCKED;
        return current.advance(before.burned(), before.completed(), before.queued(),
                (next, queued) -> writeBatch(source, load, batch, debit, current, before, next, queued));
    }

    private static boolean writeBatch(Block source, Block load, PoweredFurnaceBatch batch, byte[] debit,
            java.util.function.BooleanSupplier current, Stock before, PoweredFurnaceBatch.Result next, int queued) {
        Dispenser target;
        switch (next.action()) {
            case BURN -> {
                target = before.generator();
                var input = batch.credit().debit().plan().input();
                int remaining = input.count() - next.burned();
                target.getSnapshotInventory().setItem(input.slot(),
                        remaining == 0 ? null : ItemStack.of(Material.COAL, remaining));
                target.getPersistentDataContainer().set(BATCH, PersistentDataType.STRING,
                        batch.receipt() + "/" + next.burned());
            }
            case RECOVER, SMELT -> {
                target = before.furnace();
                var work = target.getPersistentDataContainer();
                var slots = target.getSnapshotInventory();
                if (next.action() == PoweredFurnaceBatch.Action.RECOVER) {
                    work.remove(ORDER);
                    work.set(SMELT, PersistentDataType.STRING, batch.receipt());
                } else {
                    slots.setItem(QUEUE, queued == 0 ? null : ItemStack.of(furnaceMaterial(batch.recipe()), queued));
                    work.set(BATCH, PersistentDataType.STRING, batch.receipt() + "/" + next.completed() + "/" + queued);
                }
                slots.setItem(ElectricFurnace.SLOT, ItemStack.of(furnaceOutput(batch.recipe()), next.completed()));
            }
            default -> { return false; }
        }
        if (!current.getAsBoolean() || !target.update(false, false) || !current.getAsBoolean()) return false;
        var after = stock(source, load, batch, debit);
        return after != null && after.burned() == next.burned() && after.completed() == next.completed()
                && after.queued() == queued && current.getAsBoolean();
    }

    /** Compare and edit one fresh tile snapshot after all external authority callbacks.
     * No other slots, keys or loot are admitted. Never retry an uncertain update. */
    static boolean debitCoal(Block block, SlimeworksEnergyStore.DebitPermit permit,
                             SlimeworksEnergyFuel.Debit debit, byte[] marker, AtomicLong version) {
        var input = permit.plan().input();
        if (permit.plan() != debit.plan() || !atGenerator(block, debit)) return false;
        var tile = unclaimed(block, input.generator());
        var stack = isolatedFuel(tile, input.slot());
        if (stack == null || stack.getType() != Material.COAL || stack.hasItemMeta() ||
                stack.getAmount() != input.count() || !Arrays.equals(stack.serializeAsBytes(),
                        ItemStack.of(Material.COAL, input.count()).serializeAsBytes())) return false;

        var remainder = debit.remaining() == 0 ? null : ItemStack.of(Material.COAL, debit.remaining());
        if (!permit.claim() || !version.compareAndSet(input.revision(), debit.revision())) return false;
        tile.getSnapshotInventory().setItem(input.slot(), remainder);
        tile.getPersistentDataContainer().set(FUEL_DEBIT, PersistentDataType.BYTE_ARRAY, marker);
        // The mutation generation stays advanced even when Paper cannot confirm the update.
        return tile.update(false, false) && version.get() == debit.revision() &&
                matchesCoalDebit(block, debit, marker);
    }

    private static boolean atGenerator(Block block, SlimeworksEnergyFuel.Debit debit) {
        var source = debit.plan().before().nodes().get(debit.plan().input().generator());
        return source.world().equals(block.getWorld().getUID()) && source.x() == block.getX() &&
                source.y() == block.getY() && source.z() == block.getZ();
    }

    /** Examine one snapshot, including the final-item case. An unavailable tile is never empty. */
    static boolean matchesCoalDebit(Block block, SlimeworksEnergyFuel.Debit debit, byte[] marker) {
        Dispenser state = rawDispenser(block);
        if (state == null || state.getLootTable() != null || state.isLocked() ||
                !state.getInventory().getViewers().isEmpty()) return false;
        var input = debit.plan().input();
        if (!atGenerator(block, debit)) return false;
        var pdc = state.getPersistentDataContainer();
        if (pdc.getKeys().size() != 2 || !pdc.has(INSTALLATION, PersistentDataType.STRING) ||
                !input.generator().toString().equals(pdc.get(INSTALLATION, PersistentDataType.STRING)) ||
                !pdc.has(FUEL_DEBIT, PersistentDataType.BYTE_ARRAY) ||
                !Arrays.equals(marker, pdc.get(FUEL_DEBIT, PersistentDataType.BYTE_ARRAY))) return false;
        var inventory = state.getSnapshotInventory();
        if (inventory.getSize() != 9 || inventory.getMaxStackSize() < debit.remaining()) return false;
        for (int i = 0; i < inventory.getSize(); i++) {
            var item = inventory.getItem(i);
            if (i != input.slot() || debit.remaining() == 0) {
                if (item != null && !item.isEmpty()) return false;
            } else if (item == null || item.getType() != Material.COAL || item.hasItemMeta() ||
                    item.getAmount() != debit.remaining() || !Arrays.equals(item.serializeAsBytes(),
                            ItemStack.of(Material.COAL, debit.remaining()).serializeAsBytes())) return false;
        }
        return true;
    }

    /** Read one detached stack. Never treat a claimed, shared or loot-bearing carrier as a fuel source. */
    static ItemStack isolatedFuel(Block block, UUID expected, int slot) {
        return isolatedFuel(unclaimed(block, expected), slot);
    }

    private static ItemStack isolatedFuel(Dispenser state, int slot) {
        if (state == null || slot < 0 || slot >= 9 || state.isLocked() ||
                !state.getInventory().getViewers().isEmpty()) return null;
        var snapshot = state.getSnapshotInventory();
        if (snapshot.getSize() != 9) return null;
        for (int i = 0; i < 9; i++) {
            if (i == slot) continue;
            var other = snapshot.getItem(i);
            if (other != null && !other.isEmpty()) return null;
        }
        var stack = snapshot.getItem(slot);
        return stack == null || stack.isEmpty() || stack.getAmount() > snapshot.getMaxStackSize()
                ? null : stack.clone();
    }

    /**
     * Read the already provisioned owner without mutating the tile or
     * generating a replacement UUID. Refuse malformed/noncanonical PDC
     * values rather than silently starting another installation.
     */
    static UUID readInstallation(Block block) {
        Dispenser state = rawDispenser(block);
        if (state == null) throw new IllegalStateException("Powered installation tile unavailable");
        String value = state.getPersistentDataContainer().get(
                INSTALLATION, PersistentDataType.STRING);
        if (value == null) throw new IllegalStateException("Missing or mistyped installation UUID");
        try {
            UUID parsed = UUID.fromString(value);
            if (parsed.toString().equals(value)) return parsed;
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("Malformed installation UUID", malformed);
        }
        throw new IllegalStateException("Noncanonical installation UUID");
    }

    static final class Observed {
        private final PoweredIntakeOwnership.Claim claim;
        private final byte[] bytes;

        private Observed(PoweredIntakeOwnership.Claim claim, byte[] bytes) {
            this.claim = claim;
            this.bytes = bytes.clone();
        }

        PoweredIntakeOwnership.Claim claim() { return claim; }
        byte[] bytes() { return bytes.clone(); }
    }

    /**
     * Bind a canonical initial claim only to a previously provisioned tile.
     * The caller must recheck the real source inventory after planning and
     * before any debit, and may not bring its own installation UUID.
     */
    static Outcome install(Block block, PoweredIntakeOwnership.Claim initial,
                           TechnicalCraftingRecipes.Recipe canonical) {
        Objects.requireNonNull(initial, "initial");
        Objects.requireNonNull(canonical, "canonical");
        if (initial.phase() != PoweredIntakeOwnership.Phase.PREPARED ||
                initial.revision() != 0) return Outcome.INVALID;
        Dispenser state = tile(block, initial.owner());
        if (state == null) return Outcome.INVALID;
        var container = state.getPersistentDataContainer();
        // The provisioning step must already have written EXACTLY one
        // owner marker. No old claim or foreign PDC can be adopted.
        if (container.getKeys().size() != 1 || container.has(CLAIM) ||
                !initial.owner().installation().toString().equals(
                        container.get(INSTALLATION, PersistentDataType.STRING)))
            return Outcome.STALE;
        if (!sourceMatches(state, initial.sourceStackLimit(), initial.sourceBefore()))
            return Outcome.STALE;
        byte[] serialized = initial.encode();
        try {
            var verified = PoweredIntakeOwnership.Claim.decode(
                    serialized, initial.owner(), canonical);
            if (!Arrays.equals(serialized, verified.encode())) return Outcome.INVALID;
        } catch (IllegalArgumentException invalid) {
            return Outcome.INVALID;
        }
        container.set(CLAIM, PersistentDataType.BYTE_ARRAY, serialized);
        try {
            if (!state.update(false, false)) return Outcome.UNCERTAIN;
            return matches(block, initial.owner(), serialized) ? Outcome.APPLIED : Outcome.UNCERTAIN;
        } catch (RuntimeException unknownWrite) {
            return Outcome.UNCERTAIN;
        }
    }

    /** Do not interpret a missing, corrupted or replaced tile as an empty job. */
    static Observed read(Block block, PoweredRecoveryRecord.Owner owner,
                         TechnicalCraftingRecipes.Recipe canonical) {
        Objects.requireNonNull(canonical, "canonical");
        TileState state = tile(block, owner);
        if (state == null) throw new IllegalStateException("Powered tile is unavailable or replaced");
        var pdc = state.getPersistentDataContainer();
        if (!owner.installation().toString().equals(
                pdc.get(INSTALLATION, PersistentDataType.STRING)))
            throw new IllegalStateException("Powered installation identity changed");
        byte[] raw = pdc.get(CLAIM, PersistentDataType.BYTE_ARRAY);
        if (raw == null) throw new IllegalStateException("Powered ownership record is missing or has wrong type");
        try {
            return new Observed(PoweredIntakeOwnership.Claim.decode(raw, owner, canonical), raw);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("Powered ownership record cannot be trusted", invalid);
        }
    }

    /**
     * Full byte-for-byte CAS against a fresh tile snapshot and a valid forward
     * phase transition. Do not rely on only a revision integer. This is
     * synchronous but still not an fsynced inventory/journal transaction.
     */
    static Outcome compareAndSet(Block block, Observed expected,
                                 PoweredIntakeOwnership.Claim next,
                                 TechnicalCraftingRecipes.Recipe canonical) {
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(next, "next");
        Objects.requireNonNull(canonical, "canonical");
        if (!expected.claim().advancesTo(next)) return Outcome.INVALID;
        Dispenser state = tile(block, next.owner());
        if (state == null) return Outcome.STALE;
        var pdc = state.getPersistentDataContainer();
        if (!next.owner().installation().toString().equals(
                pdc.get(INSTALLATION, PersistentDataType.STRING)))
            return Outcome.STALE;
        byte[] live = pdc.get(CLAIM, PersistentDataType.BYTE_ARRAY);
        if (live == null || !Arrays.equals(live, expected.bytes)) return Outcome.STALE;
        // A copied/stale Observed value cannot bypass current catalog validation.
        try {
            var verified = PoweredIntakeOwnership.Claim.decode(live, next.owner(), canonical);
            if (!verified.advancesTo(next)) return Outcome.INVALID;
        } catch (IllegalArgumentException invalid) {
            return Outcome.INVALID;
        }
        // A retained pure transition is not a receipt for the current source.
        // Recheck the actual physical inventory at the CAS boundary, including
        // its reported stack capacity. Quarantine must remain possible even
        // when source evidence diverges; it never authorizes a debit or credit.
        if (next.phase() == PoweredIntakeOwnership.Phase.DEBIT_PENDING &&
                !sourceMatches(state, next.sourceStackLimit(), next.sourceBefore()))
            return Outcome.STALE;
        if (next.phase() == PoweredIntakeOwnership.Phase.ESCROWED &&
                !sourceMatches(state, next.sourceStackLimit(), next.sourceAfter()))
            return Outcome.STALE;
        byte[] serialized = next.encode();
        pdc.set(CLAIM, PersistentDataType.BYTE_ARRAY, serialized);
        try {
            if (!state.update(false, false)) return Outcome.UNCERTAIN;
            return matches(block, next.owner(), serialized) ? Outcome.APPLIED : Outcome.UNCERTAIN;
        } catch (RuntimeException unknownWrite) {
            return Outcome.UNCERTAIN;
        }
    }

    /** No scanning, no chunk tickets and no automatic initial state repair. */
    private static Dispenser tile(Block block, PoweredRecoveryRecord.Owner owner) {
        Objects.requireNonNull(owner, "owner");
        if (block == null || !Bukkit.isPrimaryThread() ||
                !owner.world().equals(block.getWorld().getUID()) ||
                owner.x() != block.getX() || owner.y() != block.getY() ||
                owner.z() != block.getZ()) return null;
        return rawDispenser(block);
    }

    private static Dispenser rawDispenser(Block block) {
        if (block == null || !Bukkit.isPrimaryThread()) return null;
        if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) ||
                block.getType() != Material.DISPENSER) return null;
        return block.getState() instanceof Dispenser state ? state : null;
    }

    private static boolean sourceMatches(Dispenser state, int limit, ItemStack[] expected) {
        var inventory = state.getInventory();
        return inventory.getMaxStackSize() == limit &&
                Arrays.equals(expected, inventory.getContents());
    }

    private static boolean matches(Block block, PoweredRecoveryRecord.Owner owner, byte[] bytes) {
        TileState after = tile(block, owner);
        if (after == null) return false;
        var pdc = after.getPersistentDataContainer();
        return owner.installation().toString().equals(
                pdc.get(INSTALLATION, PersistentDataType.STRING)) &&
                Arrays.equals(bytes, pdc.get(CLAIM, PersistentDataType.BYTE_ARRAY));
    }
}
