package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Craftable native electricity hardware, not yet installable/functional.
 * Original code; observable classic recipes reauthored using native materials.
 */
public final class EnergyHardwareRecipes {
    private EnergyHardwareRecipes() {}
    public static List<Recipe> catalog(SlimeworksItems i) {
        var silver = nativeIngredient("silver_ingot", i.ingot(MetalResource.SILVER));
        var damascus = nativeIngredient("damascus_steel_ingot", i.damascusSteel());
        var motor = nativeIngredient("electric_motor", i.electricMotor());
        var carbon = nativeIngredient("carbon", i.carbon());
        var wire = nativeIngredient("copper_wire", i.copperWire());
        var redstone = vanilla(Material.REDSTONE);
        var rsBlock = vanilla(Material.REDSTONE_BLOCK);
        var alloy = nativeIngredient("redstone_alloy", i.redstoneAlloy());
        var duralumin = nativeIngredient("duralumin_ingot", i.duralumin());
        var sulfate = nativeIngredient("sulfate", i.sulfate());
        var billon = nativeIngredient("billon_ingot", i.billon());
        var steel = nativeIngredient("steel_ingot", i.steel());
        var reinforced = nativeIngredient("reinforced_alloy_ingot", i.reinforcedAlloy());
        var carbonado = nativeIngredient("carbonado", i.carbonado());
        return List.of(
                recipe("energy_regulator", "Energy Regulator", i.energyRegulator(),
                        silver, damascus, silver, damascus, motor, damascus, silver, damascus, silver),
                recipe("energy_connector", "Energy Connector", quantity(i.energyConnector(), 8),
                        carbon, wire, carbon, wire, rsBlock, wire, carbon, wire, carbon),
                recipe("small_capacitor", "Small Energy Capacitor", i.smallCapacitor(),
                        duralumin, sulfate, duralumin,
                        alloy, nativeIngredient("energy_connector", i.energyConnector()), alloy,
                        duralumin, redstone, duralumin),
                recipe("medium_capacitor", "Medium Energy Capacitor", i.mediumCapacitor(),
                        billon, alloy, billon,
                        redstone, nativeIngredient("small_capacitor", i.smallCapacitor()), redstone,
                        billon, alloy, billon),
                recipe("big_capacitor", "Big Energy Capacitor", i.bigCapacitor(),
                        steel, alloy, steel,
                        redstone, nativeIngredient("medium_capacitor", i.mediumCapacitor()), redstone,
                        steel, alloy, steel),
                recipe("large_capacitor", "Large Energy Capacitor", i.largeCapacitor(),
                        reinforced, alloy, reinforced,
                        redstone, nativeIngredient("big_capacitor", i.bigCapacitor()), redstone,
                        reinforced, alloy, reinforced),
                recipe("carbonado_edged_capacitor", "Carbonado-Edged Energy Capacitor", i.carbonadoEdgedCapacitor(),
                        carbonado, alloy, carbonado,
                        redstone, nativeIngredient("large_capacitor", i.largeCapacitor()), redstone,
                        carbonado, alloy, carbonado),
                recipe("energized_capacitor", "Energized Energy Capacitor", i.energizedCapacitor(),
                        carbonado, alloy, carbonado,
                        vanilla(Material.NETHER_STAR),
                        nativeIngredient("carbonado_edged_capacitor", i.carbonadoEdgedCapacitor()),
                        vanilla(Material.NETHER_STAR),
                        carbonado, alloy, carbonado)
        );
    }
    private static Recipe recipe(String id, String label, ItemStack output, Ingredient... grid) {
        return new Recipe("craft_" + id, label, grid, output);
    }
    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
    private static Ingredient nativeIngredient(String id, ItemStack stack) {
        return new Ingredient("slimeworks:" + id, stack);
    }
    private static ItemStack quantity(ItemStack stack, int amount) {
        var copy = stack.clone();
        copy.setAmount(amount);
        return copy;
    }
}
