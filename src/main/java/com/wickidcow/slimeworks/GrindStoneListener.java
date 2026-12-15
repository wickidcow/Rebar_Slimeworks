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
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;

/** Manual, event-driven grinding with cached material buckets and exact item matches. */
public final class GrindStoneListener implements Listener {
    private record Candidate(List<SingleInputMachine.Requirement> ingredients, ItemStack output) {}
    private final Map<Material, List<Candidate>> index = new EnumMap<>(Material.class);
    private final OutputChestSupport chests;
    private final Logger logger;

    public GrindStoneListener(SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        this.chests = chests;
        this.logger = Objects.requireNonNull(logger);
        for (GrindStoneRecipes.Recipe recipe : GrindStoneRecipes.catalog(items)) {
            ItemStack input = recipe.input();
            var required = new SingleInputMachine.Requirement(
                    stack -> stack.getType() == input.getType() && input.isSimilar(stack), input.getAmount());
            index.computeIfAbsent(input.getType(), ignored -> new java.util.ArrayList<>())
                    .add(new Candidate(List.of(required), recipe.output()));
        }
        index.replaceAll((material, candidates) -> List.copyOf(candidates));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        // Denied interactions must not inspect multiblock supports.
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        Block fence = event.getClickedBlock();
        if (!hasStructure(fence)) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        if (!player.hasPermission("slimeworks.grindstone.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Grind Stone permission", NamedTextColor.RED));
            return;
        }
        var status = grind(fence);
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Grind Stone: ingredients ground";
            case INPUT_MISSING -> "Grind Stone: load a complete recipe";
            case OUTPUT_BLOCKED -> "Grind Stone output is full; nothing consumed";
            case CHANGED -> "Grind Stone inventory changed; retry";
            case INVALID_INVENTORY -> "Grind Stone structure or inventory is invalid";
            case COMMIT_FAILED -> "Grind Stone commit failed; inspect inventory";
        }, status == SingleInputMachine.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public SingleInputMachine.Status grind(Block fence) {
        if (!hasStructure(fence)) return SingleInputMachine.Status.INVALID_INVENTORY;
        Block block = fence.getRelative(BlockFace.DOWN);
        if (!(block.getState() instanceof Dispenser dispenser)) return SingleInputMachine.Status.INVALID_INVENTORY;
        // Reject reserved powered tiles before cloning nine slots or walking
        // recipes. Reuse the Dispenser BlockState already read by this method.
        if (PoweredMachineLifecycleGuard.inspectState(dispenser) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY)
            return SingleInputMachine.Status.INVALID_INVENTORY;
        ItemStack[] view = dispenser.getInventory().getContents();
        EnumSet<Material> visited = EnumSet.noneOf(Material.class);
        for (ItemStack stack : view) {
            if (stack == null || stack.getType().isAir() || !visited.add(stack.getType())) continue;
            List<Candidate> candidates = index.get(stack.getType());
            if (candidates == null) continue;
            // Preserve material-slot order; within a shared base material use catalog order.
            for (Candidate candidate : candidates) {
                if (!SingleInputMachine.hasIngredients(view, candidate.ingredients())) continue;
                var status = SingleInputMachine.processIngredients(block, candidate.ingredients(), candidate.output(), chests, logger);
                return status == SingleInputMachine.Status.INPUT_MISSING ? SingleInputMachine.Status.CHANGED : status;
            }
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }

    public static boolean hasStructure(Block fence) {
        if (!SingleInputMachine.available(fence) || fence.getType() == Material.NETHER_BRICK_FENCE ||
                !fence.getType().name().endsWith("_FENCE")) return false;
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        return dispenser.getType() == Material.DISPENSER &&
                dispenser.getBlockData() instanceof Directional direction &&
                direction.getFacing() == BlockFace.UP;
    }
}
