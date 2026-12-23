package com.ultikits.plugins.worlds.config;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.util.WorldText;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.context.BeanRegistry;
import com.ultikits.ultitools.interfaces.impl.logger.PluginLogger;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.ServerMock;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("Removed config/worlds.yml keys are reported when still present")
class RemovedConfigKeysTest {
    private static final String CONFIG = "config/worlds.yml";
    private static final List<String> REMOVED = List.of("gui_title", "messages.world_teleport",
            "messages.world_not_found", "messages.no_permission", "messages.world_created",
            "messages.world_deleted", "unload_empty_worlds", "unload_delay");

    @Autowired
    private Messages messages;
    @Autowired
    private UltiWorlds module;

    @TempDir
    private Path temporary;

    @Test
    void warnsOncePerLeftoverKey() throws Exception {
        File file = temporary.resolve("worlds.yml").toFile();
        var config = new YamlConfiguration();
        REMOVED.forEach(key -> config.set(key, "operator text"));
        config.save(file);

        setLanguage("en");
        List<String> english = warningsFor(file);
        assertThat(english).containsExactlyElementsOf(expectedWarnings(file));
        assertThat(english.getFirst()).contains("still contains 'gui_title'", "worlds.gui.title", "messages/en.yml");
        setLanguage("zh");
        List<String> chinese = warningsFor(file);
        assertThat(chinese).containsExactlyElementsOf(expectedWarnings(file)).isNotEqualTo(english);
        assertThat(chinese.getFirst()).contains("仍包含", "gui_title");
    }

    @Test
    void silentWithoutLeftovers() throws Exception {
        File clean = temporary.resolve("worlds.yml").toFile();
        var config = new YamlConfiguration();
        config.set("default_world", "world");
        config.save(clean);
        assertThat(warningsFor(clean)).isEmpty();
        assertThat(warningsFor(temporary.resolve("absent.yml").toFile())).isEmpty();
    }

    @Test
    void aFailingCheckIsReportedAndNeverFailsEnable() throws Exception {
        setLanguage("en");
        UltiWorlds failing = mock(UltiWorlds.class);
        PluginLogger logger = mock(PluginLogger.class);
        when(failing.getLogger()).thenReturn(logger);
        when(failing.getBeanRegistry()).thenReturn(mock(BeanRegistry.class));
        var messagesField = UltiWorlds.class.getDeclaredField("messages");
        messagesField.setAccessible(true);
        messagesField.set(failing, messages);
        var seam = UltiWorlds.class.getDeclaredMethod("operatorConfigFile");
        seam.setAccessible(true);
        seam.invoke(doThrow(new IllegalStateException("disk unavailable")).when(failing));
        when(failing.registerSelf()).thenCallRealMethod();
        String expected = WorldText.plain(messages, messages.key("worlds.log.removed_key_check_failed"),
                Arg.string("file", CONFIG));

        assertThat(failing.registerSelf()).isTrue();

        verify(logger).warn(any(IllegalStateException.class), eq(expected));
    }

    @Test
    void moduleRunsTheCheckOnEnableAndReload(ServerMock server) throws Exception {
        setLanguage("en");
        server.addSimpleWorld("world");
        Path file = Path.of(module.getResourceFolderPath(), CONFIG);
        byte[] before = Files.readAllBytes(file);
        var config = YamlConfiguration.loadConfiguration(file.toFile());
        REMOVED.forEach(key -> config.set(key, "operator text"));
        config.set("default_world", "missing_removed_key_test");
        config.save(file.toFile());

        List<String> warnings = new ArrayList<>();
        var logger = UltiTools.getInstance().getLogger();
        var handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() { }

            @Override
            public void close() { }
        };
        logger.addHandler(handler);
        try {
            assertThat(module.registerSelf()).isTrue();
            module.reloadSelf();
        } finally {
            logger.removeHandler(handler);
            Files.write(file, before);
            module.reloadSelf();
        }

        List<String> leftoverWarnings = warnings.stream().filter(line -> line.contains("no longer reads")).toList();
        List<String> expected = expectedWarnings(file.toFile()).stream().map(warning -> "[UltiWorlds] " + warning).toList();
        assertThat(leftoverWarnings).containsExactlyElementsOf(java.util.stream.Stream.concat(expected.stream(), expected.stream()).toList());
        assertThat(warnings.stream().filter(line -> line.contains("'missing_removed_key_test', which is not a loaded world")))
                .hasSize(1);
    }

    @Test
    void pathIsNotReExpanded() throws Exception {
        setLanguage("en");
        Path directory = Files.createDirectory(temporary.resolve("srv{KEY}{REASON}"));
        File file = directory.resolve("worlds.yml").toFile();
        var config = new YamlConfiguration();
        config.set("gui_title", "operator text");
        config.save(file);

        assertThat(warningsFor(file)).singleElement().asString().startsWith(file.getPath() + " still contains 'gui_title'");
    }

    private List<String> warningsFor(File file) {
        List<String> warnings = new ArrayList<>();
        RemovedConfigKeys.warnAboutLeftovers(file, warnings::add, messages);
        return warnings;
    }

    private List<String> expectedWarnings(File file) {
        return REMOVED.stream().map(key -> {
            String reason = switch (key) {
                case "gui_title" -> "gui_title";
                case "unload_empty_worlds", "unload_delay" -> key;
                default -> "message";
            };
            return WorldText.plain(messages, messages.key("worlds.removed_key_warning"),
                    Arg.string("file", file.getPath()), Arg.string("key", key),
                    Arg.text("reason", Text.of(messages.key("worlds.removed_key_reason_" + reason))));
        }).toList();
    }

    private static void setLanguage(String code) {
        UltiTools.getInstance().getConfig().set("language", code);
    }
}
