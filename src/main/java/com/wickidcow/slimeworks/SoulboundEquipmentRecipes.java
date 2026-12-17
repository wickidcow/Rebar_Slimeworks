package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;

/**
 * Original implementation of the public Slimefun Core recipe data:
 * one plain vanilla weapon/tool/armor between two genuine native Essence
 * of Afterlife, produced at the existing Magic Workbench.
 */
public final class SoulboundEquipmentRecipes {
    private SoulboundEquipmentRecipes() {}

    public enum Group { WEAPON, TOOL, ARMOR }

    public enum Kind {
        SWORD("soulbound_sword","Soulbound Sword",Material.DIAMOND_SWORD,Group.WEAPON),
        TRIDENT("soulbound_trident","Soulbound Trident",Material.TRIDENT,Group.WEAPON),
        BOW("soulbound_bow","Soulbound Bow",Material.BOW,Group.WEAPON),
        PICKAXE("soulbound_pickaxe","Soulbound Pickaxe",Material.DIAMOND_PICKAXE,Group.TOOL),
        AXE("soulbound_axe","Soulbound Axe",Material.DIAMOND_AXE,Group.TOOL),
        SHOVEL("soulbound_shovel","Soulbound Shovel",Material.DIAMOND_SHOVEL,Group.TOOL),
        HOE("soulbound_hoe","Soulbound Hoe",Material.DIAMOND_HOE,Group.TOOL),
        HELMET("soulbound_helmet","Soulbound Helmet",Material.DIAMOND_HELMET,Group.ARMOR),
        CHESTPLATE("soulbound_chestplate","Soulbound Chestplate",Material.DIAMOND_CHESTPLATE,Group.ARMOR),
        LEGGINGS("soulbound_leggings","Soulbound Leggings",Material.DIAMOND_LEGGINGS,Group.ARMOR),
        BOOTS("soulbound_boots","Soulbound Boots",Material.DIAMOND_BOOTS,Group.ARMOR);

        private final String id,title;
        private final Material carrier;
        private final Group group;
        Kind(String id,String title,Material carrier,Group group) {
            this.id=id;this.title=title;this.carrier=carrier;this.group=group;
        }
        public String id(){return id;}
        public String title(){return title;}
        public Material carrier(){return carrier;}
        public Group group(){return group;}
    }

    public static List<TechnicalCraftingRecipes.Recipe> catalog(SlimeworksItems items) {
        var essence = new TechnicalCraftingRecipes.Ingredient(
                "slimeworks:essence_of_afterlife",items.essenceOfAfterlife());
        var recipes = new ArrayList<TechnicalCraftingRecipes.Recipe>();
        for (var kind : Kind.values()) {
            var vanilla = new TechnicalCraftingRecipes.Ingredient(
                    kind.carrier().getKey().toString(),ItemStack.of(kind.carrier()));
            recipes.add(new TechnicalCraftingRecipes.Recipe(
                    "craft_"+kind.id(),kind.title(),new TechnicalCraftingRecipes.Ingredient[]{
                            null,essence,null,
                            null,vanilla,null,
                            null,essence,null
                    },items.soulbound(kind)));
        }
        return List.copyOf(recipes);
    }
}
