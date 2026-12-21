package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Inactive, storage-worker-only ownership evidence. Provision from independent
 * owner observations before allowing work. Keep the returned digest in trusted
 * storage outside the checkpoint directory. Never derive it during recovery.
 */
record SlimeworksEnergyRoster(Path file, String sha256) {
    private static final int V1 = 0x53575201; // Identity and revision only, read-only
    private static final int V2 = 0x53575202;
    private static final int V3 = 0x53575203; // V2 plus exact, quarantined fuel receipt hashes
    private static final int V4 = 0x53575204; // V3 plus absolute, frozen generator balances
    private static final int V5 = 0x53575205; // V4 plus the first pending allocation against posted energy
    private static final int V6 = 0x53575206; // V5 plus a non-replayable furnace debit
    private static final int V7 = 0x53575207; // V6 width, also records stationary capacitor settlement
    private static final int CHARGED = 0x80;
    private static final String NO_FUEL = "00".repeat(32);
    private static final int V1_ROW_BYTES = 16 + 8 + 32;
    private static final int ROW_BYTES = V1_ROW_BYTES + 32;
    private static final int SEALED_ROW_BYTES = ROW_BYTES + 32;
    private static final int POSTED_ROW_BYTES = SEALED_ROW_BYTES + Long.BYTES;
    private static final int RESERVED_ROW_BYTES = POSTED_ROW_BYTES + Long.BYTES + 32;
    private static final int PAID_ROW_BYTES = RESERVED_ROW_BYTES + 1;
    private static final int LIMIT = SlimeworksEnergyIndex.MAX_RESERVATIONS;
    static final int MAX_IMAGE_BYTES = 8 + LIMIT * PAID_ROW_BYTES;
    private static final HexFormat HEX = HexFormat.of();

    record Allocation(long tick, String digest, ElectricFurnace.Recipe paid, boolean charged) {
        boolean settled() { return paid != null || charged; }
    }

    record Entry(UUID epoch, long floor, String installations, String floorState, String fuelDigest,
                 long postedBalance, Allocation allocation) {
        // Zero is unambiguous because fuel yields are strictly positive.
        SlimeworksEnergyTickJournal.Intent verifyPosting(SlimeworksEnergyFuel.Evidence receipt) throws IOException {
            if (postedBalance != 0 && (!(receipt instanceof SlimeworksEnergyFuel.Credit credit)
                    || credit.after() != postedBalance))
                throw new IOException("Posted generator balance disagrees with sealed credit");
            if (allocation == null) return null;
            var reserved = allocate((SlimeworksEnergyFuel.Credit) receipt, allocation.tick());
            if (!allocation.digest().equals(HEX.formatHex(stateDigest(reserved))))
                throw new IOException("Reserved transfer differs from the pinned allocation");
            if (allocation.paid() != null && ElectricFurnace.consumer(
                    (SlimeworksEnergyFuel.Credit) receipt, reserved.pending()) == null)
                throw new IOException("Invalid paid machine allocation");
            if (allocation.charged() && !stationaryCharge((SlimeworksEnergyFuel.Credit) receipt, reserved.pending()))
                throw new IOException("Invalid capacitor charge");
            return reserved.pending();
        }

        void verifyCheckpoint(SlimeworksEnergyCheckpoint.Decoded checkpoint) throws IOException {
            var current = checkpoint.current();
            verify(current);
            // Never let a truncated or older-format image bypass a v2 pin.
            if (floorState != null && current.storeRevision() > floor)
                verify(checkpoint.atRevision(floor));
        }

        void verify(State current) throws IOException {
            if (!epoch.equals(current.componentEpoch()) || current.storeRevision() < floor
                    || !installations.equals(HEX.formatHex(identity(current))))
                throw new IOException("Energy checkpoint does not match the recorded owners");
            if (floorState != null && current.storeRevision() == floor
                    && !floorState.equals(HEX.formatHex(stateDigest(current))))
                throw new IOException("Conflicting energy state at pinned revision");
        }
    }

    static List<State> orderedOwners(List<State> owners) throws IOException {
        var sorted = new TreeMap<UUID, State>();
        for (var state : owners) {
            if (sorted.size() >= LIMIT || state == null || sorted.put(state.componentEpoch(), state) != null)
                throw new IOException("Invalid or duplicate energy owner");
        }
        if (sorted.isEmpty() || sorted.size() != owners.size()) throw new IOException("Incomplete ownership list");
        return List.copyOf(sorted.values());
    }

    // Each generation gets a new path. A failed force leaves evidence for
    // inspection, never a receipt or permission to replace an older generation.
    static SlimeworksEnergyRoster create(Path target, List<State> owners) throws IOException {
        return prepare(owners).install(target);
    }

    interface Prepared {
        SlimeworksEnergyRoster install(Path target) throws IOException;
    }

    // Validate and encode before creating even the first authority directory.
    static Prepared prepare(List<State> owners) throws IOException {
        var buffer = encodeOwners(orderedOwners(owners));
        return target -> write(target, buffer.duplicate());
    }

    // Compare the exact SWR v2 image without creating any recovery files.
    void verifyAdvance(List<State> sorted) throws IOException {
        if (!sha256.equals(HEX.formatHex(hash(encodeOwners(sorted).array()))))
            throw new IOException("Staged roster differs from the authorized floor advance");
        read();
    }

    private static ByteBuffer encodeOwners(List<State> sorted) throws IOException {
        SlimeworksEnergyIndex.verifyIndependentOwners(sorted);
        var buffer = ByteBuffer.allocate(8 + ROW_BYTES * sorted.size());
        buffer.putInt(V2).putInt(sorted.size());
        for (var state : sorted) {
            var epoch = state.componentEpoch();
            buffer.putLong(epoch.getMostSignificantBits()).putLong(epoch.getLeastSignificantBits());
            buffer.putLong(state.storeRevision()).put(identity(state)).put(stateDigest(state));
        }
        return buffer;
    }

    // Preserve every previous owner and floor verbatim. Only add evidence,
    // never erase an earlier receipt or derive a new balance from disk.
    static SlimeworksEnergyRoster sealFuel(Path target, List<Entry> entries, Map<UUID, String> receipts)
            throws IOException {
        return writeSealed(target, sealedEntries(entries, receipts));
    }

    // Recovery must reproduce the same transition as the original seal, including
    // every unrelated posting, allocation and revision floor.
    void verifySeal(byte[] predecessor, List<Entry> candidate, Map<UUID, String> receipts) throws IOException {
        var original = readPredecessor(predecessor);
        if (!sealedEntries(original, receipts).equals(candidate))
            throw new IOException("Staged roster differs from the authorized fuel seal");
    }

    private static List<Entry> sealedEntries(List<Entry> entries, Map<UUID, String> receipts) throws IOException {
        var updated = new ArrayList<Entry>(entries.size());
        boolean added = false;
        for (var entry : entries) {
            var digest = receipts.get(entry.epoch());
            if (entry.floorState() == null || NO_FUEL.equals(digest)
                    || (entry.fuelDigest() != null && !entry.fuelDigest().equals(digest)))
                throw new IOException("Cannot replace fuel evidence or upgrade an identity-only roster");
            added |= digest != null && entry.fuelDigest() == null;
            updated.add(new Entry(entry.epoch(), entry.floor(), entry.installations(), entry.floorState(),
                    digest, entry.postedBalance(), entry.allocation()));
        }
        if (!added) throw new IOException("No new fuel evidence");
        return updated;
    }

    // The caller has compared the complete receipt set under all owner locks.
    static SlimeworksEnergyRoster postCredit(Path target, List<Entry> entries, SlimeworksEnergyFuel.Credit credit)
            throws IOException {
        var epoch = credit.debit().plan().before().componentEpoch();
        var updated = new ArrayList<>(entries);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (!entry.epoch().equals(epoch)) continue;
            if (entry.fuelDigest() == null || entry.postedBalance() != 0)
                throw new IOException("Unsealed or already posted generator credit");
            updated.set(i, new Entry(epoch, entry.floor(), entry.installations(), entry.floorState(),
                    entry.fuelDigest(), credit.after(), null));
            return writeSealed(target, updated);
        }
        throw new IOException("Missing generator credit owner");
    }

    // SWR v5 replays the SWE v2 allocation policy, including rotation by completed
    // transfers. The transient funded state must never escape as an independent store.
    private static State allocate(SlimeworksEnergyFuel.Credit credit, long tick) throws IOException {
        var plan = credit.debit().plan();
        if (tick <= plan.tick()) throw new IOException("Transfer must follow the fuel tick");
        var before = plan.before();
        var nodes = new HashMap<>(before.nodes());
        var id = plan.input().generator();
        var node = nodes.get(id);
        nodes.put(id, new SlimeworksEnergyNetwork.Node(id, node.world(), node.x(), node.y(), node.z(),
                node.kind(), credit.after(), node.capacity(), node.maxInput(), node.maxOutput(),
                node.demand(), node.priority()));
        var funded = new State(before.componentEpoch(), before.storeRevision(), before.lastSettledTick(),
                before.topologyRevision(), before.phase(), nodes, null);
        var reserved = SlimeworksEnergyCheckpoint.canonical(funded, tick).pending();
        if (reserved.pending().after().get(id) >= credit.after())
            throw new IOException("Posted generator did not supply this allocation");
        return reserved;
    }

    static Prepared reservePosted(List<Entry> entries,
            SlimeworksEnergyFuel.Credit credit, long tick) throws IOException {
        var updated = new ArrayList<>(entries);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (!entry.epoch().equals(credit.debit().plan().before().componentEpoch())) continue;
            if (entry.postedBalance() != credit.after() || entry.allocation() != null)
                throw new IOException("Missing or already reserved posting");
            var allocation = new Allocation(tick, HEX.formatHex(stateDigest(allocate(credit, tick))), null, false);
            updated.set(i, new Entry(entry.epoch(), entry.floor(), entry.installations(), entry.floorState(),
                    entry.fuelDigest(), entry.postedBalance(), allocation));
            return target -> writeSealed(target, updated);
        }
        throw new IOException("Missing generator owner");
    }

    // Only canonical reservations reach this check. One sealed source, cables
    // and fixed buffers. No consumer, foreign source or item handoff.
    static boolean stationaryCharge(SlimeworksEnergyFuel.Credit credit, SlimeworksEnergyTickJournal.Intent intent) {
        if (intent == null || intent.consumedUnits() != 0 || !intent.consumers().isEmpty()) return false;
        var plan = credit.debit().plan();
        var source = plan.input().generator();
        var nodes = plan.before().nodes();
        for (var node : nodes.values()) {
            if (!node.installation().equals(source) && node.kind() != SlimeworksEnergyNetwork.Kind.CABLE
                    && node.kind() != SlimeworksEnergyNetwork.Kind.CAPACITOR) return false;
        }
        long debited = credit.after() - intent.after().get(source);
        if (debited <= 0) return false;
        for (var flow : intent.movements()) {
            if (!source.equals(flow.fromInstallation()) || flow.energyUnits() > debited
                    || nodes.get(flow.toInstallation()).kind() != SlimeworksEnergyNetwork.Kind.CAPACITOR) return false;
            debited -= flow.energyUnits();
        }
        return debited == 0;
    }

    // The existing allocation digest binds every balance and movement. Commit
    // the entire allocation by changing one disposition in the pinned roster.
    static Prepared chargeCapacitors(List<Entry> entries, UUID epoch) throws IOException {
        var updated = changeCharge(entries, epoch, true);
        return target -> writeSealed(target, updated);
    }

    void verifyChargePredecessor(List<Entry> candidate, UUID epoch) throws IOException {
        reservationImage(changeCharge(candidate, epoch, false));
    }

    private static List<Entry> changeCharge(List<Entry> entries, UUID epoch, boolean charged) throws IOException {
        // A paid furnace's tile receipts bind the complete pin. Never move it.
        if (entries.stream().anyMatch(e -> e.allocation() != null && e.allocation().paid() != null))
            throw new IOException("Furnace already owns the roster");
        var updated = new ArrayList<>(entries);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (!entry.epoch().equals(epoch)) continue;
            var allocation = entry.allocation();
            if (allocation == null || allocation.charged() == charged)
                throw new IOException("Missing or conflicting capacitor reservation");
            updated.set(i, new Entry(epoch, entry.floor(), entry.installations(), entry.floorState(),
                    entry.fuelDigest(), entry.postedBalance(),
                    new Allocation(allocation.tick(), allocation.digest(), null, charged)));
            return List.copyOf(updated);
        }
        throw new IOException("Missing capacitor owner");
    }

    byte[] reservationImage(List<Entry> verified) throws IOException {
        var image = encodeSealed(verified).array();
        if (!sha256.equals(HEX.formatHex(hash(image)))) throw new IOException("Reservation pin mismatch");
        return image;
    }

    // The original allocation remains recoverable. A spent row can never issue another payment.
    static Prepared payFurnace(List<Entry> entries, UUID epoch, ElectricFurnace.Recipe recipe) throws IOException {
        var updated = paidEntries(entries, epoch, recipe);
        return target -> writeSealed(target, updated);
    }

    // Derive the missing pin from authenticated reservation rows, never from the staged bytes.
    static SlimeworksEnergyRoster expectedPayment(Path stage, List<Entry> entries, UUID epoch,
            ElectricFurnace.Recipe recipe) throws IOException {
        var image = encodeSealed(paidEntries(entries, epoch, recipe)).array();
        return new SlimeworksEnergyRoster(stage, HEX.formatHex(hash(image)));
    }

    // Replay the original one-row change against a separately retained reservation.
    // A later payment must preserve every other row, including earlier payments.
    void verifyFurnaceDebit(byte[] predecessor, List<Entry> candidate, UUID epoch, ElectricFurnace.Recipe recipe)
            throws IOException {
        if (!paidEntries(readPredecessor(predecessor), epoch, recipe).equals(candidate))
            throw new IOException("Staged roster differs from the authorized furnace debit");
    }

    private static List<Entry> paidEntries(List<Entry> entries, UUID epoch, ElectricFurnace.Recipe recipe)
            throws IOException {
        var updated = new ArrayList<>(entries);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (!entry.epoch().equals(epoch)) continue;
            var allocation = entry.allocation();
            if (allocation == null || allocation.settled() || recipe == null)
                throw new IOException("Missing or spent machine reservation");
            updated.set(i, new Entry(epoch, entry.floor(), entry.installations(), entry.floorState(),
                    entry.fuelDigest(), entry.postedBalance(), new Allocation(allocation.tick(), allocation.digest(), recipe, false)));
            return List.copyOf(updated);
        }
        throw new IOException("Missing furnace owner");
    }

    private static SlimeworksEnergyRoster writeSealed(Path target, List<Entry> entries) throws IOException {
        return write(target, encodeSealed(entries));
    }

    // After verifying every seal and allocation, undo exactly one transition in memory.
    // Deriving the format from the remaining rows handles both the first and later reservations.
    static void verifyFuelPredecessor(String expected, List<Entry> entries, SlimeworksEnergyFuel.Credit credit,
                                      OptionalLong transferTick) throws IOException {
        var epoch = credit.debit().plan().before().componentEpoch();
        var previous = new ArrayList<>(entries);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (!entry.epoch().equals(epoch)) continue;
            if (entry.fuelDigest() == null || entry.postedBalance() != credit.after())
                throw new IOException("Incomplete generator posting");
            if (transferTick.isPresent()) {
                if (entry.allocation() == null || entry.allocation().settled()
                        || entry.allocation().tick() != transferTick.getAsLong())
                    throw new IOException("Missing or unexpected transfer reservation");
            } else if (entry.allocation() != null) {
                throw new IOException("Cannot complete a posting over a reservation");
            }
            long previousBalance = transferTick.isPresent() ? entry.postedBalance() : 0;
            previous.set(i, new Entry(epoch, entry.floor(), entry.installations(), entry.floorState(),
                    entry.fuelDigest(), previousBalance, null));
            if (!expected.equals(HEX.formatHex(hash(encodeSealed(previous).array()))))
                throw new IOException("Unrecognized fuel predecessor");
            return;
        }
        throw new IOException("Missing posted generator");
    }

    private static ByteBuffer encodeSealed(List<Entry> entries) {
        boolean posted = entries.stream().anyMatch(entry -> entry.postedBalance() != 0);
        boolean reserved = entries.stream().anyMatch(entry -> entry.allocation() != null);
        boolean paid = entries.stream().anyMatch(e -> e.allocation() != null && e.allocation().paid() != null);
        boolean charged = entries.stream().anyMatch(e -> e.allocation() != null && e.allocation().charged());
        int width = charged || paid ? PAID_ROW_BYTES : reserved ? RESERVED_ROW_BYTES
                : posted ? POSTED_ROW_BYTES : SEALED_ROW_BYTES;
        var buffer = ByteBuffer.allocate(8 + width * entries.size());
        buffer.putInt(charged ? V7 : paid ? V6 : reserved ? V5 : posted ? V4 : V3).putInt(entries.size());
        for (var entry : entries) {
            buffer.putLong(entry.epoch().getMostSignificantBits()).putLong(entry.epoch().getLeastSignificantBits());
            buffer.putLong(entry.floor()).put(HEX.parseHex(entry.installations())).put(HEX.parseHex(entry.floorState()));
            buffer.put(HEX.parseHex(entry.fuelDigest() == null ? NO_FUEL : entry.fuelDigest()));
            if (posted) buffer.putLong(entry.postedBalance());
            if (reserved) {
                var allocation = entry.allocation();
                buffer.putLong(allocation == null ? -1 : allocation.tick());
                buffer.put(HEX.parseHex(allocation == null ? NO_FUEL : allocation.digest()));
                if (charged || paid) {
                    int code = allocation == null || !allocation.settled() ? 0
                            : allocation.charged() ? CHARGED : allocation.paid().code;
                    buffer.put((byte) code);
                }
            }
        }
        return buffer;
    }

    private static SlimeworksEnergyRoster write(Path target, ByteBuffer buffer) throws IOException {
        var file = target.toAbsolutePath();
        var pin = new SlimeworksEnergyRoster(file, HEX.formatHex(hash(buffer.array())));
        buffer.flip();
        try (var out = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            while (buffer.hasRemaining()) {
                if (out.write(buffer) <= 0) throw new IOException("Incomplete energy roster write");
            }
            out.force(true);
        }
        try (var parent = FileChannel.open(file.getParent(), StandardOpenOption.READ)) {
            parent.force(true);
        }
        pin.read();
        return pin;
    }

    List<Entry> read() throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing energy roster");
        byte[] image;
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            image = input.readNBytes(MAX_IMAGE_BYTES + 1);
        }
        return decode(image);
    }

    List<Entry> readPredecessor(byte[] predecessor) throws IOException {
        if (predecessor == null || predecessor.length > MAX_IMAGE_BYTES)
            throw new IOException("Missing or oversized roster predecessor");
        return decode(predecessor.clone());
    }

    private List<Entry> decode(byte[] image) throws IOException {
        var buffer = ByteBuffer.wrap(image);
        if (image.length < 8 || !HEX.formatHex(hash(image)).equals(sha256))
            throw new IOException("Unrecognized or changed energy roster");
        int version = buffer.getInt();
        int rowBytes = switch (version) {
            case V1 -> V1_ROW_BYTES;
            case V2 -> ROW_BYTES;
            case V3 -> SEALED_ROW_BYTES;
            case V4 -> POSTED_ROW_BYTES;
            case V5 -> RESERVED_ROW_BYTES;
            case V6, V7 -> PAID_ROW_BYTES;
            default -> throw new IOException("Unknown energy roster version");
        };
        int count = buffer.getInt();
        if (count < 1 || count > LIMIT || buffer.remaining() != count * rowBytes)
            throw new IOException("Invalid energy roster length");
        var entries = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) {
            var epoch = new UUID(buffer.getLong(), buffer.getLong());
            long floor = buffer.getLong();
            if (floor < 0 || (i > 0 && entries.getLast().epoch().compareTo(epoch) >= 0))
                throw new IOException("Invalid energy roster entry");
            var identity = readDigest(buffer);
            var state = version == V1 ? null : readDigest(buffer);
            var fuel = version >= V3 ? readDigest(buffer) : null;
            long posted = version >= V4 ? buffer.getLong() : 0;
            if (posted < 0 || posted > SlimeworksEnergyNetwork.MAX_UNITS || (posted != 0 && NO_FUEL.equals(fuel)))
                throw new IOException("Invalid posted generator balance");
            Allocation allocation = null;
            if (version >= V5) {
                long tick = buffer.getLong();
                String digest = readDigest(buffer);
                if (tick < -1 || (tick == -1) != NO_FUEL.equals(digest) || (tick >= 0 && posted == 0))
                    throw new IOException("Invalid reserved generator transfer");
                int code = version >= V6 ? Byte.toUnsignedInt(buffer.get()) : 0;
                boolean charged = version == V7 && code == CHARGED;
                var paid = charged ? null : ElectricFurnace.Recipe.decode(code);
                if (code != 0 && tick < 0) throw new IOException("Settlement without reservation");
                if (tick >= 0) allocation = new Allocation(tick, digest, paid, charged);
            }
            entries.add(new Entry(epoch, floor, identity, state, NO_FUEL.equals(fuel) ? null : fuel, posted, allocation));
        }
        if (version == V3 && entries.stream().noneMatch(entry -> entry.fuelDigest() != null))
            throw new IOException("Empty fuel seal");
        if (version == V4 && entries.stream().noneMatch(entry -> entry.postedBalance() != 0))
            throw new IOException("Empty generator posting");
        if (version == V5 && entries.stream().noneMatch(entry -> entry.allocation() != null))
            throw new IOException("Empty generator reservation");
        if (version == V6 && entries.stream().noneMatch(e -> e.allocation() != null && e.allocation().paid() != null))
            throw new IOException("Empty machine debit");
        if (version == V7 && entries.stream().noneMatch(e -> e.allocation() != null && e.allocation().charged()))
            throw new IOException("Empty capacitor settlement");
        return List.copyOf(entries);
    }

    private static String readDigest(ByteBuffer buffer) {
        byte[] bytes = new byte[32];
        buffer.get(bytes);
        return HEX.formatHex(bytes);
    }

    // The row already binds epoch, revision and static installation fields.
    // PENDING becomes QUARANTINED on restart with exactly the same intent.
    // Stream the bounded allocation into the digest without retaining a second image.
    private static byte[] stateDigest(State state) throws IOException {
        var digest = sha256Digest();
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
        out.writeLong(state.lastSettledTick());
        out.writeLong(state.topologyRevision());
        var intent = state.pending();
        out.writeLong(intent == null ? -1 : intent.tick());
        for (var node : new TreeMap<>(state.nodes()).values()) {
            out.writeLong(node.stored());
            if (intent != null && intent.before().get(node.installation()) != node.stored())
                throw new IOException("Inconsistent pending energy balance");
        }
        if (intent != null) SlimeworksEnergyCheckpoint.writeAllocation(out, intent);
        return digest.digest();
    }

    // A settlement may change stored units and revisions. Replacements,
    // moves and changes of role or limits require a new owner decision.
    private static byte[] identity(State state) throws IOException {
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeInt(state.nodes().size());
        for (var node : new TreeMap<>(state.nodes()).values()) {
            out.writeLong(node.installation().getMostSignificantBits());
            out.writeLong(node.installation().getLeastSignificantBits());
            out.writeLong(node.world().getMostSignificantBits());
            out.writeLong(node.world().getLeastSignificantBits());
            out.writeInt(node.x()); out.writeInt(node.y()); out.writeInt(node.z());
            out.writeUTF(node.kind().name());
            out.writeLong(node.capacity()); out.writeLong(node.maxInput()); out.writeLong(node.maxOutput());
            out.writeLong(node.demand()); out.writeInt(node.priority());
        }
        return hash(bytes.toByteArray());
    }

    private static byte[] hash(byte[] image) {
        return sha256Digest().digest(image);
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }
}
