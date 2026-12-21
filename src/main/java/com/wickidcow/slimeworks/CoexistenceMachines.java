package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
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

/** Shared admission for manual machines and single-inventory automatic furnace batches. */
final class CoexistenceMachines implements Listener {
    private final EnhancedCraftingListener table;
    private final CompressorListener compressor;
    final CoexistenceGenerators generators;
    private final OreWasherListener washer;
    private final OreCrusherListener crusher;
    private final PressureChamberListener pressure;
    private final SmelteryListener smeltery;
    private final JuicerListener juicer;
    private final GrindStoneListener grind;
    private final TableSawListener saw;
    private final PanningMachineListener panning;
    private final AncientAltarSupport altar;
    private final HeavyCreamGuard cream = new HeavyCreamGuard();
    private final CoexistenceInventories isolation;
    private final CoexistencePreview gate;
    private final CoexistenceStations stations;
    private final GridWorkshop workshop;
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
        generators = new CoexistenceGenerators(plugin, this, isolation, gate.policy.id());
        washer = new OreWasherListener(items, null, logger);
        crusher = new OreCrusherListener(items, null, logger);
        pressure = new PressureChamberListener(items, null, logger);
        smeltery = new SmelteryListener(items, null, logger);
        workshop = new GridWorkshop(items, smeltery, logger);
        juicer = new JuicerListener(items, null, logger);
        grind = new GrindStoneListener(items, null, logger);
        saw = new TableSawListener(null, logger);
        panning = new PanningMachineListener(items, null, logger);
        altar = new AncientAltarSupport(items, logger, true);
        heads = List.of(items.carbon(), items.compressedCarbon(), items.carbonChunk());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        var item = event.getItemInHand();
        if (WorldItems.blocked(event.getBlock().getWorld(), item)) {
            event.setCancelled(true);
            return;
        }
        if (!gate.matches(event.getBlock().getWorld())) {
            if ((item.getType() == Material.DISPENSER || item.getType() == Material.ENCHANTING_TABLE)
                    && RebarItem.isRebarItem(item, new org.bukkit.NamespacedKey("slimeworks",
                    item.getType() == Material.DISPENSER ? "ancient_pedestal" : "ancient_altar")))
                event.setCancelled(true);
            return;
        }
        if (item.getType() == Material.DISPENSER || item.getType() == Material.ENCHANTING_TABLE) {
            if (!RebarItem.isRebarItem(item)) return;
            if (!stations.active("ancient-altar") || !isolation.admits(event.getPlayer())
                    || event.getPlayer().getGameMode() != GameMode.SURVIVAL) event.setCancelled(true);
            else altar.onPlace(event);
        }
        if (heads.stream().anyMatch(item::isSimilar) || EnergyHardwarePlacementGuard.isDormantHardware(item))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drop(BlockDropItemEvent event) {
        if (gate.matches(event.getBlock().getWorld())) altar.onDrop(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void brew(BrewEvent event) {
        if (gate.matches(event.getBlock().getWorld())) juicer.onBrew(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dispense(BlockDispenseEvent event) {
        if (gate.matches(event.getBlock().getWorld())) {
            cream.onDispense(event);
            altar.onDispense(event);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(InventoryMoveItemEvent event) {
        if (event.getSource().getType() != InventoryType.DISPENSER
                && event.getDestination().getType() != InventoryType.DISPENSER) return;
        var location = event.getInitiator().getLocation();
        if (location != null && gate.matches(location.getWorld())) altar.onInventoryMove(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void launch(com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent event) {
        if (gate.matches(event.getPlayer().getWorld())) cream.onLaunch(event);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) { clicks.remove(event.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void use(PlayerInteractEvent event) {
        if (busy || stopped || !Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != EquipmentSlot.HAND
                || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Block top = event.getClickedBlock();
        if (top == null || !gate.policy.id().equals(top.getWorld().getUID())) return;
        cream.onInteract(event);
        if (event.useItemInHand() == Event.Result.DENY) return;
        var player = event.getPlayer();
        if (!player.isSneaking() || player.getGameMode() != GameMode.SURVIVAL
                || player.getWorld() != top.getWorld() || top.getY() <= top.getWorld().getMinHeight()) return;
        var type = top.getType();
        if (event.hasItem()) {
            if (type != Material.STONECUTTER && type != Material.ENCHANTING_TABLE
                    && !Tag.WOODEN_TRAPDOORS.isTagged(type)) return;
        } else if (type != Material.CRAFTING_TABLE && type != Material.BLAST_FURNACE
                && type != Material.COAL_BLOCK && type != Material.CAULDRON && type != Material.ANVIL
                && !type.name().endsWith("_FENCE")) return;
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
        busy = true;
        try {
            if (event.hasItem()) {
                Enum<?> result;
                if (type == Material.STONECUTTER && stations.active("table-saw")
                        && player.hasPermission("slimeworks.tablesaw.use") && TableSawListener.hasStructure(top)) {
                    event.setCancelled(true);
                    result = saw.cut(top, player.getInventory(), event.getItem());
                } else if (type == Material.ENCHANTING_TABLE && stations.active("ancient-altar")
                        && player.hasPermission("slimeworks.ancientaltar.use") && AncientAltarSupport.isAltar(top.getState())) {
                    event.setCancelled(true);
                    result = altar.ritual(top, player.getInventory(), event.getItem());
                } else if (stations.active("panning-machine") && player.hasPermission("slimeworks.panning.use")
                        && PanningMachineListener.hasStructure(top)) {
                    event.setCancelled(true);
                    result = panning.pan(top, player.getInventory(), event.getItem());
                } else return;
                if (result == TableSawListener.Status.COMMIT_FAILED || result == AncientAltarSupport.Status.COMMIT_FAILED
                        || result == HeldMaterialProcessor.Status.COMMIT_FAILED) stopped = true;
                player.sendMessage("[Slimeworks] " + result);
                return;
            }
            var job = resolve(top);
            if (job == null || !player.hasPermission("slimeworks." + job.permission())
                    || !usable(job.dispenser())) return;
            event.setCancelled(true);
            if (type == Material.COAL_BLOCK) {
                player.sendMessage("[Slimeworks] " + generators.toggle(player, top));
                return;
            }
            var result = job.execute().get();
            if (result == SingleInputMachine.Status.COMMIT_FAILED || result == EnhancedCraftingListener.Outcome.COMMIT_FAILED)
                stopped = true;
            String cost = type == Material.BLAST_FURNACE && result == SingleInputMachine.Status.CRAFTED
                    ? " | 1 coal → 10 SW-EU → 2 smelts" : "";
            player.sendMessage("[Slimeworks] " + result + cost);
        } catch (RuntimeException ex) {
            stopped = true;
            logger.log(java.util.logging.Level.SEVERE, "Staging stopped at " + top.getLocation(), ex);
        } finally {
            busy = false;
        }
    }

    private record Job(Block dispenser, String permission, java.util.function.Supplier<Enum<?>> execute) {}

    private Job resolve(Block top) {
        Block down = top.getRelative(BlockFace.DOWN);
        switch (top.getType()) {
            case COAL_BLOCK:
                return stations.active("automatic-generators")
                        ? new Job(down, "coexistence.play", null) : null;
            case BLAST_FURNACE:
                return stations.furnace() ? new Job(down, "coexistence.play", () -> smelt(down)) : null;
            case CRAFTING_TABLE:
                if (down.getType() == Material.DISPENSER)
                    return stations.table() ? new Job(down, "craft.use", () -> table.craftIsolated(top)) : null;
                Block side = EnhancedCraftingListener.findMagicDispenser(top);
                return side != null && stations.active("magic-workbench")
                        ? new Job(side, "magicworkbench.use", () -> table.craftMagic(top)) : null;
            case ANVIL:
                return stations.active("armor-forge") && EnhancedCraftingListener.hasArmorForgeStructure(top)
                        ? new Job(down, "armorforge.use", () -> table.forge(top)) : null;
            case CAULDRON:
                return stations.active("pressure-chamber") && PressureChamberListener.hasStructure(top)
                        ? new Job(top.getRelative(BlockFace.UP, 2), "pressure.use", () -> pressure.press(top)) : null;
            case NETHER_BRICK_FENCE:
                boolean compress = CompressorListener.hasStructure(top);
                boolean crush = OreCrusherListener.hasStructure(top);
                boolean smelt = SmelteryListener.hasStructure(top);
                boolean juice = JuicerListener.hasStructure(top);
                if ((compress ? 1 : 0) + (crush ? 1 : 0) + (smelt ? 1 : 0) + (juice ? 1 : 0) != 1) return null;
                if (compress && stations.compressor()) return new Job(down, "compressor.use", () -> compressor.compress(top));
                if (crush && stations.active("ore-crusher")) return new Job(down, "crusher.use", () -> crusher.crush(top));
                if (smelt && stations.active("smeltery")) return new Job(down, "smeltery.use", () -> smeltery.smelt(top));
                if (juice && stations.active("juicer")) return new Job(down, "juicer.use", () -> juicer.juice(top));
                return null;
            default:
                if (stations.active("ore-washer") && OreWasherListener.hasStructure(top))
                    return new Job(top.getRelative(BlockFace.UP), "washer.use", () -> washer.wash(top));
                if (stations.active("grind-stone") && GrindStoneListener.hasStructure(top))
                    return new Job(down, "grindstone.use", () -> grind.grind(top));
                return null;
        }
    }

    static boolean usable(Block block) {
        return SingleInputMachine.available(block) && block.getType() == Material.DISPENSER
                && block.getState() instanceof Dispenser dispenser && dispenser.getLootTable() == null
                && !dispenser.isLocked() && dispenser.customName() == null
                && dispenser.getPersistentDataContainer().isEmpty() && dispenser.getInventory().getViewers().isEmpty()
                && PoweredMachineLifecycleGuard.permitsManualDispenser(block);
    }

    boolean stopped() { return stopped; }

    boolean enabled(CoexistenceGrid.Part part, org.bukkit.entity.Player player) {
        String permission = switch (part) {
            case COMPRESSOR -> "compressor";
            case PRESS -> "pressure";
            case SAW -> "tablesaw";
            case WASHER -> "washer";
            case GRINDER -> "grindstone";
            case CRUSHER -> "crusher";
            case SMELTERY -> "smeltery";
            case JUICER -> "juicer";
            case PANNING -> "panning";
            default -> null;
        };
        if (permission != null && !player.hasPermission("slimeworks." + permission + ".use")) return false;
        return switch (part) {
            case LOAD -> stations.furnace();
            case COMPRESSOR -> stations.compressor();
            case PRESS -> stations.active("pressure-chamber");
            case SAW -> stations.active("table-saw");
            case WASHER -> stations.active("ore-washer");
            case GRINDER -> stations.active("grind-stone");
            case CRUSHER -> stations.active("ore-crusher");
            case SMELTERY -> stations.active("smeltery");
            case JUICER -> stations.active("juicer");
            case PANNING -> stations.active("panning-machine");
            default -> false;
        };
    }

    boolean automatic(Block bottom, CoexistenceGrid grid) {
        int loads = grid.loads();
        if (stopped || busy || loads < 1 || loads > CoexistenceGrid.MAX_LOADS) return false;
        busy = true;
        try {
            var status = workshop.run(bottom, grid, stations.active("capacitors"));
            if (status == SingleInputMachine.Status.COMMIT_FAILED) stopped = true;
            return status == SingleInputMachine.Status.CRAFTED || status == SingleInputMachine.Status.OUTPUT_BLOCKED
                    || status == SingleInputMachine.Status.INPUT_MISSING;
        } catch (RuntimeException ex) {
            stopped = true;
            throw ex;
        } finally {
            busy = false;
        }
    }

    private SingleInputMachine.Status smelt(Block bottom) {
        if (!CoexistencePower.funded(bottom.getWorld().getUID(), bottom.getX(), bottom.getY(), bottom.getZ(),
                ElectricFurnace.COAL_UNITS)) return SingleInputMachine.Status.INVALID_INVENTORY;
        return exchange(bottom, 1);
    }

    private SingleInputMachine.Status exchange(Block bottom, int loads) {
        int quantity = loads * CoexistencePower.BATCH;
        var coal = new SingleInputMachine.Requirement(ItemStack.of(Material.COAL)::isSimilar, loads);
        for (var input : List.of(Material.SAND, Material.COBBLESTONE)) {
            var material = new SingleInputMachine.Requirement(ItemStack.of(input)::isSimilar, quantity);
            var output = input == Material.SAND ? Material.GLASS : Material.STONE;
            var status = SingleInputMachine.processIngredients(bottom, List.of(coal, material),
                    ItemStack.of(output, quantity), null, logger);
            if (status != SingleInputMachine.Status.INPUT_MISSING) return status;
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }
}
