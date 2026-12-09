package com.wickidcow.slimeworks;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;

/** Explicit, paired-artifact admission for disposable preview test servers. */
final class RainbowShapePreview {
    private RainbowShapePreview() {}

    static boolean admit(JavaPlugin plugin) {
        boolean enabled = plugin.getConfig().getBoolean("rainbow.preview-shapes", false);
        try (var manifest = enabled
                ? plugin.getResource("META-INF/slimeworks/rainbow-preview.sha256") : null) {
            return RainbowPreviewAdmission.verifyAndMark(plugin.getDataFolder().toPath(), enabled, manifest);
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to validate rainbow preview distribution", ex);
        }
    }
}
