package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFurnaceQueue.Layout;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

/** Closed cohort. Declare before provisioning, then bind the initial order identities once. */
final class SlimeworksEnergyFurnaceSites {
    private static final int MAGIC = 0x53464901; // SFI v1
    private static final int PREFIX = 4 + 16 + 1;
    private static final int SITE = 16 + 6 * 4;
    private static final int HASH = 32;
    private static final int LIMIT = SlimeworksEnergyFurnaceQueue.LIMIT;
    private static final int MAX = PREFIX + SITE * LIMIT + 2 * HASH;

    private final Path file;
    private final Thread owner;
    private final byte[] image;
    private final List<Layout> layouts;
    private final AtomicBoolean fresh;

    private SlimeworksEnergyFurnaceSites(Path file, Thread owner, byte[] image, List<Layout> layouts, boolean fresh) {
        this.file = file;
        this.owner = owner;
        this.image = image;
        this.layouts = List.copyOf(layouts);
        this.fresh = new AtomicBoolean(fresh);
    }

    private static void worker(Thread owner) {
        if (owner == null || owner == Thread.currentThread()) throw new IllegalStateException("Storage worker required");
    }

    private static void add(List<Layout> layouts, Layout site) throws IOException {
        if (site == null || !site.valid()) throw new IOException("Invalid furnace site");
        for (var earlier : layouts) {
            if (earlier.touches(site.generator()) || earlier.touches(site.furnace()))
                throw new IOException("Overlapping furnace sites");
        }
        layouts.add(site);
    }

    static SlimeworksEnergyFurnaceSites declare(Path directory, Thread owner, List<Layout> sites) throws IOException {
        worker(owner);
        int count = sites == null ? 0 : sites.size();
        if (count < 1 || count > LIMIT) throw new IOException("Invalid furnace site count");
        var layouts = new ArrayList<Layout>();
        var id = UUID.randomUUID();
        var body = ByteBuffer.allocate(PREFIX + count * SITE);
        body.putInt(MAGIC).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put((byte) count);
        for (int i = 0; i < count; i++) {
            var site = sites.get(i);
            add(layouts, site);
            var world = site.generator().world();
            body.putLong(world.getMostSignificantBits()).putLong(world.getLeastSignificantBits());
            for (var pos : List.of(site.generator(), site.furnace())) body.putInt(pos.x()).putInt(pos.y()).putInt(pos.z());
        }
        var bytes = ByteBuffer.allocate(body.capacity() + HASH).put(body.array())
                .put(SlimeworksEnergyFuel.digest(body.array())).array();
        var file = directory.toRealPath().resolve("furnace-sites.sfi");
        try (var channel = FileChannel.open(file, CREATE_NEW, WRITE)) {
            write(channel, bytes);
        }
        try (var parent = FileChannel.open(file.getParent(), READ)) {
            parent.force(true);
        }
        var result = new SlimeworksEnergyFurnaceSites(file, owner, bytes, layouts, true);
        result.check();
        return result;
    }

    // Addresses are for denial only. A missing or partial seal must never hide a declared site.
    static SlimeworksEnergyFurnaceSites read(Path directory, Thread owner) throws IOException {
        worker(owner);
        var file = directory.toRealPath().resolve("furnace-sites.sfi");
        var image = load(file);
        var body = ByteBuffer.wrap(image);
        if (body.getInt() != MAGIC) throw new IOException("Unexpected site version");
        int count = Byte.toUnsignedInt(body.get(PREFIX - 1));
        int end = PREFIX + count * SITE;
        if (count < 1 || count > LIMIT || image.length < end + HASH || image.length > end + 2 * HASH
                || !Arrays.equals(SlimeworksEnergyFuel.digest(Arrays.copyOf(image, end)), 0, HASH, image, end, end + HASH))
            throw new IOException("Invalid furnace site inventory");
        body.position(PREFIX);
        var layouts = new ArrayList<Layout>();
        for (int i = 0; i < count; i++) {
            var world = new UUID(body.getLong(), body.getLong());
            add(layouts, new Layout(new Position(world, body.getInt(), body.getInt(), body.getInt()),
                    new Position(world, body.getInt(), body.getInt(), body.getInt())));
        }
        return new SlimeworksEnergyFurnaceSites(file, owner, image, layouts, false);
    }

    List<Layout> layouts() {
        return layouts;
    }

    private int declarationSize() {
        return PREFIX + layouts.size() * SITE + HASH;
    }

    private byte[] seal(byte[] identities) throws IOException {
        var body = ByteBuffer.allocate(declarationSize() + identities.length);
        body.put(image, 0, declarationSize()).put(identities);
        return SlimeworksEnergyFuel.digest(body.array());
    }

    void finish(byte[] identities) throws IOException {
        worker(owner);
        if (!fresh.compareAndSet(true, false)) throw new IOException("Furnace declaration already closed");
        var digest = seal(identities);
        check();
        try (var channel = FileChannel.open(file, READ, WRITE, NOFOLLOW_LINKS);
             var lock = channel.tryLock()) {
            if (lock == null || channel.size() != image.length || !Arrays.equals(image, readBytes(channel)))
                throw new IOException("Changed furnace declaration");
            write(channel, digest);
        } catch (java.nio.channels.OverlappingFileLockException busy) {
            throw new IOException("Busy furnace declaration", busy);
        }
        var expected = ByteBuffer.allocate(image.length + HASH).put(image).put(digest).array();
        if (!Arrays.equals(expected, load(file))) throw new IOException("Unconfirmed furnace inventory");
    }

    void requireSeal(byte[] identities) throws IOException {
        worker(owner);
        if (image.length != declarationSize() + HASH
                || !Arrays.equals(seal(identities), 0, HASH, image, declarationSize(), image.length))
            throw new IOException("Incomplete or substituted furnace cohort");
        check();
    }

    void check() throws IOException {
        worker(owner);
        if (!Arrays.equals(image, load(file))) throw new IOException("Changed furnace inventory");
    }

    private static void write(FileChannel channel, byte[] data) throws IOException {
        var bytes = ByteBuffer.wrap(data);
        while (bytes.hasRemaining()) if (channel.write(bytes) <= 0) throw new IOException("Short site write");
        channel.force(true);
    }

    private static byte[] load(Path file) throws IOException {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw new IOException("Missing furnace inventory");
        try (var channel = FileChannel.open(file, READ, NOFOLLOW_LINKS)) {
            return readBytes(channel);
        }
    }

    private static byte[] readBytes(FileChannel channel) throws IOException {
        long size = channel.size();
        if (size < PREFIX + SITE + HASH || size > MAX) throw new IOException("Invalid furnace inventory size");
        var bytes = ByteBuffer.allocate((int) size);
        channel.position(0);
        while (bytes.hasRemaining()) if (channel.read(bytes) <= 0) throw new IOException("Short site read");
        if (channel.size() != size) throw new IOException("Changed furnace inventory length");
        return bytes.array();
    }
}
