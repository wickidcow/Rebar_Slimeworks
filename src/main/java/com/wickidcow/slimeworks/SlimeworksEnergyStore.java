package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Inactive, blocking reference writer for one SW-EU component. Dedicated
 * storage worker only. Never open on the tick thread. Only the logical energy
 * balances belong to this writer, not fuel, inventories or machine outputs.
 */
final class SlimeworksEnergyStore implements AutoCloseable {
    // Avoid opening a second descriptor in this JVM. On some filesystems
    // closing that descriptor would release the process's existing lock.
    private static final Set<Path> OPEN = ConcurrentHashMap.newKeySet();
    private final Path directory, file, staging, marker;
    private final FileChannel lock;
    private Reservation reserved;
    private State state;
    private byte[] image;
    private boolean uncertain;

    /**
     * One handoff from the disk worker to the owner thread. Do not hold the
     * writer monitor during world reads. Any denied or incomplete observation
     * leaves the durable pending image in place for reconciliation.
     */
    static final class Reservation {
        private final Ticket ticket;
        private final AtomicBoolean attempted = new AtomicBoolean();
        private volatile boolean current;

        private Reservation(Ticket ticket) { this.ticket = ticket; }

        boolean revalidate(UUID liveEpoch, SlimeworksEnergyTopology.Reader live) {
            if (!attempted.compareAndSet(false, true)) return false;
            current = ticket.pending().componentEpoch().equals(liveEpoch) &&
                    SlimeworksEnergyTickJournal.stillCurrent(ticket.pending(), ticket, live);
            return current;
        }
    }

    /** Facts about one forced ledger update, never permission to run a machine. */
    static final class Receipt {
        private final Ticket ticket;
        private final State after;

        private Receipt(Ticket ticket, State after) {
            this.ticket = ticket;
            this.after = after;
        }

        Ticket ticket() { return ticket; }
        State after() { return after; }
    }

    static SlimeworksEnergyStore create(Path directory, State initial) throws IOException {
        return new SlimeworksEnergyStore(directory, initial.componentEpoch(),
                SlimeworksEnergyCheckpoint.initial(initial), 0);
    }

    static SlimeworksEnergyStore reopen(Path directory, UUID epoch, long minimumRevision) throws IOException {
        if (minimumRevision < 0) throw new IllegalArgumentException("Invalid revision floor");
        return new SlimeworksEnergyStore(directory, epoch, null, minimumRevision);
    }

    private SlimeworksEnergyStore(Path root, UUID epoch, byte[] initial, long floor) throws IOException {
        directory = root.toRealPath();
        file = directory.resolve(epoch + ".swe");
        staging = directory.resolve(epoch + ".pending");
        marker = directory.resolve(epoch + ".lock");
        // A missing image is never a request to mint the initial balances again.
        // Keep the marker across restarts. Only explicit provisioning creates it.
        if (!OPEN.add(marker)) throw new IOException("Component already open");
        FileChannel channel = null;
        boolean opened = false;
        try {
            channel = initial == null
                    ? FileChannel.open(marker, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
                    : FileChannel.open(marker, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            lock = channel;
            if (lock.tryLock() == null) throw new IOException("Component already open");
            if (!Files.notExists(staging, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Uncertain staged write requires review");
            if (initial != null) {
                if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Existing component cannot be initialized");
                write(initial);
            }
            image = read();
            state = SlimeworksEnergyCheckpoint.restore(image, epoch);
            if (state.storeRevision() < floor) throw new IOException("Energy checkpoint rolled back");
            opened = true;
        } catch (OverlappingFileLockException busy) {
            throw new IOException("Component already open", busy);
        } finally {
            if (!opened) {
                try {
                    if (channel != null) channel.close();
                } finally {
                    OPEN.remove(marker);
                }
            }
        }
    }

    synchronized State snapshot() {
        if (uncertain || !lock.isOpen()) throw new IllegalStateException("Energy store unavailable");
        return state;
    }

    synchronized Reservation reserve(Ticket ticket) throws IOException {
        if (snapshot().phase() != Phase.READY || !state.equals(ticket.before()) ||
                !ticket.equals(SlimeworksEnergyCheckpoint.canonical(state, ticket.pending().pending().tick())))
            throw new IOException("Stale or inconsistent energy proposal");
        publish(SlimeworksEnergyCheckpoint.transfer(ticket, -1), ticket.pending());
        reserved = new Reservation(ticket);
        return reserved;
    }

    synchronized Receipt settle(Ticket ticket, long newTopologyRevision) throws IOException {
        // Only the immutable ticket retained by this open writer can settle.
        if (snapshot().phase() != Phase.PENDING || reserved == null ||
                reserved.ticket != ticket || !reserved.current)
            throw new IOException("No matching active reservation");
        State next = SlimeworksEnergyCheckpoint.settled(ticket, newTopologyRevision);
        publish(SlimeworksEnergyCheckpoint.transfer(ticket, newTopologyRevision), next);
        reserved = null;
        return new Receipt(ticket, next);
    }

    private void publish(byte[] next, State result) throws IOException {
        uncertain = true;
        if (!Arrays.equals(image, read())) throw new IOException("Stored energy component changed");
        write(next);
        state = result;
        image = next;
        uncertain = false;
    }

    private byte[] read() throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing energy checkpoint");
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return input.readNBytes(SlimeworksEnergyCheckpoint.MAX_BYTES + 1);
        }
    }

    private void write(byte[] bytes) throws IOException {
        try (var out = FileChannel.open(staging, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            var buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) out.write(buffer);
            out.force(true);
        }
        Files.move(staging, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        try (var parent = FileChannel.open(directory, StandardOpenOption.READ)) {
            parent.force(true);
        }
    }

    @Override public synchronized void close() throws IOException {
        if (lock.isOpen()) {
            lock.close();
            OPEN.remove(marker);
        }
    }
}
