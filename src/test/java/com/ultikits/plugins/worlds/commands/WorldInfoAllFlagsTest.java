package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Difficulty;
import org.bukkit.World;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("World settings are set and read back through the commands")
class WorldInfoAllFlagsTest {
    @Autowired
    private WorldService worlds;
    @Autowired
    private Messages messages;
    private PlayerMock player;
    private World world;

    @BeforeEach
    void setUp(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "en");
        player = server.addPlayer();
        player.setOp(true);
        world = player.getWorld();
        world.setPVP(true);
    }

    private static List<Field> flags() {
        return Arrays.stream(WorldSettings.class.getDeclaredFields())
                .filter(field -> field.getType() == boolean.class && !Modifier.isStatic(field.getModifiers()))
                .peek(field -> field.setAccessible(true))
                .toList();
    }

    private static String option(Field flag) {
        return flag.getName().replaceFirst("Enabled$", "");
    }

    private static void set(Field flag, WorldSettings settings, boolean value) {
        try {
            flag.setBoolean(settings, value);
        } catch (IllegalAccessException failure) {
            throw new AssertionError(failure);
        }
    }

    private List<String> infoLines(ServerMock server, String arguments) {
        var serializer = LegacyComponentSerializer.legacySection();
        assertThat(server.dispatchCommand(player, "world info" + arguments)).isTrue();
        List<String> lines = new ArrayList<>();
        for (var message = player.nextComponentMessage(); message != null; message = player.nextComponentMessage()) {
            lines.add(serializer.serialize(message));
        }
        return lines;
    }

    @Test
    void twelveFlags() {
        assertThat(flags()).extracting(Field::getName).containsExactlyInAnyOrder(
                "pvpEnabled", "monstersEnabled", "animalsEnabled", "weatherEnabled", "hidden", "locked",
                "blocked", "autoUnload", "protectBreak", "protectPlace", "protectInteract", "protectExplosion");
    }

    @Test
    void everyFlagIsDisplayed(ServerMock server) {
        List<Field> flags = flags();
        for (Field flag : flags) {
            worlds.changeSettings(world.getName(), settings -> flags.forEach(field -> set(field, settings, false)));
            List<String> off = infoLines(server, "");
            assertThat(off).isNotEmpty();
            worlds.changeSettings(world.getName(), settings -> set(flag, settings, true));
            List<String> on = infoLines(server, "");
            assertThat(on).as("/world info with only %s on", flag.getName()).hasSameSizeAs(off).isNotEqualTo(off);
        }
    }

    @Test
    void difficultyIsDisplayed(ServerMock server) {
        world.setDifficulty(Difficulty.HARD);
        assertThat(infoLines(server, "")).contains("§7Difficulty: §fHARD");
    }

    @Test
    void everyFlagCanBeSet(ServerMock server) throws IllegalAccessException {
        for (Field flag : flags()) {
            String command = "world set " + world.getName() + " " + option(flag);
            assertThat(server.dispatchCommand(player, command + " true")).isTrue();
            assertThat(flag.getBoolean(worlds.getOrCreateSettings(world.getName())))
                    .as("set %s true", option(flag)).isTrue();
            assertThat(server.dispatchCommand(player, command + " false")).isTrue();
            assertThat(flag.getBoolean(worlds.getOrCreateSettings(world.getName())))
                    .as("set %s false", option(flag)).isFalse();
        }
    }

    @Test
    void infoOfANamedWorld(ServerMock server) {
        WorldMock other = server.addSimpleWorld("other");
        other.setEnvironment(World.Environment.NETHER);
        assertThat(infoLines(server, " other")).contains("§7Name: §fother", "§7Environment: §fNETHER");

        assertThat(server.dispatchCommand(player, "worlds info missing")).isTrue();
        new MessageAssertions(messages).assertMessage(player, messages.key("worlds.world.not_found"),
                Arg.string("world", "missing"));
        assertThat(player.nextComponentMessage()).isNull();
    }
}
