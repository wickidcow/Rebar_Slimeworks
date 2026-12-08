package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;

/**
 * Read-only aiming primitive for the future Storm Staff. No listener, strike,
 * chunk ticket or item registration. Paper primary-thread only.
 */
public final class StormStaffTarget {
    public static final int RANGE = 24;
    // Conservative admission around the entire possible ray, including the
    // intended strike neighborhood. Not a guarantee about lightning effects.
    public static final int CHUNK_MARGIN = 8;
    private static final double WORLD_LIMIT = 29_999_000;

    private StormStaffTarget() {}

    /**
     * Reject unloaded chunks BEFORE calling Paper's potentially loading ray
     * trace. The rectangle is at most 4 by 4 chunks (24 + 2*8 blocks per axis).
     * A later callback must resolve again; no cached target authorization.
     */
    public static Location resolve(Location eye, Vector look) {
        if (!Bukkit.isPrimaryThread() || eye == null || look == null) return null;
        World world = eye.getWorld();
        if (world == null || !finite(eye.getX(), eye.getY(), eye.getZ()) ||
                !finite(look.getX(), look.getY(), look.getZ())) return null;
        double length = look.length();
        if (!Double.isFinite(length) || length < 1e-9) return null;
        Vector direction = look.clone().multiply(1.0 / length);
        Location end = eye.clone().add(direction.clone().multiply(RANGE));
        if (Math.abs(eye.getX()) > WORLD_LIMIT || Math.abs(eye.getZ()) > WORLD_LIMIT ||
                Math.abs(end.getX()) > WORLD_LIMIT || Math.abs(end.getZ()) > WORLD_LIMIT ||
                eye.getY() < world.getMinHeight() || eye.getY() >= world.getMaxHeight() ||
                end.getY() < world.getMinHeight() || end.getY() >= world.getMaxHeight()) return null;
        if (!world.getWorldBorder().isInside(eye) || !world.getWorldBorder().isInside(end)) return null;

        int minX = ((int) Math.floor(Math.min(eye.getX(), end.getX()) - CHUNK_MARGIN)) >> 4;
        int maxX = ((int) Math.floor(Math.max(eye.getX(), end.getX()) + CHUNK_MARGIN)) >> 4;
        int minZ = ((int) Math.floor(Math.min(eye.getZ(), end.getZ()) - CHUNK_MARGIN)) >> 4;
        int maxZ = ((int) Math.floor(Math.max(eye.getZ(), end.getZ()) + CHUNK_MARGIN)) >> 4;
        if (maxX - minX > 3 || maxZ - minZ > 3) return null;
        for (int x = minX; x <= maxX; x++)
            for (int z = minZ; z <= maxZ; z++)
                if (!world.isChunkLoaded(x, z)) return null;

        var hit = world.rayTraceBlocks(eye, direction, RANGE, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlock() == null || hit.getHitBlockFace() == null) return null;
        // Strike just outside the nearest solid face, not through the block.
        // Use the actual collision point for partial-block shapes.
        Vector point = hit.getHitPosition().clone().add(hit.getHitBlockFace().getDirection().multiply(0.01));
        Location target = point.toLocation(world);
        if (!finite(target.getX(), target.getY(), target.getZ()) ||
                target.getY() < world.getMinHeight() || target.getY() >= world.getMaxHeight() ||
                target.distanceSquared(eye) > (RANGE + 0.01) * (RANGE + 0.01) ||
                !world.getWorldBorder().isInside(target)) return null;
        return target;
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }
}
