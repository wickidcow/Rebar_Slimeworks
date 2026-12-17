package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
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
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.EnumMap;
import java.util.Objects;
import java.util.logging.Logger;

/** Click-driven dispenser machine: one exact fruit, one drink, no ticking. */
public final class JuicerListener implements Listener {
    private record Candidate(ItemStack input, ItemStack output) {}
    private final EnumMap<Material, Candidate> recipes = new EnumMap<>(Material.class);
    private final OutputChestSupport chests;
    private final Logger logger;

    public JuicerListener(SlimeworksItems items, OutputChestSupport chests, Logger logger) {
        this.chests = chests;
        this.logger = Objects.requireNonNull(logger);
        for (JuiceRecipes recipe : JuiceRecipes.values()) {
            recipes.put(recipe.input(), new Candidate(recipe.ingredient(), items.juice(recipe)));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Block fence = event.getClickedBlock();
        if (!hasStructure(fence)) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        if (!player.hasPermission("slimeworks.juicer.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Juicer permission", NamedTextColor.RED));
            return;
        }
        var status = juice(fence);
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Juicer: one drink produced";
            case INPUT_MISSING -> "Juicer: load a plain supported fruit or vegetable";
            case OUTPUT_BLOCKED -> "Juicer output is full; nothing consumed";
            case CHANGED -> "Juicer inventory changed; retry";
            case INVALID_INVENTORY -> "Juicer structure or inventory is invalid";
            case COMMIT_FAILED -> "Juicer commit failed; inspect inventories";
        }, status == SingleInputMachine.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public SingleInputMachine.Status juice(Block fence) {
        if (!hasStructure(fence)) return SingleInputMachine.Status.INVALID_INVENTORY;
        Block bottom = fence.getRelative(BlockFace.DOWN);
        if (!(bottom.getState() instanceof Dispenser dispenser)) return SingleInputMachine.Status.INVALID_INVENTORY;
        // Reject reserved powered tiles before cloning nine slots or walking
        // recipes. Reuse the Dispenser BlockState already read by this method.
        if (PoweredMachineLifecycleGuard.inspectState(dispenser) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY)
            return SingleInputMachine.Status.INVALID_INVENTORY;
        for (ItemStack stack : dispenser.getInventory().getContents()) {
            if (stack == null || stack.getType().isAir()) continue;
            Candidate candidate = recipes.get(stack.getType());
            if (candidate == null || !candidate.input().isSimilar(stack)) continue;
            var result = SingleInputMachine.process(bottom, candidate.input()::isSimilar,
                    candidate.output(), chests, logger);
            return result == SingleInputMachine.Status.INPUT_MISSING ? SingleInputMachine.Status.CHANGED : result;
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }

    public static boolean hasStructure(Block fence) {
        if (!SingleInputMachine.available(fence) || fence.getType() != Material.NETHER_BRICK_FENCE ||
                fence.getRelative(BlockFace.UP).getType() != Material.GLASS) return false;
        Block bottom = fence.getRelative(BlockFace.DOWN);
        // Preserve the existing Smeltery if both structures have been built.
        return bottom.getType() == Material.DISPENSER &&
                bottom.getBlockData() instanceof Directional facing && facing.getFacing() == BlockFace.UP &&
                !SmelteryListener.couldHaveSupports(bottom);
    }

    /** Drinks are food, not brewing ingredients. Never permit a native juice
     * to be transformed by a vanilla brewing operation, even with stale metadata. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBrew(BrewEvent event) {
        for (int slot = 0; slot < 3; slot++) {
            ItemStack stack = event.getContents().getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;
            for (JuiceRecipes recipe : JuiceRecipes.values()) {
                if (RebarItem.isRebarItem(stack, recipe.key())) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }
}
