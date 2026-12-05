package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import java.util.Objects;

/** Original recipe data shared by the Smeltery and its guide. */
public final class SupplementalSmelteryRecipes {
    private SupplementalSmelteryRecipes() {}
    public enum Group { ALLOY, MATERIAL }
    public record Recipe(String id, String title, Group group, String description,
                         ItemStack output, List<ItemStack> inputs) {
        public Recipe {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            Objects.requireNonNull(group);
            Objects.requireNonNull(description);
            output = Objects.requireNonNull(output).clone();
            inputs = Objects.requireNonNull(inputs).stream().map(ItemStack::clone).toList();
            if (inputs.isEmpty() || inputs.size() > 9 || output.getAmount() != 1 ||
                    output.getType().isAir() || inputs.stream().anyMatch(i -> i.getAmount() != 1 || i.getType().isAir())) {
                throw new IllegalArgumentException("Invalid supplemental Smeltery recipe: " + id);
            }
        }
        @Override public ItemStack output() { return output.clone(); }
        @Override public List<ItemStack> inputs() { return inputs.stream().map(ItemStack::clone).toList(); }
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        ItemStack iron = ItemStack.of(Material.IRON_INGOT);
        ItemStack ironDust = items.dust(MetalResource.IRON);
        ItemStack copperDust = items.dust(MetalResource.COPPER);
        ItemStack aluminumDust = items.dust(MetalResource.ALUMINUM);
        ItemStack aluminum = items.ingot(MetalResource.ALUMINUM);
        ItemStack pane = ItemStack.of(Material.GLASS_PANE);
        return List.of(
                recipe("smelt_silicon", "Silicon", Group.MATERIAL, "Load one plain Quartz Block",
                        items.silicon(), ItemStack.of(Material.QUARTZ_BLOCK)),
                recipe("smelt_ferrosilicon", "Ferrosilicon", Group.ALLOY, "Load Iron Dust, plain Iron Ingot and Silicon",
                        items.ferrosilicon(), ironDust, iron, items.silicon()),
                recipe("smelt_cobalt", "Cobalt Ingot", Group.ALLOY, "Load Iron Dust, Copper Dust and native Nickel Ingot",
                        items.cobalt(), ironDust, copperDust, items.nickel()),
                recipe("smelt_nickel", "Nickel Ingot", Group.ALLOY, "Load Iron Dust, Copper Dust and plain Iron Ingot",
                        items.nickel(), ironDust, copperDust, iron),
                recipe("smelt_gilded_iron", "Gilded Iron", Group.ALLOY, "Load one native 24-Carat Gold and one Iron Dust",
                        items.gildedIron(), items.gold(24), ironDust),
                recipe("smelt_redstone_alloy", "Redstone Alloy Ingot", Group.ALLOY,
                        "Load Redstone, Redstone Block, Ferrosilicon and Hardened Metal",
                        items.redstoneAlloy(), ItemStack.of(Material.REDSTONE), ItemStack.of(Material.REDSTONE_BLOCK),
                        items.ferrosilicon(), items.hardenedMetal()),
                recipe("smelt_synthetic_sapphire", "Synthetic Sapphire", Group.MATERIAL,
                        "Load Aluminum Dust, Aluminum Ingot, Glass, Glass Pane and Lapis Lazuli",
                        items.syntheticSapphire(), aluminumDust, aluminum, ItemStack.of(Material.GLASS),
                        pane, ItemStack.of(Material.LAPIS_LAZULI)),
                recipe("smelt_synthetic_emerald", "Synthetic Emerald", Group.MATERIAL,
                        "Load Aluminum Dust, Aluminum Ingot, Glass Pane and native Synthetic Sapphire",
                        items.syntheticEmerald(), aluminumDust, aluminum, pane, items.syntheticSapphire()),
                recipe("smelt_magnet", "Magnet", Group.MATERIAL,
                        "Load one Nickel Ingot, Aluminum Dust, Iron Dust and Cobalt Ingot",
                        items.magnet(), items.nickel(), aluminumDust, ironDust, items.cobalt()));
    }

    private static Recipe recipe(String id, String title, Group group, String description,
                                 ItemStack output, ItemStack... inputs) {
        return new Recipe(id, title, group, description, output, List.of(inputs));
    }
}
