package com.wickidcow.slimeworks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import com.wickidcow.slimeworks.CoexistenceGrid.Part;
import com.wickidcow.slimeworks.SingleInputMachine.Status;

/** The only writable storage is the source dispenser, including its removable capacitor. */
final class GridWorkshop {
    private static final NamespacedKey CHARGE = new NamespacedKey("slimeworks", "grid_charge_v1");
    static boolean carriesCharge(ItemStack item) {
        // Even an unreadable marker needs review. Only the workshop may remove it on discharge.
        return item != null && item.getType() == Material.PLAYER_HEAD && item.getPersistentDataContainer().has(CHARGE);
    }

    private record Recipe(Material first, List<SingleInputMachine.Requirement> ingredients,
                          List<ItemStack> outputs, java.util.function.IntSupplier select) {}
    private final EnumMap<Part, List<Recipe>> recipes = new EnumMap<>(Part.class);
    private final ItemStack coal = ItemStack.of(Material.COAL);
    private final List<ItemStack> tiers;
    private final Logger logger;

    GridWorkshop(SlimeworksItems i, SmelteryListener smeltery, Logger logger) {
        this.logger = logger;
        tiers = List.of(i.smallCapacitor(), i.mediumCapacitor(), i.bigCapacitor(), i.largeCapacitor(),
                i.carbonadoEdgedCapacitor(), i.energizedCapacitor());
        add(Part.LOAD, ItemStack.of(Material.SAND, 2), ItemStack.of(Material.GLASS, 2));
        add(Part.LOAD, ItemStack.of(Material.COBBLESTONE, 2), ItemStack.of(Material.STONE, 2));
        OreCrusherRecipes.catalog(i).forEach(r -> add(Part.CRUSHER, r.input(), r.output()));
        GrindStoneRecipes.catalog(i).forEach(r -> add(Part.GRINDER, r.input(), r.output()));
        TableSawRecipes.catalog().forEach(r -> add(Part.SAW, r.input(), r.output()));
        for (var alloy : smeltery.alloys())
            register(Part.SMELTERY, new Recipe(alloy.firstMaterial(), alloy.ingredients(), List.of(alloy.output()), () -> 0));
        for (var input : List.of(Material.GRAVEL, Material.SOUL_SAND)) {
            var weighted = PanningRecipes.outcomes(i, input);
            register(Part.PANNING, new Recipe(input, requirements(ItemStack.of(input)),
                    weighted.stream().map(PanningRecipes.Outcome::item).toList(), () -> PanningRecipes.indexForRoll(
                    weighted, java.util.concurrent.ThreadLocalRandom.current().nextInt(100))));
        }
        var dusts = MetalResource.all().stream().map(i::dust).toList();
        register(Part.WASHER, new Recipe(i.siftedOre().getType(), requirements(i.siftedOre()), dusts,
                () -> java.util.concurrent.ThreadLocalRandom.current().nextInt(dusts.size())));
        for (var metal : MetalResource.all()) add(Part.SMELTERY, i.dust(metal), i.ingot(metal));
        for (var juice : JuiceRecipes.values()) add(Part.JUICER, juice.ingredient(), i.juice(juice));
        add(Part.PRESS, i.carbonChunk(), i.syntheticDiamond());
        add(Part.PRESS, i.rawCarbonado(), i.carbonado());
        add(Part.WASHER, ItemStack.of(Material.SAND, 2), i.salt());
        add(Part.WASHER, i.pulverizedOre(), i.pureOreCluster());
        add(Part.COMPRESSOR, ItemStack.of(Material.COAL_BLOCK, 8), i.carbon().asQuantity(9));
        add(Part.COMPRESSOR, ItemStack.of(Material.CHARCOAL, 4), coal);
        add(Part.COMPRESSOR, ItemStack.of(Material.COAL, 8), i.carbon());
        add(Part.COMPRESSOR, i.carbon().asQuantity(4), i.compressedCarbon());
        add(Part.COMPRESSOR, i.steel().asQuantity(8), i.steelPlate());
        add(Part.COMPRESSOR, i.reinforcedAlloy().asQuantity(8), i.reinforcedPlate());
        add(Part.COMPRESSOR, i.stoneChunk().asQuantity(4), ItemStack.of(Material.COBBLESTONE));
        add(Part.COMPRESSOR, ItemStack.of(Material.FLINT, 8), ItemStack.of(Material.COBBLESTONE));
    }

    private void add(Part part, ItemStack input, ItemStack output) {
        register(part, new Recipe(input.getType(), requirements(input), List.of(output), () -> 0));
    }

    private static List<SingleInputMachine.Requirement> requirements(ItemStack input) {
        return List.of(new SingleInputMachine.Requirement(input::isSimilar, input.getAmount()));
    }

    private void register(Part part, Recipe recipe) {
        recipes.computeIfAbsent(part, k -> new ArrayList<>()).add(recipe);
    }

    private static boolean take(ItemStack[] slots, ItemStack sample, int count) {
        for (int n = 0; n < slots.length && count > 0; n++) {
            ItemStack s = slots[n];
            if (s == null || s.getType() != sample.getType() || !s.isSimilar(sample)) continue;
            int used = Math.min(count, s.getAmount());
            count -= used;
            if (used == s.getAmount()) slots[n] = null;
            else s.setAmount(s.getAmount() - used);
        }
        return count == 0;
    }

    private ItemStack charged(int tier, int units) {
        ItemStack result = tiers.get(tier).clone();
        if (units > 0) {
            result.editPersistentDataContainer(p -> p.set(CHARGE, PersistentDataType.INTEGER, units));
            result.lore(List.of(net.kyori.adventure.text.Component.text(units + " / " + (40 << tier) + " SW-EU")));
        }
        return result;
    }

    Status run(Block bottom, CoexistenceGrid grid, boolean capacitors) {
        var inventory = ((Dispenser) bottom.getState()).getInventory();
        int limit = inventory.getMaxStackSize();
        var before = SingleInputMachine.copy(inventory.getContents());
        if (before.length != 9 || limit < 1 || !SingleInputMachine.valid(before, limit)
                || WorldItems.blocked(bottom.getWorld(), before)) return Status.INVALID_INVENTORY;
        int tier = -1, stored = 0;
        var cap = before[8];
        if (EnergyHardwarePlacementGuard.isDormantHardware(cap)) {
            if (!capacitors || cap.getAmount() != 1) return Status.INVALID_INVENTORY;
            var data = cap.getPersistentDataContainer();
            if (data.has(CHARGE) && !data.has(CHARGE, PersistentDataType.INTEGER)) return Status.INVALID_INVENTORY;
            stored = data.getOrDefault(CHARGE, PersistentDataType.INTEGER, 0);
            for (int n = 0; n < tiers.size(); n++) {
                if (stored >= 0 && stored <= (40 << n) && stored % GridCharge.UNIT == 0
                        && charged(n, stored).isSimilar(cap)) { tier = n; break; }
            }
            if (tier < 0) return Status.INVALID_INVENTORY;
        }
        var energy = new GridCharge(stored, tier < 0 ? 0 : 40 << tier);
        var payment = energy.plan(grid.loads());
        for (var recipe : recipes.get(grid.machine())) {
            if (!containsType(before, recipe.first)) continue;
            var remaining = SingleInputMachine.reserve(before, recipe.ingredients);
            if (remaining == null) continue;
            // Once one complete recipe matches, never fall back to a cheaper recipe on a partial batch.
            var after = SingleInputMachine.copy(before);
            for (int load = 0; load < grid.loads(); load++) {
                if (load > 0) remaining = SingleInputMachine.reserve(after, recipe.ingredients);
                if (remaining == null) return Status.INPUT_MISSING;
                for (int n = 0; n < after.length; n++) {
                    if (remaining[n] == 0) after[n] = null;
                    else after[n].setAmount(remaining[n]);
                }
            }
            if (!take(after, coal, payment.coal())) return Status.INPUT_MISSING;
            if (tier >= 0) after[8] = charged(tier, payment.remaining());
            // One roll per batch. Check every possible outcome before rolling to prevent selective retries.
            for (var output : recipe.outputs) {
                if (WorldItems.blocked(bottom.getWorld(), output)) return Status.OUTPUT_BLOCKED;
                if (recipe.outputs.size() > 1 && !insert(SingleInputMachine.copy(after), output, limit, grid.loads()))
                    return Status.OUTPUT_BLOCKED;
            }
            if (!insert(after, recipe.outputs.get(recipe.select.getAsInt()), limit, grid.loads()))
                return Status.OUTPUT_BLOCKED;
            return commit(bottom, inventory, before, after);
        }
        // A dedicated charging cycle requires only fuel and the single capacitor.
        var fill = energy.plan(0);
        if (fill == null) return Status.INPUT_MISSING;
        for (int n = 0; n < 8; n++)
            if (before[n] != null && !before[n].isSimilar(coal)) return Status.INPUT_MISSING;
        var after = SingleInputMachine.copy(before);
        if (!take(after, coal, 1)) return Status.INPUT_MISSING;
        after[8] = charged(tier, fill.remaining());
        return commit(bottom, inventory, before, after);
    }

    private static boolean insert(ItemStack[] slots, ItemStack output, int limit, int loads) {
        for (int n = 0; n < loads; n++)
            if (!OutputChestSupport.insertResult(slots, output, limit, true)) return false;
        return true;
    }

    private static boolean containsType(ItemStack[] slots, Material type) {
        for (var slot : slots) if (slot != null && slot.getType() == type) return true;
        return false;
    }

    private Status commit(Block block, org.bukkit.inventory.Inventory inventory, ItemStack[] before, ItemStack[] after) {
        if (!CoexistenceMachines.usable(block) || !Arrays.equals(before, inventory.getContents())) return Status.CHANGED;
        return ExternalInventoryCommit.commitLocal(inventory, before, after, logger, "Network at " + block.getLocation(),
                () -> CoexistenceMachines.usable(block) && block.getState() instanceof Dispenser d
                        && inventory.equals(d.getInventory())) ? Status.CRAFTED : Status.COMMIT_FAILED;
    }
}
