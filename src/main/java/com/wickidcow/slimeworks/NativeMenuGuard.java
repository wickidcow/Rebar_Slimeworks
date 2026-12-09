package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;

/** One synchronous native menu dispatch at a time on the Paper primary thread. */
final class NativeMenuGuard {
    private static boolean active;

    private NativeMenuGuard() {}

    static boolean tryEnter() {
        if (!Bukkit.isPrimaryThread() || active) return false;
        active = true;
        return true;
    }

    static void leave() {
        active = false;
    }
}
