package com.ultikits.plugins.worlds.service;

import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.interfaces.Query;

import org.bukkit.World;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;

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
        mockDataOperator = mock(DataOperator.class);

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
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(mockConfig.isSeparateInventory()).thenReturn(false);
        when(mockConfig.isSeparateEnderChest()).thenReturn(false);
        service.loadInventory(player, "a");
        verify(query).eq("group_0");
    }

    private World world(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        return world;
    }

    private Player crossingPlayer(PersistentDataContainer data) {
        Player player = mock(Player.class);
        when(player.getPersistentDataContainer()).thenReturn(data);
        return player;
    }

    private PersistentDataContainer playerData() {
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        Map<org.bukkit.NamespacedKey, String> values = new HashMap<>();
        doAnswer(call -> values.put(call.getArgument(0), call.getArgument(2)))
                .when(data).set(any(), eq(PersistentDataType.STRING), anyString());
        when(data.get(any(), eq(PersistentDataType.STRING))).thenAnswer(call -> values.get(call.getArgument(0)));
        doAnswer(call -> values.remove(call.getArgument(0))).when(data).remove(any(org.bukkit.NamespacedKey.class));
        return data;
    }

    private void startIsolation(String... groups) {
        when(mockConfig.isSharedWorldIdsMigrated()).thenReturn(true);
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of(groups));
        service.init();
        service = spy(service);
        doNothing().when(service).saveInventory(any(), anyString());
        doNothing().when(service).loadInventory(any(), anyString());
    }

    @Test
    void blockedDetour() {
        startIsolation("group_0=a,b", "c,d");
        Player player = crossingPlayer(playerData());
        service.onWorldChange(player, world("a"), world("c"));
        service.onWorldChange(player, world("c"), world("hub"));
        service.onWorldChange(player, world("hub"), world("a"));

        var swaps = inOrder(service);
        swaps.verify(service).saveInventory(player, "a");
        swaps.verify(service).loadInventory(player, "hub");
        swaps.verify(service).saveInventory(player, "hub");
        swaps.verify(service).loadInventory(player, "a");
    }

    @Test
    void restartInBlockedWorld() throws Exception {
        startIsolation("a,b");
        PersistentDataContainer data = playerData();
        service.onWorldChange(crossingPlayer(data), world("hub"), world("a"));

        service = new InventoryIsolationService();
        UltiWorldsTestHelper.setField(service, "config", mockConfig);
        UltiWorldsTestHelper.setField(service, "plugin", mockPlugin);
        startIsolation("group_0=a,b");
        Player returning = crossingPlayer(data);
        service.onWorldChange(returning, world("a"), world("hub"));
        verify(service, never()).saveInventory(returning, "a");
        service.onWorldChange(returning, world("hub"), world("a"));
        verify(service).loadInventory(returning, "a");
    }

    @Test
    void ambiguousGroups() {
        when(mockDataOperator.query()).thenThrow(new AssertionError("Accessed storage for an ambiguous group"));
        when(mockConfig.getSharedWorldGroups()).thenReturn(List.of("group_0=a,b", "group_0=c,d", "e,f"));
        service.init();

        Player player = crossingPlayer(playerData());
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
    void missingLegacyEntryDoesNotShiftLaterIds() {
        when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList(null, "a,b"));
        service.init();

        service.loadInventory(mock(Player.class), "a");
        verifyNoInteractions(mockDataOperator);
        verify(mockConfig, never()).setSharedWorldGroups(anyList());
    }

    @Test
    void unreadableConfigCannotUseDefaultGroups() {
        when(mockConfig.isLastLoadUnparseable()).thenReturn(true);
        service.init();

        service.loadInventory(mock(Player.class), "world");
        verifyNoInteractions(mockDataOperator);
        verify(UltiWorldsTestHelper.getMockLogger()).error(contains("shared_worlds"));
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
            verify(UltiWorldsTestHelper.getMockLogger()).error(expected);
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
        @DisplayName("loadInventory without init should create new inventory when not found")
        void loadInventoryWithoutInit() {
            // Note: @ConditionalOnConfig prevents this service from being created
            // when isolation is disabled, so loadInventory has no early-return guard.
            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());
            mockQueryReturning(null);

            service.loadInventory(player, "world");

            verify(mockDataOperator).insert(any(WorldInventory.class));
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
            inventory.setHealth(15.0);
            inventory.setMaxHealth(20.0);
            inventory.setFoodLevel(15);
            inventory.setSaturation(3.5f);

            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player).setLevel(50);
            verify(player).setExp(0.75f);
            verify(player).setMaxHealth(20.0);
            verify(player).setHealth(15.0);
            verify(player).setFoodLevel(15);
            verify(player).setSaturation(3.5f);
        }

        @Test
        @DisplayName("loadInventory should create new inventory if not exists")
        void loadInventoryCreateNew() {
            when(mockConfig.isInventoryIsolation()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            mockQueryReturning(null);

            service.loadInventory(player, "world");

            verify(mockDataOperator).insert(any(WorldInventory.class));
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
            when(player.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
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
            when(player.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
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
            when(player.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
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

            verify(mockDataOperator).updateCounted(any(WorldInventory.class));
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
            when(player.getMaxHealth()).thenReturn(20.0);

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            verify(mockDataOperator).updateCounted(any(WorldInventory.class));
            assertThat(inventory.getHealth()).isEqualTo(15.0);
            assertThat(inventory.getMaxHealth()).isEqualTo(20.0);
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

            verify(mockDataOperator).updateCounted(any(WorldInventory.class));
            assertThat(inventory.getFoodLevel()).isEqualTo(15);
            assertThat(inventory.getSaturation()).isEqualTo(3.5f);
        }

        @Test
        @DisplayName("saveInventory should save effects when enabled")
        void saveInventoryEffects() throws Exception {
            when(mockConfig.isSeparateInventory()).thenReturn(false);
            when(mockConfig.isSeparateEnderChest()).thenReturn(false);
            when(mockConfig.isSeparateExperience()).thenReturn(false);
            when(mockConfig.isSeparateHealth()).thenReturn(false);
            when(mockConfig.isSeparateHunger()).thenReturn(false);
            when(mockConfig.isSeparateEffects()).thenReturn(true);
            when(mockConfig.getSharedWorldGroups()).thenReturn(Arrays.asList("world"));

            service.init();

            Player player = UltiWorldsTestHelper.createMockPlayer("TestPlayer", UUID.randomUUID());

            PotionEffectType speedType = mock(PotionEffectType.class);
            when(speedType.getName()).thenReturn("SPEED");
            PotionEffect speedEffect = mock(PotionEffect.class);
            when(speedEffect.getType()).thenReturn(speedType);
            when(speedEffect.getDuration()).thenReturn(600);
            when(speedEffect.getAmplifier()).thenReturn(1);
            when(speedEffect.isAmbient()).thenReturn(false);
            when(speedEffect.hasParticles()).thenReturn(true);
            doReturn(Collections.singletonList(speedEffect)).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            verify(mockDataOperator).updateCounted(any(WorldInventory.class));
            assertThat(inventory.getEffectsData()).contains("SPEED");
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
        @DisplayName("loadInventory should clear inventory when data is null")
        void loadInventoryClearWhenNull() {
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

            verify(player.getInventory()).clear();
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
            inventory.setHealth(25.0); // higher than maxHealth
            inventory.setMaxHealth(20.0);
            mockQueryReturning(inventory);

            service.loadInventory(player, "world");

            verify(player).setMaxHealth(20.0);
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
        @DisplayName("loadInventory should load ender chest when data is non-null")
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

            service.loadInventory(player, "world");

            // When data is null and separateEnderChest is true, the condition is:
            // if (config.isSeparateEnderChest() && inv.getEnderChestData() != null)
            // So it should NOT attempt to set contents
            verify(player.getEnderChest(), never()).setContents(any());
        }

        @Test
        @DisplayName("loadInventory should load effects and clear existing ones")
        void loadInventoryEffects() {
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
            inventory.setEffectsData("SPEED,600,1,false,true");
            mockQueryReturning(inventory);

            PotionEffectType speedType = mock(PotionEffectType.class);
            try (MockedStatic<PotionEffectType> potionTypes = mockStatic(PotionEffectType.class)) {
                potionTypes.when(() -> PotionEffectType.getByName("SPEED")).thenReturn(speedType);

                service.loadInventory(player, "world");
            }

            // Should clear existing effects
            verify(player).removePotionEffect(slowType);
            // Should add new effect
            verify(player).addPotionEffect(any(PotionEffect.class));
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

            PotionEffectType speedType = mock(PotionEffectType.class);
            try (MockedStatic<PotionEffectType> potionTypes = mockStatic(PotionEffectType.class)) {
                potionTypes.when(() -> PotionEffectType.getByName("SPEED")).thenReturn(speedType);

                service.loadInventory(player, "world");
            }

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

            PotionEffectType speedType = mock(PotionEffectType.class);
            try (MockedStatic<PotionEffectType> potionTypes = mockStatic(PotionEffectType.class)) {
                potionTypes.when(() -> PotionEffectType.getByName("SPEED")).thenReturn(speedType);

                service.loadInventory(player, "world");
            }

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

            // Should not throw, just skip invalid effects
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

            PotionEffectType speedType = mock(PotionEffectType.class);
            PotionEffectType regenType = mock(PotionEffectType.class);
            try (MockedStatic<PotionEffectType> potionTypes = mockStatic(PotionEffectType.class)) {
                potionTypes.when(() -> PotionEffectType.getByName("SPEED")).thenReturn(speedType);
                potionTypes.when(() -> PotionEffectType.getByName("REGENERATION")).thenReturn(regenType);

                service.loadInventory(player, "world");
            }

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

            PotionEffectType speedType = mock(PotionEffectType.class);
            when(speedType.getName()).thenReturn("SPEED");
            PotionEffect speedEffect = mock(PotionEffect.class);
            when(speedEffect.getType()).thenReturn(speedType);
            when(speedEffect.getDuration()).thenReturn(600);
            when(speedEffect.getAmplifier()).thenReturn(1);
            when(speedEffect.isAmbient()).thenReturn(false);
            when(speedEffect.hasParticles()).thenReturn(true);

            PotionEffectType regenType = mock(PotionEffectType.class);
            when(regenType.getName()).thenReturn("REGENERATION");
            PotionEffect regenEffect = mock(PotionEffect.class);
            when(regenEffect.getType()).thenReturn(regenType);
            when(regenEffect.getDuration()).thenReturn(200);
            when(regenEffect.getAmplifier()).thenReturn(0);
            when(regenEffect.isAmbient()).thenReturn(true);
            when(regenEffect.hasParticles()).thenReturn(true);

            doReturn(Arrays.asList(speedEffect, regenEffect)).when(player).getActivePotionEffects();

            WorldInventory inventory = UltiWorldsTestHelper.createSampleWorldInventory(
                    player.getUniqueId(), "world");
            mockQueryReturning(inventory);

            service.saveInventory(player, "world");

            assertThat(inventory.getEffectsData()).contains("SPEED");
            assertThat(inventory.getEffectsData()).contains("REGENERATION");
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
}
