package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.testsupport.DeleteTestStorage;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.testkit.ui.TestDialogs;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldCommandValidationTest {
    private static final String WORLD = "validation_world";

    @Autowired
    private UltiWorlds module;
    @Autowired
    private WorldService worlds;
    @Autowired
    private WorldConfig config;
    @Autowired
    private WorldCommand command;
    @Autowired
    private Messages messages;
    @TempDir
    private Path temporary;

    private ServerMock server;
    private PlayerMock player;
    private DeleteTestStorage storage;

    @BeforeEach
    void setUp(ServerMock server) throws Exception {
        this.server = server;
        UltiTools.getInstance().getConfig().set("language", "en");
        storage = new DeleteTestStorage(server, worlds, config, temporary);
        storage.mount(WORLD);
        player = server.addPlayer();
        player.setOp(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (storage != null) {
            storage.close();
        }
    }

    @Test
    void deleteRejectsAnUnrecordedWorld(TestDialogs dialogs) {
        dispatch("delete ghost_world");
        assertReply("worlds.world.storage_unverified", Arg.string("world", "ghost_world"));
        assertThat(player.getOpenInventory().getTopInventory()).isNull();
        assertThat(dialogs.current(player)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"world/evil", "world\\evil", ".", "..", "", "   "})
    void deleteRejectsAnUnsafeName(String name, TestDialogs dialogs) {
        var inventory = player.getOpenInventory().getTopInventory();
        command.deleteWorld(player, name);
        new TestTime(server).advanceTicks(1);
        assertReply(name.isBlank() && !name.isEmpty() ? "worlds.world.storage_unverified" : "worlds.world.not_found",
                Arg.string("world", name));
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(inventory);
        assertThat(dialogs.current(player)).isEmpty();
        assertThat(storage.path(WORLD).resolve("region/r.0.0.mca")).isRegularFile();
    }

    @ParameterizedTest
    @ValueSource(strings = {"add say hi", "list", "clear"})
    void postCommandsRejectUnknownWorldsWithoutCreatingRows(String arguments) {
        var settings = module.getDataOperator(WorldSettings.class);
        var namesBefore = settings.getAll().stream().map(WorldSettings::getWorldName).toList();

        dispatch("postcmd ghost_world " + arguments);

        assertReply("worlds.world.not_found", Arg.string("world", "ghost_world"));
        assertThat(settings.getAll()).extracting(WorldSettings::getWorldName)
                .containsExactlyInAnyOrderElementsOf(namesBefore);
    }

    @Test
    void loadedWorldIsAcceptedByAllPostCommandOperations() {
        worlds.changeSettings(WORLD, settings -> settings.setPostTeleportCommands(null));

        dispatch("postcmd " + WORLD + " add say hi");
        assertReply("worlds.success.post_cmd_added", Arg.string("world", WORLD));
        assertThat(worlds.getOrCreateSettings(WORLD).getPostTeleportCommands()).isEqualTo("say hi");

        dispatch("postcmd " + WORLD + " list");
        assertMessage("worlds.success.post_cmd_list_header", Arg.string("world", WORLD));
        assertReply("worlds.success.post_cmd_list_item", Arg.string("command", "say hi"));

        dispatch("postcmd " + WORLD + " clear");
        assertReply("worlds.success.post_cmd_cleared", Arg.string("world", WORLD));
        assertThat(worlds.getOrCreateSettings(WORLD).getPostTeleportCommands()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"on,true", "off,false"})
    void recognizedBooleanTokensUpdateBothStoredAndLivePvp(String token, boolean expected) {
        worlds.changeSettings(WORLD, settings -> settings.setPvpEnabled(!expected));
        var world = server.getWorld(WORLD);
        world.setPVP(!expected);

        dispatch("set " + WORLD + " pvp " + token);

        assertReply("worlds.world.set.success", Arg.string("option", "pvp"), Arg.string("value", token),
                Arg.string("world", WORLD));
        assertThat(worlds.getOrCreateSettings(WORLD).isPvpEnabled()).isEqualTo(expected);
        assertThat(world.getPVP()).isEqualTo(expected);
    }

    @Test
    void invalidBooleanTokenLeavesStoredAndLivePvpUntouched() {
        worlds.changeSettings(WORLD, settings -> settings.setPvpEnabled(true));
        var world = server.getWorld(WORLD);
        world.setPVP(true);

        dispatch("set " + WORLD + " pvp maybe");

        assertReply("worlds.error.invalid_value");
        assertThat(worlds.getOrCreateSettings(WORLD).isPvpEnabled()).isTrue();
        assertThat(world.getPVP()).isTrue();
    }

    private void dispatch(String arguments) {
        assertThat(server.dispatchCommand(player, "world " + arguments)).isTrue();
        new TestTime(server).advanceTicks(1);
    }

    private void assertReply(String key, Arg... args) {
        assertMessage(key, args);
        assertThat(player.nextComponentMessage()).isNull();
    }

    private void assertMessage(String key, Arg... args) {
        new MessageAssertions(messages).assertMessage(player, messages.key(key), args);
    }
}
