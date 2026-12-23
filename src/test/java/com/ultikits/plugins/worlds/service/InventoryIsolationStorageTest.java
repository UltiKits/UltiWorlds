package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.plugins.worlds.service.InventoryIsolationService.TransitionResult;
import com.ultikits.ultitools.interfaces.impl.data.sqlite.SQLiteDataOperator;
import com.ultikits.ultitools.exceptions.DataAccessException;
import com.ultikits.ultitools.manager.DataSourceTransactionManager;
import com.ultikits.ultitools.utils.ItemStackUtils;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

/** Stored rows that are incomplete, or whose write had an unknown result, on a real SQLite table. */
class InventoryIsolationStorageTest {
    private static final UUID ID = UUID.randomUUID();

    @TempDir
    private Path directory;
    private final InventoryIsolationService service = new InventoryIsolationService();
    private final Map<String, ItemStack[]> encoded = new HashMap<>();
    private WorldConfig config;
    private SQLiteDataOperator<WorldInventory> table;
    private MockedStatic<ItemStackUtils> codec;
    private Player player;

    @BeforeEach
    void setUp() throws Exception {
        UltiWorldsTestHelper.setUp();
        var source = new SQLiteDataSource();
        source.setUrl("jdbc:sqlite:" + directory.resolve("inventory.db"));
        table = new SQLiteDataOperator<>(source, WorldInventory.class);
        table.setTransactionManager(new DataSourceTransactionManager(source));
        table = spy(table);
        config = UltiWorldsTestHelper.createDefaultConfig();
        when(config.isPresentInFile("world_isolation.shared_worlds")).thenReturn(true);
        when(config.isSharedWorldIdsMigrated()).thenReturn(true);
        // The entry without an ID leaves c and d disabled.
        when(config.getSharedWorldGroups()).thenReturn(List.of("c,d"));
        when(config.isSeparateInventory()).thenReturn(false);
        when(config.isSeparateEnderChest()).thenReturn(false);
        when(config.isSeparateExperience()).thenReturn(true);
        when(UltiWorldsTestHelper.getMockPlugin().getDataOperator(WorldInventory.class)).thenReturn(table);
        UltiWorldsTestHelper.setField(service, "config", config);
        UltiWorldsTestHelper.setField(service, "plugin", UltiWorldsTestHelper.getMockPlugin());
        UltiWorldsTestHelper.setField(service, "messages", UltiWorldsTestHelper.messages());
        service.init();

        codec = mockStatic(ItemStackUtils.class);
        codec.when(() -> ItemStackUtils.serializeItems(any())).thenAnswer(call -> {
            String key = "items-" + encoded.size();
            encoded.put(key, call.getArgument(0));
            return key;
        });
        codec.when(() -> ItemStackUtils.deserializeItems(any())).thenAnswer(call -> encoded.get(call.<String>getArgument(0)));

        player = UltiWorldsTestHelper.createMockPlayer("StoragePlayer", ID);
        level(1);
        holdItems(player.getInventory(), 36);
        holdItems(player.getEnderChest(), 27);
    }

    @AfterEach
    void tearDown() throws Exception {
        codec.close();
        UltiWorldsTestHelper.tearDown();
    }

    private static void holdItems(Inventory inventory, int size) {
        var held = new AtomicReference<>(new ItemStack[size]);
        held.get()[0] = mock(ItemStack.class);
        when(inventory.getContents()).thenAnswer(call -> held.get());
        doAnswer(call -> {
            held.set(call.getArgument(0));
            return null;
        }).when(inventory).setContents(any());
        doAnswer(call -> {
            held.set(new ItemStack[size]);
            return null;
        }).when(inventory).clear();
    }

    private void level(int level) {
        when(player.getLevel()).thenReturn(level);
    }

    private static World world(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        return world;
    }

    private TransitionResult move(String from, String to) {
        return service.transition(player, world(from), world(to));
    }

    // Only a session that saw the crossing can vouch for the items, so the next move must keep a recovery copy.
    private void restartInsideADisabledWorld() {
        assertThat(move("a", "c")).isEqualTo(TransitionResult.FAILED);
        int next = player.getEntityId() + 1;
        when(player.getEntityId()).thenReturn(next);
    }

    private List<WorldInventory> rows(String groupPrefix) {
        return table.getAll().stream().filter(row -> row.getWorldGroup().startsWith(groupPrefix)).toList();
    }

    private boolean marked(String key) {
        return player.getPersistentDataContainer().has(new NamespacedKey("ultiworlds", key));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ender chest", "inventory"})
    void contentsNeverSavedForAGroupStartEmptyAndTheCarriedOnesStayWithTheirGroup(String option) {
        assertThat(move("a", "b")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(move("b", "a")).isEqualTo(TransitionResult.SUCCESS);
        boolean chest = option.equals("ender chest");
        when(chest ? config.isSeparateEnderChest() : config.isSeparateInventory()).thenReturn(true);
        Inventory inventory = chest ? player.getEnderChest() : player.getInventory();
        ItemStack[] carried = inventory.getContents();

        assertThat(move("a", "b")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(inventory.getContents()).isNotSameAs(carried).containsOnlyNulls();
        assertThat(move("b", "a")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(inventory.getContents()).isSameAs(carried);
        assertThat(table.getAll()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"armor", "off-hand", "main"})
    void partlyMissingOrUnreadableInventoryIsStillRefused(String present) {
        when(config.isSeparateInventory()).thenReturn(true);
        WorldInventory damaged = WorldInventory.create(ID, "b");
        switch (present) {
            case "armor" -> damaged.setArmorData("saved armor");
            case "off-hand" -> damaged.setOffHandData("saved off-hand");
            default -> damaged.setInventoryData("saved items");
        }
        table.insert(damaged);
        ItemStack[] carried = player.getInventory().getContents();

        assertThat(move("a", "b")).isEqualTo(TransitionResult.FAILED);
        assertThat(player.getInventory().getContents()).isSameAs(carried);
        assertThat(table.getAll()).hasSize(1);
    }

    @Test
    void recoveryKeepsContentsTheSavedCopyNeverHeld() {
        table.insert(WorldInventory.create(ID, "a"));
        var data = player.getPersistentDataContainer();
        data.set(new NamespacedKey("ultiworlds", "inventory_owner"), PersistentDataType.STRING, "a");
        data.set(new NamespacedKey("ultiworlds", "inventory_recovery"), PersistentDataType.BOOLEAN, true);
        when(config.isSeparateEnderChest()).thenReturn(true);
        when(config.isSeparateInventory()).thenReturn(true);
        ItemStack[] chest = player.getEnderChest().getContents();
        ItemStack[] items = player.getInventory().getContents();

        assertThat(move("b", "a")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(player.getEnderChest().getContents()).isSameAs(chest);
        assertThat(player.getInventory().getContents()).isSameAs(items);
        assertThat(marked("inventory_recovery")).isFalse();
    }

    @Test
    void retryAfterAnUnknownCommitUpdatesTheSameRecoveryCopy() {
        restartInsideADisabledWorld();
        doAnswer(call -> {
            call.callRealMethod();
            throw new DataAccessException("read timed out");
        }).doCallRealMethod().when(table).transaction(any(Runnable.class));

        assertThat(move("c", "hub")).isEqualTo(TransitionResult.FAILED);
        assertThat(rows("recovery/")).as("control: the first commit was stored").hasSize(1);
        level(7);
        assertThat(move("hub", "a")).isEqualTo(TransitionResult.SUCCESS);

        assertThat(rows("recovery/")).singleElement().satisfies(copy -> {
            assertThat(copy.getExperienceLevel()).isEqualTo(7);
            verify(UltiWorldsTestHelper.getMockLogger()).warn(contains(copy.getWorldGroup()));
        });

        restartInsideADisabledWorld();
        assertThat(move("c", "hub")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(rows("recovery/")).as("a later recovery has its own copy").hasSize(2);
    }

    @Test
    void retryAfterAFailedRestoreDoesNotOverwriteTheRecoveryCopy() {
        restartInsideADisabledWorld();
        doThrow(new IllegalStateException("apply")).doThrow(new IllegalStateException("restore")).doNothing()
                .when(player).setLevel(anyInt());

        assertThat(move("c", "hub")).isEqualTo(TransitionResult.FAILED);
        level(0);
        assertThat(move("hub", "a")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(rows("recovery/")).extracting(WorldInventory::getExperienceLevel).containsExactlyInAnyOrder(1, 0);
    }

    @Test
    void firstSaveCompletedLateCannotAddASecondRow() {
        var late = new AtomicReference<WorldInventory>();
        doAnswer(call -> {
            WorldInventory row = call.getArgument(0);
            late.set(row.copyWithoutId());
            late.get().setId(row.getId());
            throw new DataAccessException("read timed out");
        }).doCallRealMethod().when(table).insert(any());

        assertThat(move("a", "b")).isEqualTo(TransitionResult.FAILED);
        level(42);
        assertThat(move("b", "hub")).isEqualTo(TransitionResult.SUCCESS);
        assertThatThrownBy(() -> table.insert(late.get())).isInstanceOf(DataAccessException.class);

        assertThat(rows("a")).singleElement().extracting(WorldInventory::getExperienceLevel).isEqualTo(42);
    }

    @Test
    void rowSavedUnderARandomIdKeepsItsId() {
        WorldInventory old = WorldInventory.create(ID, "a");
        old.setId(UUID.randomUUID().toString());
        old.setExperienceLevel(5);
        table.insert(old);

        assertThat(move("b", "a")).isEqualTo(TransitionResult.SUCCESS);
        verify(player).setLevel(5);
        level(9);
        assertThat(move("a", "b")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(rows("a")).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo(old.getId());
            assertThat(row.getExperienceLevel()).isEqualTo(9);
        });
    }

    @Test
    void rowRenamedByHandIsNotOverwrittenAndDoesNotBlockItsPlayer() {
        assertThat(move("a", "b")).isEqualTo(TransitionResult.SUCCESS);
        WorldInventory row = rows("a").getFirst();
        table.update("world_group", "renamed by hand", row.getId());

        assertThat(move("b", "a")).isEqualTo(TransitionResult.SUCCESS);
        level(8);
        assertThat(move("a", "b")).isEqualTo(TransitionResult.SUCCESS);
        assertThat(rows("renamed by hand")).singleElement().extracting(WorldInventory::getExperienceLevel).isEqualTo(1);
        assertThat(rows("a")).singleElement().extracting(WorldInventory::getExperienceLevel).isEqualTo(8);
    }
}
