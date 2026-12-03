package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.testsupport.DeleteTestStorage;
import com.ultikits.plugins.worlds.testsupport.PaperWorldMetadata;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.interfaces.Query;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.text.MessageAssertions;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("/world delete asks for confirmation (UltiWorlds#19)")
class WorldCommandDeleteConfirmationTest {
    private static final String WORLD = "scratchw";
    private static final String MAIN = DeleteTestStorage.MAIN;
    private static final int OK = 23;
    private static final int CANCEL = 21;

    @Autowired
    private WorldConfig config;
    @Autowired
    private WorldService worlds;
    @Autowired
    private Messages messages;

    @TempDir
    private Path temporary;

    private DeleteTestStorage storage;
    private ServerMock server;
    private PlayerMock player;
    private TestTime time;

    @BeforeEach
    void setUp(ServerMock server) throws Exception {
        this.server = server;
        storage = new DeleteTestStorage(server, worlds, config, temporary);
        storage.mount(MAIN);
        storage.mount(WORLD);
        UltiTools.getInstance().getConfig().set("language", "en");
        player = server.addPlayer();
        player.setOp(true);
        time = new TestTime(server);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (player != null) {
            player.closeInventory();
        }
        if (storage != null) {
            storage.close();
        }
    }

    @Test
    void deleteOpensTheConfirmationPageAndDeletesNothingYet() {
        InventoryView page = open();
        assertThat(page.getTitle()).contains("Confirm Delete: " + WORLD);
        assertSavePresent();
        assertThat(player.nextComponentMessage()).isNull();
    }

    @Test
    void recordedUnloadedWorldOffersConfirmationWithoutLoadingOrDeletingIt() throws IOException {
        PaperWorldMetadata.writeUuid(storage.path(WORLD), server.getWorld(WORLD).getUID());
        assertThat(worlds.unloadWorld(WORLD, true)).isTrue();
        assertThat(worlds.hasRecordedWorld(WORLD)).isTrue();

        assertThat(open().getTopInventory().getSize()).isEqualTo(27);
        assertThat(server.getWorld(WORLD)).isNull();
        assertSavePresent();
        assertThat(player.nextComponentMessage()).isNull();
    }

    @Test
    void confirmingDeletesTheWorldAndReportsIt() {
        click(open(), OK);
        assertThat(storage.path(WORLD)).doesNotExist();
        assertThat(server.getWorld(WORLD)).isNull();
        assertReply("worlds.command.delete.success", worldArgument());
    }

    @Test
    void cancellingDeletesNothing() {
        InventoryView page = open();
        click(page, CANCEL);
        assertThat(player.getOpenInventory().getTopInventory()).isNotSameAs(page.getTopInventory());
        assertSavePresent();
        assertReply("worlds.command.delete.cancelled");
    }

    @Test
    void closingDeletesNothing() {
        InventoryView page = open();
        player.closeInventory();
        click(page, OK);
        assertSavePresent();
        assertThat(player.nextComponentMessage()).isNull();
    }

    @Test
    void aWorldProtectedAfterThePageOpenedIsRefusedOnConfirm() {
        InventoryView page = open();
        config.setProtectedWorlds(List.of(MAIN, WORLD));
        click(page, OK);
        assertSavePresent();
        assertReply("worlds.world.delete.protected", worldArgument());
    }

    @ParameterizedTest
    @ValueSource(longs = {29_000, 30_000})
    void okInsideOrAtTheBoundaryDeletes(long elapsed) {
        InventoryView page = open();
        storage.advanceMillis(elapsed);
        click(page, OK);
        assertThat(storage.path(WORLD)).doesNotExist();
        assertReply("worlds.command.delete.success", worldArgument());
    }

    @Test
    void anOkAfterTheWindowDeletesNothing() {
        InventoryView page = open();
        storage.advanceMillis(30_001);
        click(page, OK);
        assertSavePresent();
        assertReply("worlds.world.delete.expired", worldArgument(), Arg.number("seconds", 30));
    }

    @Test
    void aPageVoidedByAnInModuleDeletionDeletesNothing() throws IOException {
        InventoryView page = open();
        assertThat(worlds.deleteWorld(WORLD)).isTrue();
        assertThat(storage.path(WORLD)).doesNotExist();
        storage.mount(WORLD);
        Path marker = Files.createFile(storage.path(WORLD).resolve("replacement.marker"));
        storage.advanceMillis(5_000);
        click(page, OK);
        assertThat(marker).isRegularFile();
        assertReply("worlds.world.delete.invalidated", worldArgument());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDeletionThatFailsAfterRemovingTheWorldStillVoidsEarlierPages() throws Exception {
        InventoryView page = open();
        var dataOperator = WorldService.class.getDeclaredField("dataOperator");
        dataOperator.setAccessible(true);
        Object original = dataOperator.get(worlds);
        DataOperator<WorldSettings> unavailable = mock(DataOperator.class);
        Query<WorldSettings> query = mock(Query.class);
        when(unavailable.query()).thenReturn(query);
        when(query.where(anyString())).thenReturn(query);
        when(query.eq(any())).thenReturn(query);
        when(query.delete()).thenThrow(new IllegalStateException("database unavailable"));
        dataOperator.set(worlds, unavailable);
        try {
            assertThatThrownBy(() -> worlds.deleteWorld(WORLD)).isInstanceOf(IllegalStateException.class)
                    .hasMessage("database unavailable");
            assertThat(storage.path(WORLD)).doesNotExist();
        } finally {
            dataOperator.set(worlds, original);
        }
        storage.mount(WORLD);
        Path marker = Files.createFile(storage.path(WORLD).resolve("replacement.marker"));
        storage.advanceMillis(5_000);
        click(page, OK);
        assertThat(marker).isRegularFile();
        assertReply("worlds.world.delete.invalidated", worldArgument());
    }

    @Test
    void aWorldReplacedOutsideTheModuleWithinTheWindowIsDeleted() throws IOException {
        InventoryView page = open();
        var original = server.getWorld(WORLD);
        assertThat(server.unloadWorld(original, false)).isTrue();
        Path stashed = Files.move(storage.path(WORLD), temporary.resolve("stashed"));
        storage.mount(WORLD);
        assertThat(server.getWorld(WORLD).getUID()).isNotEqualTo(original.getUID());
        storage.advanceMillis(5_000);
        click(page, OK);
        assertThat(storage.path(WORLD)).doesNotExist();
        assertThat(stashed.resolve("region/r.0.0.mca")).isRegularFile();
        assertReply("worlds.command.delete.success", worldArgument());
    }

    @Test
    void aSecondConfirmDoesNotDeleteAgain() {
        InventoryView page = open();
        click(page, OK);
        click(page, OK);
        assertThat(storage.path(WORLD)).doesNotExist();
        assertReply("worlds.command.delete.success", worldArgument());
    }

    @Test
    void confirmAfterThePermissionIsRevokedDeletesNothing() {
        InventoryView page = open();
        player.setOp(false);
        click(page, OK);
        assertSavePresent();
        assertReply("worlds.error.no_permission");
    }

    @Test
    void refusalsNeverOpenThePage() throws IOException {
        String protectedName = "world_nether";
        storage.mount(protectedName);
        config.setProtectedWorlds(List.of(MAIN, protectedName));
        var inventory = player.getOpenInventory().getTopInventory();

        request(MAIN);
        assertReply("worlds.world.delete.default");
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(inventory);
        request(protectedName);
        assertReply("worlds.world.delete.protected", Arg.string("world", protectedName));
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(inventory);
        request("ghost");
        assertReply("worlds.world.storage_unverified", Arg.string("world", "ghost"));
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(inventory);
        player.addAttachment(UltiTools.getInstance(), "ultiworlds.admin.delete", false);
        request(WORLD);
        assertReply("worlds.error.no_permission");
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(inventory);
        assertSavePresent();
        assertThat(storage.path(protectedName).resolve("region/r.0.0.mca")).isRegularFile();

        player.addAttachment(UltiTools.getInstance(), "ultiworlds.admin.delete", true);
        assertThat(open().getTopInventory()).isNotSameAs(inventory);
    }

    @Test
    void defaultWorldNamedInDifferentCaseCannotBeUnloadedOrDeleted() throws IOException {
        String lobby = "lobby";
        storage.mount(lobby);
        var world = server.getWorld(lobby);
        storage.alias("LOBBY", world);
        config.setDefaultWorld(lobby);
        config.setProtectedWorlds(List.of());
        var before = player.getOpenInventory().getTopInventory();

        assertThat(server.dispatchCommand(player, "world unload LOBBY")).isTrue();
        assertReply("worlds.world.unload.default");
        request("LOBBY");
        assertReply("worlds.world.delete.default");

        assertThat(server.getWorld(lobby)).isSameAs(world);
        assertThat(storage.path(lobby).resolve("region/r.0.0.mca")).isRegularFile();
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(before);
    }

    @Test
    void safeExistingNameOutsideTheCreationPatternCanStillBeDeleted() throws IOException {
        String legacy = "old.world";
        storage.mount(legacy);
        request(legacy);
        InventoryView page = player.getOpenInventory();
        assertThat(page.getTopInventory().getSize()).isEqualTo(27);
        assertThat(storage.path(legacy)).isDirectory();

        click(page, OK);

        assertReply("worlds.command.delete.success", Arg.string("world", legacy));
        assertThat(storage.path(legacy)).doesNotExist();
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    void unrecordedDanglingLinkIsNotAcceptedOrRemoved() throws IOException {
        String unknown = "danglingw";
        Path link = temporary.resolve(unknown);
        Files.createSymbolicLink(link, temporary.resolve("missing"));
        var before = player.getOpenInventory().getTopInventory();

        request(unknown);

        assertReply("worlds.world.storage_unverified", Arg.string("world", unknown));
        assertThat(Files.isSymbolicLink(link)).isTrue();
        assertThat(player.getOpenInventory().getTopInventory()).isSameAs(before);
    }

    private void request(String name) {
        assertThat(server.dispatchCommand(player, "world delete " + name)).isTrue();
        time.advanceTicks(1);
    }

    private InventoryView open() {
        request(WORLD);
        var page = player.getOpenInventory();
        assertThat(page.getTopInventory().getSize()).isEqualTo(27);
        assertThat(page.getTopInventory().getItem(OK).getType()).isEqualTo(Material.GREEN_STAINED_GLASS_PANE);
        assertThat(page.getTopInventory().getItem(CANCEL).getType()).isEqualTo(Material.RED_STAINED_GLASS_PANE);
        return page;
    }

    private void click(InventoryView page, int slot) {
        server.getPluginManager().callEvent(new InventoryClickEvent(page, InventoryType.SlotType.CONTAINER,
                slot, ClickType.LEFT, InventoryAction.PICKUP_ALL));
        time.advanceTicks(1);
    }

    private void assertSavePresent() {
        assertThat(storage.path(WORLD).resolve("region/r.0.0.mca")).isRegularFile();
    }

    private static Arg worldArgument() {
        return Arg.string("world", WORLD);
    }

    private void assertReply(String key, Arg... arguments) {
        new MessageAssertions(messages).assertMessage(player, messages.key(key), arguments);
        assertThat(player.nextComponentMessage()).isNull();
    }
}
