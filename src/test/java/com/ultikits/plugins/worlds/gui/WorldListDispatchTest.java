package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.time.TestTime;
import org.bukkit.World;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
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
    void clickTeleportsAfterTheEventButNotIfThePlayerClosesFirst(boolean close, ServerMock server) {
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
        var menu = player.getOpenInventory().getTopInventory();
        assertThat(menu.getSize()).isEqualTo(54);
        assertThat(menu.getItem(targetSlot)).isNotNull();
        var click = new InventoryClickEvent(player.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                targetSlot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(click);
        assertThat(click.isCancelled()).isTrue();
        assertThat(player.getWorld()).isSameAs(lobby);
        if (close) {
            player.closeInventory();
        }

        time.advanceTicks(1);
        assertThat(player.getWorld()).isSameAs(close ? lobby : target);
        assertThat(player.getOpenInventory().getTopInventory()).isNotSameAs(menu);
        if (close) {
            time.advanceTicks(2);
            assertThat(player.getWorld()).isSameAs(lobby);
        }
    }
}
