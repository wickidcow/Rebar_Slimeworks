package com.wickidcow.slimeworks;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * INACTIVE, test-only reference for a durable Cargo intent checkpoint and CAS.
 *
 * Every successful state transition builds a private ledger copy, writes one
 * bounded, checksummed snapshot to a new staging file, forces file contents,
 * atomically replaces the checkpoint, forces its parent directory, THEN
 * publishes the new in-memory ledger. Errors cause permanent write refusal.
 *
 * No Bukkit calls, threads, task scheduling, inventory writes or energy API.
 * Never invoke this blocking fsync path on a Paper main/region thread. The
 * class is deliberately NOT registered or constructed by the live plugin.
 *
 * Restarting with a saved IN_FLIGHT intent gives a read-only quarantined view
 * and blocks ALL new writes: the original pending record remains on disk.
 * Neither checkpoint success nor a caller-supplied observation proves a real
 * source debit, destination credit, or crash-atomic inventory transaction.
 */
final class CargoIntentCheckpointStore implements AutoCloseable {
    private static final int MAGIC = 0x53574353; // SWCS
    private static final int FORMAT = 1;
    private static final int DIGEST_BYTES = 32;
    private static final int MAX_FILE_BYTES = 1024 * 1024;
    private static final int MAX_JOURNAL_BYTES = 512;

    private final Path checkpoint;
    private final Path staging;
    private final Path directory;
    private final FileChannel lockChannel;
    private final FileLock fileLock;
    private final int capacity;
    private CargoIntentLedger ledger;
    private boolean needsReview, uncertain, closed;

    private CargoIntentCheckpointStore(Path checkpoint, Path staging, Path directory,
                                       FileChannel lockChannel, FileLock fileLock,
                                       int capacity, Loaded loaded) {
        this.checkpoint = checkpoint;
        this.staging = staging;
        this.directory = directory;
        this.lockChannel = lockChannel;
        this.fileLock = fileLock;
        this.capacity = capacity;
        this.ledger = loaded.ledger();
        this.needsReview = loaded.needsReview();
    }

    /** One writer per file, across JVMs. Leave the .lock file on disk forever.
     * A leftover .staging file is potential crash evidence, NOT trash. */
    static CargoIntentCheckpointStore open(Path requested, int capacity) throws IOException {
        new CargoIntentLedger(capacity); // Validate bounds before file changes.
        if (requested == null) throw new IllegalArgumentException("Missing Cargo checkpoint path");
        Path file = requested.toAbsolutePath().normalize();
        Path parent = file.getParent();
        if (parent == null || file.getFileName() == null)
            throw new IllegalArgumentException("Invalid Cargo checkpoint path");
        Files.createDirectories(parent);
        Path temp = file.resolveSibling(file.getFileName() + ".staging");
        Path lockPath = file.resolveSibling(file.getFileName() + ".lock");
        if (Files.isSymbolicLink(file) || Files.isSymbolicLink(temp) ||
                Files.isSymbolicLink(lockPath))
            throw new IOException("Cargo checkpoint paths must not be symlinks");
        FileChannel channel = FileChannel.open(lockPath,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        boolean succeeded = false;
        try {
            FileLock lock;
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException busy) {
                throw new IOException("Cargo checkpoint already owned by another writer", busy);
            }
            if (lock == null) throw new IOException("Cargo checkpoint already locked");
            try {
                if (Files.exists(temp, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Unresolved Cargo staging evidence; manual inspection required");
                Loaded loaded = Files.exists(file, LinkOption.NOFOLLOW_LINKS)
                        ? read(file, capacity)
                        : new Loaded(new CargoIntentLedger(capacity), false);
                var store = new CargoIntentCheckpointStore(file, temp, parent,
                        channel, lock, capacity, loaded);
                succeeded = true;
                return store;
            } finally {
                if (!succeeded && lock.isValid()) lock.release();
            }
        } finally {
            if (!succeeded) channel.close();
        }
    }

    private record Loaded(CargoIntentLedger ledger, boolean needsReview) {}

    /** Safe to inspect during recovery; never grants permission to mutate. */
    synchronized CargoIntentJournal.State inspect(UUID transaction) {
        ensureOpen();
        return ledger.inspect(transaction);
    }

    synchronized List<CargoIntentJournal.State> snapshot() {
        ensureOpen();
        return ledger.snapshot();
    }

    synchronized boolean needsReview() {
        ensureOpen();
        return needsReview || uncertain;
    }

    synchronized CargoIntentLedger.Result reserve(CargoIntentJournal.State prepared) throws IOException {
        return change(ledger -> ledger.reserve(prepared));
    }

    synchronized CargoIntentLedger.Result begin(CargoIntentJournal.State expected) throws IOException {
        return change(ledger -> ledger.begin(expected));
    }

    synchronized CargoIntentLedger.Result abort(CargoIntentJournal.State expected) throws IOException {
        return change(ledger -> ledger.abort(expected));
    }

    synchronized CargoIntentLedger.Result quarantine(CargoIntentJournal.State expected) throws IOException {
        return change(ledger -> ledger.quarantine(expected));
    }

    /** Model only. A caller-provided observation is NOT an authenticated
     * inventory receipt, so this is not connected to production Cargo. */
    synchronized CargoIntentLedger.Result settle(
            CargoIntentJournal.State expected,
            CargoIntentJournal.Ticket ticket,
            CargoIntentJournal.Observation observation) throws IOException {
        return change(ledger -> ledger.settle(expected, ticket, observation));
    }

    @FunctionalInterface private interface Change {
        CargoIntentLedger.Result apply(CargoIntentLedger candidate);
    }

    private CargoIntentLedger.Result change(Change mutation) throws IOException {
        ensureOpen();
        if (needsReview || uncertain)
            throw new IllegalStateException("Cargo checkpoint requires manual review; writes disabled");
        CargoIntentLedger candidate = ledger.copyActive();
        var outcome = mutation.apply(candidate);
        if (outcome != CargoIntentLedger.Result.APPLIED) return outcome;
        try {
            write(candidate.snapshot());
        } catch (IOException | RuntimeException failure) {
            uncertain = true; // File may have been renamed before the failure.
            throw new IOException("Cargo checkpoint write outcome uncertain; no retry", failure);
        }
        ledger = candidate;
        return outcome;
    }

    private void write(List<CargoIntentJournal.State> states) throws IOException {
        byte[] encoded = encode(states, capacity);
        // Refuse a crash orphan rather than overwriting its forensic evidence.
        if (Files.exists(staging, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Unresolved Cargo staging evidence");
        try (FileChannel writer = FileChannel.open(staging,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(encoded);
            while (buffer.hasRemaining()) writer.write(buffer);
            writer.force(true);
        }
        // No non-atomic rename fallback: accepting one would permit torn
        // revisions and ambiguous recovery on a crash.
        Files.move(staging, checkpoint, StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        // Linux native CI must prove directory force support; unsupported
        // filesystems fail closed, not quietly claim a durable acknowledgement.
        try (FileChannel directoryChannel = FileChannel.open(directory, StandardOpenOption.READ)) {
            directoryChannel.force(true);
        }
    }

    private static byte[] encode(List<CargoIntentJournal.State> states, int capacity) throws IOException {
        if (states.size() > capacity) throw new IOException("Cargo checkpoint over capacity");
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeInt(FORMAT);
        out.writeInt(capacity);
        out.writeInt(states.size());
        for (var state : states) {
            writeOwner(out, state.source());
            writeOwner(out, state.destination());
            byte[] record = CargoIntentJournal.encode(state);
            if (record.length < 1 || record.length > MAX_JOURNAL_BYTES)
                throw new IOException("Cargo record exceeds bound");
            out.writeInt(record.length);
            out.write(record);
        }
        out.flush();
        byte[] body = bytes.toByteArray();
        if (body.length > MAX_FILE_BYTES - DIGEST_BYTES)
            throw new IOException("Cargo checkpoint exceeds size bound");
        out.write(sha256(body));
        out.flush();
        return bytes.toByteArray();
    }

    private static Loaded read(Path checkpoint, int capacity) throws IOException {
        long length = Files.size(checkpoint);
        if (length < 16 + DIGEST_BYTES || length > MAX_FILE_BYTES)
            throw new IOException("Invalid Cargo checkpoint size");
        byte[] encoded = Files.readAllBytes(checkpoint);
        if (encoded.length != length)
            throw new IOException("Cargo checkpoint changed during read");
        byte[] body = Arrays.copyOf(encoded, encoded.length - DIGEST_BYTES);
        byte[] digest = Arrays.copyOfRange(encoded, body.length, encoded.length);
        if (!MessageDigest.isEqual(sha256(body), digest))
            throw new IOException("Cargo checkpoint checksum mismatch");
        try {
            var in = new DataInputStream(new ByteArrayInputStream(body));
            if (in.readInt() != MAGIC || in.readInt() != FORMAT || in.readInt() != capacity)
                throw new IOException("Unknown Cargo checkpoint format or capacity");
            int count = in.readInt();
            if (count < 0 || count > capacity) throw new IOException("Invalid Cargo record count");
            var states = new ArrayList<CargoIntentJournal.State>(count);
            boolean pendingOnRestart = false;
            for (int i = 0; i < count; i++) {
                CargoIntentJournal.Owner from = readOwner(in), to = readOwner(in);
                int recordSize = in.readInt();
                if (recordSize < 1 || recordSize > MAX_JOURNAL_BYTES)
                    throw new IOException("Invalid Cargo journal record size");
                byte[] record = new byte[recordSize];
                in.readFully(record);
                CargoIntentJournal.State stopped = CargoIntentJournal.readStopped(record, from, to);
                if (!Arrays.equals(record, CargoIntentJournal.encode(stopped))) {
                    // readStopped has changed IN_FLIGHT to a quarantined
                    // in-memory view. Keep the raw pending bytes intact.
                    if (stopped.phase() != CargoIntentJournal.Phase.QUARANTINED)
                        throw new IOException("Unexpected Cargo recovery rewrite");
                    pendingOnRestart = true;
                }
                states.add(stopped);
            }
            if (in.read() != -1) throw new IOException("Trailing Cargo checkpoint evidence");
            return new Loaded(CargoIntentLedger.restoreStopped(capacity, states), pendingOnRestart);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            throw new IOException("Untrusted Cargo checkpoint evidence", invalid);
        }
    }

    private static void writeOwner(DataOutputStream out, CargoIntentJournal.Owner owner)
            throws IOException {
        writeUuid(out, owner.world());
        out.writeInt(owner.x());
        out.writeInt(owner.y());
        out.writeInt(owner.z());
        writeUuid(out, owner.installation());
    }

    private static CargoIntentJournal.Owner readOwner(DataInputStream in) throws IOException {
        UUID world = readUuid(in);
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        return new CargoIntentJournal.Owner(world, x, y, z, readUuid(in));
    }

    private static void writeUuid(DataOutputStream out, UUID value) throws IOException {
        out.writeLong(value.getMostSignificantBits());
        out.writeLong(value.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Java runtime missing SHA-256", impossible);
        }
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Cargo checkpoint store is closed");
    }

    @Override public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            if (fileLock.isValid()) fileLock.release();
        } finally {
            lockChannel.close();
        }
    }
}
