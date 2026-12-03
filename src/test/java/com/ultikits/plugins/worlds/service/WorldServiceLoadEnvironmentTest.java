package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.testsupport.PaperWorldMetadata;
import com.ultikits.plugins.worlds.testsupport.SharedSqliteDatabase;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.UnsafeValues;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class WorldServiceLoadEnvironmentTest {
    private static final String NAME = "arena";
    private static final NamespacedKey KEY = NamespacedKey.minecraft(NAME);

    @TempDir
    private Path temporary;
    private Path dimension;
    private Path index;
    private Server server;
    private UnsafeValues unsafe;
    private UltiToolsPlugin plugin;
    private WorldConfig config;

    @BeforeEach
    void setUp() {
        Path level = temporary.resolve("world");
        dimension = level.resolve("dimensions/minecraft/arena");
        index = temporary.resolve("world-locations.properties");
        server = mock(Server.class);
        when(server.getLevelDirectory()).thenReturn(level);
        unsafe = mock(UnsafeValues.class);
        when(unsafe.getMainLevelName()).thenReturn("world");
        plugin = mock(UltiToolsPlugin.class);
        when(plugin.getResourceFolderPath()).thenReturn(temporary.toString());
        config = UltiWorldsTestHelper.createDefaultConfig();
    }

    @ParameterizedTest
    @EnumSource(value = World.Environment.class, names = {"NORMAL", "NETHER", "THE_END"})
    void unloadRecordsThePaperEnvironmentAndANewServiceRestoresIt(World.Environment environment) throws Exception {
        World world = paperWorld(environment, UUID.randomUUID());
        PaperWorldMetadata.writeUuid(dimension, world.getUID());
        Files.createDirectory(dimension.resolve(environment == World.Environment.NETHER ? "DIM1" : "DIM-1"));
        var database = SharedSqliteDatabase.in(temporary);
        try (var bukkit = paper()) {
            WorldService beforeRestart = service(database);
            bukkit.when(() -> Bukkit.getWorld(NAME)).thenReturn(world);
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);
            assertThat(beforeRestart.loadWorld(NAME)).isTrue();
            assertThat(beforeRestart.unloadWorld(NAME, true)).isTrue();
            assertThat(new WorldLocations(index).lookup("ARENA").environment()).isEqualTo(environment);

            bukkit.when(() -> Bukkit.getWorld(NAME)).thenReturn(null);
            bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(invocation -> {
                WorldCreator creator = invocation.getArgument(0);
                assertThat(creator.name()).isEqualTo(NAME);
                assertThat(creator.key()).isEqualTo(KEY);
                assertThat(creator.environment()).isEqualTo(environment);
                return world;
            });

            WorldService afterRestart = service(database);
            assertThat(afterRestart.recordedWorldNames()).containsExactly(NAME);
            assertThat(afterRestart.loadWorld("ARENA")).isTrue();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)));
            assertThat(database.openAs(WorldSettings.class).getAll()).extracting(WorldSettings::getWorldName)
                    .containsExactly(NAME);
        }
    }

    @Test
    void bothCreationEntryPointsRecordTheEnvironmentPaperReturned() throws Exception {
        var database = SharedSqliteDatabase.in(temporary);
        try (var bukkit = paper()) {
            WorldService service = service(database);
            World world = paperWorld(World.Environment.THE_END, UUID.randomUUID());
            bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(invocation -> {
                WorldCreator creator = invocation.getArgument(0);
                assertThat(creator.key()).isEqualTo(KEY);
                assertThat(creator.environment()).isEqualTo(World.Environment.THE_END);
                assertThat(creator.type()).isEqualTo(WorldType.FLAT);
                return world;
            });
            Files.createDirectories(dimension.getParent());

            assertThat(service.createWorld(NAME, World.Environment.THE_END, WorldType.FLAT, (String) null)).isTrue();
            assertThat(new WorldLocations(index).lookup(NAME).uuid()).isEqualTo(world.getUID());
            PaperWorldMetadata.writeUuid(dimension, world.getUID());

            assertThat(service.createWorld(NAME, World.Environment.THE_END, WorldType.FLAT, false, "77")).isSameAs(world);
            assertThat(new WorldLocations(index).lookup(NAME).environment()).isEqualTo(World.Environment.THE_END);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"DIM-1", "DIM1", "region"})
    void oldLayoutMarkersNeverEstablishIdentityOrEnvironment(String marker) throws Exception {
        Files.createDirectories(temporary.resolve(NAME).resolve(marker));
        PaperWorldMetadata.writeUuid(dimension, UUID.randomUUID());
        var database = SharedSqliteDatabase.in(temporary);
        try (var bukkit = paper()) {
            WorldService service = service(database);
            assertThat(service.recordedWorldNames()).isEmpty();
            assertThat(service.loadWorld(NAME)).isFalse();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
            assertThat(database.openAs(WorldSettings.class).getAll()).isEmpty();
        }
    }

    @Test
    void customEnvironmentInTheLocationIndexIsNotLoadable() throws Exception {
        World world = paperWorld(World.Environment.CUSTOM, UUID.randomUUID());
        PaperWorldMetadata.writeUuid(dimension, world.getUID());
        new WorldLocations(index).remember(world);
        var database = SharedSqliteDatabase.in(temporary);
        try (var bukkit = paper()) {
            WorldService service = service(database);
            assertThat(service.recordedWorldNames()).isEmpty();
            assertThat(service.loadWorld(NAME)).isFalse();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
    }

    private WorldService service(SharedSqliteDatabase database) throws Exception {
        WorldService service = new WorldService();
        UltiWorldsTestHelper.setField(service, "plugin", plugin);
        UltiWorldsTestHelper.setField(service, "config", config);
        UltiWorldsTestHelper.setField(service, "dataOperator", database.openAs(WorldSettings.class));
        return service;
    }

    private MockedStatic<Bukkit> paper() {
        var bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getServer).thenReturn(server);
        bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(mock(World.class));
        return bukkit;
    }

    private World paperWorld(World.Environment environment, UUID uuid) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(NAME);
        when(world.getEnvironment()).thenReturn(environment);
        when(world.getKey()).thenReturn(KEY);
        when(world.getUID()).thenReturn(uuid);
        when(world.getWorldFolder()).thenReturn(dimension.toFile());
        when(world.getPlayers()).thenReturn(List.of());
        return world;
    }
}
