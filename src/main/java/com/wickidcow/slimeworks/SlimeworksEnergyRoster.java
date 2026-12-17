package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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
    private static final int VERSION = 0x53575201; // SWR v1
    private static final int ROW_BYTES = 16 + 8 + 32;
    private static final int LIMIT = SlimeworksEnergyIndex.MAX_RESERVATIONS;
    private static final HexFormat HEX = HexFormat.of();

    record Entry(UUID epoch, long floor, String installations) {
        void verify(State current) throws IOException {
            if (!epoch.equals(current.componentEpoch()) || current.storeRevision() < floor
                    || !installations.equals(HEX.formatHex(identity(current))))
                throw new IOException("Energy checkpoint does not match the recorded owners");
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
        buffer.putInt(VERSION).putInt(sorted.size());
        for (var state : sorted) {
            var epoch = state.componentEpoch();
            buffer.putLong(epoch.getMostSignificantBits()).putLong(epoch.getLeastSignificantBits());
            buffer.putLong(state.storeRevision()).put(identity(state));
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
        if (image.length < 8 || !HEX.formatHex(hash(image)).equals(sha256) || buffer.getInt() != VERSION)
            throw new IOException("Unrecognized or changed energy roster");
        int count = buffer.getInt();
        if (count < 1 || count > LIMIT || buffer.remaining() != count * ROW_BYTES)
            throw new IOException("Invalid energy roster length");
        var entries = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) {
            var epoch = new UUID(buffer.getLong(), buffer.getLong());
            long floor = buffer.getLong();
            if (floor < 0 || (i > 0 && entries.getLast().epoch().compareTo(epoch) >= 0))
                throw new IOException("Invalid energy roster entry");
            byte[] fingerprint = new byte[32];
            buffer.get(fingerprint);
            entries.add(new Entry(epoch, floor, HEX.formatHex(fingerprint)));
        }
        return List.copyOf(entries);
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
        try {
            return MessageDigest.getInstance("SHA-256").digest(image);
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }
}
