package com.ultikits.plugins.worlds.testsupport;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Lightable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.VoxelShape;
import org.mockbukkit.mockbukkit.block.BlockMock;
import org.mockbukkit.mockbukkit.world.ChunkMock;
import org.mockbukkit.mockbukkit.world.Coordinate;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.Answers.RETURNS_DEFAULTS;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * An empty world, 128 blocks high, to build arrival points in. MockBukkit has no collision shapes, so the ones the tests
 * need are listed here with the values the server uses. It also counts the chunks the module reads.
 */
public final class BlockWorld extends WorldMock {
    private static final int HEIGHT = 128;
    private static final Map<Material, List<BoundingBox>> SHAPES = Map.ofEntries(
            Map.entry(Material.STONE_SLAB, List.of(box(0, 1, 0.5))),
            Map.entry(Material.WHITE_CARPET, List.of(box(0, 1, 0.0625))),
            Map.entry(Material.SNOW, List.of(box(0, 1, 0.125))),
            Map.entry(Material.OAK_STAIRS, List.of(box(0, 1, 0.5), new BoundingBox(0, 0.5, 0, 0.5, 1, 1))),
            Map.entry(Material.SOUL_SAND, List.of(box(0, 1, 0.875))),
            Map.entry(Material.MUD, List.of(box(0, 1, 0.875))),
            Map.entry(Material.DIRT_PATH, List.of(box(0, 1, 0.9375))),
            Map.entry(Material.GLASS, List.of(box(0, 1, 1))),
            Map.entry(Material.GLOWSTONE, List.of(box(0, 1, 1))),
            Map.entry(Material.OAK_LEAVES, List.of(box(0, 1, 1))),
            Map.entry(Material.OAK_FENCE, List.of(box(0.375, 0.625, 1.5))),
            Map.entry(Material.CACTUS, List.of(box(0.0625, 0.9375, 0.9375))),
            Map.entry(Material.CAMPFIRE, List.of(box(0, 1, 0.4375))),
            Map.entry(Material.LAVA_CAULDRON, List.of(box(0, 1, 0.25))));

    private static final BlockData LAVA_SOURCE = level(0);

    private final Set<List<Integer>> chunksRead = new HashSet<>();
    /** MockBukkit has no level for lava and no flame for campfires. */
    private final Map<Coordinate, BlockMock> blocks = new HashMap<>();
    private final Map<Location, BlockData> states = new HashMap<>();

    public BlockWorld(String name, World.Environment environment) {
        super(Material.AIR, org.bukkit.block.Biome.PLAINS, 0, HEIGHT, 0);
        setName(name);
        setEnvironment(environment);
    }

    private static BoundingBox box(double from, double to, double height) {
        return new BoundingBox(from, 0, from, to, height, to);
    }

    public BlockWorld fill(int x1, int y1, int z1, int x2, int y2, int z2, Material type) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    getBlockAt(x, y, z).setType(type);
                }
            }
        }
        return this;
    }

    public BlockWorld put(int x, int y, int z, Material type) {
        return fill(x, y, z, x, y, z, type);
    }

    public BlockWorld lava(int x, int y, int z, int level) {
        put(x, y, z, Material.LAVA);
        states.put(getBlockAt(x, y, z).getLocation(), level(level));
        return this;
    }

    public BlockWorld campfire(int x, int y, int z, boolean lit) {
        put(x, y, z, Material.CAMPFIRE);
        Lightable state = mock(Lightable.class);
        when(state.isLit()).thenReturn(lit);
        states.put(getBlockAt(x, y, z).getLocation(), state);
        return this;
    }

    private static Levelled level(int level) {
        Levelled state = mock(Levelled.class);
        when(state.getLevel()).thenReturn(level);
        return state;
    }

    public Location at(double x, double y, double z) {
        return new Location(this, x, y, z, 90, 10);
    }

    public int chunksRead() {
        return chunksRead.size();
    }

    @Override
    public ChunkMock getChunkAt(int x, int z) {
        chunksRead.add(List.of(x, z));
        // MockBukkit's own snapshot looks blocks up by their position in the world instead of in the chunk.
        ChunkSnapshot snapshot = mock(ChunkSnapshot.class, withSettings().stubOnly().defaultAnswer(call ->
                call.getMethod().getName().equals("getBlockType")
                        ? typeAt(new Coordinate((x << 4) + call.<Integer>getArgument(0), call.getArgument(1),
                        (z << 4) + call.<Integer>getArgument(2))) : RETURNS_DEFAULTS.answer(call)));
        ChunkMock chunk = spy(super.getChunkAt(x, z));
        doReturn(snapshot).when(chunk).getChunkSnapshot(anyBoolean(), anyBoolean(), anyBoolean());
        return chunk;
    }

    private Material typeAt(Coordinate at) {
        BlockMock block = blocks.get(at);
        return block == null ? Material.AIR : block.getType();
    }

    @Override
    public BlockMock getBlockAt(Coordinate at) {
        return blocks == null ? super.getBlockAt(at) : blocks.computeIfAbsent(at, this::createBlock);
    }

    @Override
    public BlockMock createBlock(Coordinate at) {
        return new BlockMock(Material.AIR, new Location(this, at.x, at.y, at.z)) {
            @Override
            public BlockData getBlockData() {
                return states.getOrDefault(getLocation(), getType() == Material.LAVA ? LAVA_SOURCE : super.getBlockData());
            }

            @Override
            public boolean isSuffocating() {
                return getType().isOccluding() || getType() == Material.GLOWSTONE;
            }

            @Override
            public VoxelShape getCollisionShape() {
                List<BoundingBox> boxes = SHAPES.getOrDefault(getType(), List.of());
                return new VoxelShape() {
                    @Override
                    public List<BoundingBox> getBoundingBoxes() {
                        return boxes;
                    }

                    @Override
                    public boolean overlaps(BoundingBox other) {
                        return boxes.stream().anyMatch(other::overlaps);
                    }
                };
            }
        };
    }
}
