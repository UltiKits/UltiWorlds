package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.testsupport.SharedSqliteDatabase;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.exceptions.DataAccessException;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.interfaces.Query;
import com.ultikits.ultitools.interfaces.impl.logger.PluginLogger;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.UnsafeValues;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("World storage and management records")
class WorldServiceWorldStorageTest {

    private WorldService worldService;
    private WorldConfig mockConfig;
    private File container;
    private Query<WorldSettings> query;
    private Server server;
    private PluginLogger logger;

    @TempDir
    private Path temporary;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        UltiToolsPlugin mockPlugin = mock(UltiToolsPlugin.class);
        logger = mock(PluginLogger.class);
        when(mockPlugin.getLogger()).thenReturn(logger);
        when(mockPlugin.getResourceFolderPath()).thenReturn(temporary.toString());
        mockConfig = mock(WorldConfig.class);
        when(mockConfig.getDefaultWorld()).thenReturn("lobby");
        when(mockConfig.getProtectedWorlds()).thenReturn(Collections.<String>emptyList());
        DataOperator<WorldSettings> dataOperator = mock(DataOperator.class);
        query = mock(Query.class);
        when(dataOperator.query()).thenReturn(query);
        when(query.where(anyString())).thenReturn(query);
        when(query.eq(any())).thenReturn(query);
        when(query.delete()).thenReturn(1);

        worldService = new WorldService();
        inject("messages", UltiWorldsTestHelper.messages());
        inject("config", mockConfig);
        inject("dataOperator", dataOperator);
        inject("plugin", mockPlugin);

        container = temporary.toFile();
        server = mock(Server.class);
        when(server.getLevelDirectory()).thenReturn(temporary.resolve("lobby"));
    }

    private void inject(String name, Object value) throws Exception {
        var field = WorldService.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(worldService, value);
    }

    private File worldFolderWithARegionFile(String folderName) throws IOException {
        File folder = new File(container, folderName);
        assertThat(new File(folder, "region").mkdirs()).isTrue();
        assertThat(new File(folder, "region/r.0.0.mca").createNewFile()).isTrue();
        return folder;
    }

    @Test
    void removesOnlyTheCanonicalSettingsRowWhenTheCallerUsesAnotherCase() throws Exception {
        UltiWorldsTestHelper.useLanguage("en");
        File folder = worldFolderWithARegionFile("custom-path/actual-save");
        World world = loadedWorld("myworld", folder);
        SharedSqliteDatabase database = SharedSqliteDatabase.in(temporary);
        var writer = database.openAs(WorldSettings.class);
        WorldSettings canonical = WorldSettings.createDefault("myworld");
        WorldSettings otherSpelling = WorldSettings.createDefault("MYWORLD");
        canonical.setId(UUID.randomUUID().toString());
        otherSpelling.setId(UUID.randomUUID().toString());
        writer.insert(canonical);
        writer.insert(otherSpelling);
        assertThat(database.openAs(WorldSettings.class).getAll()).extracting(WorldSettings::getWorldName)
                .containsExactlyInAnyOrder("myworld", "MYWORLD");
        inject("dataOperator", writer);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("MYWORLD")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);

            assertThat(worldService.deleteWorld("MYWORLD")).isPresent();
            bukkit.verify(() -> Bukkit.unloadWorld(world, true));
        }

        assertThat(new File(folder, "region/r.0.0.mca")).isFile();
        verify(logger).info(contains("World myworld was unloaded and removed from UltiWorlds management. The save remains at " + folder));
        assertThat(database.openAs(WorldSettings.class).getAll()).extracting(WorldSettings::getWorldName)
                .containsExactly("MYWORLD");
    }

    @Test
    void keepsTheDirectoryAndSettingsIfPaperRefusesUnload() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        when(mockConfig.getLoadWorldsOnStart()).thenReturn(List.of("arena"));
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        Path index = temporary.resolve("world-locations.properties");
        new WorldLocations(index).remember(world);
        byte[] originalIndex = Files.readAllBytes(index);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(false);
            assertThat(worldService.deleteWorld("arena")).isEmpty();
            bukkit.verify(() -> Bukkit.unloadWorld(world, true));
        }
        assertThat(folder).isDirectory();
        assertThat(Files.readAllBytes(index)).isEqualTo(originalIndex);
        verify(mockConfig, never()).saveOperatorChange(anyString());
        verify(query, never()).delete();
    }

    @Test
    void aFailedStartupConfigWriteDoesNotReportSuccessOrDiscardTheOtherRecords() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        when(mockConfig.getLoadWorldsOnStart()).thenReturn(List.of("arena", "other"));
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        Path index = temporary.resolve("world-locations.properties");
        new WorldLocations(index).remember(world);
        byte[] originalIndex = Files.readAllBytes(index);
        doThrow(new IOException("read only")).when(mockConfig).saveOperatorChange("load_worlds_on_start");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);
            assertThat(worldService.deleteWorld("arena")).isEmpty();
        }
        assertThat(folder).isDirectory();
        assertThat(Files.readAllBytes(index)).isEqualTo(originalIndex);
        verify(mockConfig).setLoadWorldsOnStart(List.of("other"));
        verify(mockConfig).setLoadWorldsOnStart(List.of("arena", "other"));
        verify(query, never()).delete();
        verify(logger, never()).info(anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"main-path", "overworld", "the_nether", "the_end"})
    void protectsPaperBuiltInWorldsEvenWhenTheConfigDoesNotListThem(String identity) throws IOException {
        boolean mainPath = identity.equals("main-path");
        File folder = worldFolderWithARegionFile(mainPath ? "lobby" : "other/region-save");
        World world = loadedWorld("alias", folder);
        when(world.getKey()).thenReturn(NamespacedKey.minecraft(mainPath ? "alias" : identity));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("alias")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);
            assertThat(worldService.deleteWorld("alias")).isEmpty();
            bukkit.verify(() -> Bukkit.unloadWorld(any(World.class), anyBoolean()), never());
        }
        verify(query, never()).delete();
    }

    @Test
    void aManuallyRemovedDimensionIsNotRecreatedAndItsMissingPathIsLogged() throws IOException {
        UltiWorldsTestHelper.useLanguage("en");
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        new WorldLocations(temporary.resolve("world-locations.properties")).remember(world);
        writePaperUuid(folder.toPath(), world.getUID());
        Path moved = temporary.resolve("manual-backup");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);
            assertThat(worldService.deleteWorld("arena")).isPresent();
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(null);
            Files.move(folder.toPath(), moved);

            assertThat(worldService.loadWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
        verify(logger).warn(any(IOException.class), contains("the recorded dimension is missing: " + folder));
        assertThat(folder).doesNotExist();
        assertThat(moved.resolve("region/r.0.0.mca")).isRegularFile();
    }

    @Test
    void aRecordedWorldReturnedInTheWrongEnvironmentIsUnloadedWithoutSaving() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        Path index = temporary.resolve("world-locations.properties");
        new WorldLocations(index).remember(world);
        writePaperUuid(folder.toPath(), world.getUID());
        when(world.getEnvironment()).thenReturn(World.Environment.NETHER);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(mock(UnsafeValues.class));
            bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenReturn(world);
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

            assertThat(worldService.loadWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false));
        }
        assertThat(new WorldLocations(index).lookup("arena").environment()).isEqualTo(World.Environment.NORMAL);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aMissingLeafUnderARedirectedAncestorIsNotAnExpiredRecord() throws IOException {
        UltiWorldsTestHelper.useLanguage("en");
        Path namespace = temporary.resolve("lobby/dimensions/custom");
        Files.createDirectories(namespace.getParent());
        Files.createSymbolicLink(namespace, Files.createDirectory(temporary.resolve("outside")));
        Path recorded = namespace.resolve("arena");
        World world = loadedWorld("arena", recorded.toFile());
        when(world.getKey()).thenReturn(new NamespacedKey("custom", "arena"));
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        new WorldLocations(temporary.resolve("world-locations.properties")).remember(world);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(mock(UnsafeValues.class));
            assertThat(worldService.loadWorld("arena")).isFalse();
            assertThat(worldService.createWorld("arena", World.Environment.NORMAL, WorldType.NORMAL, null))
                    .isEqualTo(WorldService.CreateResult.FAILED);
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
        verify(logger).warn(any(IOException.class), eq("Cannot verify or load world arena: the recorded dimension is not a verifiable directory or is redirected: " + recorded));
        verify(logger).warn(any(IOException.class), eq("Cannot create world arena: the recorded dimension is not a verifiable directory or is redirected: " + recorded));
        assertThat(namespace).isSymbolicLink();
    }

    @Test
    void aFailedSettingsDeleteLogsExactlyWhichRemovalStepsCompleted() throws IOException {
        UltiWorldsTestHelper.useLanguage("en");
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        when(mockConfig.getLoadWorldsOnStart()).thenReturn(List.of("arena", "other"));
        var failure = new DataAccessException("database unavailable");
        when(query.delete()).thenThrow(failure);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);
            assertThat(worldService.deleteWorld("arena")).isEmpty();
        }
        verify(mockConfig).saveOperatorChange("load_worlds_on_start");
        verify(logger).warn(eq(failure), contains("No matching load_worlds_on_start entries remain"));
        verify(logger).warn(eq(failure), contains("check the canonical arena row"));
        verify(logger, never()).info(anyString());
    }

    @Test
    void anExpiredCustomKeyDoesNotBypassTheNewKeyDirectoryCheck() throws IOException {
        File occupied = worldFolderWithARegionFile("lobby/dimensions/minecraft/custom_arena");
        Path missing = temporary.resolve("lobby/dimensions/custom/arena");
        World world = loadedWorld("custom_arena", missing.toFile());
        when(world.getKey()).thenReturn(new NamespacedKey("custom", "arena"));
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        Path index = temporary.resolve("world-locations.properties");
        new WorldLocations(index).remember(world);
        byte[] previous = Files.readAllBytes(index);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(mock(UnsafeValues.class));
            assertThat(worldService.loadAvailability("custom_arena")).isEqualTo(WorldService.LoadAvailability.MISSING);
            assertThat(worldService.createWorld("custom_arena", World.Environment.NORMAL, WorldType.NORMAL, null))
                    .isEqualTo(WorldService.CreateResult.FAILED);
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
        verify(logger).warn(any(IOException.class), eq("Cannot create world custom_arena: the target dimension already exists or has an invalid key: minecraft:custom_arena"));
        assertThat(missing).doesNotExist();
        assertThat(occupied).isDirectory();
        assertThat(Files.readAllBytes(index)).isEqualTo(previous);
    }

    @Test
    void neverAsksPaperToMigrateAnUnrecordedLegacyDirectoryThroughCreate() throws IOException {
        File oldWorld = worldFolderWithARegionFile("arena");
        Files.createDirectory(temporary.resolve("lobby"));
        UnsafeValues unsafe = mock(UnsafeValues.class);
        when(unsafe.getMainLevelName()).thenReturn("lobby");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            assertThat(worldService.createWorld("arena", World.Environment.NORMAL, WorldType.NORMAL, null))
                    .isEqualTo(WorldService.CreateResult.FAILED);
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
        verify(logger).warn(any(IOException.class), eq("Cannot create world arena: a file or folder with the same name, ignoring case, lies next to the main world in " + temporary));
        assertThat(oldWorld).isDirectory();
    }

    @ParameterizedTest
    @ValueSource(strings = {"environment", "paper-refused", "paper-failed"})
    void everyOtherRefusedCreationLogsItsReason(String cause) throws IOException {
        Path level = Files.createDirectory(temporary.resolve("lobby"));
        Path dimension = level.resolve("dimensions/minecraft/arena");
        var paperFailure = new IllegalStateException("disk failure");
        if (cause.equals("environment")) {
            World world = loadedWorld("arena", dimension.toFile());
            when(world.getUID()).thenReturn(UUID.randomUUID());
            when(world.getEnvironment()).thenReturn(World.Environment.NETHER);
            new WorldLocations(temporary.resolve("world-locations.properties")).remember(world);
            writePaperUuid(dimension, world.getUID());
        }
        UnsafeValues unsafe = mock(UnsafeValues.class);
        when(unsafe.getMainLevelName()).thenReturn("lobby");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            if (cause.equals("paper-failed")) {
                bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenThrow(paperFailure);
            }
            assertThat(worldService.createWorld("arena", World.Environment.NORMAL, WorldType.NORMAL, null))
                    .isEqualTo(WorldService.CreateResult.FAILED);
            assertThat(worldService.createWorld("arena", World.Environment.NORMAL, WorldType.NORMAL, true, "1")).isNull();
        }
        var logged = org.mockito.ArgumentCaptor.forClass(IOException.class);
        verify(logger, org.mockito.Mockito.times(2)).warn(logged.capture(), eq("Cannot create world arena: " + switch (cause) {
            case "environment" -> "its existing save was recorded with environment NETHER";
            case "paper-refused" -> "Paper did not create the world";
            default -> "Paper failed to create the world; see the attached error";
        }));
        if (cause.equals("paper-failed")) {
            assertThat(logged.getAllValues()).allSatisfy(failure -> assertThat(failure).hasCause(paperFailure));
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void creatingFromARedirectedServerPathLogsThePath() throws IOException {
        Path real = Files.createDirectories(temporary.resolve("real/lobby"));
        Path link = Files.createSymbolicLink(temporary.resolve("linked"), real.getParent());
        when(server.getLevelDirectory()).thenReturn(link.resolve("lobby"));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(mock(UnsafeValues.class));
            assertThat(worldService.createWorld("arena", World.Environment.NORMAL, WorldType.NORMAL, null))
                    .isEqualTo(WorldService.CreateResult.FAILED);
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
        verify(logger).warn(any(IOException.class), eq("Cannot create world arena: the target dimension has a redirected or invalid ancestor: "
                + link.resolve("lobby/dimensions/minecraft/arena")));
    }

    @Test
    void neverAsksPaperToMigrateOverAnotherLayoutThroughWizardCreate() throws IOException {
        File oldWorld = worldFolderWithARegionFile("ARENA");
        File savedWorld = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        UnsafeValues unsafe = mock(UnsafeValues.class);
        when(unsafe.getMainLevelName()).thenReturn("lobby");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            assertThat(worldService.createWorld("arena", World.Environment.NORMAL, WorldType.NORMAL, true, "1")).isNull();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
        assertThat(oldWorld).isDirectory();
        assertThat(savedWorld).isDirectory();
    }

    @Test
    void verifiesARecordedWorldsOnDiskUuidBeforeListingOrAskingPaperToLoad() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/worlds/custom_arena");
        World arena = loadedWorld("worlds_custom_arena", folder);
        UUID uuid = UUID.randomUUID();
        when(arena.getUID()).thenReturn(uuid);
        when(arena.getKey()).thenReturn(new NamespacedKey("worlds", "custom_arena"));
        when(arena.getEnvironment()).thenReturn(World.Environment.NETHER);
        new WorldLocations(temporary.resolve("world-locations.properties")).remember(arena);
        writePaperUuid(folder.toPath(), UUID.randomUUID());
        UnsafeValues unsafe = mock(UnsafeValues.class);
        when(unsafe.getMainLevelName()).thenReturn("lobby");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            assertThat(worldService.hasRecordedWorld("worlds_custom_arena")).isFalse();
            assertThat(worldService.recordedWorldNames()).isEmpty();
            assertThat(worldService.loadWorld("worlds_custom_arena")).isFalse();
            assertThat(worldService.deleteWorld("worlds_custom_arena")).isEmpty();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
            verify(query, never()).delete();

            writePaperUuid(folder.toPath(), uuid);
            assertThat(worldService.hasRecordedWorld("WORLDS_CUSTOM_ARENA")).isTrue();
            assertThat(worldService.recordedWorldNames()).containsExactly("worlds_custom_arena");
            bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(call -> {
                WorldCreator creator = call.getArgument(0);
                assertThat(creator.name()).isEqualTo("worlds_custom_arena");
                assertThat(creator.key()).isEqualTo(arena.getKey());
                assertThat(creator.environment()).isEqualTo(World.Environment.NETHER);
                return null;
            });
            assertThat(worldService.loadWorld("WORLDS_CUSTOM_ARENA")).isFalse();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)));
        }
        assertThat(folder).isDirectory();
    }

    @Test
    void rejectsAnUnreproducibleNameAndKeyEvenWithMatchingMetadata() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/worlds/custom_arena");
        World arena = loadedWorld("other_name", folder);
        UUID uuid = UUID.randomUUID();
        when(arena.getUID()).thenReturn(uuid);
        when(arena.getKey()).thenReturn(new NamespacedKey("worlds", "custom_arena"));
        when(arena.getEnvironment()).thenReturn(World.Environment.NETHER);
        new WorldLocations(temporary.resolve("world-locations.properties")).remember(arena);
        writePaperUuid(folder.toPath(), uuid);
        UnsafeValues unsafe = mock(UnsafeValues.class);
        when(unsafe.getMainLevelName()).thenReturn("lobby");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            assertThat(worldService.hasRecordedWorld("other_name")).isFalse();
            assertThat(worldService.recordedWorldNames()).isEmpty();
            assertThat(worldService.loadWorld("other_name")).isFalse();
            assertThat(worldService.deleteWorld("other_name")).isEmpty();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
            verify(query, never()).delete();
        }
    }

    private static void writePaperUuid(Path folder, UUID uuid) throws IOException {
        Path metadata = Files.createDirectories(folder.resolve("data/paper")).resolve("metadata.dat");
        try (var output = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(metadata)))) {
            output.writeByte(10);
            output.writeUTF("");
            output.writeByte(10);
            output.writeUTF("data");
            output.writeByte(11);
            output.writeUTF("uuid");
            output.writeInt(4);
            output.writeLong(uuid.getMostSignificantBits());
            output.writeLong(uuid.getLeastSignificantBits());
            output.writeByte(0);
            output.writeByte(0);
        }
    }

    private static World loadedWorld(String name, File folder) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        when(world.getKey()).thenReturn(NamespacedKey.minecraft(name));
        when(world.getWorldFolder()).thenReturn(folder);
        when(world.getPlayers()).thenReturn(Collections.emptyList());
        return world;
    }
}
