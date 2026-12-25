package com.ultikits.plugins.worlds.conversation;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.testsupport.BlockWorld;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.beans.BeanOverrides;
import com.ultikits.ultitools.testkit.beans.ConfigureTestBeans;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldCreateWizardDispatchTest {
    @Autowired
    private Messages messages;
    @Autowired
    private WorldService service;
    private WorldCreation creation;
    private PlayerMock player;
    private World origin;
    private World target;
    private TestTime time;

    @ConfigureTestBeans
    static void replaceWorldCreation(BeanOverrides beans) {
        beans.replace(UltiWorlds.class, WorldService.class, new WorldCreation());
    }

    @BeforeEach
    void setUp(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "auto");
        UltiTools.getInstance().getConfig().set("fallback-language", "en");
        creation = (WorldCreation) service;
        creation.calls.clear();
        creation.logged.clear();
        creation.failure = null;
        creation.openedExisting = false;
        target = server.addSimpleWorld("wizard-destination");
        origin = server.addSimpleWorld("wizard-origin");
        creation.result = target;
        player = server.addPlayer();
        player.setOp(true);
        player.teleport(origin.getSpawnLocation());
        time = new TestTime(server);
    }

    @ParameterizedTest
    @CsvSource({"en-US,Please enter the new world name", "zh-CN,请输入"})
    void followsAllStepsThenCreatesAndTeleportsOnTheNextTick(String locale, String namePrompt, ServerMock server) {
        player.setLocale(Locale.forLanguageTag(locale));
        assertThat(begin(server)).anyMatch(prompt -> prompt.contains(namePrompt));
        player.acceptConversationInput(origin.getName());
        assertThat(drain()).contains(plain("world_exists"), plain("enter_name"));

        player.acceptConversationInput("../outside");
        assertThat(drain()).contains(plain("invalid_name"), plain("enter_name"));
        enterOptions();
        player.acceptConversationInput("yes");

        assertThat(drain()).contains(plain("creating"));
        assertThat(player.isConversing()).isFalse();
        assertThat(creation.calls).isEmpty();
        assertThat(player.getWorld()).isSameAs(origin);

        time.advanceTicks(1);
        assertThat(creation.calls).containsExactly(new Request("Wizard_Test", World.Environment.NETHER,
                WorldType.FLAT, false, "1234"));
        assertThat(player.getWorld()).isSameAs(target);
        assertReply("success", Arg.string("world", "Wizard_Test"));
    }

    @Test
    void cancelEscapesWithoutCreatingOrTeleporting(ServerMock server) {
        begin(server);
        player.acceptConversationInput("Wizard_Test");
        drain();
        player.acceptConversationInput("cancel");

        assertThat(player.isConversing()).isFalse();
        assertReply("cancelled");
        time.advanceTicks(1);
        assertThat(creation.calls).isEmpty();
        assertThat(player.getWorld()).isSameAs(origin);
    }

    @Test
    void sayingNoAtConfirmationCancelsWithoutCreating(ServerMock server) {
        begin(server);
        enterOptions();
        player.acceptConversationInput("no");

        assertThat(player.isConversing()).isFalse();
        assertReply("cancelled");
        time.advanceTicks(1);
        assertThat(creation.calls).isEmpty();
    }

    @Test
    void expiresAtSixtySecondsOfInactivity(ServerMock server) {
        begin(server);
        time.advanceTicks(1199);
        assertThat(player.isConversing()).isTrue();
        assertThat(player.nextComponentMessage()).isNull();

        time.advanceTicks(1);
        assertThat(player.isConversing()).isFalse();
        assertReply("timeout");
        assertThat(creation.calls).isEmpty();
        assertThat(player.getWorld()).isSameAs(origin);
    }

    @ParameterizedTest
    @CsvSource({
            "1,NORMAL,1,NORMAL,y,true,y",
            "normal,NORMAL,normal,NORMAL,yes,true,yes",
            "2,NETHER,2,FLAT,n,false,true",
            "nether,NETHER,flat,FLAT,no,false,1",
            "3,THE_END,3,AMPLIFIED,true,true,是",
            "end,THE_END,amplified,AMPLIFIED,false,false,confirm",
            "the_end,THE_END,4,LARGE_BIOMES,是,true,confirm",
            "1,NORMAL,large,LARGE_BIOMES,否,false,confirm",
            "1,NORMAL,large_biomes,LARGE_BIOMES,1,true,confirm",
            "1,NORMAL,4,LARGE_BIOMES,0,false,confirm"})
    void acceptsEachDocumentedOptionAndRendersItInTheSummary(String environmentInput, World.Environment environment,
            String typeInput, WorldType type, String structureInput, boolean structures, String confirmation, ServerMock server) {
        begin(server);
        for (String step : List.of("Wizard_Test", environmentInput, typeInput, structureInput, "random")) {
            player.acceptConversationInput(step);
        }

        assertThat(drain()).anySatisfy(summary -> assertThat(summary).contains(plain("confirm_header"),
                plain("confirm_env", Arg.text("value", localized("environment." + environment.name().toLowerCase(Locale.ROOT)))),
                plain("confirm_type", Arg.text("value", localized("type." + type.name().toLowerCase(Locale.ROOT)))),
                plain("confirm_structures", Arg.text("value", localized(structures ? "common.yes" : "common.no"))),
                plain("confirm_seed", Arg.text("value", localized("common.random")))));
        player.acceptConversationInput(confirmation);
        assertThat(drain()).containsExactly(plain("creating"));
        assertThat(creation.calls).isEmpty();
        time.advanceTicks(1);
        assertThat(creation.calls).containsExactly(new Request("Wizard_Test", environment, type, structures, null));
        assertReply("success", Arg.string("world", "Wizard_Test"));
    }

    @Test
    void eachInvalidOptionStaysOnItsCurrentStepAndBlankSeedStaysRandom(ServerMock server) {
        begin(server);
        player.acceptConversationInput("Wizard_Test");
        List<String> environment = drain();
        player.acceptConversationInput("moon");
        assertThat(drain()).contains(plain("invalid_environment"), environment.getLast());
        player.acceptConversationInput("1");
        List<String> type = drain();
        player.acceptConversationInput("floating");
        assertThat(drain()).contains(plain("invalid_type"), type.getLast());
        player.acceptConversationInput("1");
        drain();
        player.acceptConversationInput("maybe");
        assertThat(drain()).contains(plain("invalid_yn"), plain("generate_structures"));
        player.acceptConversationInput("yes");
        drain();
        player.acceptConversationInput("");
        List<String> confirm = drain();
        assertThat(confirm).anySatisfy(line -> assertThat(line).contains(
                plain("confirm_seed", Arg.text("value", localized("common.random")))));
        player.acceptConversationInput("maybe");
        assertThat(drain()).contains(plain("invalid_yn"), confirm.getLast());
        assertThat(player.isConversing()).isTrue();
        assertThat(creation.calls).isEmpty();
        player.acceptConversationInput("no");
        assertReply("cancelled");
    }

    @Test
    void failedCreationReportsFailureAndDoesNotTeleport(ServerMock server) {
        begin(server);
        enterOptions();
        creation.result = null;
        player.acceptConversationInput("yes");
        assertThat(drain()).containsExactly(plain("creating"));
        time.advanceTicks(1);

        assertReply("failed", Arg.string("world", "Wizard_Test"));
        assertThat(player.getWorld()).isSameAs(origin);
        assertThat(player.isConversing()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"false,World Wizard_Test has been created!", "true,Opened the existing save for world Wizard_Test."})
    void aRefusedTeleportIsNotReportedAsAnArrival(boolean openedExisting, String created, ServerMock server) {
        begin(server);
        enterOptions();
        creation.openedExisting = openedExisting;
        var refuse = new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler
            public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent event) {
                event.setCancelled(true);
            }
        };
        server.getPluginManager().registerEvents(refuse, UltiTools.getInstance());
        try {
            player.acceptConversationInput("yes");
            drain();
            time.advanceTicks(1);
        } finally {
            org.bukkit.event.HandlerList.unregisterAll(refuse);
        }

        assertThat(player.getWorld()).isSameAs(origin);
        List<String> replies = drain();
        assertThat(replies).hasSize(2);
        assertThat(replies.getFirst()).startsWith(created);
        assertThat(replies.getLast()).isEqualTo("You could not be teleported to world Wizard_Test.");
    }

    @ParameterizedTest
    @CsvSource({"false,World Wizard_Test has been created!", "true,Opened the existing save for world Wizard_Test."})
    void aWorldWithoutASafePlaceIsReportedAndThePlayerStays(boolean openedExisting, String created, ServerMock server) {
        begin(server);
        enterOptions();
        creation.openedExisting = openedExisting;
        creation.result = lavaWorld();
        player.acceptConversationInput("yes");
        drain();
        time.advanceTicks(1);

        assertThat(player.getWorld()).isSameAs(origin);
        List<String> replies = drain();
        assertThat(replies).hasSize(2);
        assertThat(replies.getFirst()).startsWith(created);
        assertThat(replies.getLast()).isEqualTo("World Wizard_Test has no safe place to arrive near its spawn point, so "
                + "you were not teleported. An administrator can enter it in creative or spectator mode and run "
                + "/world setspawn.");
    }

    @Test
    void thePlayerArrivesBesideASpawnInLava(ServerMock server) {
        begin(server);
        enterOptions();
        creation.result = lavaWorld().put(3, 31, 0, Material.NETHERRACK);
        player.acceptConversationInput("yes");
        drain();
        time.advanceTicks(1);

        assertThat(player.getLocation().toVector()).isEqualTo(new Vector(3.5, 32, 0.5));
        assertReply("success", Arg.string("world", "Wizard_Test"));
    }

    private static BlockWorld lavaWorld() {
        BlockWorld world = new BlockWorld("wizard-lava", World.Environment.NETHER)
                .fill(-20, 30, -20, 20, 31, 20, Material.LAVA);
        world.setSpawnLocation(0, 31, 0);
        return world;
    }

    @Test
    void anUnexpectedErrorIsLoggedAndReported(ServerMock server) {
        begin(server);
        enterOptions();
        creation.failure = new IllegalStateException("settings storage failed");
        player.acceptConversationInput("yes");
        assertThat(drain()).containsExactly(plain("creating"));
        time.advanceTicks(1);

        assertThat(drain()).containsExactly("Could not finish creating the world. Ask a server administrator to check the server log.");
        assertThat(creation.logged).containsExactly(creation.failure);
    }

    private List<String> begin(ServerMock server) {
        assertThat(server.dispatchCommand(player, "world wizard")).isTrue();
        assertThat(player.isConversing()).isTrue();
        return drain();
    }

    private void enterOptions() {
        player.acceptConversationInput("Wizard_Test");
        assertThat(drain()).anyMatch(prompt -> prompt.contains(plain("select_environment",
                Arg.text("normal", Text.of(messages.key("worlds.environment.normal"))),
                Arg.text("nether", Text.of(messages.key("worlds.environment.nether"))),
                Arg.text("end", Text.of(messages.key("worlds.environment.the_end"))))));
        player.acceptConversationInput("2");
        assertThat(drain()).contains(plain("select_type", Arg.text("normal", localized("type.normal")),
                Arg.text("flat", localized("type.flat")), Arg.text("amplified", localized("type.amplified")),
                Arg.text("large", localized("type.large_biomes"))));
        player.acceptConversationInput("2");
        assertThat(drain()).contains(plain("generate_structures"));
        player.acceptConversationInput("no");
        assertThat(drain()).contains(plain("enter_seed"));
        player.acceptConversationInput("1234");
        assertThat(drain()).anySatisfy(summary -> assertThat(summary).contains(
                plain("confirm_name", Arg.string("value", "Wizard_Test")),
                plain("confirm_seed", Arg.string("value", "1234")), plain("confirm_question")));
    }

    private List<String> drain() {
        var serializer = PlainTextComponentSerializer.plainText();
        List<String> lines = new ArrayList<>();
        for (var message = player.nextComponentMessage(); message != null; message = player.nextComponentMessage()) {
            lines.add(serializer.serialize(message));
        }
        return lines;
    }

    private String plain(String key, Arg... arguments) {
        return PlainTextComponentSerializer.plainText().serialize(
                messages.render(messages.key("worlds.wizard." + key), player, arguments));
    }

    private Text localized(String key) {
        return Text.of(messages.key("worlds." + key));
    }

    private void assertReply(String key, Arg... arguments) {
        new MessageAssertions(messages).assertMessage(player, messages.key("worlds.wizard." + key), arguments);
        assertThat(player.nextComponentMessage()).isNull();
    }

    private record Request(String name, World.Environment environment, WorldType type, Boolean structures, String seed) { }

    private static final class WorldCreation extends WorldService {
        private final List<Request> calls = new ArrayList<>();
        private World result;
        private RuntimeException failure;
        private boolean openedExisting;
        private final List<Throwable> logged = new ArrayList<>();

        @Override
        public boolean canEnterWorld(Player player, String worldName) {
            return true;
        }

        @Override
        public WorldSettings getOrCreateSettings(String worldName) {
            return WorldSettings.builder().worldName(worldName).build();
        }

        @Override
        public void logCreationError(String name, RuntimeException failure) {
            logged.add(failure);
        }

        @Override
        public WorldCreationResult createWorld(String name, World.Environment environment, WorldType type, Boolean structures, String seed) {
            calls.add(new Request(name, environment, type, structures, seed));
            if (failure != null) {
                throw failure;
            }
            return result == null ? null : new WorldCreationResult(result, openedExisting);
        }
    }
}
