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

/** Original manual Pressure Chamber. Only bounded, synchronous click processing. */
public final class PressureChamberListener implements Listener {
    private record Recipe(List<SingleInputMachine.Requirement> inputs, ItemStack output) {}
    private final List<Recipe> recipes;
    private final OutputChestSupport chests;
    private final Logger logger;

    public PressureChamberListener(SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        Objects.requireNonNull(items);
        this.chests = chests;
        this.logger = Objects.requireNonNull(logger);
        recipes = List.of(recipe(items.carbonChunk(), items.syntheticDiamond()),
                recipe(items.rawCarbonado(), items.carbonado()));
    }

    private static Recipe recipe(ItemStack input, ItemStack output) {
        return new Recipe(List.of(new SingleInputMachine.Requirement(
                stack -> stack.getType() == input.getType() && stack.isSimilar(input), 1)), output);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        // Denied interactions must not inspect multiblock supports.
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        Block cauldron = event.getClickedBlock();
        if (!hasStructure(cauldron)) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        if (!player.hasPermission("slimeworks.pressure.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Pressure Chamber permission", NamedTextColor.RED));
            return;
        }
        var status = press(cauldron);
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Pressure Chamber: one item produced";
            case INPUT_MISSING -> "Load native Carbon Chunk or Raw Carbonado";
            case OUTPUT_BLOCKED -> "Pressure Chamber output is full; nothing consumed";
            case CHANGED -> "Pressure Chamber inventory changed; retry";
            case INVALID_INVENTORY -> "Pressure Chamber structure or inventory is invalid";
            case COMMIT_FAILED -> "Pressure Chamber commit failed; inspect inventory";
        }, status == SingleInputMachine.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public SingleInputMachine.Status press(Block cauldron) {
        if (!hasStructure(cauldron)) return SingleInputMachine.Status.INVALID_INVENTORY;
        Block block = cauldron.getRelative(BlockFace.UP, 2);
        if (!(block.getState() instanceof Dispenser dispenser)) return SingleInputMachine.Status.INVALID_INVENTORY;
        // Reject reserved powered tiles before cloning nine slots or walking
        // recipes. Reuse the Dispenser BlockState already read by this method.
        if (PoweredMachineLifecycleGuard.inspectState(dispenser) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY)
            return SingleInputMachine.Status.INVALID_INVENTORY;
        ItemStack[] view = dispenser.getInventory().getContents();
        for (Recipe recipe : recipes) {
            if (!SingleInputMachine.hasIngredients(view, recipe.inputs())) continue;
            var status = SingleInputMachine.processIngredients(block, recipe.inputs(), recipe.output(), chests, logger);
            return status == SingleInputMachine.Status.INPUT_MISSING ? SingleInputMachine.Status.CHANGED : status;
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }

    public static boolean hasStructure(Block cauldron) {
        if (!SingleInputMachine.available(cauldron) || cauldron.getType() != Material.CAULDRON) return false;
        Block middle = cauldron.getRelative(BlockFace.UP);
        Block top = cauldron.getRelative(BlockFace.UP, 2);
        if (middle.getType() != Material.GLASS || top.getType() != Material.DISPENSER ||
                !(top.getBlockData() instanceof Directional direction) ||
                direction.getFacing() != BlockFace.DOWN) return false;
        return axis(cauldron, middle, top, BlockFace.EAST, BlockFace.WEST)
                || axis(cauldron, middle, top, BlockFace.NORTH, BlockFace.SOUTH);
    }

    private static boolean axis(Block bottom, Block middle, Block top, BlockFace a, BlockFace b) {
        return matches(bottom.getRelative(a), Material.PISTON) && matches(bottom.getRelative(b), Material.PISTON)
                && matches(middle.getRelative(a), Material.PISTON) && matches(middle.getRelative(b), Material.PISTON)
                && matches(top.getRelative(a), Material.SMOOTH_STONE_SLAB)
                && matches(top.getRelative(b), Material.SMOOTH_STONE_SLAB);
    }

    private static boolean matches(Block block, Material material) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                && block.getType() == material;
    }
}
