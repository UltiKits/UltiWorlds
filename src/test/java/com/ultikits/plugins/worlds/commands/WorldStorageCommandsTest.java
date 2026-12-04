package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.config.ConfigOverride;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockbukkit.mockbukkit.ServerMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

@UltiToolsTest(value = UltiWorlds.class, config = @ConfigOverride(module = UltiWorlds.class,
        entity = WorldConfig.class, key = "tp_to_world.enabled", value = "false"))
class WorldStorageCommandsTest {
    @Autowired
    private Messages messages;
    @TempDir
    private Path temporary;

    @ParameterizedTest
    @CsvSource({
            "en-US,world load unknown,worlds.world.storage_unverified,Cannot verify saved world unknown",
            "zh-CN,worlds delete unknown,worlds.world.storage_unverified,无法核实世界 unknown 的存档",
            "en-US,world tp unknown,worlds.world.tp.disabled,Teleporting to worlds via this command is disabled!",
            "zh-CN,worlds tp unknown,worlds.world.tp.disabled,传送"})
    void verifiesLocalizedRepliesFromBothCommandAliases(String locale, String command, String key,
                                                         String expectedText, ServerMock server) throws IOException {
        UltiTools.getInstance().getConfig().set("language", "auto");
        UltiTools.getInstance().getConfig().set("fallback-language", "en");
        var player = server.addPlayer();
        player.setLocale(Locale.forLanguageTag(locale));
        player.setOp(true);
        Arg[] args = command.contains(" tp ") ? new Arg[0] : new Arg[]{Arg.string("world", "unknown")};
        assertThat(PlainTextComponentSerializer.plainText().serialize(messages.render(messages.key(key), player, args)))
                .contains(expectedText);
        ServerMock paper = mock(ServerMock.class, delegatesTo(server));
        doReturn(Files.createDirectories(temporary.resolve("world"))).when(paper).getLevelDirectory();
        try (var bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS)) {
            bukkit.when(Bukkit::getServer).thenReturn(paper);
            assertThat(server.dispatchCommand(player, command)).isTrue();
        }
        new MessageAssertions(messages).assertMessage(player, messages.key(key), args);
        assertThat(player.nextComponentMessage()).isNull();
    }
}
