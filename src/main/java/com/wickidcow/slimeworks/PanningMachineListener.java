package com.wickidcow.slimeworks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Tag;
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
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

/** Native click-driven panning with unbiased, capacity-preflighted random output. */
public final class PanningMachineListener implements Listener {
    private record Recipe(ItemStack input, List<PanningRecipes.Outcome> weighted, List<ItemStack> outputs) {}
    private final EnumMap<Material, Recipe> recipes = new EnumMap<>(Material.class);
    private final OutputChestSupport chests;
    private final Logger logger;
    private final IntSupplier roll;

    public PanningMachineListener(SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        this(items, chests, logger, () -> ThreadLocalRandom.current().nextInt(100));
    }

    public PanningMachineListener(SlimeworksItems items, OutputChestSupport chests, Logger logger, IntSupplier roll) {
        this.chests = chests;
        this.logger = Objects.requireNonNull(logger);
        this.roll = Objects.requireNonNull(roll);
        for (Material input : List.of(Material.GRAVEL, Material.SOUL_SAND)) {
            var weighted = PanningRecipes.outcomes(items, input);
            PanningRecipes.indexForRoll(weighted, 99);
            recipes.put(input, new Recipe(ItemStack.of(input), weighted,
                    weighted.stream().map(PanningRecipes.Outcome::item).toList()));
        }
    }

    private Recipe match(ItemStack input) {
        if (input == null) return null;
        Recipe recipe = recipes.get(input.getType());
        return recipe != null && input.isSimilar(recipe.input()) ? recipe : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getHand() != EquipmentSlot.HAND ||
                event.getAction() != Action.RIGHT_CLICK_BLOCK ||
                event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        Block trapdoor = event.getClickedBlock();
        if (!hasStructure(trapdoor) || match(event.getItem()) == null) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        if (!player.hasPermission("slimeworks.panning.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Panning Machine permission", NamedTextColor.RED));
            return;
        }
        var status = pan(trapdoor, player.getInventory(), event.getItem());
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Panning Machine: material processed";
            case INPUT_MISSING -> "Hold plain Gravel or Soul Sand";
            case INVALID_STRUCTURE -> "Panning Machine structure changed";
            case INVALID_INVENTORY -> "Invalid player storage";
            case OUTPUT_BLOCKED -> "Panning destination needs room for every possible result; nothing consumed";
            case CHANGED -> "Inventory changed; retry";
            case COMMIT_FAILED -> "Panning commit failed; inspect inventories";
        }, status == HeldMaterialProcessor.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public HeldMaterialProcessor.Status pan(Block trapdoor, PlayerInventory inventory, ItemStack expected) {
        if (!hasStructure(trapdoor)) return HeldMaterialProcessor.Status.INVALID_STRUCTURE;
        Recipe recipe = match(expected);
        if (recipe == null) return HeldMaterialProcessor.Status.INPUT_MISSING;
        return HeldMaterialProcessor.process(inventory, expected, trapdoor.getRelative(BlockFace.DOWN),
                recipe.outputs(), () -> PanningRecipes.indexForRoll(recipe.weighted(), roll.getAsInt()),
                () -> hasStructure(trapdoor), chests, logger, "Automated Panning Machine");
    }

    public static boolean hasStructure(Block trapdoor) {
        // Check thread and loaded chunks before any block/material access,
        // including calls through the public helper.
        if (!SingleInputMachine.available(trapdoor) ||
                !Tag.WOODEN_TRAPDOORS.isTagged(trapdoor.getType())) return false;
        Block lowerBlock = trapdoor.getRelative(BlockFace.DOWN);
        if (!SingleInputMachine.available(lowerBlock)) return false;
        Material lower = lowerBlock.getType();
        return lower == Material.CAULDRON || lower == Material.WATER_CAULDRON;
    }
}
