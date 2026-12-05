package com.wickidcow.slimeworks;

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
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * Native Slimeworks Smeltery: converts one authentic Dust into its matching
 * Ingot, and will later support alloy recipes via the same bounded processor.
 *
 * Top fence: Nether Brick Fence directly above Dispenser.
 * Dispenser has Nether Bricks on both E/W sides OR on both N/S sides,
 * with normal fire below. Right-click fence to process one dust.
 *
 * Does not generate free ingredients or consume output capacity on failure.
 * Burning out the fire randomly is a separate later parity milestone.
 */
public final class SmelteryListener implements Listener {
    private final SlimeworksItems items;
    private final OutputChestSupport outputChests;
    private final Logger logger;

    public SmelteryListener(SlimeworksItems items, OutputChestSupport outputChests, Logger logger) {
        this.items = Objects.requireNonNull(items);
        this.outputChests = outputChests;
        this.logger = Objects.requireNonNull(logger);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block fence = event.getClickedBlock();
        if (fence == null || fence.getType() != Material.NETHER_BRICK_FENCE || !hasStructure(fence)) return;
        Player player = event.getPlayer();
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        event.setCancelled(true);
        if (!player.hasPermission("slimeworks.smeltery.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Smeltery permission", NamedTextColor.RED));
            return;
        }
        SingleInputMachine.Status status = smelt(fence);
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Smeltery: one Metal Dust converted to its Ingot";
            case INPUT_MISSING -> "Place authentic Metal Dust inside the Dispenser";
            case OUTPUT_BLOCKED -> "Smeltery output is full; no dust consumed";
            case CHANGED -> "Smeltery inventory changed; retry";
            case INVALID_INVENTORY -> "Smeltery needs fence, Dispenser, Nether Bricks and fire";
            case COMMIT_FAILED -> "Smeltery commit failed; inspect inventory";
        }, status == SingleInputMachine.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public SingleInputMachine.Status smelt(Block fence) {
        if (!hasStructure(fence)) return SingleInputMachine.Status.INVALID_INVENTORY;
        Block dispenserBlock = fence.getRelative(BlockFace.DOWN);
        if (!(dispenserBlock.getState() instanceof Dispenser dispenser)) {
            return SingleInputMachine.Status.INVALID_INVENTORY;
        }
        // A mixed-input dispenser deterministically processes the first
        // matching authentic dust stack in slot order.
        ItemStack[] contents = dispenser.getInventory().getContents();
        for (ItemStack entry : contents) {
            if (entry == null || entry.getType().isAir()) continue;
            for (MetalResource metal : MetalResource.values()) {
                ItemStack dust = items.dust(metal);
                if (entry.isSimilar(dust)) {
                    return SingleInputMachine.process(dispenserBlock,
                            item -> item.isSimilar(dust),
                            items.ingot(metal), outputChests, logger);
                }
            }
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }

    public static boolean hasStructure(Block fence) {
        if (fence == null || fence.getType() != Material.NETHER_BRICK_FENCE) return false;
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        if (dispenser.getType() != Material.DISPENSER) return false;
        if (dispenser.getRelative(BlockFace.DOWN).getType() != Material.FIRE) return false;
        return (isNetherBricks(dispenser.getRelative(BlockFace.EAST)) &&
                isNetherBricks(dispenser.getRelative(BlockFace.WEST))) ||
               (isNetherBricks(dispenser.getRelative(BlockFace.NORTH)) &&
                isNetherBricks(dispenser.getRelative(BlockFace.SOUTH)));
    }

    private static boolean isNetherBricks(Block block) {
        return block.getType() == Material.NETHER_BRICKS;
    }
}
