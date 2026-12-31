package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("/world list hides worlds marked hidden (UltiWorlds#48)")
class WorldCommandListHiddenTest {
    @Autowired
    private WorldService worlds;
    @Autowired
    private Messages messages;

    @Test
    void listHidesWorldsMarkedHidden(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "en");
        var player = server.addPlayer();
        player.setOp(true);
        var visible = server.addSimpleWorld("myworld");
        var hidden = server.addSimpleWorld("secretworld");
        for (var world : server.getWorlds()) {
            if (world != visible) {
                worlds.changeSettings(world.getName(), settings -> settings.setHidden(true));
            }
        }

        assertThat(worlds.getOrCreateSettings(hidden.getName()).isHidden()).isTrue();
        assertThat(worlds.getVisibleWorlds()).containsExactly(visible);
        assertThat(server.dispatchCommand(player, "world list")).isTrue();
        MessageAssertions replies = new MessageAssertions(messages);
        replies.assertMessage(player, messages.key("worlds.world.list.header"), Arg.string("count", "1"));
        replies.assertMessage(player, messages.key("worlds.world.list.item"),
                Arg.string("name", visible.getName()), Arg.string("players", "0"));
        assertThat(player.nextComponentMessage()).isNull();
        player.teleport(visible.getSpawnLocation());
        while (player.nextComponentMessage() != null) { /* drain travel messages */ }
        assertThat(server.dispatchCommand(player, "world list")).isTrue();
        replies.assertMessage(player, messages.key("worlds.world.list.header"), Arg.string("count", "1"));
        assertThat(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(player.nextComponentMessage())).endsWith("(1 player)");
    }
}
