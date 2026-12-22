package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.CoexistenceTransfer.Result;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

/**
 * One exclusive handoff in a preassigned directory. Never recycle the directory.
 * The initial commitment binds both owners. A durable decision fences repeated
 * corrections even if an earlier dispenser image comes back after another crash.
 */
public final class CoexistenceTransferJournal {
    private static final int MAGIC = 0x53575401; // SWT v1
    private static final int HEADER = 4 + 16 + 1 + 32;
    private static final int READY = HEADER + 32;
    private static final int DECIDED = READY + 1 + 32;
    private final Path directory;
    private final Thread owner;
    private final byte[] image;
    private final UUID operation;
    private final boolean deposit;
    private final String commitment;
    // Granted only to the worker that created and verified both records.
    // Neither the action nor write authority can be reconstructed from disk.
    private volatile Result correction;

    private CoexistenceTransferJournal(Path directory, Thread owner, byte[] image) throws IOException {
        this.directory = directory;
        this.owner = owner;
        this.image = image;
        var body = ByteBuffer.wrap(image);
        if (body.getInt() != MAGIC || !valid(image, HEADER)) throw new IOException("Invalid transfer intent");
        operation = new UUID(body.getLong(), body.getLong());
        int direction = body.get();
        if (direction != 0 && direction != 1) throw new IOException("Invalid direction");
        deposit = direction == 1;
        commitment = "sw1-" + HexFormat.of().formatHex(image, body.position(), HEADER);
        if (decided() && ((image[READY] != 0 && image[READY] != 1) || !valid(image, READY + 1)))
            throw new IOException("Invalid transfer decision");
    }

    public UUID operation() { return operation; }
    public String commitment() { return commitment; }
    public boolean decided() { return image.length == DECIDED; }

    public boolean deposit() { return deposit; }

    /**
     * Resolve the two supported workshop slots using the original commitment.
     * Each candidate excludes only its own tray slot and the peer's hotbar slot.
     * This identifies the route even on a zero/zero split. It grants no writes.
     */
    public OptionalInt resolveSlot(CoexistenceTransfer output, CoexistenceTransfer hardware) {
        if (Thread.currentThread() != owner || output == null || hardware == null
                || output.slot() != 1 || hardware.slot() != 8
                || !sameOperation(output) || !sameOperation(hardware)) return OptionalInt.empty();
        boolean first = commitment.equals(output.commitment());
        boolean last = commitment.equals(hardware.commitment());
        if (first == last) return OptionalInt.empty();
        return OptionalInt.of(first ? output.slot() : hardware.slot());
    }

    private boolean sameOperation(CoexistenceTransfer transfer) {
        return operation.equals(transfer.operation()) && deposit == transfer.deposit();
    }

    private static void worker(Thread owner) {
        if (Objects.requireNonNull(owner) == Thread.currentThread())
            throw new IllegalStateException("Storage worker required");
    }

    public static CoexistenceTransferJournal prepare(Path directory, Thread owner, CoexistenceTransfer transfer)
            throws IOException {
        worker(owner);
        var root = directory.toRealPath();
        if (!Files.notExists(root.resolve("transfer.claim"), NOFOLLOW_LINKS))
            throw new IOException("Existing transfer claim");
        var id = transfer.operation();
        var buffer = ByteBuffer.allocate(READY).putInt(MAGIC).putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits()).put((byte) (transfer.deposit() ? 1 : 0))
                .put(HexFormat.of().parseHex(transfer.commitment().substring(4)));
        buffer.put(hash(buffer.array(), HEADER));
        create(root.resolve("transfer.intent"), buffer.array());
        // The caller may have just allocated this directory.
        if (root.getParent() != null) forceDirectory(root.getParent());
        var saved = open(root, owner);
        if (!Arrays.equals(buffer.array(), saved.image)) throw new IOException("Intent changed during preparation");
        return saved;
    }

    public static CoexistenceTransferJournal open(Path directory, Thread owner) throws IOException {
        worker(owner);
        var root = directory.toRealPath();
        var intent = root.resolve("transfer.intent");
        var image = read(intent);
        var claim = root.resolve("transfer.claim");
        if (image.length == READY ? !Files.notExists(claim, NOFOLLOW_LINKS)
                : !Arrays.equals(image, read(claim)) || Files.isSameFile(intent, claim))
            throw new IOException("Incomplete or substituted transfer claim");
        return new CoexistenceTransferJournal(root, owner, image);
    }

    // Filter a fresh comparison of both stamps and both physical images.
    public Result allow(Result observed) {
        if (observed == null) return Result.QUARANTINE;
        if (!decided()) return observed;
        var finalState = image[READY] == 1 ? Result.COMMITTED : Result.UNCHANGED;
        return observed == finalState ? observed : Result.QUARANTINE;
    }

    /**
     * Only the caller that successfully creates the claim can attempt a correction,
     * once, after comparing both physical owners again on the server thread.
     * Reopening the journal can only admit an already aligned result.
     */
    public CoexistenceTransferJournal claim(Result observed) throws IOException {
        worker(owner);
        if (decided() || allow(observed) == Result.QUARANTINE) throw new IOException("No transfer authority");
        boolean after = switch (observed) {
            case COMMITTED -> true;
            case UNCHANGED -> false;
            case CLEAR_STALE_SLOT -> !deposit;
            case RETURN_ESCROW -> deposit;
            default -> throw new IOException("Unconfirmed transfer");
        };
        check();
        var next = ByteBuffer.allocate(DECIDED).put(image).put((byte) (after ? 1 : 0));
        next.put(hash(next.array(), READY + 1));
        // CREATE_NEW arbitrates concurrent workers. A crash before the matching
        // append leaves the claim present and prevents another writer.
        create(directory.resolve("transfer.claim"), next.array());
        var intent = directory.resolve("transfer.intent");
        try (var file = FileChannel.open(intent, READ, WRITE, NOFOLLOW_LINKS);
             var lock = file.tryLock()) {
            if (lock == null || !Arrays.equals(image, read(file)))
                throw new IOException("Busy or stale transfer intent");
            file.position(READY);
            write(file, ByteBuffer.wrap(next.array(), READY, DECIDED - READY));
        } catch (java.nio.channels.OverlappingFileLockException busy) {
            throw new IOException("Busy transfer intent", busy);
        }
        var saved = open(directory, owner);
        if (!Arrays.equals(next.array(), saved.image)) throw new IOException("Transfer decision changed");
        if (observed == Result.CLEAR_STALE_SLOT || observed == Result.RETURN_ESCROW)
            saved.correction = observed;
        return saved;
    }

    /**
     * Spend the sole correction attempt against a fresh pair on the owning thread.
     * A failed comparison consumes the attempt too. The caller must apply the
     * returned slot action immediately, without yielding or updating the player.
     */
    public synchronized Result consumeCorrection(CoexistenceTransfer current, String playerStamp, byte[] held,
            String tileStamp, byte[] slot) {
        var action = correction;
        correction = null;
        if (action == null || Thread.currentThread() != owner || current == null
                || !sameOperation(current)
                || current.review(commitment, playerStamp, held, tileStamp, slot) != action)
            return Result.QUARANTINE;
        return action;
    }

    public void check() throws IOException {
        worker(owner);
        if (!Arrays.equals(image, open(directory, owner).image)) throw new IOException("Stale transfer journal");
    }

    private static void create(Path path, byte[] bytes) throws IOException {
        try (var file = FileChannel.open(path, CREATE_NEW, WRITE)) {
            write(file, ByteBuffer.wrap(bytes));
        }
        forceDirectory(path.getParent());
    }

    private static void forceDirectory(Path directory) throws IOException {
        try (var parent = FileChannel.open(directory, READ)) {
            parent.force(true);
        }
    }

    private static void write(FileChannel file, ByteBuffer bytes) throws IOException {
        while (bytes.hasRemaining()) if (file.write(bytes) <= 0) throw new IOException("Short transfer write");
        file.force(true);
    }

    private static byte[] read(Path path) throws IOException {
        if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) throw new IOException("Missing transfer evidence");
        try (var file = FileChannel.open(path, READ, NOFOLLOW_LINKS)) {
            return read(file);
        }
    }

    private static byte[] read(FileChannel file) throws IOException {
        long size = file.size();
        if (size != READY && size != DECIDED) throw new IOException("Invalid transfer length");
        var bytes = ByteBuffer.allocate((int) size);
        while (bytes.hasRemaining()) if (file.read(bytes) <= 0) throw new IOException("Short transfer read");
        if (file.size() != size) throw new IOException("Changed transfer length");
        return bytes.array();
    }

    private static boolean valid(byte[] bytes, int length) {
        return Arrays.equals(hash(bytes, length), 0, 32, bytes, length, length + 32);
    }

    private static byte[] hash(byte[] bytes, int length) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(bytes, 0, length);
            return digest.digest();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
