package io.github.wickidcow.slimeworks;

import io.github.pylonmc.rebar.addon.RebarAddon;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.AddonPageButton;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.wickidcow.slimeworks.guide.GuideCatalog;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.IOException;
import java.util.Locale;

/** Fresh native addon; deliberately no Slimefun or Pylon runtime dependency. */
public final class Slimeworks extends JavaPlugin implements RebarAddon {
    private AddonPageButton guideButton;

    @Override public JavaPlugin getJavaPlugin() { return this; }
    @Override public Material getMaterial() { return Material.SLIME_BALL; }
    @Override public Locale getDefaultLanguage() { return Locale.ENGLISH; }
    @Override public NamespacedKey getKey() { return new NamespacedKey("slimeworks", "slimeworks"); }

    @Override public void onEnable() {
        registerWithRebar();
        final GuideCatalog catalog;
        try {
            catalog = GuideCatalog.load();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load guide catalog", e);
        }
        var selection = page("selection");
        var core = page("core");
        for (var category : catalog.categories()) {
            core.addPage(Material.valueOf(category.icon()), page(category.id()));
        }
        selection.addPage(Material.CRAFTING_TABLE, core);
        for (var addon : catalog.addons()) {
            selection.addPage(Material.BOOK, page("addon_" + addon.id()));
        }
        guideButton = new AddonPageButton(this, selection);
        RebarGuide.getRootPage().addButton(guideButton);
        verifyFoundation(catalog, selection, core);
        getLogger().info("Slimeworks guide initialized: " + catalog.categories().size() + " core categories, "
                + catalog.addons().size() + " planned addons; zero gameplay items.");
    }

    @Override public void onDisable() {
        if (guideButton != null) {
            RebarGuide.getRootPage().getButtons().remove(guideButton);
            guideButton = null;
        }
    }

    /** Startup validation against the real Rebar registry and guide graph. */
    private void verifyFoundation(GuideCatalog catalog, SimpleStaticGuidePage selection, SimpleStaticGuidePage core) {
        if (RebarRegistry.ADDONS.get(getKey()) != this) {
            throw new IllegalStateException("Slimeworks addon not registered in Rebar");
        }
        long rootEntries = RebarGuide.getRootPage().getButtons().stream()
                .filter(b -> b instanceof AddonPageButton a && a.getAddon().getKey().equals(getKey())).count();
        if (rootEntries != 1 || guideButton.getPage() != selection) {
            throw new IllegalStateException("Missing or duplicate Slimeworks root entry");
        }
        var expectedSelection = new java.util.ArrayList<String>();
        expectedSelection.add("core");
        catalog.addons().forEach(a -> expectedSelection.add("addon_" + a.id()));
        verifyPages(selection, expectedSelection);
        verifyPages(core, catalog.categories().stream().map(GuideCatalog.Category::id).toList());
        if (RebarRegistry.ITEMS.getKeys().stream().anyMatch(key -> key.getNamespace().equals("slimeworks"))) {
            throw new IllegalStateException("Foundation must not register placeholder gameplay items");
        }
        getLogger().info("Slimeworks native foundation verification: PASS");
    }

    private static void verifyPages(SimpleStaticGuidePage parent, java.util.List<String> expected) {
        var actual = parent.getButtons().stream().map(button -> {
            if (!(button instanceof PageButton pageButton)
                    || !pageButton.getPage().getKey().getNamespace().equals("slimeworks")) {
                throw new IllegalStateException("Unexpected guide entry in " + parent.getKey());
            }
            return pageButton.getPage().getKey().getKey();
        }).toList();
        if (!actual.equals(expected)) {
            throw new IllegalStateException("Incorrect guide page order: " + parent.getKey());
        }
    }

    private static SimpleStaticGuidePage page(String id) {
        return new SimpleStaticGuidePage(new NamespacedKey("slimeworks", id));
    }
}
