package com.wickidcow.slimeworks;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * One whole-stack swap between an empty slot and an occupied slot.
 * Requires exclusive custody from the paired checkpoint through review.
 * No live enrollment, player writes or inferred credits.
 */
public final class CoexistenceTransfer {
    public enum Result { QUARANTINE, UNCHANGED, COMMITTED, CLEAR_STALE_SLOT, RETURN_ESCROW }
    public record Route(UUID operation, UUID world, int x, int y, int z, int slot,
                        UUID player, int hotbar, String arrival, boolean deposit) {
        public Route {
            Objects.requireNonNull(operation);
            Objects.requireNonNull(world);
            Objects.requireNonNull(player);
            if (slot < 0 || slot >= 9 || hotbar < 0 || hotbar >= 9 || arrival == null
                    || arrival.isBlank() || arrival.length() > 512) throw new IllegalArgumentException("Invalid route");
        }
    }

    private final UUID player;
    private final int hotbar;
    private final int slot;
    private final boolean deposit;
    private final UUID operation;
    private final String commitment;
    private final byte[] escrow;

    /** Both context images include all other slots in order, excluding only the two transfer slots. */
    public CoexistenceTransfer(Route route, byte[] stack, byte[] profile, byte[] container) {
        if (stack == null || stack.length == 0 || stack.length > 32768)
            throw new IllegalArgumentException("Invalid escrow");
        escrow = stack.clone();
        player = route.player;
        hotbar = route.hotbar;
        slot = route.slot;
        deposit = route.deposit;
        operation = route.operation;
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var id : new UUID[]{route.operation, route.world, route.player})
                digest.update(ByteBuffer.allocate(16).putLong(id.getMostSignificantBits())
                        .putLong(id.getLeastSignificantBits()).array());
            digest.update(ByteBuffer.allocate(15).putInt(route.x).putInt(route.y).putInt(route.z)
                    .put((byte) route.slot).put((byte) route.hotbar).put((byte) (deposit ? 1 : 0)).array());
            field(digest, route.arrival.getBytes(StandardCharsets.UTF_8));
            field(digest, escrow);
            field(digest, profile);
            field(digest, container);
            commitment = "sw1-" + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void field(MessageDigest digest, byte[] data) {
        if (data == null || data.length == 0 || data.length > 262144)
            throw new IllegalArgumentException("Invalid handoff image");
        digest.update(ByteBuffer.allocate(4).putInt(data.length).array());
        digest.update(data);
    }

    UUID operation() { return operation; }
    int slot() { return slot; }
    boolean deposit() { return deposit; }
    public String commitment() { return commitment; }

    public String stamp(boolean player, boolean after) {
        return commitment + (player ? "/player/" : "/tile/") + (after ? "after" : "before");
    }

    private boolean matches(boolean player, boolean after, byte[] item) {
        boolean occupied = player == (after != deposit);
        return occupied ? Arrays.equals(item, escrow) : item == null;
    }

    /**
     * Arm only for the accepted number-key click, with the original independent
     * commitment and both physical owners still at the before checkpoint.
     */
    public PendingSwap arm(int tick, String expected, String playerStamp, byte[] held, String tileStamp, byte[] slot) {
        if (review(expected, playerStamp, held, tileStamp, slot) != Result.UNCHANGED)
            throw new IllegalStateException("Stale swap checkpoint");
        return new PendingSwap(tick);
    }

    /** An in-memory observation for a single click. Never reconstructed on restart. */
    public final class PendingSwap {
        private final int tick;
        private boolean consumed;

        private PendingSwap(int tick) {
            this.tick = tick;
        }

        // The Paper notification and the live hotbar must independently agree.
        // Both original stamps must still be present. Never revive a failed comparison.
        public synchronized boolean confirm(int now, UUID actor, int changedSlot, byte[] previous, byte[] replacement,
                CoexistenceTransfer current, String playerStamp, byte[] held, String tileStamp, byte[] slot) {
            if (consumed) return false;
            consumed = true;
            return tick == now && player.equals(actor) && changedSlot == hotbar
                    && current != null && commitment.equals(current.commitment)
                    && stamp(true, false).equals(playerStamp) && stamp(false, false).equals(tileStamp)
                    && matches(true, false, previous) && matches(true, true, replacement)
                    && matches(true, true, held) && matches(false, true, slot);
        }
    }

    /**
     * A null slot means positively observed empty. Unavailable state must never be passed as empty.
     * The expected commitment must come from the original independent checkpoint.
     * The restored player owns the decision. Only the container may be brought into agreement.
     */
    public Result review(String expected, String playerStamp, byte[] held, String tileStamp, byte[] slot) {
        if (!commitment.equals(expected)) return Result.QUARANTINE;
        boolean playerAfter = stamp(true, true).equals(playerStamp);
        boolean tileAfter = stamp(false, true).equals(tileStamp);
        if (!stamp(true, playerAfter).equals(playerStamp) || !stamp(false, tileAfter).equals(tileStamp)
                || !matches(true, playerAfter, held) || !matches(false, tileAfter, slot)) return Result.QUARANTINE;
        if (playerAfter == tileAfter) return playerAfter ? Result.COMMITTED : Result.UNCHANGED;
        return held == null ? Result.RETURN_ESCROW : Result.CLEAR_STALE_SLOT;
    }
}
