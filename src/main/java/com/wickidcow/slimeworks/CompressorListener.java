package com.wickidcow.slimeworks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

/** Original click-driven Compressor; no scheduled work or implicit neighbor chunk access. */
public final class CompressorListener implements Listener {
    private record Recipe(List<SingleInputMachine.Requirement> inputs, ItemStack output) {}
    private final List<Recipe> recipes;
    private final List<Recipe> isolatedRecipes;
    private final OutputChestSupport chests;
    private final Logger logger;

    public CompressorListener(SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Objects.requireNonNull(items);
        this.chests = chests;
        this.logger = Objects.requireNonNull(logger);
        ItemStack nineCarbon = items.carbon();
        nineCarbon.setAmount(9);
        isolatedRecipes = List.of(
                recipe(ItemStack.of(Material.COAL_BLOCK), 8, nineCarbon),
                recipe(ItemStack.of(Material.CHARCOAL), 4, ItemStack.of(Material.COAL)),
                recipe(ItemStack.of(Material.COAL), 8, items.carbon()),
                recipe(items.carbon(), 4, items.compressedCarbon()));
        var all = new java.util.ArrayList<>(isolatedRecipes);
        all.addAll(List.of(
                recipe(items.steel(), 8, items.steelPlate()),
                recipe(items.reinforcedAlloy(), 8, items.reinforcedPlate()),
                recipe(items.stoneChunk(), 4, ItemStack.of(Material.COBBLESTONE)),
                recipe(ItemStack.of(Material.FLINT), 8, ItemStack.of(Material.COBBLESTONE))));
        recipes = List.copyOf(all);
    }

    private static Recipe recipe(ItemStack input, int count, ItemStack output) {
        return new Recipe(List.of(new SingleInputMachine.Requirement(
                stack -> stack.getType() == input.getType() && stack.isSimilar(input), count)), output);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Block fence = event.getClickedBlock();
        if (!hasStructure(fence)) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        if (!player.hasPermission("slimeworks.compressor.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Compressor permission", NamedTextColor.RED));
            return;
        }
        var status = compress(fence);
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Compressor: ingredients compressed";
            case INPUT_MISSING -> "Compressor: load a complete recipe";
            case OUTPUT_BLOCKED -> "Compressor output is full; nothing consumed";
            case CHANGED -> "Compressor inventory changed; retry";
            case INVALID_INVENTORY -> "Compressor structure or inventory is invalid";
            case COMMIT_FAILED -> "Compressor commit failed; inspect inventory";
        }, status == SingleInputMachine.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public SingleInputMachine.Status compress(Block fence) {
        return compress(fence, recipes);
    }

    SingleInputMachine.Status compressIsolated(Block fence) {
        if (chests != null) return SingleInputMachine.Status.INVALID_INVENTORY;
        return compress(fence, isolatedRecipes);
    }

    private SingleInputMachine.Status compress(Block fence, List<Recipe> candidates) {
        if (!hasStructure(fence)) return SingleInputMachine.Status.INVALID_INVENTORY;
        Block block = fence.getRelative(BlockFace.DOWN);
        if (!(block.getState() instanceof Dispenser dispenser)) return SingleInputMachine.Status.INVALID_INVENTORY;
        // Reject reserved powered tiles before cloning nine slots or walking
        // recipes. Reuse the Dispenser BlockState already read by this method.
        if (PoweredMachineLifecycleGuard.inspectState(dispenser) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY)
            return SingleInputMachine.Status.INVALID_INVENTORY;
        ItemStack[] view = dispenser.getInventory().getContents();
        for (Recipe recipe : candidates) {
            if (!SingleInputMachine.hasIngredients(view, recipe.inputs())) continue;
            var status = SingleInputMachine.processIngredients(block, recipe.inputs(), recipe.output(), chests, logger);
            return status == SingleInputMachine.Status.INPUT_MISSING ? SingleInputMachine.Status.CHANGED : status;
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }

    public static boolean hasStructure(Block fence) {
        if (!SingleInputMachine.available(fence) || fence.getType() != Material.NETHER_BRICK_FENCE) return false;
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        if (dispenser.getType() != Material.DISPENSER ||
                !(dispenser.getBlockData() instanceof Directional direction) ||
                direction.getFacing() != BlockFace.UP) return false;
        return (piston(dispenser.getRelative(BlockFace.EAST)) && piston(dispenser.getRelative(BlockFace.WEST))) ||
                (piston(dispenser.getRelative(BlockFace.NORTH)) && piston(dispenser.getRelative(BlockFace.SOUTH)));
    }

    private static boolean piston(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                && block.getType() == Material.PISTON;
    }
}
