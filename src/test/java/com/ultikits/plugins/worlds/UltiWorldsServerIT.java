package com.ultikits.plugins.worlds;

import com.ultikits.ultitools.testkit.server.RealServer;
import com.ultikits.ultitools.testkit.server.UltiToolsServerTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsServerTest(alsoInstall = "target/paper-plugins/UltiWorldsPaperProbe.jar")
class UltiWorldsServerIT {
    @Test
    void packagedModuleRegistersCommandsAndPreservesSavedData(RealServer server) throws IOException, InterruptedException {
        server.assertModuleLoaded("UltiWorlds");
        server.assertCommandRegistered("world");
        server.assertCommandRegistered("worlds");
        assertThat(server.console("world delete ultitest_arena"))
                .containsAnyOf("Only a player or the server console", "只有玩家或服务器控制台");
        assertThat(server.console("worldspaperprobe storage")).isEqualTo("WorldProbe scheduled storage");
        String log = waitForProbe(server, "storage");
        server.assertNoErrors();
        assertThat(log).contains("WorldProbe storage=verified inventory=verified");
    }

    @Test
    void localConsoleHelpAndPlayerOnlyRejections(RealServer server) throws IOException, InterruptedException {
        assertThat(server.console("worldspaperprobe console")).isEqualTo("WorldProbe scheduled console");
        String log = waitForProbe(server, "console");
        server.assertNoErrors();
        assertThat(consoleLines(log, "world help", "world"))
                .containsExactly("========== UltiWorlds Help ==========",
                        "/world delete <world> - Delete a world; run the same command again within 30 seconds to confirm");
        assertThat(consoleLines(log, "world", "world list"))
                .containsExactly("This command can only be performed in GAME!");
        assertThat(consoleLines(log, "world list", "done console"))
                .contains("Incorrect argument for command")
                .noneMatch(line -> line.contains("World List"));
    }

    private static List<String> consoleLines(String log, String command, String nextMarker) {
        String start = "] [UltiWorldsPaperProbe]: WorldProbe " + command + "\n";
        String end = "] [UltiWorldsPaperProbe]: WorldProbe " + nextMarker + "\n";
        int from = log.indexOf(start);
        int to = log.indexOf(end, from + start.length());
        assertThat(from).as("Console reply starts after %s", command).isNotNegative();
        assertThat(to).as("Console reply ends before %s", nextMarker).isGreaterThan(from);
        return log.substring(from + start.length(), to).lines()
                .filter(line -> line.contains("] [Server thread/INFO]: "))
                .map(line -> line.substring(line.indexOf("] [Server thread/INFO]: ") + "] [Server thread/INFO]: ".length()))
                .toList();
    }

    private static String waitForProbe(RealServer server, String operation) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        do {
            String log = Files.readString(server.consoleLog());
            if (log.contains("WorldProbe done " + operation)) {
                return log;
            }
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("No completion for the " + operation + " probe; see " + server.consoleLog());
    }
}
