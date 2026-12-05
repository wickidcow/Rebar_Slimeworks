package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.addon.RebarAddon;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

/** Standalone, native Rebar addon: no Slimefun or Pylon runtime dependency. */
public final class SlimeworksPlugin extends JavaPlugin implements RebarAddon {
    private SlimeworksGuide guide;

    @Override
    public JavaPlugin getJavaPlugin() {
        return this;
    }

    @Override
    public Material getMaterial() {
        return Material.SLIME_BLOCK;
    }

    @Override
    public Locale getDefaultLanguage() {
        return Locale.ENGLISH;
    }

    @Override
    public NamespacedKey getKey() {
        return new NamespacedKey(this, "slimeworks");
    }

    @Override
    public void onEnable() {
        // Rebar expects addon registration before items, researches or guide entries.
        registerWithRebar();

        SlimeworksItems items = new SlimeworksItems(this);
        items.register();

        guide = new SlimeworksGuide(this, items);
        guide.install();

        getServer().getPluginManager().registerEvents(new EnhancedCraftingListener(items), this);
        getServer().getPluginManager().registerEvents(new GoldPanListener(items), this);
        getLogger().info("Slimeworks v" + getPluginMeta().getVersion()
                + " loaded | Rebar addon | report issues: "
                + "https://github.com/wickidcow/Rebar_Slimeworks/issues");
        getLogger().info("Initial milestone only: Enhanced Crafting Table, Gold Pan, Sifted Ore");
    }

    @Override
    public void onDisable() {
        if (guide != null) {
            guide.uninstall();
        }
    }
}
