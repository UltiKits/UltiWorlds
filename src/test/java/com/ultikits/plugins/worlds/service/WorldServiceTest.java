package com.ultikits.plugins.worlds.service;

import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.interfaces.Query;

import com.ultikits.plugins.worlds.listener.WorldListener;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.never;

/**
 * Tests for WorldService.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@DisplayName("WorldService Tests")
class WorldServiceTest {

    private WorldService worldService;
    private WorldConfig mockConfig;
    private DataOperator<WorldSettings> mockDataOperator;

    @BeforeEach
    void setUp() throws Exception {
        UltiWorldsTestHelper.setUp();
        UltiToolsPlugin mockPlugin = UltiWorldsTestHelper.getMockPlugin();

        worldService = new WorldService();
        mockConfig = UltiWorldsTestHelper.createDefaultConfig();
        mockDataOperator = mock(DataOperator.class);

        UltiWorldsTestHelper.setField(worldService, "config", mockConfig);
        UltiWorldsTestHelper.setField(worldService, "dataOperator", mockDataOperator);
        UltiWorldsTestHelper.setField(worldService, "plugin", mockPlugin);
        UltiWorldsTestHelper.setField(worldService, "messages", UltiWorldsTestHelper.messages());

        when(mockPlugin.getDataOperator(WorldSettings.class)).thenReturn(mockDataOperator);
        // A write that matched its stored row: the counted update reports one row written. An
        // unstubbed int on a Mockito mock is 0, which is the "no such row" answer.
        when(mockDataOperator.updateCounted(any())).thenReturn(1);
        // A settings change is a conditional write since UltiKits/UltiWorlds#55 (maintainer decision
        // 2026-10-06 00:04); an unstubbed boolean is false, which is the "another writer changed the
        // row" answer, so a write with no other writer is stubbed to apply.
        lenient().when(mockDataOperator.updateIf(any(), any(com.ultikits.ultitools.entities.WhereCondition[].class)))
            .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        UltiWorldsTestHelper.tearDown();
    }

    /**
     * Helper to mock a query chain that returns a specific result.
     */
    @SuppressWarnings("unchecked")
    private Query<WorldSettings> mockQueryReturning(WorldSettings result) {
        Query<WorldSettings> mockQuery = mock(Query.class);
        when(mockDataOperator.query()).thenReturn(mockQuery);
        when(mockQuery.where(anyString())).thenReturn(mockQuery);
        when(mockQuery.eq(any())).thenReturn(mockQuery);
        when(mockQuery.first()).thenReturn(result);
        when(mockQuery.delete()).thenReturn(result != null ? 1 : 0);
        return mockQuery;
    }

    @Nested
    @DisplayName("Settings Management")
    class SettingsManagement {

        @Test
        @DisplayName("getOrCreateSettings should return cached settings")
        void getOrCreateSettingsCached() {
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(settings);

            WorldSettings result1 = worldService.getOrCreateSettings("world");
            WorldSettings result2 = worldService.getOrCreateSettings("world");

            assertThat(result1).isSameAs(result2);
            assertThat(result1).isSameAs(settings);
            verify(mockDataOperator, times(1)).query();
        }

        @Test
        @DisplayName("getOrCreateSettings should create new settings when not exists")
        void getOrCreateSettingsNew() {
            mockQueryReturning(null);

            WorldSettings result = worldService.getOrCreateSettings("new_world");

            assertThat(result.getWorldName()).isEqualTo("new_world");
            verify(mockDataOperator).insert(any(WorldSettings.class));
        }

        @Test
        @DisplayName("changeSettings writes the changed row conditionally and caches it (UltiWorlds#55)")
        void changeSettings() throws Exception {
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(settings);

            WorldSettings held = worldService.changeSettings("world", s -> s.setPvpEnabled(false));

            assertThat(held.isPvpEnabled()).isFalse();
            verify(mockDataOperator).updateIf(same(settings), any(com.ultikits.ultitools.entities.WhereCondition[].class));
            verify(mockDataOperator, never()).updateCounted(any());
            assertThat(worldService.getOrCreateSettings("world")).isSameAs(held);
        }
    }

    @Nested
    @DisplayName("World Access Control")
    class WorldAccessControl {

        @Test
        @DisplayName("canEnterWorld should return true for normal world")
        void canEnterWorldNormal() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "world");

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("canEnterWorld should return false for blocked world without permission")
        void canEnterWorldBlocked() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.hasPermission("ultiworlds.bypass.blocked")).thenReturn(false);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("blocked_world");
            settings.setBlocked(true);
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "blocked_world");

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("canEnterWorld should return true for blocked world with bypass permission")
        void canEnterWorldBlockedWithPermission() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.hasPermission("ultiworlds.bypass.blocked")).thenReturn(true);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("blocked_world");
            settings.setBlocked(true);
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "blocked_world");

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("canEnterWorld should return false for locked world without permission")
        void canEnterWorldLocked() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.hasPermission("ultiworlds.bypass.locked")).thenReturn(false);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("locked_world");
            settings.setLocked(true);
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "locked_world");

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("canEnterWorld should check per-world permission when enabled")
        void canEnterWorldPerWorldPermission() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.hasPermission("ultiworlds.world.special")).thenReturn(false);
            when(player.hasPermission("ultiworlds.world.*")).thenReturn(false);
            when(mockConfig.isPermissionPerWorld()).thenReturn(true);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("special");
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "special");

            assertThat(result).isFalse();
        }
    }

    @Nested
    @DisplayName("Configuration Access")
    class ConfigurationAccess {

        @Test
        @DisplayName("getConfig should return configuration")
        void getConfig() {
            WorldConfig config = worldService.getConfig();

            assertThat(config).isSameAs(mockConfig);
        }
    }

    @Nested
    @DisplayName("World Lists")
    class WorldLists {

        @Test
        @DisplayName("getAllWorlds should return all worlds from Bukkit")
        void getAllWorlds() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world1 = mock(World.class);
                World world2 = mock(World.class);
                List<World> worlds = Arrays.asList(world1, world2);

                bukkit.when(Bukkit::getWorlds).thenReturn(worlds);

                List<World> result = worldService.getAllWorlds();

                assertThat(result).hasSize(2);
                assertThat(result).containsExactly(world1, world2);
            }
        }

        @Test
        @DisplayName("getVisibleWorlds should filter hidden worlds")
        void getVisibleWorlds() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world1 = mock(World.class);
                World world2 = mock(World.class);
                World world3 = mock(World.class);
                when(world1.getName()).thenReturn("world1");
                when(world2.getName()).thenReturn("world2");
                when(world3.getName()).thenReturn("world3");

                List<World> worlds = Arrays.asList(world1, world2, world3);
                bukkit.when(Bukkit::getWorlds).thenReturn(worlds);

                WorldSettings settings1 = UltiWorldsTestHelper.createSampleWorldSettings("world1");
                settings1.setHidden(false);
                WorldSettings settings2 = UltiWorldsTestHelper.createSampleWorldSettings("world2");
                settings2.setHidden(true);
                WorldSettings settings3 = UltiWorldsTestHelper.createSampleWorldSettings("world3");
                settings3.setHidden(false);

                @SuppressWarnings("unchecked")
                Query<WorldSettings> mockQuery = mock(Query.class);
                when(mockDataOperator.query()).thenReturn(mockQuery);
                when(mockQuery.where(anyString())).thenReturn(mockQuery);
                when(mockQuery.eq(any())).thenReturn(mockQuery);
                when(mockQuery.first())
                        .thenReturn(settings1)
                        .thenReturn(settings2)
                        .thenReturn(settings3);

                List<World> result = worldService.getVisibleWorlds();

                assertThat(result).hasSize(2);
                assertThat(result).containsExactly(world1, world3);
            }
        }

        @Test
        @DisplayName("getAllWorlds should return empty list when no worlds")
        void getAllWorldsEmpty() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.emptyList());

                List<World> result = worldService.getAllWorlds();

                assertThat(result).isEmpty();
            }
        }

        @Test
        @DisplayName("getVisibleWorlds should return empty when all hidden")
        void getVisibleWorldsAllHidden() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world1 = mock(World.class);
                when(world1.getName()).thenReturn("world1");

                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(world1));

                WorldSettings settings1 = UltiWorldsTestHelper.createSampleWorldSettings("world1");
                settings1.setHidden(true);

                mockQueryReturning(settings1);

                List<World> result = worldService.getVisibleWorlds();

                assertThat(result).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("Teleport to World")
    class TeleportToWorld {

        @Test
        @DisplayName("teleportToWorld should return false when world not found")
        void teleportToWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                boolean result = worldService.teleportToWorld(player, "unknown");

                assertThat(result).isFalse();
                verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));
            }
        }

        @Test
        @DisplayName("teleportToWorld should return false when world is blocked and player has no permission")
        void teleportToWorldBlocked() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("blocked_world")).thenReturn(world);
                when(world.getName()).thenReturn("blocked_world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
                when(player.hasPermission("ultiworlds.bypass.blocked")).thenReturn(false);

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("blocked_world");
                settings.setBlocked(true);
                mockQueryReturning(settings);

                boolean result = worldService.teleportToWorld(player, "blocked_world");

                assertThat(result).isFalse();
                verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));
            }
        }

        @Test
        @DisplayName("teleportToWorld should return false when world is locked and player has no permission")
        void teleportToWorldLocked() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("locked_world")).thenReturn(world);
                when(world.getName()).thenReturn("locked_world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
                when(player.hasPermission("ultiworlds.bypass.locked")).thenReturn(false);

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("locked_world");
                settings.setLocked(true);
                mockQueryReturning(settings);

                boolean result = worldService.teleportToWorld(player, "locked_world");

                assertThat(result).isFalse();
                verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));
            }
        }

        @Test
        @DisplayName("teleportToWorld should return false when per-world permission check fails")
        void teleportToWorldPermissionFail() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("special")).thenReturn(world);
                when(world.getName()).thenReturn("special");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
                when(player.hasPermission("ultiworlds.world.special")).thenReturn(false);
                when(player.hasPermission("ultiworlds.world.*")).thenReturn(false);
                when(mockConfig.isPermissionPerWorld()).thenReturn(true);

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("special");
                mockQueryReturning(settings);

                boolean result = worldService.teleportToWorld(player, "special");

                assertThat(result).isFalse();
                verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));
            }
        }

        @Test
        @DisplayName("teleportToWorld should return false when on cooldown")
        void teleportToWorldCooldown() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                mockQueryReturning(settings);

                when(mockConfig.getTpCooldown()).thenReturn(10);

                // Set a cooldown
                worldService.setTpCooldown(player.getUniqueId());

                boolean result = worldService.teleportToWorld(player, "world");

                assertThat(result).isFalse();
                verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));
            }
        }

        @Test
        @DisplayName("teleportToWorld should use custom spawn location when configured and spawnX != 0")
        void teleportToWorldCustomSpawn() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setSpawnX(100.5);
                settings.setSpawnY(64.0);
                settings.setSpawnZ(-200.5);
                settings.setSpawnYaw(90.0f);
                settings.setSpawnPitch(45.0f);
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(true);
                when(mockConfig.getTpCooldown()).thenReturn(0);

                boolean result = worldService.teleportToWorld(player, "world");

                assertThat(result).isTrue();
                ArgumentCaptor<Location> captor = ArgumentCaptor.forClass(Location.class);
                verify(player).teleport(captor.capture());
                Location loc = captor.getValue();
                assertThat(loc.getX()).isEqualTo(100.5);
                assertThat(loc.getY()).isEqualTo(64.0);
                assertThat(loc.getZ()).isEqualTo(-200.5);
                verify(player, atLeastOnce()).sendMessage(any(net.kyori.adventure.text.Component.class));
            }
        }

        @ParameterizedTest
        @CsvSource({"0,64,12.5,0,0", "0,64,0,0,0", "0,0,-3,0,0", "0,0,0,90,0", "0,0,0,0,45", "5,0,0,0,0"})
        @DisplayName("teleportToWorld uses a stored spawn whose X is 0 (UltiWorlds#142)")
        void teleportToWorldSpawnOnAnAxis(double x, double y, double z, float yaw, float pitch) {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");
                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
                mockQueryReturning(null);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                Location stored = new Location(world, x, y, z, yaw, pitch);
                worldService.setWorldSpawn("world", stored);

                assertThat(worldService.teleportToWorld(player, "world")).isTrue();
                verify(player).teleport(stored);
            }
        }

        @Test
        @DisplayName("teleportToWorld should use world spawn when no spawn was stored")
        void teleportToWorldDefaultSpawn() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setSpawnY(0); // every spawn field at its initial value: no custom spawn
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(true);
                when(mockConfig.getTpCooldown()).thenReturn(0);

                boolean result = worldService.teleportToWorld(player, "world");

                assertThat(result).isTrue();
                verify(player).teleport(spawnLocation);
            }
        }

        @Test
        @DisplayName("teleportToWorld should use world spawn when useSpawnLocation is false")
        void teleportToWorldNoSpawnLocation() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);

                boolean result = worldService.teleportToWorld(player, "world");

                assertThat(result).isTrue();
                verify(player).teleport(spawnLocation);
            }
        }

        @Test
        @DisplayName("a refused teleport starts no cooldown, runs no command and is reported (UltiWorlds#140)")
        void refusedTeleport() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");
                when(world.getSpawnLocation()).thenReturn(mock(Location.class));
                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
                when(player.teleport(any(Location.class))).thenReturn(false);
                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDisplayName("&cArena");
                settings.setPostTeleportCommands("say hi");
                mockQueryReturning(settings);

                assertThat(worldService.teleportToWorld(player, "world")).isFalse();

                assertThat(worldService.canTeleport(player.getUniqueId())).isTrue();
                bukkit.verify(() -> Bukkit.dispatchCommand(any(), anyString()), never());
                var sent = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player).sendMessage(sent.capture());
                assertThat(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                        .serialize(sent.getValue())).isEqualTo("You could not be teleported to world Arena.");
            }
        }

        @Test
        @DisplayName("teleportToWorld should use world name when displayName is null")
        void teleportToWorldNullDisplayName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDisplayName(null);
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);

                boolean result = worldService.teleportToWorld(player, "world");

                assertThat(result).isTrue();
                // The display name fallback should use "world" instead of null
                verify(player, atLeastOnce()).sendMessage(any(net.kyori.adventure.text.Component.class));
            }
        }

        @Test
        @DisplayName("teleportToWorld should succeed for allowed world with bypass permission")
        void teleportToWorldBlockedBypass() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("blocked_world")).thenReturn(world);
                when(world.getName()).thenReturn("blocked_world");

                Player player = UltiWorldsTestHelper.createMockPlayer("Admin", UUID.randomUUID());
                when(player.hasPermission("ultiworlds.bypass.blocked")).thenReturn(true);

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("blocked_world");
                settings.setBlocked(true);
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);

                boolean result = worldService.teleportToWorld(player, "blocked_world");

                assertThat(result).isTrue();
            }
        }
    }

    @Nested
    @DisplayName("Create World")
    class CreateWorldTests {

        @Test
        @DisplayName("createWorld with generator should refuse an already loaded world")
        void createWorldAlreadyExists() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World existingWorld = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("existing")).thenReturn(existingWorld);
                when(existingWorld.getName()).thenReturn("existing");

                var result = worldService.createWorld("existing",
                        World.Environment.NORMAL, WorldType.NORMAL, null);

                assertThat(result).isEqualTo(WorldService.CreateResult.FAILED);
                verifyCreationWarning("Cannot create world existing: a world with this name is already loaded");
            }
        }

        @Test
        @DisplayName("createWorld with full options should return null when world already exists")
        void createWorldFullAlreadyExists() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World existingWorld = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("existing")).thenReturn(existingWorld);
                when(existingWorld.getName()).thenReturn("existing");

                var result = worldService.createWorld("existing",
                        World.Environment.NORMAL, WorldType.NORMAL, true, "123");

                assertThat(result).isNull();
                verifyCreationWarning("Cannot create world existing: a world with this name is already loaded");
            }
        }

        private void verifyCreationWarning(String line) {
            verify(UltiWorldsTestHelper.getMockLogger()).warn(any(java.io.IOException.class), eq(line));
        }

        @Test
        @DisplayName("createWorld with generator should refuse a name outside the legal world-name form")
        void createWorldRejectsAnIllegalName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                var result = worldService.createWorld("bad/name",
                        World.Environment.NORMAL, WorldType.NORMAL, null);

                assertThat(result).isEqualTo(WorldService.CreateResult.FAILED);
                bukkit.verify(() -> Bukkit.getWorld(anyString()), never());
                verifyCreationWarning("Cannot create world bad/name: invalid world name");
            }
        }

        @Test
        @DisplayName("createWorld with full options should refuse a name outside the legal world-name form")
        void createWorldFullRejectsAnIllegalName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                var result = worldService.createWorld("bad/name",
                        World.Environment.NORMAL, WorldType.NORMAL, true, "123");

                assertThat(result).isNull();
                bukkit.verify(() -> Bukkit.getWorld(anyString()), never());
                verifyCreationWarning("Cannot create world bad/name: invalid world name");
            }
        }
    }

    @Nested
    @DisplayName("Unload World")
    class UnloadWorldTests {

        @Test
        @DisplayName("unloadWorld should return false when world not found")
        void unloadWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                boolean result = worldService.unloadWorld("unknown", true);

                assertThat(result).isFalse();
            }
        }

        @Test
        @DisplayName("unloadWorld should teleport players to default world first")
        void unloadWorldTeleportPlayers() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                World defaultWorld = mock(World.class);
                Location defaultSpawn = mock(Location.class);
                when(defaultWorld.getSpawnLocation()).thenReturn(defaultSpawn);

                Player playerInWorld = UltiWorldsTestHelper.createMockPlayer("P1", UUID.randomUUID());
                when(world.getPlayers()).thenReturn(Collections.singletonList(playerInWorld));

                bukkit.when(() -> Bukkit.getWorld("myworld")).thenReturn(world);
                when(world.getName()).thenReturn("myworld");
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(defaultWorld);
                when(defaultWorld.getName()).thenReturn("world");
                bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);

                when(mockConfig.getDefaultWorld()).thenReturn("world");

                boolean result = worldService.unloadWorld("myworld", true);

                verify(playerInWorld).teleport(defaultSpawn);
                verify(playerInWorld).sendMessage(any(net.kyori.adventure.text.Component.class));
                assertThat(result).isTrue();
            }
        }

        @Test
        @DisplayName("unloadWorld should use first world as fallback when default not found")
        void unloadWorldFallbackDefault() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                World fallbackWorld = mock(World.class);
                Location fallbackSpawn = mock(Location.class);
                when(fallbackWorld.getSpawnLocation()).thenReturn(fallbackSpawn);

                when(world.getPlayers()).thenReturn(Collections.emptyList());

                bukkit.when(() -> Bukkit.getWorld("myworld")).thenReturn(world);
                when(world.getName()).thenReturn("myworld");
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(null); // default not found
                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(fallbackWorld));
                bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);

                when(mockConfig.getDefaultWorld()).thenReturn("world");

                boolean result = worldService.unloadWorld("myworld", false);

                assertThat(result).isTrue();
            }
        }
    }

    @Nested
    @DisplayName("Delete World")
    class DeleteWorldTests {

        @Test
        @DisplayName("deleteWorld should refuse a name containing a directory separator")
        void deleteWorldRejectsAnIllegalName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                assertThat(worldService.deleteWorld("bad/name")).isEmpty();
                bukkit.verify(() -> Bukkit.getWorld(anyString()), never());
                verify(mockDataOperator, never()).query();
            }
        }

        @Test
        @DisplayName("deleteReportsFalseWhenThereWasNothingToDelete")
        void deleteReportsFalseWhenThereWasNothingToDelete() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(() -> Bukkit.getWorld("old_world")).thenReturn(null);
                bukkit.when(() -> Bukkit.getWorldContainer()).thenReturn(new java.io.File(System.getProperty("java.io.tmpdir")));

                mockQueryReturning(null);

                assertThat(worldService.deleteWorld("old_world")).isEmpty();
            }
        }

    }

    /**
     * A settings change since UltiKits/UltiWorlds#55 (maintainer decision 2026-10-06 00:04): re-read,
     * apply, {@code updateIf} on the values read. These were the {@code updateSettings} tests; the
     * failure behaviours they pinned (UltiWorlds#51) are kept and pinned here on the new path.
     */
    @Nested
    @DisplayName("Change Settings")
    class UpdateSettingsTests {

        @Test
        @DisplayName("changeSettings writes the row with updateIf, never a whole unconditional update")
        void changeSettingsWritesConditionally() throws Exception {
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(settings);

            worldService.changeSettings("world", s -> s.setLocked(true));

            verify(mockDataOperator).updateIf(same(settings), any(com.ultikits.ultitools.entities.WhereCondition[].class));
            verify(mockDataOperator, never()).updateCounted(any());
            assertThat(settings.isLocked()).isTrue();
        }

        @Test
        @DisplayName("changeSettings handles the entity-field reflection failure: logged, change kept in memory")
        void changeSettingsError() throws Exception {
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(settings);
            // updateIf wraps the entity-field reflection failure into a DataAccessException that carries
            // it as the cause.
            when(mockDataOperator.updateIf(same(settings), any(com.ultikits.ultitools.entities.WhereCondition[].class)))
                .thenThrow(new com.ultikits.ultitools.exceptions.DataAccessException(
                    com.ultikits.ultitools.exceptions.ErrorCode.DATA_ENTITY_INVALID, "Failed to access entity fields",
                    new IllegalAccessException("test error")));

            // Should not throw - catches the exception internally; the console line follows the
            // server's language.
            UltiWorldsTestHelper.useLanguage("zh");
            WorldSettings held = worldService.changeSettings("world", s -> s.setHidden(true));

            String expected = com.ultikits.plugins.worlds.i18n.CatalogueText.text("zh", "worlds.log.settings_update_failed");
            verify(UltiWorldsTestHelper.getMockLogger()).error(eq(expected), any(IllegalAccessException.class));
            assertThat(held.isHidden()).isTrue();
            assertThat(worldService.getOrCreateSettings("world")).isSameAs(held);
        }

        @Test
        @DisplayName("changeSettings logs a change whose stored row is gone as failed and keeps it in memory (UltiWorlds#51)")
        void changeSettingsWithNoStoredRowIsLoggedAsFailed() throws Exception {
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(settings);
            worldService.getOrCreateSettings("world");
            // The row was deleted after the settings were cached (another server on a shared
            // database, or an administrator): the re-read finds none, and nothing is written.
            mockQueryReturning(null);

            WorldSettings held = worldService.changeSettings("world", s -> s.setBlocked(true));

            String expected = com.ultikits.plugins.worlds.i18n.CatalogueText.text("en", "worlds.log.settings_update_failed");
            verify(UltiWorldsTestHelper.getMockLogger()).error(expected);
            verify(mockDataOperator, never()).updateIf(any(), any(com.ultikits.ultitools.entities.WhereCondition[].class));
            verify(mockDataOperator, never()).insert(any());
            assertThat(held).isSameAs(settings);
            assertThat(held.isBlocked()).isTrue();
        }

        @Test
        @DisplayName("changeSettings lets a data failure that is not the entity-field reflection failure propagate")
        void changeSettingsRethrowsOtherDataFailures() throws Exception {
            WorldSettings cached = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(cached);
            worldService.getOrCreateSettings("world");
            WorldSettings reread = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(reread);
            // A storage failure (here a wrapped SQLException) propagated out of the write before,
            // and still does: only the reflection failure was ever caught.
            when(mockDataOperator.updateIf(same(reread), any(com.ultikits.ultitools.entities.WhereCondition[].class)))
                .thenThrow(new com.ultikits.ultitools.exceptions.DataAccessException(
                    com.ultikits.ultitools.exceptions.ErrorCode.DATA_OPERATION_FAILED, "database is locked",
                    new java.sql.SQLException("locked")));

            assertThatThrownBy(() -> worldService.changeSettings("world", s -> s.setLocked(true)))
                .isInstanceOf(com.ultikits.ultitools.exceptions.DataAccessException.class)
                .hasMessageContaining("database is locked");

            // The cache still holds what was read before: the unwritten row did not replace it.
            assertThat(worldService.getOrCreateSettings("world")).isSameAs(cached);
            assertThat(cached.isLocked()).isFalse();
        }

        @Test
        @DisplayName("changeSettings that wrote its row logs no failure")
        void changeSettingsThatWroteItsRowLogsNothing() throws Exception {
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            mockQueryReturning(settings);

            worldService.changeSettings("world", s -> s.setWeatherEnabled(false));

            verify(UltiWorldsTestHelper.getMockLogger(), never()).error(anyString());
            verify(UltiWorldsTestHelper.getMockLogger(), never()).error(anyString(), any(Object[].class));
        }
    }

    @Nested
    @DisplayName("World Spawn Management")
    class WorldSpawnManagement {

        @Test
        @DisplayName("setWorldSpawn should update settings and world spawn")
        void setWorldSpawn() throws Exception {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                mockQueryReturning(settings);

                Location location = new Location(world, 100.5, 64.0, -200.5, 90f, 45f);

                worldService.setWorldSpawn("world", location);

                assertThat(settings.getSpawnX()).isEqualTo(100.5);
                assertThat(settings.getSpawnY()).isEqualTo(64.0);
                assertThat(settings.getSpawnZ()).isEqualTo(-200.5);
                assertThat(settings.getSpawnYaw()).isEqualTo(90f);
                assertThat(settings.getSpawnPitch()).isEqualTo(45f);

                verify(mockDataOperator).updateIf(same(settings), any(com.ultikits.ultitools.entities.WhereCondition[].class));
                verify(world).setSpawnLocation(location);
            }
        }

        @Test
        @DisplayName("setWorldSpawn should handle null world gracefully")
        void setWorldSpawnNullWorld() throws Exception {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(() -> Bukkit.getWorld("offline_world")).thenReturn(null);

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("offline_world");
                mockQueryReturning(settings);

                Location location = mock(Location.class);
                when(location.getX()).thenReturn(50.0);
                when(location.getY()).thenReturn(70.0);
                when(location.getZ()).thenReturn(-50.0);
                when(location.getYaw()).thenReturn(0.0f);
                when(location.getPitch()).thenReturn(0.0f);

                worldService.setWorldSpawn("offline_world", location);

                // Settings should still be updated even if world is null
                assertThat(settings.getSpawnX()).isEqualTo(50.0);
                assertThat(settings.getSpawnY()).isEqualTo(70.0);
                assertThat(settings.getSpawnZ()).isEqualTo(-50.0);
            }
        }
    }

    @Nested
    @DisplayName("Teleport Cooldown")
    class TeleportCooldown {
        @Test
        void roundUpUntilAllowed() throws Exception {
            var now = new java.util.concurrent.atomic.AtomicLong();
            UltiWorldsTestHelper.setField(worldService, "clock", (java.util.function.LongSupplier) now::get);
            UUID id = UUID.randomUUID();
            when(mockConfig.getTpCooldown()).thenReturn(2);
            worldService.setTpCooldown(id);
            for (int elapsed : new int[]{1, 1000, 1999, 2000, 2001}) {
                now.set(elapsed);
                assertThat(worldService.canTeleport(id)).isEqualTo(elapsed > 2000);
                assertThat(worldService.getRemainingCooldown(id)).isEqualTo(elapsed > 2000 ? 0 : elapsed < 1000 ? 2 : 1);
            }
        }


        @Test
        @DisplayName("canTeleport should return true when no cooldown")
        void canTeleportNoCooldown() {
            UUID playerUuid = UUID.randomUUID();

            boolean result = worldService.canTeleport(playerUuid);

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("canTeleport should return false during cooldown")
        void canTeleportDuringCooldown() {
            UUID playerUuid = UUID.randomUUID();
            when(mockConfig.getTpCooldown()).thenReturn(10);

            worldService.setTpCooldown(playerUuid);
            boolean result = worldService.canTeleport(playerUuid);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("getRemainingCooldown should return time left")
        void getRemainingCooldown() {
            UUID playerUuid = UUID.randomUUID();
            when(mockConfig.getTpCooldown()).thenReturn(10);

            worldService.setTpCooldown(playerUuid);
            int remaining = worldService.getRemainingCooldown(playerUuid);

            assertThat(remaining).isBetween(9, 10);
        }

        @Test
        @DisplayName("getRemainingCooldown should return 0 when no cooldown")
        void getRemainingCooldownNone() {
            UUID playerUuid = UUID.randomUUID();

            int remaining = worldService.getRemainingCooldown(playerUuid);

            assertThat(remaining).isEqualTo(0);
        }

        @Test
        @DisplayName("canTeleport with cooldown 0: false in the same millisecond, true one millisecond later (UltiKits/UltiWorlds#30)")
        void canTeleportZeroCooldown() throws Exception {
            // A controlled clock, so the result does not depend on whether the real clock ticks over
            // between two calls (it did, and the test failed at random).
            java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1_000_000L);
            UltiWorldsTestHelper.setField(worldService, "clock", (java.util.function.LongSupplier) now::get);
            UUID playerUuid = UUID.randomUUID();
            when(mockConfig.getTpCooldown()).thenReturn(0);

            worldService.setTpCooldown(playerUuid);

            // canTeleport checks: now - lastTp > 0 * 1000, so 0 seconds still needs 1 ms to pass.
            assertThat(worldService.canTeleport(playerUuid)).isFalse();
            now.addAndGet(1);
            assertThat(worldService.canTeleport(playerUuid)).isTrue();
        }

        @Test
        @DisplayName("getRemainingCooldown should return 0 when cooldown expired")
        void getRemainingCooldownExpired() throws Exception {
            var now = new java.util.concurrent.atomic.AtomicLong();
            UltiWorldsTestHelper.setField(worldService, "clock", (java.util.function.LongSupplier) now::get);
            UUID playerUuid = UUID.randomUUID();
            when(mockConfig.getTpCooldown()).thenReturn(0);

            worldService.setTpCooldown(playerUuid);
            now.incrementAndGet();
            int remaining = worldService.getRemainingCooldown(playerUuid);

            assertThat(remaining).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("Can Enter World Extended")
    class CanEnterWorldExtended {

        @Test
        @DisplayName("canEnterWorld should return true for locked world with bypass permission")
        void canEnterWorldLockedWithPermission() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.hasPermission("ultiworlds.bypass.locked")).thenReturn(true);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("locked_world");
            settings.setLocked(true);
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "locked_world");

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("canEnterWorld should return true with wildcard permission")
        void canEnterWorldWildcardPermission() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.hasPermission("ultiworlds.world.special")).thenReturn(false);
            when(player.hasPermission("ultiworlds.world.*")).thenReturn(true);
            when(mockConfig.isPermissionPerWorld()).thenReturn(true);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("special");
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "special");

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("canEnterWorld should check blocked before locked")
        void canEnterWorldBlockedAndLocked() {
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.hasPermission("ultiworlds.bypass.blocked")).thenReturn(false);
            when(player.hasPermission("ultiworlds.bypass.locked")).thenReturn(true);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            settings.setBlocked(true);
            settings.setLocked(true);
            mockQueryReturning(settings);

            boolean result = worldService.canEnterWorld(player, "world");

            // Should be denied by blocked check even though locked bypass is available
            assertThat(result).isFalse();
        }
    }

    @Nested
    @DisplayName("Teleport Enhancements")
    class TeleportEnhancements {

        @Test
        @DisplayName("teleportToWorld should show description when enabled and description is non-empty")
        void teleportShowsDescription() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription("Line 1\nLine 2");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(true);

                worldService.teleportToWorld(player, "world");

                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeast(3)).sendMessage(captor.capture());
                List<String> messages = captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList();
                assertThat(messages).anyMatch(m -> m.contains("Line 1"));
                assertThat(messages).anyMatch(m -> m.contains("Line 2"));
            }
        }

        @Test
        @DisplayName("a Windows line break in the description splits the same way as in the world list (UltiKits/UltiWorlds#26)")
        void teleportDescriptionCrLf() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription("Line 1\r\nLine 2");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(true);

                worldService.teleportToWorld(player, "world");

                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeast(3)).sendMessage(captor.capture());
                assertThat(captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList()).contains("Line 1", "Line 2");
            }
        }

        @Test
        @DisplayName("teleportToWorld should NOT show description when disabled in config")
        void teleportNoDescriptionWhenDisabled() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription("Should not appear");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(false);

                worldService.teleportToWorld(player, "world");

                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeastOnce()).sendMessage(captor.capture());
                List<String> messages = captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList();
                assertThat(messages).noneMatch(m -> m.contains("Should not appear"));
            }
        }

        @Test
        @DisplayName("teleportToWorld should execute post-teleport commands")
        void teleportExecutesPostCommands() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                org.bukkit.command.ConsoleCommandSender consoleSender = mock(org.bukkit.command.ConsoleCommandSender.class);
                bukkit.when(Bukkit::getConsoleSender).thenReturn(consoleSender);

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands("say {player} entered {world}\ngive {player} diamond 1");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(false);

                worldService.teleportToWorld(player, "world");

                bukkit.verify(() -> Bukkit.dispatchCommand(consoleSender, "say TestPlayer entered world"));
                bukkit.verify(() -> Bukkit.dispatchCommand(consoleSender, "give TestPlayer diamond 1"));
            }
        }

        @Test
        @DisplayName("teleportToWorld should NOT execute commands when postTeleportCommands is null")
        void teleportNoCommandsWhenNull() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands(null);
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(false);

                worldService.teleportToWorld(player, "world");

                bukkit.verify(() -> Bukkit.dispatchCommand(any(), anyString()), never());
            }
        }

        @Test
        @DisplayName("teleportToWorld should apply world difficulty when set")
        void teleportAppliesDifficulty() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDifficulty("HARD");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(false);

                worldService.getOrCreateSettings("world");

                verify(world).setDifficulty(org.bukkit.Difficulty.HARD);
            }
        }

        @Test
        @DisplayName("teleportToWorld should replace placeholders in description")
        void teleportDescriptionReplacesPlaceholders() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription("Welcome {player} to {world}!");
                settings.setDisplayName("MyWorld");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(true);

                worldService.teleportToWorld(player, "world");

                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeast(2)).sendMessage(captor.capture());
                List<String> messages = captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList();
                assertThat(messages).anyMatch(m -> m.contains("Welcome TestPlayer to MyWorld!"));
            }
        }

        @Test
        @DisplayName("teleportToWorld should handle color codes in description")
        void teleportDescriptionHandlesColorCodes() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription("&aGreen text&r and &cRed text");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(true);

                worldService.teleportToWorld(player, "world");

                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeast(2)).sendMessage(captor.capture());
                List<String> messages = captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList();
                // ChatColor codes should be translated (& -> §)
                assertThat(messages).anyMatch(m -> m.contains("§a") || m.contains("§c"));
            }
        }

        @Test
        @DisplayName("teleportToWorld should NOT execute commands when postTeleportCommands is empty string")
        void teleportEmptyPostTeleportCommandsString() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands("");  // Empty string, not null
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(false);

                worldService.teleportToWorld(player, "world");

                bukkit.verify(() -> Bukkit.dispatchCommand(any(), anyString()), never());
            }
        }

        @Test
        @DisplayName("teleportToWorld should apply description, commands, and difficulty together")
        void teleportDescriptionAndCommandsAndDifficultyTogether() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                org.bukkit.command.ConsoleCommandSender consoleSender = mock(org.bukkit.command.ConsoleCommandSender.class);
                bukkit.when(Bukkit::getConsoleSender).thenReturn(consoleSender);

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription("Welcome to the challenge!");
                settings.setPostTeleportCommands("give {player} iron_sword 1");
                settings.setDifficulty("HARD");
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(true);

                worldService.teleportToWorld(player, "world");

                // Verify description was sent
                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeast(2)).sendMessage(captor.capture());
                List<String> messages = captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList();
                assertThat(messages).anyMatch(m -> m.contains("Welcome to the challenge!"));

                // Verify command was executed
                bukkit.verify(() -> Bukkit.dispatchCommand(consoleSender, "give TestPlayer iron_sword 1"));

                // Verify difficulty was set (happens in getOrCreateSettings)
                verify(world).setDifficulty(org.bukkit.Difficulty.HARD);
            }
        }

        @Test
        @DisplayName("teleportToWorld should ignore invalid difficulty string")
        void teleportInvalidDifficultyStringIgnored() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDifficulty("SUPERHARD");  // Invalid difficulty
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(false);

                // Should not throw exception; the console line follows the server's language.
                UltiWorldsTestHelper.useLanguage("zh");
                worldService.getOrCreateSettings("world");

                // Verify setDifficulty was NOT called
                verify(world, never()).setDifficulty(any(org.bukkit.Difficulty.class));
                String expected = com.ultikits.plugins.worlds.i18n.CatalogueText.text("zh", "worlds.log.invalid_difficulty")
                         .replace("<world>", "world").replace("<value>", "SUPERHARD");
                verify(UltiWorldsTestHelper.getMockLogger()).warn(expected);
            }
        }
    }

    @Nested
    @DisplayName("Auto-Unload Empty Worlds")
    class AutoUnloadEmptyWorlds {

        @ParameterizedTest
        @ValueSource(strings = {"change", "join", "load", "join-redirect"})
        void visitBetweenChecksRestartsTimer(String event) throws Exception {
            AtomicLong seconds = new AtomicLong();
            UltiWorldsTestHelper.setField(worldService, "clock", (LongSupplier) () -> seconds.get() * 1000L);
            WorldListener listener = new WorldListener();
            UltiWorldsTestHelper.setField(listener, "worldService", worldService);
            when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
            when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(90);
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("custom");
            settings.setAutoUnload(true);
            mockQueryReturning(settings);

            World world = UltiWorldsTestHelper.mockWorld();
            when(world.getName()).thenReturn("custom");
            List<Player> players = new ArrayList<>();
            when(world.getPlayers()).thenReturn(players);
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(Bukkit::getWorlds).thenReturn(List.of(world));
                bukkit.when(() -> Bukkit.getWorld("custom")).thenReturn(world);
                worldService.checkAutoUnloadEmptyWorlds();
                seconds.set(60);
                worldService.checkAutoUnloadEmptyWorlds();

                seconds.set("join-redirect".equals(event) ? 115 : 70);
                if ("load".equals(event)) {
                    listener.onWorldLoad(new WorldLoadEvent(world));
                } else {
                    Player visitor = mock(Player.class);
                    World lobby = UltiWorldsTestHelper.mockWorld();
                    when(lobby.getName()).thenReturn("world");
                    when(visitor.getWorld()).thenReturn(world);
                    players.add(visitor);
                    if ("change".equals(event)) {
                        listener.onPlayerChangeWorld(new PlayerChangedWorldEvent(visitor, lobby));
                    } else {
                        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
                        when(join.getPlayer()).thenReturn(visitor);
                        if ("join-redirect".equals(event)) {
                            // A LOW priority join handler teleports the player before our join handler runs.
                            players.clear();
                            when(visitor.getWorld()).thenReturn(lobby);
                            listener.onPlayerChangeWorld(new PlayerChangedWorldEvent(visitor, world));
                        }
                        listener.onPlayerJoin(join);
                    }
                    seconds.set(115);
                    players.clear();
                }

                seconds.set(120);
                worldService.checkAutoUnloadEmptyWorlds();
                bukkit.verify(() -> Bukkit.unloadWorld(world, true), never());
                seconds.set(180);
                worldService.checkAutoUnloadEmptyWorlds();
                bukkit.verify(() -> Bukkit.unloadWorld(world, true), never());
                seconds.set(240);
                worldService.checkAutoUnloadEmptyWorlds();
                bukkit.verify(() -> Bukkit.unloadWorld(world, true));
            }
        }

        @Test
        void timeSpentSwitchedOffIsNotEmptyTime() throws Exception {
            AtomicLong seconds = new AtomicLong();
            UltiWorldsTestHelper.setField(worldService, "clock", (LongSupplier) () -> seconds.get() * 1000L);
            when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
            when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(300);
            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("custom");
            settings.setAutoUnload(true);
            mockQueryReturning(settings);
            World world = mock(World.class);
            when(world.getName()).thenReturn("custom");
            when(world.getPlayers()).thenReturn(List.of());
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(Bukkit::getWorlds).thenReturn(List.of(world));
                bukkit.when(() -> Bukkit.getWorld("custom")).thenReturn(world);
                worldService.checkAutoUnloadEmptyWorlds();
                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(false);
                seconds.set(60);
                worldService.checkAutoUnloadEmptyWorlds();

                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
                for (long check : new long[]{600, 899}) {
                    seconds.set(check);
                    worldService.checkAutoUnloadEmptyWorlds();
                    bukkit.verify(() -> Bukkit.unloadWorld(world, true), never());
                }
                seconds.set(900);
                worldService.checkAutoUnloadEmptyWorlds();
                bukkit.verify(() -> Bukkit.unloadWorld(world, true));
            }
        }

        @Test
        @DisplayName("checkAutoUnloadEmptyWorlds should return early when disabled")
        void checkAutoUnloadDisabled() {
            when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(false);

            worldService.checkAutoUnloadEmptyWorlds();

            // No Bukkit.getWorlds() call needed
            verify(mockConfig).isAutoUnloadEmptyWorlds();
        }

        @Test
        @DisplayName("checkAutoUnloadEmptyWorlds should skip protected worlds")
        void checkAutoUnloadSkipsProtected() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
                when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(300);
                when(mockConfig.getProtectedWorlds()).thenReturn(Arrays.asList("world"));

                World protectedWorld = mock(World.class);
                when(protectedWorld.getName()).thenReturn("world");

                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(protectedWorld));

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setAutoUnload(true);
                mockQueryReturning(settings);

                worldService.checkAutoUnloadEmptyWorlds();

                // Should not try to unload protected world
                bukkit.verify(() -> Bukkit.unloadWorld(any(World.class), anyBoolean()), never());
            }
        }

        @Test
        @DisplayName("checkAutoUnloadEmptyWorlds should skip worlds with autoUnload false")
        void checkAutoUnloadSkipsAutoUnloadFalse() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
                when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(300);
                when(mockConfig.getProtectedWorlds()).thenReturn(Collections.emptyList());

                World world = mock(World.class);
                when(world.getName()).thenReturn("custom");

                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(world));

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("custom");
                settings.setAutoUnload(false);
                mockQueryReturning(settings);

                worldService.checkAutoUnloadEmptyWorlds();

                bukkit.verify(() -> Bukkit.unloadWorld(any(World.class), anyBoolean()), never());
            }
        }

        @Test
        @DisplayName("checkAutoUnloadEmptyWorlds should start timer for empty world")
        void checkAutoUnloadStartsTimer() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
                when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(300);
                when(mockConfig.getProtectedWorlds()).thenReturn(Collections.emptyList());

                World world = mock(World.class);
                when(world.getName()).thenReturn("custom");
                when(world.getPlayers()).thenReturn(Collections.emptyList());

                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(world));

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("custom");
                settings.setAutoUnload(true);
                mockQueryReturning(settings);

                // First call: starts the timer
                worldService.checkAutoUnloadEmptyWorlds();

                // Should NOT unload yet (timer just started)
                bukkit.verify(() -> Bukkit.unloadWorld(any(World.class), anyBoolean()), never());
            }
        }

        @Test
        @DisplayName("checkAutoUnloadEmptyWorlds should reset timer when world has players")
        void checkAutoUnloadResetsTimerWithPlayers() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
                when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(300);
                when(mockConfig.getProtectedWorlds()).thenReturn(Collections.emptyList());

                World world = mock(World.class);
                when(world.getName()).thenReturn("custom");
                Player p = mock(Player.class);
                when(p.getName()).thenReturn("Player1");
                when(world.getPlayers()).thenReturn(Collections.singletonList(p));

                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(world));

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("custom");
                settings.setAutoUnload(true);
                mockQueryReturning(settings);

                worldService.checkAutoUnloadEmptyWorlds();

                // World has players, no unload
                bukkit.verify(() -> Bukkit.unloadWorld(any(World.class), anyBoolean()), never());
            }
        }

        @Test
        void keepsDefaultWorldAfterTimeout() throws Exception {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
                when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(60);
                when(mockConfig.getProtectedWorlds()).thenReturn(Collections.emptyList());
                when(mockConfig.getDefaultWorld()).thenReturn("LOBBY");

                World lobby = mock(World.class);
                when(lobby.getName()).thenReturn("lobby");
                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(lobby));
                bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(lobby);
                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("lobby");
                settings.setAutoUnload(true);
                mockQueryReturning(settings);

                Map<String, Long> timers = new HashMap<>();
                timers.put("lobby", System.currentTimeMillis() - 61_000L);
                UltiWorldsTestHelper.setField(worldService, "emptyWorldTimers", timers);
                worldService.checkAutoUnloadEmptyWorlds();

                bukkit.verify(() -> Bukkit.unloadWorld(lobby, true), never());
                assertThat(timers).doesNotContainKey("lobby");
            }
        }

        @Test
        @DisplayName("Unload an empty world at exactly 120 seconds")
        void unloadsAtExactTimeout() throws Exception {
            var now = new java.util.concurrent.atomic.AtomicLong();
            UltiWorldsTestHelper.setField(worldService, "clock", (java.util.function.LongSupplier) now::get);
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.isAutoUnloadEmptyWorlds()).thenReturn(true);
                when(mockConfig.getEmptyWorldUnloadAfter()).thenReturn(120);
                when(mockConfig.getProtectedWorlds()).thenReturn(Collections.emptyList());
                when(mockConfig.getDefaultWorld()).thenReturn("world");

                World emptyWorld = mock(World.class);
                when(emptyWorld.getName()).thenReturn("custom");
                when(emptyWorld.getPlayers()).thenReturn(Collections.emptyList());

                World defaultWorld = mock(World.class);
                when(defaultWorld.getSpawnLocation()).thenReturn(mock(Location.class));

                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(emptyWorld));
                bukkit.when(() -> Bukkit.getWorld("custom")).thenReturn(emptyWorld);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(defaultWorld);
                when(defaultWorld.getName()).thenReturn("world");
                bukkit.when(() -> Bukkit.unloadWorld(emptyWorld, true)).thenReturn(true);

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("custom");
                settings.setAutoUnload(true);
                mockQueryReturning(settings);

                // First call: start timer
                worldService.checkAutoUnloadEmptyWorlds();

                now.set(60_000L);
                worldService.checkAutoUnloadEmptyWorlds();
                bukkit.verify(() -> Bukkit.unloadWorld(emptyWorld, true), never());

                now.set(120_000L);
                UltiWorldsTestHelper.useLanguage("zh");
                worldService.checkAutoUnloadEmptyWorlds();

                bukkit.verify(() -> Bukkit.unloadWorld(emptyWorld, true));
                String expected = com.ultikits.plugins.worlds.i18n.CatalogueText.text("zh", "worlds.log.auto_unload").replace("<world>", "custom");
                verify(UltiWorldsTestHelper.getMockLogger()).info(expected);
            }
        }
    }

    @Nested
    @DisplayName("Init Method")
    class InitMethod {

        @Test
        @DisplayName("init should load configured worlds on start")
        void initLoadsConfiguredWorlds() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.getLoadWorldsOnStart()).thenReturn(Arrays.asList("custom_world"));

                World customWorld = mock(World.class);
                when(customWorld.getName()).thenReturn("custom_world");

                // loadWorld checks Bukkit.getWorld - returns non-null so already loaded
                bukkit.when(() -> Bukkit.getWorld("custom_world")).thenReturn(customWorld);
                // getWorlds returns the loaded world so getOrCreateSettings is called in init loop
                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(customWorld));

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("custom_world");
                mockQueryReturning(settings);

                worldService.init();

                // getOrCreateSettings was called for the loaded world
                verify(mockDataOperator, atLeastOnce()).query();
            }
        }

        @Test
        @DisplayName("init should initialize settings for existing worlds")
        void initInitializesExistingWorlds() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                when(mockConfig.getLoadWorldsOnStart()).thenReturn(Collections.emptyList());

                World world1 = mock(World.class);
                when(world1.getName()).thenReturn("world");
                World world2 = mock(World.class);
                when(world2.getName()).thenReturn("world_nether");

                bukkit.when(Bukkit::getWorlds).thenReturn(Arrays.asList(world1, world2));

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                mockQueryReturning(settings);

                worldService.init();

                // Should have queried for each existing world's settings
                verify(mockDataOperator, atLeast(2)).query();
            }
        }
    }

    @Nested
    @DisplayName("Load World")
    class LoadWorldTests {

        @Test
        @DisplayName("loadWorld should return true when world already loaded")
        void loadWorldAlreadyLoaded() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("existing")).thenReturn(world);
                when(world.getName()).thenReturn("existing");

                boolean result = worldService.loadWorld("existing");

                assertThat(result).isTrue();
            }
        }

        @Test
        @DisplayName("loadWorld should return false when world folder does not exist")
        void loadWorldNoFolder() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(() -> Bukkit.getWorld("missing")).thenReturn(null);
                bukkit.when(Bukkit::getWorldContainer).thenReturn(new java.io.File(System.getProperty("java.io.tmpdir")));

                boolean result = worldService.loadWorld("missing_world_that_does_not_exist_12345");

                assertThat(result).isFalse();
            }
        }

        @Test
        @DisplayName("loadWorld should refuse a name containing a directory separator")
        void loadWorldRejectsAnIllegalName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                boolean result = worldService.loadWorld("bad/name");

                assertThat(result).isFalse();
                bukkit.verify(() -> Bukkit.getWorld(anyString()), never());
            }
        }

        @Test
        @DisplayName("loadWorld should accept an already-loaded world whose name predates the wizard's format")
        void loadWorldAcceptsANameOutsideTheWizardFormat() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("legacy.world")).thenReturn(world);
                when(world.getName()).thenReturn("legacy.world");

                boolean result = worldService.loadWorld("legacy.world");

                assertThat(result).isTrue();
            }
        }
    }

    @Nested
    @DisplayName("Description Edge Cases")
    class DescriptionEdgeCases {

        @Test
        @DisplayName("teleportToWorld should NOT show description when description is empty")
        void teleportNoDescriptionWhenEmpty() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription(""); // Empty string, not null
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(true);

                worldService.teleportToWorld(player, "world");

                // Only 1 message: the teleport success message
                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeastOnce()).sendMessage(captor.capture());
                // None of the messages should be empty description lines
                List<String> messages = captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList();
                assertThat(messages).hasSize(1);
            }
        }

        @Test
        @DisplayName("teleportToWorld should NOT show description when description is null")
        void teleportNoDescriptionWhenNull() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                Location spawnLocation = mock(Location.class);
                when(world.getSpawnLocation()).thenReturn(spawnLocation);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDescription(null);
                mockQueryReturning(settings);

                when(mockConfig.isUseSpawnLocation()).thenReturn(false);
                when(mockConfig.getTpCooldown()).thenReturn(0);
                when(mockConfig.isShowDescriptionOnTeleport()).thenReturn(true);

                worldService.teleportToWorld(player, "world");

                var captor = ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
                verify(player, atLeastOnce()).sendMessage(captor.capture());
                List<String> messages = captor.getAllValues().stream().map(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()::serialize).toList();
                assertThat(messages).hasSize(1); // only teleport message
            }
        }
    }

    @Nested
    @DisplayName("GetOrCreateSettings Edge Cases")
    class GetOrCreateSettingsEdgeCases {

        @Test
        @DisplayName("getOrCreateSettings should apply difficulty when world exists")
        void getOrCreateSettingsAppliesDifficultyOnWorldFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDifficulty("EASY");
                mockQueryReturning(settings);

                worldService.getOrCreateSettings("world");

                verify(world).setDifficulty(org.bukkit.Difficulty.EASY);
            }
        }

        @Test
        @DisplayName("getOrCreateSettings should NOT apply difficulty when null")
        void getOrCreateSettingsNullDifficulty() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDifficulty(null);
                mockQueryReturning(settings);

                worldService.getOrCreateSettings("world");

                verify(world, never()).setDifficulty(any());
            }
        }

        @Test
        @DisplayName("getOrCreateSettings should handle world not loaded during difficulty apply")
        void getOrCreateSettingsWorldNotLoadedDifficulty() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(() -> Bukkit.getWorld("offline")).thenReturn(null);

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("offline");
                settings.setDifficulty("HARD");
                mockQueryReturning(settings);

                WorldSettings result = worldService.getOrCreateSettings("offline");

                assertThat(result.getDifficulty()).isEqualTo("HARD");
                // No NPE thrown
            }
        }
    }

    // ==================== teleport cooldown table (maintainer decision 2026-09-27) ====================

    /**
     * The teleport cooldown table keeps an entry only while some allowed {@code tp_to_world.cooldown}
     * (at most 300 seconds) could still block its player; an older one is dropped when read and
     * whenever a teleport is recorded. The cooldown itself is unchanged, and a reconnect does not
     * reset it.
     */
    @Nested
    @DisplayName("Teleport cooldown entries no allowed cooldown can reach are dropped")
    class CooldownTableEviction {

        private java.util.concurrent.atomic.AtomicLong now;

        @BeforeEach
        void clock() throws Exception {
            now = new java.util.concurrent.atomic.AtomicLong(10_000_000L);
            UltiWorldsTestHelper.setField(worldService, "clock", (java.util.function.LongSupplier) now::get);
        }

        @SuppressWarnings("unchecked")
        private Map<UUID, Long> table() throws Exception {
            java.lang.reflect.Field field = WorldService.class.getDeclaredField("tpCooldowns");
            field.setAccessible(true); // NOPMD - the table is private; its size is what is under test
            return (Map<UUID, Long>) field.get(worldService);
        }

        @Test
        @DisplayName("recording a teleport drops entries older than the longest allowed cooldown, keeps younger ones")
        void writeSweeps() throws Exception {
            when(mockConfig.getTpCooldown()).thenReturn(10);
            UUID gone = UUID.randomUUID();
            UUID recent = UUID.randomUUID();
            worldService.setTpCooldown(gone);
            now.addAndGet(200_000L);
            worldService.setTpCooldown(recent);
            now.addAndGet(101_000L);

            worldService.setTpCooldown(UUID.randomUUID());

            assertThat(table()).doesNotContainKey(gone)
                    .as("past the 10-second cooldown, but a raised cooldown could still reach it")
                    .containsKey(recent);
        }

        @Test
        @DisplayName("reading a player's expired entry drops it and allows the teleport")
        void readDrops() throws Exception {
            when(mockConfig.getTpCooldown()).thenReturn(10);
            UUID player = UUID.randomUUID();
            worldService.setTpCooldown(player);
            now.addAndGet(301_000L);

            assertThat(worldService.canTeleport(player)).isTrue();
            assertThat(table()).doesNotContainKey(player);
        }

        @Test
        @DisplayName("control: at the longest cooldown, an entry inside it still blocks and is kept")
        void longestCooldownStillBlocks() throws Exception {
            when(mockConfig.getTpCooldown()).thenReturn(300);
            UUID player = UUID.randomUUID();
            worldService.setTpCooldown(player);
            now.addAndGet(200_000L);

            assertThat(worldService.canTeleport(player)).isFalse();
            assertThat(worldService.getRemainingCooldown(player)).isEqualTo(100);
            assertThat(table()).containsKey(player);
        }

        /**
         * The cooldown blocks while {@code elapsed > cooldown} is false, so at exactly the longest
         * cooldown the player is still blocked; the entry may go only a millisecond later
         * (third-party review, round 2).
         */
        @Test
        @DisplayName("at exactly the longest cooldown the player is still blocked and the entry kept; a millisecond later both change")
        void longestCooldownBoundary() throws Exception {
            when(mockConfig.getTpCooldown()).thenReturn(300);
            UUID player = UUID.randomUUID();
            worldService.setTpCooldown(player);
            now.addAndGet(300_000L);

            assertThat(worldService.canTeleport(player)).isFalse();
            worldService.setTpCooldown(UUID.randomUUID());
            assertThat(table()).containsKey(player);

            now.addAndGet(1L);
            assertThat(worldService.canTeleport(player)).isTrue();
            assertThat(table()).doesNotContainKey(player);
        }

        @Test
        @DisplayName("the longest cooldown the setting accepts is the one the table is kept for")
        void rangeMatchesTheKeptWindow() throws Exception {
            com.ultikits.ultitools.annotations.config.Range range = com.ultikits.plugins.worlds.config.WorldConfig.class
                    .getDeclaredField("tpCooldown").getAnnotation(com.ultikits.ultitools.annotations.config.Range.class);
            assertThat(range.max()).isEqualTo(300);
        }
    }
}
