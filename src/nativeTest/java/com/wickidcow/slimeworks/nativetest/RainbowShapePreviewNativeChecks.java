package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

/** Exercise actual startup-installed preview registry, guide and listeners. */
final class RainbowShapePreviewNativeChecks {
    private RainbowShapePreviewNativeChecks() {}

    static void run(JavaPlugin addon, Path marker, Logger logger) throws Exception {
        check(addon.isEnabled(), "Preview plugin did not enable");
        check(Files.isRegularFile(addon.getDataFolder().toPath().resolve("rainbow-preview-world.marker")),
                "Missing preview world marker");
        var items = new SlimeworksItems(addon);
        var recipes = RainbowShapeRecipes.catalog(items);
        check(recipes.size() == 20, "Incomplete preview recipes");
        var listeners = HandlerList.getRegisteredListeners(addon).stream().map(l -> l.getListener()).distinct().toList();
        var station = listeners.stream().filter(EnhancedCraftingListener.class::isInstance)
                .map(EnhancedCraftingListener.class::cast).findFirst().orElseThrow();
        check(listeners.stream().anyMatch(RainbowSlabMergeListener.class::isInstance), "Missing merge listener");
        check(Bukkit.getServicesManager().getRegistrations(RainbowSlabMergeProtection.class).isEmpty(),
                "Default allow provider installed");
        var roots = RebarGuide.getRootPage().getButtons().stream().filter(PageButton.class::isInstance)
                .map(PageButton.class::cast).filter(b -> b.getPage().getKey().getNamespace().equals("slimeworks")).toList();
        check(roots.size() == 1, "Wrong preview root count");
        var core = page(roots.getFirst().getPage(), 0);
        check(((SimpleStaticGuidePage) core).getButtons().size()==20, "Core categories changed");
        var gadgets = page(core,12);
        var gadgetButtons = ((SimpleStaticGuidePage) gadgets).getButtons();
        check(gadgetButtons.size() == 41,
                "Expected 40 core gadgets and one installed shape catalog, got " + gadgetButtons.size());
        check(page(gadgets,6).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "ritual_elytra_scale")),
                "Installed Elytra Scale page missing");
        check(page(gadgets,7).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "ritual_elytra")),
                "Installed craftable Elytra page missing");
        check(page(gadgets,8).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "ritual_infused_elytra")),
                "Installed Infused Elytra page missing");
        check(page(gadgets,9).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "ritual_soulbound_elytra")),
                "Installed Soulbound Elytra page missing");
        check(page(gadgets,10).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "craft_staff_elemental")) &&
                page(gadgets,11).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "craft_staff_elemental_water")) &&
                page(gadgets,12).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "craft_staff_elemental_fire")) &&
                page(gadgets,13).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "craft_staff_elemental_wind")),
                "Installed Staff recipe pages missing");
        check(page(gadgets,38).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "ritual_totem_of_undying")), "Installed Totem page missing");
        check(page(gadgets,39).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "ritual_trident")), "Installed Trident page missing");
        check(((SimpleStaticGuidePage) page(core,9)).getButtons().size() == 25 &&
                page(page(core,9),24).getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "obtain_strange_nether_goo")),
                "Installed Goo acquisition missing");
        var shapeCatalog = page(gadgets,40);
        check(shapeCatalog.getKey().equals(new org.bukkit.NamespacedKey("slimeworks", "rainbow_shapes")) &&
                ((SimpleStaticGuidePage) shapeCatalog).getButtons().size()==8, "Missing native shape groups");
        var world = Bukkit.getWorlds().getFirst();
        if (Files.isRegularFile(marker)) {
            RainbowShapeRestartNativeChecks.verify(world, items, logger, true);
            for (var family : RainbowShapeFamily.values())
                check(RebarRegistry.ITEMS.get(family.key()) != null &&
                        RebarRegistry.BLOCKS.get(family.key()) != null, "Live registration removed");
            Files.delete(marker);
            logger.info("SLIMEWORKS_NATIVE_PREVIEW_RESTART_PASS");
            return;
        }
        var table = world.getBlockAt(40,world.getMinHeight()+89,44);
        var dispenser = table.getRelative(BlockFace.DOWN);
        table.setType(Material.CRAFTING_TABLE,false);
        dispenser.setType(Material.DISPENSER,false);
        var inv = ((Dispenser)dispenser.getState()).getInventory();
        try {
            for (var recipe : recipes) {
                inv.clear();
                var grid = recipe.inputs();
                for (int i=0;i<9;i++) if (grid[i]!=null) inv.setItem(i,grid[i]);
                check(station.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED,
                        "Actual preview listener could not craft "+recipe.id());
                int count=0;
                for (var stack:inv.getContents()) if (stack!=null && stack.isSimilar(recipe.output()))
                    count+=stack.getAmount();
                check(count==recipe.output().getAmount(),"Wrong active preview output");
            }
        } finally {
            inv.clear(); dispenser.setType(Material.AIR,false); table.setType(Material.AIR,false);
        }
        RainbowShapePlacementNativeChecks.run(world,addon,logger);
        RainbowShapeRestartNativeChecks.stage(world,items,logger,true);
        Files.createDirectories(marker.getParent());
        Files.writeString(marker,"preview restart");
        logger.info("SLIMEWORKS_NATIVE_PREVIEW_FIRST_PASS");
    }

    private static GuidePage page(GuidePage parent,int index) {
        return ((PageButton)((SimpleStaticGuidePage)parent).getButtons().get(index)).getPage();
    }
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
}
