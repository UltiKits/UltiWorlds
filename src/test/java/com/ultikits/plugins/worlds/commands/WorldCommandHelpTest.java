package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;

import java.util.ArrayList;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldCommandHelpTest {
    @Test
    void adminHelpListsUnprotectAndUnblockBetweenBlockAndDifficulty(ServerMock server) {
        var player = server.addPlayer();
        player.setLocale(Locale.US);
        player.setOp(true);

        assertThat(server.dispatchCommand(player, "world help")).isTrue();

        var labels = new ArrayList<String>();
        Component line;
        while ((line = player.nextComponentMessage()) != null) {
            String text = PlainTextComponentSerializer.plainText().serialize(line);
            if (text.startsWith("/world ")) {
                labels.add(text.split(" ")[1]);
            }
        }
        assertThat(labels).containsSubsequence("block", "unprotect", "unblock", "difficulty");
    }
}
