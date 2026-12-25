package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.UltiWorlds;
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
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldDeleteConfirmPageGuardsTest {
    private static final int OK = 23;
    private static final int CANCEL = 21;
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
    void setUp(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "en");
        calls = (WorldDeletion) worlds;
        calls.reset();
        if (server.getWorld(WORLD) == null) {
            server.addSimpleWorld(WORLD);
        }
        player = server.addPlayer();
        player.setOp(true);
        time = new TestTime(server);
    }

    @Test
    void deletesAtMostOnce(ServerMock server) {
        InventoryView window = open(server);
        click(server, window, OK);
        assertThat(calls.deletions).containsExactly(WORLD);
        click(server, window, OK);
        assertThat(calls.deletions).containsExactly(WORLD);
        assertReply("worlds.world.delete.success", Arg.string("world", WORLD), Arg.string("path", WORLD));
    }

    @Test
    void confirmWithoutThePermissionDeletesNothing(ServerMock server) {
        InventoryView window = open(server);
        player.setOp(false);
        click(server, window, OK);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.error.no_command_permission", Arg.string("permission", "ultiworlds.admin.delete"));
    }

    @Test
    void anOkAfterCloseDeletesNothing(ServerMock server) {
        InventoryView window = open(server);
        player.closeInventory();
        click(server, window, OK);
        assertThat(calls.deletions).isEmpty();
        assertThat(player.nextComponentMessage()).isNull();
    }

    @Test
    void anOkSlotClickInThePlayersOwnInventoryDeletesNothing(ServerMock server) {
        InventoryView window = open(server);
        click(server, window, bottomSlot(window, OK));
        assertThat(calls.deletions).isEmpty();
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(window.getTopInventory());
    }

    @Test
    void anOkClickInThePagesOwnInventoryDeletes(ServerMock server) {
        InventoryView window = open(server);
        click(server, window, bottomSlot(window, OK));
        assertThat(calls.deletions).isEmpty();
        click(server, window, OK);
        assertThat(calls.deletions).containsExactly(WORLD);
    }

    @Test
    void confirmWithThePermissionDeletes(ServerMock server) {
        InventoryView window = open(server);
        assertThat(player.hasPermission("ultiworlds.admin.delete")).isTrue();
        click(server, window, OK);
        assertThat(calls.deletions).containsExactly(WORLD);
        assertReply("worlds.world.delete.success", Arg.string("world", WORLD), Arg.string("path", WORLD));
    }

    @Test
    void failedDeletionReportsOnlyFailureAndClosesThePage(ServerMock server) {
        InventoryView window = open(server);
        calls.succeeds = false;
        click(server, window, OK);
        assertThat(calls.deletions).containsExactly(WORLD);
        assertThat(player.getOpenInventory().getTopInventory()).isNotSameAs(window.getTopInventory());
        assertReply("worlds.world.delete.failed");
    }

    @Test
    void cancelClosesWithoutDeleting(ServerMock server) {
        InventoryView window = open(server);
        click(server, window, CANCEL);
        assertThat(player.getOpenInventory().getTopInventory()).isNotSameAs(window.getTopInventory());
        click(server, window, OK);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.command.delete.cancelled");
    }

    @Test
    void aNowProtectedWorldCannotBeDeleted(ServerMock server) {
        InventoryView window = open(server);
        calls.protectedNow = true;
        click(server, window, OK);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.protected", Arg.string("world", WORLD));
    }

    @Test
    void aNowDefaultWorldCannotBeDeleted(ServerMock server) {
        InventoryView window = open(server);
        calls.config.setDefaultWorld("SCRATCHW");
        click(server, window, OK);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.default");
    }

    @Test
    void expiresAfterThirtySeconds(ServerMock server) {
        InventoryView window = open(server);
        calls.now += DeleteConfirmationWindow.WINDOW_MILLIS + 1;
        click(server, window, OK);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.expired", Arg.string("world", WORLD),
                Arg.number("seconds", DeleteConfirmationWindow.WINDOW_SECONDS));
    }

    @Test
    void refusesAnOlderWindowAfterAnotherDeletionStarts(ServerMock server) {
        InventoryView window = open(server);
        calls.now++;
        worlds.getDeleteConfirmationWindow().invalidate("SCRATCHW");
        click(server, window, OK);
        assertThat(calls.deletions).isEmpty();
        assertReply("worlds.world.delete.invalidated", Arg.string("world", WORLD));
    }

    private InventoryView open(ServerMock server) {
        assertThat(server.dispatchCommand(player, "world delete " + WORLD)).isTrue();
        assertThat(calls.deletions).isEmpty();
        time.advanceTicks(1);
        InventoryView window = player.getOpenInventory();
        assertThat(window.getTopInventory().getSize()).isEqualTo(27);
        assertThat(window.getTopInventory().getItem(OK).getType()).isEqualTo(Material.GREEN_STAINED_GLASS_PANE);
        assertThat(window.getTopInventory().getItem(CANCEL).getType()).isEqualTo(Material.RED_STAINED_GLASS_PANE);
        assertThat(player.nextComponentMessage()).isNull();
        return window;
    }

    private static int bottomSlot(InventoryView window, int slot) {
        for (int raw = window.getTopInventory().getSize(); raw < window.countSlots(); raw++) {
            if (window.convertSlot(raw) == slot) {
                return raw;
            }
        }
        throw new AssertionError("No raw slot corresponds to the requested bottom inventory slot");
    }

    private void click(ServerMock server, InventoryView window, int rawSlot) {
        var click = new InventoryClickEvent(window, InventoryType.SlotType.CONTAINER, rawSlot,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(click);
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
