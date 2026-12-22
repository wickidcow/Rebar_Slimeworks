package check;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.wickidcow.slimeworks.SlimeworksItems;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Only compiled by the disposable two-client controller. Never package in Slimeworks. */
public final class WorkshopCheck extends JavaPlugin implements Listener {
    private final Player[] users = new Player[2];
    private final Set<Player> attempts = new HashSet<>();
    private final double[] durations = new double[960];
    private int samples = -1, searches;
    private long started;
    private World world, control;
    private String phase;
    private Inventory source;
    private Object generators;
    private Handoff handoff;
    private boolean held;
    private final boolean capacitor = Boolean.getBoolean("sw.capacitor");
    private java.lang.reflect.Method toggle;

    @Override public void onEnable() {
        phase = System.getProperty("sw.fixture");
        check(phase != null && Bukkit.getPort() == 25887 && "127.0.0.1".equals(Bukkit.getIp())
                && !Bukkit.getOnlineMode() && Bukkit.hasWhitelist(), "fixture only");
        Bukkit.getPluginManager().registerEvents(this, this);
        handoff = new Handoff(this, false);
    }

    private void later(int ticks, Runnable job) {
        Bukkit.getScheduler().runTaskLater(this, job, ticks);
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError("FIXTURE FAILED " + why);
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        int id = switch (player.getName()) {
            case "SWLabPlayer" -> 0;
            case "SWLabPeer" -> 1;
            default -> throw new AssertionError("foreign player");
        };
        check(users[id] == null, "rejoin");
        users[id] = player;
        for (String perm : new String[]{"slimeworks.coexistence.play","multiverse.access.slimeworks",
                "multiverse.access.slimeworks_nether"}) player.addAttachment(this, perm, true);
        player.setInvulnerable(true);
        if (users[0] != null && users[1] != null) later(40, this::start);
    }

    private boolean reviewing() {
        return phase.equals("reconcile") || phase.equals("verify");
    }

    private void profiles(boolean mark, boolean inside) {
        for (int i = 0; i < users.length; i++) {
            var p = users[i];
            check(p.isOnline() && p.getWorld() == (inside ? world : control), "world " + i);
            var bag = p.getInventory();
            var item = ItemStack.of(inside ? Material.GOLD_INGOT : Material.DIAMOND, i + 3);
            var helmet = ItemStack.of(inside ? Material.GOLDEN_HELMET : Material.DIAMOND_HELMET);
            check(!bag.contains(inside ? Material.DIAMOND : Material.GOLD_INGOT), "foreign marker");
            if (mark) {
                bag.setItem(4, item.clone());
                bag.setHelmet(helmet.clone());
                bag.setItemInOffHand(item.asQuantity(i + 1));
                p.getEnderChest().setItem(7, item.asQuantity(i + 5));
            }
            var cargo = inside && reviewing() && held && i == 1 ? cargo() : null;
            check(java.util.Objects.equals(bag.getItem(7), cargo)
                    && count(bag, Material.GLASS) == (cargo == null || capacitor ? 0 : 8), "output destination " + i);
            check(item.equals(bag.getItem(4)) && helmet.equals(bag.getHelmet())
                    && item.asQuantity(i + 1).equals(bag.getItemInOffHand())
                    && item.asQuantity(i + 5).equals(p.getEnderChest().getItem(7))
                    && p.getItemOnCursor().isEmpty(), "profile " + i);
        }
    }

    private void warp(World target) {
        for (int i = 0; i < users.length; i++) {
            int x = 14 + 2 * i;
            target.getBlockAt(x,109,9).setType(Material.STONE, false);
            for (int y = 110; y <= 112; y++) target.getBlockAt(x,y,9).setType(Material.AIR, false);
            check(users[i].teleport(new Location(target,x + 0.5,110,9.5)), "teleport");
        }
    }

    private void start() {
        world = Bukkit.getWorld("slimeworks");
        control = Bukkit.getWorld("slimeworks_nether");
        if (phase.equals("load")) {
            profiles(true, false);
            warp(world);
            later(30, this::setup);
            return;
        }
        if (reviewing()) {
            handoff.restore(() -> {
                handoff.requireCut(users[1], phase.equals("verify"));
                handoff.recover(users[1], result -> {
                    held = result;
                    continueStart();
                });
            });
            return;
        }
        continueStart();
    }

    private void continueStart() {
        if (reviewing()) {
            check(held == (!"world".equals(System.getProperty("sw.save")) != Boolean.getBoolean("sw.deposit")),
                    "wrong persisted owner");
            int bag = count(users[1].getInventory(), Material.GLASS);
            int tray = count(inventory(15,108,8), Material.GLASS);
            getLogger().info("Recovered glass player=" + bag + " dispenser=" + tray);
            check(bag + tray == 8, "split save changed total output");
        }
        profiles(false, true);
        source = inventory(15,108,8);
        if (reviewing()) verifySettlement();
        else verifySource();
        if (phase.equals("withdraw")) {
            warp(control);
            later(30, () -> {
                profiles(false, false);
                warp(world);
                later(30, this::withdraw);
            });
            return;
        }
        if (reviewing()) {
            verifyLoad();
            if (phase.equals("reconcile")) {
                // Prove the corrected dispenser survives independently of another player save.
                world.save();
                later(10, () -> getLogger().info("CRASH-LAB reconcile"));
                return;
            }
            warp(control);
            later(30, () -> {
                profiles(false, false);
                warp(world);
                later(30, () -> {
                    profiles(false, true);
                    verifySettlement();
                    getLogger().info("RECOVER PASS");
                    Bukkit.shutdown();
                });
            });
            return;
        }
        for (Player user : users) user.openInventory(source);
        later(24, this::save);
    }

    private Inventory inventory(int x, int y, int z) {
        return ((Dispenser) world.getBlockAt(x,y,z).getState()).getInventory();
    }

    private String arm(Player user, Block top) {
        try {
            return (String) toggle.invoke(generators, user, top);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private JavaPlugin findGenerators() {
        var plugin = (JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks");
        for (var registration : HandlerList.getRegisteredListeners(plugin)) {
            var listener = registration.getListener();
            if (listener.getClass().getSimpleName().equals("CoexistenceGenerators")) generators = listener;
        }
        check(generators != null, "generator listener");
        try {
            toggle = generators.getClass().getDeclaredMethod("toggle", Player.class, Block.class);
            toggle.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
        return plugin;
    }

    private void setup() {
        profiles(true, true);
        var plugin = findGenerators();
        world.getBlockAt(15,108,8).setType(Material.DISPENSER, false);
        source = inventory(15,108,8);
        source.setItem(8, new SlimeworksItems(plugin).smallCapacitor());
        source.setItem(0, ItemStack.of(Material.COAL,4));
        world.getBlockAt(15,109,8).setType(Material.COAL_BLOCK, false);
        world.getBlockAt(16,109,8).setType(Material.WAXED_COPPER_BLOCK, false);
        world.getBlockAt(17,109,8).setType(Material.BLAST_FURNACE, false);
        var top = world.getBlockAt(15,109,8);
        check(arm(users[0], top).contains("started"), "prime");
        later(96, () -> {
            check(!source.contains(Material.COAL), "charging");
            source.setItem(0, ItemStack.of(Material.SAND,8));
            later(14, () -> {
                check(arm(users[0], top).contains("stopped"), "stop");
                verifySource();
                buildLoad();
            });
        });
    }

    private ItemStack emptyCapacitor() {
        return new SlimeworksItems((JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks")).smallCapacitor();
    }

    private ItemStack cargo() {
        return capacitor ? emptyCapacitor() : ItemStack.of(Material.GLASS, 8);
    }

    private void verifySettlement() {
        var expected = new ItemStack[9];
        if (!held || !capacitor) expected[8] = emptyCapacitor();
        if (!held || capacitor) expected[1] = ItemStack.of(Material.GLASS, 8);
        check(Arrays.equals(expected, source.getContents()), "unexpected stock after transfer");
        check(java.util.Objects.equals(users[1].getInventory().getItem(7), held ? cargo() : null), "recipient stock");
    }

    private void withdraw() {
        profiles(false, true);
        findGenerators();
        source = inventory(15,108,8);
        var top = world.getBlockAt(15,109,8);
        check(arm(users[1], top).contains("started"), "resume");
        later(75, () -> {
            check(arm(users[1], top).contains("stopped"), "stop after discharge");
            check(ItemStack.of(Material.GLASS, 8).equals(source.getItem(1)), "completed batch");
            handoff.begin(users[1], cargo(), () -> {
                check(attempts.equals(Set.of(users[1])), "no positive transfer");
                held = !Boolean.getBoolean("sw.deposit");
                verifySettlement();
                switch (System.getProperty("sw.save", "both")) {
                    case "player" -> users[1].saveData();
                    case "world" -> world.save();
                    case "both" -> { users[1].saveData(); world.save(); }
                    default -> throw new AssertionError("unknown save order");
                }
                later(10, () -> getLogger().info("CRASH-LAB withdraw"));
            });
        });
    }

    private void verifySource() {
        var cap = source.getItem(8);
        check(ItemStack.of(Material.SAND,6).equals(source.getItem(0))
                && ItemStack.of(Material.GLASS,2).equals(source.getItem(1))
                && cap != null && cap.getAmount() == 1 && cap.getPersistentDataContainer().getOrDefault(
                new NamespacedKey("slimeworks","grid_charge_v1"), PersistentDataType.INTEGER, 0) == 30,
                "shared source");
    }

    private void buildLoad() {
        for (int i = 0; i < 32; i++) {
            int y = 94 + i;
            int z = i % 2 == 0 ? 2 : 5;
            world.getBlockAt(10,y-1,z).setType(Material.DISPENSER, false);
            var v = inventory(10,y-1,z);
            for (int slot = 0; slot < 6; slot++) v.setItem(slot, ItemStack.of(slot < 2 ? Material.COAL : Material.SAND,64));
            world.getBlockAt(10,y,z).setType(Material.COAL_BLOCK, false);
            for (int x = 11; x <= 29; x++) world.getBlockAt(x,y,z).setType(Material.WAXED_COPPER_BLOCK, false);
            for (int x = 16; x < 20; x++) world.getBlockAt(x,y,z+1).setType(Material.BLAST_FURNACE, false);
            for (int x = 2; x < 18; x++) {
                world.getBlockAt(x,y * 2 - 100,12).setType(Material.HOPPER, false);
                world.getBlockAt(x,y * 2 - 99,12).setType(Material.DISPENSER, false);
            }
        }
        later(80, () -> {
            samples = 0;
            started = System.nanoTime();
            later(480, this::activate);
        });
    }

    private void activate() {
        report("idle", 480);
        searches = 0;
        for (int i = 0; i < 32; i++) {
            String result = arm(users[i % 2], world.getBlockAt(10,94+i,i%2 == 0 ? 2 : 5));
            check(result.contains("started"), result);
        }
        check(arm(users[1], world.getBlockAt(10,94,2)).contains("another tester"), "peer stop");
        samples = 0;
        started = System.nanoTime();
        later(durations.length, this::measure);
    }

    @EventHandler public void scan(HopperInventorySearchEvent event) {
        if (samples >= 0) searches++;
    }

    @EventHandler public void tick(ServerTickEndEvent event) {
        if (samples >= 0 && samples < durations.length) durations[samples++] = event.getTickDuration();
    }

    private static int count(Inventory v, Material material) {
        return v.all(material).values().stream().mapToInt(ItemStack::getAmount).sum();
    }

    private void verifyLoad() {
        int batches = 0, min = 100, max = 0;
        for (int i = 0; i < 32; i++) {
            var v = inventory(10,93+i,i%2 == 0 ? 2 : 5);
            int glass = count(v, Material.GLASS);
            check(glass > 0 && glass % 8 == 0 && glass + count(v, Material.SAND) == 256
                    && count(v, Material.COAL) * 2 + glass == 256, "conservation " + i);
            batches += glass / 8;
            min = Math.min(min, glass / 8);
            max = Math.max(max, glass / 8);
        }
        check(max - min <= 1 && batches <= durations.length, "budget");
        getLogger().info("Batches=" + batches + " min=" + min + " max=" + max);
    }

    private void report(String label, int ticks) {
        double tps = samples * 1e9 / (System.nanoTime() - started);
        check(samples == ticks && searches >= ticks * 500, "load coverage");
        samples = -1;
        Arrays.sort(durations, 0, ticks);
        getLogger().info(label + " TPS=" + tps + " searches=" + searches + " ms p50=" + durations[ticks/2]
                + " p95=" + durations[(int)Math.ceil(ticks*.95)-1] + " p99=" + durations[(int)Math.ceil(ticks*.99)-1]
                + " max=" + durations[ticks-1] + " slow=" + Arrays.stream(durations,0,ticks).filter(t -> t > 50).count());
    }

    private void measure() {
        report("active", durations.length);
        verifyLoad();
        verifySource();
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"save-all flush");
        getLogger().info("CRASH-LAB load");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void clicked(InventoryClickEvent event) {
        if (!event.getView().getTopInventory().equals(source)) return;
        boolean paid = phase.equals("withdraw");
        check(event.getView().getTopInventory().getViewers().size() == (paid ? 1 : 2), "viewer count");
        int slot = event.getWhoClicked() == users[0] || (paid && capacitor) ? 8 : 1;
        check(event.getRawSlot() == slot && event.getHotbarButton() == 7, "swap");
        check(event.isCancelled() != paid, "unexpected decision on slot " + slot);
        attempts.add((Player) event.getWhoClicked());
    }

    private void save() {
        check(attempts.size() == 2, "missing click");
        for (Player user : users) user.closeInventory();
        verifySource();
        profiles(false, true);
        switch (phase) {
            case "player" -> { for (Player user : users) user.saveData(); }
            case "world" -> world.save();
            case "flush" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"save-all flush");
            default -> throw new AssertionError(phase);
        }
        getLogger().info("CRASH-LAB " + phase);
    }
}
