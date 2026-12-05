package com.wickidcow.slimeworks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;

/** Bounded manual saw. Never spawn output entities or touch player equipment. */
public final class TableSawListener implements Listener {
    public enum Status { CRAFTED, INPUT_MISSING, INVALID_STRUCTURE, INVALID_INVENTORY, OUTPUT_BLOCKED, CHANGED, COMMIT_FAILED }
    private record Candidate(ItemStack input, ItemStack output) {}
    private final Map<Material, Candidate> recipes = new EnumMap<>(Material.class);
    private final OutputChestSupport chests;
    private final Logger logger;

    public TableSawListener(OutputChestSupport chests, Logger logger) {
        this.chests = chests;
        this.logger = Objects.requireNonNull(logger);
        for (var recipe : TableSawRecipes.catalog()) {
            if (recipes.put(recipe.inputMaterial(), new Candidate(recipe.input(), recipe.output())) != null)
                throw new IllegalStateException("Duplicate Table Saw recipe: " + recipe.inputMaterial());
        }
    }

    private Candidate match(ItemStack input) {
        if (input == null || input.getType().isAir()) return null;
        Candidate recipe = recipes.get(input.getType());
        return recipe != null && input.isSimilar(recipe.input()) ? recipe : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block saw = event.getClickedBlock();
        if (!hasStructure(saw) || match(event.getItem()) == null) return;
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        if (!player.hasPermission("slimeworks.tablesaw.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Table Saw permission", NamedTextColor.RED));
            return;
        }
        var status = cut(saw, player.getInventory(), event.getItem());
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Table Saw: material cut";
            case INPUT_MISSING -> "Hold ordinary supported wood, bamboo block or planks";
            case INVALID_STRUCTURE -> "Table Saw structure changed";
            case INVALID_INVENTORY -> "Invalid player storage";
            case OUTPUT_BLOCKED -> "Table Saw destination is full; nothing consumed";
            case CHANGED -> "Held item or inventory changed; retry";
            case COMMIT_FAILED -> "Table Saw commit failed; inspect inventory";
        }, status == Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    /** Actual storage snapshot; event expected item is checked again before debit. */
    public Status cut(Block saw, PlayerInventory inventory, ItemStack expectedHand) {
        if (!hasStructure(saw)) return Status.INVALID_STRUCTURE;
        Candidate recipe = match(expectedHand);
        if (recipe == null) return Status.INPUT_MISSING;
        int held = inventory.getHeldItemSlot();
        ItemStack[] before = copy(inventory.getStorageContents());
        if (before.length != 36 || held < 0 || held > 8) return Status.INVALID_INVENTORY;
        ItemStack actual = before[held];
        if (!Objects.equals(actual, expectedHand)) return Status.CHANGED;
        int limit = inventory.getMaxStackSize();
        for (ItemStack stack : before) {
            if (stack != null && !stack.getType().isAir() &&
                    (stack.getAmount() < 1 || stack.getAmount() > Math.min(limit, stack.getMaxStackSize())))
                return Status.INVALID_INVENTORY;
        }
        ItemStack[] after = copy(before);
        if (actual.getAmount() == 1) after[held] = null;
        else after[held].setAmount(actual.getAmount() - 1);

        // Output Chest support is anchored at the Stonecutter, not its iron base.
        var chest = chests == null ? null : chests.findNearby(saw);
        if (chest != null) {
            var delivery = OutputChestSupport.previewInsertion(chest.getInventory(), recipe.output());
            if (delivery == null) return Status.OUTPUT_BLOCKED;
            if (!hasStructure(saw) || inventory.getHeldItemSlot() != held ||
                    !Arrays.equals(before, inventory.getStorageContents()) ||
                    !OutputChestSupport.stillMatches(delivery) ||
                    !chests.isNativeChest(chest.getBlock().getState())) return Status.CHANGED;
            return ExternalInventoryCommit.commitStorage(inventory, before, after, delivery, logger,
                    "Table Saw at " + saw.getLocation()) ? Status.CRAFTED : Status.COMMIT_FAILED;
        }

        // Avoid item entity spam; preflight complete insertion after the debit.
        if (!OutputChestSupport.insertResult(after, recipe.output(), limit, true)) return Status.OUTPUT_BLOCKED;
        if (!hasStructure(saw) || inventory.getHeldItemSlot() != held ||
                !Arrays.equals(before, inventory.getStorageContents())) return Status.CHANGED;
        return ExternalInventoryCommit.commitStorageOnly(inventory, before, after, logger,
                "Table Saw at " + saw.getLocation()) ? Status.CRAFTED : Status.COMMIT_FAILED;
    }

    public static boolean hasStructure(Block saw) {
        if (saw == null || saw.getType() != Material.STONECUTTER ||
                saw.getRelative(BlockFace.DOWN).getType() != Material.IRON_BLOCK) return false;
        return (slab(saw.getRelative(BlockFace.EAST)) && slab(saw.getRelative(BlockFace.WEST))) ||
                (slab(saw.getRelative(BlockFace.NORTH)) && slab(saw.getRelative(BlockFace.SOUTH)));
    }

    private static boolean slab(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) &&
                block.getType() == Material.SMOOTH_STONE_SLAB;
    }

    private static ItemStack[] copy(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
}
