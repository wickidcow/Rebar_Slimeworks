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
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK ||
                event.getHand() != EquipmentSlot.HAND) return;
        Block saw = event.getClickedBlock();
        // Ignore unrelated or denied interactions before reading any world blocks.
        if (match(event.getItem()) == null ||
                event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        if (!hasStructure(saw)) return;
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
        return Status.valueOf(HeldMaterialProcessor.process(inventory, expectedHand, saw,
                java.util.List.of(recipe.output()), () -> 0, () -> hasStructure(saw),
                chests, logger, "Table Saw").name());
    }

    public static boolean hasStructure(Block saw) {
        if (!SingleInputMachine.available(saw) || saw.getType() != Material.STONECUTTER) return false;
        Block base = saw.getRelative(BlockFace.DOWN);
        if (!SingleInputMachine.available(base) || base.getType() != Material.IRON_BLOCK) return false;
        return (slab(saw.getRelative(BlockFace.EAST)) && slab(saw.getRelative(BlockFace.WEST))) ||
                (slab(saw.getRelative(BlockFace.NORTH)) && slab(saw.getRelative(BlockFace.SOUTH)));
    }

    private static boolean slab(Block block) {
        return SingleInputMachine.available(block) && block.getType() == Material.SMOOTH_STONE_SLAB;
    }

}
