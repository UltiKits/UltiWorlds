package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.World;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("Chat shows a display name in its colours, and only the name (UltiWorlds#145)")
class ColoredDisplayNameTest {
    @Autowired
    private WorldService worlds;
    private PlayerMock player;
    private World arena;

    @BeforeEach
    void setUp(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "en");
        arena = server.getWorld("arena") == null ? server.addSimpleWorld("arena") : server.getWorld("arena");
        player = server.addPlayer();
        player.setOp(true);
        worlds.changeSettings("arena", settings -> {
            settings.setDisplayName("&c&lArena");
            settings.setDescription("");
        });
    }

    private List<String> run(ServerMock server, String command) {
        assertThat(server.dispatchCommand(player, command)).isTrue();
        List<String> lines = new ArrayList<>();
        for (Component line; (line = player.nextComponentMessage()) != null; ) {
            lines.add(LegacyComponentSerializer.legacySection().serialize(line).replaceFirst("\\d+ players", "N players"));
        }
        return lines;
    }

    @Test
    void list(ServerMock server) {
        assertThat(run(server, "world list")).contains("§7- §c§lArena§f §7(N players)");
    }

    @Test
    void info(ServerMock server) {
        assertThat(run(server, "world info arena")).contains("§7Display Name: §c§lArena");
    }

    @Test
    void teleportAndDescription(ServerMock server) {
        worlds.changeSettings("arena", settings -> settings.setDescription("&eWelcome to {world}, {player}!"));
        assertThat(run(server, "world tp arena")).containsExactly("§aTeleported to world: §c§lArena",
                "§eWelcome to §c§lArena§e, " + player.getName() + "!");
        assertThat(player.getWorld()).isSameAs(arena);
    }

    @ParameterizedTest
    @ValueSource(strings = {"displayname", "name", "DisplayName"})
    void set(String option, ServerMock server) {
        assertThat(run(server, "world set arena " + option + " &9Blue"))
                .containsExactly("§aSet " + option + " = §9Blue§a for world arena");
        assertThat(worlds.getOrCreateSettings("arena").getDisplayName()).isEqualTo("&9Blue");
    }

    @Test
    void otherOptionsAreShownAsTyped(ServerMock server) {
        assertThat(run(server, "world set arena description &9Blue"))
                .containsExactly("§aSet description = &9Blue for world arena");
    }

    @Test
    void uppercaseCodesAndPlainNames(ServerMock server) {
        worlds.changeSettings("arena", settings -> settings.setDisplayName("&AArena"));
        assertThat(run(server, "world list")).contains("§7- §aArena§f §7(N players)");
        worlds.changeSettings("arena", settings -> settings.setDisplayName("<red>Arena & more"));
        assertThat(run(server, "world list")).contains("§7- §f<red>Arena & more §7(N players)");
    }
}
