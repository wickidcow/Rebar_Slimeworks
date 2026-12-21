package com.wickidcow.slimeworks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** No ticker, background scan, fuel bank, external chest, or player inventory writes. */
final class CoexistenceMachines implements Listener {
    private final EnhancedCraftingListener table;
    private final CompressorListener compressor;
    private final CoexistenceInventories isolation;
    private final CoexistencePreview gate;
    private final CoexistenceStations stations;
    private final Logger logger;
    private final List<ItemStack> heads;
    private final Map<UUID, Integer> clicks = new HashMap<>();
    private int tick;
    private int actions;
    private boolean stopped;
    private boolean busy;

    CoexistenceMachines(SlimeworksPlugin plugin, CoexistenceInventories isolation, SlimeworksItems items,
                        CoexistencePreview gate, CoexistenceStations stations) {
        this.stations = stations;
        this.isolation = isolation;
        this.gate = gate;
        logger = plugin.getLogger();
        table = new EnhancedCraftingListener(items, logger, null);
        compressor = new CompressorListener(items, null, logger);
        heads = List.of(items.carbon(), items.compressedCarbon(), items.carbonChunk());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        if (gate.matches(event.getBlock().getWorld()) && heads.stream().anyMatch(event.getItemInHand()::isSimilar))
            event.setCancelled(true);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) { clicks.remove(event.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void use(PlayerInteractEvent event) {
        if (busy || stopped || !Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != EquipmentSlot.HAND || event.hasItem()
                || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Block top = event.getClickedBlock();
        if (top == null || !gate.policy.id().equals(top.getWorld().getUID())) return;
        var player = event.getPlayer();
        if (!player.isSneaking() || player.getGameMode() != GameMode.SURVIVAL
                || player.getWorld() != top.getWorld() || top.getY() <= top.getWorld().getMinHeight()) return;
        var type = top.getType();
        boolean active = switch (type) {
            case CRAFTING_TABLE -> stations.table();
            case NETHER_BRICK_FENCE -> stations.compressor();
            case BLAST_FURNACE -> stations.furnace();
            default -> false;
        };
        if (!active) return;
        int now = Bukkit.getCurrentTick();
        if (now != tick) { tick = now; actions = 0; }
        UUID id = player.getUniqueId();
        if (actions >= 8 || Integer.compareUnsigned(now - clicks.getOrDefault(id, now - 5), 5) < 0) return;
        actions++;
        clicks.put(id, now);
        if (!isolation.admits(player)) {
            player.sendMessage("Slimeworks inactive. Verify your isolated profile and re-enter through Multiverse.");
            return;
        }
        Block bottom = top.getRelative(BlockFace.DOWN);
        if (bottom.getType() != Material.DISPENSER || !(bottom.getState() instanceof Dispenser dispenser)
                || dispenser.getLootTable() != null || dispenser.isLocked() || dispenser.customName() != null
                || !dispenser.getPersistentDataContainer().isEmpty()
                || !dispenser.getInventory().getViewers().isEmpty() || AncientAltarSupport.isPedestal(dispenser)
                || !PoweredMachineLifecycleGuard.permitsManualDispenser(bottom)) return;
        if (type == Material.CRAFTING_TABLE && !player.hasPermission("slimeworks.craft.use")) return;
        if (type == Material.NETHER_BRICK_FENCE && (!player.hasPermission("slimeworks.compressor.use")
                || !CompressorListener.hasStructure(top))) return;
        event.setCancelled(true);
        busy = true;
        try {
            Enum<?> result = switch (type) {
                case CRAFTING_TABLE -> table.craftIsolated(top);
                case NETHER_BRICK_FENCE -> compressor.compressIsolated(top);
                case BLAST_FURNACE -> smelt(bottom);
                default -> throw new IllegalStateException();
            };
            if (result == SingleInputMachine.Status.COMMIT_FAILED || result == EnhancedCraftingListener.Outcome.COMMIT_FAILED)
                stopped = true;
            String cost = type == Material.BLAST_FURNACE && result == SingleInputMachine.Status.CRAFTED
                    ? " | 1 coal → 10 SW-EU → 2 smelts" : "";
            player.sendMessage("[Slimeworks] " + result + cost);
        } catch (RuntimeException ex) {
            stopped = true;
            logger.log(java.util.logging.Level.SEVERE, "Staging stopped at " + bottom.getLocation(), ex);
        } finally {
            busy = false;
        }
    }

    private SingleInputMachine.Status smelt(Block bottom) {
        if (!CoexistencePower.funded(bottom.getWorld().getUID(), bottom.getX(), bottom.getY(), bottom.getZ(),
                ElectricFurnace.COAL_UNITS)) return SingleInputMachine.Status.INVALID_INVENTORY;
        var coal = new SingleInputMachine.Requirement(ItemStack.of(Material.COAL)::isSimilar, 1);
        for (var input : List.of(Material.SAND, Material.COBBLESTONE)) {
            var material = new SingleInputMachine.Requirement(ItemStack.of(input)::isSimilar, CoexistencePower.BATCH);
            var output = input == Material.SAND ? Material.GLASS : Material.STONE;
            var status = SingleInputMachine.processIngredients(bottom, List.of(coal, material),
                    ItemStack.of(output, CoexistencePower.BATCH), null, logger);
            if (status != SingleInputMachine.Status.INPUT_MISSING) return status;
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }
}
