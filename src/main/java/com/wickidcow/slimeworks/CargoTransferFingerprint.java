package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.io.DataOutputStream;
import java.security.DigestOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * One-shot read-only SHA-256 evidence for an INACTIVE Cargo transfer proposal.
 *
 * Uses Paper's full serialized ItemStack bytes, including native PDC and data
 * components, for BOTH source and destination before/after snapshots. It does
 * not treat a model, display name, quantity or block position as an item owner.
 * Strict bounds prevent carrying large untrusted item blobs into a journal.
 *
 * SHA-256 is corruption/drift evidence, NOT a permission, item-authentication
 * service, installation ID, persisted CAS, energy receipt or a live transfer.
 * This must not run on an unbounded timer. It currently has NO live caller.
 */
public final class CargoTransferFingerprint {
    private static final int MAX_SLOTS = 54;
    private static final int MAX_ITEM_BYTES = 16 * 1024;
    private static final int MAX_TOTAL_ITEM_BYTES = 512 * 1024;
    private static final int EVIDENCE_SCHEMA = 1;

    private CargoTransferFingerprint() {}

    /** Null means unavailable, changed, unsupported or over the evidence cap. */
    public static byte[] capture(CargoTransferPlanner.Transfer transfer) {
        if (transfer == null || !Bukkit.isPrimaryThread() ||
                !CargoTransferPlanner.revalidateBefore(transfer)) return null;
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            var sink = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), sha));
            sink.writeInt(EVIDENCE_SCHEMA);
            writeEndpoint(sink, transfer.sourceEndpoint());
            writeEndpoint(sink, transfer.destinationEndpoint());
            sink.writeInt(transfer.sourceLimit());
            sink.writeInt(transfer.destinationLimit());
            sink.writeInt(transfer.sourceSlot());
            sink.writeInt(transfer.amount());
            int byteCount = 0;
            byteCount = writeSlots(sink, transfer.sourceBefore(), byteCount);
            byteCount = writeSlots(sink, transfer.sourceAfter(), byteCount);
            byteCount = writeSlots(sink, transfer.destination().before(), byteCount);
            writeSlots(sink, transfer.destination().after(), byteCount);
            sink.flush();
            // A synchronous serializer/getter can modify a live inventory.
            // Never return a digest for a proposal that became stale mid-hash.
            return CargoTransferPlanner.revalidateBefore(transfer) ? sha.digest() : null;
        } catch (RuntimeException | IOException | NoSuchAlgorithmException uncertain) {
            return null;
        }
    }

    private static void writeEndpoint(DataOutputStream out, CargoTransferPlanner.Endpoint endpoint)
            throws IOException {
        UUID world = endpoint.world();
        out.writeLong(world.getMostSignificantBits());
        out.writeLong(world.getLeastSignificantBits());
        out.writeInt(endpoint.x());
        out.writeInt(endpoint.y());
        out.writeInt(endpoint.z());
        out.writeUTF(endpoint.material().name());
    }

    private static int writeSlots(DataOutputStream out, ItemStack[] slots, int total)
            throws IOException {
        if (slots == null || slots.length < 1 || slots.length > MAX_SLOTS)
            throw new IllegalArgumentException("Invalid Cargo evidence inventory shape");
        out.writeInt(slots.length);
        for (ItemStack slot : slots) {
            if (slot == null || slot.getType().isAir()) {
                out.writeInt(-1);
                continue;
            }
            byte[] bytes = slot.serializeAsBytes();
            if (bytes.length == 0 || bytes.length > MAX_ITEM_BYTES ||
                    total > MAX_TOTAL_ITEM_BYTES - bytes.length)
                throw new IllegalArgumentException("Cargo item evidence exceeds strict size limit");
            total += bytes.length;
            out.writeInt(bytes.length);
            out.write(bytes);
        }
        return total;
    }
}
