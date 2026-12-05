package io.github.wickidcow.slimeworks;

import io.github.pylonmc.rebar.addon.RebarAddon;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.AddonPageButton;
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
        getLogger().info("Slimeworks guide initialized: " + catalog.categories().size() + " core categories, "
                + catalog.addons().size() + " planned addons; zero gameplay items.");
    }

    @Override public void onDisable() {
        if (guideButton != null) {
            RebarGuide.getRootPage().getButtons().remove(guideButton);
            guideButton = null;
        }
    }

    private static SimpleStaticGuidePage page(String id) {
        return new SimpleStaticGuidePage(new NamespacedKey("slimeworks", id));
    }
}
