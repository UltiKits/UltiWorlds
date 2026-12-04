package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.testsupport.SharedSqliteDatabase;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.interfaces.Query;
import com.ultikits.ultitools.interfaces.impl.logger.PluginLogger;

import org.bukkit.Bukkit;
import org.bukkit.Location;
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
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@code /world delete} typed in another letter case removes the world's own folder
 * (UltiKits/UltiWorlds#52). {@code Bukkit#getWorld} finds a loaded world ignoring case, but the
 * folder was looked up under the typed text: on a case-sensitive filesystem there is no such
 * folder, nothing was removed, and the deletion was reported as done.
 *
 * <p>The folder is a real temporary directory, so the assertion reads the filesystem. On a
 * case-insensitive filesystem the typed text resolves to the real folder and the scenario cannot
 * go wrong, which is why the test names the world's own folder explicitly.
 */
@DisplayName("/world delete removes the world's own folder when the name is typed in another case (UltiWorlds#52)")
class WorldServiceDeleteFolderCaseTest {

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
    @DisplayName("a loaded world typed in another case: its own folder is removed, and the deletion is reported")
    void loadedWorldTypedInAnotherCase() throws IOException {
        File folder = worldFolderWithARegionFile("myworld");
        World myworld = loadedWorld("myworld", folder);
        World lobby = mock(World.class);
        when(lobby.getSpawnLocation()).thenReturn(mock(Location.class));
        boolean deleted;
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("MYWORLD")).thenReturn(myworld);
            bukkit.when(() -> Bukkit.getWorld("myworld")).thenReturn(myworld);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(lobby);
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);
            bukkit.when(() -> Bukkit.unloadWorld(any(World.class), any(Boolean.class))).thenReturn(true);

            deleted = worldService.deleteWorld("MYWORLD");
        }

        assertThat(deleted).isTrue();
        assertThat(folder).doesNotExist();
    }

    @Test
    void reportsSuccessOnlyAfterRemovingTheFolderPaperActuallyUses() throws IOException {
        File worldFolder = worldFolderWithARegionFile("lobby/dimensions/minecraft/myworld");
        World loaded = loadedWorld("myworld", worldFolder);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);
            bukkit.when(() -> Bukkit.getWorld("myworld")).thenReturn(loaded);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(loaded, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("myworld")).isTrue();
        }

        assertThat(worldFolder).doesNotExist();
        assertThat(new File(container, "lobby")).isDirectory();
        verify(query).delete();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void deletesAHistoricalWorldWithADotInItsNameWithoutFollowingLinksInsideIt() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/historical.map");
        Path outside = Files.writeString(temporary.resolve("keep.txt"), "not a world file");
        Files.createSymbolicLink(folder.toPath().resolve("linked-file"), outside);
        World loaded = loadedWorld("historical.map", folder);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("historical.map")).thenReturn(loaded);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(loaded, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("historical.map")).isTrue();
        }
        assertThat(folder).doesNotExist();
        assertThat(outside).hasContent("not a world file");
        verify(query).delete();
    }

    @Test
    void removesOnlyTheCanonicalSettingsRowWhenTheCallerUsesAnotherCase() throws Exception {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/myworld");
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
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("MYWORLD")).isTrue();
        }

        assertThat(folder).doesNotExist();
        assertThat(database.openAs(WorldSettings.class).getAll()).extracting(WorldSettings::getWorldName)
                .containsExactly("MYWORLD");
    }

    @Test
    void refusesAnUnloadedWorldWithoutVerifiedIdentity() throws IOException {
        File folder = worldFolderWithARegionFile("oldworld");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);

            assertThat(worldService.deleteWorld("oldworld")).isFalse();
        }

        assertThat(folder).isDirectory();
        verify(query, never()).delete();
    }

    @Test
    void refusesALoadedWorldIfItsReportedPathHasNoDirectoryEntry() {
        World loaded = loadedWorld("myworld", new File(container, "lobby/dimensions/minecraft/myworld"));

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);
            bukkit.when(() -> Bukkit.getWorld("myworld")).thenReturn(loaded);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(loaded, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("myworld")).isFalse();
        }

        verify(query, never()).delete();
    }

    @ParameterizedTest
    @ValueSource(strings = {"lobby", "another-save/arena", "lobby/dimensions/minecraft/not-arena"})
    void refusesPathsThatCannotBelongToTheRequestedWorld(String path) throws IOException {
        File reported = worldFolderWithARegionFile(path);
        World world = loadedWorld("arena", reported);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false), never());
        }
        assertThat(reported.toPath().resolve("region/r.0.0.mca")).isRegularFile();
        verify(query, never()).delete();
    }

    @Test
    void doesNotDeleteAnUnloadedNestedDimensionWithItsParent() throws IOException {
        File parent = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        File nested = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena/subworld");
        writePaperUuid(nested.toPath(), UUID.randomUUID());
        World world = loadedWorld("arena", parent);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false), never());
        }
        assertThat(parent.toPath().resolve("region/r.0.0.mca")).isRegularFile();
        assertThat(nested.toPath().resolve("region/r.0.0.mca")).isRegularFile();
        verify(query, never()).delete();
    }

    @Test
    void refusesTwoLayoutsForTheSameWorldName() throws IOException {
        File savedWorld = worldFolderWithARegionFile("lobby/dimensions/minecraft/myworld");
        File oldWorld = worldFolderWithARegionFile("myworld");
        World loaded = loadedWorld("myworld", savedWorld);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);
            bukkit.when(() -> Bukkit.getWorld("myworld")).thenReturn(loaded);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(loaded, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("myworld")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(loaded, false), never());
        }

        assertThat(savedWorld).isDirectory();
        assertThat(oldWorld).isDirectory();
        verify(query, never()).delete();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void refusesAReportedDirectoryThroughASymbolicAncestor() throws IOException {
        File otherWorld = worldFolderWithARegionFile("other/minecraft/myworld");
        File levelDirectory = new File(container, "lobby");
        assertThat(levelDirectory.mkdirs()).isTrue();
        Files.createSymbolicLink(new File(levelDirectory, "dimensions").toPath(), new File(container, "other").toPath());
        World loaded = loadedWorld("myworld", new File(levelDirectory, "dimensions/minecraft/myworld"));

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(Bukkit::getWorldContainer).thenReturn(container);
            bukkit.when(() -> Bukkit.getWorld("myworld")).thenReturn(loaded);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(loaded, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("myworld")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(loaded, false), never());
        }

        assertThat(otherWorld).isDirectory();
        verify(query, never()).delete();
    }

    @Test
    void keepsTheDirectoryAndSettingsIfPaperRefusesUnload() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(false);
            assertThat(worldService.deleteWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false));
        }
        assertThat(folder).isDirectory();
        verify(query, never()).delete();
    }

    @Test
    void refusesSuccessIfTheDirectoryStillExistsAfterRemovingIt() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<WorldLocations> locations = mockStatic(WorldLocations.class, invocation ->
                     invocation.getMethod().getName().equals("removeDirectory") ? null : invocation.callRealMethod())) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false));
            locations.verify(() -> WorldLocations.removeDirectory(folder.toPath()));
            verify(logger).warn(contains("settings were kept"));
        }
        assertThat(folder).isDirectory();
        verify(query, never()).delete();
    }

    @Test
    void preservesSettingsIfTheFilesystemThrowsDuringDeletion() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        IOException failure = new IOException("not writable");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<WorldLocations> locations = mockStatic(WorldLocations.class, invocation -> {
                 if (invocation.getMethod().getName().equals("removeDirectory")) {
                     throw failure;
                 }
                 return invocation.callRealMethod();
             })) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

            assertThat(worldService.deleteWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false));
            locations.verify(() -> WorldLocations.removeDirectory(folder.toPath()));
            verify(logger).warn(org.mockito.ArgumentMatchers.eq(failure), contains("settings were kept"));
        }
        assertThat(folder.toPath().resolve("region/r.0.0.mca")).isRegularFile();
        verify(query, never()).delete();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void neverFollowsASymbolicLinkIntroducedDuringUnload() throws IOException {
        File folder = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", folder);
        Path original = folder.toPath().resolveSibling("kept-original");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenAnswer(call -> {
                Files.move(folder.toPath(), original);
                Files.createSymbolicLink(folder.toPath(), original);
                return true;
            });
            assertThat(worldService.deleteWorld("arena")).isFalse();
        }
        assertThat(Files.isSymbolicLink(folder.toPath())).isTrue();
        assertThat(original).isDirectory();
        verify(query, never()).delete();
    }

    @Test
    void refusesAReportedLegacyDirectoryWhenItsDimensionAlsoExists() throws IOException {
        File oldWorld = worldFolderWithARegionFile("arena");
        File savedWorld = worldFolderWithARegionFile("lobby/dimensions/minecraft/arena");
        World world = loadedWorld("arena", oldWorld);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(mock(World.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);
            assertThat(worldService.deleteWorld("arena")).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false), never());
        }
        assertThat(oldWorld).isDirectory();
        assertThat(savedWorld).isDirectory();
        verify(query, never()).delete();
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
            assertThat(worldService.createWorld("arena", World.Environment.NORMAL, WorldType.NORMAL, null)).isFalse();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
        assertThat(oldWorld).isDirectory();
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
            assertThat(worldService.deleteWorld("worlds_custom_arena")).isFalse();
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
            assertThat(worldService.deleteWorld("other_name")).isFalse();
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
