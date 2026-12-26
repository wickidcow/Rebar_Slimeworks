package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.ElectricFurnace.Recipe;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyFurnaceQueue.Layout;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

/** One closed order. Independent owner evidence only, never a credit or delivery permit. */
final class SlimeworksEnergyFurnaceJournal {
    enum Phase {
        RESERVED(1, null, true), SEALING(2, RESERVED, false), SEALED(3, SEALING, true),
        PAYING(4, SEALED, false), PAID(5, PAYING, true),
        DELIVERING(6, PAID, false), DELIVERED(7, DELIVERING, true), CONTINUING(8, DELIVERED, false),
        RUNNING(9, PAID, false), EXHAUSTED(10, RUNNING, true);

        final byte code;
        final Phase previous;
        final boolean restart;

        Phase(int code, Phase previous, boolean restart) {
            this.code = (byte) code;
            this.previous = previous;
            this.restart = restart;
        }
    }

    private static final int MAGIC = 0x53464a01; // SFJ v1
    private static final int HEADER = 4 + 5 * 16 + 6 * 4 + 1 + 2 * 32;
    private static final int STEP = 1 + 32;
    private static final int MAX = HEADER + 8 * STEP;
    private static final Set<Path> BUSY = ConcurrentHashMap.newKeySet();

    private final SlimeworksEnergyPins pins;
    private final Path directory;
    private final String reservation;
    private final Recipe recipe;
    private final Phase phase;
    private final byte[] image;
    private final SlimeworksEnergyFurnaceSites sites;

    private SlimeworksEnergyFurnaceJournal(SlimeworksEnergyPins pins, Path directory, String reservation,
                                          Recipe recipe, Phase phase, byte[] image,
                                          SlimeworksEnergyFurnaceSites sites) {
        this.sites = sites;
        this.pins = pins;
        this.directory = directory;
        this.reservation = reservation;
        this.recipe = recipe;
        this.phase = phase;
        this.image = image;
    }

    static SlimeworksEnergyFurnaceJournal create(SlimeworksEnergyPins pins, Path directory, Credit credit,
                                                 String reservation, Recipe recipe) throws IOException {
        worker(pins);
        var image = append(header(credit, reservation, recipe), Phase.RESERVED);
        var journal = new SlimeworksEnergyFurnaceJournal(pins, directory.toRealPath(), reservation,
                recipe, Phase.RESERVED, image, null);
        journal.access(null, true);
        return journal;
    }

    record Expected(SlimeworksEnergyPins pins, Path directory, Layout layout, UUID epoch,
                    String reservation, Recipe recipe, Phase phase) {}

    static void sealSites(SlimeworksEnergyFurnaceSites sites, List<Expected> orders) throws IOException {
        review(sites, orders, true);
    }

    // No partial result. The owner still has to compare each lease at use time.
    static List<SlimeworksEnergyFurnaceJournal> openAll(SlimeworksEnergyFurnaceSites sites, List<Expected> orders)
            throws IOException {
        return review(sites, orders, false);
    }

    private static List<SlimeworksEnergyFurnaceJournal> review(SlimeworksEnergyFurnaceSites sites,
            List<Expected> orders, boolean provisioning) throws IOException {
        if (sites == null || orders == null || orders.size() != sites.layouts().size())
            throw new IOException("Incomplete furnace startup inventory");
        var leases = new ArrayList<SlimeworksEnergyFurnaceJournal>();
        var headers = ByteBuffer.allocate(HEADER * sites.layouts().size());
        var identities = new HashSet<UUID>();
        for (int i = 0; i < sites.layouts().size(); i++) {
            var order = orders.get(i);
            if (order == null || order.pins == null || order.directory == null
                    || !sites.layouts().get(i).equals(order.layout) || !identities.add(order.epoch)
                    || provisioning && order.phase != Phase.RESERVED)
                throw new IOException("Unexpected or duplicate furnace declaration");
            var lease = open(order.pins, order.directory, order.layout, order.epoch,
                    order.reservation, order.recipe, order.phase);
            headers.put(lease.image, 0, HEADER);
            // After the address and reservation come the operation and two installation UUIDs.
            var ids = ByteBuffer.wrap(lease.image).position(HEADER - 3 * 16 - 32);
            for (int field = 0; field < 3; field++) {
                if (!identities.add(new UUID(ids.getLong(), ids.getLong())))
                    throw new IOException("Shared furnace operation or installation");
            }
            leases.add(new SlimeworksEnergyFurnaceJournal(lease.pins, lease.directory, lease.reservation,
                    lease.recipe, lease.phase, lease.image, sites));
        }
        if (provisioning) {
            sites.finish(headers.array());
            return List.of();
        }
        sites.requireSeal(headers.array());
        return List.copyOf(leases);
    }

    // Known addresses are already denied by the caller. Compare them before loading
    // the chunk. Neither a tile nor a surviving journal chooses the expected phase.
    static SlimeworksEnergyFurnaceJournal open(SlimeworksEnergyPins pins, Path directory, Layout expected,
                                               UUID epoch, String reservation, Recipe recipe, Phase phase)
            throws IOException {
        worker(pins);
        if (phase == null || !phase.restart) throw new IOException("Unconfirmed furnace transition");
        var prefix = prefix(expected, epoch, reservation, recipe);
        var reader = new SlimeworksEnergyFurnaceJournal(pins, directory.toRealPath(), reservation, recipe, phase, null, null);
        var saved = reader.access(null, false);
        if (saved.length < HEADER || !Arrays.equals(prefix.array(), 0, prefix.position(), saved, 0, prefix.position())
                || !Arrays.equals(saved, history(Arrays.copyOf(saved, HEADER), phase)))
            throw new IOException("Unexpected furnace owner or phase");
        return new SlimeworksEnergyFurnaceJournal(pins, reader.directory, reservation, recipe, phase, saved, null);
    }

    void verify(Credit credit) throws IOException {
        checkOwner(credit);
        access(null, false);
    }

    SlimeworksEnergyFurnaceJournal advance(Credit credit, Phase next) throws IOException {
        checkOwner(credit);
        if (next == null || next.previous != phase) throw new IOException("Invalid furnace transition");
        var updated = append(image, next);
        access(updated, false);
        return new SlimeworksEnergyFurnaceJournal(pins, directory, reservation, recipe, next, updated, sites);
    }

    private static void worker(SlimeworksEnergyPins pins) {
        if (Thread.currentThread() == pins.owner()) throw new IllegalStateException("Storage worker required");
    }

    private void checkOwner(Credit credit) throws IOException {
        worker(pins);
        if (!Arrays.equals(image, 0, HEADER, header(credit, reservation, recipe), 0, HEADER))
            throw new IOException("Changed furnace installation or debit");
    }

    private static ByteBuffer prefix(Layout layout, UUID epoch, String reservation, Recipe recipe) throws IOException {
        if (layout == null || !layout.valid() || epoch == null || reservation == null
                || !reservation.matches("[0-9a-f]{64}") || recipe == null)
            throw new IOException("Invalid furnace owner");
        var bytes = ByteBuffer.allocate(HEADER).putInt(MAGIC);
        id(bytes, epoch);
        id(bytes, layout.generator().world());
        var generator = layout.generator();
        var furnace = layout.furnace();
        bytes.putInt(generator.x()).putInt(generator.y()).putInt(generator.z());
        bytes.putInt(furnace.x()).putInt(furnace.y()).putInt(furnace.z());
        return bytes.put((byte) recipe.code).put(HexFormat.of().parseHex(reservation));
    }

    private static byte[] header(Credit credit, String reservation, Recipe recipe) throws IOException {
        var plan = credit.debit().plan();
        var nodes = plan.before().nodes();
        var source = nodes.get(plan.input().generator());
        var load = nodes.values().stream().filter(n -> n.kind() == SlimeworksEnergyNetwork.Kind.CONSUMER)
                .findFirst().orElse(null);
        if (nodes.size() != 2 || source == null || !PoweredFurnaceBatch.pair(credit, source, load))
            throw new IOException("Invalid furnace pair");
        var bytes = prefix(new Layout(Position.of(source), Position.of(load)),
                plan.before().componentEpoch(), reservation, recipe);
        id(bytes, plan.operation());
        id(bytes, source.installation());
        id(bytes, load.installation());
        return bytes.put(SlimeworksEnergyFuel.slotMarker(credit.debit())).array();
    }

    private static void id(ByteBuffer bytes, UUID id) {
        bytes.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
    }

    private static byte[] history(byte[] header, Phase phase) throws IOException {
        return append(phase.previous == null ? header : history(header, phase.previous), phase);
    }

    private static byte[] append(byte[] before, Phase phase) throws IOException {
        var step = Arrays.copyOf(before, before.length + 1);
        step[before.length] = phase.code;
        return ByteBuffer.allocate(before.length + STEP).put(step).put(SlimeworksEnergyFuel.digest(step)).array();
    }

    // Independent write-ahead expectation. The digest binds the full initial owner
    // declaration. Each subsequent byte states which transition must be present.
    private static byte[] expectation(byte[] journal) throws IOException {
        if (journal.length < HEADER + STEP || journal.length > MAX || (journal.length - HEADER) % STEP != 0)
            throw new IOException("Incomplete furnace history");
        var record = ByteBuffer.allocate(4 + 32 + (journal.length - HEADER) / STEP);
        record.putInt(0x53464501).put(SlimeworksEnergyFuel.digest(Arrays.copyOf(journal, HEADER)));
        for (int offset = HEADER; offset < journal.length; offset += STEP) record.put(journal[offset]);
        return record.array();
    }

    private byte[] access(byte[] update, boolean create) throws IOException {
        var primary = directory.resolve("furnace.sfj");
        var mirror = pins.directory().toRealPath().resolve("furnace.sfj");
        var intent = directory.resolve("furnace.sfe");
        if (primary.equals(mirror) || !BUSY.add(primary)) throw new IOException("Busy or shared journal");
        try {
            if (!BUSY.add(mirror)) throw new IOException("Busy journal mirror");
            try {
                if (create) {
                    if (!Files.notExists(mirror, NOFOLLOW_LINKS) || !Files.notExists(primary, NOFOLLOW_LINKS))
                        throw new IOException("Existing furnace journal");
                    initialize(intent, expectation(image));
                    initialize(primary, image);
                    initialize(mirror, image);
                }
                if (!Files.isRegularFile(primary, NOFOLLOW_LINKS) || !Files.isRegularFile(mirror, NOFOLLOW_LINKS)
                        || !Files.isRegularFile(intent, NOFOLLOW_LINKS) || Files.isSameFile(intent, primary)
                        || Files.isSameFile(intent, mirror) || Files.isSameFile(primary, mirror)) throw new IOException("Missing or aliased furnace journal");
                try (var first = FileChannel.open(primary, READ, WRITE, NOFOLLOW_LINKS);
                     var lock = first.tryLock();
                     var second = FileChannel.open(mirror, READ, WRITE, NOFOLLOW_LINKS);
                     var other = second.tryLock();
                     var anchor = FileChannel.open(intent, READ, WRITE, NOFOLLOW_LINKS);
                     var ownerLock = anchor.tryLock()) {
                    if (lock == null || other == null || ownerLock == null) throw new IOException("Busy furnace journal");
                    var saved = read(first);
                    if (!Arrays.equals(saved, read(second)) || image != null && !Arrays.equals(image, saved))
                        throw new IOException("Stale or inconsistent furnace journal");
                    var before = expectation(saved);
                    checkExpectation(anchor, before);
                    if (sites != null) sites.check();
                    if (update != null) {
                        var after = expectation(update);
                        write(anchor, after, before.length);
                        checkExpectation(anchor, after);
                        write(first, update, saved.length);
                        write(second, update, saved.length);
                        if (!Arrays.equals(update, read(first)) || !Arrays.equals(update, read(second)))
                            throw new IOException("Unconfirmed furnace journal");
                    }
                    return saved;
                } catch (java.nio.channels.OverlappingFileLockException busy) {
                    throw new IOException("Busy furnace journal", busy);
                }
            } finally {
                BUSY.remove(mirror);
            }
        } finally {
            BUSY.remove(primary);
        }
    }

    private static void checkExpectation(FileChannel anchor, byte[] expected) throws IOException {
        if (anchor.size() != expected.length || !Arrays.equals(expected, readExact(anchor, expected.length)))
            throw new IOException("Unexpected furnace intent");
    }

    private static void initialize(Path path, byte[] image) throws IOException {
        try (var channel = FileChannel.open(path, CREATE_NEW, WRITE)) {
            write(channel, image, 0);
        }
        try (var parent = FileChannel.open(path.getParent(), READ)) {
            parent.force(true);
        }
    }

    private static byte[] read(FileChannel channel) throws IOException {
        long size = channel.size();
        if (size < HEADER + STEP || size > MAX) throw new IOException("Invalid furnace journal size");
        return readExact(channel, (int) size);
    }

    private static byte[] readExact(FileChannel channel, int size) throws IOException {
        var bytes = ByteBuffer.allocate(size);
        channel.position(0);
        while (bytes.hasRemaining()) if (channel.read(bytes) <= 0) throw new IOException("Short furnace journal");
        if (channel.size() != size) throw new IOException("Changed furnace journal size");
        return bytes.array();
    }

    private static void write(FileChannel channel, byte[] bytes, int offset) throws IOException {
        var buffer = ByteBuffer.wrap(bytes, offset, bytes.length - offset);
        if (channel.size() != offset) throw new IOException("Changed furnace journal offset");
        channel.position(offset);
        while (buffer.hasRemaining()) if (channel.write(buffer) <= 0) throw new IOException("Short furnace journal write");
        channel.force(true);
    }
}
