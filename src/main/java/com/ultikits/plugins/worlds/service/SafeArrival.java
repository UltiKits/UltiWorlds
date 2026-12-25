package com.ultikits.plugins.worlds.service;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Lightable;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Finds a place where a player can arrive without being hurt (UltiKits/UltiWorlds#158).
 *
 * <p>A world's own spawn point is the corner of a block, so the player's body there reaches into four columns; every
 * check below is made with the body, not with one block.
 *
 * <p>The search reads at most the nine chunks within {@link #REACH} blocks, the nearest first, and stops as soon as no
 * unread chunk can hold a nearer place. A chunk that is not loaded is loaded, or generated, on the server thread, as the
 * teleport itself does with the chunk of arrival.
 */
final class SafeArrival {
    /** How far to the side the search goes. Up and down it covers the whole world, which costs no more chunks. */
    static final int REACH = 16;

    private static final double HALF_WIDTH = 0.3;
    private static final double HEIGHT = 1.8;
    private static final double EYES = 1.62;
    /** The server looks for suffocation in a box of this half width around the eyes. */
    private static final double HALF_EYE_WIDTH = 0.24;
    private static final double HARMLESS_FALL = 3;
    private static final double EPSILON = 1.0E-6;
    private static final int SOURCE = 0;
    private static final int FALLING = 8;

    private static final List<BoundingBox> WHOLE_BLOCK = List.of(new BoundingBox(0, 0, 0, 1, 1, 1));
    private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);
    private static final Set<Material> HURTS_INSIDE = EnumSet.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE,
            Material.LAVA_CAULDRON, Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.POWDER_SNOW);
    private static final Set<Material> CAMPFIRES = EnumSet.of(Material.CAMPFIRE, Material.SOUL_CAMPFIRE);
    /** The only occluding blocks whose surface is lower than a whole block. */
    private static final Set<Material> SINKS_IN = EnumSet.of(Material.SOUL_SAND, Material.MUD);
    /** Water and the plants that only grow in it. */
    private static final Set<Material> WATER = EnumSet.of(Material.WATER, Material.BUBBLE_COLUMN, Material.KELP,
            Material.KELP_PLANT, Material.SEAGRASS, Material.TALL_SEAGRASS);
    private static final Set<Material> LEADS_AWAY = EnumSet.of(Material.NETHER_PORTAL, Material.END_PORTAL,
            Material.END_GATEWAY);

    private final World world;
    private final Location wanted;

    private SafeArrival(World world, Location wanted) {
        this.world = world;
        this.wanted = wanted;
    }

    /**
     * @return {@code wanted} itself if a player is not hurt there, otherwise the nearest safe place around it, or
     *         {@code null} if there is none within reach
     */
    static Location near(World world, Location wanted) {
        SafeArrival arrival = new SafeArrival(world, wanted);
        return arrival.hurts(wanted) ? arrival.nearest() : wanted;
    }

    private boolean hurts(Location at) {
        BoundingBox body = around(at, HALF_WIDTH, 0, HEIGHT);
        if (stuck(at)) {
            return true;
        }
        double rest = restingHeight(body);
        if (Double.isNaN(rest)) {
            return true;
        }
        if (blocks(body, rest - 2 * EPSILON, rest - EPSILON).stream().anyMatch(b -> b.getType() == Material.MAGMA_BLOCK)) {
            return true;
        }
        return blocks(body, rest, body.getMaxY()).stream().anyMatch(block -> hurtsInside(block) || lavaRunsInto(block));
    }

    /** Whether the feet are inside a block that fills its whole space, or the eyes are in one that suffocates. */
    private boolean stuck(Location at) {
        Block feet = world.getBlockAt(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        return blocks(around(at, HALF_EYE_WIDTH, EYES, EYES + EPSILON)).stream()
                .anyMatch(block -> !block.getType().isAir() && block.isSuffocating())
                || shape(feet).stream().anyMatch(box -> box.getWidthX() > 0.9 && box.getWidthZ() > 0.9
                && box.getHeight() > 0.9 && feet.getY() + box.getMaxY() > at.getY() + EPSILON);
    }

    /** The height at which the body comes to rest, or NaN if it is hurt on the way there. */
    private double restingHeight(BoundingBox body) {
        double feet = body.getMinY();
        for (int level = floor(feet); level >= world.getMinHeight(); level--) {
            double top = Double.NEGATIVE_INFINITY;
            boolean water = false;
            boolean harm = false;
            for (Block block : blocks(body, level, level + 1.0)) {
                for (BoundingBox box : shape(block)) {
                    double height = level + box.getMaxY();
                    if (height <= feet && underBody(body, block, box)) {
                        top = Math.max(top, height);
                    }
                }
                water |= WATER.contains(block.getType());
                harm |= hurtsInside(block);
            }
            if (top > Double.NEGATIVE_INFINITY) {
                return feet - top <= HARMLESS_FALL ? top : Double.NaN;
            }
            if (harm) {
                return Double.NaN;
            }
            if (water) {
                return level;
            }
        }
        return Double.NaN;
    }

    private static boolean underBody(BoundingBox body, Block block, BoundingBox box) {
        return block.getX() + box.getMinX() < body.getMaxX() && block.getX() + box.getMaxX() > body.getMinX()
                && block.getZ() + box.getMinZ() < body.getMaxZ() && block.getZ() + box.getMaxZ() > body.getMinZ();
    }

    private static boolean hurtsInside(Block block) {
        Material type = block.getType();
        return HURTS_INSIDE.contains(type) || (CAMPFIRES.contains(type) && ((Lightable) block.getBlockData()).isLit());
    }

    private boolean lavaRunsInto(Block block) {
        if (block.getType().isSolid() || block.isLiquid()) {
            return false;
        }
        return block.getRelative(BlockFace.UP).getType() == Material.LAVA
                || SIDES.stream().map(block::getRelative).anyMatch(this::spreadsSideways);
    }

    /** Lava that has already run as far as it can does not count. */
    private boolean spreadsSideways(Block lava) {
        if (lava.getType() != Material.LAVA) {
            return false;
        }
        Material below = lava.getRelative(BlockFace.DOWN).getType();
        int level = ((Levelled) lava.getBlockData()).getLevel();
        if (below == Material.LAVA) {
            return level == SOURCE;
        }
        if (!below.isSolid()) {
            return false;
        }
        int lostPerBlock = world.getEnvironment() == World.Environment.NETHER ? 1 : 2;
        return level >= FALLING || level + lostPerBlock < FALLING;
    }

    private Location nearest() {
        List<ChunkArea> areas = new ArrayList<>();
        for (int x = wanted.getBlockX() - REACH >> 4; x <= wanted.getBlockX() + REACH >> 4; x++) {
            for (int z = wanted.getBlockZ() - REACH >> 4; z <= wanted.getBlockZ() + REACH >> 4; z++) {
                areas.add(new ChunkArea(x, z, gap(wanted.getX(), x << 4), gap(wanted.getZ(), z << 4)));
            }
        }
        areas.sort(Comparator.comparingDouble(ChunkArea::distance));
        Place best = new Place(null, Double.POSITIVE_INFINITY);
        for (ChunkArea area : areas) {
            if (area.distance() >= best.distance()) {
                break;
            }
            best = nearestIn(area, best);
        }
        return best.at();
    }

    private record Place(Location at, double distance) {
    }

    /** Distances are squared, here and in {@link Place}. */
    private record ChunkArea(int x, int z, double gapX, double gapZ) {
        double distance() {
            return gapX * gapX + gapZ * gapZ;
        }
    }

    private static double gap(double from, int chunkStart) {
        return Math.max(0, Math.max(chunkStart - from, from - (chunkStart + 16)));
    }

    private Place nearestIn(ChunkArea area, Place nearestSoFar) {
        ChunkSnapshot chunk = world.getChunkAt(area.x(), area.z()).getChunkSnapshot(false, false, false);
        Place best = nearestSoFar;
        for (int x = area.x() << 4; x < (area.x() + 1) << 4; x++) {
            for (int z = area.z() << 4; z < (area.z() + 1) << 4; z++) {
                if (Math.abs(x - wanted.getBlockX()) <= REACH && Math.abs(z - wanted.getBlockZ()) <= REACH) {
                    best = nearestInColumn(chunk, x, z, best);
                }
            }
        }
        return best;
    }

    private Place nearestInColumn(ChunkSnapshot chunk, int x, int z, Place nearestSoFar) {
        double aside = square(x + 0.5 - wanted.getX()) + square(z + 0.5 - wanted.getZ());
        int lowest = world.getMinHeight() + 1;
        int highest = highestFeet();
        int start = wanted.getBlockY();
        int range = Math.max(start - lowest, highest - start);
        for (int away = 0; away <= range && aside + square(away) < nearestSoFar.distance(); away++) {
            for (int y = start + away; y >= start - away; y -= Math.max(1, 2 * away)) {
                if (y >= lowest && y <= highest && chunk.getBlockType(x & 15, y - 1, z & 15).isSolid()
                        && !chunk.getBlockType(x & 15, y, z & 15).isOccluding()) {
                    Location place = standingIn(x, y, z);
                    if (place != null) {
                        return new Place(place, aside + square(away));
                    }
                }
            }
        }
        return nearestSoFar;
    }

    /** Under a bedrock ceiling the player must fit below it, not stand on it. */
    private int highestFeet() {
        int top = world.hasCeiling() ? world.getMinHeight() + world.getLogicalHeight() : world.getMaxHeight();
        return Math.min(top, world.getMaxHeight()) - 2;
    }

    private Location standingIn(int x, int y, int z) {
        Location place = wanted.clone();
        place.set(x + 0.5, y, z + 0.5);
        double floor = Math.max(floorOf(world.getBlockAt(x, y, z)), floorOf(world.getBlockAt(x, y - 1, z)));
        if (floor < y - 0.5 || floor >= y + 1) {
            return null;
        }
        place.setY(floor);
        BoundingBox body = around(place, HALF_WIDTH, 0, HEIGHT);
        boolean free = blocks(body).stream().noneMatch(block -> block.isLiquid() || LEADS_AWAY.contains(block.getType())
                || shape(block).stream().anyMatch(box -> block.getY() + box.getMaxY() > floor + EPSILON
                && block.getY() + box.getMinY() < body.getMaxY() && underBody(body, block, box)));
        return free && world.getWorldBorder().isInside(place) && !hurts(place) ? place : null;
    }

    /** The height of a block's surface if a player can stand in the middle of it. */
    private static double floorOf(Block block) {
        return shape(block).stream()
                .filter(box -> box.getMinX() <= 0.2 && box.getMaxX() >= 0.8 && box.getMinZ() <= 0.2 && box.getMaxZ() >= 0.8)
                .mapToDouble(box -> block.getY() + box.getMaxY()).max().orElse(Double.NEGATIVE_INFINITY);
    }

    /** The collision boxes of a block, relative to it. Most blocks need no question to the server. */
    private static Collection<BoundingBox> shape(Block block) {
        Material type = block.getType();
        if (type.isAir() || block.isLiquid()) {
            return List.of();
        }
        return type.isOccluding() && !SINKS_IN.contains(type) ? WHOLE_BLOCK : block.getCollisionShape().getBoundingBoxes();
    }

    private static BoundingBox around(Location at, double halfWidth, double from, double to) {
        return new BoundingBox(at.getX() - halfWidth, at.getY() + from, at.getZ() - halfWidth,
                at.getX() + halfWidth, at.getY() + to, at.getZ() + halfWidth);
    }

    private List<Block> blocks(BoundingBox area) {
        return blocks(area, area.getMinY(), area.getMaxY());
    }

    /** The blocks this area reaches into between two heights; heights outside the world hold none. */
    private List<Block> blocks(BoundingBox area, double from, double to) {
        List<Block> found = new ArrayList<>();
        int lowest = Math.max(world.getMinHeight(), floor(from + EPSILON / 2));
        int highest = Math.min(world.getMaxHeight() - 1, floor(to - EPSILON / 2));
        for (int y = lowest; y <= highest; y++) {
            for (int x = floor(area.getMinX() + EPSILON); x <= floor(area.getMaxX() - EPSILON); x++) {
                for (int z = floor(area.getMinZ() + EPSILON); z <= floor(area.getMaxZ() - EPSILON); z++) {
                    found.add(world.getBlockAt(x, y, z));
                }
            }
        }
        return found;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static double square(double value) {
        return value * value;
    }
}
