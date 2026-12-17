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
import java.util.HexFormat;
import java.util.List;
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
    private static final int V1_ROW_BYTES = 16 + 8 + 32;
    private static final int ROW_BYTES = V1_ROW_BYTES + 32;
    private static final int LIMIT = SlimeworksEnergyIndex.MAX_RESERVATIONS;
    private static final HexFormat HEX = HexFormat.of();

    record Entry(UUID epoch, long floor, String installations, String floorState) {
        void verifyCheckpoint(SlimeworksEnergyCheckpoint.Decoded checkpoint) throws IOException {
            var current = checkpoint.current();
            verify(current);
            var transfer = checkpoint.transfer();
            if (floorState == null || current.storeRevision() == floor || transfer == null) return;

            // Only the latest transfer survives. Compare its retained predecessor
            // at the floor, never a plan recomputed with a newer rotation policy.
            if (transfer.before().storeRevision() == floor) verify(transfer.before());
            else if (transfer.pending().storeRevision() == floor) verify(transfer.pending());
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
        var sorted = orderedOwners(owners);
        var buffer = ByteBuffer.allocate(8 + ROW_BYTES * sorted.size());
        buffer.putInt(V2).putInt(sorted.size());
        for (var state : sorted) {
            var epoch = state.componentEpoch();
            buffer.putLong(epoch.getMostSignificantBits()).putLong(epoch.getLeastSignificantBits());
            buffer.putLong(state.storeRevision()).put(identity(state)).put(stateDigest(state));
        }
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
            image = input.readNBytes(8 + LIMIT * ROW_BYTES + 1);
        }
        var buffer = ByteBuffer.wrap(image);
        if (image.length < 8 || !HEX.formatHex(hash(image)).equals(sha256))
            throw new IOException("Unrecognized or changed energy roster");
        int version = buffer.getInt();
        int rowBytes = switch (version) {
            case V1 -> V1_ROW_BYTES;
            case V2 -> ROW_BYTES;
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
            entries.add(new Entry(epoch, floor, readDigest(buffer), version == V2 ? readDigest(buffer) : null));
        }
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
