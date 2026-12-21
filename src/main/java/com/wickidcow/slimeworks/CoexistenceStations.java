package com.wickidcow.slimeworks;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/** Read once at startup. A disabled station does not disable inventory safeguards. */
record CoexistenceStations(boolean table, boolean compressor, boolean furnace) {
    private static final Set<String> KEYS = Set.of("enabled", "enhanced-crafting-table", "compressor", "electric-furnace");

    static Path prepare(Path data, String name) throws IOException {
        if (name.isBlank() || name.equals(".") || name.equals("..") || name.contains("/")
                || name.contains("\\") || name.contains(":"))
            throw new IllegalArgumentException("Expected a single world directory name");
        Path worlds = data.resolve("worlds");
        Path directory = worlds.resolve(name);
        Path file = directory.resolve("config.yml");
        if (Files.isSymbolicLink(worlds) || Files.isSymbolicLink(directory) || Files.isSymbolicLink(file))
            throw new IOException("World settings cannot use symbolic links: " + file);
        Files.createDirectories(directory);
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            try (var defaults = CoexistenceStations.class.getResourceAsStream("/world-defaults.yml")) {
                if (defaults == null) throw new IOException("Missing bundled world-defaults.yml");
                Files.copy(defaults, file);
            }
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Invalid world settings file: " + file);
        return file;
    }

    static CoexistenceStations parse(Map<String, ?> values) {
        if (!values.keySet().equals(KEYS) || !values.values().stream().allMatch(Boolean.class::isInstance))
            throw new IllegalArgumentException("Expected true or false for each world setting: " + KEYS);
        boolean enabled = Boolean.TRUE.equals(values.get("enabled"));
        return new CoexistenceStations(enabled && Boolean.TRUE.equals(values.get("enhanced-crafting-table")),
                enabled && Boolean.TRUE.equals(values.get("compressor")),
                enabled && Boolean.TRUE.equals(values.get("electric-furnace")));
    }
}
