package com.ultikits.plugins.worlds;

import com.ultikits.ultitools.testkit.server.RealServer;
import com.ultikits.ultitools.testkit.server.UltiToolsServerTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsServerTest(alsoInstall = "target/paper-plugins/UltiWorldsPaperProbe.jar")
class UltiWorldsServerIT {
    @Test
    void packagedModuleRegistersCommandsAndPreservesSavedData(RealServer server) {
        server.assertModuleLoaded("UltiWorlds");
        server.assertCommandRegistered("world");
        server.assertCommandRegistered("worlds");
        assertThat(server.console("world list").strip()).isEqualTo("Incorrect argument for command");
        assertThat(server.console("world")).contains("This command can only be performed in GAME!");
        assertThat(server.console("world help")).contains("UltiWorlds Help", "/world delete <world>")
                .doesNotContain("/world list", "/world tp");
        assertThat(server.console("world delete ultitest_arena"))
                .containsAnyOf("Only a player or the server console", "只有玩家或服务器控制台");
        assertThat(server.console("worldspaperprobe")).contains("WorldProbe storage=verified inventory=verified");
        server.assertNoErrors();
    }
}
