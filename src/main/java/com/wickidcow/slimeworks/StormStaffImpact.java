package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import java.util.UUID;

/** Immutable conservative admission volume. Not a claim that vanilla lightning is confined to it. */
public record StormStaffImpact(UUID worldId, double x, double y, double z) {
    public static final int MARGIN = 8;
    public double minX() { return x - MARGIN; }
    public double maxX() { return x + MARGIN; }
    public double minY() { return y - MARGIN; }
    public double maxY() { return y + MARGIN; }
    public double minZ() { return z - MARGIN; }
    public double maxZ() { return z + MARGIN; }

    /** No chunk tickets, block/entity queries or mutable locations exposed to providers. */
    public static StormStaffImpact capture(Location center) {
        if (!Bukkit.isPrimaryThread() || center == null || center.getWorld() == null) return null;
        var world = center.getWorld();
        double x = center.getX(), y = center.getY(), z = center.getZ();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) ||
                Math.abs(x) > 29_998_992 || Math.abs(z) > 29_998_992 ||
                y - MARGIN < world.getMinHeight() || y + MARGIN >= world.getMaxHeight()) return null;
        var impact = new StormStaffImpact(world.getUID(), x, y, z);
        var border = world.getWorldBorder();
        for (double cx : new double[]{impact.minX(), impact.maxX()})
            for (double cz : new double[]{impact.minZ(), impact.maxZ()})
                if (!border.isInside(new Location(world, cx, y, cz))) return null;
        int minX = ((int) Math.floor(impact.minX())) >> 4, maxX = ((int) Math.floor(impact.maxX())) >> 4;
        int minZ = ((int) Math.floor(impact.minZ())) >> 4, maxZ = ((int) Math.floor(impact.maxZ())) >> 4;
        for (int cx = minX; cx <= maxX; cx++)
            for (int cz = minZ; cz <= maxZ; cz++)
                if (!world.isChunkLoaded(cx, cz)) return null;
        return impact;
    }
}
