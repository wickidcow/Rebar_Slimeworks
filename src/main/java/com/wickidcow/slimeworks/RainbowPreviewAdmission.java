package com.wickidcow.slimeworks;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Filesystem-only startup gate, independent of Bukkit for deterministic tests. */
final class RainbowPreviewAdmission {
    static final String MARKER = "rainbow-preview-world.marker";
    static final String PACK = "SlimeworksResourcepack.zip";
    static final long MAX_PACK_BYTES = 16L * 1024 * 1024;
    private static final int MAX_MANIFEST_BYTES = 128;

    private RainbowPreviewAdmission() {}

    static boolean verifyAndMark(Path root, boolean enabled, InputStream manifest) throws IOException {
        Path used = root.resolve(MARKER);
        BasicFileAttributes marker = attributesIfPresent(used);
        if (!enabled) {
            // Missing permissions or I/O errors must not masquerade as a missing marker.
            if (marker != null)
                throw new IllegalStateException("This server used experimental rainbow shapes. Restore the test-world backup before disabling preview.");
            return false;
        }
        if (marker != null && !marker.isRegularFile())
            throw new IllegalStateException("Invalid rainbow preview world marker");
        if (manifest == null)
            throw new IllegalStateException("Rainbow shapes require the separate preview JAR.");
        byte[] raw = manifest.readNBytes(MAX_MANIFEST_BYTES + 1);
        if (raw.length > MAX_MANIFEST_BYTES)
            throw new IllegalStateException("Invalid preview artifact manifest");
        String expected = new String(raw, StandardCharsets.US_ASCII).strip();
        if (!expected.matches("[0-9a-f]{64}"))
            throw new IllegalStateException("Invalid preview artifact manifest");
        Path pack = root.resolve(PACK);
        if (!Files.isRegularFile(pack) || Files.size(pack) > MAX_PACK_BYTES)
            throw new IllegalStateException("Copy the matching preview resource pack into " + root);

        // Bound the bytes actually read, even if the file grows after the size check.
        String actual = hashPack(pack);
        if (!expected.equals(actual))
            throw new IllegalStateException("Rainbow preview resource-pack checksum mismatch");

        // Never truncate or replace an existing marker. Refuse a race with
        // another writer rather than silently admitting a questionable state.
        if (marker == null)
            Files.writeString(used, "Experimental rainbow shape test world; do not downgrade.\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return true;
    }

    private static BasicFileAttributes attributesIfPresent(Path path) throws IOException {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException absent) {
            return null;
        }
    }

    private static String hashPack(Path pack) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
        long total = 0;
        byte[] buffer = new byte[8192];
        try (InputStream input = Files.newInputStream(pack)) {
            for (int read; (read = input.read(buffer)) != -1;) {
                total += read;
                if (total > MAX_PACK_BYTES)
                    throw new IllegalStateException("Rainbow preview pack exceeds size limit");
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
