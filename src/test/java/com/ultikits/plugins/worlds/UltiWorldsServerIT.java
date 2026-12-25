package com.ultikits.plugins.worlds;

import com.ultikits.ultitools.testkit.server.RealServer;
import com.ultikits.ultitools.testkit.server.UltiToolsServerTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsServerTest(alsoInstall = "target/paper-plugins/UltiWorldsPaperProbe.jar")
class UltiWorldsServerIT {
    private static final Pattern INFO_PREFIX = Pattern.compile("^\\[(?:[^\\]]*[ /])?INFO]\\s*:[ \\t]?");
    private static final Pattern PAPER_VERSION_BANNER = Pattern.compile("\\*\\*\\* (?:Currently you are \\d+ builds? behind"
            + "|It is highly recommended to download the latest build from https://papermc\\.io/downloads/paper) \\*\\*\\*");
    private static final String PROBE_PREFIX = "[UltiWorldsPaperProbe] WorldProbe ";
    private static final String HELP_HEADER = "========== UltiWorlds Help ==========";
    private static final String HELP_DELETE =
            "/world delete <world> - Save and unload a world without deleting its save; repeat within 30 seconds to confirm";

    @Test
    void packagedModuleRegistersCommandsAndPreservesSavedData(RealServer server) throws IOException, InterruptedException {
        server.assertModuleLoaded("UltiWorlds");
        server.assertCommandRegistered("world");
        server.assertCommandRegistered("worlds");
        assertThat(server.console("world delete ultitest_arena"))
                .containsAnyOf("Only a player or the server console", "只有玩家或服务器控制台");
        assertThat(server.console("worldspaperprobe storage")).isEqualTo("WorldProbe scheduled storage");
        String log = waitForProbe(server, "storage");
        assertThat(log).contains("WorldProbe storage=verified inventory=verified legacy-explicit-load=verified");
        assertThat(log).contains("WorldProbe wizard-open-existing=verified");
        assertThat(log).contains("WorldProbe recreated save with a new UUID after manual removal");
        String prefix = PROBE_PREFIX + "reloaded retained save from ";
        String retainedPath = log.lines().filter(line -> line.contains(prefix))
                .map(line -> line.substring(line.indexOf(prefix) + prefix.length())).findFirst().orElseThrow();
        String missingEnglish = "[UltiWorlds] Cannot verify or load world ultitest_arena: the recorded dimension is missing: " + retainedPath;
        String missingChinese = "[UltiWorlds] 无法验证或加载世界 ultitest_arena：记录对应的维度目录不存在：" + retainedPath;
        assertThat(log).containsAnyOf(missingEnglish, missingChinese);
        server.assertNoErrors(missingEnglish, missingChinese);
        assertThat(log).containsAnyOf(
                "World ultitest_arena was unloaded and removed from UltiWorlds management. The save remains at " + retainedPath
                        + ". Run /world load ultitest_arena in game to reload it. To delete it permanently, stop the server and remove that directory manually.",
                "世界 ultitest_arena 已卸载并移出 UltiWorlds 管理。存档仍在 " + retainedPath
                        + "。可在游戏内执行 /world load ultitest_arena 重新加载。如需彻底删除，请停服后手动删除该目录。");
    }

    @Test
    void startupConfigurationImportsTheUnrecordedLegacyWorld(RealServer server) throws IOException, InterruptedException {
        server.assertModuleLoaded("UltiWorlds");
        assertThat(server.console("worldspaperprobe startup")).isEqualTo("WorldProbe scheduled startup");
        String log = waitForProbe(server, "startup");
        server.assertNoErrors();
        assertThat(log).contains("WorldProbe staged unrecorded legacy worlds before server enable",
                "WorldProbe legacy-startup=verified");
    }

    @Test
    void harmfulArrivalPointsAreReplacedOnTheRealServer(RealServer server) throws IOException, InterruptedException {
        assertThat(server.console("worldspaperprobe arrival")).isEqualTo("WorldProbe scheduled arrival");
        String log = waitForProbe(server, "arrival");
        server.assertNoErrors();
        assertThat(log).contains("WorldProbe arrival=verified");
    }

    @Test
    void localConsoleHelpAndPlayerOnlyRejections(RealServer server) throws IOException, InterruptedException {
        assertThat(server.console("worldspaperprobe console")).isEqualTo("WorldProbe scheduled console");
        String log = waitForProbe(server, "console");
        server.assertNoErrors();
        assertThat(consoleLines(log, "world help", "world"))
                .containsExactly(HELP_HEADER, HELP_DELETE);
        assertThat(consoleLines(log, "world", "world list"))
                .containsExactly("This command can only be performed in GAME!");
        assertThat(consoleLines(log, "world list", "done console"))
                .containsExactly("Unknown command, please enter /world help for help", HELP_HEADER, HELP_DELETE);
    }

    private static List<String> consoleLines(String log, String command, String nextMarker) {
        List<String> messages = log.lines().map(INFO_PREFIX::matcher)
                .filter(prefix -> prefix.find()).map(prefix -> prefix.replaceFirst(""))
                .toList();
        int from = messages.indexOf(PROBE_PREFIX + command);
        int to = messages.indexOf(PROBE_PREFIX + nextMarker);
        assertThat(from).as("Console reply starts after %s; tail: %s", command, logTail(log)).isNotNegative();
        assertThat(to).as("Console reply ends before %s; tail: %s", nextMarker, logTail(log)).isGreaterThan(from);
        return messages.subList(from + 1, to).stream()
                .filter(message -> !PAPER_VERSION_BANNER.matcher(message).matches()).toList();
    }

    private static String logTail(String log) {
        return log.substring(Math.max(0, log.length() - 3500));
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
