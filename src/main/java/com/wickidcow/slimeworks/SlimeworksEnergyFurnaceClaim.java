package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;

/** One enrollment's right to attempt a closed batch. Never recover a writer ID from disk. */
final class SlimeworksEnergyFurnaceClaim {
    private static final int MAGIC = 0x53465101; // SFQ v1
    private static final int SIZE = Integer.BYTES + 3 * 16 + 32;
    final Credit credit;
    final SlimeworksEnergyPins.FurnaceHold hold;
    // A worker may pass the reference to a reviewed index. Only the
    // enrolling thread uses the counters. No world or tile is retained.
    final Thread owner = Thread.currentThread();
    final PoweredFurnaceBatch.Progress progress = new PoweredFurnaceBatch.Progress();
    private boolean attempted;
    private UUID writer;

    SlimeworksEnergyFurnaceClaim(Credit credit) {
        this(credit, null);
    }

    SlimeworksEnergyFurnaceClaim(Credit credit, SlimeworksEnergyPins.FurnaceHold hold) {
        this.hold = hold;
        this.credit = credit;
        if (hold != null && hold.output != null && !hold.inspectOnly()) progress.delivered(hold.output);
    }

    static Path file(Path root, UUID epoch) {
        return root.resolve(epoch + ".sfq");
    }

    // Worker only, inside the pin and checkpoint locks. An abandoned review
    // may finish late. Never let it acquire a second set of fresh paths.
    synchronized boolean acquire(Path authority, Path checkpoints, String paidPin) throws IOException {
        // Inspection never acquires a writer, even if both files disappear.
        if (hold != null && hold.inspectOnly()) return false;
        var plan = credit.debit().plan();
        var epoch = plan.before().componentEpoch();
        var primary = file(authority, epoch);
        var mirror = file(checkpoints, epoch);
        boolean initial = !attempted;
        attempted = true;
        UUID candidate = writer;
        if (initial && Files.notExists(primary, LinkOption.NOFOLLOW_LINKS)
                && Files.notExists(mirror, LinkOption.NOFOLLOW_LINKS)) {
            candidate = UUID.randomUUID();
            var bytes = image(epoch, plan.operation(), paidPin, candidate);
            create(primary, bytes);
            create(mirror, bytes);
        }
        var first = verified(primary, mirror, epoch, plan.operation(), paidPin);
        if (candidate == null) return false;
        if (!Arrays.equals(first, image(epoch, plan.operation(), paidPin, candidate)))
            throw new IOException("Furnace admission changed");
        writer = candidate;
        return true;
    }

    // Compare only. Never construct a writer from a saved claim.
    static byte[] verified(Path primary, Path mirror, UUID epoch, UUID operation, String paidPin) throws IOException {
        var first = read(primary);
        if (!Arrays.equals(first, read(mirror)) || Files.isSameFile(primary, mirror))
            throw new IOException("Inconsistent furnace claims");
        var buffer = ByteBuffer.wrap(first, SIZE - 16, 16);
        var recorded = new UUID(buffer.getLong(), buffer.getLong());
        if (!Arrays.equals(first, image(epoch, operation, paidPin, recorded)))
            throw new IOException("Wrong furnace payment or component");
        return first;
    }

    private static byte[] image(UUID epoch, UUID operation, String paidPin, UUID id) {
        return ByteBuffer.allocate(SIZE).putInt(MAGIC)
                .putLong(epoch.getMostSignificantBits()).putLong(epoch.getLeastSignificantBits())
                .putLong(operation.getMostSignificantBits()).putLong(operation.getLeastSignificantBits())
                .put(HexFormat.of().parseHex(paidPin))
                .putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }

    private static byte[] read(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing furnace claim");
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(SIZE + 1);
            if (bytes.length != SIZE) throw new IOException("Invalid furnace claim length");
            return bytes;
        }
    }

    private static void create(Path path, byte[] bytes) throws IOException {
        try (var out = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            var data = ByteBuffer.wrap(bytes);
            while (data.hasRemaining()) {
                if (out.write(data) <= 0) throw new IOException("Incomplete furnace claim");
            }
            out.force(true);
        }
        try (var parent = FileChannel.open(path.getParent(), StandardOpenOption.READ)) {
            parent.force(true);
        }
    }
}
