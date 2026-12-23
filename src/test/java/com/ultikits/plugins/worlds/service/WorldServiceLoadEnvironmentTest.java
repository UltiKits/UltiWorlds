package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.testsupport.PaperWorldMetadata;
import com.ultikits.plugins.worlds.testsupport.SharedSqliteDatabase;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.interfaces.impl.logger.PluginLogger;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.UnsafeValues;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
        when(plugin.getLogger()).thenReturn(mock(PluginLogger.class));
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
            beforeRestart.getOrCreateSettings(NAME);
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
            assertThat(afterRestart.availableWorld("ARENA")).isEqualTo(NAME);
            assertThat(afterRestart.loadWorld("ARENA")).isTrue();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)));
            assertThat(database.openAs(WorldSettings.class).getAll()).extracting(WorldSettings::getWorldName)
                    .containsExactly(NAME);

            // What /world delete leaves behind: a verified save and its record, but no settings.
            database.openAs(WorldSettings.class).query().where("world_name").eq(NAME).delete();
            assertThat(afterRestart.recordedWorldNames()).containsExactly(NAME);
            assertThat(afterRestart.availableWorld(NAME)).isNull();
            bukkit.when(() -> Bukkit.getWorld("ARENA")).thenReturn(world);
            assertThat(afterRestart.availableWorld("ARENA")).isEqualTo(NAME);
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

            assertThat(service.createWorld(NAME, World.Environment.THE_END, WorldType.FLAT, null))
                    .isEqualTo(WorldService.CreateResult.CREATED);
            assertThat(new WorldLocations(index).lookup(NAME).uuid()).isEqualTo(world.getUID());
            PaperWorldMetadata.writeUuid(dimension, world.getUID());

            var reopened = service.createWorld(NAME, World.Environment.THE_END, WorldType.FLAT, false, "77");
            assertThat(reopened).isNotNull();
            assertThat(reopened.world()).isSameAs(world);
            assertThat(reopened.openedExisting()).isTrue();
            assertThat(new WorldLocations(index).lookup(NAME).environment()).isEqualTo(World.Environment.THE_END);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"DIM-1/region", "DIM1/region", "region"})
    void refusesOldLayoutMarkersWithoutUid(String marker) throws Exception {
        Path legacy = legacySave(UUID.randomUUID(), marker);
        Files.delete(legacy.resolve("uid.dat"));
        var database = SharedSqliteDatabase.in(temporary);
        try (var bukkit = paper()) {
            WorldService service = service(database);
            assertThat(service.recordedWorldNames()).isEmpty();
            assertThat(service.loadWorld(NAME)).isFalse();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
            verify(plugin.getLogger()).warn(any(IOException.class), contains("legacy uid.dat is missing"));
            assertThat(database.openAs(WorldSettings.class).getAll()).isEmpty();
            assertThat(legacy.resolve("level.dat")).isRegularFile();
            assertThat(dimension).doesNotExist();
        }
    }

    @ParameterizedTest
    @EnumSource(value = World.Environment.class, names = {"NORMAL", "NETHER", "THE_END"})
    void importsOnlyAfterPaperReportsTheLegacyUuidAndNewDimension(World.Environment environment) throws Exception {
        UUID originalId = UUID.randomUUID();
        String region = switch (environment) {
            case NETHER -> "DIM-1/region";
            case THE_END -> "DIM1/region";
            default -> "region";
        };
        Path legacy = legacySave(originalId, region);
        World migrated = paperWorld(environment, originalId);
        try (var bukkit = paper()) {
            WorldService service = service(SharedSqliteDatabase.in(temporary));
            bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(invocation -> {
                WorldCreator creator = invocation.getArgument(0);
                assertThat(creator.name()).isEqualTo(NAME);
                assertThat(creator.key()).isEqualTo(KEY);
                assertThat(creator.environment()).isEqualTo(environment);
                simulatePaperMigration(legacy);
                return migrated;
            });
            assertThat(service.recordedWorldNames()).isEmpty();
            assertThat(service.loadAvailability(NAME)).isEqualTo(WorldService.LoadAvailability.AVAILABLE);
            assertThat(index).doesNotExist();
            assertThat(service.deleteWorld(NAME)).isEmpty();
            assertThat(legacy.resolve("uid.dat")).isRegularFile();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());

            assertThat(service.loadWorld(NAME)).isTrue();
            assertThat(new WorldLocations(index).lookup(NAME)).isEqualTo(
                    new WorldLocations.Identity(NAME, KEY, originalId, environment));
            assertThat(dimension).isDirectory();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ambiguous", "no-region", "dual-layout", "other-namespace", "bad-uid", "damaged-index"})
    void refusesAnUnverifiableLegacySaveBeforeAskingPaper(String condition) throws Exception {
        Path legacy = legacySave(UUID.randomUUID(), condition.equals("no-region") ? "data" : "region");
        switch (condition) {
            case "ambiguous" -> Files.createDirectories(legacy.resolve("DIM-1/region"));
            case "dual-layout" -> Files.createDirectories(dimension);
            case "other-namespace" -> Files.createDirectories(temporary.resolve("world/dimensions/custom/ARENA"));
            case "bad-uid" -> Files.write(legacy.resolve("uid.dat"), new byte[17]);
            case "damaged-index" -> Files.writeString(index, NAME + ".name=" + NAME);
        }
        try (var bukkit = paper()) {
            assertThat(service(SharedSqliteDatabase.in(temporary)).loadWorld(NAME)).isFalse();
            assertThat(legacy.resolve("uid.dat")).isRegularFile();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
            verify(plugin.getLogger()).warn(any(IOException.class), contains(NAME));
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void refusesToImportThroughARedirectedTargetNamespace() throws Exception {
        legacySave(UUID.randomUUID(), "region");
        Files.createDirectories(dimension.getParent().getParent());
        Files.createSymbolicLink(dimension.getParent(), Files.createDirectory(temporary.resolve("outside")));
        try (var bukkit = paper()) {
            assertThat(service(SharedSqliteDatabase.in(temporary)).loadWorld(NAME)).isFalse();
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"recorded-uuid", "legacy-uuid", "legacy-path"})
    void unloadsAMismatchedWorldWithoutSavingAndDoesNotRecordIt(String mismatch) throws Exception {
        UUID originalId = UUID.randomUUID();
        boolean recorded = mismatch.equals("recorded-uuid");
        World world = paperWorld(World.Environment.NORMAL,
                mismatch.equals("legacy-path") ? originalId : UUID.randomUUID());
        Path legacy = recorded ? null : legacySave(originalId, "region");
        byte[] before = null;
        if (recorded) {
            PaperWorldMetadata.writeUuid(dimension, originalId);
            new WorldLocations(index).remember(paperWorld(World.Environment.NORMAL, originalId));
            before = Files.readAllBytes(index);
        }
        if (mismatch.equals("legacy-path")) {
            when(world.getWorldFolder()).thenReturn(legacy.toFile());
        }
        var database = SharedSqliteDatabase.in(temporary);
        try (var bukkit = paper()) {
            bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(invocation -> {
                if (legacy != null) {
                    simulatePaperMigration(legacy);
                }
                return world;
            });
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);
            assertThat(service(database).loadWorld(NAME)).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false));
            verify(plugin.getLogger()).warn(contains("Paper returned"));
            assertThat(database.openAs(WorldSettings.class).getAll()).isEmpty();
            if (recorded) {
                assertThat(Files.readAllBytes(index)).isEqualTo(before);
            } else {
                assertThat(index).doesNotExist();
                assertThat(dimension.resolve("level.dat")).isRegularFile();
            }
        }
    }

    @Test
    void unloadsTheImportedWorldWithoutSavingIfRememberFails() throws Exception {
        UUID originalId = UUID.randomUUID();
        Path legacy = legacySave(originalId, "region");
        World world = paperWorld(World.Environment.NORMAL, originalId);
        var database = SharedSqliteDatabase.in(temporary);
        try (var bukkit = paper()) {
            bukkit.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(invocation -> {
                simulatePaperMigration(legacy);
                Files.createDirectory(index);
                return world;
            });
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

            assertThat(service(database).loadWorld(NAME)).isFalse();
            bukkit.verify(() -> Bukkit.unloadWorld(world, false));
            verify(plugin.getLogger()).warn(any(IOException.class), contains("the world location index is not a regular file"));
            assertThat(database.openAs(WorldSettings.class).getAll()).isEmpty();
            assertThat(index).isEmptyDirectory();
            assertThat(dimension.resolve("level.dat")).isRegularFile();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "en, 'Cannot verify or load world arena: no verified location record or legacy sibling save. If Paper already migrated the save, check dimensions/ and the pre-upgrade backup.'",
            "zh, 无法验证或加载世界 arena：没有可验证的位置记录，也没有旧版同级存档。若 Paper 已迁移存档，请检查 dimensions/ 和升级前的备份。"
    })
    void explainsWhyAnAlreadyMigratedUnrecordedWorldCannotBeRetried(String language, String warning) throws Exception {
        PaperWorldMetadata.writeUuid(dimension, UUID.randomUUID());
        UltiWorldsTestHelper.useLanguage(language);
        try (var bukkit = paper()) {
            WorldService service = service(SharedSqliteDatabase.in(temporary));

            assertThat(service.loadAvailability(NAME)).isEqualTo(WorldService.LoadAvailability.UNVERIFIED);
            assertThat(service.loadWorld(NAME)).isFalse();
            verify(plugin.getLogger(), times(2)).warn(warning);
            bukkit.verify(() -> Bukkit.createWorld(any(WorldCreator.class)), never());
            assertThat(index).doesNotExist();
            assertThat(dimension.resolve("data/paper/metadata.dat")).isRegularFile();
        } finally {
            UltiWorldsTestHelper.useLanguage("en");
        }
    }

    private void simulatePaperMigration(Path legacy) throws IOException {
        Files.createDirectories(dimension.getParent());
        Files.move(legacy, dimension);
    }

    private Path legacySave(UUID uuid, String region) throws IOException {
        Path legacy = temporary.resolve(NAME);
        Files.createDirectories(temporary.resolve("world"));
        Files.createDirectories(legacy.resolve(region));
        Files.createFile(legacy.resolve("level.dat"));
        try (var output = new DataOutputStream(Files.newOutputStream(legacy.resolve("uid.dat")))) {
            output.writeLong(uuid.getMostSignificantBits());
            output.writeLong(uuid.getLeastSignificantBits());
        }
        return legacy;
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
        UltiWorldsTestHelper.setField(service, "messages", UltiWorldsTestHelper.messages());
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
