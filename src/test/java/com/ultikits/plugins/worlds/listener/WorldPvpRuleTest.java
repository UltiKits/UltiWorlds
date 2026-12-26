package com.ultikits.plugins.worlds.listener;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.commands.WorldCommand;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.testsupport.SharedSqliteDatabase;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.World;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The world's own PvP rule and the module's stored {@code pvp} setting: entering a world never turns on a rule
 * that something else turned off, and still follows the stored setting in both directions.
 */
class WorldPvpRuleTest {

    private static final String WORLD = "arena";

    @TempDir
    Path dir;

    private SharedSqliteDatabase database;
    private World world;
    private World lobby;
    private PlayerMock player;
    private Server here;

    /** One server sharing the database: its own service, and so its own settings cache. */
    private record Server(WorldService worlds, WorldListener listener, WorldCommand command) {}

    @BeforeEach
    void setUp() throws Exception {
        UltiWorldsTestHelper.setUp();
        var mock = MockBukkit.getMock();
        lobby = mock.addSimpleWorld("lobby");
        world = mock.addSimpleWorld(WORLD);
        world.setPVP(true);
        player = mock.addPlayer();
        player.setOp(true);
        database = SharedSqliteDatabase.in(dir);
        here = start();
    }

    @AfterEach
    void tearDown() throws Exception {
        UltiWorldsTestHelper.tearDown();
    }

    private Server start() throws Exception {
        WorldService worlds = new WorldService();
        UltiWorldsTestHelper.setField(worlds, "plugin", UltiWorldsTestHelper.getMockPlugin());
        UltiWorldsTestHelper.setField(worlds, "messages", UltiWorldsTestHelper.messages());
        UltiWorldsTestHelper.setField(worlds, "config", UltiWorldsTestHelper.createDefaultConfig());
        UltiWorldsTestHelper.setField(worlds, "dataOperator", database.openAs(WorldSettings.class));
        WorldListener listener = new WorldListener();
        UltiWorldsTestHelper.setField(listener, "worldService", worlds);
        WorldCommand command = new WorldCommand();
        UltiWorldsTestHelper.setField(command, "messages", UltiWorldsTestHelper.messages());
        UltiWorldsTestHelper.setField(command, "worldService", worlds);
        return new Server(worlds, listener, command);
    }

    private void enter() {
        player.teleport(world.getSpawnLocation());
        here.listener().onPlayerChangeWorld(new PlayerChangedWorldEvent(player, lobby));
        player.teleport(lobby.getSpawnLocation());
    }

    private void storeOnAnotherServer(boolean pvp) throws Exception {
        start().worlds().changeSettings(WORLD, settings -> settings.setPvpEnabled(pvp));
    }

    @Test
    void aRuleTurnedOffOutsideTheModuleStaysOff() {
        assertThat(here.worlds().getOrCreateSettings(WORLD).isPvpEnabled()).isTrue();
        world.setPVP(false);

        enter();
        enter();

        assertThat(world.getPVP()).isFalse();
    }

    @Test
    void aRuleTurnedOffOutsideTheModuleAfterTheModuleTurnedItOnStaysOff() {
        here.command().setWorldOption(player, WORLD, "pvp", "false");
        here.command().setWorldOption(player, WORLD, "pvp", "true");
        world.setPVP(false);

        enter();

        assertThat(world.getPVP()).isFalse();
    }

    @Test
    void aDisabledSettingTurnsTheRuleOffOnEntry() throws Exception {
        storeOnAnotherServer(false);

        enter();

        assertThat(world.getPVP()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"entry", "command"})
    void aSettingEnabledOnAnotherServerIsFollowedAfterARestart(String turnedOffBy) throws Exception {
        if (turnedOffBy.equals("command")) {
            here.command().setWorldOption(player, WORLD, "pvp", "false");
        } else {
            storeOnAnotherServer(false);
            enter();
        }
        assertThat(world.getPVP()).isFalse();
        here = start();
        storeOnAnotherServer(true);

        enter();
        assertThat(world.getPVP()).isTrue();

        // The module has handed the rule back, so a later change made outside it is kept.
        world.setPVP(false);
        enter();
        assertThat(world.getPVP()).isFalse();
    }

    @Test
    void theCommandWritesTheRuleInBothDirections() {
        here.command().setWorldOption(player, WORLD, "pvp", "false");
        assertThat(world.getPVP()).isFalse();
        here.command().setWorldOption(player, WORLD, "pvp", "true");
        assertThat(world.getPVP()).isTrue();

        // Also when the setting was already on and only the rule was off.
        world.setPVP(false);
        here.command().setWorldOption(player, WORLD, "pvp", "true");
        assertThat(world.getPVP()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"true,true,Enabled", "true,false,Disabled", "false,true,Disabled", "false,false,Disabled"})
    void infoShowsPvpOnOnlyWhenBothTheSettingAndTheRuleAreOn(boolean setting, boolean rule, String shown) {
        here.worlds().changeSettings(WORLD, settings -> settings.setPvpEnabled(setting));
        world.setPVP(rule);

        here.command().worldInfo(player, WORLD);
        assertThat(replies()).contains("PVP: " + shown);

        player.teleport(world.getSpawnLocation());
        here.command().worldInfo(player);
        assertThat(replies()).contains("PVP: " + shown);
    }

    private List<String> replies() {
        List<String> lines = new ArrayList<>();
        for (var line = player.nextComponentMessage(); line != null; line = player.nextComponentMessage()) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(line));
        }
        return lines;
    }
}
