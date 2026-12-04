package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.beans.BeanOverrides;
import com.ultikits.ultitools.testkit.beans.ConfigureTestBeans;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import net.kyori.adventure.text.Component;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import com.ultikits.ultitools.exceptions.DataAccessException;
import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests for WorldCommand.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@DisplayName("WorldCommand Tests")
@UltiToolsTest(UltiWorlds.class)
class WorldCommandTest {

    @Autowired
    private WorldCommand command;
    @Autowired
    private WorldService mockWorldService;
    @Autowired
    private Messages messages;
    private WorldConfig mockConfig;
    private ServerMock server;
    private UltiTools framework;
    private PlayerMock operator;

    @ConfigureTestBeans
    static void replaceService(BeanOverrides beans) {
        beans.replace(UltiWorlds.class, WorldService.class, mock(WorldService.class));
    }

    @BeforeEach
    void setUp(ServerMock server) {
        this.server = server;
        framework = UltiTools.getInstance();
        framework.getConfig().set("language", "en");
        if (server.getWorld("world") == null) {
            server.addSimpleWorld("world");
        }
        operator = server.addPlayer();
        operator.setOp(true);
        reset(mockWorldService);
        mockConfig = UltiWorldsTestHelper.createDefaultConfig();
        when(mockWorldService.getConfig()).thenReturn(mockConfig);
        UltiWorldsTestHelper.applyChangesToHeldSettings(mockWorldService);
    }

    @AfterEach
    void tearDown() {
        operator.disconnect();
        ((WorldMock) server.getWorld("world")).setEnvironment(World.Environment.NORMAL);
    }

    private PlayerMock operator() {
        return operator;
    }

    private List<Component> replies(PlayerMock player) {
        List<Component> sent = new ArrayList<>();
        for (Component line; (line = player.nextComponentMessage()) != null; ) {
            sent.add(line);
        }
        return sent;
    }

    private void assertReply(PlayerMock player, String key, Arg... args) {
        new MessageAssertions(messages).assertMessage(player, messages.key(key), args);
        assertThat(player.nextComponentMessage()).isNull();
    }

    @Nested
    @DisplayName("Suggestion Methods")
    class SuggestionMethods {

        @Test
        @DisplayName("suggestWorlds should return world names")
        void suggestWorlds() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world1 = mock(World.class);
                World world2 = mock(World.class);
                when(world1.getName()).thenReturn("world");
                when(world2.getName()).thenReturn("world_nether");

                bukkit.when(Bukkit::getWorlds).thenReturn(Arrays.asList(world1, world2));

                PlayerMock player = operator();
                List<String> suggestions = command.suggestWorlds(player, "");

                assertThat(suggestions).containsExactly("world", "world_nether");
            }
        }

        @Test
        @DisplayName("suggestWorlds should filter by input")
        void suggestWorldsFilter() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world1 = mock(World.class);
                World world2 = mock(World.class);
                World world3 = mock(World.class);
                when(world1.getName()).thenReturn("world");
                when(world2.getName()).thenReturn("world_nether");
                when(world3.getName()).thenReturn("pvp");

                bukkit.when(Bukkit::getWorlds).thenReturn(Arrays.asList(world1, world2, world3));

                PlayerMock player = operator();
                List<String> suggestions = command.suggestWorlds(player, "world");

                assertThat(suggestions).containsExactly("world", "world_nether");
            }
        }

        @Test
        @DisplayName("suggestWorldTypes should return environment types")
        void suggestWorldTypes() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestWorldTypes(player, "");

            assertThat(suggestions).containsExactly("NORMAL", "NETHER", "THE_END");
        }

        @Test
        @DisplayName("suggestOptions should return setting options")
        void suggestOptions() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestOptions(player, "");

            assertThat(suggestions).contains("pvp", "monsters", "animals", "weather", "hidden",
                    "locked", "blocked", "displayname", "description", "icon");
        }

        @Test
        @DisplayName("suggestBooleans should return boolean values")
        void suggestBooleans() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestBooleans(player, "");

            assertThat(suggestions).containsExactly("true", "false", "on", "off");
        }
    }

    @Nested
    @DisplayName("List Command")
    class ListCommand {

        @Test
        @DisplayName("listWorlds should display all worlds")
        void listWorlds() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world1 = mock(World.class);
                World world2 = mock(World.class);
                when(world1.getName()).thenReturn("world");
                when(world2.getName()).thenReturn("pvp");
                when(world1.getPlayers()).thenReturn(Collections.emptyList());
                when(world2.getPlayers()).thenReturn(Collections.emptyList());

                when(mockWorldService.getVisibleWorlds()).thenReturn(Arrays.asList(world1, world2));

                WorldSettings settings1 = UltiWorldsTestHelper.createSampleWorldSettings("world");
                WorldSettings settings2 = UltiWorldsTestHelper.createSampleWorldSettings("pvp");

                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings1);
                when(mockWorldService.getOrCreateSettings("pvp")).thenReturn(settings2);

                PlayerMock player = operator();

                command.listWorlds(player);

                assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(2);
            }
        }
    }

    @Nested
    @DisplayName("Teleport Command")
    class TeleportCommand {

        @Test
        @DisplayName("teleportToWorld should call service when enabled")
        void teleportToWorld() {
            when(mockConfig.isTpToWorldEnabled()).thenReturn(true);
            when(mockWorldService.teleportToWorld(any(), anyString())).thenReturn(true);

            PlayerMock player = operator();

            command.teleportToWorld(player, "world");

            verify(mockWorldService).teleportToWorld(player, "world");
        }

        @Test
        @DisplayName("teleportToWorld should deny when disabled")
        void teleportToWorldDisabled() {
            when(mockConfig.isTpToWorldEnabled()).thenReturn(false);

            PlayerMock player = operator();

            command.teleportToWorld(player, "world");

            verify(mockWorldService, never()).teleportToWorld(any(), anyString());
            assertThat(replies(player)).hasSize(1);
        }
    }

    @Nested
    @DisplayName("World Settings Command")
    class WorldSettingsCommand {

        @Test
        @DisplayName("setWorldOption should update PVP setting")
        void setWorldOptionPvp() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "pvp", "false");

                assertThat(settings.isPvpEnabled()).isFalse();
                InOrder order = inOrder(mockWorldService, world);
                order.verify(mockWorldService).changeSettings(eq("world"), any());
                order.verify(world).setPVP(false);
                assertThat(replies(player)).hasSize(1);
            }
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("setWorldOption must leave live PVP unchanged when settings storage throws")
        void setWorldOptionPvpStorageFailure(boolean requestedPvp) {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");
                DataAccessException failure = new DataAccessException("settings storage unavailable");
                doThrow(failure).when(mockWorldService).changeSettings(eq("world"), any());
                PlayerMock player = operator();

                assertThatThrownBy(() -> command.setWorldOption(player, "world", "pvp",
                        Boolean.toString(requestedPvp))).isSameAs(failure);

                verify(mockWorldService).changeSettings(eq("world"), any());
                verify(world, never()).setPVP(anyBoolean());
                assertThat(replies(player)).isEmpty();
            }
        }

        @Test
        @DisplayName("setWorldOption should update display name")
        void setWorldOptionDisplayName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "displayname", "Custom World");

                assertThat(settings.getDisplayName()).isEqualTo("Custom World");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should handle invalid option")
        void setWorldOptionInvalid() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "invalid_option", "value");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("setWorldOption should handle world not found")
        void setWorldOptionWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                PlayerMock player = operator();

                command.setWorldOption(player, "unknown", "pvp", "true");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }
    }

    @Nested
    @DisplayName("Protection Commands")
    class ProtectionCommands {

        @Test
        @DisplayName("protectWorld should enable full protection")
        void protectWorld() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.protectWorld(player, "world");

                assertThat(settings.hasProtection()).isTrue();
                verify(mockWorldService).changeSettings(eq("world"), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("unprotectWorld should disable all protection")
        void unprotectWorld() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.enableFullProtection();
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.unprotectWorld(player, "world");

                assertThat(settings.hasProtection()).isFalse();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }
    }

    @Nested
    @DisplayName("Block Commands")
    class BlockCommands {

        @Test
        @DisplayName("blockWorld should block world and kick players")
        void blockWorld() {
            World world = server.addSimpleWorld("blocked_world");
            PlayerMock playerInWorld = server.addPlayer();
            try {
                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("blocked_world");
                when(mockWorldService.canEnterWorld(eq(playerInWorld), anyString())).thenReturn(true);
                when(mockWorldService.getOrCreateSettings("blocked_world")).thenReturn(settings);
                when(mockWorldService.getOrCreateSettings("world"))
                        .thenReturn(UltiWorldsTestHelper.createSampleWorldSettings("world"));
                assertThat(playerInWorld.teleport(world.getSpawnLocation())).isTrue();

                command.blockWorld(operator(), "blocked_world");

                assertThat(settings.isBlocked()).isTrue();
                verify(mockWorldService).changeSettings(eq("blocked_world"), any());
                assertThat(playerInWorld.getWorld()).isSameAs(server.getWorld("world"));
                assertReply(playerInWorld, "worlds.world.block.kicked", Arg.string("world", "blocked_world"));
            } finally {
                playerInWorld.disconnect();
                server.unloadWorld(world, false);
            }
        }

        @Test
        @DisplayName("unblockWorld should unblock world")
        void unblockWorld() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setBlocked(true);
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.unblockWorld(player, "world");

                assertThat(settings.isBlocked()).isFalse();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }
    }

    @Nested
    @DisplayName("Create Commands")
    class CreateCommands {

        @Test
        @DisplayName("createWorld should create world when player has permission")
        void createWorld() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("new_world")).thenReturn(null);

                PlayerMock player = operator();
                player.addAttachment(framework, "ultiworlds.admin.create", true);
                when(mockWorldService.createWorld("new_world", World.Environment.NORMAL,
                        org.bukkit.WorldType.NORMAL, null)).thenReturn(WorldService.CreateResult.CREATED);

                command.createWorld(player, "new_world");

                verify(mockWorldService).createWorld("new_world", World.Environment.NORMAL,
                        org.bukkit.WorldType.NORMAL, null);
            }
        }

        @Test
        @DisplayName("createWorld should deny when player has no permission")
        void createWorldNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.create", false);

            command.createWorld(player, "new_world");

            verify(mockWorldService, never()).createWorld(anyString(), any(), any(), anyString());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("createWorld should warn when world already exists")
        void createWorldExists() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World existing = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("existing")).thenReturn(existing);
                when(existing.getName()).thenReturn("existing");

                PlayerMock player = operator();
                player.addAttachment(framework, "ultiworlds.admin.create", true);

                command.createWorld(player, "existing");

                verify(mockWorldService, never()).createWorld(anyString(), any(), any(), anyString());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("createWorld should send failure message when creation fails")
        void createWorldFails() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("failed")).thenReturn(null);

                PlayerMock player = operator();
                player.addAttachment(framework, "ultiworlds.admin.create", true);
                when(mockWorldService.createWorld("failed", World.Environment.NORMAL,
                        org.bukkit.WorldType.NORMAL, null)).thenReturn(WorldService.CreateResult.FAILED);

                command.createWorld(player, "failed");

                assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(2); // creating + failed messages
            }
        }

        @Test
        @DisplayName("createWorldWithType should create NETHER world")
        void createWorldWithType() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.create", true);
            when(mockWorldService.createWorld("nether_world", World.Environment.NETHER,
                    org.bukkit.WorldType.NORMAL, null)).thenReturn(WorldService.CreateResult.CREATED);

            command.createWorldWithType(player, "nether_world", "NETHER");

            verify(mockWorldService).createWorld("nether_world", World.Environment.NETHER,
                    org.bukkit.WorldType.NORMAL, null);
        }

        @Test
        @DisplayName("createWorldWithType should deny when no permission")
        void createWorldWithTypeNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.create", false);

            command.createWorldWithType(player, "new_world", "NORMAL");

            verify(mockWorldService, never()).createWorld(anyString(), any(), any(), anyString());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("createWorldWithType should handle invalid type")
        void createWorldWithInvalidType() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.create", true);

            command.createWorldWithType(player, "new_world", "INVALID_TYPE");

            verify(mockWorldService, never()).createWorld(anyString(), any(), any(), anyString());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("createWorldWithType should send failure message when creation fails")
        void createWorldWithTypeFails() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.create", true);
            when(mockWorldService.createWorld("failed", World.Environment.NORMAL,
                    org.bukkit.WorldType.NORMAL, null)).thenReturn(WorldService.CreateResult.FAILED);

            command.createWorldWithType(player, "failed", "NORMAL");

            assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(2); // creating + failed
        }
    }

    @Nested
    @DisplayName("Load/Unload Commands")
    class LoadUnloadCommands {

        @Test
        void loadsAWorldWithAVerifiedSourceWithoutRequiringALocationRecord() {
            PlayerMock player = operator();
            when(mockWorldService.loadAvailability("myworld")).thenReturn(WorldService.LoadAvailability.AVAILABLE);
            when(mockWorldService.loadWorld("myworld")).thenReturn(true);

            command.loadWorld(player, "myworld");

            verify(mockWorldService).loadWorld("myworld");
            verify(mockWorldService, never()).hasRecordedWorld("myworld");
            assertReply(player, "worlds.world.load.success", Arg.string("world", "myworld"));
        }

        @Test
        @DisplayName("loadWorld should deny when no permission")
        void loadWorldNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.load", false);

            command.loadWorld(player, "myworld");

            verify(mockWorldService, never()).loadWorld(anyString());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        void knownWorldThatFailsToLoadReportsFailure() {
            PlayerMock player = operator();
            when(mockWorldService.loadAvailability("missing")).thenReturn(WorldService.LoadAvailability.AVAILABLE);

            command.loadWorld(player, "missing");

            verify(mockWorldService).loadWorld("missing");
            assertReply(player, "worlds.world.load.failed");
        }

        @Test
        void unverifiedWorldDoesNotReachTheLoader() {
            PlayerMock player = operator();
            when(mockWorldService.loadAvailability("ghost_world")).thenReturn(WorldService.LoadAvailability.UNVERIFIED);

            command.loadWorld(player, "ghost_world");

            verify(mockWorldService, never()).loadWorld(anyString());
            assertReply(player, "worlds.world.storage_unverified", Arg.string("world", "ghost_world"));
        }

        @Test
        @DisplayName("unloadWorld should unload when player has permission")
        void unloadWorld() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.unload", true);
            when(mockConfig.getDefaultWorld()).thenReturn("world");
            when(mockWorldService.unloadWorld("myworld", true)).thenReturn(true);

            command.unloadWorld(player, "myworld");

            verify(mockWorldService).unloadWorld("myworld", true);
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("unloadWorld should deny when no permission")
        void unloadWorldNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.unload", false);

            command.unloadWorld(player, "myworld");

            verify(mockWorldService, never()).unloadWorld(anyString(), anyBoolean());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("unloadWorld should deny unloading default world")
        void unloadWorldDefault() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.unload", true);
            when(mockConfig.getDefaultWorld()).thenReturn("world");

            command.unloadWorld(player, "world");

            verify(mockWorldService, never()).unloadWorld(anyString(), anyBoolean());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("unloadWorld should send failure message when unload fails")
        void unloadWorldFails() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.unload", true);
            when(mockConfig.getDefaultWorld()).thenReturn("world");
            when(mockWorldService.unloadWorld("myworld", true)).thenReturn(false);

            command.unloadWorld(player, "myworld");

            assertThat(replies(player)).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Settings Commands Extended")
    class SettingsCommandsExtended {

        @Test
        @DisplayName("setWorldOption should deny when no permission")
        void setWorldOptionNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.settings", false);

            command.setWorldOption(player, "world", "pvp", "true");

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("setWorldOption should update monsters setting")
        void setWorldOptionMonsters() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "monsters", "false");

                assertThat(settings.isMonstersEnabled()).isFalse();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update animals setting")
        void setWorldOptionAnimals() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "animals", "false");

                assertThat(settings.isAnimalsEnabled()).isFalse();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update weather setting")
        void setWorldOptionWeather() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "weather", "false");

                assertThat(settings.isWeatherEnabled()).isFalse();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update hidden setting")
        void setWorldOptionHidden() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "hidden", "true");

                assertThat(settings.isHidden()).isTrue();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update locked setting")
        void setWorldOptionLocked() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "locked", "on");

                assertThat(settings.isLocked()).isTrue();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update blocked setting")
        void setWorldOptionBlocked() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "blocked", "1");

                assertThat(settings.isBlocked()).isTrue();
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update description with desc alias")
        void setWorldOptionDesc() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "desc", "My description");

                assertThat(settings.getDescription()).isEqualTo("My description");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update description with description option")
        void setWorldOptionDescription() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "description", "Test desc");

                assertThat(settings.getDescription()).isEqualTo("Test desc");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update name alias for displayname")
        void setWorldOptionName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "name", "My World");

                assertThat(settings.getDisplayName()).isEqualTo("My World");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption should update icon in uppercase")
        void setWorldOptionIcon() {
            // Material.isItem() initializes registry-backed tags on first use. Keep Bukkit's
            // tag/registry calls real: a default static mock returns null and permanently
            // poisons Tag constants when this test runs before the GUI/registry tests.
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "icon", "diamond_block");

                assertThat(settings.getIcon()).isEqualTo("DIAMOND_BLOCK");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }
    }

    @Nested
    @DisplayName("Protection Commands Extended")
    class ProtectionCommandsExtended {

        @Test
        @DisplayName("protectWorld should deny when no permission")
        void protectWorldNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.protect", false);

            command.protectWorld(player, "world");

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("protectWorld should deny when world not found")
        void protectWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                PlayerMock player = operator();

                command.protectWorld(player, "unknown");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("unprotectWorld should deny when no permission")
        void unprotectWorldNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.protect", false);

            command.unprotectWorld(player, "world");

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("unprotectWorld should deny when world not found")
        void unprotectWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                PlayerMock player = operator();

                command.unprotectWorld(player, "unknown");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }
    }

    @Nested
    @DisplayName("Block Commands Extended")
    class BlockCommandsExtended {

        @Test
        @DisplayName("blockWorld should deny when no permission")
        void blockWorldNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.block", false);

            command.blockWorld(player, "world");

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("blockWorld should deny when world not found")
        void blockWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                PlayerMock player = operator();

                command.blockWorld(player, "unknown");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("blockWorld should use fallback world when default not found")
        void blockWorldFallbackDefault() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                World fallbackWorld = mock(World.class);
                Location fallbackSpawn = mock(org.bukkit.Location.class);
                when(fallbackWorld.getSpawnLocation()).thenReturn(fallbackSpawn);

                when(world.getName()).thenReturn("blocked_world");
                when(world.getPlayers()).thenReturn(Collections.emptyList());

                bukkit.when(() -> Bukkit.getWorld("blocked_world")).thenReturn(world);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(null);
                bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(fallbackWorld));

                when(mockConfig.getDefaultWorld()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("blocked_world");
                when(mockWorldService.getOrCreateSettings("blocked_world")).thenReturn(settings);

                PlayerMock admin = operator();

                command.blockWorld(admin, "blocked_world");

                assertThat(settings.isBlocked()).isTrue();
                verify(mockWorldService).changeSettings(eq("blocked_world"), any());
            }
        }

        @Test
        @DisplayName("unblockWorld should deny when no permission")
        void unblockWorldNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.block", false);

            command.unblockWorld(player, "world");

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("unblockWorld should deny when world not found")
        void unblockWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                PlayerMock player = operator();

                command.unblockWorld(player, "unknown");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }
    }

    @Nested
    @DisplayName("Spawn Commands")
    class SpawnCommands {

        @Test
        @DisplayName("setWorldSpawn should set spawn location")
        void setWorldSpawn() {
            PlayerMock player = operator();

            command.setWorldSpawn(player);

            verify(mockWorldService).setWorldSpawn(eq("world"), any(org.bukkit.Location.class));
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("setWorldSpawn should deny when no permission")
        void setWorldSpawnNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.setspawn", false);

            command.setWorldSpawn(player);

            verify(mockWorldService, never()).setWorldSpawn(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Info Command")
    class InfoCommand {

        @Test
        @DisplayName("worldInfo should display world information")
        void worldInfo() {
            PlayerMock player = operator();
            ((WorldMock) player.getWorld()).setEnvironment(World.Environment.NORMAL);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

            command.worldInfo(player);

            assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(8);
        }

        @Test
        @DisplayName("worldInfo should handle null display name")
        void worldInfoNullDisplayName() {
            PlayerMock player = operator();
            ((WorldMock) player.getWorld()).setEnvironment(World.Environment.NORMAL);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            settings.setDisplayName(null);
            when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

            command.worldInfo(player);

            assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(8);
        }

        @Test
        @DisplayName("worldInfo should show blocked and protected status")
        void worldInfoBlockedProtected() {
            PlayerMock player = operator();
            ((WorldMock) player.getWorld()).setEnvironment(World.Environment.NETHER);

            WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
            settings.setBlocked(true);
            settings.enableFullProtection();
            settings.setPvpEnabled(false);
            settings.setMonstersEnabled(false);
            when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

            command.worldInfo(player);

            assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(8);
        }
    }

    @Nested
    @DisplayName("Help Command")
    class HelpCommand {

        @Test
        @DisplayName("help should display basic commands")
        void helpBasic() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin", false);

            command.help(player);

            assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(4);
        }

        @Test
        @DisplayName("help should display admin commands for admins")
        void helpAdmin() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin", true);

            command.help(player);

            assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(10);
        }

        @Test
        @DisplayName("handleHelp should call help for Player sender")
        void handleHelpPlayer() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin", false);

            command.handleHelp(player);

            assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(4);
        }
    }

    @Nested
    @DisplayName("Suggestion Methods Extended")
    class SuggestionMethodsExtended {

        @Test
        @DisplayName("suggestWorldTypes should filter by input")
        void suggestWorldTypesFilter() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestWorldTypes(player, "ne");

            assertThat(suggestions).containsExactly("NETHER");
        }

        @Test
        @DisplayName("suggestOptions should filter by input")
        void suggestOptionsFilter() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestOptions(player, "p");

            assertThat(suggestions).contains("pvp");
        }

        @Test
        @DisplayName("suggestBooleans should filter by input")
        void suggestBooleansFilter() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestBooleans(player, "t");

            assertThat(suggestions).containsExactly("true");
        }
    }

    @Nested
    @DisplayName("Wizard Command")
    class WizardCommand {

        @Test
        @DisplayName("startWizard should deny when no permission")
        void startWizardNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.create", false);

            command.startWizard(player);

            assertThat(replies(player)).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Difficulty Command")
    class DifficultyCommand {

        @Test
        @DisplayName("setDifficulty should set difficulty on world and settings")
        void setDifficultySuccess() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setDifficulty(player, "world", "HARD");

                assertThat(settings.getDifficulty()).isEqualTo("HARD");
                verify(world).setDifficulty(org.bukkit.Difficulty.HARD);
                verify(mockWorldService).changeSettings(eq("world"), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("setDifficulty should deny when no permission")
        void setDifficultyNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.settings", false);

            command.setDifficulty(player, "world", "EASY");

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("setDifficulty should handle world not found")
        void setDifficultyWorldNotFound() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                bukkit.when(() -> Bukkit.getWorld("unknown")).thenReturn(null);

                PlayerMock player = operator();

                command.setDifficulty(player, "unknown", "EASY");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("setDifficulty should handle invalid difficulty level")
        void setDifficultyInvalidLevel() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                PlayerMock player = operator();

                command.setDifficulty(player, "world", "IMPOSSIBLE");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("setDifficulty should accept PEACEFUL level")
        void setDifficultyPeaceful() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setDifficulty(player, "world", "peaceful");

                assertThat(settings.getDifficulty()).isEqualTo("PEACEFUL");
                verify(world).setDifficulty(org.bukkit.Difficulty.PEACEFUL);
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }
    }

    @Nested
    @DisplayName("Post-Teleport Command Management")
    class PostCmdCommands {

        @Test
        @DisplayName("addPostCmd should add command when no existing commands")
        void addPostCmdNewCommand() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands(null);
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.addPostCmd(player, "world", new String[]{"say", "hello"});

                assertThat(settings.getPostTeleportCommands()).isEqualTo("say hello");
                verify(mockWorldService).changeSettings(eq("world"), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("addPostCmd should join an unquoted multi-word command with single spaces and store it exactly")
        void addPostCmdMultiWordCommand() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands(null);
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.addPostCmd(player, "world", new String[]{"say", "hi", "there"});

                assertThat(settings.getPostTeleportCommands()).isEqualTo("say hi there");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("addPostCmd should reject an empty command with the existing invalid-argument message")
        void addPostCmdRejectsEmptyCommand() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                PlayerMock player = operator();

                command.addPostCmd(player, "world", new String[0]);

                verify(mockWorldService, never()).getOrCreateSettings(anyString());
                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertReply(player, "worlds.error.invalid_value");
            }
        }

        @Test
        @DisplayName("addPostCmd should append command when existing commands exist")
        void addPostCmdAppendCommand() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands("say hello");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.addPostCmd(player, "world", new String[]{"gamemode", "survival"});

                assertThat(settings.getPostTeleportCommands()).isEqualTo("say hello\ngamemode survival");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("addPostCmd should append to empty string")
        void addPostCmdEmptyExisting() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands("");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.addPostCmd(player, "world", new String[]{"say", "welcome"});

                assertThat(settings.getPostTeleportCommands()).isEqualTo("say welcome");
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("addPostCmd should deny when no permission")
        void addPostCmdNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.settings", false);

            command.addPostCmd(player, "world", new String[]{"say", "hello"});

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }

        @Test
        @DisplayName("listPostCmd should deny when no permission")
        void listPostCmdNoPermission() {
            // The world must resolve as loaded here, so that only the permission check (not the
            // name-format check the two sibling handlers already share with this one) is what
            // stands between the caller and getOrCreateSettings.
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                PlayerMock player = operator();
                player.addAttachment(framework, "ultiworlds.admin.settings", false);

                command.listPostCmd(player, "world");

                verify(mockWorldService, never()).getOrCreateSettings(anyString());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("listPostCmd should list commands")
        void listPostCmdWithCommands() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands("say hello\ngamemode survival");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.listPostCmd(player, "world");

                // header + 2 command items
                assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(3);
            }
        }

        @Test
        @DisplayName("listPostCmd should show empty message when no commands")
        void listPostCmdEmpty() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands(null);
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.listPostCmd(player, "world");

                // header + empty message
                assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(2);
            }
        }

        @Test
        @DisplayName("listPostCmd should show empty message when commands is empty string")
        void listPostCmdEmptyString() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands("");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.listPostCmd(player, "world");

                assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(2);
            }
        }

        @Test
        @DisplayName("listPostCmd should still work for a loaded world whose name predates the wizard's format")
        void listPostCmdAllowsANameOutsideTheWizardFormat() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("legacy.world")).thenReturn(world);
                when(world.getName()).thenReturn("legacy.world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("legacy.world");
                settings.setPostTeleportCommands("say hello");
                when(mockWorldService.getOrCreateSettings("legacy.world")).thenReturn(settings);

                PlayerMock player = operator();

                command.listPostCmd(player, "legacy.world");

                verify(mockWorldService).getOrCreateSettings("legacy.world");
            }
        }

        @Test
        @DisplayName("clearPostCmd should clear all commands")
        void clearPostCmdSuccess() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setPostTeleportCommands("say hello\ngamemode survival");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.clearPostCmd(player, "world");

                assertThat(settings.getPostTeleportCommands()).isNull();
                verify(mockWorldService).changeSettings(eq("world"), any());
                assertThat(replies(player)).hasSize(1);
            }
        }

        @Test
        @DisplayName("clearPostCmd should deny when no permission")
        void clearPostCmdNoPermission() {
            PlayerMock player = operator();
            player.addAttachment(framework, "ultiworlds.admin.settings", false);

            command.clearPostCmd(player, "world");

            verify(mockWorldService, never()).changeSettings(anyString(), any());
            assertThat(replies(player)).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Handle Help Extended")
    class HandleHelpExtended {

        // Before UltiKits/UltiWorlds#19 this asserted that a non-player got nothing, which was
        // unreachable anyway: the whole class was player-only, so the framework refused a
        // non-player before handleHelp. The class now admits the console for /world delete, so
        // "/world help" from the console reaches handleHelp and must say something true.
        @Test
        @DisplayName("handleHelp shows the console the one subcommand it can run")
        void handleHelpConsole() {
            ConsoleCommandSenderMock sender = new ConsoleCommandSenderMock();

            command.handleHelp(sender);

            assertThat(sender.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.help.header"), sender));
            assertThat(sender.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.help.delete_console"), sender,
                    Arg.string("seconds", "30")));
            assertThat(sender.nextComponentMessage()).isNull();
        }

        @Test
        @DisplayName("handleHelp tells a sender that is neither a player nor the console it can run none")
        void handleHelpOtherNonPlayer() {
            org.bukkit.command.BlockCommandSender sender = mock(org.bukkit.command.BlockCommandSender.class, CALLS_REAL_METHODS);

            command.handleHelp(sender);

            verify(sender).sendMessage(messages.render(messages.key("worlds.world.delete.sender_not_allowed"), sender));
            verify(sender, times(1)).sendMessage(any(Component.class));
        }
    }

    @Nested
    @DisplayName("SetWorldOption Difficulty via set command")
    class SetWorldOptionDifficulty {

        @Test
        @DisplayName("setWorldOption should set difficulty via set command")
        void setWorldOptionDifficultyValid() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "difficulty", "HARD");

                assertThat(settings.getDifficulty()).isEqualTo("HARD");
                verify(world).setDifficulty(org.bukkit.Difficulty.HARD);
                verify(mockWorldService).changeSettings(eq("world"), any());
            }
        }

        @Test
        @DisplayName("setWorldOption difficulty should handle invalid value")
        void setWorldOptionDifficultyInvalid() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world = mock(World.class);
                bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
                when(world.getName()).thenReturn("world");

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.setWorldOption(player, "world", "difficulty", "INSANE");

                verify(mockWorldService, never()).changeSettings(anyString(), any());
                assertThat(replies(player)).hasSize(1);
            }
        }
    }

    @Nested
    @DisplayName("Suggest Difficulties")
    class SuggestDifficulties {

        @Test
        @DisplayName("suggestDifficulties should return all difficulty levels")
        void suggestDifficultiesAll() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestDifficulties(player, "");

            assertThat(suggestions).containsExactly("PEACEFUL", "EASY", "NORMAL", "HARD");
        }

        @Test
        @DisplayName("suggestDifficulties should filter by input")
        void suggestDifficultiesFilter() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestDifficulties(player, "ha");

            assertThat(suggestions).containsExactly("HARD");
        }

        @Test
        @DisplayName("suggestDifficulties should return empty for no match")
        void suggestDifficultiesNoMatch() {
            PlayerMock player = operator();
            List<String> suggestions = command.suggestDifficulties(player, "xyz");

            assertThat(suggestions).isEmpty();
        }
    }

    @Nested
    @DisplayName("List World with null display name")
    class ListWorldsExtended {

        @Test
        @DisplayName("listWorlds should use world name when display name is null")
        void listWorldsNullDisplayName() {
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
                World world1 = mock(World.class);
                when(world1.getName()).thenReturn("world");
                when(world1.getPlayers()).thenReturn(Collections.emptyList());

                when(mockWorldService.getVisibleWorlds()).thenReturn(Collections.singletonList(world1));

                WorldSettings settings = UltiWorldsTestHelper.createSampleWorldSettings("world");
                settings.setDisplayName(null);
                when(mockWorldService.getOrCreateSettings("world")).thenReturn(settings);

                PlayerMock player = operator();

                command.listWorlds(player);

                assertThat(replies(player)).hasSizeGreaterThanOrEqualTo(2);
            }
        }
    }
}
