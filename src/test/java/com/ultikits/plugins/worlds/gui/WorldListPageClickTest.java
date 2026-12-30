package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.time.TestTime;
import org.bukkit.World;
import com.ultikits.ultitools.testkit.ui.TestDialogs;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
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
    @ValueSource(strings = {"dead", "moved", "hidden", "revoked", "locked", "escape"})
    void staleVisitDoesNotTeleport(String change, ServerMock server, TestDialogs dialogs) {
        var source = server.addSimpleWorld("from_" + change);
        var target = server.addSimpleWorld("to_" + change);
        for (World world : server.getWorlds()) {
            worlds.changeSettings(world.getName(), settings -> settings.setHidden(world != target));
        }
        var player = server.addPlayer();
        player.setOp(true);
        player.teleport(source.getSpawnLocation());
        var time = new TestTime(server);
        assertThat(server.dispatchCommand(player, "world")).isTrue();
        time.advanceTicks(2);
        assertThat(dialogs.current(player)).isPresent();
        if ("escape".equals(change)) {
            dialogs.close(player);
        } else {
            select(dialogs, player, target);
            switch (change) {
                case "dead" -> player.setHealth(0);
                case "moved" -> player.teleport(server.addSimpleWorld("elsewhere").getSpawnLocation());
                case "hidden" -> worlds.changeSettings(target.getName(), settings -> settings.setHidden(true));
                case "revoked" -> player.setOp(false);
                case "locked" -> {
                    player.setOp(false);
                    player.addAttachment(com.ultikits.ultitools.UltiTools.getInstance(), "ultiworlds.use", true);
                    worlds.changeSettings(target.getName(), settings -> settings.setLocked(true));
                }
            }
        }
        time.advanceTicks(5);
        assertThat(player.getWorld()).isNotSameAs(target);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void teleportAndPostCommandRunAfterTheClickAndOnlyForAnOnlineViewer(boolean disconnect, ServerMock server, TestDialogs dialogs) {
        World source = server.addSimpleWorld("click_source_" + disconnect);
        World target = server.addSimpleWorld("click_target_" + disconnect);
        var player = server.addPlayer();
        player.setOp(true);
        player.teleport(source.getSpawnLocation());
        for (World world : server.getWorlds()) {
            worlds.changeSettings(world.getName(), settings -> settings.setHidden(world != target));
        }
        int slot = worlds.getVisibleWorlds().indexOf(target);
        assertThat(slot).isBetween(0, 7);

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
        time.advanceTicks(5);
        assertThat(dialogs.current(player)).isPresent();
        select(dialogs, player, target);
        assertThat(player.getWorld()).isSameAs(source);
        assertThat(executions).isEmpty();
        if (disconnect) {
            assertThat(player.disconnect()).isTrue();
        }

        time.advanceTicks(5);
        if (disconnect) {
            assertThat(player.getWorld()).isSameAs(source);
            assertThat(executions).isEmpty();
        } else {
            assertThat(player.getWorld()).isSameAs(target);
            assertThat(dialogs.current(player)).isEmpty();
            assertThat(executions).containsExactly(player.getName());
        }
    }

    private void select(TestDialogs dialogs, org.bukkit.entity.Player player, World target) {
        if (dialogs.layout(player).isPresent()) {
            dialogs.clickKey(player, "world-" + target.getUID());
        } else {
            dialogs.click(player, new WorldListPage.Visit(target.getUID(), target.getName()));
        }
    }
}
