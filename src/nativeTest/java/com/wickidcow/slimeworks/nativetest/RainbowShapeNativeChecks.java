package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.logging.Logger;

/** Prototype only: compare model geometry with actual collision on pinned Paper. */
final class RainbowShapeNativeChecks {
    private RainbowShapeNativeChecks() {}

    static void run(World world, Logger logger) {
        var block = world.getBlockAt(45, world.getMinHeight() + 85, 45);
        var seen = new HashSet<String>();
        try (var reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                RainbowShapeNativeChecks.class.getResourceAsStream("/rainbow-shape-states.csv")),
                StandardCharsets.UTF_8))) {
            check("kind,half,facing,shape,mask_hex".equals(reader.readLine()), "Invalid manifest header");
            for (String line; (line = reader.readLine()) != null;) {
                String[] state = line.split(",", -1);
                check(state.length == 5 && seen.add(String.join(",", state[0], state[1], state[2], state[3])),
                        "Malformed or repeated shape state: " + line);
                int expected = Integer.parseInt(state[4], 16);
                if (state[0].equals("slab")) {
                    var slab = (Slab) Material.STONE_SLAB.createBlockData();
                    slab.setType(Slab.Type.valueOf(state[1].toUpperCase(Locale.ROOT)));
                    for (boolean waterlogged : new boolean[]{false, true}) {
                        if (waterlogged && slab.getType() == Slab.Type.DOUBLE) continue;
                        slab.setWaterlogged(waterlogged);
                        block.setBlockData(slab, false);
                        verify(block.getCollisionShape().getBoundingBoxes(), expected, line);
                    }
                } else if (state[0].equals("stairs")) {
                    var stairs = (Stairs) Material.STONE_STAIRS.createBlockData();
                    stairs.setHalf(Bisected.Half.valueOf(state[1].toUpperCase(Locale.ROOT)));
                    stairs.setFacing(BlockFace.valueOf(state[2].toUpperCase(Locale.ROOT)));
                    stairs.setShape(Stairs.Shape.valueOf(state[3].toUpperCase(Locale.ROOT)));
                    for (boolean waterlogged : new boolean[]{false, true}) {
                        stairs.setWaterlogged(waterlogged);
                        block.setBlockData(stairs, false);
                        verify(block.getCollisionShape().getBoundingBoxes(), expected, line);
                    }
                } else throw new AssertionError("Unknown shape: " + line);
            }
            check(seen.size() == 43, "Expected three slab and forty stair states");
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Cannot read shape manifest", failure);
        } finally {
            block.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPES_PASS (43 collision states, including waterlogging)");
    }

    private static void verify(java.util.Collection<org.bukkit.util.BoundingBox> boxes,
                               int expected, String state) {
        int actual = 0;
        for (int y=0; y<2; y++) for (int z=0; z<2; z++) for (int x=0; x<2; x++) {
            double cx = 0.25+0.5*x, cy = 0.25+0.5*y, cz = 0.25+0.5*z;
            if (boxes.stream().anyMatch(b -> b.contains(cx, cy, cz))) actual |= 1 << (x+2*z+4*y);
        }
        check(actual == expected, "Collision/model mismatch for " + state +
                "; actual=" + Integer.toHexString(actual));
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
