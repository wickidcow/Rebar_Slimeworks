package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Phase;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.State;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Ticket;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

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
    private StagedSettlement staged;
    private State state;
    private byte[] image;
    private boolean uncertain;

    /** Same six-face boundary as discovery, precomputed on the storage worker. */
    private static final class Footprint {
        private record Chunk(int x, int z) {}
        private final UUID world;
        private final HashSet<Position> blocks = new HashSet<>();
        private final HashSet<Chunk> chunks = new HashSet<>();

        Footprint(Ticket ticket) {
            var nodes = ticket.before().nodes().values();
            world = nodes.iterator().next().world();
            for (var node : nodes) {
                var position = Position.of(node);
                blocks.add(position);
                blocks.addAll(position.neighbors());
            }
            for (var block : blocks) chunks.add(new Chunk(block.x() >> 4, block.z() >> 4));
        }

        boolean inWorld(UUID id) { return world.equals(id); }
        boolean inChunk(UUID id, int x, int z) { return inWorld(id) && chunks.contains(new Chunk(x, z)); }
        boolean contains(Position position) { return blocks.contains(position); }
    }

    /**
     * One handoff from the disk worker to the owner thread. Do not hold the
     * writer monitor during world reads. Any denied or incomplete observation
     * leaves the durable pending image in place for reconciliation.
     */
    static final class Reservation {
        private final Ticket ticket;
        private enum Gate { OPEN, CHECKING, VERIFIED, REVOKED, PUBLISHING }
        private final AtomicReference<Gate> gate = new AtomicReference<>(Gate.OPEN);

        private final Footprint footprint;

        // The last matching lifecycle notice is sticky, even across an unload/reload
        // or a replacement that restores the same material at the same coordinates.
        enum Notice { NONE, REVOKED, PUBLICATION_CLAIMED }
        private volatile Notice notice = Notice.NONE;

        private Reservation(Ticket ticket) {
            this.ticket = ticket;
            footprint = new Footprint(ticket);
        }

        Notice notice() { return notice; }

        void worldUnavailable(UUID world) {
            if (footprint.inWorld(world)) revoke();
        }

        void chunkUnavailable(UUID world, int chunkX, int chunkZ) {
            if (footprint.inChunk(world, chunkX, chunkZ)) revoke();
        }

        void blockChanged(Position position) {
            if (footprint.contains(position)) revoke();
        }

        private void revoke() {
            notice = invalidate() ? Notice.REVOKED : Notice.PUBLICATION_CLAIMED;
        }

        boolean revalidate(UUID liveEpoch, SlimeworksEnergyTopology.Reader live) {
            if (!gate.compareAndSet(Gate.OPEN, Gate.CHECKING)) return false;
            try {
                return ticket.pending().componentEpoch().equals(liveEpoch) &&
                        SlimeworksEnergyTickJournal.stillCurrent(ticket.pending(), ticket, live) &&
                        gate.compareAndSet(Gate.CHECKING, Gate.VERIFIED);
            } finally {
                gate.compareAndSet(Gate.CHECKING, Gate.REVOKED);
            }
        }

        /**
         * Call before releasing the owner on unload, replacement or authorization loss.
         * Never waits for disk. False means publication won the race, even if I/O later
         * fails. Fence the component until the outcome is reconciled. Never refund it.
         */
        boolean invalidate() {
            return gate.getAndUpdate(g -> g == Gate.PUBLISHING ? g : Gate.REVOKED) != Gate.PUBLISHING;
        }

        private boolean verified() { return gate.get() == Gate.VERIFIED; }
        private boolean beginPublication() { return gate.compareAndSet(Gate.VERIFIED, Gate.PUBLISHING); }
    }

    /** Worker-only handle. The staged bytes are private and confer no machine credit. */
    static final class StagedSettlement {
        private final State after;
        private final byte[] bytes;

        private StagedSettlement(State after, byte[] bytes) {
            this.after = after;
            this.bytes = bytes;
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
                stage(initial);
                install();
            }
            image = read(file);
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
        byte[] pending = SlimeworksEnergyCheckpoint.transfer(ticket, -1);
        uncertain = true;
        verifyImage();
        stage(pending);
        install();
        state = ticket.pending();
        image = pending;
        reserved = new Reservation(ticket);
        uncertain = false;
        return reserved;
    }

    synchronized Receipt settle(Ticket ticket, long newTopologyRevision) throws IOException {
        return commitSettlement(stageSettlement(ticket, newTopologyRevision));
    }

    synchronized StagedSettlement stageSettlement(Ticket ticket, long newTopologyRevision) throws IOException {
        if (snapshot().phase() != Phase.PENDING || reserved == null ||
                reserved.ticket != ticket || !reserved.verified())
            throw new IOException("No matching active reservation");
        State next = SlimeworksEnergyCheckpoint.settled(ticket, newTopologyRevision);
        byte[] bytes = SlimeworksEnergyCheckpoint.transfer(ticket, newTopologyRevision);
        uncertain = true;
        verifyImage();
        stage(bytes);
        staged = new StagedSettlement(next, bytes);
        return staged;
    }

    synchronized Receipt commitSettlement(StagedSettlement transfer) throws IOException {
        if (!lock.isOpen() || transfer == null || transfer != staged)
            throw new IOException("No matching staged settlement");
        staged = null;
        // A slow force can outlive an installation. Check both images again, then
        // arbitrate with the owner immediately before the atomic replacement.
        verifyImage();
        if (!Arrays.equals(transfer.bytes, read(staging))) throw new IOException("Staged energy changed");
        if (!reserved.beginPublication()) throw new IOException("Energy reservation revoked");
        install();
        state = transfer.after;
        image = transfer.bytes;
        var receipt = new Receipt(reserved.ticket, state);
        reserved = null;
        uncertain = false;
        return receipt;
    }

    private void verifyImage() throws IOException {
        if (!Arrays.equals(image, read(file))) throw new IOException("Stored energy component changed");
    }

    private static byte[] read(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing energy checkpoint");
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            return input.readNBytes(SlimeworksEnergyCheckpoint.MAX_BYTES + 1);
        }
    }

    private void stage(byte[] bytes) throws IOException {
        try (var out = FileChannel.open(staging, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            var buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) out.write(buffer);
            out.force(true);
        }
    }

    private void install() throws IOException {
        Files.move(staging, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        try (var parent = FileChannel.open(directory, StandardOpenOption.READ)) {
            parent.force(true);
        }
    }

    @Override public synchronized void close() throws IOException {
        if (lock.isOpen()) {
            if (reserved != null) reserved.invalidate();
            lock.close();
            OPEN.remove(marker);
        }
    }
}
