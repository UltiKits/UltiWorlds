package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.testkit.ui.TestDialogs;
import org.bukkit.World;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldListDispatchTest {
    @Autowired
    private WorldService worlds;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void clickTeleportsAfterTheEventButNotIfThePlayerClosesFirst(boolean close, ServerMock server, TestDialogs dialogs) {
        World lobby = server.addSimpleWorld("list_lobby");
        World target = server.addSimpleWorld("list_target");
        var player = server.addPlayer();
        player.setOp(true);
        player.teleport(lobby.getSpawnLocation());
        int targetSlot = worlds.getVisibleWorlds().indexOf(target);
        assertThat(targetSlot).isGreaterThanOrEqualTo(0);

        TestTime time = new TestTime(server);
        assertThat(server.dispatchCommand(player, "world")).isTrue();
        time.advanceTicks(1);
        assertThat(dialogs.current(player)).isPresent();
        if (close) {
            dialogs.close(player);
        } else if (dialogs.layout(player).isPresent()) {
            dialogs.clickKey(player, "world-" + target.getUID());
        } else {
            dialogs.click(player, new WorldListPage.Visit(target.getUID(), target.getName()));
        }
        assertThat(player.getWorld()).isSameAs(lobby);
        time.advanceTicks(5);
        assertThat(player.getWorld()).isSameAs(close ? lobby : target);
        assertThat(dialogs.current(player)).isEmpty();
        if (close) {
            time.advanceTicks(2);
            assertThat(player.getWorld()).isSameAs(lobby);
        }
    }
}
