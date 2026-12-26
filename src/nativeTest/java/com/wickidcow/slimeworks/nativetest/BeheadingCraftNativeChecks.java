package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.BeheadingCraftingRecipe;
import com.wickidcow.slimeworks.BeheadingWeaponSnapshot;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.logging.Logger;

/**
 * Disposable actual-dispenser test of an UNREGISTERED production recipe.
 * Requires BeheadingWeaponNativeChecks to late-register the test-only sword.
 * No player/loot listener or survival recipe is installed by this fixture.
 */
final class BeheadingCraftNativeChecks {
    private BeheadingCraftNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var id = BeheadingWeaponSnapshot.ID;
        var schema = RebarRegistry.ITEMS.get(id);
        require(schema != null, "Test-only Beheading item must be registered before craft fixture");
        var sword = schema.createNewItemStack();
        require(sword.getType() == Material.IRON_SWORD && sword.getAmount() == 1 &&
                RebarItem.isRebarItem(sword, id) &&
                Key.key(id.toString()).equals(sword.getData(DataComponentTypes.ITEM_MODEL)) &&
                Integer.valueOf(1).equals(sword.getPersistentDataContainer().get(
                        new org.bukkit.NamespacedKey("slimeworks", "item_schema_version"),
                        PersistentDataType.INTEGER)), "Wrong native test-only Beheading output");

        var fake = ItemStack.of(Material.IRON_SWORD);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key(id.toString()));
        boolean refused = false;
        try {BeheadingCraftingRecipe.candidate(items, fake);}
        catch (IllegalArgumentException expected) {refused = true;}
        require(refused, "Model-only iron sword was accepted as an authentic output");
        var future = sword.clone();
        future.editMeta(meta -> meta.getPersistentDataContainer().set(
                new org.bukkit.NamespacedKey("slimeworks","item_schema_version"),
                PersistentDataType.INTEGER, 2));
        refused = false;
        try {BeheadingCraftingRecipe.candidate(items, future);}
        catch (IllegalArgumentException expected) {refused = true;}
        require(refused, "Future-schema Beheading output was accepted");

        var recipe = BeheadingCraftingRecipe.candidate(items, sword);
        var emerald = ItemStack.of(Material.EMERALD);
        var lump = items.lump(false, 2);
        var blaze = ItemStack.of(Material.BLAZE_ROD);
        require(recipe.id().equals("craft_sword_of_beheading") &&
                Arrays.equals(recipe.inputs(), new ItemStack[]{
                        emerald, null, emerald,
                        lump, null, lump,
                        null, blaze, null
                }), "Wrong independent provisional Sword recipe");

        Block table = world.getBlockAt(104, world.getMinHeight()+90, 104);
        Block dispenser = table.getRelative(BlockFace.DOWN);
        Block chestBlock = dispenser.getRelative(BlockFace.NORTH);
        require(table.getType().isAir() && dispenser.getType().isAir() &&
                chestBlock.getType().isAir(), "Test fixture must not replace occupied world blocks");
        table.setType(Material.CRAFTING_TABLE, false);
        dispenser.setType(Material.DISPENSER, false);
        Inventory input = ((Dispenser)dispenser.getState()).getInventory();
        var ordinary = new EnhancedCraftingListener(items, logger);
        var candidate = EnhancedCraftingListener.forBeheadingCraftValidation(items, logger, null, sword);
        try {
            input.setContents(recipe.inputs());
            var unchanged = snapshot(input);
            require(ordinary.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(unchanged, snapshot(input)),
                    "Normal production listener secretly exposed unfinished Beheading");
            require(candidate.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                    sword.equals(input.getItem(0)) && count(input, sword)==1 &&
                    usedSlots(input)==1,
                    "Test-only first craft failed exact item/ingredient conservation");
            unchanged = snapshot(input);
            require(candidate.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(unchanged,snapshot(input)), "Exhausted sword grid duplicated output");

            input.setContents(recipe.inputs());
            input.setItem(0, ItemStack.of(Material.DIAMOND));
            refuse(candidate, table, input, "Wrong Emerald");
            input.setContents(recipe.inputs());
            var named = emerald.clone();
            named.editMeta(meta -> meta.displayName(
                    net.kyori.adventure.text.Component.text("Custom Emerald")));
            input.setItem(2, named);
            refuse(candidate, table, input, "Renamed Emerald");
            input.setContents(recipe.inputs());
            input.setItem(3, ItemStack.of(Material.GOLD_NUGGET));
            refuse(candidate, table, input, "Vanilla Nugget instead of native Lump II");
            input.setContents(recipe.inputs());
            var lookalike = ItemStack.of(lump.getType());
            lookalike.setData(DataComponentTypes.ITEM_MODEL,
                    Key.key("slimeworks:magic_lump_2"));
            input.setItem(5, lookalike);
            refuse(candidate, table, input, "Model-only Lump II");
            input.setContents(recipe.inputs());
            var unknownLump = lump.clone();
            unknownLump.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new org.bukkit.NamespacedKey("slimeworks","item_schema_version"),
                    PersistentDataType.INTEGER, 2));
            input.setItem(3, unknownLump);
            refuse(candidate, table, input, "Future-schema Lump II");
            input.setContents(recipe.inputs());
            input.setItem(7, ItemStack.of(Material.BLAZE_POWDER));
            refuse(candidate, table, input, "Wrong Blaze Rod");
            input.setContents(recipe.inputs());
            input.setItem(1, ItemStack.of(Material.STONE));
            refuse(candidate, table, input, "Occupied required-empty slot");

            chestBlock.setType(Material.CHEST, false);
            Inventory output = ((Chest)chestBlock.getState()).getInventory();
            try {
                var chests = new OutputChestSupport(addon, items);
                require(chests.markPlacedBlock(chestBlock, items.outputChest()),
                        "Native Output Chest test marker failed");
                var routed = EnhancedCraftingListener.forBeheadingCraftValidation(
                        items, logger, chests, sword);
                input.setContents(doubled(recipe.inputs()));
                for (int slot=0; slot<output.getSize(); slot++)
                    output.setItem(slot, ItemStack.of(Material.DIRT, 64));
                unchanged = snapshot(input);
                var outputBefore = snapshot(output);
                require(routed.craft(table)==EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                        Arrays.equals(unchanged,snapshot(input)) &&
                        Arrays.equals(outputBefore,snapshot(output)),
                        "Blocked output illegally debited Beheading materials");
                output.clear();
                require(routed.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        Arrays.equals(recipe.inputs(),snapshot(input)) &&
                        count(output,sword)==1, "First routed Beheading craft lost inputs/output");
                require(routed.craft(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        input.isEmpty() && count(output,sword)==2,
                        "Second routed Beheading craft failed conservation");
                require(routed.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                        count(output,sword)==2, "Exhausted routed Beheading recipe replayed");
            } finally {
                output.clear();
                chestBlock.setType(Material.AIR,false);
            }
        } finally {
            input.clear();
            dispenser.setType(Material.AIR,false);
            table.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_BEHEADING_CRAFT_PREFLIGHT_PASS "
                + "(disposable native identity, provisional grid, strict Lump II, "
                + "real dispenser, normal-listener absence, routed backpressure and replay)");
    }

    private static void refuse(EnhancedCraftingListener station, Block table,
                               Inventory input, String why) {
        var before = snapshot(input);
        require(station.craft(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                Arrays.equals(before, snapshot(input)), why + " was accepted or mutated input");
    }

    private static long usedSlots(Inventory inv) {
        return Arrays.stream(inv.getContents()).filter(s -> s!=null && !s.getType().isAir()).count();
    }

    private static int count(Inventory inv, ItemStack stack) {
        return Arrays.stream(inv.getContents()).filter(s -> s != null && s.isSimilar(stack))
                .mapToInt(ItemStack::getAmount).sum();
    }

    private static ItemStack[] doubled(ItemStack[] in) {
        return Arrays.stream(in).map(s -> s==null ? null : s.asQuantity(2)).toArray(ItemStack[]::new);
    }

    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(s -> s==null ? null : s.clone())
                .toArray(ItemStack[]::new);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
