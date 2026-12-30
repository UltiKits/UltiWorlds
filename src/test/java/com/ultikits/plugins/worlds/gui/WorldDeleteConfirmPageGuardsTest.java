package com.ultikits.plugins.worlds.gui;

import com.ultikits.ultitools.ui.layout.Theme;
import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.commands.WorldCommand;
import com.ultikits.plugins.worlds.testsupport.DeleteDialogs;
import com.ultikits.plugins.worlds.testsupport.DeleteDialogs.Dialog;
import com.ultikits.ultitools.ui.CloseReason;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.service.DeleteConfirmationWindow;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.beans.BeanOverrides;
import com.ultikits.ultitools.testkit.beans.ConfigureTestBeans;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.MessageKey;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldDeleteConfirmPageGuardsTest {
    @Autowired
    private WorldCommand command;
    private DeleteDialogs dialogs;

    @org.junit.jupiter.api.AfterEach
    void restoreUi() throws Exception {
        if (dialogs != null) {
            dialogs.close();
        }
    }

    private static final String WORLD = "scratchw";

    @Autowired
    private WorldService worlds;
    @Autowired
    private Messages messages;
    private WorldDeletion calls;
    private PlayerMock player;
    private TestTime time;

    @ConfigureTestBeans
    static void replaceWorldDeletion(BeanOverrides beans) {
        beans.replace(UltiWorlds.class, WorldService.class, new WorldDeletion());
    }

    @BeforeEach
    void setUp(ServerMock server) throws Exception {
        UltiTools.getInstance().getConfig().set("language", "en");
        calls = (WorldDeletion) worlds;
        calls.reset();
        if (server.getWorld(WORLD) == null) {
            server.addSimpleWorld(WORLD);
        }
        player = server.addPlayer();
        player.setOp(true);
        time = new TestTime(server);
        dialogs = new DeleteDialogs(command);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void actualDialogOnlyAcceptsYes(boolean yes, ServerMock server,
                                    com.ultikits.ultitools.testkit.ui.TestDialogs live) throws Exception {
        dialogs.close();
        dialogs = null;
        assertThat(server.dispatchCommand(player, "world delete " + WORLD)).isTrue();
        time.advanceTicks(2);
        var shown = live.current(player).orElseThrow();
        assertThat(shown.title()).contains(WORLD);
        assertThat(shown.buttons()).contains("Remove " + WORLD, "Cancel");
        live.click(player, yes);
        time.advanceTicks(4);
        assertThat(calls.deletions).hasSize(yes ? 1 : 0);
        assertThat(live.current(player)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void deadOrMovedViewerCannotDelete(boolean dead, ServerMock server) {
        Dialog window = open(server);
        if (dead) {
            player.setHealth(0);
            assertThat(player.isDead()).isTrue();
        } else {
            player.setLocation(server.addSimpleWorld("moved").getSpawnLocation());
            assertThat(player.getWorld().getName()).isEqualTo("moved");
        }
        click(window, true);
        assertThat(calls.deletions).isEmpty();
    }

    @Test
    void deletesAtMostOnce(ServerMock server) {
        Dialog window = open(server);
        click(window, true);
        assertThat(calls.deletions).containsExactly(WORLD);
        click(window, true);
        assertThat(calls.deletions).containsExactly(WORLD);
        assertReply("worlds.world.delete.success", Arg.string("world", WORLD), Arg.string("path", WORLD));
    }

    @Test
    void confirmWithoutThePermissionDeletesNothing(ServerMock server) {
        Dialog window = open(server);
        player.setOp(false);
        click(window, true);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.error.no_command_permission", Arg.string("permission", "ultiworlds.admin.delete"));
    }

    @ParameterizedTest
    @EnumSource(CloseReason.class)
    void closedDialogsIgnoreLateConfirmation(CloseReason reason, ServerMock server) {
        Dialog window = open(server);
        window.dismiss(reason);
        time.advanceTicks(1);
        click(window, true);
        assertThat(calls.deletions).isEmpty();
        switch (reason) {
            case TIMED_OUT -> assertReply("worlds.world.delete.expired", Arg.string("world", WORLD),
                    Arg.number("seconds", DeleteConfirmationWindow.WINDOW_SECONDS));
            case UNSUPPORTED -> assertReply("worlds.gui.delete.unavailable", Arg.string("world", WORLD));
            default -> assertThat(player.nextComponentMessage()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void offlinePlayerCannotConfirm(boolean answerBeforeDisconnect, ServerMock server) {
        Dialog window = open(server);
        if (answerBeforeDisconnect) {
            window.answer(true);
        }
        assertThat(player.disconnect()).isTrue();
        if (!answerBeforeDisconnect) {
            window.answer(true);
        }
        time.advanceTicks(1);
        assertThat(calls.deletions).isEmpty();
    }

    @Test
    void onlyTheLatestDialogCanConfirm(ServerMock server) {
        Dialog old = open(server);
        Dialog current = open(server);
        click(old, true);
        assertThat(calls.deletions).isEmpty();
        assertThat(current.result()).isNotDone();
        click(current, true);
        assertThat(calls.deletions).containsExactly(WORLD);
    }

    @Test
    void confirmWithThePermissionDeletes(ServerMock server) {
        Dialog window = open(server);
        assertThat(player.hasPermission("ultiworlds.admin.delete")).isTrue();
        click(window, true);
        assertThat(calls.deletions).containsExactly(WORLD);
        assertReply("worlds.world.delete.success", Arg.string("world", WORLD), Arg.string("path", WORLD));
    }

    @Test
    void failedDeletionReportsOnlyFailureAndClosesThePage(ServerMock server) {
        Dialog window = open(server);
        calls.succeeds = false;
        click(window, true);
        assertThat(calls.deletions).containsExactly(WORLD);
        assertThat(window.result()).isDone();
        assertReply("worlds.world.delete.failed");
    }

    @Test
    void cancelClosesWithoutDeleting(ServerMock server) {
        Dialog window = open(server);
        click(window, false);
        assertThat(window.result()).isDone();
        click(window, true);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.command.delete.cancelled");
    }

    @Test
    void aNowProtectedWorldCannotBeDeleted(ServerMock server) {
        Dialog window = open(server);
        calls.protectedNow = true;
        click(window, true);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.protected", Arg.string("world", WORLD));
    }

    @Test
    void aNowDefaultWorldCannotBeDeleted(ServerMock server) {
        Dialog window = open(server);
        calls.config.setDefaultWorld("SCRATCHW");
        click(window, true);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.default");
    }

    @Test
    void expiresAfterThirtySeconds(ServerMock server) {
        Dialog window = open(server);
        calls.now += DeleteConfirmationWindow.WINDOW_MILLIS + 1;
        click(window, true);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.expired", Arg.string("world", WORLD),
                Arg.number("seconds", DeleteConfirmationWindow.WINDOW_SECONDS));
    }

    @Test
    void refusesAnOlderWindowAfterAnotherDeletionStarts(ServerMock server) {
        Dialog window = open(server);
        calls.now++;
        worlds.getDeleteConfirmationWindow().invalidate("SCRATCHW");
        click(window, true);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.invalidated", Arg.string("world", WORLD));
    }

    private Dialog open(ServerMock server) {
        assertThat(server.dispatchCommand(player, "world delete " + WORLD)).isTrue();
        assertThat(calls.deletions).isEmpty();
        time.advanceTicks(1);
        Dialog window = dialogs.shownTo(player);
        assertThat(window.intent().yesTone()).isEqualTo(com.ultikits.ultitools.ui.Tone.DANGER);
        var prompt = window.intent();
        assertThat(prompt.explicitTheme()).isEqualTo(Theme.DARK);
        assertThat(prompt.icon()).isEqualTo(com.ultikits.ultitools.ui.UiIcon.item(org.bukkit.Material.BARRIER));
        var serializer = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection();
        for (var label : java.util.List.of(prompt.title(), prompt.yes(), prompt.no())) {
            assertThat(serializer.serialize(messages.render(label, player))).doesNotContain("§");
        }
        assertThat(window.intent().summary()).isNotNull();
        assertThat(window.options().timeout()).contains(java.time.Duration.ofSeconds(DeleteConfirmationWindow.WINDOW_SECONDS));
        assertThat(player.nextComponentMessage()).isNull();
        return window;
    }

    private void click(Dialog window, boolean confirm) {
        window.answer(confirm);
        time.advanceTicks(1);
    }

    private void assertReply(String key, Arg... arguments) {
        new MessageAssertions(messages).assertMessage(player, messages.key(key), arguments);
        assertThat(player.nextComponentMessage()).isNull();
    }

    private static final class WorldDeletion extends WorldService {
        private final WorldConfig config = new WorldConfig("config/worlds.yml");
        private final List<String> deletions = new ArrayList<>();
        private long now;
        private DeleteConfirmationWindow window;
        private boolean protectedNow;
        private boolean succeeds;

        void reset() {
            config.setDefaultWorld("world");
            deletions.clear();
            now = 0;
            window = new DeleteConfirmationWindow(() -> now);
            protectedNow = false;
            succeeds = true;
        }

        @Override
        public WorldConfig getConfig() {
            return config;
        }

        @Override
        public DeleteConfirmationWindow getDeleteConfirmationWindow() {
            return window;
        }

        @Override
        public boolean isDeleteProtected(String name) {
            return protectedNow;
        }

        @Override
        public Optional<Text> deleteWorld(String name, java.util.function.Consumer<Text> playersLeft) {
            deletions.add(name);
            return succeeds ? Optional.of(Text.of(MessageKey.of("ultiworlds", "worlds.world.delete.success"),
                    Arg.string("world", name), Arg.string("path", name))) : Optional.empty();
        }
    }
}
