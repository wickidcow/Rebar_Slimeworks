package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/**
 * Independently authored shaped catalog. Exact ingredient cells and quantities
 * are observable public gameplay facts, not imported crafting implementation.
 */
public final class CoreComponentRecipes {
    private CoreComponentRecipes() {}

    public static List<Recipe> electrical(SlimeworksItems items) {
        Ingredient zinc = nativeItem("zinc_ingot", items.ingot(MetalResource.ZINC));
        Ingredient copper = nativeItem("copper_ingot", items.ingot(MetalResource.COPPER));
        Ingredient sulfate = nativeItem("sulfate", items.sulfate());
        Ingredient redstone = vanilla(Material.REDSTONE);
        Ingredient nickel = nativeItem("nickel_ingot", items.nickel());
        Ingredient magnet = nativeItem("magnet", items.magnet());
        Ingredient cobalt = nativeItem("cobalt_ingot", items.cobalt());
        Ingredient battery = nativeItem("battery", items.battery());
        Ingredient wire = nativeItem("copper_wire", items.copperWire());
        Ingredient electro = nativeItem("electro_magnet", items.electromagnet());
        Ingredient motor = nativeItem("electric_motor", items.electricMotor());
        Ingredient aluminum = nativeItem("aluminum_ingot", items.ingot(MetalResource.ALUMINUM));
        Ingredient ice = vanilla(Material.ICE);

        return List.of(
                recipe("battery", "Battery", items.battery(),
                        null, redstone, null,
                        zinc, sulfate, copper,
                        zinc, sulfate, copper),
                recipe("copper_wire", "Copper Wire", amount(items.copperWire(), 8),
                        null, null, null,
                        copper, copper, copper,
                        null, null, null),
                recipe("electro_magnet", "Electromagnet", items.electromagnet(),
                        nickel, magnet, cobalt,
                        null, battery, null,
                        null, null, null),
                recipe("electric_motor", "Electric Motor", items.electricMotor(),
                        wire, wire, wire,
                        null, electro, null,
                        wire, wire, wire),
                recipe("heating_coil", "Heating Coil", items.heatingCoil(),
                        wire, wire, wire,
                        wire, motor, wire,
                        wire, wire, wire),
                recipe("cooling_unit", "Cooling Unit", items.coolingUnit(),
                        ice, ice, ice,
                        aluminum, motor, aluminum,
                        ice, ice, ice));
    }

    public static List<Recipe> utility(SlimeworksItems items) {
        Ingredient lead = nativeItem("lead_ingot", items.ingot(MetalResource.LEAD));
        Ingredient steel = nativeItem("steel_ingot", items.steel());
        return List.of(
                recipe("output_chest", "Output Chest", items.outputChest(),
                        lead, vanilla(Material.HOPPER), lead,
                        lead, vanilla(Material.CHEST), lead,
                        null, lead, null),
                recipe("chain", "Chain", amount(items.chain(), 8),
                        null, null, steel,
                        null, steel, null,
                        steel, null, null));
    }

    private static Recipe recipe(String id, String title, ItemStack output, Ingredient... grid) {
        return new Recipe("craft_" + id, title, grid, output);
    }
    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
    private static ItemStack amount(ItemStack item, int count) {
        ItemStack copy = item.clone();
        copy.setAmount(count);
        return copy;
    }
}
