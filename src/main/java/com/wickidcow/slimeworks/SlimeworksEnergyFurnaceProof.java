package com.wickidcow.slimeworks;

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

/** One immutable reservation per fuel operation. The trusted pin comes from a separate owner. */
final class SlimeworksEnergyFurnaceProof {
    private static final int MAGIC = 0x53465001; // SFP v1
    private static final int DECLARED = 0x53465002; // SFP v2 requires both order copies
    private static final int ORDER = 0x53464f01; // SFO v1
    private static final int HEADER = Integer.BYTES + 2 * Long.BYTES + 1;

    private SlimeworksEnergyFurnaceProof() {}

    static Path file(Path directory, Path authority, Path checkpoints, UUID operation) throws IOException {
        if (operation == null || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing furnace proof directory or operation");
        var root = directory.toRealPath();
        if (root.startsWith(authority.toRealPath()) || root.startsWith(checkpoints.toRealPath()))
            throw new IOException("Furnace proof storage overlaps the ledger");
        return root.resolve(operation + ".sfp");
    }

    // An intent predates the tile seal. It can never stand in for a payment proof.
    static Path order(Path directory, UUID operation) {
        return directory.resolve(operation + ".sfo");
    }

    private static ByteBuffer intent(UUID operation, ElectricFurnace.Recipe recipe, String reservation) {
        return ByteBuffer.allocate(HEADER + 32).putInt(ORDER)
                .putLong(operation.getMostSignificantBits()).putLong(operation.getLeastSignificantBits())
                .put((byte) recipe.code).put(HexFormat.of().parseHex(reservation)).flip();
    }

    static void declare(Path authority, Path proof, UUID operation, ElectricFurnace.Recipe recipe,
                        String reservation) throws IOException {
        verifyIntent(authority, proof, operation, null, reservation);
        create(order(authority, operation), intent(operation, recipe, reservation));
        create(order(proof.getParent(), operation), intent(operation, recipe, reservation));
        verifyIntent(authority, proof, operation, recipe, reservation);
    }

    // A partial write denies both paths. Never complete a missing mirror on restart.
    static void verifyIntent(Path authority, Path proof, UUID operation, ElectricFurnace.Recipe recipe,
                             String reservation) throws IOException {
        var first = order(authority, operation);
        var second = order(proof.getParent(), operation);
        if (recipe == null) {
            if (Files.notExists(first, LinkOption.NOFOLLOW_LINKS)
                    && Files.notExists(second, LinkOption.NOFOLLOW_LINKS)) return;
            throw new IOException("Unexpected furnace order");
        }
        verifyCopy(first, operation, recipe, reservation);
        verifyCopy(second, operation, recipe, reservation);
        if (Files.isSameFile(first, second)) throw new IOException("Shared furnace order file");
    }

    private static void verifyCopy(Path path, UUID operation, ElectricFurnace.Recipe recipe,
                                   String reservation) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing furnace order");
        var expected = intent(operation, recipe, reservation);
        try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            if (!Arrays.equals(expected.array(), in.readNBytes(expected.capacity() + 1)))
                throw new IOException("Inconsistent furnace order");
        }
    }

    // Called under the authority and component locks before creating next.swr.
    // Never overwrite a previous attempt, even if it left only a partial file.
    static void retain(Path file, UUID operation, ElectricFurnace.Recipe recipe, byte[] image) throws IOException {
        retain(file, operation, recipe, image, false);
    }

    static void retain(Path file, UUID operation, ElectricFurnace.Recipe recipe, byte[] image,
                       boolean declared) throws IOException {
        int format = declared ? DECLARED : MAGIC;
        var buffer = ByteBuffer.allocate(HEADER + image.length);
        buffer.putInt(format).putLong(operation.getMostSignificantBits()).putLong(operation.getLeastSignificantBits())
                .put((byte) recipe.code).put(image).flip();
        create(file, buffer);
        if (!Arrays.equals(image, read(file, operation, recipe, format))) throw new IOException("Furnace proof changed");
    }

    private static void create(Path file, ByteBuffer buffer) throws IOException {
        try (var out = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            while (buffer.hasRemaining()) {
                if (out.write(buffer) <= 0) throw new IOException("Incomplete furnace proof");
            }
            out.force(true);
        }
        try (var parent = FileChannel.open(file.getParent(), StandardOpenOption.READ)) {
            parent.force(true);
        }
    }

    // Require format agreement even when both copies are missing. A declared
    // payment cannot fall back to the older path after a partial restore.
    static byte[] readPayment(Path authority, Path proof, UUID operation, ElectricFurnace.Recipe recipe,
                              String reservation) throws IOException {
        boolean declared = !Files.notExists(order(authority, operation), LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(order(proof.getParent(), operation), LinkOption.NOFOLLOW_LINKS);
        return declared ? readDeclared(authority, proof, operation, recipe, reservation)
                : read(proof, operation, recipe, MAGIC);
    }

    static byte[] readDeclared(Path authority, Path proof, UUID operation, ElectricFurnace.Recipe recipe,
                               String reservation) throws IOException {
        if (reservation == null || !reservation.matches("[0-9a-f]{64}"))
            throw new IOException("Invalid reservation digest");
        verifyIntent(authority, proof, operation, recipe, reservation);
        return read(proof, operation, recipe, DECLARED);
    }

    // Only the caller's independent reservation pin can authenticate the returned roster.
    private static byte[] read(Path file, UUID operation, ElectricFurnace.Recipe recipe, int format) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing furnace proof");
        int limit = HEADER + SlimeworksEnergyRoster.MAX_IMAGE_BYTES;
        byte[] bytes;
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            bytes = in.readNBytes(limit + 1);
        }
        if (bytes.length <= HEADER || bytes.length > limit) throw new IOException("Invalid furnace proof length");
        var buffer = ByteBuffer.wrap(bytes);
        if (buffer.getInt() != format || !new UUID(buffer.getLong(), buffer.getLong()).equals(operation)
                || recipe == null || Byte.toUnsignedInt(buffer.get()) != recipe.code)
            throw new IOException("Unexpected furnace operation or recipe");
        return Arrays.copyOfRange(bytes, HEADER, bytes.length);
    }
}
