package com.wickidcow.slimeworks.nativetest;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Villager;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/** CI-only preflight: no production activation, POI edits or trader manipulation. */
final class VillagerResetNativeProbe {
    private VillagerResetNativeProbe() {}

    static void run(World world, Logger logger) {
        check(world.isChunkLoaded(0, 0), "Expected existing loaded test chunk");
        var name = Component.text("Slimeworks disposable reset probe");
        var marker = new NamespacedKey("slimeworks", "native_test_villager_reset");
        var villager = world.spawn(new Location(world, 0.5, world.getMinHeight() + 20, 0.5),
                Villager.class, entity -> {
                    entity.setAI(false);
                    entity.setAdult();
                    entity.customName(name);
                });
        try {
            check(villager.isValid() && !villager.isTrading() && villager.getTrader() == null &&
                    villager.getMemory(MemoryKey.JOB_SITE) == null &&
                    villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE) == null,
                    "Probe must begin without a live trading session or POI");
            var uuid = villager.getUniqueId();
            var type = villager.getVillagerType();
            villager.getPersistentDataContainer().set(marker, PersistentDataType.INTEGER, 1);
            villager.getInventory().setItem(0, ItemStack.of(Material.BREAD, 3));
            var inventory = Arrays.stream(villager.getInventory().getContents())
                    .map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
            villager.setProfession(Villager.Profession.LIBRARIAN);
            villager.setVillagerLevel(3);
            villager.setVillagerExperience(85);
            villager.setRestocksToday(2);
            var used = new MerchantRecipe(ItemStack.of(Material.DIAMOND_BLOCK), 12);
            used.addIngredient(ItemStack.of(Material.EMERALD, 4));
            used.setUses(5);
            villager.setRecipes(List.of(used));
            check(villager.getProfession() == Villager.Profession.LIBRARIAN &&
                    villager.getVillagerLevel() == 3 && villager.getVillagerExperience() == 85 &&
                    villager.getRestocksToday() == 2 && villager.getRecipeCount() == 1 &&
                    villager.getRecipe(0).getUses() == 5 &&
                    villager.getRecipe(0).getResult().equals(ItemStack.of(Material.DIAMOND_BLOCK)),
                    "Failed to stage actual experienced villager and used offer");

            // API-only experiment. Never clear a JOB_SITE memory to pretend
            // that the associated POI reservation was released.
            villager.setVillagerExperience(0);
            villager.setVillagerLevel(1);
            villager.setRestocksToday(0);
            villager.setProfession(Villager.Profession.NONE);
            villager.setRecipes(List.of());
            check(villager.getProfession() == Villager.Profession.NONE &&
                    villager.getVillagerLevel() == 1 && villager.getVillagerExperience() == 0 &&
                    villager.getRestocksToday() == 0 && villager.getRecipeCount() == 0 &&
                    villager.getRecipes().isEmpty(), "Native API did not clear career and offers");
            check(villager.getUniqueId().equals(uuid) && villager.getVillagerType() == type &&
                    name.equals(villager.customName()) &&
                    Arrays.equals(inventory, villager.getInventory().getContents()) &&
                    Integer.valueOf(1).equals(villager.getPersistentDataContainer()
                            .get(marker, PersistentDataType.INTEGER)) &&
                    villager.getMemory(MemoryKey.JOB_SITE) == null &&
                    villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE) == null &&
                    !villager.isTrading() && villager.getTrader() == null,
                    "Reset changed unrelated entity state");

            // Explicit API reassignment, NOT a claim that AI found a job site.
            villager.setProfession(Villager.Profession.FARMER);
            villager.resetOffers();
            check(villager.getProfession() == Villager.Profession.FARMER &&
                    villager.getVillagerLevel() == 1 && villager.getVillagerExperience() == 0 &&
                    villager.getRecipeCount() > 0 &&
                    villager.getRecipes().stream().noneMatch(offer ->
                            offer.getResult().getType() == Material.DIAMOND_BLOCK),
                    "Native offer regeneration failed or retained the old offer");
            logger.info("SLIMEWORKS_NATIVE_VILLAGER_RESET_PROBE_PASS (real villager, API reset and explicit reassignment; AI/POI not tested)");
        } finally {
            villager.remove();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
