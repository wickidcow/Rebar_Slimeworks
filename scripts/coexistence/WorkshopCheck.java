package check;

import com.wickidcow.slimeworks.SlimeworksItems;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.ExplosionResult;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Hopper;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Test plugin only. The controller owns the sacrificial server process and its directory. */
public final class WorkshopCheck extends JavaPlugin implements Listener {
    private World lab, control;
    private Player player;
    private Inventory source;
    private String phase;
    private int attempts;
    private String blastSource;
    private Inventory controlTray;
    private int controlMoves, deniedPulls, deniedPushes;

    @Override public void onEnable() {
        phase = System.getProperty("sw.fixture");
        check(phase != null && Bukkit.getPort() == 25887 && "127.0.0.1".equals(Bukkit.getIp())
                && !Bukkit.getOnlineMode() && Bukkit.hasWhitelist(), "private fixture required");
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("FIXTURE FAILED " + reason);
    }

    private void later(int ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(this, action, ticks);
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        player = event.getPlayer();
        check(player.getName().equals("SWLabPlayer") && Bukkit.getOnlinePlayers().size() == 1, "test player");
        lab = Bukkit.getWorld("slimeworks");
        control = Bukkit.getWorld("slimeworks_nether");
        for (String permission : new String[]{"slimeworks.coexistence.play", "multiverse.access.slimeworks",
                "multiverse.access.slimeworks_nether"}) player.addAttachment(this, permission, true);
        player.setInvulnerable(true);
        later(32, this::start);
    }

    private void warp(World world, double x) {
        world.getBlockAt((int) x, 109, 8).setType(Material.STONE, false);
        for (int y = 110; y <= 112; y++) world.getBlockAt((int) x, y, 8).setType(Material.AIR, false);
        check(player.teleport(new Location(world, x, 110, 8.5)), "warp " + world);
    }

    private ItemStack helmet(Material marker) {
        return ItemStack.of(marker == Material.GOLD_INGOT ? Material.GOLDEN_HELMET : Material.DIAMOND_HELMET);
    }

    private void mark(Material marker) {
        player.getInventory().setItem(4, ItemStack.of(marker, 7));
        player.getInventory().setHelmet(helmet(marker));
        player.getInventory().setItemInOffHand(ItemStack.of(marker, 2));
        player.getEnderChest().setItem(7, ItemStack.of(marker, 5));
    }

    private void verify(Material marker) {
        boolean gold = marker == Material.GOLD_INGOT;
        Material foreign = gold ? Material.DIAMOND : Material.GOLD_INGOT;
        var bag = player.getInventory();
        check(player.getWorld() == (gold ? lab : control) && ItemStack.of(marker, 7).equals(bag.getItem(4))
                && ItemStack.of(marker, 2).equals(bag.getItemInOffHand()) && helmet(marker).equals(bag.getHelmet())
                && ItemStack.of(marker, 5).equals(player.getEnderChest().getItem(7))
                && !bag.contains(foreign) && !player.getEnderChest().contains(foreign), "profile " + marker);
        getLogger().info("Profile verified " + marker);
    }

    private void start() {
        lab.getChunkAt(0, 0);
        lab.getChunkAt(1, 0);
        var block = lab.getBlockAt(15, 108, 8);
        if (phase.equals("machine")) {
            check(player.getWorld() == control, "start outside the test world");
            mark(Material.DIAMOND);
            player.getInventory().setHeldItemSlot(6);
            block.setType(Material.DISPENSER, false);
            source = ((Dispenser) block.getState()).getInventory();
            source.clear();
            lab.getBlockAt(15, 109, 8).setType(Material.COAL_BLOCK, false);
            lab.getBlockAt(16, 109, 8).setType(Material.WAXED_COPPER_BLOCK, false);
            lab.getBlockAt(17, 109, 8).setType(Material.BLAST_FURNACE, false);
            var items = new SlimeworksItems((JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks"));
            source.setItem(0, ItemStack.of(Material.COAL, 4));
            source.setItem(8, items.smallCapacitor());
            warp(lab, 13.5);
            later(25, () -> {
                check(!player.getInventory().contains(Material.DIAMOND), "leak before mark");
                mark(Material.GOLD_INGOT);
                warp(control, 10.5);
                later(25, this::activate);
            });
            return;
        }
        source = ((Dispenser) block.getState()).getInventory();
        conserved();
        var snapshot = Arrays.stream(source.getContents()).map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new);
        later(40, () -> {
            conserved();
            check(Arrays.equals(snapshot, source.getContents()), "replay on restart");
            check(player.getInventory().getItem(7) == null && player.getItemOnCursor().isEmpty(),
                    "unexpected player capacitor after restart");
            if (phase.equals("player") || phase.equals("world") || phase.equals("flush")) {
                if (phase.equals("flush")) attemptTransfer(snapshot);
                else checkHopper(snapshot, () -> attemptTransfer(snapshot));
            } else if (phase.equals("travel")) crashOnExit();
            else if (phase.equals("reverse")) {
                verify(Material.GOLD_INGOT);
                warp(control, 10.5);
                later(25, () -> {
                    verify(Material.DIAMOND);
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "save-all flush");
                    warp(lab, 13.5);
                    getLogger().info("CRASH-LAB reverse");
                });
            } else verifyRoundTrip();
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void click(InventoryClickEvent event) {
        check(event.getWhoClicked() == player && event.getRawSlot() == 8 && event.getHotbarButton() == 7
                && event.getView().getTopInventory().equals(source), "wrong transfer");
        attempts++;
        check(event.isCancelled(), "charged capacitor swap accepted");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void move(InventoryMoveItemEvent event) {
        if (controlTray != null && controlTray.equals(event.getSource())) controlMoves++;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void lookup(HopperInventorySearchEvent event) {
        if (lab == null || event.getInventory() != null) return;
        Block target = event.getSearchBlock();
        if (target.getX() != 15 || target.getY() != 108 || target.getZ() != 8 || target.getWorld() != lab) return;
        if (event.getContainerType() == HopperInventorySearchEvent.ContainerType.SOURCE) deniedPulls++;
        else deniedPushes++;
    }

    private Inventory hopper(Block block, BlockFace facing) {
        var data = (org.bukkit.block.data.type.Hopper) Material.HOPPER.createBlockData();
        data.setFacing(facing);
        block.setBlockData(data, false);
        var inventory = ((Hopper) block.getState()).getInventory();
        check(inventory.isEmpty(), "hopper setup");
        return inventory;
    }

    private Inventory tray(int x, int z) {
        var block = lab.getBlockAt(x, 108, z);
        block.setType(Material.DISPENSER, false);
        var inventory = ((Dispenser) block.getState()).getInventory();
        check(inventory.isEmpty(), "dispenser setup");
        return inventory;
    }

    private static boolean only(Inventory inventory, int slot, ItemStack item) {
        var expected = new ItemStack[inventory.getSize()];
        expected[slot] = item;
        return Arrays.equals(expected, inventory.getContents());
    }

    private void checkHopper(ItemStack[] snapshot, Runnable next) {
        boolean suppressed = phase.equals("world");
        int z = suppressed ? 10 : 8;
        controlTray = tray(12, z);
        var receiver = hopper(lab.getBlockAt(12, 107, z), BlockFace.DOWN);
        var plain = ItemStack.of(Material.PLAYER_HEAD);
        controlTray.setItem(0, plain.clone());

        var malformed = plain.clone();
        malformed.editPersistentDataContainer(p -> p.set(new NamespacedKey("slimeworks", "grid_charge_v1"),
                PersistentDataType.STRING, "invalid"));
        var marked = tray(11, z);
        var sink = hopper(lab.getBlockAt(11, 107, z), BlockFace.DOWN);
        marked.setItem(8, malformed.clone());
        var empty = tray(10, z);
        var sender = hopper(lab.getBlockAt(10, 109, z), BlockFace.DOWN);
        sender.setItem(0, malformed.clone());

        var below = lab.getBlockAt(15, 107, 8);
        var across = lab.getBlockAt(16, 108, 8);
        var pull = hopper(below, BlockFace.DOWN);
        var push = hopper(across, BlockFace.WEST);
        var stone = ItemStack.of(Material.STONE);
        push.setItem(0, stone.clone());
        deniedPushes = deniedPulls = 0;
        later(40, () -> {
            check(controlTray.isEmpty() && only(receiver, 0, plain)
                    && controlMoves == (suppressed ? 0 : 1), "hopper control or Paper setting");
            check(only(marked, 8, malformed) && sink.isEmpty()
                    && only(sender, 0, malformed) && empty.isEmpty(), "malformed charge moved");
            check(deniedPulls > 0 && deniedPushes > 0 && pull.isEmpty() && only(push, 0, stone)
                    && Arrays.equals(snapshot, source.getContents()), "charged stock exposed to hopper");
            getLogger().info("HOPPER PASS controlMoves=" + controlMoves + " pulls=" + deniedPulls
                    + " pushes=" + deniedPushes);
            controlTray = null;
            if (suppressed) reloadHoppers(snapshot, next);
            else finishHoppers(next);
        });
    }

    private void reloadHoppers(ItemStack[] snapshot, Runnable next) {
        // Move the sole player away without requesting an unload or adding tickets.
        source = null;
        warp(lab, 208.5);
        later(300, () -> {
            check(!lab.isChunkLoaded(0, 0) && !lab.isChunkLoaded(1, 0), "hopper chunks still resident");
            deniedPushes = deniedPulls = 0;
            warp(lab, 14.5);
            later(40, () -> {
                check(lab.isChunkLoaded(0, 0) && lab.isChunkLoaded(1, 0), "player did not reload network");
                source = ((Dispenser) lab.getBlockAt(15, 108, 8).getState()).getInventory();
                var pull = ((Hopper) lab.getBlockAt(15, 107, 8).getState()).getInventory();
                var push = ((Hopper) lab.getBlockAt(16, 108, 8).getState()).getInventory();
                check(deniedPulls > 0 && deniedPushes > 0 && pull.isEmpty()
                        && only(push, 0, ItemStack.of(Material.STONE))
                        && Arrays.equals(snapshot, source.getContents()), "hopper stock changed after reload");
                getLogger().info("HOPPER RELOAD PASS pulls=" + deniedPulls + " pushes=" + deniedPushes);
                finishHoppers(next);
            });
        });
    }

    private void finishHoppers(Runnable next) {
        var across = lab.getBlockAt(16, 108, 8);
        ((Hopper) across.getState()).getInventory().clear();
        across.setType(Material.AIR, false);
        lab.getBlockAt(15, 107, 8).setType(Material.AIR, false);
        next.run();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void blockBlast(BlockExplodeEvent event) {
        observeBlast("block", event.blockList());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void entityBlast(EntityExplodeEvent event) {
        observeBlast("entity", event.blockList());
    }

    private void observeBlast(String kind, List<Block> targets) {
        if (lab != null && targets.contains(lab.getBlockAt(15, 108, 8))) blastSource = kind;
    }

    // Synthetic event boundaries only. The live world blasts below must
    // independently include the real charged dispenser in their target lists.
    private void checkBlastBounds(Block carrier, Block ordinary) {
        var blocks = new ArrayList<>(Collections.nCopies(4096, ordinary));
        blocks.set(0, carrier);
        var limit = new BlockExplodeEvent(ordinary, ordinary.getState(), blocks, 1, ExplosionResult.DESTROY);
        check(limit.callEvent() && blocks.size() == 4095 && !blocks.contains(carrier), "blast bound");
        blocks.add(carrier);
        blocks.add(ordinary);
        var large = new BlockExplodeEvent(ordinary, ordinary.getState(), blocks, 1, ExplosionResult.DESTROY);
        check(!large.callEvent() && blocks.size() == 4097, "oversized blast");
        var dense = new ArrayList<>(Collections.nCopies(65, carrier));
        var many = new EntityExplodeEvent(player, carrier.getLocation(), dense, 1, ExplosionResult.DESTROY);
        check(!many.callEvent() && dense.size() == 65, "too many dispenser checks");
        var remote = lab.getBlockAt(-16001, 108, 8);
        check(!lab.isChunkLoaded(-1001, 0), "test chunk already loaded");
        var absent = new ArrayList<>(List.of(carrier, remote));
        var unloaded = new EntityExplodeEvent(player, carrier.getLocation(), absent, 1, ExplosionResult.DESTROY);
        check(!unloaded.callEvent() && absent.size() == 2 && !lab.isChunkLoaded(-1001, 0), "unloaded blast");
        getLogger().info("BLAST BOUNDS PASS");
    }

    private void checkBlast(ItemStack[] snapshot, boolean entity) {
        var carrier = lab.getBlockAt(15, 108, 8);
        var controlBlock = lab.getBlockAt(16, 108, 8);
        controlBlock.setType(Material.GLASS, false);
        if (!entity) checkBlastBounds(carrier, controlBlock);
        blastSource = null;
        warp(lab, 4.5);
        check(lab.createExplosion(carrier.getLocation().add(0.5, 0.5, 0.5), 4.0f,
                false, true, entity ? player : null), "explosion cancelled");
        check((entity ? "entity" : "block").equals(blastSource), "carrier missing from blast " + blastSource);
        check(controlBlock.getType().isAir(), "ordinary block protected");
        check(carrier.getState() instanceof Dispenser saved
                && Arrays.equals(snapshot, saved.getInventory().getContents()), "blast lost charged stock");
        warp(lab, 14.5);
        getLogger().info("BLAST PASS " + blastSource);
    }

    private void attemptTransfer(ItemStack[] snapshot) {
        verify(Material.GOLD_INGOT);
        check(charge() > 0, "expected residual charge");
        lab.getBlockAt(16, 109, 8).setType(Material.AIR, false);
        player.openInventory(source);
        later(15, () -> {
            check(attempts == 1 && Arrays.equals(snapshot, source.getContents())
                    && player.getInventory().getItem(7) == null && player.getItemOnCursor().isEmpty(),
                    "swap changed ownership or never arrived");
            player.closeInventory();
            if (phase.equals("world") || phase.equals("flush")) checkBlast(snapshot, phase.equals("flush"));
            switch (phase) {
                case "player" -> player.saveData();
                case "world" -> lab.save();
                case "flush" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "save-all flush");
                default -> throw new AssertionError(phase);
            }
            getLogger().info("SWAP BLOCKED " + phase + " averageMSPT=" + Bukkit.getAverageTickTime());
            getLogger().info("CRASH-LAB " + phase);
        });
    }

    private void activate() {
        verify(Material.DIAMOND);
        warp(lab, 14.5); // Client sends sneak and use-on-block over the network.
        later(28, () -> verify(Material.GOLD_INGOT));
        later(112, () -> {
            check(!source.contains(Material.COAL) && charge() == 40, "capacitor fill");
            source.setItem(0, ItemStack.of(Material.SAND, 8));
            for (int i = 1; i < 8; i++) source.setItem(i, ItemStack.of(Material.STONE, 64));
            var full = Arrays.stream(source.getContents()).map(ItemStack::clone).toArray(ItemStack[]::new);
            later(24, () -> {
                check(Arrays.equals(full, source.getContents()), "blocked output");
                for (int i = 1; i < 8; i++) source.clear(i);
                later(25, this::checkpoint);
            });
        });
    }

    private void checkpoint() {
        conserved();
        int saved = charge();
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "save-all flush");
        later(21, () -> {
            conserved();
            check(charge() < saved, "no work after checkpoint");
            getLogger().info("CRASH-LAB machine");
        });
    }

    private void crashOnExit() {
        verify(Material.GOLD_INGOT);
        var key = new NamespacedKey("slimeworks", "coexistence_arrival_v1");
        var data = player.getPersistentDataContainer();
        var type = PersistentDataType.STRING;
        String saved = data.get(key, type);
        check(saved != null, "missing receipt");
        data.set(key, type, saved + "-changed");
        check(!player.teleport(new Location(control, 10.5, 110, 8.5)), "accepted changed group");
        data.set(key, type, saved);
        verify(Material.GOLD_INGOT);
        warp(control, 10.5);
        getLogger().info("CRASH-LAB travel");
    }

    private void verifyRoundTrip() {
        boolean inside = player.getWorld() == lab;
        verify(inside ? Material.GOLD_INGOT : Material.DIAMOND);
        warp(inside ? control : lab, inside ? 10.5 : 13.5);
        later(25, () -> {
            verify(inside ? Material.DIAMOND : Material.GOLD_INGOT);
            warp(inside ? lab : control, inside ? 13.5 : 10.5);
            later(25, () -> {
                verify(inside ? Material.GOLD_INGOT : Material.DIAMOND);
                getLogger().info("RECOVER PASS");
                Bukkit.shutdown();
            });
        });
    }

    private int charge() {
        var cap = source.getItem(8);
        check(cap != null && cap.getAmount() == 1 && cap.getType() == Material.PLAYER_HEAD, "capacitor");
        return cap.getPersistentDataContainer().getOrDefault(new NamespacedKey("slimeworks", "grid_charge_v1"),
                PersistentDataType.INTEGER, 0);
    }

    private void conserved() {
        int sand = 0, glass = 0;
        for (int i = 0; i < 8; i++) {
            var stack = source.getItem(i);
            if (stack == null) continue;
            if (stack.isSimilar(ItemStack.of(Material.GLASS))) glass += stack.getAmount();
            else if (stack.isSimilar(ItemStack.of(Material.SAND))) sand += stack.getAmount();
            else throw new AssertionError("unexpected item " + stack);
        }
        int units = charge();
        check(glass >= 2 && glass % 2 == 0 && glass + sand == 8 && units + 5 * glass == 40, "checkpoint");
        getLogger().info("Conserved sand=" + sand + " glass=" + glass + " SW-EU=" + units);
    }
}
