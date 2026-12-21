package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Click-driven 3x3 dispenser processing. No tick scans or unsafe async access.
 * A pure planner preflights the complete operation before any inventory writes.
 *
 * Limitation: inventory.setContents is a Bukkit operation, not a durable database
 * transaction. Restart, hopper, plugin claim, and rapid-click integration tests
 * are still required before treating this as production-verified.
 */
public final class EnhancedCraftingListener implements Listener {
    private static final GridPattern GOLD_PAN = CoexistencePolicy.GOLD_PAN;

    private static final String COMPRESSED_CARBON_ID = "slimeworks:compressed_carbon";
    private static final GridPattern CARBON_CHUNK = new GridPattern(
            COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID,
            COMPRESSED_CARBON_ID, "minecraft:flint", COMPRESSED_CARBON_ID,
            COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID);
    private record Recipe(GridPattern pattern, ItemStack output, int bucketReturnMask) {
        Recipe(GridPattern pattern, ItemStack output) {
            this(pattern, output, bucketReturns(pattern));
        }
        private static int bucketReturns(GridPattern pattern) {
            int mask = 0;
            for (int i = 0; i < 9; i++) {
                String id = pattern.at(i);
                if ("minecraft:milk_bucket".equals(id) || "minecraft:water_bucket".equals(id) ||
                        "minecraft:lava_bucket".equals(id)) {
                    if (pattern.requiredAmountAt(i) != 1)
                        throw new IllegalArgumentException("A filled bucket slot must consume exactly one");
                    mask |= 1 << i;
                }
            }
            return mask;
        }
    }
    private final SlimeworksItems items;
    private final ItemStack compressedCarbon;
    private record NativeIngredient(String id, ItemStack template) {}
    private final java.util.Set<String> technicalIngredientIds;
    private final Map<Material, List<NativeIngredient>> nativeIngredients;
    private final List<Recipe> recipes;
    private final List<Recipe> armorRecipes;
    private final List<Recipe> magicRecipes;
    private static final List<BlockFace> HORIZONTAL = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);
    private final Logger logger;
    private final OutputChestSupport outputChests;
    private final List<Recipe> isolatedRecipes;
    // Chat messages are rate-limited; action bars still show every result.
    // This is a main-thread event listener, and entries are capped to avoid growth.
    private final Map<UUID, Long> lastNotice = new HashMap<>();

    /** Tests and installations without the Output Chest milestone use the local dispenser path. */
    public EnhancedCraftingListener(SlimeworksItems items, Logger logger) {
        this(items, logger, null);
    }

    public EnhancedCraftingListener(SlimeworksItems items, Logger logger,
                                    OutputChestSupport outputChests) {
        this(items, logger, outputChests, false);
    }

    /** Explicit gated constructor for the native shape fixture. The ordinary
     * plugin listener never enables this catalog until production approval. */
    public static EnhancedCraftingListener forRainbowShapeValidation(SlimeworksItems items, Logger logger,
                                                                      OutputChestSupport outputChests) {
        return new EnhancedCraftingListener(items, logger, outputChests, true);
    }

    static EnhancedCraftingListener forRainbowShapePreview(SlimeworksItems items, Logger logger,
                                                                   OutputChestSupport outputChests) {
        return new EnhancedCraftingListener(items, logger, outputChests, true);
    }

    /**
     * Disposable native test only. A Beheading recipe is NOT part of the
     * installed guide/registry or the ordinary listener. This constructor
     * exercises the real dispenser transaction while player-provenance
     * verification keeps Beheading unimplemented in production.
     */
    public static EnhancedCraftingListener forBeheadingCraftValidation(
            SlimeworksItems items, Logger logger, OutputChestSupport outputChests,
            ItemStack testOnlyRegisteredSword) {
        return new EnhancedCraftingListener(items, logger, outputChests, false,
                BeheadingCraftingRecipe.candidate(items, testOnlyRegisteredSword));
    }

    private EnhancedCraftingListener(SlimeworksItems items, Logger logger,
                                     OutputChestSupport outputChests, boolean shapeValidation) {
        this(items, logger, outputChests, shapeValidation, null);
    }

    private EnhancedCraftingListener(SlimeworksItems items, Logger logger,
                                     OutputChestSupport outputChests, boolean shapeValidation,
                                     TechnicalCraftingRecipes.Recipe testOnlyBeheading) {
        if (shapeValidation && testOnlyBeheading != null)
            throw new IllegalArgumentException("Unrelated experimental catalogs cannot be combined");
        this.items = Objects.requireNonNull(items);
        this.compressedCarbon = items.compressedCarbon();
        var catalog = new java.util.ArrayList<Recipe>();
        catalog.add(new Recipe(GOLD_PAN, items.goldPan()));
        catalog.add(new Recipe(CARBON_CHUNK, items.carbonChunk()));
        var nativeInputs = new java.util.LinkedHashMap<String, ItemStack>();
        var shaped = new java.util.ArrayList<>(TechnicalCraftingRecipes.catalog(items));
        shaped.addAll(CoreComponentRecipes.electrical(items));
        shaped.addAll(EnergyHardwareRecipes.catalog(items));
        shaped.addAll(CoreComponentRecipes.utility(items));
        shaped.addAll(MagicWorkbenchRecipes.enhanced(items));
        shaped.add(PortableCrafterRecipe.recipe(items));
        shaped.addAll(WalkingStickRecipes.catalog(items));
        shaped.add(CobaltPickaxeRecipe.recipe(items));
        shaped.addAll(TextileRecipes.catalog(items));
        shaped.addAll(MedicalRecipes.catalog(items));
        shaped.addAll(DairyAndCanRecipes.catalog(items));
        shaped.addAll(AdvancedMedicalRecipes.catalog(items));
        shaped.addAll(JerkyRecipes.catalog(items));
        shaped.addAll(SpecialFoodRecipes.catalog(items));
        shaped.add(MagicWorkbenchRecipes.lavaCrystal(items));
        shaped.addAll(LumpRecipes.upgrades(items));
        shaped.add(PanningRecipes.netherUpgrade(items));
        if (shapeValidation) shaped.addAll(RainbowShapeRecipes.catalog(items));
        if (testOnlyBeheading != null) shaped.add(testOnlyBeheading);
        for (var recipe : shaped) {
            catalog.add(new Recipe(recipe.pattern(), recipe.output()));
            for (var ingredient : recipe.grid()) {
                if (ingredient != null && ingredient.id().startsWith("slimeworks:")) {
                    nativeInputs.putIfAbsent(ingredient.id(), ingredient.stack());
                }
            }
        }
        this.technicalIngredientIds = java.util.Set.copyOf(nativeInputs.keySet());
        this.recipes = List.copyOf(catalog);
        var externalChest = items.outputChest();
        isolatedRecipes = recipes.stream().filter(r -> !r.output().isSimilar(externalChest)).toList();
        var armorCatalog = new java.util.ArrayList<Recipe>();
        for (var entry : ArmorForgeRecipes.catalog(items)) {
            var recipe = entry.recipe();
            armorCatalog.add(new Recipe(recipe.pattern(), recipe.output()));
            for (var ingredient : recipe.grid()) {
                if (ingredient != null && ingredient.id().startsWith("slimeworks:")) {
                    nativeInputs.putIfAbsent(ingredient.id(), ingredient.stack());
                }
            }
        }
        this.armorRecipes = List.copyOf(armorCatalog);
        var magicCatalog = new java.util.ArrayList<Recipe>();
        var magicSource = new java.util.ArrayList<>(MagicWorkbenchRecipes.catalog(items));
        // Preserve previous base and optional talisman recipe positions.
        magicSource.add(VampireBladeRecipes.recipe(items));
        magicSource.addAll(SoulboundEquipmentRecipes.catalog(items));
        for (var entry : magicSource) {
            magicCatalog.add(new Recipe(entry.pattern(), entry.output()));
            for (var ingredient : entry.grid()) {
                if (ingredient != null && ingredient.id().startsWith("slimeworks:")) {
                    nativeInputs.putIfAbsent(ingredient.id(), ingredient.stack());
                }
            }
        }
        this.magicRecipes = List.copyOf(magicCatalog);
        var index = new java.util.EnumMap<Material, List<NativeIngredient>>(Material.class);
        nativeInputs.forEach((id, template) ->
                index.computeIfAbsent(template.getType(), ignored -> new java.util.ArrayList<>())
                        .add(new NativeIngredient(id, template)));
        index.replaceAll((material, candidates) -> List.copyOf(candidates));
        this.nativeIngredients = Map.copyOf(index);
        this.logger = logger;
        this.outputChests = outputChests;
    }

    @EventHandler(ignoreCancelled = false, priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getHand() != EquipmentSlot.HAND ||
                event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Block top = event.getClickedBlock();
        if (!available(top)) return;
        if (top.getType() == Material.ANVIL) {
            onArmorForge(event, top);
            return;
        }
        if (top.getType() != Material.CRAFTING_TABLE) return;
        Block bottom = top.getRelative(BlockFace.DOWN);
        if (bottom.getType() != Material.DISPENSER) {
            Block magicInput = findMagicDispenser(top);
            if (magicInput != null) {
                onMagicWorkbench(event, top);
                return;
            }
            // An upside-down structure looks similar but cannot craft.
            // Explain the mistake rather than silently opening a crafting GUI.
            if (top.getRelative(BlockFace.UP).getType() == Material.DISPENSER) {
                notice(event.getPlayer(),
                        "Station upside down: Crafting Table goes ABOVE the Dispenser.",
                        NamedTextColor.YELLOW);
            }
            return;
        }

        Player player = event.getPlayer();
        // Paper exposes separate block and held-item cancellation results.
        // Listening even when the event is cancelled lets us explain denial
        // without ever overriding another plugin's protection decision.
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) {
            notice(player, "Crafting blocked by an interaction rule or protection plugin.", NamedTextColor.RED);
            return;
        }

        event.setCancelled(true); // suppress vanilla crafting GUI only for our multiblock
        if (!player.hasPermission("slimeworks.craft.use")) {
            notice(player, "You do not have permission to use Slimeworks crafting.", NamedTextColor.RED);
            return;
        }

        Outcome outcome = craft(top);
        switch (outcome) {
            case CRAFTED -> notice(player, "Slimeworks recipe crafted. Check the Output Chest, if attached, or the Dispenser.", NamedTextColor.GREEN);
            case PATTERN_MISMATCH -> notice(player, recipeMismatch(top), NamedTextColor.YELLOW);
            case OUTPUT_BLOCKED -> notice(player, "Output destination full or unavailable; no ingredients were consumed.", NamedTextColor.RED);
            case INSUFFICIENT_INGREDIENTS -> notice(player, "Not enough ingredients; no items were consumed.", NamedTextColor.GRAY);
            case INVALID_INVENTORY -> notice(player, "Invalid dispenser inventory; no ingredients were consumed.", NamedTextColor.RED);
            case CHANGED -> notice(player, "Inventory changed while crafting; try again.", NamedTextColor.RED);
            case COMMIT_FAILED -> notice(player, "Crafting failed without confirmation; check dispenser contents.", NamedTextColor.RED);
            case INVALID_STRUCTURE -> { /* Structure no longer exists. */ }
        }
    }

    private void onMagicWorkbench(PlayerInteractEvent event, Block top) {
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.hasPermission("slimeworks.magicworkbench.use")) {
            notice(player, "You do not have permission to use the Magic Workbench.", NamedTextColor.RED);
            return;
        }
        Outcome outcome = craftMagic(top);
        String message = switch (outcome) {
            case CRAFTED -> "Magic Workbench: recipe crafted. Check the Output Chest or Dispenser.";
            case PATTERN_MISMATCH -> "Magic Workbench: unrecognized recipe; check the Magical Items guide.";
            case OUTPUT_BLOCKED -> "Magic Workbench: output full; nothing consumed.";
            case INSUFFICIENT_INGREDIENTS -> "Magic Workbench: insufficient ingredients.";
            case INVALID_STRUCTURE -> "Magic Workbench structure changed or is ambiguous.";
            case INVALID_INVENTORY -> "Magic Workbench inventory is invalid.";
            case CHANGED -> "Magic Workbench inventory changed; retry.";
            case COMMIT_FAILED -> "Magic Workbench commit failed; inspect inventory.";
        };
        notice(player, message, outcome == Outcome.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
    }

    /** Bookshelf and dispenser on opposite horizontal sides of one table.
     * A vertical Enhanced Crafting Table keeps priority. More than one valid
     * horizontal orientation is ambiguous and never picks an inventory.
     * Unknown horizontal neighbors make the orientation ambiguous too.
     * Only loaded neighbors are inspected; no chunk tickets or scans. */
    public static Block findMagicDispenser(Block table) {
        if (!available(table) || table.getType() != Material.CRAFTING_TABLE ||
                table.getRelative(BlockFace.DOWN).getType() == Material.DISPENSER) return null;
        Block found = null;
        for (BlockFace direction : HORIZONTAL) {
            Block dispenser = table.getRelative(direction);
            Block shelf = table.getRelative(direction.getOppositeFace());
            if (!loaded(dispenser) || !loaded(shelf)) return null;
            if (dispenser.getType() != Material.DISPENSER || shelf.getType() != Material.BOOKSHELF ||
                    !PoweredMachineLifecycleGuard.permitsManualDispenser(dispenser) ||
                    AncientAltarSupport.isPedestal(dispenser.getState())) continue;
            if (found != null) return null;
            found = dispenser;
        }
        return found;
    }

    /** Paper-only ownership boundary: reject off-thread and unloaded entry
     * points before querying any block state. Folia is not enabled. */
    private static boolean available(Block block) {
        return Bukkit.isPrimaryThread() && block != null && loaded(block);
    }

    private static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    public Outcome craftMagic(Block table) {
        Block dispenser = findMagicDispenser(table);
        return dispenser == null ? Outcome.INVALID_STRUCTURE : craftStation(dispenser, magicRecipes, "Magic Workbench");
    }

    private void onArmorForge(PlayerInteractEvent event, Block top) {
        if (!hasArmorForgeStructure(top)) return;
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.hasPermission("slimeworks.armorforge.use")) {
            notice(player, "You do not have permission to use the Armor Forge.", NamedTextColor.RED);
            return;
        }
        Outcome outcome = forge(top);
        String message = switch (outcome) {
            case CRAFTED -> "Armor Forge: one armor piece crafted. Check the Output Chest or Dispenser.";
            case PATTERN_MISMATCH -> "Armor Forge: unrecognized recipe; check Slimeworks > Armor.";
            case OUTPUT_BLOCKED -> "Armor Forge: output full; collect the finished armor piece first.";
            case INSUFFICIENT_INGREDIENTS -> "Armor Forge: insufficient ingredients.";
            case INVALID_STRUCTURE -> "Armor Forge structure changed.";
            case INVALID_INVENTORY -> "Armor Forge inventory is invalid.";
            case CHANGED -> "Armor Forge inventory changed; retry.";
            case COMMIT_FAILED -> "Armor Forge commit failed; inspect inventory.";
        };
        notice(player, message, outcome == Outcome.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
    }

    public static boolean hasArmorForgeStructure(Block top) {
        if (!available(top) || top.getType() != Material.ANVIL) return false;
        Block bottom = top.getRelative(BlockFace.DOWN);
        return bottom.getType() == Material.DISPENSER &&
                bottom.getBlockData() instanceof Directional facing && facing.getFacing() == BlockFace.UP;
    }

    public Outcome forge(Block top) {
        if (!hasArmorForgeStructure(top)) return Outcome.INVALID_STRUCTURE;
        return craftStation(top.getRelative(BlockFace.DOWN), armorRecipes, "Armor Forge");
    }

    public enum Outcome {
        CRAFTED, INVALID_STRUCTURE, PATTERN_MISMATCH, INSUFFICIENT_INGREDIENTS, OUTPUT_BLOCKED,
        INVALID_INVENTORY, CHANGED, COMMIT_FAILED
    }

    /**
     * Machine operation on the owning server thread. The event entry point is
     * responsible for interaction authorization before invoking this operation.
     * Also exercised directly by the isolated native-server test plugin.
     */
    public Outcome craft(Block top) {
        if (!available(top) || top.getType() != Material.CRAFTING_TABLE) return Outcome.INVALID_STRUCTURE;
        Block bottom = top.getRelative(BlockFace.DOWN);
        return craftStation(bottom, recipes, "Enhanced Crafting Table");
    }

    Outcome craftIsolated(Block top) {
        if (outputChests != null || !available(top) || top.getType() != Material.CRAFTING_TABLE)
            return Outcome.INVALID_STRUCTURE;
        return craftStation(top.getRelative(BlockFace.DOWN),
                isolatedRecipes,
                "Isolated Enhanced Crafting Table");
    }

    /** All three stations use the same transactional planner but disjoint catalogs. */
    private Outcome craftStation(Block bottom, List<Recipe> candidates, String station) {
        if (!available(bottom) || bottom.getType() != Material.DISPENSER ||
                !PoweredMachineLifecycleGuard.permitsManualDispenser(bottom) ||
                !(bottom.getState() instanceof Dispenser dispenser) ||
                AncientAltarSupport.isPedestal(dispenser)) return Outcome.INVALID_STRUCTURE;
        Inventory inventory = dispenser.getInventory();
        // Bukkit implementations may return live stack references: copy before
        // planning so the recheck and rollback use an independent snapshot.
        ItemStack[] before = cloneContents(inventory.getContents());
        if (before.length != 9) {
            return Outcome.INVALID_INVENTORY;
        }

        // Resolve exact identities once. Reject incompatible grid shapes
        // before allocating per-recipe slots or comparing output metadata.
        String[] ids = new String[9];
        for (int i = 0; i < 9; i++) ids[i] = ingredientId(before[i]);
        var route = outputChests == null ? new OutputChestSupport.Route(true, null)
                : outputChests.resolveNearby(bottom);
        if (!route.resolved()) return Outcome.CHANGED;
        org.bukkit.block.Chest external = route.chest();
        CraftingTransaction.Plan plan = null;
        ItemStack result = null;
        int bucketReturnMask = 0;
        // Preserve fail-closed malformed-stack handling even if no shape fits.
        // Cache quantities and effective caps once for this immutable snapshot.
        int inventoryLimit = inventory.getMaxStackSize();
        if (inventoryLimit < 1) return Outcome.INVALID_INVENTORY;
        int[] amounts = new int[9];
        int[] caps = new int[9];
        for (int i = 0; i < 9; i++) {
            if (ids[i] == null) continue;
            amounts[i] = before[i].getAmount();
            caps[i] = Math.min(before[i].getMaxStackSize(), inventoryLimit);
            if (amounts[i] < 1 || caps[i] < 1 || amounts[i] > caps[i])
                return Outcome.INVALID_INVENTORY;
        }
        for (Recipe recipe : candidates) {
            if (!recipe.pattern().mayMatchWithOneExtra(ids)) continue;
            CraftingTransaction.Slot[] slots = new CraftingTransaction.Slot[9];
            for (int i = 0; i < 9; i++) {
                ItemStack current = before[i];
                slots[i] = ids[i] == null
                        ? new CraftingTransaction.Slot(null, 0, 0, false)
                        : new CraftingTransaction.Slot(ids[i], amounts[i], caps[i],
                                current.getType() == recipe.output().getType()
                                        && current.isSimilar(recipe.output()));
            }
            CraftingTransaction.Plan candidate = external == null
                    ? CraftingTransaction.plan(recipe.pattern(), slots,
                            recipe.output().getAmount(), recipe.output().getMaxStackSize(), recipe.bucketReturnMask())
                    : CraftingTransaction.planForExternalOutput(recipe.pattern(), slots);
            if (candidate.status() == CraftingTransaction.Status.PATTERN_MISMATCH) continue;
            if (candidate.status() != CraftingTransaction.Status.READY) {
                return switch (candidate.status()) {
                    case INSUFFICIENT_INPUT -> Outcome.INSUFFICIENT_INGREDIENTS;
                    case OUTPUT_BLOCKED -> Outcome.OUTPUT_BLOCKED;
                    case INVALID_STACK -> Outcome.INVALID_INVENTORY;
                    case READY, PATTERN_MISMATCH -> throw new IllegalStateException("Unexpected plan status");
                };
            }
            // A fresh local output cell is also subject to the inventory cap.
            // The planner's existing-stack merges already respect caps[].
            if (external == null && recipe.output().getAmount() > inventoryLimit)
                return Outcome.OUTPUT_BLOCKED;
            plan = candidate;
            result = recipe.output().clone();
            bucketReturnMask = recipe.bucketReturnMask();
            break;
        }
        if (plan == null) return Outcome.PATTERN_MISMATCH;
        if (WorldItems.blocked(bottom.getWorld(), before) || WorldItems.blocked(bottom.getWorld(), result))
            return Outcome.OUTPUT_BLOCKED;

        ItemStack[] after = cloneContents(before);
        for (int i = 0; i < 9; i++) {
            int remaining = plan.remainingAt(i);
            if ((bucketReturnMask & (1 << i)) != 0) {
                // Only the three explicitly supported plain filled buckets
                // return a container. Preserve it in the exact input cell.
                if (remaining != 0 || before[i] == null || before[i].getAmount() != 1 ||
                        !(before[i].getType() == Material.MILK_BUCKET ||
                          before[i].getType() == Material.WATER_BUCKET ||
                          before[i].getType() == Material.LAVA_BUCKET) ||
                        !before[i].isSimilar(ItemStack.of(before[i].getType())))
                    return Outcome.INVALID_INVENTORY;
                after[i] = ItemStack.of(Material.BUCKET);
            } else if (remaining == 0) {
                after[i] = null;
            } else {
                after[i].setAmount(remaining);
            }
        }
        if (external != null) {
            // Destination must have room before any ingredient is consumed.
            // A full Output Chest blocks the craft instead of falling back to
            // the dispenser, where an extra stack could be created.
            OutputChestSupport.Delivery delivery =
                    OutputChestSupport.previewInsertion(external.getInventory(), result);
            if (delivery == null) return Outcome.OUTPUT_BLOCKED;
            if (!PoweredMachineLifecycleGuard.permitsManualDispenser(bottom) ||
                    !outputChests.routeStillMatches(bottom, route) ||
                    inventory.getMaxStackSize() != inventoryLimit ||
                    !Arrays.equals(before, inventory.getContents()) ||
                    !OutputChestSupport.stillMatches(delivery)) {
                return Outcome.CHANGED;
            }
            return ExternalInventoryCommit.commit(inventory, before, after, delivery,
                    logger, station + " at " + bottom.getLocation(),
                    () -> PoweredMachineLifecycleGuard.permitsManualDispenser(bottom),
                    () -> outputChests.routeStillMatches(bottom, route))
                    ? Outcome.CRAFTED : Outcome.COMMIT_FAILED;
        }

        int outputSlot = plan.outputSlot();
        if (plan.mergeWithExisting()) {
            ItemStack stack = after[outputSlot];
            stack.setAmount(stack.getAmount() + result.getAmount());
        } else {
            after[outputSlot] = result;
        }

        // Recheck the snapshot after planning. This is still the same server
        // thread, but rejects unexpected synchronous inventory changes.
        if (!available(bottom) ||
                !PoweredMachineLifecycleGuard.permitsManualDispenser(bottom) ||
                (outputChests != null && !outputChests.routeStillMatches(bottom, route)) ||
                inventory.getMaxStackSize() != inventoryLimit ||
                !Arrays.equals(before, inventory.getContents())) {
            return Outcome.CHANGED;
        }

        return ExternalInventoryCommit.commitLocal(inventory, before, after, logger,
                station + " at " + bottom.getLocation(),
                () -> PoweredMachineLifecycleGuard.permitsManualDispenser(bottom))
                ? Outcome.CRAFTED : Outcome.COMMIT_FAILED;
    }

    private static ItemStack[] cloneContents(ItemStack[] source) {
        ItemStack[] target = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            target[i] = source[i] == null ? null : source[i].clone();
        }
        return target;
    }

    private String ingredientId(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        if (stack.getType() == compressedCarbon.getType() && stack.isSimilar(compressedCarbon)) {
            return COMPRESSED_CARBON_ID;
        }
        for (NativeIngredient ingredient : nativeIngredients.getOrDefault(stack.getType(), List.of())) {
            if (stack.isSimilar(ingredient.template())) {
                return ingredient.id();
            }
        }
        if (RebarItem.isRebarItem(stack) || stack.hasItemMeta()) {
            return "invalid:custom_ingredient";
        }
        return "minecraft:" + stack.getType().name().toLowerCase(Locale.ROOT);
    }

    /** A bounded diagnostic describing the first mismatch in the dispenser. */
    private String recipeMismatch(Block top) {
        if (!(top.getRelative(BlockFace.DOWN).getState() instanceof Dispenser dispenser)) {
            return "Crafting station changed; a Dispenser must be below the Crafting Table.";
        }
        ItemStack[] inventory = dispenser.getInventory().getContents();
        if (Arrays.stream(inventory).anyMatch(stack -> COMPRESSED_CARBON_ID.equals(ingredientId(stack)))) {
            return "Carbon Chunk needs native Compressed Carbon in all eight outer slots and plain Flint in the center.";
        }
        if (Arrays.stream(inventory).map(this::ingredientId).anyMatch(id ->
                id != null && (id.startsWith("slimeworks:magic_lump_") || id.startsWith("slimeworks:ender_lump_")))) {
            return "Unrecognized Lump recipe. Use four matching native lumps in the upper-left 2x2 square; see Magical Items.";
        }
        if (Arrays.stream(inventory).anyMatch(stack -> stack != null && stack.getType() == Material.NETHER_BRICK)) {
            return "Nether Gold Pan needs five Nether Brick items and one native Gold Pan. Check Slimeworks > Tools.";
        }
        if (Arrays.stream(inventory).map(this::ingredientId).anyMatch("slimeworks:lead_ingot"::equals)) {
            return "Check the Output Chest recipe in Basic Machines, including both empty corner slots.";
        }
        if (Arrays.stream(inventory).map(this::ingredientId).anyMatch(id ->
                id != null && !id.equals("slimeworks:gold_pan") &&
                        technicalIngredientIds.contains(id))) {
            return "Unrecognized technical recipe. Check the exact 3x3 pattern in Slimeworks > Technical Components.";
        }
        // Match the transaction planner: one authentic result may occupy a
        // required-empty slot. It must not hide a missing or incorrect input.
        ItemStack result = items.goldPan();
        boolean existingOutputSeen = false;
        for (int i = 0; i < Math.min(9, inventory.length); i++) {
            ItemStack actual = inventory[i];
            String expected = GOLD_PAN.at(i);
            if (expected == null && actual != null && actual.isSimilar(result) && !existingOutputSeen) {
                existingOutputSeen = true;
                continue;
            }
            String found = ingredientId(actual);
            if (Objects.equals(expected, found)) continue;
            String expectedName = expected == null ? "empty"
                    : expected.substring(expected.indexOf(':') + 1).replace('_', ' ');
            String foundName;
            if (actual == null || actual.getType().isAir()) {
                foundName = "empty";
            } else {
                foundName = actual.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                        + (found.startsWith("invalid:") ? " (modified/custom)" : "");
            }
            return "Recipe slot " + (i + 1) + ": expected " + expectedName
                    + ", found " + foundName + ". Check Slimeworks > Tools > Gold Pan.";
        }
        return "Unrecognized recipe. Check the Gold Pan 3x3 guide.";
    }

    /**
     * Send a persistent but rate-limited chat message as well as an action bar.
     * Action bars are often overwritten on large servers by unrelated plugins.
     */
    private void notice(Player player, String message, NamedTextColor color) {
        Component text = Component.text(message, color);
        player.sendActionBar(text);
        long now = System.nanoTime();
        UUID id = player.getUniqueId();
        Long previous = lastNotice.get(id);
        if (previous == null || now - previous >= 2_000_000_000L) {
            if (lastNotice.size() >= 4096) lastNotice.clear();
            lastNotice.put(id, now);
            player.sendMessage(Component.text("[Slimeworks] ", NamedTextColor.DARK_GREEN).append(text));
        }
    }
}
