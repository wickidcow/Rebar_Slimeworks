package com.wickidcow.slimeworks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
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
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

/**
 * Event-driven native Slimeworks Ore Washer.
 *
 * Structure, bottom to top: Cauldron -> wooden Fence -> Dispenser.
 * Put authentic Sifted Ore in the Dispenser and right-click the Fence.
 * Exactly one randomly selected metal dust is produced from one Sifted Ore.
 * An adjacent genuine Output Chest receives the result when available.
 */
public final class OreWasherListener implements Listener {
    private final ItemStack siftedOre;
    private final List<ItemStack> dustResults;
    private final ItemStack salt;
    private final ItemStack pulverizedOre;
    private final ItemStack pureOreCluster;
    private final ItemStack vanillaSand = ItemStack.of(Material.SAND);
    private final OutputChestSupport outputChests;
    private final Logger logger;
    private final IntSupplier dustRoll;

    public OreWasherListener(SlimeworksItems items, OutputChestSupport outputChests, Logger logger) {
        this(items, outputChests, logger,
                () -> ThreadLocalRandom.current().nextInt(MetalResource.values().length));
    }

    /** Deterministic roller for isolated server tests; never used for player commands. */
    public OreWasherListener(SlimeworksItems items, OutputChestSupport outputChests,
                             Logger logger, IntSupplier dustRoll) {
        Objects.requireNonNull(items);
        this.siftedOre = items.siftedOre();
        this.salt = items.salt();
        this.pulverizedOre = items.pulverizedOre();
        this.pureOreCluster = items.pureOreCluster();
        this.dustResults = MetalResource.all().stream().map(items::dust).toList();
        this.outputChests = outputChests;
        this.logger = Objects.requireNonNull(logger);
        this.dustRoll = Objects.requireNonNull(dustRoll);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        // Denied interactions must not inspect multiblock supports.
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        Block fence = event.getClickedBlock();
        if (!hasStructure(fence)) return;
        Player player = event.getPlayer();
        event.setCancelled(true);
        if (!player.hasPermission("slimeworks.washer.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Ore Washer permission", NamedTextColor.RED));
            return;
        }
        SingleInputMachine.Status status = wash(fence);
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Ore Washer: ingredients processed successfully";
            case INPUT_MISSING -> "Load Sifted Ore, two plain Sand, or Pulverized Ore";
            case OUTPUT_BLOCKED -> "Ore Washer needs room for every possible recipe result; nothing consumed";
            case CHANGED -> "Ore Washer inventory changed; retry";
            case INVALID_INVENTORY -> "Ore Washer dispenser inventory is invalid";
            case COMMIT_FAILED -> "Ore Washer commit failed; inspect inventory";
        }, status == SingleInputMachine.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public SingleInputMachine.Status wash(Block fence) {
        if (!hasStructure(fence)) return SingleInputMachine.Status.INVALID_INVENTORY;
        Block dispenser = fence.getRelative(BlockFace.UP);
        // Ore has priority. Never fall back to salt if ore exists but its
        // destination is blocked; that would hide backpressure on the ore recipe.
        SingleInputMachine.Status ore = SingleInputMachine.processRandom(dispenser,
                stack -> stack.isSimilar(siftedOre),
                dustResults, dustRoll, outputChests, logger);
        if (ore != SingleInputMachine.Status.INPUT_MISSING) return ore;
        SingleInputMachine.Status saltStatus = SingleInputMachine.process(dispenser,
                stack -> stack.isSimilar(vanillaSand), 2, salt, outputChests, logger);
        if (saltStatus != SingleInputMachine.Status.INPUT_MISSING) return saltStatus;
        return SingleInputMachine.process(dispenser, stack -> stack.isSimilar(pulverizedOre),
                pureOreCluster, outputChests, logger);
    }

    public static boolean hasStructure(Block fence) {
        if (!SingleInputMachine.available(fence) || !isWasherFence(fence.getType())) return false;
        Block top = fence.getRelative(BlockFace.UP);
        Block bottom = fence.getRelative(BlockFace.DOWN);
        return top.getType() == Material.DISPENSER &&
                (bottom.getType() == Material.CAULDRON ||
                 bottom.getType() == Material.WATER_CAULDRON);
    }

    private static boolean isWasherFence(Material type) {
        return type != Material.NETHER_BRICK_FENCE && type.name().endsWith("_FENCE");
    }
}
