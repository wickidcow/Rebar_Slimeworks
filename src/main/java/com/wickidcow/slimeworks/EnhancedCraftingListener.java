package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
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
    private static final GridPattern GOLD_PAN = new GridPattern(
            "minecraft:stone", "minecraft:bowl", "minecraft:stone",
            "minecraft:stone", "minecraft:stone", "minecraft:stone",
            null, null, null
    );

    private static final String COMPRESSED_CARBON_ID = "slimeworks:compressed_carbon";
    private static final GridPattern CARBON_CHUNK = new GridPattern(
            COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID,
            COMPRESSED_CARBON_ID, "minecraft:flint", COMPRESSED_CARBON_ID,
            COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID, COMPRESSED_CARBON_ID);
    private record Recipe(GridPattern pattern, ItemStack output) {}
    private final SlimeworksItems items;
    private final ItemStack compressedCarbon;
    private record NativeIngredient(String id, ItemStack template) {}
    private final List<NativeIngredient> technicalIngredients;
    private final List<Recipe> recipes;
    private final Logger logger;
    private final OutputChestSupport outputChests;
    // Chat messages are rate-limited; action bars still show every result.
    // This is a main-thread event listener, and entries are capped to avoid growth.
    private final Map<UUID, Long> lastNotice = new HashMap<>();

    /** Tests and installations without the Output Chest milestone use the local dispenser path. */
    public EnhancedCraftingListener(SlimeworksItems items, Logger logger) {
        this(items, logger, null);
    }

    public EnhancedCraftingListener(SlimeworksItems items, Logger logger,
                                    OutputChestSupport outputChests) {
        this.items = Objects.requireNonNull(items);
        this.compressedCarbon = items.compressedCarbon();
        var catalog = new java.util.ArrayList<Recipe>();
        catalog.add(new Recipe(GOLD_PAN, items.goldPan()));
        catalog.add(new Recipe(CARBON_CHUNK, items.carbonChunk()));
        var nativeInputs = new java.util.LinkedHashMap<String, ItemStack>();
        for (var recipe : TechnicalCraftingRecipes.catalog(items)) {
            catalog.add(new Recipe(recipe.pattern(), recipe.output()));
            for (var ingredient : recipe.grid()) {
                if (ingredient != null && ingredient.id().startsWith("slimeworks:")) {
                    nativeInputs.putIfAbsent(ingredient.id(), ingredient.stack());
                }
            }
        }
        this.technicalIngredients = nativeInputs.entrySet().stream()
                .map(entry -> new NativeIngredient(entry.getKey(), entry.getValue()))
                .toList();
        this.recipes = List.copyOf(catalog);
        this.logger = logger;
        this.outputChests = outputChests;
    }

    @EventHandler(ignoreCancelled = false, priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Block top = event.getClickedBlock();
        if (top == null || top.getType() != Material.CRAFTING_TABLE) return;
        Block bottom = top.getRelative(BlockFace.DOWN);
        if (bottom.getType() != Material.DISPENSER) {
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
            case CRAFTED -> notice(player, "Crafted Slimeworks item x1. Check the Output Chest, if attached, or the Dispenser.", NamedTextColor.GREEN);
            case PATTERN_MISMATCH -> notice(player, recipeMismatch(top), NamedTextColor.YELLOW);
            case OUTPUT_BLOCKED -> notice(player, "Output destination full or unavailable; no ingredients were consumed.", NamedTextColor.RED);
            case INSUFFICIENT_INGREDIENTS -> notice(player, "Not enough ingredients; no items were consumed.", NamedTextColor.GRAY);
            case INVALID_INVENTORY -> notice(player, "Invalid dispenser inventory; no ingredients were consumed.", NamedTextColor.RED);
            case CHANGED -> notice(player, "Inventory changed while crafting; try again.", NamedTextColor.RED);
            case COMMIT_FAILED -> notice(player, "Crafting failed without confirmation; check dispenser contents.", NamedTextColor.RED);
            case INVALID_STRUCTURE -> { /* Structure no longer exists. */ }
        }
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
        if (top == null || top.getType() != Material.CRAFTING_TABLE) return Outcome.INVALID_STRUCTURE;
        Block bottom = top.getRelative(BlockFace.DOWN);
        if (bottom.getType() != Material.DISPENSER ||
                !(bottom.getState() instanceof Dispenser dispenser)) return Outcome.INVALID_STRUCTURE;
        Inventory inventory = dispenser.getInventory();
        // Bukkit implementations may return live stack references: copy before
        // planning so the recheck and rollback use an independent snapshot.
        ItemStack[] before = cloneContents(inventory.getContents());
        if (before.length != 9) {
            return Outcome.INVALID_INVENTORY;
        }

        // Resolve exact identities once; compare result similarity per recipe.
        // Existing output handling remains identical to the original Gold Pan planner.
        String[] ids = new String[9];
        for (int i = 0; i < 9; i++) ids[i] = ingredientId(before[i]);
        org.bukkit.block.Chest external = outputChests == null
                ? null : outputChests.findNearby(bottom);
        CraftingTransaction.Plan plan = null;
        ItemStack result = null;
        for (Recipe recipe : recipes) {
            CraftingTransaction.Slot[] slots = new CraftingTransaction.Slot[9];
            for (int i = 0; i < 9; i++) {
                ItemStack current = before[i];
                slots[i] = ids[i] == null
                        ? new CraftingTransaction.Slot(null, 0, 0, false)
                        : new CraftingTransaction.Slot(ids[i], current.getAmount(),
                                current.getMaxStackSize(), current.isSimilar(recipe.output()));
            }
            CraftingTransaction.Plan candidate = external == null
                    ? CraftingTransaction.plan(recipe.pattern(), slots,
                            recipe.output().getAmount(), recipe.output().getMaxStackSize())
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
            plan = candidate;
            result = recipe.output().clone();
            break;
        }
        if (plan == null) return Outcome.PATTERN_MISMATCH;

        ItemStack[] after = cloneContents(before);
        for (int i = 0; i < 9; i++) {
            int remaining = plan.remainingAt(i);
            if (remaining == 0) {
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
            if (!Arrays.equals(before, inventory.getContents()) ||
                    !OutputChestSupport.stillMatches(delivery) ||
                    !outputChests.isNativeChest(external.getBlock().getState())) {
                return Outcome.CHANGED;
            }
            try {
                // Input FIRST: never credit a result before ingredients are
                // consumed. Bukkit has no true two-inventory transaction.
                inventory.setContents(after);
                delivery.inventory().setContents(delivery.after());
            } catch (RuntimeException exception) {
                logger.severe("Output Chest transfer failed; rolling back both inventories at "
                        + bottom.getLocation() + ": " + exception);
                // Best effort. A rollback failure is logged explicitly and
                // should be investigated before resuming this test machine.
                try { delivery.inventory().setContents(delivery.before()); }
                catch (RuntimeException rollback) {
                    logger.severe("OUTPUT CHEST rollback FAILED at " + external.getLocation()
                            + ": " + rollback);
                }
                try { inventory.setContents(before); }
                catch (RuntimeException rollback) {
                    logger.severe("DISPENSER rollback FAILED at " + bottom.getLocation()
                            + ": " + rollback);
                }
                return Outcome.COMMIT_FAILED;
            }
            return Outcome.CRAFTED;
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
        if (!Arrays.equals(before, inventory.getContents())) {
            return Outcome.CHANGED;
        }

        try {
            inventory.setContents(after);
        } catch (RuntimeException exception) {
            logger.severe("Enhanced Crafting Table inventory commit failed; attempting rollback: " + exception);
            try {
                inventory.setContents(before);
            } catch (RuntimeException rollback) {
                logger.severe("Enhanced Crafting Table inventory rollback FAILED; investigate dispenser at "
                        + bottom.getLocation() + ": " + rollback);
            }
            return Outcome.COMMIT_FAILED;
        }
        return Outcome.CRAFTED;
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
        for (NativeIngredient ingredient : technicalIngredients) {
            if (stack.getType() == ingredient.template().getType() && stack.isSimilar(ingredient.template())) {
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
                id != null && technicalIngredients.stream().anyMatch(ingredient -> ingredient.id().equals(id)))) {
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
