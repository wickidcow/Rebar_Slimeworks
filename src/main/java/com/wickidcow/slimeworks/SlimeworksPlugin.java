package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.addon.RebarAddon;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

/** Standalone native Rebar addon; no Slimefun or Pylon runtime dependency. */
public final class SlimeworksPlugin extends JavaPlugin implements RebarAddon {
    // JVM method descriptors for Rebar item/block registration changed in 0.47.
    private static final String SUPPORTED_REBAR_VERSION = "0.47.0-26.3";
    private SlimeworksGuide guide;
    private RainbowAnimation rainbowAnimation;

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
        var rebar = getServer().getPluginManager().getPlugin("Rebar");
        if (rebar == null || !rebar.isEnabled() ||
                !SUPPORTED_REBAR_VERSION.equals(rebar.getPluginMeta().getVersion())) {
            getLogger().severe("Unsupported Rebar runtime: " +
                    (rebar == null ? "missing" : rebar.getPluginMeta().getVersion()) +
                    "; Slimeworks requires upstream Rebar " + SUPPORTED_REBAR_VERSION +
                    ". Native registration is disabled to protect world items and blocks.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        if (CoexistencePreview.installOrStop(this)) return;
        registerWithRebar();
        boolean rainbowPreview = RainbowShapePreview.admit(this);
        SlimeworksItems items = new SlimeworksItems(this);
        items.register();
        if (rainbowPreview) items.registerRainbowPreview();
        // Genuine crafted hardware must never fall back to ordinary head placement.
        getServer().getPluginManager().registerEvents(new EnergyHardwarePlacementGuard(), this);
        rainbowAnimation = new RainbowAnimation(this, getConfig().getInt("rainbow.blocks-per-update", 32),
                getConfig().getInt("rainbow.color-interval-ticks", 20),
                getConfig().getInt("rainbow.max-tracked-blocks", 4096), getConfig().getBoolean("rainbow.animate", true));
        getServer().getPluginManager().registerEvents(rainbowAnimation, this);
        guide = rainbowPreview ? SlimeworksGuide.forRainbowShapePreview(this, items)
                : new SlimeworksGuide(this, items);
        guide.install();
        // Paper native BasicCommand: primary name remains safe if another plugin
        // already owns the optional /sw alias. This does not add a guide root.
        registerCommand("slimeworks", "Open the Slimeworks Rebar guide",
                java.util.List.of("sw"), new SlimeworksGuideCommand(this, guide.landingPage()));
        OutputChestSupport outputChests = new OutputChestSupport(this, items);
        getServer().getPluginManager().registerEvents(outputChests, this);
        getServer().getPluginManager().registerEvents(new AncientAltarSupport(items, getLogger()), this);
        getServer().getPluginManager().registerEvents(new AdvancedRuneListener(items), this);
        if (items.villagersRuneEnabled()) {
            getServer().getPluginManager().registerEvents(new VillagerRuneTransaction(items.villagersRune(), getLogger()), this);
            getLogger().warning("Villagers Rune opted in: use requires explicit permission and exactly one live VillagerRuneProtection provider; no adapter is bundled.");
        }
        getServer().getPluginManager().registerEvents(
                rainbowPreview ? EnhancedCraftingListener.forRainbowShapePreview(items, getLogger(), outputChests)
                        : new EnhancedCraftingListener(items, getLogger(), outputChests), this);
        if (rainbowPreview) {
            getServer().getPluginManager().registerEvents(new RainbowSlabMergeListener(getLogger()), this);
            getLogger().warning("RAINBOW PREVIEW ACTIVE: disposable test worlds only. Merges require explicit permission and a live protection provider.");
        }
        getServer().getPluginManager().registerEvents(new GoldPanListener(items), this);
        getServer().getPluginManager().registerEvents(new KnowledgeFlaskListener(items, getLogger()), this);
        getServer().getPluginManager().registerEvents(new EnderBackpackListener(items), this);
        getServer().getPluginManager().registerEvents(new WaterStaffListener(items), this);
        getServer().getPluginManager().registerEvents(new AngelTalismanListener(items), this);
        getServer().getPluginManager().registerEvents(new TravellerTalismanListener(items), this);
        if (items.anvilTalismansEnabled()) {
            getServer().getPluginManager().registerEvents(new AnvilTalismanTransaction(items, getLogger()), this);
            getLogger().warning("Anvil Talismans opted in: experimental pre-break repair; explicit permission and research required. Test with your server's plugins before granting use.");
        }
        if (items.magicianWiseTalismansEnabled()) {
            getServer().getPluginManager().registerEvents(new MagicianTalismanListener(items, getLogger()), this);
            getServer().getPluginManager().registerEvents(new WiseTalismanListener(items, getLogger()), this);
            getLogger().warning("Magician/Wise Talismans opted in: experimental enchantment and attributed XP proposals; explicit permissions and research required. Test before granting use.");
        }
        // Keep the component guard even when its registry is disabled.
        getServer().getPluginManager().registerEvents(new MagicEyeGuard(), this);
        if (items.remainingTalismansEnabled()) {
            getServer().getPluginManager().registerEvents(new RemainingTalismans(items,getLogger()), this);
            getLogger().warning("Remaining Talismans opted in: experimental native proposals; explicit permissions and research required.");
        } else if (getConfig().getBoolean("remaining-talismans.enabled",false)) {
            getLogger().warning("Remaining Talismans disabled: enable miner-talismans and magician-wise-talismans first.");
        }
        // Caveman sees the original ore drop before the Miner bonus.
        if (items.minerTalismansEnabled()) {
            getServer().getPluginManager().registerEvents(new MinerTalismanListener(items, getLogger()), this);
            getLogger().warning("Miner Talismans opted in: experimental native ore-drop bonus; explicit permission and research required. Test before granting use.");
        }
        getServer().getPluginManager().registerEvents(new EnvironmentalTalismanListener(items, getLogger()), this);
        getServer().getPluginManager().registerEvents(new WindStaffListener(items), this);
        getServer().getPluginManager().registerEvents(new VampireBladeListener(items,getLogger()), this);
        if (items.stormStaffEnabled()) {
            getServer().getPluginManager().registerEvents(new StormStaffListener(items, getLogger()), this);
            getLogger().warning("Storm Staff opted in: explicit permission, research and one live area/victim protection provider required; no adapter bundled.");
        }
        getServer().getPluginManager().registerEvents(new PortableCrafterListener(items), this);
        getServer().getPluginManager().registerEvents(new MedicalSupplyListener(items, getLogger()), this);
        getServer().getPluginManager().registerEvents(new HeavyCreamGuard(), this);
        getServer().getPluginManager().registerEvents(new FortuneCookieListener(items), this);
        getServer().getPluginManager().registerEvents(new InfernalBonemealListener(items, getLogger()), this);
        getServer().getPluginManager().registerEvents(new BasicCircuitBoardDrops(items,
                BasicCircuitBoardDrops.configuredPercent(this)), this);
        getServer().getPluginManager().registerEvents(new StrangeNetherGooBarter(items,
                StrangeNetherGooBarter.configuredPercent(this)), this);
        getServer().getPluginManager().registerEvents(new OreWasherListener(items, outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new SmelteryListener(items, outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new JuicerListener(items, outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new CompressorListener(items, outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new PressureChamberListener(items, outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new OreCrusherListener(items, outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new GrindStoneListener(items, outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new TableSawListener(outputChests, getLogger()), this);
        getServer().getPluginManager().registerEvents(new PanningMachineListener(items, outputChests, getLogger()), this);
        getLogger().info("Slimeworks v" + getPluginMeta().getVersion()
                + " loaded | Rebar addon | report issues: "
                + "https://github.com/wickidcow/Rebar_Slimeworks/issues");
        getLogger().info("Core development: Enhanced Crafting Table, Gold Pan, Sifted Ore, Output Chest, 9 Dusts, Ore Washer, Smeltery, Compressor, Pressure Chamber, Ore Crusher, Grind Stone, Table Saw, Automated Panning Machine, Armor Forge, Magic Workbench and Ancient Altar");
    }

    @Override
    public void onDisable() {
        if (rainbowAnimation != null) rainbowAnimation.close();
        if (guide != null) guide.uninstall();
    }
}
