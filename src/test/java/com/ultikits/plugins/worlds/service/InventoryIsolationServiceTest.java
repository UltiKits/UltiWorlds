package com.ultikits.plugins.worlds.service;

import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.plugins.worlds.listener.WorldListener;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.interfaces.Query;

import com.ultikits.ultitools.utils.ItemStackUtils;
import com.ultikits.ultitools.interfaces.impl.data.json.SimpleJsonDataOperator;
import com.ultikits.plugins.worlds.testsupport.InterleavingDataOperator;
import com.ultikits.ultitools.interfaces.impl.data.sqlite.SQLiteDataOperator;
import com.ultikits.ultitools.manager.DataSourceTransactionManager;
import org.sqlite.SQLiteDataSource;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests for InventoryIsolationService.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@DisplayName("InventoryIsolationService Tests")
class InventoryIsolationServiceTest {

    private InventoryIsolationService service;
    private WorldConfig mockConfig;
    private DataOperator<WorldInventory> mockDataOperator;
    private UltiToolsPlugin mockPlugin;

    @BeforeEach
    void setUp() throws Exception {
        UltiWorldsTestHelper.setUp();
        mockPlugin = UltiWorldsTestHelper.getMockPlugin();

        service = new InventoryIsolationService();
        mockConfig = UltiWorldsTestHelper.createDefaultConfig();
        when(mockConfig.isPresentInFile("world_isolation.shared_worlds")).thenReturn(true);
        when(mockConfig.sharedGroupsMatchFile()).thenReturn(true);
        mockDataOperator = mock(DataOperator.class);
        doCallRealMethod().when(mockDataOperator).transaction(any(Runnable.class));

        UltiWorldsTestHelper.setField(service, "config", mockConfig);
        UltiWorldsTestHelper.setField(service, "dataOperator", mockDataOperator);
        UltiWorldsTestHelper.setField(service, "plugin", mockPlugin);
        UltiWorldsTestHelper.setField(service, "messages", UltiWorldsTestHelper.messages());

        when(mockPlugin.getDataOperator(WorldInventory.class)).thenReturn(mockDataOperator);
        // A write that matched its stored row: the counted update reports one row written. An
        // unstubbed int on a Mockito mock is 0, which is the "no such row" answer.
        when(mockDataOperator.updateCounted(any())).thenReturn(1);
    }

    @Test
    void stableGroups() {
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("group_1=d,c", "group_0=b,a"));
        service.init();

        assertThat(service.getWorldGroup("a")).isEqualTo("group_0");
        assertThat(service.getWorldGroup("D")).isEqualTo("group_1");
        Query<WorldInventory> query = mockQueryReturning(null);
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        service.loadInventory(player, "a");
        verify(query).eq("group/group_0");
    }

    private void startIsolation(String... groups) {
        when(mockConfig.isSharedWorldIdsMigrated()).thenReturn(true);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of(groups));
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        service.init();
    }

    @Test
    void blockedDetour() {
        startIsolation("group_0=a,b", "c,d");
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        mockQueryReturning(null);
        service.onWorldChange(player, world("a"), world("c"));
        verifyNoInteractions(mockDataOperator);
        service.onWorldChange(player, world("c"), world("hub"));
        service.onWorldChange(player, world("hub"), world("a"));

        var saved = org.mockito.ArgumentCaptor.forClass(WorldInventory.class);
        verify(mockDataOperator, times(2)).updateCounted(saved.capture());
        assertThat(saved.getAllValues()).extracting(WorldInventory::getWorldGroup).containsExactly("group/group_0", "hub");
    }

    private static List<String> chat(Player player) {
        var sent = org.mockito.ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
        verify(player, atLeast(0)).sendMessage(sent.capture());
        return sent.getAllValues().stream()
                .map(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()::serialize).toList();
    }

    private static final String NOT_SWITCHED = "Your inventory could not be switched. You kept your items. "
            + "Return to your original world or contact an administrator.";

    @Test
    void enteringAWorldWithSwitchingDisabledTellsThePlayerOncePerVisit() {
        startIsolation("group_0=a,b", "creative_world");
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        mockQueryReturning(null);

        service.onWorldChange(player, world("a"), world("creative_world"));
        assertThat(chat(player)).containsExactly(NOT_SWITCHED);
        service.saveInventory(player, "creative_world");
        assertThat(chat(player)).hasSize(1);
        service.onWorldChange(player, world("creative_world"), world("b"));
        assertThat(chat(player)).hasSize(1);
        service.onWorldChange(player, world("b"), world("creative_world"));
        assertThat(chat(player)).containsExactly(NOT_SWITCHED, NOT_SWITCHED);
    }

    @Test
    void joiningInAWorldWithSwitchingDisabledStaysSilentUntilLeavingIt() {
        startIsolation("group_0=a,b", "creative_world");
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        World creative = world("creative_world");
        when(player.getWorld()).thenReturn(creative);

        service.onJoin(player);
        assertThat(chat(player)).isEmpty();
        service.onWorldChange(player, creative, world("a"));
        assertThat(chat(player)).containsExactly(NOT_SWITCHED);
    }

    @Test
    void failedTransferThroughBlockedWorld() {
        startIsolation("group_0=a,b", "c,d");
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        mockQueryReturning(null);
        when(mockDataOperator.updateCounted(any())).thenReturn(0);
        assertThat(service.transition(player, world("a"), world("hub")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        clearInvocations(mockDataOperator);
        service.onWorldChange(player, world("hub"), world("c"));
        service.onWorldChange(player, world("c"), world("b"));
        verifyNoInteractions(mockDataOperator);
    }

    private Player restartAfterBlockedCrossing() {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        service.onWorldChange(player, world("hub"), world("a"));
        Player returning = UltiWorldsTestHelper.createMockPlayer("TestPlayer", player.getUniqueId());
        player.getPersistentDataContainer().copyTo(returning.getPersistentDataContainer(), true);
        service.init();
        return returning;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failedMigrationRestoresStoredInventory(boolean collectedBeforeRestart, @TempDir Path dir) throws Exception {
        var db = new SQLiteDataSource();
        db.setUrl("jdbc:sqlite:" + dir.resolve("inventory.db"));
        var table = new SQLiteDataOperator<>(db, WorldInventory.class);
        table.setTransactionManager(new DataSourceTransactionManager(db));
        when(mockPlugin.getDataOperator(WorldInventory.class)).thenReturn(table);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b"));
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        doThrow(new java.io.IOException("read only")).doNothing()
                .when(mockConfig).saveOperatorChange(any(String[].class));
        service.init();

        UUID id = UUID.randomUUID();
        WorldInventory hub = WorldInventory.create(id, "hub");
        hub.setInventoryData("3 gold ingots");
        hub.setArmorData("armor");
        table.insert(hub);
        WorldInventory group = WorldInventory.create(id, "group_0");
        group.setInventoryData("diamonds");
        group.setArmorData("armor");
        table.insert(group);
        var before = table.getById(hub.getId());
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", id);
        join(player, "hub");
        service.onWorldChange(player, world("hub"), world("a"));
        ItemStack[] carried = player.getInventory().getContents();
        if (collectedBeforeRestart) carried[0] = mock(ItemStack.class, "11 emeralds");
        assertThat(table.getById(hub.getId())).isEqualTo(before);

        service.init();
        assertThat(service.getWorldGroup("a")).isEqualTo("group_0");
        Player returning = UltiWorldsTestHelper.createMockPlayer("TestPlayer", id);
        player.getPersistentDataContainer().copyTo(returning.getPersistentDataContainer(), true);
        var inventory = returning.getInventory();
        ItemStack[] emeralds = carried.clone();
        when(inventory.getContents()).thenReturn(emeralds);
        join(returning, "a");
        if (!collectedBeforeRestart) emeralds[0] = mock(ItemStack.class, "11 emeralds");
        ItemStack[] gold = new ItemStack[36];
        ItemStack[] diamonds = new ItemStack[36];
        gold[0] = mock(ItemStack.class, "3 gold ingots");
        diamonds[0] = mock(ItemStack.class, "diamonds");
        try (var codec = mockStatic(ItemStackUtils.class)) {
            codec.when(() -> ItemStackUtils.serializeItems(any())).thenAnswer(call -> {
                ItemStack[] items = call.getArgument(0);
                return items == emeralds && items[0] != null ? "11 emeralds" : items == gold ? "3 gold ingots" : "armor";
            });
            codec.when(() -> ItemStackUtils.deserializeItems("3 gold ingots")).thenReturn(gold);
            codec.when(() -> ItemStackUtils.deserializeItems("diamonds")).thenReturn(diamonds);
            codec.when(() -> ItemStackUtils.deserializeItems("armor")).thenReturn(new ItemStack[4]);
            doAnswer(call -> {
                doReturn((ItemStack[]) call.getArgument(0)).when(inventory).getContents();
                return null;
            }).when(inventory).setContents(any());

            service.onWorldChange(returning, world("a"), world("hub"));
            assertThat(table.getById(hub.getId())).isEqualTo(before);
            assertThat(inventory.getContents()).isSameAs(gold);
            var copies = table.getAll().stream().filter(row -> row.getWorldGroup().startsWith("recovery/")).toList();
            assertThat(copies).as("durable recovery copy of the carried inventory").hasSize(1);
            var copy = copies.getFirst();
            assertThat(copy.getPlayerUuid()).isEqualTo(id.toString());
            assertThat(copy.getInventoryData()).isEqualTo("11 emeralds");
            verify(UltiWorldsTestHelper.getMockLogger()).warn(contains(copy.getWorldGroup()));
            var notice = org.mockito.ArgumentCaptor.forClass(net.kyori.adventure.text.Component.class);
            verify(returning).sendMessage(notice.capture());
            assertThat(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(notice.getValue())).contains(copy.getWorldGroup());
            service.onWorldChange(returning, world("hub"), world("a"));
            assertThat(inventory.getContents()).isSameAs(diamonds);
            assertThat(table.getById(copy.getId()).getInventoryData()).isEqualTo("11 emeralds");
            assertThat(table.getById(hub.getId()).getInventoryData()).isEqualTo("3 gold ingots");
        }
    }

    @Test
    void recoveryWriteFailureKeepsCarriedItems() {
        startIsolation("a,b");
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("group_0=a,b"));
        Player returning = restartAfterBlockedCrossing();
        mockQueryReturning(null);
        when(mockDataOperator.updateCounted(any())).thenReturn(0);
        assertThat(service.transition(returning, world("a"), world("hub")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        verify(returning, never()).setLevel(anyInt());
        service.saveInventory(returning, "hub");
        verify(mockDataOperator, never()).updateCounted(argThat(row -> row.getWorldGroup().equals("hub")));
    }

    @Test
    void restartInBlockedWorld() {
        startIsolation("a,b");
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("group_0=a,b"));
        Player returning = restartAfterBlockedCrossing();
        mockQueryReturning(null);
        service.onWorldChange(returning, world("a"), world("other"));
        assertThat(writtenSnapshot().getWorldGroup()).startsWith("recovery/");
        verify(returning).setLevel(0);
    }

    @Test
    void rejoinDuringDetourCannotSaveThePreviousSession() {
        startIsolation("a,b");
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        when(player.getEntityId()).thenReturn(10);
        service.onWorldChange(player, world("hub"), world("a"));

        // A new entity can still compare equal to the previous player by UUID.
        when(player.getEntityId()).thenReturn(11);
        WorldInventory hub = WorldInventory.create(player.getUniqueId(), "hub");
        hub.setExperienceLevel(7);
        mockQueryReturning(hub);
        service.onWorldChange(player, world("a"), world("hub"));
        verify(player).setLevel(7);
        assertThat(writtenSnapshot().getWorldGroup()).startsWith("recovery/");
    }

    @Test
    void failedReturnKeepsWritesBlocked() {
        startIsolation("a,b");
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("group_0=a,b"));
        Player returning = restartAfterBlockedCrossing();
        when(mockQueryReturning(null).first()).thenThrow(new IllegalStateException("offline")).thenReturn(null);
        assertThat(service.transition(returning, world("a"), world("hub")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        service.saveInventory(returning, "hub");
        service.onWorldChange(returning, world("hub"), world("a"));
        assertThat(writtenSnapshot().getWorldGroup()).startsWith("recovery/");
        verify(returning).setLevel(0);
    }

    @Test
    void ambiguousGroups() {
        when(mockDataOperator.query()).thenThrow(new AssertionError("Accessed storage for an ambiguous group"));
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("group_0=a,b", "group_0=c,d", "e,f"));
        service.init();

        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        World hub = mock(World.class);
        World target = mock(World.class);
        when(hub.getName()).thenReturn("hub");
        when(target.getName()).thenReturn("a");
        service.onWorldChange(player, hub, target);
        service.loadInventory(player, "d");
        service.saveInventory(player, "e");
        verifyNoInteractions(mockDataOperator);
    }

    @Test
    void migrateOnce() throws Exception {
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b", "c,d"));
        service.init();

        verify(mockConfig).setSharedWorldGroups(List.of("group_0=a,b", "group_1=c,d"));
        verify(mockConfig).saveOperatorChange(any(String[].class));
    }

    @Test
    void missingIdsAfterMigrationCannotReclaimOldKeys() {
        when(mockConfig.isSharedWorldIdsMigrated()).thenReturn(true);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("c,d", "a,b"));
        service.init();

        service.loadInventory(mock(Player.class), "a");
        verifyNoInteractions(mockDataOperator);
        verify(UltiWorldsTestHelper.getMockLogger(), times(2)).error(contains("shared_worlds"));
    }

    @Test
    void failedMigrationLeavesLegacyRecordsAlone() throws Exception {
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b"));
        doThrow(new java.io.IOException("read only")).when(mockConfig).saveOperatorChange(any(String[].class));
        service.init();

        service.saveInventory(mock(Player.class), "a");
        verifyNoInteractions(mockDataOperator);
        verify(mockConfig).setSharedWorldGroups(List.of("a,b"));
    }

    @Test
    void unreadableConfigCannotUseDefaultGroups() {
        when(mockConfig.isLastLoadUnparseable()).thenReturn(true);
        service.init();

        service.loadInventory(mock(Player.class), "world");
        verifyNoInteractions(mockDataOperator);
        verify(UltiWorldsTestHelper.getMockLogger()).error(contains("could not be read or updated"));
    }

    @AfterEach
    void tearDown() throws Exception {
        UltiWorldsTestHelper.tearDown();
    }

    /**
     * Helper to mock a query chain that returns a specific result.
     */
    @SuppressWarnings("unchecked")
    private Query<WorldInventory> mockQueryReturning(WorldInventory result) {
        Query<WorldInventory> mockQuery = mock(Query.class);
        when(mockDataOperator.query()).thenReturn(mockQuery);
        when(mockQuery.where(anyString())).thenReturn(mockQuery);
        when(mockQuery.eq(any())).thenReturn(mockQuery);
        when(mockQuery.first()).thenReturn(result);
        return mockQuery;
    }

    private WorldInventory writtenSnapshot() {
        var saved = org.mockito.ArgumentCaptor.forClass(WorldInventory.class);
        verify(mockDataOperator).updateCounted(saved.capture());
        return saved.getValue();
    }

    private World world(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        return world;
    }

    @ParameterizedTest
    @ValueSource(strings = {"exception", "zero", "multiple", "serialization", "armor", "off-hand", "chest"})
    void failedSaveKeepsLiveInventory(String failure) {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "origin");
        source.setInventoryData("old");
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "target");
        target.setInventoryData("saved");
        target.setArmorData("armor");
        target.setEnderChestData("chest");
        when(mockQueryReturning(source).first()).thenReturn(source, target);
        try (var codec = mockStatic(ItemStackUtils.class)) {
            codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live");
            codec.when(() -> ItemStackUtils.deserializeItems("saved")).thenReturn(new ItemStack[36]);
            codec.when(() -> ItemStackUtils.deserializeItems("armor")).thenReturn(new ItemStack[4]);
            codec.when(() -> ItemStackUtils.deserializeItems("chest")).thenReturn(new ItemStack[27]);
            switch (failure) {
                case "exception" -> when(mockDataOperator.updateCounted(any())).thenThrow(new IllegalStateException("offline"));
                case "zero" -> when(mockDataOperator.updateCounted(any())).thenReturn(0);
                case "multiple" -> when(mockDataOperator.updateCounted(any())).thenReturn(2);
                case "serialization" -> codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn(null);
                case "armor" -> codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live", null);
                case "chest" -> codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live", "armor", null);
                case "off-hand" -> {
                    var inventory = player.getInventory();
                    when(inventory.getItemInOffHand()).thenReturn(mock(ItemStack.class));
                }
            }
            service.onWorldChange(player, world("origin"), world("target"));
            verify(player.getInventory(), never()).setContents(any());
            assertThat(source.getInventoryData()).isEqualTo("old");
            verify(mockDataOperator, times(Set.of("exception", "zero", "multiple").contains(failure) ? 1 : 0)).updateCounted(any());
            verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));
            clearInvocations(mockDataOperator);
            // Quit has no module write. Bukkit persists the owner with the live player data.
            service.saveInventory(player, "target");
            Player rejoined = UltiWorldsTestHelper.createMockPlayer("TestPlayer", player.getUniqueId());
            player.getPersistentDataContainer().copyTo(rejoined.getPersistentDataContainer(), true);
            doReturn(player.getInventory()).when(rejoined).getInventory();
            service.saveInventory(rejoined, "target");
            assertThat(service.transition(rejoined, world("target"), world("origin")))
                    .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
            verify(mockDataOperator, never()).updateCounted(any());
            verify(player.getInventory(), never()).setContents(any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"inventory", "armor", "hand", "chest", "effects", "experience",
            "health", "hunger", "oversize", "lookup"})
    void corruptDestinationPreventsWriteAndPartialRestore(String failure) {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "origin");
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "target");
        target.setInventoryData("saved");
        target.setArmorData("armor");
        target.setEnderChestData("chest");
        when(mockConfig.isSeparateEffects()).thenReturn(true);
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        when(mockConfig.isSeparateHealth()).thenReturn(true);
        when(mockConfig.isSeparateHunger()).thenReturn(true);
        var query = mockQueryReturning(source);
        when(query.first()).thenReturn(source, target);
        try (var codec = mockStatic(ItemStackUtils.class)) {
            codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live");
            codec.when(() -> ItemStackUtils.deserializeItems("saved")).thenReturn(new ItemStack[36]);
            codec.when(() -> ItemStackUtils.deserializeItems("armor")).thenReturn(new ItemStack[4]);
            codec.when(() -> ItemStackUtils.deserializeItems("chest")).thenReturn(new ItemStack[27]);
            switch (failure) {
                case "inventory" -> target.setInventoryData("broken");
                case "armor" -> target.setArmorData("broken");
                case "hand" -> target.setOffHandData("broken");
                case "chest" -> target.setEnderChestData("broken");
                case "effects" -> target.setEffectsData("malformed");
                case "experience" -> target.setExperiencePoints(Float.NaN);
                case "health" -> target.setMaxHealth(0);
                case "hunger" -> target.setFoodLevel(-1);
                case "oversize" -> codec.when(() -> ItemStackUtils.deserializeItems("saved")).thenReturn(new ItemStack[100]);
                case "lookup" -> when(query.first()).thenReturn(source).thenThrow(new IllegalStateException("offline"));
            }
            assertThat(service.transition(player, world("origin"), world("target")))
                    .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
            verify(mockDataOperator, never()).updateCounted(any());
            verify(mockDataOperator, never()).insert(any());
            verify(player.getInventory(), never()).setContents(any());
            verify(player, never()).setLevel(anyInt());
            verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));
            verify(UltiWorldsTestHelper.getMockLogger()).error(
                    argThat((String text) -> text.contains("TestPlayer") && text.contains("origin")
                            && text.contains("target")), any(Exception.class));
            service.saveInventory(player, "target");
            service.onWorldChange(player, world("target"), world("origin"));
            verify(mockDataOperator, never()).updateCounted(any());
        }
    }

    @Test
    void crossingToNewGroupAfterFailureSavesOnlyOriginalOwner() {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "origin");
        WorldInventory corrupt = WorldInventory.create(player.getUniqueId(), "target");
        corrupt.setInventoryData("broken");
        var query = mockQueryReturning(source);
        when(query.first()).thenReturn(source, corrupt, source, null);
        try (var codec = mockStatic(ItemStackUtils.class)) {
            codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live");
            service.onWorldChange(player, world("origin"), world("target"));
            assertThat(service.transition(player, world("target"), world("new")))
                    .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
            verify(query, times(2)).eq("origin");
            verify(query, times(1)).eq("target");
            assertThat(writtenSnapshot().getWorldGroup()).isEqualTo("origin");
            assertThat(corrupt.getInventoryData()).isEqualTo("broken");
            verify(mockDataOperator, never()).insert(any());
            verify(player.getInventory()).clear();
            verify(player.getEnderChest()).clear();
            service.saveInventory(player, "new");
            verify(mockDataOperator).insert(argThat(row -> row.getWorldGroup().equals("new")));
        }
    }

    @Test
    void restoresLiveItemsAndPreviousRowIfLateSetterThrows() {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "origin");
        source.setInventoryData("old");
        var query = mockQueryReturning(source);
        when(query.first()).thenReturn(source, null);
        ItemStack[] live = player.getInventory().getContents();
        var chest = player.getEnderChest();
        doThrow(new IllegalArgumentException("setter failed")).when(chest).clear();
        assertThat(service.transition(player, world("origin"), world("new")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        var order = inOrder(mockDataOperator, player.getInventory());
        order.verify(mockDataOperator).updateCounted(any());
        order.verify(player.getInventory()).clear();
        order.verify(player.getInventory()).setContents(same(live));
        order.verify(mockDataOperator).updateCounted(eq(source));
        assertThat(source.getInventoryData()).isEqualTo("old");
    }

    @Test
    void roundTripRegistryKeys() {
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateEffects()).thenReturn(true);
        Player player = UltiWorldsTestHelper.createMockPlayer("IconTest", UUID.randomUUID());
        var effects = Registry.MOB_EFFECT.stream()
                .map(type -> new PotionEffect(type, 600, 1, false, false, true)).toList();
        doReturn(effects).when(player).getActivePotionEffects();
        mockQueryReturning(WorldInventory.create(player.getUniqueId(), "world"));
        service.saveInventory(player, "world");
        WorldInventory saved = writtenSnapshot();
        assertThat(saved.getEffectsData()).contains("minecraft:jump_boost,600,1,false,false,true");
        mockQueryReturning(saved);
        service.loadInventory(player, "world");
        var restored = org.mockito.ArgumentCaptor.forClass(PotionEffect.class);
        verify(player, times(effects.size())).addPotionEffect(restored.capture());
        assertThat(restored.getAllValues()).containsExactlyElementsOf(effects);
    }

    @ParameterizedTest
    @CsvSource({"minecraft:jump_boost,jump_boost", "jump_boost,jump_boost", "JUMP,jump_boost",
            "SLOW,slowness", "FAST_DIGGING,haste", "SLOW_DIGGING,mining_fatigue",
            "INCREASE_DAMAGE,strength", "HEAL,instant_health", "HARM,instant_damage",
            "CONFUSION,nausea", "DAMAGE_RESISTANCE,resistance", "UNLUCK,unluck"})
    void restoreEffectNames(String stored, String key) {
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateEffects()).thenReturn(true);
        Player player = UltiWorldsTestHelper.createMockPlayer("IconTest", UUID.randomUUID());
        WorldInventory row = WorldInventory.create(player.getUniqueId(), "world");
        row.setEffectsData(stored + ",600,1,false,true");
        mockQueryReturning(row);
        service.loadInventory(player, "world");
        verify(player).addPotionEffect(argThat(effect -> effect.getType().getKey().getKey().equals(key)));
    }

    @Test
    void unknownEffectDoesNotBlockTransfer() {
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateEffects()).thenReturn(true);
        Player player = UltiWorldsTestHelper.createMockPlayer("IconTest", UUID.randomUUID());
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "target");
        target.setInventoryData("saved");
        target.setArmorData("armor");
        target.setEffectsData("SPEED,600,1;missing:gone,100,0;jump_boost,200,1,true,false,true");
        when(mockQueryReturning(null).first()).thenReturn(null, target);
        try (var codec = mockStatic(ItemStackUtils.class)) {
            ItemStack[] items = new ItemStack[36];
            codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live");
            codec.when(() -> ItemStackUtils.deserializeItems("saved")).thenReturn(items);
            codec.when(() -> ItemStackUtils.deserializeItems("armor")).thenReturn(new ItemStack[4]);
            assertThat(service.transition(player, world("origin"), world("target")))
                    .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
            verify(player.getInventory()).setContents(same(items));
            var restored = org.mockito.ArgumentCaptor.forClass(PotionEffect.class);
            verify(player, times(2)).addPotionEffect(restored.capture());
            assertThat(restored.getAllValues()).extracting(PotionEffect::getType)
                    .containsExactly(PotionEffectType.SPEED, PotionEffectType.JUMP_BOOST);
            verify(UltiWorldsTestHelper.getMockLogger()).warn(argThat((String message) ->
                    message.contains("missing:gone") && message.contains("IconTest")));
        }
    }

    @Test
    void validEmptyOffHandAndDisabledCorruptChestAllowSwap() {
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "target");
        target.setInventoryData("saved");
        target.setArmorData("armor");
        target.setOffHandData("empty");
        target.setEnderChestData("broken");
        var query = mockQueryReturning(null);
        when(query.first()).thenReturn(null, target);
        try (var codec = mockStatic(ItemStackUtils.class)) {
            ItemStack[] items = new ItemStack[36];
            codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live");
            codec.when(() -> ItemStackUtils.deserializeItems("saved")).thenReturn(items);
            codec.when(() -> ItemStackUtils.deserializeItems("armor")).thenReturn(new ItemStack[4]);
            codec.when(() -> ItemStackUtils.deserializeItems("empty")).thenReturn(new ItemStack[1]);
            assertThat(service.transition(player, world("origin"), world("target")))
                    .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
            var order = inOrder(mockDataOperator, player.getInventory());
            order.verify(mockDataOperator).insert(any());
            order.verify(mockDataOperator).updateCounted(any());
            order.verify(player.getInventory()).setContents(same(items));
            order.verify(player.getInventory()).setItemInOffHand(null);
        }
    }

    @Test
    void missingOffHandKeepsFullInventorySlot() {
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        ItemStack[] contents = new ItemStack[43];
        contents[40] = mock(ItemStack.class);
        var inventory = player.getInventory();
        when(inventory.getContents()).thenReturn(new ItemStack[43]);
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "target");
        target.setInventoryData("full");
        target.setArmorData("armor");
        mockQueryReturning(target);
        try (var codec = mockStatic(ItemStackUtils.class)) {
            codec.when(() -> ItemStackUtils.serializeItems(any())).thenReturn("live");
            codec.when(() -> ItemStackUtils.deserializeItems("full")).thenReturn(contents);
            codec.when(() -> ItemStackUtils.deserializeItems("armor")).thenReturn(new ItemStack[4]);
            service.loadInventory(player, "target");
            verify(inventory).setContents(same(contents));
            verify(inventory, never()).setItemInOffHand(null);
        }
    }

    @Test
    void groupNamedInvalidDestinationLeavesBothLegacyRowsUnchanged(@TempDir Path dir) throws Exception {
        var table = new SimpleJsonDataOperator<>(dir.resolve("items").toString(), WorldInventory.class);
        when(mockPlugin.getDataOperator(WorldInventory.class)).thenReturn(table);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b", "c,d"));
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        service.init();
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "group_0");
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "group_1");
        target.setExperienceLevel(-1);
        table.insert(source);
        table.insert(target);
        var before = table.getAll().stream().map(row -> {
            WorldInventory copy = row.copyWithoutId();
            copy.setId(row.getId());
            return copy;
        }).toList();

        assertThat(service.transition(player, world("a"), world("c")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        assertThat(table.getAll()).containsExactlyInAnyOrderElementsOf(before);
        verify(player, never()).setLevel(anyInt());
    }

    @Test
    void groupNamedLogoutKeepsLegacyLiveItemsWithGroup(@TempDir Path dir) throws Exception {
        var table = new SimpleJsonDataOperator<>(dir.resolve("items").toString(), WorldInventory.class);
        when(mockPlugin.getDataOperator(WorldInventory.class)).thenReturn(table);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b"));
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        service.init();
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory shared = WorldInventory.create(player.getUniqueId(), "group_0");
        shared.setInventoryData("diamond");
        shared.setArmorData("armor");
        table.insert(shared);
        join(player, "group_0");
        join(player, "group_0");
        ItemStack[] live = new ItemStack[36];
        live[0] = mock(ItemStack.class);
        when(player.getInventory().getContents()).thenReturn(live);
        try (var codec = mockStatic(ItemStackUtils.class)) {
            codec.when(() -> ItemStackUtils.serializeItems(live)).thenReturn("diamond");
            codec.when(() -> ItemStackUtils.serializeItems(new ItemStack[4])).thenReturn("armor");
            codec.when(() -> ItemStackUtils.deserializeItems("diamond")).thenReturn(live);
            codec.when(() -> ItemStackUtils.deserializeItems("armor")).thenReturn(new ItemStack[4]);

            assertThat(service.transition(player, world("group_0"), world("a")))
                    .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
            assertThat(table.getAll()).hasSize(1);
            verify(player.getInventory(), never()).setContents(any());
            assertThat(service.transition(player, world("a"), world("group_0")))
                    .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
            verify(player.getInventory()).clear();
            assertThat(table.getAll()).extracting(WorldInventory::getInventoryData).containsExactly("diamond");
        }
    }

    @Test
    void groupNamedWorldSwapsWithoutTakingTheSharedRow(@TempDir Path dir) throws Exception {
        var table = new SimpleJsonDataOperator<>(dir.resolve("items").toString(), WorldInventory.class);
        when(mockPlugin.getDataOperator(WorldInventory.class)).thenReturn(table);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b"));
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        service.init();
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory shared = WorldInventory.create(player.getUniqueId(), "group_0");
        shared.setExperienceLevel(11);
        table.insert(shared);

        assertThat(service.areWorldsShared("a", "group_0")).isFalse();
        assertThat(service.areWorldsShared("a", "b")).isTrue();
        service.loadInventory(player, "group_0");
        service.init();
        when(player.getLevel()).thenReturn(7);
        assertThat(service.transition(player, world("group_0"), world("a")))
                .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
        verify(player).setLevel(11);
        service.init();
        service.loadInventory(player, "group_0");
        verify(player).setLevel(7);
        assertThat(table.getById(shared.getId()).getExperienceLevel()).isEqualTo(11);
        assertThat(table.getById(shared.getId()).getWorldGroup()).isNotEqualTo("group_0");
        assertThat(table.getAll()).hasSize(2);
    }

    @Test
    void groupNamedSingletonMovesOnceBeforeGroupIsAdded(@TempDir Path dir) throws Exception {
        var db = new SQLiteDataSource();
        db.setUrl("jdbc:sqlite:" + dir.resolve("inventory.db"));
        var table = new SQLiteDataOperator<>(db, WorldInventory.class);
        table.setTransactionManager(new DataSourceTransactionManager(db));
        when(mockPlugin.getDataOperator(WorldInventory.class)).thenReturn(table);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of());
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory old = WorldInventory.create(player.getUniqueId(), "group_0");
        old.setExperienceLevel(23);
        old.setInventoryData("preserved");
        table.insert(old);
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        service.init();
        service.loadInventory(player, "group_0");
        assertThat(table.getById(old.getId()).getWorldGroup()).isNotEqualTo("group_0");
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b"));
        service.init();
        service.loadInventory(player, "group_0");
        verify(player, times(2)).setLevel(23);
        assertThat(table.getAll()).hasSize(1);
        assertThat(table.getById(old.getId()).getInventoryData()).isEqualTo("preserved");
        assertThat(table.getById(old.getId()).getLastUpdated()).isEqualTo(old.getLastUpdated());
    }

    @Test
    void groupNamedWorldCannotClearPendingGroupOwnership() {
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b"));
        service.init();
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        var owner = new org.bukkit.NamespacedKey("ultiworlds", "inventory_owner");
        var data = player.getPersistentDataContainer();
        data.set(owner, org.bukkit.persistence.PersistentDataType.STRING, "group_0");
        var query = mockQueryReturning(null);
        when(query.first()).thenThrow(new IllegalStateException("offline"));

        assertThat(service.transition(player, world("detour"), world("group_0")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        assertThat(data.has(owner)).isTrue();
        service.init();
        assertThat(service.transition(player, world("group_0"), world("b")))
                .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
        assertThat(data.has(owner)).isFalse();
    }

    @Test
    void jsonJournalFailureKeepsLiveInventory(@TempDir Path dir) throws Exception {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        var table = new SimpleJsonDataOperator<>(dir.resolve("items").toString(), WorldInventory.class);
        UltiWorldsTestHelper.setField(service, "dataOperator", table);
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "origin");
        source.setInventoryData("old");
        table.insert(source);
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "target");
        target.setInventoryData(ItemStackUtils.serializeItems(new ItemStack[36]));
        target.setArmorData(ItemStackUtils.serializeItems(new ItemStack[4]));
        target.setEnderChestData(ItemStackUtils.serializeItems(new ItemStack[27]));
        table.insert(target);
        table.flush();
        // A regular file blocks journal creation even when the test can bypass permission bits.
        Path journal = dir.resolve("items.ultitools-journal");
        if (Files.isDirectory(journal)) Files.move(journal, dir.resolve("previous-journal"));
        Files.createFile(journal);

        assertThat(service.transition(player, world("origin"), world("target")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        assertThat(table.getById(source.getId())).isEqualTo(source);
        assertThat(table.getById(target.getId())).isEqualTo(target);
        verify(player.getInventory(), never()).setContents(any());
        verify(UltiWorldsTestHelper.getMockLogger()).error(contains("journal"), any(Exception.class));
    }

    @Test
    void deletedDestinationRollsBackSourceWrite(@TempDir Path dir) throws Exception {
        var db = new SQLiteDataSource();
        db.setUrl("jdbc:sqlite:" + dir.resolve("inventory.db"));
        var writer = new SQLiteDataOperator<>(db, WorldInventory.class);
        writer.setTransactionManager(new DataSourceTransactionManager(db));
        var other = new SQLiteDataOperator<>(db, WorldInventory.class);
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "origin");
        WorldInventory target = WorldInventory.create(player.getUniqueId(), "target");
        target.setExperienceLevel(12);
        writer.insert(source);
        writer.insert(target);
        var before = other.getById(source.getId());
        var interleaved = new InterleavingDataOperator<>(writer, () -> other.delById(target.getId()), 1);
        UltiWorldsTestHelper.setField(service, "dataOperator", interleaved);

        assertThat(service.transition(player, world("origin"), world("target")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        assertThat(interleaved.rowWrites()).isOne();
        assertThat(other.getById(target.getId())).isNull();
        assertThat(other.getById(source.getId())).isEqualTo(before);
        verify(player, never()).setLevel(anyInt());
        service.onWorldChange(player, world("target"), world("origin"));
        assertThat(other.getById(target.getId())).isNull();
    }

    @Test
    void failedLiveRestoreProtectsOnlySavedCopyUntilReturn(@TempDir Path dir) throws Exception {
        var table = new SimpleJsonDataOperator<>(dir.resolve("items").toString(), WorldInventory.class);
        UltiWorldsTestHelper.setField(service, "dataOperator", table);
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        var chest = player.getEnderChest();
        var inventory = player.getInventory();
        doThrow(new IllegalStateException("clear failed")).when(chest).clear();
        doThrow(new IllegalStateException("restore failed")).doNothing().when(inventory).setContents(any());
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        when(player.getLevel()).thenReturn(42);

        assertThat(service.transition(player, world("origin"), world("target")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        verify(inventory).clear();
        verify(inventory).setContents(any());
        assertThat(table.getAll()).hasSize(1);
        WorldInventory saved = table.getAll().getFirst();
        assertThat(saved.getWorldGroup()).isEqualTo("origin");
        assertThat(saved.getExperienceLevel()).isEqualTo(42);
        var messages = UltiWorldsTestHelper.messages();
        verify(player).sendMessage(messages.render(messages.key("worlds.inventory.recovery_required"), player));

        Player rejoined = UltiWorldsTestHelper.createMockPlayer("TestPlayer", player.getUniqueId());
        player.getPersistentDataContainer().copyTo(rejoined.getPersistentDataContainer(), true);
        service.saveInventory(rejoined, "target");
        assertThat(service.transition(rejoined, world("target"), world("third")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        assertThat(table.getAll()).containsExactly(saved);
        assertThat(service.transition(rejoined, world("third"), world("origin")))
                .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
        verify(rejoined.getInventory()).setContents(any());
        verify(rejoined).setLevel(42);
        assertThat(table.getAll()).containsExactly(saved);
    }

    @Test
    void compensationRestoresCompleteRowIncludingTimestamp(@TempDir Path dir) throws Exception {
        var table = new SimpleJsonDataOperator<>(dir.resolve("items").toString(), WorldInventory.class);
        UltiWorldsTestHelper.setField(service, "dataOperator", table);
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        WorldInventory source = WorldInventory.create(player.getUniqueId(), "origin");
        source.setInventoryData("old");
        table.insert(source);
        WorldInventory before = table.getById(source.getId());
        // Place the original timestamp outside the current millisecond without a timing race.
        table.update("last_updated", 123L, source.getId());
        before.setLastUpdated(123L);
        assertThat(table.getById(source.getId())).isEqualTo(before);
        var chest = player.getEnderChest();
        doThrow(new IllegalStateException("clear failed")).when(chest).clear();

        assertThat(service.transition(player, world("origin"), world("target")))
                .isEqualTo(InventoryIsolationService.TransitionResult.FAILED);
        verify(player.getInventory()).clear();
        verify(player.getInventory()).setContents(any());
        assertThat(table.getById(source.getId())).isEqualTo(before);
    }

    @Nested
    @DisplayName("World Group Management")
    class WorldGroupManagement {

        @Test
        @DisplayName("getWorldGroup should return group for shared worlds")
        void getWorldGroupShared() {
            List<String> sharedGroups = Arrays.asList("world,world_nether,world_the_end", "pvp,arena");
            when(mockConfig.getSharedWorldGroups()).thenReturn(sharedGroups);

            service.init();

            String group1 = service.getWorldGroup("world");
            String group2 = service.getWorldGroup("world_nether");
            String group3 = service.getWorldGroup("world_the_end");

            assertThat(group1).isEqualTo(group2);
            assertThat(group2).isEqualTo(group3);
        }

        @Test
        @DisplayName("getWorldGroup should return world name for non-shared worlds")
        void getWorldGroupNonShared() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world,world_nether,world_the_end"));

            service.init();

            String group = service.getWorldGroup("custom_world");

            assertThat(group).isEqualTo("custom_world");
        }

        @Test
        @DisplayName("areWorldsShared should return true for worlds in same group")
        void areWorldsSharedTrue() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world,world_nether,world_the_end"));

            service.init();

            boolean result = service.areWorldsShared("world", "world_nether");

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("areWorldsShared should return false for worlds in different groups")
        void areWorldsSharedFalse() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world,world_nether", "pvp,arena"));

            service.init();

            boolean result = service.areWorldsShared("world", "pvp");

            assertThat(result).isFalse();
        }
    }

    @Nested
    @DisplayName("Save Inventory")
    class SaveInventory {

        @Test
        @DisplayName("saveInventory without init should still query data operator")
        void saveInventoryWithoutInit() throws Exception {
            // Note: @ConditionalOnConfig prevents this service from being created
            // when isolation is disabled, so saveInventory has no early-return guard.
            // Without init(), dataOperator is the mock injected via reflection.
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            verify(mockDataOperator).updateCounted(any(WorldInventory.class));
        }

        @Test
        @DisplayName("saveInventory should save when isolation enabled")
        void saveInventoryEnabled() throws Exception {
            when(mockConfig.isInventoryIsolation()).thenReturn(true);
            when(mockConfig.isSeparateInventory()).thenReturn(true);
            when(mockConfig.isSeparateEnderChest()).thenReturn(true);
            when(mockConfig.isSeparateExperience()).thenReturn(true);
            when(mockConfig.isSeparateHealth()).thenReturn(true);
            when(mockConfig.isSeparateHunger()).thenReturn(true);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");

            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            verify(mockDataOperator).updateCounted(any(WorldInventory.class));
        }

        @Test
        @DisplayName("a save that matched no stored row is logged as failed, naming the player (UltiWorlds#49)")
        void saveInventoryWithNoStoredRowIsLoggedAsFailed() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));
            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            mockQueryReturning(UltiWorldsTestHelper.createSampleWorldInventory(player.getUniqueId(), "world"));
            // Another writer deleted the row after it was read: the counted update writes nothing
            // and says so, on every storage type.
            when(mockDataOperator.updateCounted(any(WorldInventory.class))).thenReturn(0);

            service.saveInventory(player, "world");

            String expected = com.ultikits.plugins.worlds.i18n.CatalogueText.text("en", "worlds.log.inventory.save_failed")
                    .replace("<player>", "TestPlayer");
            verify(UltiWorldsTestHelper.getMockLogger()).error(eq(expected), any(Exception.class));
        }

        @Test
        @DisplayName("a save that wrote its row logs no failure")
        void saveInventoryThatWroteItsRowLogsNothing() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));
            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            mockQueryReturning(UltiWorldsTestHelper.createSampleWorldInventory(player.getUniqueId(), "world"));

            service.saveInventory(player, "world");

            verify(UltiWorldsTestHelper.getMockLogger(), never()).error(anyString());
            verify(UltiWorldsTestHelper.getMockLogger(), never()).error(anyString(), any(Object[].class));
        }
    }

    @Nested
    @DisplayName("Load Inventory")
    class LoadInventory {

        @Test
        @DisplayName("loadInventory without init should clear a missing group")
        void loadInventoryWithoutInit() {
            // Note: @ConditionalOnConfig prevents this service from being created
            // when isolation is disabled, so loadInventory has no early-return guard.
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            mockQueryReturning(null);

            service.loadInventory(player, "world");

            verify(mockDataOperator, never()).insert(any(WorldInventory.class));
            verify(player.getInventory()).clear();
        }

        @Test
        @DisplayName("loadInventory should load when isolation enabled")
        void loadInventoryEnabled() {
            when(mockConfig.isInventoryIsolation()).thenReturn(true);
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(true);
            when(mockConfig.isSeparateHealth()).thenReturn(true);
            when(mockConfig.isSeparateHunger()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setExperienceLevel(50);
            inventory.setExperiencePoints(0.75f);
            player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(40.0);
            inventory.setHealth(15.0);
            inventory.setMaxHealth(20.0);
            inventory.setFoodLevel(15);
            inventory.setSaturation(3.5f);

            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player).setLevel(50);
            verify(player).setExp(0.75f);
            assertThat(player.getAttribute(Attribute.MAX_HEALTH).getBaseValue()).isEqualTo(20.0);
            verify(player).setHealth(15.0);
            verify(player).setFoodLevel(15);
            verify(player).setSaturation(3.5f);
        }

        @Test
        @DisplayName("loadInventory should clear a new group without inserting a placeholder")
        void loadInventoryCreateNew() {
            when(mockConfig.isInventoryIsolation()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            mockQueryReturning(null);

            service.loadInventory(player, "world");

            verify(mockDataOperator, never()).insert(any(WorldInventory.class));
            verify(player.getInventory()).clear();
        }
    }

    @Nested
    @DisplayName("World Change Handling")
    class WorldChangeHandling {

        @Test
        @DisplayName("onWorldChange should do nothing when isolation disabled")
        void onWorldChangeDisabled() {
            // Note: onWorldChange doesn't check isInventoryIsolation directly,
            // but without init() the worldGroupCache is empty. With ungrouped worlds
            // that have the same name mapping (each world = its own group), worlds
            // with different names will trigger save/load which check isolation internally.
            // With same-name worlds (same group), no swap occurs.
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            World fromWorld = mock(World.class);
            World toWorld = mock(World.class);
            when(fromWorld.getName()).thenReturn("world");
            when(toWorld.getName()).thenReturn("world");

            service.onWorldChange(player, fromWorld, toWorld);

            // Same group (both "world") → no swap → no dataOperator interaction
            verifyNoInteractions(mockDataOperator);
        }

        @Test
        @DisplayName("onWorldChange should not swap when worlds share same group")
        void onWorldChangeSameGroup() {
            when(mockConfig.isInventoryIsolation()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world,world_nether"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            World fromWorld = mock(World.class);
            World toWorld = mock(World.class);
            when(fromWorld.getName()).thenReturn("world");
            when(toWorld.getName()).thenReturn("world_nether");

            service.onWorldChange(player, fromWorld, toWorld);

            // Should not interact with database since they share the same group
            verifyNoInteractions(mockDataOperator);
        }

        @Test
        @DisplayName("onWorldChange should swap when worlds have different groups")
        void onWorldChangeDifferentGroup() throws Exception {
            when(mockConfig.isInventoryIsolation()).thenReturn(true);
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world", "pvp"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            World fromWorld = mock(World.class);
            World toWorld = mock(World.class);
            when(fromWorld.getName()).thenReturn("world");
            when(toWorld.getName()).thenReturn("pvp");

            WorldInventory fromInventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            WorldInventory toInventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "pvp");

            @SuppressWarnings("unchecked")
            Query<WorldInventory> mockQuery = mock(Query.class);
            when(mockDataOperator.query()).thenReturn(mockQuery);
            when(mockQuery.where(anyString())).thenReturn(mockQuery);
            when(mockQuery.eq(any())).thenReturn(mockQuery);
            when(mockQuery.first())
                    .thenReturn(fromInventory)
                    .thenReturn(toInventory);

            service.onWorldChange(player, fromWorld, toWorld);

            // Should save from world and load to world
            verify(mockDataOperator, atLeast(1)).updateCounted(any(WorldInventory.class));
        }
    }

    @Nested
    @DisplayName("Multiple World Groups")
    class MultipleWorldGroups {

        @Test
        @DisplayName("Should handle multiple world groups correctly")
        void multipleGroups() {
            List<String> sharedGroups = Arrays.asList(
                    "world,world_nether,world_the_end",
                    "pvp,arena,battle",
                    "creative,plot,build"
            );
            when(mockConfig.getSharedWorldGroups()).thenReturn(sharedGroups);

            service.init();

            assertThat(service.getWorldGroup("world"))
                    .isEqualTo(service.getWorldGroup("world_nether"))
                    .isEqualTo(service.getWorldGroup("world_the_end"));

            assertThat(service.getWorldGroup("pvp"))
                    .isEqualTo(service.getWorldGroup("arena"))
                    .isEqualTo(service.getWorldGroup("battle"));

            assertThat(service.getWorldGroup("creative"))
                    .isEqualTo(service.getWorldGroup("plot"))
                    .isEqualTo(service.getWorldGroup("build"));

            assertThat(service.getWorldGroup("world"))
                    .isNotEqualTo(service.getWorldGroup("pvp"));
        }
    }

    @Nested
    @DisplayName("Save Inventory Extended")
    class SaveInventoryExtended {

        @Test
        @DisplayName("saveInventory should save experience when enabled")
        void saveInventoryExperience() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(true);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(false);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.getLevel()).thenReturn(42);
            when(player.getExp()).thenReturn(0.85f);

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            inventory = writtenSnapshot();
            assertThat(inventory.getExperienceLevel()).isEqualTo(42);
            assertThat(inventory.getExperiencePoints()).isEqualTo(0.85f);
        }

        @Test
        @DisplayName("saveInventory should save health when enabled")
        void saveInventoryHealth() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(true);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(false);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.getHealth()).thenReturn(15.0);
            player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(24.0);

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            inventory = writtenSnapshot();
            assertThat(inventory.getHealth()).isEqualTo(15.0);
            assertThat(inventory.getMaxHealth()).isEqualTo(24.0);
        }

        @Test
        @DisplayName("saveInventory should save hunger when enabled")
        void saveInventoryHunger() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(true);
            when(mockConfig.isSeparateEffects()).thenReturn(false);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            when(player.getFoodLevel()).thenReturn(15);
            when(player.getSaturation()).thenReturn(3.5f);

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            inventory = writtenSnapshot();
            assertThat(inventory.getFoodLevel()).isEqualTo(15);
            assertThat(inventory.getSaturation()).isEqualTo(3.5f);
        }

        @ParameterizedTest
        @CsvSource({"false,false", "false,true", "true,false", "true,true"})
        void roundTripEffectVisibility(boolean particles, boolean icon) throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            PotionEffect speedEffect = new PotionEffect(PotionEffectType.SPEED, 600, 1, false, particles, icon);
            doReturn(Collections.singletonList(speedEffect)).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            mockQueryReturning(writtenSnapshot());
            service.loadInventory(player, "world");

            var restored = org.mockito.ArgumentCaptor.forClass(PotionEffect.class);
            verify(player).addPotionEffect(restored.capture());
            assertThat(restored.getValue().hasParticles()).isEqualTo(particles);
            assertThat(restored.getValue().hasIcon()).isEqualTo(icon);
        }

        @Test
        @DisplayName("saveInventory should handle exception gracefully")
        void saveInventoryException() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            // Make the counted update throw
            when(mockDataOperator.updateCounted(any())).thenThrow(new RuntimeException("DB error"));

            // Should not throw; the console line follows the server's language.
            UltiWorldsTestHelper.useLanguage("zh");
            service.saveInventory(player, "world");

            // Logger should have been called with error
            String expected = com.ultikits.plugins.worlds.i18n.CatalogueText.text("zh", "worlds.log.inventory.save_failed").replace("<player>", "TestPlayer");
            verify(UltiWorldsTestHelper.getMockPlugin().getLogger()).error(eq(expected), any(Exception.class));
        }

        @Test
        @DisplayName("saveInventory should NOT save inventory when separateInventory is false")
        void saveInventoryNotSeparate() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(false);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            // inventoryData should still be null since we didn't save it
            assertThat(inventory.getInventoryData()).isNull();
        }
    }

    @Nested
    @DisplayName("Load Inventory Extended")
    class LoadInventoryExtended {

        @Test
        @DisplayName("loadInventory should preserve inventory when an existing row lacks data")
        void loadInventoryRejectsNull() {
            when(mockConfig.isSeparateInventory()).thenReturn(true);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(false);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setInventoryData(null);
            inventory.setArmorData(null);
            inventory.setOffHandData(null);
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player.getInventory(), never()).clear();
        }

        @Test
        @DisplayName("loadInventory should load health clamped to maxHealth")
        void loadInventoryHealthClamped() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(true);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(false);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(40.0);
            inventory.setHealth(25.0); // higher than maxHealth
            inventory.setMaxHealth(20.0);
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            assertThat(player.getAttribute(Attribute.MAX_HEALTH).getBaseValue()).isEqualTo(20.0);
            verify(player).setHealth(20.0); // clamped to maxHealth
        }

        @Test
        @DisplayName("loadInventory should handle exception gracefully")
        void loadInventoryException() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setInventoryData("invalid_data");
            mockQueryReturning(inventory);

            // Make ItemStackUtils throw via the player mock
            when(player.getInventory().getContents()).thenThrow(new RuntimeException("test"));

            // Should not throw
            service.loadInventory(player, "world");
        }

        @Test
        @DisplayName("loadInventory should keep the live ender chest when the row of the current group lacks one")
        void loadInventoryEnderChest() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(true);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(false);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEnderChestData(null); // null ender chest data
            mockQueryReturning(inventory);
            ItemStack[] live = player.getEnderChest().getContents();

            service.loadInventory(player, "world");

            verify(player.getEnderChest(), never()).clear();
            verify(player.getEnderChest()).setContents(live);
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("Legacy effects inherit icon visibility from particles and replace existing effects")
        void loadInventoryEffects(boolean particles) {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            // Player has an existing effect
            PotionEffectType slowType = mock(PotionEffectType.class);
            when(slowType.getName()).thenReturn("SLOW");
            PotionEffect existingEffect = mock(PotionEffect.class);
            when(existingEffect.getType()).thenReturn(slowType);
            doReturn(Collections.singletonList(existingEffect)).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData("SPEED,600,1,false," + particles);
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            // Should clear existing effects
            verify(player).removePotionEffect(slowType);
            verify(player).addPotionEffect(argThat(effect -> effect.hasIcon() == particles));
        }

        @Test
        @DisplayName("loadInventory should handle null effects data")
        void loadInventoryNullEffects() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData(null); // null effects
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            // Should not try to add any effects
            verify(player, never()).addPotionEffect(any(org.bukkit.potion.PotionEffect.class));
        }

        @Test
        @DisplayName("loadInventory should handle effects data with invalid format")
        void loadInventoryInvalidEffectsFormat() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData("INVALID_EFFECT,abc,xyz"); // invalid data
            mockQueryReturning(inventory);

            // Should not throw
            service.loadInventory(player, "world");
        }

        @Test
        @DisplayName("loadInventory should handle effects with only 3 parts (no ambient/particles)")
        void loadInventoryEffectsMinimalParts() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData("SPEED,600,1"); // only 3 parts, no ambient/particles
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player).addPotionEffect(any(PotionEffect.class));
        }

        @Test
        @DisplayName("loadInventory should handle effects with 4 parts (ambient only)")
        void loadInventoryEffectsFourParts() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData("SPEED,600,1,true"); // 4 parts: no particles flag
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player).addPotionEffect(any(PotionEffect.class));
        }

        @Test
        @DisplayName("loadInventory should handle effects with unknown type")
        void loadInventoryEffectsUnknownType() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData("NONEXISTENT_EFFECT,600,1,false,true"); // unknown type
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player, never()).addPotionEffect(any(org.bukkit.potion.PotionEffect.class));
        }

        @Test
        @DisplayName("loadInventory should handle effects with less than 3 parts")
        void loadInventoryEffectsTooFewParts() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData("SPEED,600"); // only 2 parts, insufficient
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            // Should not add any effect (less than 3 parts)
            verify(player, never()).addPotionEffect(any(org.bukkit.potion.PotionEffect.class));
        }

        @Test
        @DisplayName("loadInventory should handle empty effects data string")
        void loadInventoryEmptyEffectsString() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData(""); // empty string
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player, never()).addPotionEffect(any(org.bukkit.potion.PotionEffect.class));
        }

        @Test
        @DisplayName("loadInventory should handle multiple effects separated by semicolon")
        void loadInventoryMultipleEffects() {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            inventory.setEffectsData("SPEED,600,1,false,true;REGENERATION,200,0,true,true");
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player, times(2)).addPotionEffect(any(PotionEffect.class));
        }
    }

    @Nested
    @DisplayName("Save Inventory Multiple Effects")
    class SaveInventoryMultipleEffects {

        @Test
        @DisplayName("saveInventory should serialize multiple effects separated by semicolons")
        void saveMultipleEffects() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            PotionEffect speedEffect = mock(PotionEffect.class);
            when(speedEffect.getType()).thenReturn(PotionEffectType.SPEED);
            when(speedEffect.getDuration()).thenReturn(600);
            when(speedEffect.getAmplifier()).thenReturn(1);
            when(speedEffect.isAmbient()).thenReturn(false);
            when(speedEffect.hasParticles()).thenReturn(true);

            PotionEffect regenEffect = mock(PotionEffect.class);
            when(regenEffect.getType()).thenReturn(PotionEffectType.REGENERATION);
            when(regenEffect.getDuration()).thenReturn(200);
            when(regenEffect.getAmplifier()).thenReturn(0);
            when(regenEffect.isAmbient()).thenReturn(true);
            when(regenEffect.hasParticles()).thenReturn(true);

            doReturn(Arrays.asList(speedEffect, regenEffect)).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            inventory = writtenSnapshot();
            assertThat(inventory.getEffectsData()).contains("minecraft:speed");
            assertThat(inventory.getEffectsData()).contains("minecraft:regeneration");
            assertThat(inventory.getEffectsData()).contains(";"); // separator
        }

        @Test
        @DisplayName("saveInventory should serialize empty effects as empty string")
        void saveEmptyEffects() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            doReturn(Collections.emptyList()).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            inventory = writtenSnapshot();
            assertThat(inventory.getEffectsData()).isEmpty();
        }
    }

    @Nested
    @DisplayName("World Group Edge Cases")
    class WorldGroupEdgeCases {

        @Test
        @DisplayName("getWorldGroup should handle empty shared groups list")
        void emptySharedGroups() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Collections.emptyList());

            service.init();

            // No group defined, world name should be the group name
            assertThat(service.getWorldGroup("world")).isEqualTo("world");
        }

        @Test
        @DisplayName("areWorldsShared should return true for same world")
        void areWorldsSharedSameWorld() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Collections.emptyList());

            service.init();

            assertThat(service.areWorldsShared("world", "world")).isTrue();
        }

        @Test
        @DisplayName("areWorldsShared should return false for ungrouped different worlds")
        void areWorldsSharedUngrouped() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Collections.emptyList());

            service.init();

            assertThat(service.areWorldsShared("world", "pvp")).isFalse();
        }

        @Test
        @DisplayName("parseWorldGroups should handle whitespace in world names")
        void parseWorldGroupsWhitespace() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(
                    Arrays.asList("world , world_nether , world_the_end"));

            service.init();

            assertThat(service.getWorldGroup("world")).isEqualTo(service.getWorldGroup("world_nether"));
        }
    }

    // ==================== UltiKits/UltiWorlds#34 ====================

    /**
     * {@code world_isolation.shared_worlds} is typed by the operator, and the server names worlds
     * ignoring case, so the lookup ignores case too (with {@code Locale.ROOT}); two entries that
     * name the same world are reported and the first one kept (UltiKits/UltiWorlds#34).
     */
    @Nested
    @DisplayName("shared_worlds is matched ignoring case (UltiKits/UltiWorlds#34)")
    class CaseInsensitiveGroups {

        private List<String> warnings() {
            org.mockito.ArgumentCaptor<String> lines = org.mockito.ArgumentCaptor.forClass(String.class);
            verify(UltiWorldsTestHelper.getMockLogger(), atLeast(0)).warn(lines.capture());
            return lines.getAllValues();
        }

        @Test
        @DisplayName("entries typed in another case still share one group")
        void mixedCaseSharesTheGroup() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("MyWorld,MyWorld_nether"));
            service.init();

            assertThat(service.areWorldsShared("myworld", "myworld_nether")).isTrue();
            assertThat(service.getWorldGroup("myworld")).isEqualTo(service.getWorldGroup("MYWORLD"));
            assertThat(warnings()).isEmpty();
        }

        @Test
        @DisplayName("control: a world in no group is its own group, under its name as the server gives it")
        void ungroupedWorldKeepsItsName() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("MyWorld,MyWorld_nether"));
            service.init();

            assertThat(service.getWorldGroup("Custom_World")).isEqualTo("Custom_World");
            assertThat(service.areWorldsShared("myworld", "Custom_World")).isFalse();
        }

        @Test
        @DisplayName("folding does not depend on the server's locale (a Turkish default locale folds I to i)")
        void rootLocale() {
            java.util.Locale previous = java.util.Locale.getDefault();
            try {
                java.util.Locale.setDefault(new java.util.Locale("tr", "TR"));
                when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("ISLAND,ISLAND_nether"));
                service.init();

                assertThat(service.areWorldsShared("island", "island_nether")).isTrue();
            } finally {
                java.util.Locale.setDefault(previous);
            }
        }

        @Test
        @DisplayName("a world listed twice, differing only by case, is reported and stays in the first group")
        void caseDuplicateIsReported() {
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world,world_nether", "WORLD,other"));
            service.init();

            assertThat(service.areWorldsShared("world", "world_nether")).isTrue();
            assertThat(service.areWorldsShared("world", "other")).isFalse();
            assertThat(warnings()).hasSize(1);
            assertThat(warnings().get(0)).contains("'WORLD'").contains("'world'").contains("world_isolation.shared_worlds");
        }
    }

    private void join(Player player, String name) throws Exception {
        WorldListener listener = new WorldListener();
        UltiWorldsTestHelper.setField(listener, "inventoryService", service);
        UltiWorldsTestHelper.setField(listener, "worldService", mock(WorldService.class));
        World current = world(name);
        when(player.getWorld()).thenReturn(current);
        PlayerJoinEvent event = mock(PlayerJoinEvent.class);
        when(event.getPlayer()).thenReturn(player);
        listener.onPlayerJoin(event);
    }

    @Test
    void groupNamedLegacyJoinUsesTheSameKeyAsCrossings() throws Exception {
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,b"));
        service.init();
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        var live = new org.bukkit.NamespacedKey("ultiworlds", "inventory_group");
        player.getPersistentDataContainer().set(live, org.bukkit.persistence.PersistentDataType.STRING, "group_0");

        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        mockQueryReturning(null);
        join(player, "a");
        verifyNoInteractions(mockDataOperator);
        assertThat(service.transition(player, world("a"), world("group_0")))
                .isEqualTo(InventoryIsolationService.TransitionResult.SUCCESS);
        assertThat(writtenSnapshot().getWorldGroup()).isEqualTo("group/group_0");
    }

    @Test
    void offlineRegroup() throws Exception {
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        when(mockConfig.isSeparateExperience()).thenReturn(true);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a,moved", "b"));
        service.init();
        Player first = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        join(first, "moved");
        join(first, "moved");
        verifyNoInteractions(mockDataOperator);

        Player returning = UltiWorldsTestHelper.createMockPlayer("TestPlayer", first.getUniqueId());
        first.getPersistentDataContainer().copyTo(returning.getPersistentDataContainer(), true);
        var level = new java.util.concurrent.atomic.AtomicInteger(11);
        when(returning.getLevel()).thenAnswer(call -> level.get());
        doAnswer(call -> level.getAndSet(call.getArgument(0))).when(returning).setLevel(anyInt());
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("a", "b,moved"));
        service.init();
        WorldInventory target = WorldInventory.create(first.getUniqueId(), "group/group_1");
        target.setExperienceLevel(22);
        var query = mockQueryReturning(null);
        when(query.first()).thenReturn(null, null, target, target, null);

        join(returning, "moved");
        service.onWorldChange(returning, world("moved"), world("hub"));

        var writes = org.mockito.ArgumentCaptor.forClass(WorldInventory.class);
        verify(mockDataOperator, atLeastOnce()).updateCounted(writes.capture());
        assertThat(writes.getAllValues()).extracting(WorldInventory::getWorldGroup)
                .containsExactly("group/group_0", "group/group_1");
        assertThat(writes.getAllValues().getFirst().getExperienceLevel()).isEqualTo(11);
        assertThat(writes.getAllValues().getLast().getExperienceLevel()).isEqualTo(22);
    }

    @Test
    void failedRegroupKeepsTheLastSuccessfulGroupAcrossRejoin() throws Exception {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        join(player, "hub");
        var query = mockQueryReturning(null);
        service.onWorldChange(player, world("hub"), world("moved"));
        clearInvocations(mockDataOperator);

        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("moved,b"));
        service.init();
        service.saveInventory(player, "moved");
        verifyNoInteractions(mockDataOperator);
        when(mockDataOperator.query()).thenThrow(new IllegalStateException("offline"));
        join(player, "moved");
        verify(player).sendMessage(any(net.kyori.adventure.text.Component.class));

        Player returning = UltiWorldsTestHelper.createMockPlayer("TestPlayer", player.getUniqueId());
        player.getPersistentDataContainer().copyTo(returning.getPersistentDataContainer(), true);
        join(returning, "moved");
        service.saveInventory(returning, "moved");
        verify(mockDataOperator, times(1)).query();
        verify(mockDataOperator, never()).updateCounted(any());

        doReturn(query).when(mockDataOperator).query();
        service.onWorldChange(returning, world("moved"), world("third"));
        assertThat(writtenSnapshot().getWorldGroup()).isEqualTo("moved");
        verify(query, never()).eq("group_0");
    }

    @Test
    void blockedJoinLeavesLiveGroupUntouched() throws Exception {
        Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
        join(player, "origin");
        service = spy(service);
        doReturn(InventoryIsolationService.TransitionResult.FAILED)
                .when(service).transition(eq(player), any(), any());

        join(player, "moved");

        verifyNoInteractions(mockDataOperator);
        service.saveInventory(player, "moved");
        verifyNoInteractions(mockDataOperator);
    }
}
