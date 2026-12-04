package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.service.DeleteConfirmationWindow;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.testsupport.DeleteTestStorage;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.abstracts.command.CommandKeys;
import com.ultikits.ultitools.abstracts.command.validation.CmdTargetComposition;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.annotations.command.CmdMapping;
import com.ultikits.ultitools.annotations.command.CmdTarget;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.command.UnknownCommandEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;
import org.mockbukkit.mockbukkit.command.CommandSourceStackMock;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code UltiKits/UltiWorlds#19}, console half: {@code /world} now admits the server console at
 * class level so that {@code /world delete} can reach it, and every other subcommand is marked
 * player-only again so that the console gains exactly one capability.
 *
 * <p>These tests go through the framework's real {@code BaseCommandExecutor#onCommand} dispatch --
 * method matching, the validator chain, parameter building -- not through a direct method call,
 * because the sender restriction is enforced there and a direct call would bypass it.
 *
 * <p>Every one of the 21 other mappings (20 before {@code info <world>}, UltiKits/UltiWorlds#17) is walked, not sampled: {@link #everyMappingIsWalked()}
 * reads the {@code @CmdMapping} formats off the class and fails if this table and the class ever
 * disagree.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@DisplayName("/world sender restriction: console reaches delete and nothing else (UltiWorlds#19)")
@UltiToolsTest(UltiWorlds.class)
class WorldCommandConsoleSenderTest {

    /** mapping format -> an argument vector that matches it. {@code delete} is the one console mapping. */
    private static final Map<String, String[]> OTHER_TWENTY = new TreeMap<>();

    static {
        OTHER_TWENTY.put("", new String[0]);
        OTHER_TWENTY.put("list", new String[]{"list"});
        OTHER_TWENTY.put("tp <world>", new String[]{"tp", "scratchw"});
        OTHER_TWENTY.put("wizard", new String[]{"wizard"});
        OTHER_TWENTY.put("create <name>", new String[]{"create", "scratchw"});
        OTHER_TWENTY.put("create <name> <type>", new String[]{"create", "scratchw", "NETHER"});
        OTHER_TWENTY.put("load <name>", new String[]{"load", "scratchw"});
        OTHER_TWENTY.put("unload <name>", new String[]{"unload", "scratchw"});
        OTHER_TWENTY.put("set <world> <option> <value>", new String[]{"set", "scratchw", "pvp", "true"});
        OTHER_TWENTY.put("protect <world>", new String[]{"protect", "scratchw"});
        OTHER_TWENTY.put("unprotect <world>", new String[]{"unprotect", "scratchw"});
        OTHER_TWENTY.put("block <world>", new String[]{"block", "scratchw"});
        OTHER_TWENTY.put("unblock <world>", new String[]{"unblock", "scratchw"});
        OTHER_TWENTY.put("setspawn", new String[]{"setspawn"});
        OTHER_TWENTY.put("difficulty <world> <level>", new String[]{"difficulty", "scratchw", "EASY"});
        OTHER_TWENTY.put("postcmd <world> add <command...>", new String[]{"postcmd", "scratchw", "add", "say", "hi"});
        OTHER_TWENTY.put("postcmd <world> list", new String[]{"postcmd", "scratchw", "list"});
        OTHER_TWENTY.put("postcmd <world> clear", new String[]{"postcmd", "scratchw", "clear"});
        OTHER_TWENTY.put("info", new String[]{"info"});
        OTHER_TWENTY.put("info <world>", new String[]{"info", "scratchw"});
        OTHER_TWENTY.put("help", new String[]{"help"});
    }

    @Autowired
    private Messages messages;
    @Autowired
    private WorldService worlds;
    @Autowired
    private WorldConfig config;
    @TempDir
    private Path temporary;
    private DeleteTestStorage storage;

    @BeforeEach
    void setUp(ServerMock server) throws Exception {
        UltiTools.getInstance().getConfig().set("language", "en");
        storage = new DeleteTestStorage(server, worlds, config, temporary);
        storage.mount(DeleteTestStorage.MAIN);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (storage != null) {
            storage.close();
        }
    }

    static Stream<Arguments> otherTwenty() {
        return OTHER_TWENTY.entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @Test
    @DisplayName("the table walks every @CmdMapping on WorldCommand except delete, and nothing else")
    void everyMappingIsWalked() {
        List<String> formats = Arrays.stream(WorldCommand.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(CmdMapping.class))
                .map(m -> m.getAnnotation(CmdMapping.class).format())
                .filter(format -> !"delete <name>".equals(format))
                .sorted()
                .collect(Collectors.toList());
        assertThat(formats).hasSize(20).containsExactlyElementsOf(OTHER_TWENTY.keySet().stream()
                .filter(format -> !"help".equals(format)).toList());
    }

    @Test
    @DisplayName("the class admits both senders, delete carries no narrowing, and every other mapping is PLAYER")
    void annotationsAreWhatTheLoadTimeGateAccepts() {
        assertThat(WorldCommand.class.getAnnotation(CmdTarget.class).value())
                .isEqualTo(CmdTarget.CmdTargetType.BOTH);
        assertThat(CmdTargetComposition.check(WorldCommand.class)).isEmpty();
        for (Method method : WorldCommand.class.getDeclaredMethods()) {
            CmdMapping mapping = method.getAnnotation(CmdMapping.class);
            if (mapping == null) {
                continue;
            }
            CmdTarget target = method.getAnnotation(CmdTarget.class);
            if ("delete <name>".equals(mapping.format())) {
                assertThat(target).as("delete must not be narrowed").isNull();
            } else {
                assertThat(target).as(mapping.format()).isNotNull();
                assertThat(target.value()).as(mapping.format()).isEqualTo(CmdTarget.CmdTargetType.PLAYER);
            }
        }
    }

    @ParameterizedTest(name = "console: /world {0}")
    @MethodSource("otherTwenty")
    @DisplayName("the console receives the framework refusal or delete-only help")
    void consoleIsRefusedByEveryOtherMapping(String format, String[] args, ServerMock server) {
        var console = new RecordingConsole();
        assertThat(server.dispatchCommand(console, command(args))).isTrue();
        if ("help".equals(format)) {
            assertThat(console.lines).containsExactly(
                    messages.render(messages.key("worlds.help.header"), console),
                    messages.render(messages.key("worlds.help.delete_console"), console,
                            Arg.string("seconds", String.valueOf(DeleteConfirmationWindow.WINDOW_SECONDS))));
        } else if (format.isEmpty()) {
            assertThat(console.lines).containsExactly(messages.render(CommandKeys.PLAYER_ONLY, console));
        } else {
            assertThat(console.lines).containsExactly(Component.text("Incorrect argument for command"));
            console.lines.clear();
            var event = new UnknownCommandEvent(CommandSourceStackMock.from(console), command(args),
                    Component.text("Incorrect argument for command"));
            server.getPluginManager().callEvent(event);
            assertThat(event.message()).isNull();
            assertThat(console.lines.stream().map(PlainTextComponentSerializer.plainText()::serialize))
                    .containsExactly("Unknown command, please enter /world help for help",
                            "========== UltiWorlds Help ==========",
                            "/world delete <world> - Save and unload a world without deleting its save; repeat within 30 seconds to confirm");
        }
        assertThat(server.getWorlds()).extracting(org.bukkit.World::getName).doesNotContain("scratchw");
        assertThat(storage.path("scratchw")).doesNotExist();
    }

    @ParameterizedTest(name = "player: /world {0}")
    @MethodSource("otherTwenty")
    @DisplayName("control: a player with the same arguments is not refused by the sender gate")
    void aPlayerIsStillAdmittedByEveryOtherMapping(String format, String[] args, ServerMock server) {
        var player = server.addPlayer();
        player.setOp(true);
        assertThat(server.dispatchCommand(player, command(args))).isTrue();
        List<Component> sent = new ArrayList<>();
        for (Component line; (line = player.nextComponentMessage()) != null; ) {
            sent.add(line);
        }
        assertThat(sent).doesNotContain(messages.render(CommandKeys.PLAYER_ONLY, player),
                messages.render(CommandKeys.EXECUTION_FAILED, player));
        if ("help".equals(format)) {
            assertThat(sent).contains(messages.render(messages.key("worlds.help.header"), player),
                            messages.render(messages.key("worlds.help.delete"), player))
                    .doesNotContain(messages.render(messages.key("worlds.help.delete_console"), player));
        } else if (format.isEmpty()) {
            new TestTime(server).advanceTicks(1);
            assertThat(player.getOpenInventory().getTopInventory()).isNotNull();
            assertThat(player.getOpenInventory().getTopInventory().getSize()).isEqualTo(54);
        } else {
            assertThat(!sent.isEmpty() || player.isConversing())
                    .as("the player command produced a reply or conversation").isTrue();
        }
    }

    @Test
    @DisplayName("positive control: the console's /world delete passes the sender gate and reaches the command")
    void theConsoleReachesDelete(ServerMock server) {
        var console = new RecordingConsole();
        assertThat(server.dispatchCommand(console, "world delete scratchw")).isTrue();
        assertThat(console.lines).containsExactly(messages.render(messages.key("worlds.world.storage_unverified"),
                console, Arg.string("world", "scratchw")));
    }

    private static String command(String[] args) {
        return args.length == 0 ? "world" : "world " + String.join(" ", args);
    }

    private static final class RecordingConsole extends ConsoleCommandSenderMock {
        private final List<Component> lines = new ArrayList<>();

        @Override
        public void sendMessage(Component message) {
            lines.add(message);
        }
    }
}
