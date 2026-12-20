package com.wickidcow.slimeworks;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.UUID;

/** One immutable reservation per fuel operation. The trusted pin comes from a separate owner. */
final class SlimeworksEnergyFurnaceProof {
    private static final int MAGIC = 0x53465001; // SFP v1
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

    // Called under the authority and component locks before creating next.swr.
    // Never overwrite a previous attempt, even if it left only a partial file.
    static void retain(Path file, UUID operation, ElectricFurnace.Recipe recipe, byte[] image) throws IOException {
        var buffer = ByteBuffer.allocate(HEADER + image.length);
        buffer.putInt(MAGIC).putLong(operation.getMostSignificantBits()).putLong(operation.getLeastSignificantBits())
                .put((byte) recipe.code).put(image).flip();
        try (var out = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            while (buffer.hasRemaining()) {
                if (out.write(buffer) <= 0) throw new IOException("Incomplete furnace proof");
            }
            out.force(true);
        }
        try (var parent = FileChannel.open(file.getParent(), StandardOpenOption.READ)) {
            parent.force(true);
        }
        if (!Arrays.equals(image, read(file, operation, recipe))) throw new IOException("Furnace proof changed");
    }

    // Only the caller's independent reservation pin can authenticate the returned roster.
    static byte[] read(Path file, UUID operation, ElectricFurnace.Recipe recipe) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing furnace proof");
        int limit = HEADER + SlimeworksEnergyRoster.MAX_IMAGE_BYTES;
        byte[] bytes;
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            bytes = in.readNBytes(limit + 1);
        }
        if (bytes.length <= HEADER || bytes.length > limit) throw new IOException("Invalid furnace proof length");
        var buffer = ByteBuffer.wrap(bytes);
        if (buffer.getInt() != MAGIC || !new UUID(buffer.getLong(), buffer.getLong()).equals(operation)
                || recipe == null || Byte.toUnsignedInt(buffer.get()) != recipe.code)
            throw new IOException("Unexpected furnace operation or recipe");
        return Arrays.copyOfRange(bytes, HEADER, bytes.length);
    }
}
