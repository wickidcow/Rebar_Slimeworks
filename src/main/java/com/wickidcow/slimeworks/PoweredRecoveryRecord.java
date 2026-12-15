package com.wickidcow.slimeworks;

import org.bukkit.inventory.ItemStack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * Machine-bound, data-only recovery evidence. Neither capture nor decode proves
 * that inputs were debited, permits work to resume, or authorizes any refund or
 * output. There is no block I/O, durability acknowledgement or compare-and-swap.
 *
 * Saved Paper item bytes are opaque evidence, never deserialized. Recovery
 * requires exact bytes from a freshly supplied authoritative recipe catalog;
 * runtime/catalog drift stops recovery instead of silently replacing a recipe.
 * The checksum detects damage; it is not authentication of saved state.
 */
final class PoweredRecoveryRecord {
    private static final int MAGIC = 0x53575252; // SWRR
    private static final int SCHEMA = 1;
    private static final int SLOTS = 9;
    private static final int MAX_ITEM_BYTES = 64 * 1024;
    private static final int MAX_RECORD_BYTES = 1024 * 1024;
    private static final int DIGEST_BYTES = 32;

    record Owner(UUID world, int x, int y, int z, UUID installation) {
        Owner {
            Objects.requireNonNull(world, "world");
            Objects.requireNonNull(installation, "installation");
        }
    }

    private final Owner owner;
    private final PoweredWorkJournal.State work;
    private final PoweredIngredientReservation.Plan inputs;
    private final int sourceStackLimit;

    private PoweredRecoveryRecord(Owner owner, PoweredWorkJournal.State work,
                                  PoweredIngredientReservation.Plan inputs, int sourceStackLimit) {
        this.owner = owner;
        this.work = work;
        this.inputs = inputs;
        this.sourceStackLimit = sourceStackLimit;
    }

    /** The plan must describe this exact work order's initial intake. */
    static PoweredRecoveryRecord capture(Owner owner, PoweredWorkJournal.State work,
                                         PoweredIngredientReservation.Plan inputs, int sourceStackLimit) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(work, "work");
        Objects.requireNonNull(inputs, "inputs");
        var initial = initialWork(work);
        if (!inputs.matchesWork(initial) || sourceStackLimit < 1)
            throw new IllegalArgumentException("Recovery record does not match initial work");
        for (ItemStack item : inputs.before()) {
            if (item != null && (item.getAmount() < 1 ||
                    item.getAmount() > Math.min(sourceStackLimit, item.getMaxStackSize())))
                throw new IllegalArgumentException("Recovery input exceeds source capacity");
        }
        return new PoweredRecoveryRecord(owner, work, inputs, sourceStackLimit);
    }

    Owner owner() { return owner; }
    PoweredWorkJournal.State work() { return work; }
    int sourceStackLimit() { return sourceStackLimit; }
    ItemStack[] before() { return inputs.before(); }
    ItemStack[] after() { return inputs.after(); }
    ItemStack[] consumed() { return inputs.consumed(); }
    ItemStack output() { return inputs.output(); }

    byte[] encode() {
        try {
            var buffer = new ByteArrayOutputStream();
            var out = new DataOutputStream(buffer);
            out.writeInt(MAGIC);
            out.writeInt(SCHEMA);
            writeUuid(out, owner.world());
            out.writeInt(owner.x());
            out.writeInt(owner.y());
            out.writeInt(owner.z());
            writeUuid(out, owner.installation());
            out.writeInt(sourceStackLimit);
            var state = work.snapshot();
            out.writeInt(state.schemaVersion());
            writeUuid(out, UUID.fromString(state.reservationId()));
            writeText(out, state.recipeId());
            out.writeLong(state.revision());
            out.writeInt(state.totalSteps());
            out.writeInt(state.completedSteps());
            out.writeLong(state.energyPerStep());
            writeText(out, state.phase());
            ItemStack[] before = inputs.before(), after = inputs.after(), consumed = inputs.consumed();
            for (int slot = 0; slot < SLOTS; slot++) {
                writeItemEvidence(out, consumed[slot]);
                out.writeInt(amount(before[slot]));
                out.writeInt(amount(after[slot]));
            }
            writeItemEvidence(out, inputs.output());
            out.flush();
            byte[] body = buffer.toByteArray();
            if (body.length > MAX_RECORD_BYTES - DIGEST_BYTES)
                throw new IllegalArgumentException("Recovery record too large");
            out.write(digest(body));
            return buffer.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException("Cannot encode memory recovery record", impossible);
        }
    }

    /**
     * Return stopped evidence only. Caller MUST retain the original saved bytes
     * on refusal and independently verify intake ownership and powered costs
     * before any future resume. The recipe must come from its trusted catalog.
     * Unknown schema, location/replacement, catalog drift and corruption refuse.
     */
    static PoweredRecoveryRecord decode(byte[] encoded, Owner expectedOwner,
                                        TechnicalCraftingRecipes.Recipe canonical) {
        Objects.requireNonNull(expectedOwner, "expectedOwner");
        Objects.requireNonNull(canonical, "canonical");
        if (encoded == null || encoded.length <= DIGEST_BYTES || encoded.length > MAX_RECORD_BYTES)
            throw new IllegalArgumentException("Invalid recovery record size");
        // Do not retain or parse a mutable caller buffer after checking it.
        byte[] record = encoded.clone();
        byte[] body = Arrays.copyOf(record, record.length - DIGEST_BYTES);
        byte[] checksum = Arrays.copyOfRange(record, body.length, record.length);
        if (!MessageDigest.isEqual(digest(body), checksum))
            throw new IllegalArgumentException("Recovery record checksum mismatch");
        try {
            var in = new DataInputStream(new ByteArrayInputStream(body));
            if (in.readInt() != MAGIC || in.readInt() != SCHEMA)
                throw new IllegalArgumentException("Unknown recovery record format");
            var storedOwner = new Owner(readUuid(in), in.readInt(), in.readInt(), in.readInt(), readUuid(in));
            if (!expectedOwner.equals(storedOwner))
                throw new IllegalArgumentException("Recovery machine ownership mismatch");
            int limit = in.readInt();
            if (limit < 1) throw new IllegalArgumentException("Invalid recovery source limit");
            var snapshot = new PoweredWorkJournal.Snapshot(in.readInt(), readUuid(in).toString(),
                    readText(in, 107), in.readLong(), in.readInt(), in.readInt(), in.readLong(), readText(in, 32));
            var work = PoweredWorkJournal.restore(snapshot);
            if (!work.recipeId().equals("slimeworks:" + canonical.id()))
                throw new IllegalArgumentException("Recovery recipe identity mismatch");
            ItemStack[] required = canonical.inputs();
            if (required.length != SLOTS) throw new IllegalArgumentException("Invalid canonical grid");
            ItemStack[] before = new ItemStack[SLOTS];
            for (int slot = 0; slot < SLOTS; slot++) {
                requireItemEvidence(in, required[slot]);
                int beforeCount = in.readInt(), afterCount = in.readInt();
                if (required[slot] == null) {
                    if (beforeCount != 0 || afterCount != 0)
                        throw new IllegalArgumentException("Unexpected recovery ingredient");
                    continue;
                }
                int consumedCount = required[slot].getAmount();
                int cap = Math.min(limit, required[slot].getMaxStackSize());
                if (beforeCount < 1 || beforeCount > cap || afterCount < 0 || afterCount > cap ||
                        (long) afterCount + consumedCount != beforeCount)
                    throw new IllegalArgumentException("Recovery ingredient conservation mismatch");
                before[slot] = required[slot].clone();
                before[slot].setAmount(beforeCount);
            }
            requireItemEvidence(in, canonical.output());
            if (in.read() != -1) throw new IllegalArgumentException("Trailing recovery record data");
            var plan = PoweredIngredientReservation.prepare(initialWork(work), canonical, before, limit)
                    .orElseThrow(() -> new IllegalArgumentException("Recovery intake no longer matches catalog"));
            return capture(storedOwner, work, plan, limit);
        } catch (IOException malformed) {
            throw new IllegalArgumentException("Truncated or malformed recovery record", malformed);
        }
    }

    private static PoweredWorkJournal.State initialWork(PoweredWorkJournal.State work) {
        return PoweredWorkJournal.start(UUID.fromString(work.reservationId()), work.recipeId(),
                work.cycle().totalSteps(), work.cycle().energyPerStep());
    }

    private static int amount(ItemStack item) { return item == null ? 0 : item.getAmount(); }

    private static byte[] itemEvidence(ItemStack item) {
        if (item == null) return new byte[0];
        byte[] bytes = item.serializeAsBytes();
        if (bytes.length < 1 || bytes.length > MAX_ITEM_BYTES)
            throw new IllegalArgumentException("Canonical recovery item too large");
        return bytes;
    }

    private static void writeItemEvidence(DataOutputStream out, ItemStack item) throws IOException {
        byte[] bytes = itemEvidence(item);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static void requireItemEvidence(DataInputStream in, ItemStack canonical) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_ITEM_BYTES || length > in.available())
            throw new IllegalArgumentException("Invalid recovery item length");
        byte[] stored = in.readNBytes(length);
        if (!Arrays.equals(stored, itemEvidence(canonical)))
            throw new IllegalArgumentException("Recovery item catalog/runtime mismatch");
    }

    private static void writeUuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    private static void writeText(DataOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        out.writeShort(bytes.length);
        out.write(bytes);
    }

    private static String readText(DataInputStream in, int maximum) throws IOException {
        int length = in.readUnsignedShort();
        if (length < 1 || length > maximum || length > in.available())
            throw new IllegalArgumentException("Invalid recovery text length");
        byte[] bytes = in.readNBytes(length);
        for (byte value : bytes) {
            if (value < 0) throw new IllegalArgumentException("Non-ASCII recovery identifier");
        }
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
