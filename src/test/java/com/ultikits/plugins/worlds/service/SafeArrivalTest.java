package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.MockBukkitSupport;
import com.ultikits.plugins.worlds.testsupport.BlockWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;

/**
 * Every case starts on a stone floor whose surface is at y 64, with the wanted place at the corner 0/64/0, where a
 * world's own spawn point always is: the body reaches into the columns -1 and 0 on both axes.
 */
@DisplayName("A place is only replaced when it hurts, and then by the nearest one that does not (UltiWorlds#158)")
class SafeArrivalTest {
    private BlockWorld world;

    @BeforeEach
    void setUp() {
        MockBukkitSupport.ensureCleanState();
        MockBukkit.mock();
        world = floor(World.Environment.NORMAL);
    }

    @AfterEach
    void tearDown() {
        MockBukkitSupport.safeUnmock();
    }

    private static BlockWorld floor(World.Environment environment) {
        return new BlockWorld("place", environment).fill(-20, 63, -20, 20, 63, 20, Material.STONE);
    }

    private static Arguments with(String what, Consumer<BlockWorld> build) {
        return Arguments.of(named(what, build));
    }

    static Stream<Arguments> harmless() {
        return Stream.of(
                with("a plain floor", w -> { }),
                with("water", w -> w.fill(-20, 64, -20, 20, 65, 20, Material.WATER)),
                with("a long fall into water", w -> w.fill(-20, 63, -20, 20, 63, 20, Material.AIR)
                        .fill(-20, 40, -20, 20, 40, 20, Material.WATER)),
                with("a fall into seagrass", w -> w.fill(-20, 63, -20, 20, 63, 20, Material.AIR)
                        .fill(-20, 40, -20, 20, 40, 20, Material.SEAGRASS)),
                with("feet in a slab", w -> w.fill(-1, 64, -1, 0, 64, 0, Material.STONE_SLAB)),
                with("half a block above a slab", w -> w.fill(-1, 63, -1, 0, 63, 0, Material.STONE_SLAB)),
                with("feet in stairs", w -> w.fill(-1, 64, -1, 0, 64, 0, Material.OAK_STAIRS)),
                with("feet in a carpet", w -> w.fill(-1, 64, -1, 0, 64, 0, Material.WHITE_CARPET)),
                with("feet in snow", w -> w.fill(-1, 64, -1, 0, 64, 0, Material.SNOW)),
                with("a dirt path", w -> w.fill(-1, 63, -1, 0, 63, 0, Material.DIRT_PATH)),
                with("a soul sand floor", w -> w.fill(-1, 63, -1, 0, 63, 0, Material.SOUL_SAND)),
                with("leaves touching the eyes", w -> w.put(-1, 65, -1, Material.OAK_LEAVES)),
                with("glass touching the eyes", w -> w.put(-1, 65, -1, Material.GLASS)),
                with("beside a one block step", w -> w.put(-1, 64, -1, Material.STONE)),
                with("a fall of three blocks", w -> w.fill(-20, 63, -20, 20, 63, 20, Material.AIR)
                        .fill(-20, 60, -20, 20, 60, 20, Material.STONE)),
                with("a floor under one of the four columns", w -> w.fill(-20, 63, -20, 20, 63, 20, Material.AIR)
                        .put(-1, 63, -1, Material.STONE)),
                with("the shore of a lava lake", w -> w.fill(1, 63, -20, 20, 63, 20, Material.LAVA)),
                with("lava that has run as far as it can", w -> w.lava(1, 64, 0, 6)),
                with("lava falling past", w -> w.put(1, 63, 0, Material.AIR).lava(1, 64, 0, 8)),
                with("lava falling into lava", w -> w.lava(1, 63, 0, 0).lava(1, 64, 0, 8)),
                with("lava behind a wall", w -> w.fill(1, 64, -3, 1, 66, 3, Material.STONE)
                        .fill(2, 64, -3, 2, 66, 3, Material.LAVA)),
                with("a campfire that is out", w -> w.campfire(0, 64, 0, false)));
    }

    @ParameterizedTest
    @MethodSource("harmless")
    void aHarmlessPlaceIsKept(Consumer<BlockWorld> build) {
        build.accept(world);
        Location wanted = world.at(0, 64, 0);

        assertThat(SafeArrival.near(world, wanted)).isSameAs(wanted);
        assertThat(world.chunksRead()).isZero();
    }

    static Stream<Arguments> harmful() {
        return Stream.of(
                with("lava at the feet", w -> w.put(0, 64, 0, Material.LAVA)),
                with("lava at the feet in a neighbouring column", w -> w.put(-1, 64, -1, Material.LAVA)),
                with("lava at the head", w -> w.put(0, 65, 0, Material.LAVA)),
                with("lava above the head", w -> w.put(0, 66, 0, Material.LAVA)),
                with("lava beside the feet", w -> w.lava(1, 64, 0, 0)),
                with("the surface of a deep lava lake beside the feet", w -> w.lava(1, 63, 0, 0).lava(1, 64, 0, 0)),
                with("a soul sand shore level with a lava lake", w -> w.fill(-1, 63, -20, -1, 63, 20, Material.SOUL_SAND)
                        .fill(0, 63, -20, 4, 63, 20, Material.LAVA)),
                with("a mud shore level with a lava lake", w -> w.fill(-1, 63, -20, -1, 63, 20, Material.MUD)
                        .fill(0, 63, -20, 4, 63, 20, Material.LAVA)),
                with("a full block that is not opaque at the head", w -> w.put(-1, 65, -1, Material.GLOWSTONE)),
                with("lava beside the head", w -> w.put(1, 64, 0, Material.STONE).lava(1, 65, 0, 0)),
                with("lava landing beside the feet", w -> w.lava(1, 64, 0, 8)),
                with("lava that can still run one block", w -> w.lava(1, 64, 0, 5)),
                with("fire", w -> w.put(0, 64, 0, Material.FIRE)),
                with("soul fire", w -> w.put(0, 64, 0, Material.SOUL_FIRE)),
                with("a magma block below", w -> w.put(-1, 63, 0, Material.MAGMA_BLOCK)),
                with("a burning campfire", w -> w.campfire(0, 64, 0, true)),
                with("a cactus", w -> w.put(-1, 64, 0, Material.CACTUS)),
                with("a berry bush", w -> w.put(0, 64, 0, Material.SWEET_BERRY_BUSH)),
                with("a wither rose", w -> w.put(0, 64, 0, Material.WITHER_ROSE)),
                with("powder snow", w -> w.put(0, 64, 0, Material.POWDER_SNOW)),
                with("a lava cauldron", w -> w.put(0, 64, 0, Material.LAVA_CAULDRON)),
                with("solid blocks all around", w -> w.fill(-3, 64, -3, 3, 67, 3, Material.STONE)),
                with("a solid block at the feet", w -> w.put(0, 64, 0, Material.STONE)),
                with("a solid block at the head", w -> w.put(-1, 65, -1, Material.STONE)),
                with("glass all around", w -> w.fill(-3, 64, -3, 3, 67, 3, Material.GLASS)),
                with("the void", w -> w.fill(-3, 63, -3, 3, 63, 3, Material.AIR)),
                with("a fall of four blocks", w -> w.fill(-3, 63, -3, 3, 63, 3, Material.AIR)
                        .fill(-3, 59, -3, 3, 59, 3, Material.STONE)),
                with("a fall of three and a half blocks", w -> w.fill(-3, 63, -3, 3, 63, 3, Material.AIR)
                        .fill(-3, 60, -3, 3, 60, 3, Material.STONE_SLAB)),
                with("a short fall into lava", w -> w.fill(-3, 63, -3, 3, 63, 3, Material.AIR)
                        .fill(-3, 62, -3, 3, 62, 3, Material.LAVA)));
    }

    @ParameterizedTest
    @MethodSource("harmful")
    void aHarmfulPlaceIsReplacedByAHarmlessOne(Consumer<BlockWorld> build) {
        build.accept(world);
        Location wanted = world.at(0, 64, 0);

        Location place = SafeArrival.near(world, wanted);

        assertThat(place).isNotNull().isNotEqualTo(wanted);
        assertThat(SafeArrival.near(world, place)).isSameAs(place);
        assertThat(place.getYaw()).isEqualTo(90);
        assertThat(place.getPitch()).isEqualTo(10);
        assertThat(wanted).isEqualTo(world.at(0, 64, 0));
    }

    @Test
    void lavaRunsFurtherInTheNether() {
        BlockWorld nether = floor(World.Environment.NETHER).lava(1, 64, 0, 6);
        Location wanted = nether.at(0, 64, 0);

        assertThat(SafeArrival.near(nether, wanted)).isNotNull().isNotEqualTo(wanted);
    }

    @Test
    void theNearestPlaceMayBeAboveOrBelow() {
        emptied().put(9, 63, 0, Material.STONE).put(0, 57, 0, Material.STONE).put(0, 73, 0, Material.STONE);

        assertPlace(0.5, 58, 0.5);
    }

    @ParameterizedTest
    @MethodSource("floors")
    void thePlayerStandsOnTheSurface(Material material, double y) {
        emptied().put(5, 63, 5, material);

        assertPlace(5.5, y, 5.5);
    }

    static Stream<Arguments> floors() {
        return Stream.of(Arguments.of(Material.STONE_SLAB, 63.5), Arguments.of(Material.DIRT_PATH, 63.9375),
                Arguments.of(Material.SOUL_SAND, 63.875),
                Arguments.of(Material.GLASS, 64.0), Arguments.of(Material.OAK_LEAVES, 64.0));
    }

    @Test
    void aCarpetedFloorIsAPlaceToStand() {
        emptied().put(5, 63, 5, Material.STONE).put(5, 64, 5, Material.WHITE_CARPET);

        assertPlace(5.5, 64.0625, 5.5);
    }

    @ParameterizedTest
    @MethodSource("unusable")
    void placesThatCannotTakeAPlayerAreSkipped(Consumer<BlockWorld> build) {
        emptied().put(3, 63, 3, Material.STONE).put(9, 63, 9, Material.STONE);
        build.accept(world);

        assertPlace(9.5, 64, 9.5);
    }

    static Stream<Arguments> unusable() {
        return Stream.of(
                with("no room for the head", w -> w.fill(3, 65, 3, 3, 90, 3, Material.STONE)),
                with("water", w -> w.put(3, 64, 3, Material.WATER)),
                with("a portal", w -> w.put(3, 64, 3, Material.NETHER_PORTAL)),
                with("magma", w -> w.put(3, 63, 3, Material.MAGMA_BLOCK)),
                with("lava that would run in", w -> w.put(4, 63, 3, Material.STONE).lava(4, 64, 3, 0)),
                with("a fence", w -> w.put(3, 63, 3, Material.OAK_FENCE)));
    }

    @Test
    void nothingBeyondSixteenBlocksIsUsedAndAtMostNineChunksAreRead() {
        emptied().put(17, 63, 0, Material.STONE);

        assertThat(SafeArrival.near(world, world.at(0, 64, 0))).isNull();
        assertThat(world.chunksRead()).isEqualTo(9);

        world.put(16, 63, 0, Material.STONE);
        assertPlace(16.5, 64, 0.5);
    }

    @Test
    void theSearchStopsWhenNoOtherChunkCanBeNearer() {
        emptied().put(8, 59, 8, Material.STONE);

        Location place = SafeArrival.near(world, world.at(8, 64, 8));

        assertThat(place).isEqualTo(world.at(8.5, 60, 8.5));
        assertThat(world.chunksRead()).isEqualTo(1);
    }

    @Test
    void placesOutsideTheWorldBorderAreSkipped() {
        emptied().put(5, 63, 0, Material.STONE).put(-9, 63, 0, Material.STONE);
        world.getWorldBorder().setCenter(-10, 0);
        world.getWorldBorder().setSize(12); // MockBukkit reaches this far to each side, the server half as far

        assertPlace(-8.5, 64, 0.5);
    }

    @Test
    void theTopOfTheNetherCeilingIsNotAPlace() {
        BlockWorld nether = new BlockWorld("roof", World.Environment.NETHER);
        nether.fill(-16, 100, -16, 16, 127, 16, Material.NETHERRACK);

        assertThat(SafeArrival.near(nether, nether.at(0, 126, 0))).isNull();
    }

    private BlockWorld emptied() {
        return world.fill(-20, 63, -20, 20, 63, 20, Material.AIR);
    }

    private void assertPlace(double x, double y, double z) {
        assertThat(SafeArrival.near(world, world.at(0, 64, 0))).isEqualTo(world.at(x, y, z));
    }
}
