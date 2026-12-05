package io.github.wickidcow.slimeworks.guide;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

final class GuideCatalogTest {
    @Test void exactOrderAndCompletePinnedRoster() throws Exception {
        var catalog = GuideCatalog.load();
        assertEquals(List.of("Weapons", "Useful Items", "Basic Machines", "Tools", "Resources", "ExtraGear", "ExtraTools", "Armor", "Food", "Magic Items", "Magical Armor", "Technical Components", "Miscellaneous Items", "Talismans (Tier I)", "Magical Gadgets", "Talismans (Tier II)", "Energy and Electricity", "GPS Based Machines", "Programmable Androids", "Cargo Management"),
                catalog.categories().stream().map(GuideCatalog.Category::title).toList());
        assertEquals(45, catalog.addons().size());
        assertEquals(List.of("infinityexpansion2", "supreme", "fastmachines"),
                catalog.addons().stream().limit(3).map(GuideCatalog.Addon::id).toList());
        assertThrows(UnsupportedOperationException.class, () -> catalog.categories().clear());
        assertThrows(UnsupportedOperationException.class, () -> catalog.addons().clear());
    }

    @Test void rejectsDuplicateKeysAndMissingProvenance() {
        var cat = new GuideCatalog.Category("tools", "Tools", "IRON_PICKAXE");
        assertThrows(IllegalArgumentException.class, () -> new GuideCatalog(List.of(cat, cat), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new GuideCatalog(List.of(), List.of(
                new GuideCatalog.Addon("addon", "Addon", "owner/repo", "missing"))));
        assertThrows(IllegalArgumentException.class, () -> new GuideCatalog(List.of(
                new GuideCatalog.Category("Bad Key", "Tools", "IRON_PICKAXE")), List.of()));
    }
}
