package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("A refused admin command names the missing permission (UltiWorlds#143)")
class AdminCommandRefusalTest {

    @ParameterizedTest
    @CsvSource({
            "wizard, ultiworlds.admin.create",
            "create test, ultiworlds.admin.create",
            "create test NETHER, ultiworlds.admin.create",
            "load test, ultiworlds.admin.load",
            "unload test, ultiworlds.admin.unload",
            "delete test, ultiworlds.admin.delete",
            "set test pvp true, ultiworlds.admin.settings",
            "protect test, ultiworlds.admin.protect",
            "unprotect test, ultiworlds.admin.protect",
            "block test, ultiworlds.admin.block",
            "unblock test, ultiworlds.admin.block",
            "setspawn, ultiworlds.admin.setspawn",
            "difficulty test HARD, ultiworlds.admin.settings",
            "postcmd test add say hi, ultiworlds.admin.settings",
            "postcmd test list, ultiworlds.admin.settings",
            "postcmd test clear, ultiworlds.admin.settings"})
    void namesTheMissingPermission(String command, String permission, ServerMock server) {
        var player = server.addPlayer();
        player.addAttachment(UltiTools.getInstance(), "ultiworlds.use", true);
        for (String language : new String[]{"en", "zh"}) {
            UltiTools.getInstance().getConfig().set("language", language);

            assertThat(server.dispatchCommand(player, "world " + command)).isTrue();

            assertThat(PlainTextComponentSerializer.plainText().serialize(player.nextComponentMessage()))
                    .isEqualTo(language.equals("en")
                            ? "You don't have permission to use this command! Missing permission: " + permission
                            : "你没有权限使用此命令！缺少权限：" + permission);
            assertThat(player.nextComponentMessage()).isNull();
        }
    }
}
