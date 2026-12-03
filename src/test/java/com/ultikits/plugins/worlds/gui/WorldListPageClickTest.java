package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.time.TestTime;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldListPageClickTest {
    @Autowired
    private WorldService worlds;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void teleportAndPostCommandRunAfterTheClickAndOnlyForAnOnlineViewer(boolean disconnect, ServerMock server) {
        World source = server.addSimpleWorld("click_source_" + disconnect);
        World target = server.addSimpleWorld("click_target_" + disconnect);
        var player = server.addPlayer();
        player.setOp(true);
        player.teleport(source.getSpawnLocation());
        int slot = worlds.getVisibleWorlds().indexOf(target);
        assertThat(slot).isBetween(0, 44);

        List<String> executions = new ArrayList<>();
        String counter = "worldsclickcounter" + disconnect;
        assertThat(server.getCommandMap().register("worldstest", new Command(counter) {
            @Override
            public boolean execute(CommandSender sender, String label, String[] arguments) {
                assertThat(sender).isInstanceOf(ConsoleCommandSender.class);
                assertThat(player.getWorld()).isSameAs(target);
                executions.addAll(List.of(arguments));
                return true;
            }
        })).isTrue();
        worlds.changeSettings(target.getName(), settings -> settings.setPostTeleportCommands(counter + " {player}"));

        var time = new TestTime(server);
        assertThat(server.dispatchCommand(player, "world")).isTrue();
        time.advanceTicks(1);
        var view = player.getOpenInventory();
        assertThat(view.getTopInventory().getItem(slot)).isNotNull();
        var click = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(click);
        assertThat(click.isCancelled()).isTrue();
        assertThat(player.getWorld()).isSameAs(source);
        assertThat(executions).isEmpty();
        if (disconnect) {
            assertThat(player.disconnect()).isTrue();
        }

        time.advanceTicks(1);
        if (disconnect) {
            assertThat(player.getWorld()).isSameAs(source);
            assertThat(executions).isEmpty();
        } else {
            assertThat(player.getWorld()).isSameAs(target);
            assertThat(player.getOpenInventory().getTopInventory()).isNotSameAs(view.getTopInventory());
            assertThat(executions).containsExactly(player.getName());
        }
    }
}
