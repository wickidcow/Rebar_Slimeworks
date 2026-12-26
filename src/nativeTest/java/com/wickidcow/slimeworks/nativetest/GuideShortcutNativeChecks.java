package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksGuideCommand;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * A bounded Paper/Rebar command and breadcrumb fixture; no connected client
 * and no attempt to fabricate a genuine InvUI window.
 */
final class GuideShortcutNativeChecks {
    private GuideShortcutNativeChecks() {}

    static void run(JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission(SlimeworksGuideCommand.PERMISSION);
        require(permission != null && permission.getDefault().getValue(false),
                "Player guide shortcut permission missing or denied by default");

        var landing = RebarGuide.getRootPage().getButtons().stream()
                .filter(item -> item instanceof PageButton button &&
                        button.getPage().getKey().equals(new NamespacedKey("slimeworks", "core_addons")))
                .map(item -> ((PageButton) item).getPage())
                .findFirst().orElseThrow(() -> new AssertionError("Missing existing Slimeworks root guide entry"));
        require(SlimeworksGuideCommand.accepts(new String[0]) &&
                SlimeworksGuideCommand.accepts(new String[]{"open_guide"}) &&
                SlimeworksGuideCommand.accepts(new String[]{"OPEN_GUIDE"}) &&
                !SlimeworksGuideCommand.accepts(new String[]{"open_guide", "extra"}) &&
                !SlimeworksGuideCommand.accepts(new String[]{"invalid"}) &&
                !SlimeworksGuideCommand.accepts(null), "Guide command admitted an invalid argument");

        // Exercise the real command registration through Paper; console must
        // refuse GUI opening without creating any Rebar guide history.
        int beforeCount = RebarGuide.getHistory().size();
        require(Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "slimeworks open_guide"),
                "Canonical /slimeworks command was not registered");
        require(beforeCount == RebarGuide.getHistory().size(),
                "Console shortcut changed Rebar player guide history");

        UUID id = UUID.randomUUID();
        var player = proxyPlayer(id, true);
        var denied = proxyPlayer(id, false);
        var command = new SlimeworksGuideCommand(addon, landing);
        require(command.permission().equals(SlimeworksGuideCommand.PERMISSION) &&
                command.suggest(source(player), new String[]{""}).equals(List.of("open_guide")) &&
                command.suggest(source(player), new String[]{"open"}).equals(List.of("open_guide")) &&
                command.suggest(source(player), new String[]{"wrong"}).isEmpty() &&
                command.suggest(source(player), new String[]{"open_guide", "extra"}).isEmpty(),
                "Guide shortcut suggestions or permission changed");

        var history = RebarGuide.getHistory();
        var earlier = history.put(id, new ArrayList<>(List.of(landing)));
        try {
            var previous = history.get(id);
            command.execute(source(denied), new String[]{"open_guide"});
            command.execute(source(player), new String[]{"open_guide", "extra"});
            require(history.get(id) == previous && history.get(id).equals(List.of(landing)),
                    "Denied or malformed shortcut mutated existing Rebar navigation");

            var openings = new AtomicInteger();
            require(!SlimeworksGuideCommand.openWithRootBreadcrumb(player, () -> {
                openings.incrementAndGet();
                return false;
            }) && openings.get() == 1 && history.get(id) == previous,
                    "Failed guide opening did not exactly restore previous navigation");
            try {
                SlimeworksGuideCommand.openWithRootBreadcrumb(player, () -> {
                    throw new IllegalStateException("intentional guide-open fault");
                });
                throw new AssertionError("Injected opening error was swallowed");
            } catch (IllegalStateException expected) {
                require(history.get(id) == previous,
                        "Exception during opening discarded previous Rebar history");
            }

            require(SlimeworksGuideCommand.openWithRootBreadcrumb(player, () -> {
                history.get(id).add(landing); // What Rebar GuidePage.open does on a successful GUI.
                return true;
            }), "Valid guide shortcut breadcrumb rejected");
            require(history.get(id).equals(Arrays.asList(RebarGuide.getRootPage(), landing)),
                    "Direct guide opening must have one real Rebar root and one landing page");
        } finally {
            if (earlier == null) history.remove(id);
            else history.put(id, earlier);
        }
        logger.info("SLIMEWORKS_NATIVE_GUIDE_SHORTCUT_PASS (Paper command, permission, parsing, Back, failed-open rollback)");
    }

    private static CommandSourceStack source(CommandSender sender) {
        return (CommandSourceStack) Proxy.newProxyInstance(CommandSourceStack.class.getClassLoader(),
                new Class<?>[]{CommandSourceStack.class}, (self, method, args) -> switch (method.getName()) {
                    case "getSender" -> sender;
                    case "toString" -> "SlimeworksShortcutSource";
                    default -> throw new AssertionError("Unexpected command source access: " + method.getName());
                });
    }

    private static Player proxyPlayer(UUID id, boolean permitted) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "hasPermission" -> permitted;
                    case "isOnline" -> true;
                    case "isDead" -> false;
                    case "sendMessage" -> null;
                    case "toString" -> "SlimeworksGuideShortcutPlayer";
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> throw new AssertionError("Unexpected player access: " + method.getName());
                });
    }

    private static void require(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }
}
