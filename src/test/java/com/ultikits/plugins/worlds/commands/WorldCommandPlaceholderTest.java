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
@DisplayName("Command lines insert operator text as written (UltiKits/UltiWorlds#43)")
class WorldCommandPlaceholderTest {
    @Autowired
    private WorldCommand command;
    @Autowired
    private WorldService worlds;
    @Autowired
    private Messages messages;

    @Test
    void listDisplayName(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "en");
        var player = server.addPlayer();
        var shown = server.addSimpleWorld("display_name_target");
        for (var world : server.getWorlds()) {
            worlds.changeSettings(world.getName(), row -> row.setHidden(world != shown));
        }
        String displayName = "Hub {PLAYERS} <players>";
        worlds.changeSettings(shown.getName(), row -> row.setDisplayName(displayName));

        command.listWorlds(player);

        MessageAssertions reply = new MessageAssertions(messages);
        reply.assertMessage(player, messages.key("worlds.world.list.header"), Arg.string("count", "1"));
        reply.assertMessage(player, messages.key("worlds.world.list.item"),
                Arg.string("name", displayName), Arg.string("players", "0"));
        assertThat(player.nextComponentMessage()).isNull();
    }

    @Test
    void setValue(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "en");
        var player = server.addPlayer();
        player.setOp(true);
        String name = player.getWorld().getName();
        String description = "about {WORLD} <world>";

        command.setWorldOption(player, name, "description", description);

        assertThat(worlds.getOrCreateSettings(name).getDescription()).isEqualTo(description);
        new MessageAssertions(messages).assertMessage(player, messages.key("worlds.world.set.success"),
                Arg.string("option", "description"), Arg.string("value", description), Arg.string("world", name));
        assertThat(player.nextComponentMessage()).isNull();
    }
}
