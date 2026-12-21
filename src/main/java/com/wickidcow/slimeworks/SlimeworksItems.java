package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Only register native items with working behavior; 565 pack assets are NOT 565 gameplay items. */
public final class SlimeworksItems {
    private final NamespacedKey goldPanKey;
    private final NamespacedKey siftedOreKey;
    private final NamespacedKey outputChestKey;
    private final NamespacedKey schemaVersionKey;
    private final ItemStack grandmasWalkingStick, grandpasWalkingStick;
    private final ItemStack bladeOfVampires;
    private final ItemStack cobaltPickaxe;
    private final ItemStack goldPan;
    private final ItemStack netherGoldPan;
    private final ItemStack siftedOre;
    private final ItemStack outputChest;
    private final ItemStack salt;
    private final ItemStack solder;
    private final ItemStack bronze;
    private final ItemStack brass;
    private final ItemStack duralumin;
    private final ItemStack billon;
    private final ItemStack aluminumBrass;
    private final ItemStack aluminumBronze;
    private final ItemStack corinthianBronze;
    private final ItemStack carbon;
    private final ItemStack compressedCarbon;
    private final ItemStack steel;
    private final ItemStack damascusSteel;
    private final ItemStack steelPlate;
    private final ItemStack carbonChunk;
    private final ItemStack syntheticDiamond;
    private final ItemStack rawCarbonado;
    private final ItemStack carbonado;
    private final ItemStack hardenedMetal;
    private final ItemStack reinforcedAlloy;
    private final ItemStack reinforcedPlate;
    private final ItemStack crushedOre;
    private final ItemStack pulverizedOre;
    private final ItemStack pureOreCluster;
    private final ItemStack tinyUranium;
    private final ItemStack sulfate;
    private final ItemStack stoneChunk;
    private final ItemStack wheatFlour;
    private final ItemStack silicon;
    private final ItemStack ferrosilicon;
    private final ItemStack nickel;
    private final ItemStack cobalt;
    private final ItemStack gildedIron;
    private final ItemStack redstoneAlloy;
    private final ItemStack syntheticSapphire;
    private final ItemStack syntheticEmerald;
    private final ItemStack basicCircuitBoard;
    private final ItemStack advancedCircuitBoard;
    private final ItemStack magnet;
    private final ItemStack powerCrystal;
    private final ItemStack photovoltaicCell;
    private final ItemStack battery;
    private final ItemStack copperWire;
    private final ItemStack electromagnet;
    private final ItemStack electricMotor;
    private final ItemStack heatingCoil;
    private final ItemStack coolingUnit;
    /** Registered inventory hardware; placement/power remain disabled. */
    private final ItemStack energyRegulator, energyConnector, smallCapacitor, mediumCapacitor, bigCapacitor, largeCapacitor, carbonadoEdgedCapacitor, energizedCapacitor;
    private final ItemStack chain;
    private final ItemStack magicalBookCover;
    private final ItemStack commonTalisman, angelTalisman, enderAngelTalisman, fireTalisman, enderFireTalisman;
    private final ItemStack waterTalisman, enderWaterTalisman, lavaTalisman, enderLavaTalisman;
    private final ItemStack warriorTalisman, enderWarriorTalisman, knightTalisman, enderKnightTalisman;
    private final ItemStack travellerTalisman, enderTravellerTalisman;
    private final ItemStack necroticSkull;
    private final ItemStack flaskOfKnowledge;
    private final ItemStack filledFlask;
    private final ItemStack magicalGlass;
    private final ItemStack ancientPedestal;
    private final ItemStack ancientAltar;
    private final ItemStack blankRune;
    private final ItemStack airRune;
    private final ItemStack earthRune;
    private final ItemStack fireRune;
    private final ItemStack waterRune;
    private final ItemStack enderRune;
    private final ItemStack lightningRune;
    private final ItemStack rainbowRune;
    private final Map<RainbowFamily, ItemStack> rainbowBlocks = new EnumMap<>(RainbowFamily.class);
    private final ItemStack essenceOfAfterlife;
    private final ItemStack soulboundRune;
    private final ItemStack enchantmentRune;
    private final ItemStack syntheticShulkerShell;
    private final ItemStack enderBackpack;
    private final ItemStack elementalStaff, waterStaff, lavaCrystal, fireStaff, windStaff;
    private final ItemStack strangeNetherGoo, villagersRune;
    private final boolean stormStaffEnabled;
    private final boolean anvilTalismansEnabled;
    private final boolean magicianWiseTalismansEnabled;
    private final boolean minerTalismansEnabled;
    private final boolean remainingTalismansEnabled;
    private final ItemStack portableCrafter;
    private final ItemStack cloth;
    private final ItemStack reinforcedCloth;
    private final ItemStack ductTape;
    private final ItemStack rag;
    private final ItemStack bandage;
    private final ItemStack splint;
    private final ItemStack tinCan;
    private final ItemStack heavyCream;
    private final ItemStack cheese;
    private final ItemStack butter;
    private final ItemStack vitamins;
    private final ItemStack medicine;
    private final ItemStack magicSugar;
    private final ItemStack christmasCookie;
    private final ItemStack kelpCookie, monsterJerky, fortuneCookie, dietCookie;
    private final Map<JerkyRecipes.Kind, ItemStack> jerky = new EnumMap<>(JerkyRecipes.Kind.class);
    private final Map<JuiceRecipes, ItemStack> juices = new EnumMap<>(JuiceRecipes.class);
    private final ItemStack infernalBonemeal, elytraScale, elytra, infusedElytra, soulboundElytra;
    private final Map<SoulboundEquipmentRecipes.Kind, ItemStack> soulboundGear =
            new EnumMap<>(SoulboundEquipmentRecipes.Kind.class);
    private final java.util.List<ItemStack> magicLumps;
    private final java.util.List<ItemStack> enderLumps;
    private final Map<Integer, ItemStack> refinedGold = new LinkedHashMap<>();
    private final Map<String, ItemStack> armor = new LinkedHashMap<>();
    private final Map<MetalResource, ItemStack> dusts = new EnumMap<>(MetalResource.class);
    private final Map<MetalResource, ItemStack> ingots = new EnumMap<>(MetalResource.class);

    public SlimeworksItems(JavaPlugin plugin) {
        this(plugin, plugin.getConfig().getBoolean("villagers-rune.enabled", false));
    }

    /** Explicit startup admission; native tests can build a detached opt-in catalog. */
    public SlimeworksItems(JavaPlugin plugin, boolean villagersRuneEnabled) {
        this.stormStaffEnabled = plugin.getConfig().getBoolean("storm-staff.enabled", false);
        this.anvilTalismansEnabled = plugin.getConfig().getBoolean("anvil-talismans.enabled", false);
        this.magicianWiseTalismansEnabled = plugin.getConfig().getBoolean("magician-wise-talismans.enabled", false);
        this.minerTalismansEnabled = plugin.getConfig().getBoolean("miner-talismans.enabled", false);
        this.remainingTalismansEnabled = minerTalismansEnabled && magicianWiseTalismansEnabled &&
                plugin.getConfig().getBoolean("remaining-talismans.enabled", false);
        this.goldPanKey = new NamespacedKey(plugin, "gold_pan");
        this.siftedOreKey = new NamespacedKey(plugin, "sifted_ore");
        this.outputChestKey = new NamespacedKey(plugin, "output_chest");
        this.schemaVersionKey = new NamespacedKey(plugin, "item_schema_version");
        this.grandmasWalkingStick = createTemplate(Material.STICK, new NamespacedKey(plugin, "grandmas_walking_stick"));
        this.grandpasWalkingStick = createTemplate(Material.STICK, new NamespacedKey(plugin, "grandpas_walking_stick"));
        // Vanilla enchantment powers normal combat; no custom damage listener.
        grandmasWalkingStick.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.KNOCKBACK, 2);
        grandpasWalkingStick.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.KNOCKBACK, 5);
        this.bladeOfVampires = createTemplate(Material.GOLDEN_SWORD, new NamespacedKey(plugin,"blade_of_vampires"));
        bladeOfVampires.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.FIRE_ASPECT,2);
        bladeOfVampires.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.SHARPNESS,2);
        bladeOfVampires.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.UNBREAKING,4);
        // Native mining and damage: no custom block listener or extra drops.
        cobaltPickaxe = createTemplate(Material.IRON_PICKAXE,new NamespacedKey(plugin,"cobalt_pickaxe"));
        cobaltPickaxe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.EFFICIENCY,6);
        cobaltPickaxe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.UNBREAKING,10);
        this.goldPan = createTemplate(Material.BOWL, goldPanKey);
        this.netherGoldPan = createTemplate(Material.BOWL, new NamespacedKey(plugin, "nether_gold_pan"));
        this.siftedOre = createTemplate(Material.GUNPOWDER, siftedOreKey);
        this.outputChest = createTemplate(Material.CHEST, outputChestKey);
        this.salt = createTemplate(Material.SUGAR, new NamespacedKey(plugin, "salt"));
        this.solder = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "solder_ingot"));
        this.bronze = createTemplate(Material.BRICK, new NamespacedKey(plugin, "bronze_ingot"));
        this.brass = createTemplate(Material.GOLD_INGOT, new NamespacedKey(plugin, "brass_ingot"));
        this.duralumin = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "duralumin_ingot"));
        this.billon = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "billon_ingot"));
        this.aluminumBrass = createTemplate(Material.GOLD_INGOT, new NamespacedKey(plugin, "aluminum_brass_ingot"));
        this.aluminumBronze = createTemplate(Material.GOLD_INGOT, new NamespacedKey(plugin, "aluminum_bronze_ingot"));
        this.corinthianBronze = createTemplate(Material.GOLD_INGOT, new NamespacedKey(plugin, "corinthian_bronze_ingot"));
        this.carbon = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "carbon"));
        this.compressedCarbon = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "compressed_carbon"));
        this.steel = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "steel_ingot"));
        this.damascusSteel = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "damascus_steel_ingot"));
        this.steelPlate = createTemplate(Material.PAPER, new NamespacedKey(plugin, "steel_plate"));
        this.carbonChunk = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "carbon_chunk"));
        this.syntheticDiamond = createTemplate(Material.DIAMOND, new NamespacedKey(plugin, "synthetic_diamond"));
        this.rawCarbonado = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "raw_carbonado"));
        this.carbonado = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "carbonado"));
        this.hardenedMetal = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "hardened_metal_ingot"));
        this.reinforcedAlloy = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "reinforced_alloy_ingot"));
        this.reinforcedPlate = createTemplate(Material.PAPER, new NamespacedKey(plugin, "reinforced_plate"));
        this.crushedOre = createTemplate(Material.GUNPOWDER, new NamespacedKey(plugin, "crushed_ore"));
        this.pulverizedOre = createTemplate(Material.GUNPOWDER, new NamespacedKey(plugin, "pulverized_ore"));
        this.pureOreCluster = createTemplate(Material.GUNPOWDER, new NamespacedKey(plugin, "pure_ore_cluster"));
        this.tinyUranium = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "tiny_uranium"));
        this.sulfate = createTemplate(Material.GLOWSTONE_DUST, new NamespacedKey(plugin, "sulfate"));
        this.stoneChunk = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "stone_chunk"));
        this.wheatFlour = createTemplate(Material.SUGAR, new NamespacedKey(plugin, "wheat_flour"));
        this.silicon = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "silicon"));
        this.ferrosilicon = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "ferrosilicon"));
        this.nickel = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "nickel_ingot"));
        this.cobalt = createTemplate(Material.IRON_INGOT, new NamespacedKey(plugin, "cobalt_ingot"));
        this.gildedIron = createTemplate(Material.GOLD_INGOT, new NamespacedKey(plugin, "gilded_iron"));
        this.redstoneAlloy = createTemplate(Material.BRICK, new NamespacedKey(plugin, "redstone_alloy"));
        this.syntheticSapphire = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "synthetic_sapphire"));
        this.syntheticEmerald = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "synthetic_emerald"));
        this.basicCircuitBoard = createTemplate(Material.ACTIVATOR_RAIL, new NamespacedKey(plugin, "basic_circuit_board"));
        this.advancedCircuitBoard = createTemplate(Material.POWERED_RAIL, new NamespacedKey(plugin, "advanced_circuit_board"));
        this.magnet = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "magnet"));
        this.powerCrystal = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "power_crystal"));
        this.photovoltaicCell = createTemplate(Material.DAYLIGHT_DETECTOR, new NamespacedKey(plugin, "solar_panel"));
        this.battery = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "battery"));
        this.copperWire = createTemplate(Material.STRING, new NamespacedKey(plugin, "copper_wire"));
        this.electromagnet = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "electro_magnet"));
        this.electricMotor = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "electric_motor"));
        this.heatingCoil = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "heating_coil"));
        this.coolingUnit = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "cooling_unit"));
        this.energyRegulator = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "energy_regulator"));
        this.energyConnector = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "energy_connector"));
        this.smallCapacitor = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "small_capacitor"));
        this.mediumCapacitor = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "medium_capacitor"));
        this.bigCapacitor = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "big_capacitor"));
        this.largeCapacitor = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "large_capacitor"));
        this.carbonadoEdgedCapacitor = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "carbonado_edged_capacitor"));
        this.energizedCapacitor = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "energized_capacitor"));
        this.chain = createTemplate(Material.STRING, new NamespacedKey(plugin, "chain"));
        this.magicalBookCover = createTemplate(Material.PAPER, new NamespacedKey(plugin, "magical_book_cover"));
        this.commonTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "common_talisman"));
        this.angelTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "angel_talisman"));
        this.enderAngelTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "ender_angel_talisman"));
        this.fireTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "fire_talisman"));
        this.enderFireTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "ender_fire_talisman"));
        this.waterTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "water_talisman"));
        this.enderWaterTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "ender_water_talisman"));
        this.lavaTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "lava_talisman"));
        this.enderLavaTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "ender_lava_talisman"));
        this.warriorTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "warrior_talisman"));
        this.enderWarriorTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "ender_warrior_talisman"));
        this.knightTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "knight_talisman"));
        this.enderKnightTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "ender_knight_talisman"));
        this.travellerTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "traveller_talisman"));
        this.enderTravellerTalisman = createTemplate(Material.EMERALD, new NamespacedKey(plugin, "ender_traveller_talisman"));
        this.necroticSkull = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "necrotic_skull"));
        this.flaskOfKnowledge = createTemplate(Material.GLASS_BOTTLE, new NamespacedKey(plugin, "flask_of_knowledge"));
        // The owner pack maps the empty flask but has no filled-flask definition.
        // Preserve a separate authoritative native ID while explicitly using the
        // existing vanilla experience bottle model rather than a missing asset.
        this.filledFlask = createTemplate(Material.EXPERIENCE_BOTTLE, new NamespacedKey(plugin, "filled_flask_of_knowledge"));
        this.filledFlask.setData(DataComponentTypes.ITEM_MODEL, Key.key("minecraft:experience_bottle"));
        this.magicalGlass = createTemplate(Material.GLASS_PANE, new NamespacedKey(plugin, "magical_glass"));
        this.ancientPedestal = createTemplate(Material.DISPENSER, new NamespacedKey(plugin, "ancient_pedestal"));
        this.ancientAltar = createTemplate(Material.ENCHANTING_TABLE, new NamespacedKey(plugin, "ancient_altar"));
        this.blankRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "blank_rune"));
        this.airRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_air"));
        this.earthRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_earth"));
        this.fireRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_fire"));
        this.waterRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_water"));
        this.enderRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_ender"));
        this.lightningRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_lightning"));
        this.rainbowRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_rainbow"));
        for (RainbowFamily family : RainbowFamily.values())
            rainbowBlocks.put(family, createTemplate(family.base(), family.key()));
        this.essenceOfAfterlife = createTemplate(Material.GUNPOWDER, new NamespacedKey(plugin, "essence_of_afterlife"));
        this.soulboundRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_soulbound"));
        this.enchantmentRune = createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_enchantment"));
        this.syntheticShulkerShell = createTemplate(Material.SHULKER_SHELL, new NamespacedKey(plugin, "synthetic_shulker_shell"));
        this.enderBackpack = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "ender_backpack"));
        this.elementalStaff = createTemplate(Material.STICK, new NamespacedKey(plugin, "staff_elemental"));
        this.waterStaff = createTemplate(Material.STICK, new NamespacedKey(plugin, "staff_elemental_water"));
        this.lavaCrystal = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "lava_crystal"));
        this.strangeNetherGoo = createTemplate(Material.PURPLE_DYE, new NamespacedKey(plugin, "strange_nether_goo"));
        this.villagersRune = villagersRuneEnabled
                ? createTemplate(Material.FIREWORK_STAR, new NamespacedKey(plugin, "ancient_rune_villagers")) : null;
        this.fireStaff = createTemplate(Material.STICK, new NamespacedKey(plugin, "staff_elemental_fire"));
        // The documented staff exceeds vanilla enchanting-table limits.
        // Native combat handles Fire Aspect; never synthesize damage or ignition.
        this.fireStaff.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.FIRE_ASPECT, 5);
        this.windStaff = createTemplate(Material.STICK, new NamespacedKey(plugin, "staff_elemental_wind"));
        this.windStaff.setData(DataComponentTypes.USE_COOLDOWN,
                io.papermc.paper.datacomponent.item.UseCooldown.useCooldown(0.5f)
                        .cooldownGroup(WindStaffListener.COOLDOWN_GROUP).build());
        this.portableCrafter = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "portable_crafter"));
        this.cloth = createTemplate(Material.PAPER, new NamespacedKey(plugin, "cloth"));
        this.reinforcedCloth = createTemplate(Material.PAPER, new NamespacedKey(plugin, "reinforced_cloth"));
        this.ductTape = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "duct_tape"));
        this.rag = createTemplate(Material.PAPER, new NamespacedKey(plugin, "rag"));
        this.bandage = createTemplate(Material.PAPER, new NamespacedKey(plugin, "bandage"));
        this.splint = createTemplate(Material.STICK, new NamespacedKey(plugin, "splint"));
        this.tinCan = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "can"));
        this.heavyCream = createTemplate(Material.SNOWBALL, new NamespacedKey(plugin, "heavy_cream"));
        this.cheese = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "cheese"));
        this.butter = createTemplate(Material.PLAYER_HEAD, new NamespacedKey(plugin, "butter"));
        this.vitamins = createTemplate(Material.NETHER_WART, new NamespacedKey(plugin, "vitamins"));
        this.medicine = createTemplate(Material.POTION, new NamespacedKey(plugin, "medicine"));
        this.magicSugar = createTemplate(Material.SUGAR, new NamespacedKey(plugin, "magic_sugar"));
        this.christmasCookie = createTemplate(Material.COOKIE, new NamespacedKey(plugin, "christmas_cookie"));
        this.kelpCookie = createTemplate(Material.COOKIE, new NamespacedKey(plugin, "kelp_cookie"));
        this.fortuneCookie = createTemplate(Material.COOKIE, new NamespacedKey(plugin, "fortune_cookie"));
        this.dietCookie = createTemplate(Material.COOKIE, new NamespacedKey(plugin, "diet_cookie"));
        var cookie = ItemStack.of(Material.COOKIE);
        var cookieFood = java.util.Objects.requireNonNull(cookie.getData(DataComponentTypes.FOOD));
        var cookieConsume = java.util.Objects.requireNonNull(cookie.getData(DataComponentTypes.CONSUMABLE));
        // Utility food: native completion owns the item debit and levitation.
        dietCookie.setData(DataComponentTypes.FOOD, cookieFood.toBuilder().canAlwaysEat(true).build());
        dietCookie.setData(DataComponentTypes.CONSUMABLE, cookieConsume.toBuilder()
                .effects(java.util.List.of(
                        io.papermc.paper.datacomponent.item.consumable.ConsumeEffect.applyStatusEffects(
                                java.util.List.of(new org.bukkit.potion.PotionEffect(
                                        org.bukkit.potion.PotionEffectType.LEVITATION, 60, 0)), 1.0f)))
                .build());
        this.monsterJerky = createTemplate(Material.ROTTEN_FLESH, new NamespacedKey(plugin, "monster_jerky"));
        var flesh = ItemStack.of(Material.ROTTEN_FLESH);
        var fleshFood = java.util.Objects.requireNonNull(flesh.getData(DataComponentTypes.FOOD));
        var fleshConsume = java.util.Objects.requireNonNull(flesh.getData(DataComponentTypes.CONSUMABLE));
        monsterJerky.setData(DataComponentTypes.FOOD, fleshFood.toBuilder().canAlwaysEat(true).build());
        // Replace rather than append vanilla rotten flesh's chance of Hunger.
        // Minecraft performs the debit and both effects on completed consumption.
        var hunger = io.papermc.paper.registry.set.RegistrySet.keySet(
                io.papermc.paper.registry.RegistryKey.MOB_EFFECT,
                io.papermc.paper.registry.RegistryKey.MOB_EFFECT.typedKey("minecraft:hunger"));
        monsterJerky.setData(DataComponentTypes.CONSUMABLE, fleshConsume.toBuilder()
                .effects(java.util.List.of(
                        io.papermc.paper.datacomponent.item.consumable.ConsumeEffect.removeEffects(hunger),
                        io.papermc.paper.datacomponent.item.consumable.ConsumeEffect.applyStatusEffects(
                                java.util.List.of(new org.bukkit.potion.PotionEffect(
                                        org.bukkit.potion.PotionEffectType.SATURATION, 5, 0)), 1.0f)))
                .build());
        for (var kind : JerkyRecipes.Kind.values()) {
            ItemStack food = createTemplate(kind.carrier(), new NamespacedKey(plugin, kind.id()));
            var vanilla = java.util.Objects.requireNonNull(ItemStack.of(kind.carrier()).getData(DataComponentTypes.FOOD));
            // Native eating handles item debit and caps saturation at hunger.
            // Allow topping up saturation at full hunger; no extra XP or effects.
            food.setData(DataComponentTypes.FOOD,
                    io.papermc.paper.datacomponent.item.FoodProperties.food()
                            .nutrition(vanilla.nutrition()).saturation(20.0f).canAlwaysEat(true).build());
            jerky.put(kind, food);
        }
        var potionDrink = java.util.Objects.requireNonNull(ItemStack.of(Material.POTION)
                .getData(DataComponentTypes.CONSUMABLE));
        for (JuiceRecipes recipe : JuiceRecipes.values()) {
            ItemStack drink = createTemplate(Material.POTION, recipe.key());
            // Explicit empty potion contents prevent inheriting any base potion.
            drink.setData(DataComponentTypes.POTION_CONTENTS,
                    io.papermc.paper.datacomponent.item.PotionContents.potionContents().build());
            drink.setData(DataComponentTypes.USE_REMAINDER,
                    io.papermc.paper.datacomponent.item.UseRemainder.useRemainder(ItemStack.of(Material.GLASS_BOTTLE)));
            if (recipe.golden()) {
                drink.setData(DataComponentTypes.CONSUMABLE, potionDrink.toBuilder()
                        .effects(java.util.List.of(
                                io.papermc.paper.datacomponent.item.consumable.ConsumeEffect.applyStatusEffects(
                                        java.util.List.of(new org.bukkit.potion.PotionEffect(
                                                org.bukkit.potion.PotionEffectType.ABSORPTION, 400, 0)), 1.0f)))
                        .build());
            } else {
                drink.setData(DataComponentTypes.CONSUMABLE, potionDrink.toBuilder().effects(java.util.List.of()).build());
                drink.setData(DataComponentTypes.FOOD,
                        io.papermc.paper.datacomponent.item.FoodProperties.food()
                                .nutrition(6).saturation(3.6f).canAlwaysEat(false).build());
            }
            juices.put(recipe, drink);
        }
        this.infernalBonemeal = createTemplate(Material.BONE_MEAL, new NamespacedKey(plugin, "infernal_bonemeal"));
        this.elytraScale = createTemplate(Material.FEATHER, new NamespacedKey(plugin, "elytra_scale"));
        this.elytra = createTemplate(Material.ELYTRA, new NamespacedKey(plugin, "elytra"));
        this.infusedElytra = createTemplate(Material.ELYTRA, new NamespacedKey(plugin, "infused_elytra"));
        this.infusedElytra.editMeta(meta -> meta.addEnchant(org.bukkit.enchantments.Enchantment.MENDING, 1, false));
        // Retain all native Elytra equipment behavior; replace only the wearable asset.
        var nativeEquipment = java.util.Objects.requireNonNull(
                this.infusedElytra.getData(DataComponentTypes.EQUIPPABLE), "Missing Elytra EQUIPPABLE");
        this.infusedElytra.setData(DataComponentTypes.EQUIPPABLE,
                nativeEquipment.toBuilder().assetId(Key.key("slimeworks:infused_elytra")).build());
        this.soulboundElytra = createTemplate(Material.ELYTRA, new NamespacedKey(plugin, "soulbound_elytra"));
        this.soulboundElytra.editMeta(meta -> meta.addEnchant(org.bukkit.enchantments.Enchantment.MENDING, 1, false));
        this.soulboundElytra.setData(DataComponentTypes.EQUIPPABLE,
                nativeEquipment.toBuilder().assetId(Key.key("slimeworks:soulbound_elytra")).build());
        // This exact native template must receive its marker before
        // Rebar registration. Runtime Rune use and death retention still
        // require a registered canonical schema; never bypass that gate.
        if (!AdvancedRuneListener.seedCraftedSoulboundElytra(this.soulboundElytra))
            throw new IllegalStateException("Cannot seed crafted Soulbound Elytra");
        // Native Core equipment templates must receive their existing
        // Soulbound marker before Rebar registration; never use this path on
        // runtime player stacks.
        for (var kind : SoulboundEquipmentRecipes.Kind.values()) {
            ItemStack template = createTemplate(kind.carrier(), new NamespacedKey(plugin, kind.id()));
            if (!AdvancedRuneListener.seedCraftedSoulboundEquipment(template, kind))
                throw new IllegalStateException("Cannot seed crafted Soulbound gear: " + kind.id());
            soulboundGear.put(kind, template);
        }
        // Modern native item components own consumption and the potion effect.
        // There is no custom inventory debit or scheduled speed refresh.
        this.magicSugar.setData(DataComponentTypes.FOOD,
                io.papermc.paper.datacomponent.item.FoodProperties.food()
                        .nutrition(0).saturation(0).canAlwaysEat(true).build());
        this.magicSugar.setData(DataComponentTypes.CONSUMABLE,
                io.papermc.paper.datacomponent.item.Consumable.consumable()
                        .consumeSeconds(1.6f)
                        .animation(io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation.EAT)
                        .addEffect(io.papermc.paper.datacomponent.item.consumable.ConsumeEffect.applyStatusEffects(
                                java.util.List.of(new org.bukkit.potion.PotionEffect(
                                        org.bukkit.potion.PotionEffectType.SPEED, 600, 4)), 1.0f))
                        .build());
        for (ArmorForgeRecipes.Family family : ArmorForgeRecipes.Family.values()) {
            for (ArmorForgeRecipes.Piece piece : ArmorForgeRecipes.Piece.values()) {
                String id = family.itemId(piece);
                ItemStack template = createTemplate(family.material(piece), new NamespacedKey(plugin, id));
                family.applyEnchantments(template);
                armor.put(id, template);
            }
        }
        this.magicLumps = java.util.List.of(
                createTemplate(Material.GOLD_NUGGET, new NamespacedKey(plugin, "magic_lump_1")),
                createTemplate(Material.GOLD_NUGGET, new NamespacedKey(plugin, "magic_lump_2")),
                createTemplate(Material.GOLD_NUGGET, new NamespacedKey(plugin, "magic_lump_3")));
        this.enderLumps = java.util.List.of(
                createTemplate(Material.GOLD_NUGGET, new NamespacedKey(plugin, "ender_lump_1")),
                createTemplate(Material.GOLD_NUGGET, new NamespacedKey(plugin, "ender_lump_2")),
                createTemplate(Material.GOLD_NUGGET, new NamespacedKey(plugin, "ender_lump_3")));
        for (int carat = 6; carat <= 24; carat += 2) {
            refinedGold.put(carat, createTemplate(Material.GOLD_INGOT, new NamespacedKey(plugin, "gold_" + carat + "k")));
        }
        for (MetalResource metal : MetalResource.values()) {
            dusts.put(metal, createTemplate(
                    Material.valueOf(metal.dustBase()),
                    new NamespacedKey(plugin, metal.dustId())));
            ingots.put(metal, metal.usesNativeIngot()
                    ? createTemplate(Material.valueOf(metal.ingotBase()),
                        new NamespacedKey(plugin, metal.ingotId()))
                    : ItemStack.of(Material.IRON_INGOT));
        }
    }

    private ItemStack createTemplate(Material base, NamespacedKey id) {
        // PDC-based Rebar identity is authoritative; ITEM_MODEL is only visual.
        return ItemStackBuilder.rebar(base, id)
                .set(DataComponentTypes.ITEM_MODEL, Key.key(id.toString()))
                .editPdc(pdc -> pdc.set(schemaVersionKey, PersistentDataType.INTEGER, 1))
                .build();
    }

    void registerCoexistence() {
        RebarItem.register(RebarItem.class, goldPan);
        RebarItem.register(RebarItem.class, carbon);
        RebarItem.register(RebarItem.class, compressedCarbon);
        RebarItem.register(RebarItem.class, carbonChunk);
    }

    public void register() {
        RebarItem.register(RebarItem.class, grandmasWalkingStick);
        RebarItem.register(RebarItem.class, grandpasWalkingStick);
        RebarItem.register(RebarItem.class, bladeOfVampires);
        RebarItem.register(RebarItem.class, cobaltPickaxe);
        RebarItem.register(RebarItem.class, goldPan);
        RebarItem.register(RebarItem.class, netherGoldPan);
        RebarItem.register(RebarItem.class, siftedOre);
        RebarItem.register(RebarItem.class, salt);
        RebarItem.register(RebarItem.class, solder);
        RebarItem.register(RebarItem.class, bronze);
        RebarItem.register(RebarItem.class, brass);
        RebarItem.register(RebarItem.class, duralumin);
        RebarItem.register(RebarItem.class, billon);
        RebarItem.register(RebarItem.class, aluminumBrass);
        RebarItem.register(RebarItem.class, aluminumBronze);
        RebarItem.register(RebarItem.class, corinthianBronze);
        RebarItem.register(RebarItem.class, carbon);
        RebarItem.register(RebarItem.class, compressedCarbon);
        RebarItem.register(RebarItem.class, steel);
        RebarItem.register(RebarItem.class, damascusSteel);
        RebarItem.register(RebarItem.class, steelPlate);
        RebarItem.register(RebarItem.class, carbonChunk);
        RebarItem.register(RebarItem.class, syntheticDiamond);
        RebarItem.register(RebarItem.class, rawCarbonado);
        RebarItem.register(RebarItem.class, carbonado);
        RebarItem.register(RebarItem.class, hardenedMetal);
        RebarItem.register(RebarItem.class, reinforcedAlloy);
        RebarItem.register(RebarItem.class, reinforcedPlate);
        RebarItem.register(RebarItem.class, crushedOre);
        RebarItem.register(RebarItem.class, pulverizedOre);
        RebarItem.register(RebarItem.class, pureOreCluster);
        RebarItem.register(RebarItem.class, tinyUranium);
        RebarItem.register(RebarItem.class, sulfate);
        RebarItem.register(RebarItem.class, stoneChunk);
        RebarItem.register(RebarItem.class, wheatFlour);
        RebarItem.register(RebarItem.class, silicon);
        RebarItem.register(RebarItem.class, ferrosilicon);
        RebarItem.register(RebarItem.class, nickel);
        RebarItem.register(RebarItem.class, cobalt);
        RebarItem.register(RebarItem.class, gildedIron);
        RebarItem.register(RebarItem.class, redstoneAlloy);
        RebarItem.register(RebarItem.class, syntheticSapphire);
        RebarItem.register(RebarItem.class, syntheticEmerald);
        RebarItem.register(RebarItem.class, basicCircuitBoard);
        RebarItem.register(RebarItem.class, advancedCircuitBoard);
        RebarItem.register(RebarItem.class, magnet);
        RebarItem.register(RebarItem.class, powerCrystal);
        // Crafting component, not a placeable daylight detector or generator.
        RebarItem.register(RebarItem.class, photovoltaicCell);
        RebarItem.register(RebarItem.class, battery);
        RebarItem.register(RebarItem.class, copperWire);
        RebarItem.register(RebarItem.class, electromagnet);
        RebarItem.register(RebarItem.class, electricMotor);
        RebarItem.register(RebarItem.class, heatingCoil);
        RebarItem.register(RebarItem.class, coolingUnit);
        // Craftable mapped native items, not registered electricity nodes.
        RebarItem.register(RebarItem.class, energyRegulator);
        RebarItem.register(RebarItem.class, energyConnector);
        RebarItem.register(RebarItem.class, smallCapacitor);
        RebarItem.register(RebarItem.class, mediumCapacitor);
        RebarItem.register(RebarItem.class, bigCapacitor);
        RebarItem.register(RebarItem.class, largeCapacitor);
        RebarItem.register(RebarItem.class, carbonadoEdgedCapacitor);
        RebarItem.register(RebarItem.class, energizedCapacitor);
        RebarItem.register(RebarItem.class, chain);
        RebarItem.register(RebarItem.class, magicalBookCover);
        RebarItem.register(RebarItem.class, commonTalisman);
        RebarItem.register(RebarItem.class, angelTalisman);
        RebarItem.register(RebarItem.class, enderAngelTalisman);
        RebarItem.register(RebarItem.class, fireTalisman);
        RebarItem.register(RebarItem.class, enderFireTalisman);
        RebarItem.register(RebarItem.class, waterTalisman);
        RebarItem.register(RebarItem.class, enderWaterTalisman);
        RebarItem.register(RebarItem.class, lavaTalisman);
        RebarItem.register(RebarItem.class, enderLavaTalisman);
        RebarItem.register(RebarItem.class, warriorTalisman);
        RebarItem.register(RebarItem.class, enderWarriorTalisman);
        RebarItem.register(RebarItem.class, knightTalisman);
        RebarItem.register(RebarItem.class, enderKnightTalisman);
        RebarItem.register(RebarItem.class, travellerTalisman);
        RebarItem.register(RebarItem.class, enderTravellerTalisman);
        if (anvilTalismansEnabled()) {
            RebarItem.register(RebarItem.class, anvilTalismanTemplate());
            RebarItem.register(RebarItem.class, enderAnvilTalismanTemplate());
        }
        if (magicianWiseTalismansEnabled()) {
            RebarItem.register(RebarItem.class, magicianTalismanTemplate());
            RebarItem.register(RebarItem.class, enderMagicianTalismanTemplate());
            RebarItem.register(RebarItem.class, wiseTalismanTemplate());
            RebarItem.register(RebarItem.class, enderWiseTalismanTemplate());
        }
        if (minerTalismansEnabled()) {
            RebarItem.register(RebarItem.class, minerTalismanTemplate());
            RebarItem.register(RebarItem.class, enderMinerTalismanTemplate());
        }
        if (remainingTalismansEnabled()) {
            RebarItem.register(RebarItem.class, magicEyeTemplate());
            for (var family:RemainingTalismans.Family.values()) {
                RebarItem.register(RebarItem.class, remainingTalismanTemplate(family,false));
                RebarItem.register(RebarItem.class, remainingTalismanTemplate(family,true));
            }
        }
        RebarItem.register(RebarItem.class, necroticSkull);
        RebarItem.register(RebarItem.class, flaskOfKnowledge);
        RebarItem.register(RebarItem.class, filledFlask);
        RebarItem.register(RebarItem.class, magicalGlass);
        RebarItem.register(RitualBlockItem.class, ancientPedestal);
        RebarItem.register(RitualBlockItem.class, ancientAltar);
        RebarItem.register(RebarItem.class, blankRune);
        RebarItem.register(RebarItem.class, airRune);
        RebarItem.register(RebarItem.class, earthRune);
        RebarItem.register(RebarItem.class, fireRune);
        RebarItem.register(RebarItem.class, waterRune);
        RebarItem.register(RebarItem.class, enderRune);
        RebarItem.register(RebarItem.class, lightningRune);
        RebarItem.register(RebarItem.class, rainbowRune);
        for (RainbowFamily family : RainbowFamily.values()) {
            // Rebar 0.47 replaces the removed three-argument registration
            // overload with an explicit item-to-block schema association.
            RebarItem.register(RainbowBlockItem.class, rainbowBlocks.get(family)).withBlock(family.key());
            io.github.pylonmc.rebar.block.RebarBlock.register(RainbowBlock.class, family.base(), family.key());
        }
        RebarItem.register(RebarItem.class, essenceOfAfterlife);
        RebarItem.register(RebarItem.class, soulboundRune);
        RebarItem.register(RebarItem.class, enchantmentRune);
        RebarItem.register(SyntheticShulkerShellItem.class, syntheticShulkerShell);
        RebarItem.register(RebarItem.class, enderBackpack);
        RebarItem.register(RebarItem.class, elementalStaff);
        RebarItem.register(RebarItem.class, waterStaff);
        RebarItem.register(RebarItem.class, lavaCrystal);
        RebarItem.register(RebarItem.class, strangeNetherGoo);
        if (villagersRuneEnabled()) registerVillagersRune();
        RebarItem.register(RebarItem.class, fireStaff);
        RebarItem.register(RebarItem.class, windStaff);
        if (stormStaffEnabled()) RebarItem.register(RebarItem.class, stormStaffTemplate());
        RebarItem.register(RebarItem.class, portableCrafter);
        RebarItem.register(RebarItem.class, cloth);
        RebarItem.register(RebarItem.class, reinforcedCloth);
        RebarItem.register(RebarItem.class, ductTape);
        RebarItem.register(RebarItem.class, rag);
        RebarItem.register(RebarItem.class, bandage);
        RebarItem.register(RebarItem.class, splint);
        RebarItem.register(RebarItem.class, tinCan);
        RebarItem.register(RebarItem.class, heavyCream);
        RebarItem.register(RebarItem.class, cheese);
        RebarItem.register(RebarItem.class, butter);
        RebarItem.register(RebarItem.class, vitamins);
        RebarItem.register(RebarItem.class, medicine);
        RebarItem.register(RebarItem.class, magicSugar);
        RebarItem.register(RebarItem.class, christmasCookie);
        RebarItem.register(RebarItem.class, kelpCookie);
        RebarItem.register(RebarItem.class, fortuneCookie);
        RebarItem.register(RebarItem.class, dietCookie);
        RebarItem.register(RebarItem.class, monsterJerky);
        jerky.values().forEach(item -> RebarItem.register(RebarItem.class, item));
        juices.values().forEach(item -> RebarItem.register(RebarItem.class, item));
        RebarItem.register(RebarItem.class, infernalBonemeal);
        RebarItem.register(RebarItem.class, elytraScale);
        RebarItem.register(RebarItem.class, elytra);
        RebarItem.register(RebarItem.class, infusedElytra);
        RebarItem.register(RebarItem.class, soulboundElytra);
        soulboundGear.values().forEach(item -> RebarItem.register(RebarItem.class, item));
        armor.values().forEach(item -> RebarItem.register(RebarItem.class, item));
        magicLumps.forEach(item -> RebarItem.register(RebarItem.class, item));
        enderLumps.forEach(item -> RebarItem.register(RebarItem.class, item));
        refinedGold.values().forEach(item -> RebarItem.register(RebarItem.class, item));
        // Native CHEST must remain placeable in Rebar. Plain RebarItem is
        // rejected by RebarItemSchema.prePlace for vanilla block placement.
        RebarItem.register(OutputChestItem.class, outputChest);
        for (MetalResource metal : MetalResource.values()) {
            RebarItem.register(RebarItem.class, dusts.get(metal));
            if (metal.usesNativeIngot()) {
                RebarItem.register(RebarItem.class, ingots.get(metal));
            }
        }
    }

    public NamespacedKey goldPanKey() {
        return goldPanKey;
    }

    public ItemStack grandmasWalkingStick() {return grandmasWalkingStick.clone();}
    public ItemStack grandpasWalkingStick() {return grandpasWalkingStick.clone();}
    public ItemStack bladeOfVampires() {return bladeOfVampires.clone();}
    public ItemStack cobaltPickaxe() {return cobaltPickaxe.clone();}
    public ItemStack goldPan() {
        return goldPan.clone();
    }

    public ItemStack netherGoldPan() { return netherGoldPan.clone(); }

    public ItemStack siftedOre() {
        return siftedOre.clone();
    }

    public NamespacedKey outputChestKey() {
        return outputChestKey;
    }

    public ItemStack outputChest() {
        return outputChest.clone();
    }

    public ItemStack salt() {
        return salt.clone();
    }

    public ItemStack solder() {
        return solder.clone();
    }

    public ItemStack bronze() {
        return bronze.clone();
    }

    public ItemStack brass() {
        return brass.clone();
    }

    public ItemStack duralumin() {
        return duralumin.clone();
    }

    public ItemStack billon() {
        return billon.clone();
    }

    public ItemStack aluminumBrass() {
        return aluminumBrass.clone();
    }

    public ItemStack aluminumBronze() {
        return aluminumBronze.clone();
    }

    public ItemStack corinthianBronze() {
        return corinthianBronze.clone();
    }

    public ItemStack carbon() { return carbon.clone(); }

    public ItemStack compressedCarbon() { return compressedCarbon.clone(); }

    public ItemStack steel() { return steel.clone(); }

    public ItemStack damascusSteel() { return damascusSteel.clone(); }

    public ItemStack steelPlate() { return steelPlate.clone(); }

    public ItemStack carbonChunk() { return carbonChunk.clone(); }

    public ItemStack syntheticDiamond() { return syntheticDiamond.clone(); }

    public ItemStack rawCarbonado() { return rawCarbonado.clone(); }

    public ItemStack carbonado() { return carbonado.clone(); }

    public ItemStack hardenedMetal() { return hardenedMetal.clone(); }

    public ItemStack reinforcedAlloy() { return reinforcedAlloy.clone(); }

    public ItemStack reinforcedPlate() { return reinforcedPlate.clone(); }

    public ItemStack crushedOre() { return crushedOre.clone(); }

    public ItemStack pulverizedOre() { return pulverizedOre.clone(); }

    public ItemStack pureOreCluster() { return pureOreCluster.clone(); }

    public ItemStack tinyUranium() { return tinyUranium.clone(); }

    public ItemStack sulfate() { return sulfate.clone(); }

    public ItemStack stoneChunk() { return stoneChunk.clone(); }

    public ItemStack wheatFlour() { return wheatFlour.clone(); }

    public ItemStack silicon() { return silicon.clone(); }

    public ItemStack ferrosilicon() { return ferrosilicon.clone(); }

    public ItemStack nickel() { return nickel.clone(); }

    public ItemStack cobalt() { return cobalt.clone(); }

    public ItemStack gildedIron() { return gildedIron.clone(); }

    public ItemStack redstoneAlloy() { return redstoneAlloy.clone(); }

    public ItemStack syntheticSapphire() { return syntheticSapphire.clone(); }

    public ItemStack syntheticEmerald() { return syntheticEmerald.clone(); }

    public ItemStack basicCircuitBoard() { return basicCircuitBoard.clone(); }

    public ItemStack advancedCircuitBoard() { return advancedCircuitBoard.clone(); }

    public ItemStack magnet() { return magnet.clone(); }

    public ItemStack powerCrystal() { return powerCrystal.clone(); }

    public ItemStack photovoltaicCell() { return photovoltaicCell.clone(); }

    public ItemStack battery() { return battery.clone(); }

    public ItemStack copperWire() { return copperWire.clone(); }

    public ItemStack electromagnet() { return electromagnet.clone(); }

    public ItemStack electricMotor() { return electricMotor.clone(); }

    public ItemStack heatingCoil() { return heatingCoil.clone(); }

    public ItemStack coolingUnit() { return coolingUnit.clone(); }
    public ItemStack energyRegulator() { return energyRegulator.clone(); }
    public ItemStack energyConnector() { return energyConnector.clone(); }
    public ItemStack smallCapacitor() { return smallCapacitor.clone(); }
    public ItemStack mediumCapacitor() { return mediumCapacitor.clone(); }
    public ItemStack bigCapacitor() { return bigCapacitor.clone(); }
    public ItemStack largeCapacitor() { return largeCapacitor.clone(); }
    public ItemStack carbonadoEdgedCapacitor() { return carbonadoEdgedCapacitor.clone(); }
    public ItemStack energizedCapacitor() { return energizedCapacitor.clone(); }

    public ItemStack chain() { return chain.clone(); }

    public ItemStack magicalBookCover() { return magicalBookCover.clone(); }

    public ItemStack commonTalisman() { return commonTalisman.clone(); }
    public ItemStack angelTalisman() { return angelTalisman.clone(); }
    public ItemStack enderAngelTalisman() { return enderAngelTalisman.clone(); }
    public ItemStack fireTalisman() { return fireTalisman.clone(); }
    public ItemStack enderFireTalisman() { return enderFireTalisman.clone(); }
    public ItemStack waterTalisman() { return waterTalisman.clone(); }
    public ItemStack enderWaterTalisman() { return enderWaterTalisman.clone(); }
    public ItemStack lavaTalisman() { return lavaTalisman.clone(); }
    public ItemStack enderLavaTalisman() { return enderLavaTalisman.clone(); }
    public ItemStack warriorTalisman() { return warriorTalisman.clone(); }
    public ItemStack enderWarriorTalisman() { return enderWarriorTalisman.clone(); }
    public ItemStack knightTalisman() { return knightTalisman.clone(); }
    public ItemStack enderKnightTalisman() { return enderKnightTalisman.clone(); }
    public ItemStack travellerTalisman() { return travellerTalisman.clone(); }
    public ItemStack enderTravellerTalisman() { return enderTravellerTalisman.clone(); }

    public boolean magicianWiseTalismansEnabled() { return magicianWiseTalismansEnabled; }
    // Canonical mapped templates. Both families share a startup gate.
    public ItemStack wiseTalismanTemplate() {
        return createTemplate(Material.EMERALD, WiseTalismanListener.ORDINARY);
    }
    public ItemStack enderWiseTalismanTemplate() {
        return createTemplate(Material.EMERALD, WiseTalismanListener.ENDER);
    }
    public ItemStack magicianTalismanTemplate() {
        return createTemplate(Material.EMERALD, MagicianTalismanListener.ORDINARY);
    }
    public ItemStack enderMagicianTalismanTemplate() {
        return createTemplate(Material.EMERALD, MagicianTalismanListener.ENDER);
    }

    public boolean minerTalismansEnabled() { return minerTalismansEnabled; }
    public boolean remainingTalismansEnabled() { return remainingTalismansEnabled; }
    public ItemStack remainingTalismanTemplate(RemainingTalismans.Family family,boolean ender) {
        return createTemplate(Material.EMERALD, family.spec().id(ender));
    }
    public ItemStack magicEyeTemplate() {
        return createTemplate(Material.ENDER_EYE, MagicEyeGuard.ID);
    }
    // Canonical Miner templates; registry exposure is startup-gated.
    public ItemStack minerTalismanTemplate() {
        return createTemplate(Material.EMERALD, MinerTalismanListener.ORDINARY);
    }
    public ItemStack enderMinerTalismanTemplate() {
        return createTemplate(Material.EMERALD, MinerTalismanListener.ENDER);
    }

    public boolean anvilTalismansEnabled() { return anvilTalismansEnabled; }
    // Fresh canonical owner-pack templates; registry exposure is startup-gated.
    public ItemStack anvilTalismanTemplate() {
        return createTemplate(Material.EMERALD, AnvilTalismanRepair.ORDINARY);
    }
    public ItemStack enderAnvilTalismanTemplate() {
        return createTemplate(Material.EMERALD, AnvilTalismanRepair.ENDER);
    }

    public ItemStack necroticSkull() { return necroticSkull.clone(); }

    public ItemStack flaskOfKnowledge() { return flaskOfKnowledge.clone(); }

    public ItemStack filledFlask() { return filledFlask.clone(); }

    public ItemStack magicalGlass() { return magicalGlass.clone(); }

    public ItemStack ancientPedestal() { return ancientPedestal.clone(); }

    public ItemStack ancientAltar() { return ancientAltar.clone(); }

    public ItemStack blankRune() { return blankRune.clone(); }

    public ItemStack airRune() { return airRune.clone(); }

    public ItemStack earthRune() { return earthRune.clone(); }

    public ItemStack fireRune() { return fireRune.clone(); }

    public ItemStack waterRune() { return waterRune.clone(); }

    public ItemStack enderRune() { return enderRune.clone(); }

    public ItemStack lightningRune() { return lightningRune.clone(); }

    public ItemStack rainbowRune() { return rainbowRune.clone(); }
    public ItemStack rainbowBlock(RainbowFamily family) { return rainbowBlocks.get(family).clone(); }
    /** Called only after the preview startup gate verifies the paired pack. */
    void registerRainbowPreview() {
        for (var family : RainbowShapeFamily.values()) {
            if (io.github.pylonmc.rebar.registry.RebarRegistry.ITEMS.get(family.key()) != null ||
                    io.github.pylonmc.rebar.registry.RebarRegistry.BLOCKS.get(family.key()) != null)
                throw new IllegalStateException("Conflicting rainbow preview identity: " + family.key());
        }
        for (var family : RainbowShapeFamily.values()) {
            RebarItem.register(RainbowShapeItem.class, rainbowShape(family)).withBlock(family.key());
            io.github.pylonmc.rebar.block.RebarBlock.register(RainbowShapeBlock.class, family.carrier(), family.key());
        }
        RainbowShapeRecipes.catalog(this);
    }

    /** Candidate template only. Ordinary production registration remains gated. */
    public ItemStack rainbowShape(RainbowShapeFamily family) {
        return createTemplate(family.carrier(), family.key());
    }

    public ItemStack essenceOfAfterlife() { return essenceOfAfterlife.clone(); }
    public ItemStack soulboundRune() { return soulboundRune.clone(); }
    public ItemStack enchantmentRune() { return enchantmentRune.clone(); }
    public ItemStack syntheticShulkerShell() { return syntheticShulkerShell.clone(); }
    public ItemStack enderBackpack() { return enderBackpack.clone(); }
    public ItemStack elementalStaff() { return elementalStaff.clone(); }
    public ItemStack waterStaff() { return waterStaff.clone(); }
    public ItemStack lavaCrystal() { return lavaCrystal.clone(); }
    public ItemStack strangeNetherGoo() { return strangeNetherGoo.clone(); }
    public boolean villagersRuneEnabled() { return villagersRune != null; }
    public ItemStack villagersRune() {
        if (!villagersRuneEnabled()) throw new IllegalStateException("Villagers Rune is disabled");
        return villagersRune.clone();
    }
    /** Register the opted-in Rune before building its recipe/guide or listener. */
    public void registerVillagersRune() {
        RebarItem.register(RebarItem.class, villagersRune());
    }
    public ItemStack fireStaff() { return fireStaff.clone(); }
    public ItemStack windStaff() { return windStaff.clone(); }
    public boolean stormStaffEnabled() { return stormStaffEnabled; }
    /** Fresh canonical template; registration is gated separately at startup. */
    public ItemStack stormStaffTemplate() {
        return StormStaffCharge.fresh(createTemplate(Material.STICK, StormStaffCharge.ID));
    }
    public ItemStack portableCrafter() { return portableCrafter.clone(); }
    public ItemStack cloth() { return cloth.clone(); }
    public ItemStack reinforcedCloth() { return reinforcedCloth.clone(); }
    public ItemStack ductTape() { return ductTape.clone(); }
    public ItemStack rag() { return rag.clone(); }
    public ItemStack bandage() { return bandage.clone(); }
    public ItemStack splint() { return splint.clone(); }
    public ItemStack tinCan() { return tinCan.clone(); }
    public ItemStack heavyCream() { return heavyCream.clone(); }
    public ItemStack cheese() { return cheese.clone(); }
    public ItemStack butter() { return butter.clone(); }
    public ItemStack vitamins() { return vitamins.clone(); }
    public ItemStack medicine() { return medicine.clone(); }
    public ItemStack magicSugar() { return magicSugar.clone(); }
    public ItemStack christmasCookie() { return christmasCookie.clone(); }
    public ItemStack kelpCookie() { return kelpCookie.clone(); }
    public ItemStack fortuneCookie() { return fortuneCookie.clone(); }
    public ItemStack dietCookie() { return dietCookie.clone(); }
    public ItemStack monsterJerky() { return monsterJerky.clone(); }
    public ItemStack jerky(JerkyRecipes.Kind kind) { return jerky.get(kind).clone(); }
    public ItemStack juice(JuiceRecipes recipe) { return juices.get(recipe).clone(); }
    public ItemStack infernalBonemeal() { return infernalBonemeal.clone(); }
    public ItemStack elytraScale() { return elytraScale.clone(); }
    public ItemStack elytra() { return elytra.clone(); }
    public ItemStack infusedElytra() { return infusedElytra.clone(); }
    public ItemStack soulboundElytra() { return soulboundElytra.clone(); }
    public ItemStack soulbound(SoulboundEquipmentRecipes.Kind kind) {
        return java.util.Objects.requireNonNull(soulboundGear.get(kind), "Unknown Soulbound family").clone();
    }

    public ItemStack armor(ArmorForgeRecipes.Family family, ArmorForgeRecipes.Piece piece) {
        return armor.get(family.itemId(piece)).clone();
    }

    public ItemStack lump(boolean ender, int tier) {
        if (tier < 1 || tier > 3) throw new IllegalArgumentException("Lump tier must be 1..3");
        return (ender ? enderLumps : magicLumps).get(tier - 1).clone();
    }

    /** Keep the existing 4-carat gold registration and identity. */
    public ItemStack gold(int carat) {
        if (carat == 4) return ingot(MetalResource.GOLD);
        ItemStack template = refinedGold.get(carat);
        if (template == null) throw new IllegalArgumentException("Gold carat must be even and in 4..24");
        return template.clone();
    }

    public ItemStack dust(MetalResource type) {
        return dusts.get(type).clone();
    }

    public ItemStack ingot(MetalResource type) {
        return ingots.get(type).clone();
    }

    public NamespacedKey dustKey(MetalResource type) {
        return new NamespacedKey("slimeworks", type.dustId());
    }

    public NamespacedKey ingotKey(MetalResource type) {
        if (!type.usesNativeIngot()) return Material.IRON_INGOT.getKey();
        return new NamespacedKey("slimeworks", type.ingotId());
    }
}
