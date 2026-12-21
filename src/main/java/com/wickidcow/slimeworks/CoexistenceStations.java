package com.wickidcow.slimeworks;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/** Read once at startup. A disabled station does not disable inventory safeguards. */
record CoexistenceStations(boolean table, boolean compressor, boolean furnace, Set<String> disabled) {
    private static final Set<String> BASE = Set.of("enabled", "enhanced-crafting-table", "compressor", "electric-furnace");

    static final Set<String> EXTRA = Set.of("capacitors", "automatic-generators", "ore-washer", "ore-crusher",
            "grind-stone", "smeltery", "pressure-chamber", "juicer", "armor-forge", "magic-workbench",
            "table-saw", "panning-machine", "ancient-altar");

    boolean active(String key) { return EXTRA.contains(key) && !disabled.contains(key); }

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
        if (!values.keySet().containsAll(BASE)
                || values.keySet().stream().anyMatch(k -> !BASE.contains(k) && !EXTRA.contains(k))
                || !values.values().stream().allMatch(Boolean.class::isInstance))
            throw new IllegalArgumentException("Expected true or false for each world setting: " + BASE + " plus optional " + EXTRA);
        boolean enabled = Boolean.TRUE.equals(values.get("enabled"));
        var off = new java.util.HashSet<String>();
        for (String key : EXTRA) if (!enabled || Boolean.FALSE.equals(values.get(key))) off.add(key);
        return new CoexistenceStations(enabled && Boolean.TRUE.equals(values.get("enhanced-crafting-table")),
                enabled && Boolean.TRUE.equals(values.get("compressor")),
                enabled && Boolean.TRUE.equals(values.get("electric-furnace")), Set.copyOf(off));
    }
}
