package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.Arrays;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Original food family: the owner-mapped cooked carrier also supplies base nutrition. */
public final class JerkyRecipes {
    private JerkyRecipes() {}

    public enum Kind {
        BEEF("beef_jerky", "Beef Jerky", Material.COOKED_BEEF),
        PORK("pork_jerky", "Pork Jerky", Material.COOKED_PORKCHOP),
        CHICKEN("chicken_jerky", "Chicken Jerky", Material.COOKED_CHICKEN),
        MUTTON("mutton_jerky", "Mutton Jerky", Material.COOKED_MUTTON),
        RABBIT("rabbit_jerky", "Rabbit Jerky", Material.COOKED_RABBIT),
        FISH("fish_jerky", "Fish Jerky", Material.COOKED_COD);

        private final String id, title;
        private final Material carrier;

        Kind(String id, String title, Material carrier) {
            this.id = id;
            this.title = title;
            this.carrier = carrier;
        }

        public String id() { return id; }
        public String title() { return title; }
        public Material carrier() { return carrier; }
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        Ingredient salt = new Ingredient("slimeworks:salt", items.salt());
        return Arrays.stream(Kind.values()).map(kind -> {
            var meat = new Ingredient(kind.carrier().getKey().toString(), ItemStack.of(kind.carrier()));
            return new Recipe("craft_" + kind.id(), kind.title(),
                    new Ingredient[]{salt,meat,null,null,null,null,null,null,null},
                    items.jerky(kind));
        }).toList();
    }
}
