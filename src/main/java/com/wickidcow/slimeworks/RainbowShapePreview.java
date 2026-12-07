package com.wickidcow.slimeworks;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Explicit, paired-artifact admission for disposable preview test servers. */
final class RainbowShapePreview {
    private RainbowShapePreview() {}

    static boolean admit(JavaPlugin plugin) {
        Path root = plugin.getDataFolder().toPath();
        Path used = root.resolve("rainbow-preview-world.marker");
        boolean enabled = plugin.getConfig().getBoolean("rainbow.preview-shapes", false);
        if (!enabled) {
            if (Files.exists(used))
                throw new IllegalStateException("This server used experimental rainbow shapes. Restore the test-world backup before disabling preview.");
            return false;
        }
        try (var manifest = plugin.getResource("META-INF/slimeworks/rainbow-preview.sha256")) {
            if (manifest == null)
                throw new IllegalStateException("Rainbow shapes require the separate preview JAR.");
            String expected = new String(manifest.readAllBytes(), StandardCharsets.US_ASCII).strip();
            if (!expected.matches("[0-9a-f]{64}"))
                throw new IllegalStateException("Invalid preview artifact manifest");
            Path pack = root.resolve("SlimeworksResourcepack.zip");
            if (!Files.isRegularFile(pack) || Files.size(pack) > 16L*1024*1024)
                throw new IllegalStateException("Copy the matching preview resource pack into " + root);
            String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(Files.readAllBytes(pack)));
            if (!expected.equals(actual))
                throw new IllegalStateException("Rainbow preview resource-pack checksum mismatch");
            // A downgrade warning, not a migration or crash-durability guarantee.
            if (!Files.exists(used)) Files.writeString(used, "Experimental rainbow shape test world; do not downgrade.\n");
            return true;
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Unable to validate rainbow preview distribution", ex);
        }
    }
}
