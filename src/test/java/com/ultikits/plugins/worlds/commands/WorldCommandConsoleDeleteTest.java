package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.testsupport.DeleteDialogs;
import com.ultikits.ultitools.ui.CloseReason;
import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.testsupport.DeleteTestStorage;
import com.ultikits.plugins.worlds.testsupport.PaperWorldMetadata;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("/world delete from the console needs a repeat within 30 seconds (UltiWorlds#19)")
class WorldCommandConsoleDeleteTest {
    private static final String WORLD = "scratchw";
    private static final String OTHER = "otherw";
    private static final String MAIN = DeleteTestStorage.MAIN;

    @Autowired
    private WorldConfig config;
    @Autowired
    private WorldService worlds;
    @Autowired
    private WorldCommand command;
    @Autowired
    private Messages messages;
    @TempDir
    private Path temporary;

    private ServerMock server;
    private DeleteTestStorage storage;
    private RecordingConsole console;

    @BeforeEach
    void setUp(ServerMock server) throws Exception {
        this.server = server;
        UltiTools.getInstance().getConfig().set("language", "en");
        console = new RecordingConsole();
        storage = new DeleteTestStorage(server, worlds, config, temporary);
        mount(MAIN);
        mount(WORLD);
        mount(OTHER);
    }

    @AfterEach
    void tearDown() throws IllegalAccessException {
        if (storage != null) {
            storage.close();
        }
    }

    @Test
    void theFirstRequestDeletesNothing() {
        request(WORLD);
        assertThat(server.getWorld(WORLD)).isNotNull();
        assertThat(path(WORLD).resolve("region/r.0.0.mca")).isRegularFile();
        assertThat(console.lines).containsExactly(confirmation(WORLD));
    }

    @Test
    void aConfirmedRemovalLeavesEverySaveByteAndReportsThePaperPath() throws IOException {
        Path region = path(WORLD).resolve("region/r.0.0.mca");
        byte[] saved = {19, 21, 26};
        Files.write(region, saved);

        request(WORLD);
        request(WORLD);

        assertThat(server.getWorld(WORLD)).isNull();
        assertThat(path(WORLD)).isDirectory();
        assertThat(Files.readAllBytes(region)).isEqualTo(saved);
        assertThat(console.lines.getLast()).isEqualTo("World " + WORLD
                + " was unloaded and removed from UltiWorlds management. The save remains at " + path(WORLD)
                + ". Run /world load " + WORLD + " in game to reload it. To delete it permanently, stop the server and remove that directory manually.");
    }

    @Test
    void aConfirmedRemovalReportsThePaperPathInChinese() {
        UltiTools.getInstance().getConfig().set("language", "zh");

        request(WORLD);
        request(WORLD);

        assertUnloadedWithSave();
        assertThat(console.lines.getLast()).isEqualTo("世界 " + WORLD
                + " 已卸载并移出 UltiWorlds 管理。存档仍在 " + path(WORLD) + "。可在游戏内执行 /world load " + WORLD
                + " 重新加载。如需彻底删除，请停服后手动删除该目录。");
    }

    @Test
    void restartingWithThePersistedConfigDoesNotLoadTheRemovedWorld() throws Exception {
        config.setLoadWorldsOnStart(List.of(WORLD, OTHER, "SCRATCHW"));
        config.saveOperatorChange("load_worlds_on_start");
        var plugin = config.getUltiToolsPlugin();
        var database = plugin.getDataOperator(WorldSettings.class);
        var index = Path.of(plugin.getResourceFolderPath(), "world-locations.properties");
        assertThat(worlds.loadWorld(WORLD)).isTrue();
        assertThat(Files.readString(index)).contains(WORLD + ".name=" + WORLD);
        worlds.getOrCreateSettings(WORLD);
        worlds.getOrCreateSettings(OTHER);

        request(WORLD);
        request(WORLD);

        WorldConfig restartedConfig = new WorldConfig(config.getConfigFilePath());
        restartedConfig.init(plugin);
        assertThat(restartedConfig.getLoadWorldsOnStart()).containsExactly(OTHER);
        WorldService restarted = new WorldService();
        UltiWorldsTestHelper.setField(restarted, "plugin", plugin);
        UltiWorldsTestHelper.setField(restarted, "messages", messages);
        UltiWorldsTestHelper.setField(restarted, "config", restartedConfig);
        restarted.init();
        assertThat(server.getWorld(WORLD)).isNull();
        assertThat(server.getWorld(OTHER)).isNotNull();
        assertThat(database.getAll()).extracting(WorldSettings::getWorldName).contains(OTHER).doesNotContain(WORLD);
        assertThat(Files.readString(index)).contains(WORLD + ".name=" + WORLD);
    }

    @Test
    void aPlayerCanReloadARemovedSaveWithItsOriginalUuid() throws IOException {
        var saved = server.getWorld(WORLD);
        UUID uuid = saved.getUID();
        PaperWorldMetadata.writeUuid(path(WORLD), uuid);
        assertThat(worlds.loadWorld(WORLD)).isTrue();
        assertThat(worlds.changeSettings(WORLD, settings -> settings.setProtectBreak(true)).isProtectBreak()).isTrue();
        storage.reopenOnCreate(WORLD);
        request(WORLD);
        request(WORLD);
        assertUnloadedWithSave();

        var player = server.addPlayer();
        player.setOp(true);
        assertThat(server.dispatchCommand(player, "world load " + WORLD)).isTrue();

        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.load.success"),
                player, Arg.string("world", WORLD)));
        assertThat(server.getWorld(WORLD)).isNotNull();
        assertThat(server.getWorld(WORLD).getUID()).isEqualTo(uuid);
        assertThat(worlds.getOrCreateSettings(WORLD).isProtectBreak()).isFalse();
        assertThat(config.getLoadWorldsOnStart()).doesNotContain(WORLD);
    }

    @Test
    void aManuallyRemovedSaveCanBeRecreatedWithTheSameNameAndANewRecord() throws IOException {
        UUID original = removeRecordedWorld();
        Files.move(path(WORLD), temporary.resolve("manual-backup"));
        storage.mountOnCreate();
        var player = server.addPlayer();
        player.setOp(true);

        assertThat(server.dispatchCommand(player, "world create " + WORLD)).isTrue();

        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.create.creating"),
                player, Arg.string("world", WORLD)));
        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.create.success"),
                player, Arg.string("world", WORLD)));
        assertThat(server.getWorld(WORLD)).isNotNull();
        UUID replacement = server.getWorld(WORLD).getUID();
        assertThat(replacement).isNotEqualTo(original);
        assertThat(Files.readString(locationIndex())).contains(WORLD + ".uuid=" + replacement).doesNotContain(original.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "zh"})
    void aMissingSaveGetsAnExplicitLoadReplyWithoutCreatingAnything(String language) throws IOException {
        removeRecordedWorld();
        Files.move(path(WORLD), temporary.resolve("manual-backup"));
        storage.mountOnCreate();
        byte[] previous = Files.readAllBytes(locationIndex());
        UltiTools.getInstance().getConfig().set("language", language);
        var player = server.addPlayer();
        player.setOp(true);

        assertThat(server.dispatchCommand(player, "world load " + WORLD)).isTrue();

        String expected = language.equals("zh") ? "世界 " + WORLD + " 的存档已不在。可用 /world create " + WORLD + " 新建世界。"
                : "The saved world " + WORLD + " is no longer on disk. Use /world create " + WORLD + " to create a new world.";
        assertThat(PlainTextComponentSerializer.plainText().serialize(player.nextComponentMessage())).isEqualTo(expected);
        assertThat(server.getWorld(WORLD)).isNull();
        assertThat(path(WORLD)).doesNotExist();
        assertThat(Files.readAllBytes(locationIndex())).isEqualTo(previous);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "zh"})
    void creatingOverAVerifiedSaveReportsThatTheExistingSaveWasOpened(String language) throws IOException {
        UUID original = removeRecordedWorld();
        storage.reopenOnCreate(WORLD);
        UltiTools.getInstance().getConfig().set("language", language);
        var player = server.addPlayer();
        player.setOp(true);

        String commandLine = "world create " + WORLD + (language.equals("zh") ? " NORMAL" : "");
        assertThat(server.dispatchCommand(player, commandLine)).isTrue();

        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.create.creating"),
                player, Arg.string("world", WORLD)));
        String expected = language.equals("zh") ? "已打开世界 " + WORLD + " 的现有存档，种子和世界类型参数未生效。"
                : "Opened the existing save for world " + WORLD + ". Seed and world type options did not take effect.";
        assertThat(PlainTextComponentSerializer.plainText().serialize(player.nextComponentMessage())).isEqualTo(expected);
        assertThat(server.getWorld(WORLD)).isNotNull();
        assertThat(server.getWorld(WORLD).getUID()).isEqualTo(original);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aRecordedDanglingLinkIsNotAnAbsentSave() throws IOException {
        removeRecordedWorld();
        byte[] previous = Files.readAllBytes(locationIndex());
        Files.move(path(WORLD), temporary.resolve("manual-backup"));
        Path missingTarget = temporary.resolve("missing-target");
        Files.createSymbolicLink(path(WORLD), missingTarget);
        storage.mountOnCreate();
        var player = server.addPlayer();
        player.setOp(true);

        assertThat(server.dispatchCommand(player, "world load " + WORLD)).isTrue();
        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.storage_unverified"),
                player, Arg.string("world", WORLD)));

        assertThat(server.dispatchCommand(player, "world create " + WORLD)).isTrue();
        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.create.creating"),
                player, Arg.string("world", WORLD)));
        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.create.failed"), player));
        assertThat(server.getWorld(WORLD)).isNull();
        assertThat(Files.readSymbolicLink(path(WORLD))).isEqualTo(missingTarget);
        assertThat(missingTarget).doesNotExist();
        assertThat(Files.readAllBytes(locationIndex())).isEqualTo(previous);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "zh"})
    void wizardReportsOpeningAnExistingSaveAndTeleportsIntoIt(String language) throws IOException {
        var saved = server.getWorld(WORLD);
        UUID original = removeRecordedWorld();
        storage.reopenOnCreate(WORLD);
        UltiTools.getInstance().getConfig().set("language", language);
        var player = server.addPlayer();
        player.setOp(true);
        var origin = server.getWorld(MAIN);
        player.teleport(origin.getSpawnLocation());

        assertThat(server.dispatchCommand(player, "world wizard")).isTrue();
        assertThat(player.isConversing()).isTrue();
        List.of(WORLD, "1", "2", "n", "12345", "y").forEach(player::acceptConversationInput);
        assertThat(player.isConversing()).isFalse();
        var prompts = Stream.generate(player::nextComponentMessage).takeWhile(Objects::nonNull).toList();
        assertThat(prompts).isNotEmpty();
        assertThat(player.getWorld()).isSameAs(origin);

        try {
            new TestTime(server).advanceTicks(1);

            String expected = language.equals("zh") ? "已打开世界 " + WORLD + " 的现有存档，种子、世界类型和结构生成参数未生效。"
                    : "Opened the existing save for world " + WORLD + ". Seed, world type and structure generation options did not take effect.";
            assertThat(PlainTextComponentSerializer.plainText().serialize(player.nextComponentMessage())).isEqualTo(expected);
            assertThat(player.nextComponentMessage()).isNull();
            assertThat(player.getWorld()).isSameAs(saved);
            assertThat(player.getWorld().getUID()).isEqualTo(original);
        } finally {
            player.teleport(origin.getSpawnLocation());
        }
    }

    @Test
    void aReplacementSaveWithADifferentUuidIsNeitherLoadedNorOverwritten() throws IOException {
        removeRecordedWorld();
        byte[] previous = Files.readAllBytes(locationIndex());
        Files.move(path(WORLD), temporary.resolve("manual-backup"));
        PaperWorldMetadata.writeUuid(path(WORLD), UUID.randomUUID());
        storage.mountOnCreate();
        byte[] replacement = Files.readAllBytes(path(WORLD).resolve("data/paper/metadata.dat"));
        var player = server.addPlayer();
        player.setOp(true);

        assertThat(server.dispatchCommand(player, "world load " + WORLD)).isTrue();
        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.storage_unverified"),
                player, Arg.string("world", WORLD)));
        assertThat(server.dispatchCommand(player, "world create " + WORLD)).isTrue();
        player.nextComponentMessage();
        assertThat(player.nextComponentMessage()).isEqualTo(messages.render(messages.key("worlds.world.create.failed"), player));
        assertThat(server.getWorld(WORLD)).isNull();
        assertThat(Files.readAllBytes(path(WORLD).resolve("data/paper/metadata.dat"))).isEqualTo(replacement);
        assertThat(Files.readAllBytes(locationIndex())).isEqualTo(previous);
    }

    @ParameterizedTest
    @ValueSource(longs = {29_000, 30_000})
    void repeatInsideOrAtTheBoundaryDeletes(long elapsed) {
        request(WORLD);
        storage.advanceMillis(elapsed);
        request(WORLD);
        assertUnloadedWithSave();
        assertThat(console.lines).containsExactly(confirmation(WORLD), message("deleting", WORLD),
                deleteReply("success", Arg.string("world", WORLD), Arg.string("path", path(WORLD).toString())));
    }

    @Test
    void aRepeatAfterTheWindowStartsAgain() {
        request(WORLD);
        storage.advanceMillis(30_001);
        request(WORLD);
        assertThat(server.getWorld(WORLD)).isNotNull();
        assertThat(path(WORLD)).isDirectory();
        assertThat(console.lines).containsExactly(confirmation(WORLD), confirmation(WORLD));
        storage.advanceMillis(10_000);
        request(WORLD);
        assertUnloadedWithSave();
    }

    @Test
    void aRepeatAfterAnInModuleDeletionDeletesNothing() throws IOException {
        request(WORLD);
        assertThat(worlds.deleteWorld(WORLD)).isPresent();
        mount(WORLD);
        Path marker = Files.createFile(path(WORLD).resolve("replacement.marker"));
        storage.advanceMillis(5_000);
        request(WORLD);
        assertThat(marker).isRegularFile();
        assertThat(server.getWorld(WORLD)).isNotNull();
        assertThat(console.lines).containsExactly(confirmation(WORLD), message("invalidated", WORLD), confirmation(WORLD));
        storage.advanceMillis(5_000);
        request(WORLD);
        assertUnloadedWithSave();
    }

    @Test
    void aBackwardsClockDoesNotConfirm() {
        request(WORLD);
        storage.advanceMillis(-1_000);
        request(WORLD);
        assertThat(path(WORLD)).isDirectory();
        assertThat(console.lines).containsExactly(confirmation(WORLD), confirmation(WORLD));
    }

    @Test
    void aDifferentNameDoesNotConfirm() {
        request(WORLD);
        storage.advanceMillis(5_000);
        request(OTHER);
        assertThat(path(WORLD)).isDirectory();
        assertThat(path(OTHER)).isDirectory();
        storage.advanceMillis(5_000);
        request(WORLD);
        assertUnloadedWithSave();
        assertThat(server.getWorld(OTHER)).isNotNull();
        assertThat(path(OTHER)).isDirectory();
    }

    @Test
    void aDifferentlyCasedNameDoesNotConfirm() {
        storage.alias("SCRATCHW", server.getWorld(WORLD));
        request(WORLD);
        storage.advanceMillis(5_000);
        request("SCRATCHW");
        assertThat(path(WORLD)).isDirectory();
        assertThat(console.lines).containsExactly(confirmation(WORLD), confirmation("SCRATCHW"));
    }

    @Test
    void aProtectedWorldIsRefusedEvenAfterConfirmation() {
        request(WORLD);
        config.setProtectedWorlds(List.of(MAIN, WORLD));
        storage.advanceMillis(5_000);
        request(WORLD);
        assertThat(path(WORLD).resolve("region/r.0.0.mca")).isRegularFile();
        assertThat(console.lines).containsExactly(confirmation(WORLD), message("protected", WORLD));
        config.setProtectedWorlds(List.of(MAIN));
        storage.advanceMillis(5_000);
        request(WORLD);
        assertThat(path(WORLD)).isDirectory();
        assertThat(console.lines).endsWith(confirmation(WORLD));
    }

    @Test
    void theDefaultWorldIsRefused() {
        request(MAIN);
        storage.advanceMillis(5_000);
        request(MAIN);
        assertThat(path(MAIN)).isDirectory();
        String refusal = deleteReply("default");
        assertThat(console.lines).containsExactly(refusal, refusal);
    }

    @Test
    void aSecondRepeatAfterSuccessStartsANewConfirmationForTheVerifiedSave() throws IOException {
        UUID uuid = server.getWorld(WORLD).getUID();
        PaperWorldMetadata.writeUuid(path(WORLD), uuid);
        assertThat(worlds.loadWorld(WORLD)).isTrue();
        request(WORLD);
        storage.advanceMillis(1_000);
        request(WORLD);
        assertUnloadedWithSave();
        console.lines.clear();
        storage.advanceMillis(1_000);
        request(WORLD);
        assertThat(console.lines).containsExactly(confirmation(WORLD));
        assertUnloadedWithSave();
    }

    @Test
    void aRequestIsConsumedOnce() throws IOException {
        request(WORLD);
        storage.advanceMillis(1_000);
        request(WORLD);
        assertUnloadedWithSave();
        mount(WORLD);
        console.lines.clear();
        storage.advanceMillis(1_000);
        request(WORLD);
        assertThat(path(WORLD)).isDirectory();
        assertThat(console.lines).containsExactly(confirmation(WORLD));
    }

    @Test
    void aMissingWorldIsRefused() throws IOException {
        String missing = "ghostw";
        request(missing);
        storage.advanceMillis(1_000);
        mount(missing);
        request(missing);
        assertThat(path(missing)).isDirectory();
        assertThat(console.lines).containsExactly(unverified(missing), confirmation(missing));
    }

    @Test
    void aCommandBlockIsRefused() {
        assertRefused(mock(BlockCommandSender.class, CALLS_REAL_METHODS));
    }

    @Test
    void rconIsRefused() {
        assertRefused(mock(RemoteConsoleCommandSender.class, CALLS_REAL_METHODS));
        request(WORLD);
        assertThat(path(WORLD)).isDirectory();
        assertThat(console.lines).containsExactly(confirmation(WORLD));
    }

    @Test
    void aPlayerStillGetsTheWindow() throws Exception {
        try (var dialogs = new DeleteDialogs(command)) {
            var player = server.addPlayer();
            player.setOp(true);
            var time = new TestTime(server);
            assertThat(server.dispatchCommand(player, "world delete " + WORLD)).isTrue();
            time.advanceTicks(1);
            var first = dialogs.shownTo(player);
            assertThat(server.dispatchCommand(player, "world delete " + WORLD)).isTrue();
            time.advanceTicks(1);
            var second = dialogs.shownTo(player);
            assertThat(second).isNotSameAs(first);
            assertThat(first.result().join()).isEqualTo(new com.ultikits.ultitools.ui.UiResult.Closed<>(CloseReason.REPLACED));
            assertThat(path(WORLD)).isDirectory();
            assertThat(player.nextComponentMessage()).isNull();
        }
    }

    private void assertRefused(CommandSender sender) {
        doReturn(true).when(sender).hasPermission(anyString());
        command.deleteWorld(sender, WORLD);
        storage.advanceMillis(1_000);
        command.deleteWorld(sender, WORLD);
        assertThat(path(WORLD)).isDirectory();
        verify(sender, times(2)).sendMessage(messages.render(messages.key("worlds.world.delete.sender_not_allowed"), sender));
    }

    private Path path(String name) {
        return storage.path(name);
    }

    private void assertUnloadedWithSave() {
        assertThat(server.getWorld(WORLD)).isNull();
        assertThat(path(WORLD).resolve("region/r.0.0.mca")).isRegularFile();
    }

    private UUID removeRecordedWorld() throws IOException {
        UUID uuid = server.getWorld(WORLD).getUID();
        PaperWorldMetadata.writeUuid(path(WORLD), uuid);
        assertThat(worlds.loadWorld(WORLD)).isTrue();
        request(WORLD);
        request(WORLD);
        assertUnloadedWithSave();
        return uuid;
    }

    private Path locationIndex() {
        return Path.of(config.getUltiToolsPlugin().getResourceFolderPath(), "world-locations.properties");
    }

    private void mount(String name) throws IOException {
        storage.mount(name);
    }

    private void request(String name) {
        assertThat(server.dispatchCommand(console, "world delete " + name)).isTrue();
    }

    private String confirmation(String name) {
        return deleteReply("confirm_console", Arg.string("world", name), Arg.string("seconds", "30"));
    }

    private String message(String key, String name) {
        return deleteReply(key, Arg.string("world", name));
    }

    private String unverified(String name) {
        return render("worlds.world.storage_unverified", Arg.string("world", name));
    }

    private String deleteReply(String key, Arg... args) {
        return render("worlds.world.delete." + key, args);
    }

    private String render(String key, Arg... args) {
        return PlainTextComponentSerializer.plainText().serialize(messages.render(messages.key(key), console, args));
    }

    private static final class RecordingConsole extends ConsoleCommandSenderMock {
        private final List<String> lines = new ArrayList<>();
        private final String name = UUID.randomUUID().toString();

        @Override
        public String getName() {
            return name;
        }

        @Override
        public void sendMessage(Component message) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(message));
        }
    }
}
