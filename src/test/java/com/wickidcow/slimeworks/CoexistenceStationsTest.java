package com.wickidcow.slimeworks;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceStationsTest {
    private final Map<String, Object> values = new HashMap<>(Map.of("enabled", true,
            "enhanced-crafting-table", true, "compressor", true, "electric-furnace", true));

    @Test void createsSeparateDefaultsAndPreservesEdits(@TempDir Path root) throws Exception {
        Path lab = CoexistenceStations.prepare(root, "slimeworks");
        assertEquals(root.resolve("worlds/slimeworks/config.yml"), lab);
        var defaults = Files.readAllLines(lab).stream().filter(line -> !line.startsWith("#")).toList();
        assertEquals(4 + CoexistenceStations.EXTRA.size(), defaults.size());
        CoexistenceStations.EXTRA.forEach(key -> assertTrue(defaults.contains(key + ": true")));
        values.keySet().forEach(key -> assertTrue(defaults.contains(key + ": true")));
        Files.writeString(lab, "enabled: false");
        assertEquals("enabled: false", Files.readString(CoexistenceStations.prepare(root, "slimeworks")));
        assertTrue(Files.readString(CoexistenceStations.prepare(root, "second")).contains("enabled: true"));
        assertThrows(IllegalArgumentException.class, () -> CoexistenceStations.prepare(root, "../outside"));
    }

    @Test void switchesActIndependentlyAndMasterWins() {
        assertEquals(new CoexistenceStations(true, true, true, java.util.Set.of()), CoexistenceStations.parse(values));
        for (String key : values.keySet()) {
            var settings = new HashMap<>(values);
            settings.put(key, false);
            boolean enabled = !key.equals("enabled");
            assertEquals(new CoexistenceStations(enabled && !key.equals("enhanced-crafting-table"),
                    enabled && !key.equals("compressor"), enabled && !key.equals("electric-furnace"), enabled ? java.util.Set.of() : CoexistenceStations.EXTRA),
                    CoexistenceStations.parse(settings));
        }
    }

    @Test void upgradesWithoutRewritingOldKeys() {
        for (String key : CoexistenceStations.EXTRA) {
            assertTrue(CoexistenceStations.parse(values).active(key));
            var changed = new HashMap<>(values);
            changed.put(key, false);
            assertFalse(CoexistenceStations.parse(changed).active(key));
        }
        values.put("enabled", false);
        for (String key : CoexistenceStations.EXTRA) assertFalse(CoexistenceStations.parse(values).active(key));
    }

    @Test void rejectsMistypedOrIncompleteFiles() {
        values.put("compressor", "false");
        assertThrows(IllegalArgumentException.class, () -> CoexistenceStations.parse(values));
        values.remove("compressor");
        assertThrows(IllegalArgumentException.class, () -> CoexistenceStations.parse(values));
    }
}
