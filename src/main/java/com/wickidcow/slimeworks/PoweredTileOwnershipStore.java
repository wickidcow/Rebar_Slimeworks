package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.TileState;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Objects;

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

    private PoweredTileOwnershipStore() {}

    enum Outcome { APPLIED, STALE, INVALID, UNCERTAIN }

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

    static Outcome install(Block block, PoweredIntakeOwnership.Claim initial) {
        Objects.requireNonNull(initial, "initial");
        if (initial.phase() != PoweredIntakeOwnership.Phase.PREPARED ||
                initial.revision() != 0) return Outcome.INVALID;
        TileState state = tile(block, initial.owner());
        if (state == null) return Outcome.INVALID;
        var container = state.getPersistentDataContainer();
        // Do not replace an unknown type, legacy schema or broken record.
        if (container.has(INSTALLATION) || container.has(CLAIM)) return Outcome.STALE;
        byte[] serialized = initial.encode();
        container.set(INSTALLATION, PersistentDataType.STRING,
                initial.owner().installation().toString());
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
        TileState state = tile(block, next.owner());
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
    private static TileState tile(Block block, PoweredRecoveryRecord.Owner owner) {
        Objects.requireNonNull(owner, "owner");
        if (block == null || !Bukkit.isPrimaryThread()) return null;
        if (!owner.world().equals(block.getWorld().getUID()) ||
                owner.x() != block.getX() || owner.y() != block.getY() ||
                owner.z() != block.getZ() ||
                !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4))
            return null;
        // This internal prototype is bound only to the genuine nine-slot
        // Dispenser used by the recovery and intake fixtures. Never mark a
        // chest/hopper/foreign tile as a machine by invoking install().
        if (block.getType() != Material.DISPENSER) return null;
        return block.getState() instanceof Dispenser state ? state : null;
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
