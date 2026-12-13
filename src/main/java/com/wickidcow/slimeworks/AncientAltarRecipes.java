package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Original immutable ritual catalog, shared by the altar and guide. */
public final class AncientAltarRecipes {
    private AncientAltarRecipes() {}

    // Clockwise ring beginning northwest; the center catalyst is never rotated.
    private static final int[] RING = {0,1,2,5,8,7,6,3};

    /** All nine inputs required; slot four is the held catalyst. */
    public record Ritual(String id, String title, ItemStack[] grid, ItemStack result) {
        public Ritual {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            Objects.requireNonNull(grid);
            if (grid.length != 9) throw new IllegalArgumentException("Expected nine ritual inputs");
            grid = Arrays.stream(grid).map(input -> {
                if (input == null || input.getType().isAir() || input.getAmount() != 1)
                    throw new IllegalArgumentException("Each ritual cell requires exactly one item");
                return input.clone();
            }).toArray(ItemStack[]::new);
            result = Objects.requireNonNull(result).clone();
            if (result.getType().isAir() || result.getAmount() < 1 ||
                    result.getAmount() > result.getMaxStackSize())
                throw new IllegalArgumentException("Invalid ritual output");
        }
        @Override public ItemStack[] grid() {
            return Arrays.stream(grid).map(ItemStack::clone).toArray(ItemStack[]::new);
        }
        @Override public ItemStack result() { return result.clone(); }
        public Material catalystMaterial() { return grid[4].getType(); }
        public boolean matchesCatalyst(ItemStack actual) { return matchesCell(4, actual); }
        private boolean matchesCell(int index, ItemStack actual) {
            return actual != null && actual.getAmount() > 0 && actual.getType() == grid[index].getType()
                    && grid[index].isSimilar(actual);
        }
        public boolean matches(ItemStack[] actual) {
            if (actual == null || actual.length != 9 || !matchesCatalyst(actual[4])) return false;
            // Preserve clockwise order while permitting any starting pedestal,
            // including the documented cardinal/diagonal interchange.
            // Read the caller's single snapshot; no additional world access.
            for (int shift = 0; shift < RING.length; shift++) {
                boolean matched = true;
                for (int i = 0; i < RING.length; i++) {
                    if (!matchesCell(RING[i], actual[RING[(i + shift) % RING.length]])) {
                        matched = false;
                        break;
                    }
                }
                if (matched) return true;
            }
            return false;
        }
    }

    public static ItemStack[] blankRuneGrid(SlimeworksItems items) {
        ItemStack stone = vanilla(Material.STONE);
        ItemStack lump = items.lump(false, 1);
        return new ItemStack[]{stone.clone(), lump.clone(), stone.clone(),
                lump.clone(), vanilla(Material.OBSIDIAN), lump.clone(),
                stone.clone(), lump.clone(), stone.clone()};
    }

    public static List<Ritual> catalog(SlimeworksItems items) {
        ItemStack m1 = items.lump(false, 1);
        ItemStack m2 = items.lump(false, 2);
        ItemStack m3 = items.lump(false, 3);
        ItemStack e3 = items.lump(true, 3);
        ItemStack feather = vanilla(Material.FEATHER);
        ItemStack tear = vanilla(Material.GHAST_TEAR);
        ItemStack stone = vanilla(Material.STONE);
        ItemStack dirt = vanilla(Material.DIRT);
        ItemStack obsidian = vanilla(Material.OBSIDIAN);
        ItemStack fire = vanilla(Material.FIRE_CHARGE);
        ItemStack water = vanilla(Material.WATER_BUCKET);
        ItemStack sand = vanilla(Material.SAND);
        ItemStack pearl = vanilla(Material.ENDER_PEARL);
        ItemStack eye = vanilla(Material.ENDER_EYE);
        ItemStack iron = vanilla(Material.IRON_INGOT);
        ItemStack wool = vanilla(Material.WHITE_WOOL);
        var rituals = new java.util.ArrayList<>(List.of(
                ritual("blank_rune", "Blank Rune", items.blankRune(), 1, blankRuneGrid(items)),
                ritual("ancient_rune_air", "Ancient Rune (Air)", items.airRune(), 4,
                        feather, m1, feather, tear, items.blankRune(), tear, feather, m1, feather),
                ritual("ancient_rune_earth", "Ancient Rune (Earth)", items.earthRune(), 4,
                        dirt, m1, stone, obsidian, items.blankRune(), obsidian, stone, m1, dirt),
                ritual("ancient_rune_fire", "Ancient Rune (Fire)", items.fireRune(), 4,
                        fire, m2, fire, vanilla(Material.BLAZE_POWDER), items.earthRune(),
                        vanilla(Material.FLINT_AND_STEEL), fire, m2, fire),
                ritual("ancient_rune_water", "Ancient Rune (Water)", items.waterRune(), 4,
                        vanilla(Material.SALMON), m2, water, sand, items.blankRune(), sand, water, m2, vanilla(Material.COD)),
                ritual("ancient_rune_ender", "Ancient Rune (Ender)", items.enderRune(), 6,
                        pearl, e3, pearl, eye, items.blankRune(), eye, pearl, e3, pearl),
                ritual("ancient_rune_lightning", "Ancient Rune (Lightning)", items.lightningRune(), 4,
                        iron, m3, iron, items.airRune(), vanilla(Material.PHANTOM_MEMBRANE), items.waterRune(), iron, m3, iron),
                ritual("ancient_rune_rainbow", "Ancient Rune (Rainbow)", items.rainbowRune(), 1,
                        vanilla(Material.RED_DYE), m3, vanilla(Material.CYAN_DYE), wool, items.enderRune(), wool,
                        vanilla(Material.YELLOW_DYE), e3, vanilla(Material.MAGENTA_DYE)),
                ritual("essence_of_afterlife", "Essence of Afterlife", items.essenceOfAfterlife(), 1,
                        e3, items.airRune(), e3, items.earthRune(), items.necroticSkull(), items.fireRune(), e3, items.waterRune(), e3),
                ritual("ancient_rune_soulbound", "Ancient Rune (Soulbound)", items.soulboundRune(), 1,
                        m3, items.essenceOfAfterlife(), m3, e3, items.enderRune(), e3, m3, items.essenceOfAfterlife(), m3),
                ritual("ancient_rune_enchantment", "Ancient Rune (Enchantment)", items.enchantmentRune(), 1,
                        m3, items.magicalGlass(), m3, items.magicalGlass(), items.lightningRune(), items.magicalGlass(), m3,
                        items.magicalGlass(), m3),
                ritual("synthetic_shulker_shell", "Synthetic Shulker Shell", items.syntheticShulkerShell(), 1,
                        e3, items.enderRune(), e3, items.reinforcedPlate(), vanilla(Material.TURTLE_HELMET),
                        items.reinforcedPlate(), e3, items.enderRune(), e3),
                ritual("infernal_bonemeal", "Infernal Bonemeal", items.infernalBonemeal(), 8,
                        vanilla(Material.NETHER_WART), items.earthRune(), vanilla(Material.NETHER_WART),
                        m2, vanilla(Material.BONE_MEAL), m2,
                        vanilla(Material.NETHER_WART), vanilla(Material.BLAZE_POWDER), vanilla(Material.NETHER_WART)),
                ritual("elytra_scale", "Elytra Scale", items.elytraScale(), 1,
                        e3, vanilla(Material.PHANTOM_MEMBRANE), e3,
                        items.airRune(), feather, items.airRune(),
                        e3, vanilla(Material.PHANTOM_MEMBRANE), e3),
                ritual("elytra", "Elytra", items.elytra(), 1,
                        items.airRune(), items.elytraScale(), items.airRune(),
                        items.elytraScale(), vanilla(Material.LEATHER_CHESTPLATE), items.elytraScale(),
                        items.airRune(), items.elytraScale(), items.airRune()),
                ritual("infused_elytra", "Infused Elytra", items.infusedElytra(), 1,
                        m3, items.enchantmentRune(), m3,
                        items.magicalGlass(), items.elytra(), items.magicalGlass(),
                        m3, items.airRune(), m3),
                ritual("soulbound_elytra", "Soulbound Elytra", items.soulboundElytra(), 1,
                        e3, items.soulboundRune(), e3,
                        items.magicalGlass(), items.infusedElytra(), items.magicalGlass(),
                        e3, vanilla(Material.PHANTOM_MEMBRANE), e3)));
        for (RainbowFamily family : RainbowFamily.values()) {
            ItemStack white = vanilla(family.whiteBase());
            if (family.season() == RainbowFamily.Season.NORMAL) {
                rituals.add(ritual(family.key().getKey(), family.title(), items.rainbowBlock(family), 8,
                        white, white, white, white, items.rainbowRune(), white, white, white, white));
                continue;
            }
            // All three holidays share the same ring geometry; only the three
            // ingredient types differ. The two structural blocks are always white,
            // independently of the seasonal output's mapped base material.
            ItemStack firstDye, secondDye, decoration;
            switch (family.season()) {
                case CHRISTMAS -> {
                    firstDye = vanilla(Material.RED_DYE);
                    secondDye = vanilla(Material.GREEN_DYE);
                    decoration = items.christmasCookie();
                }
                case VALENTINE -> {
                    firstDye = vanilla(Material.RED_DYE);
                    secondDye = vanilla(Material.PINK_DYE);
                    decoration = vanilla(Material.POPPY);
                }
                case HALLOWEEN -> {
                    firstDye = vanilla(Material.ORANGE_DYE);
                    secondDye = vanilla(Material.BLACK_DYE);
                    decoration = vanilla(Material.PUMPKIN);
                }
                default -> throw new IllegalStateException("Unknown seasonal rainbow: " + family);
            }
            rituals.add(ritual(family.key().getKey(), family.title(), items.rainbowBlock(family), 2,
                    firstDye, decoration, secondDye, white, items.rainbowRune(), white,
                    secondDye, decoration, firstDye));
        }
        // This ritual deliberately produces an ordinary Minecraft item. Its
        // recipe key is native; no custom registry entry or death listener.
        ItemStack goldBlock = vanilla(Material.GOLD_BLOCK);
        ItemStack emerald = vanilla(Material.EMERALD);
        rituals.add(ritual("totem_of_undying", "Totem of Undying", vanilla(Material.TOTEM_OF_UNDYING), 1,
                goldBlock, m3, goldBlock,
                emerald, items.essenceOfAfterlife(), emerald,
                goldBlock, m3, goldBlock));
        // Ordinary trident: use the native weapon mechanics, not a custom item.
        ItemStack shell = vanilla(Material.NAUTILUS_SHELL);
        ItemStack staff = items.waterStaff();
        rituals.add(ritual("trident", "Trident", vanilla(Material.TRIDENT), 1,
                shell, m3, shell,
                staff, vanilla(Material.NETHER_STAR), staff,
                items.reinforcedAlloy(), m3, vanilla(Material.DIAMOND_SWORD)));
        if (items.stormStaffEnabled()) {
            ItemStack lightning = items.lightningRune();
            rituals.add(ritual("staff_elemental_storm", "Elemental Staff - Storm", items.stormStaffTemplate(), 1,
                    items.windStaff(), e3, lightning,
                    lightning, items.magicSugar(), lightning,
                    lightning, e3, items.waterStaff()));
        }
        if (items.villagersRuneEnabled()) {
            ItemStack crying = vanilla(Material.CRYING_OBSIDIAN);
            ItemStack goo = items.strangeNetherGoo();
            ItemStack glass = items.magicalGlass();
            rituals.add(ritual("ancient_rune_villagers", "Ancient Rune (Villagers)", items.villagersRune(), 3,
                    crying, goo, m3,
                    glass, items.fireRune(), glass,
                    m3, goo, crying));
        }
        return List.copyOf(rituals);
    }

    private static Ritual ritual(String id, String title, ItemStack result, int count, ItemStack... grid) {
        ItemStack output = result.clone();
        output.setAmount(count);
        return new Ritual("ritual_" + id, title, grid, output);
    }
    private static ItemStack vanilla(Material material) { return ItemStack.of(material); }
}
