package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Event-free shortcut into the one existing Rebar Guide entry for Slimeworks.
 * No second guide root, ticking task, world scan or item state is created.
 */
public final class SlimeworksGuideCommand implements BasicCommand {
    public static final String PERMISSION = "slimeworks.guide.open";

    private final JavaPlugin plugin;
    private final GuidePage landing;

    public SlimeworksGuideCommand(JavaPlugin plugin, GuidePage landing) {
        this.plugin = Objects.requireNonNull(plugin);
        this.landing = Objects.requireNonNull(landing);
    }

    @Override
    public String permission() {
        return PERMISSION;
    }

    /** The root command and the exact historical suggested subcommand work. */
    public static boolean accepts(String[] args) {
        return args != null && (args.length == 0 ||
                args.length == 1 && "open_guide".equalsIgnoreCase(args[0]));
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args == null || args.length == 0) return List.of("open_guide");
        return args.length == 1 &&
                "open_guide".startsWith(args[0].toLowerCase(Locale.ROOT))
                ? List.of("open_guide") : List.of();
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        // A command block, console or "/execute as" context cannot force a
        // player's inventory GUI to open on their behalf.
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only a player can open the Slimeworks guide.",
                    NamedTextColor.YELLOW));
            return;
        }
        // The Brigadier permission also hides this command from unauthorized
        // clients. Recheck here to defend direct and delegated invocations.
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(Component.text("You do not have permission to open Slimeworks.",
                    NamedTextColor.RED));
            return;
        }
        if (!accepts(args)) {
            sender.sendMessage(Component.text("Usage: /slimeworks open_guide (or /sw open_guide)",
                    NamedTextColor.YELLOW));
            return;
        }
        if (!Bukkit.isPrimaryThread() || !plugin.isEnabled() ||
                !player.isOnline() || player.isDead() || !landing.shouldDisplay(player)) {
            sender.sendMessage(Component.text("Slimeworks guide is currently unavailable.",
                    NamedTextColor.YELLOW));
            return;
        }
        if (!openWithRootBreadcrumb(player, () -> landing.open(player) != null)) {
            sender.sendMessage(Component.text("Could not open the Slimeworks guide.",
                    NamedTextColor.RED));
        }
    }

    /**
     * Rebar Guide's normal page open appends only the target page to its
     * shared navigation history. Seed the actual root first, without opening
     * a throwaway root window; Back can then return straight to Rebar.
     *
     * If InvUI refuses to open the target, restore the previous history
     * reference exactly, not a cloned or truncated navigation session.
     * Public solely to allow deterministic disposable-server regression tests.
     */
    public static boolean openWithRootBreadcrumb(Player player, BooleanSupplier open) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(open);
        if (!Bukkit.isPrimaryThread()) return false;
        var history = RebarGuide.getHistory();
        var id = player.getUniqueId();
        var previous = history.put(id, new ArrayList<>(List.of(RebarGuide.getRootPage())));
        boolean succeeded = false;
        try {
            succeeded = open.getAsBoolean();
            return succeeded;
        } finally {
            if (!succeeded) {
                if (previous == null) history.remove(id);
                else history.put(id, previous);
            }
        }
    }
}
