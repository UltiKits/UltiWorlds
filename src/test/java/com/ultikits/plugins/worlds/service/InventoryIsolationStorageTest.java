package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.plugins.worlds.service.InventoryIsolationService.TransitionResult;
import com.ultikits.ultitools.interfaces.impl.data.sqlite.SQLiteDataOperator;
import com.ultikits.ultitools.exceptions.DataAccessException;
import com.ultikits.ultitools.manager.DataSourceTransactionManager;
import com.ultikits.ultitools.utils.ItemStackUtils;
import net.kyori.adventure.text.Component;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private final Set<String> gone = new HashSet<>();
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
        var worlds = mock(WorldService.class);
        when(worlds.availableWorld(any())).thenAnswer(call -> gone.contains(call.<String>getArgument(0)) ? null : call.getArgument(0));
        UltiWorldsTestHelper.setField(service, "worldService", worlds);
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

    private void option(String option, boolean on) {
        when(option.equals("ender chest") ? config.isSeparateEnderChest() : config.isSeparateInventory()).thenReturn(on);
    }

    private Inventory contentsOf(String option) {
        return option.equals("ender chest") ? player.getEnderChest() : player.getInventory();
    }

    private void joinIn(String name) {
        World world = world(name);
        when(player.getWorld()).thenReturn(world);
        service.onJoin(player);
    }

    private static ItemStack[] stack(int size) {
        ItemStack[] items = new ItemStack[size];
        items[1] = mock(ItemStack.class);
        return items;
    }

    private void assertMoves(String... worlds) {
        for (int i = 1; i < worlds.length; i++) {
            assertThat(move(worlds[i - 1], worlds[i])).as(worlds[i - 1] + " to " + worlds[i]).isEqualTo(TransitionResult.SUCCESS);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ender chest", "inventory"})
    void optionTurnedOffAndOnNeitherCopiesNorOverwritesContents(String option) {
        option(option, true);
        Inventory live = contentsOf(option);
        int size = live.getContents().length;
        ItemStack[] ofA = live.getContents();
        assertMoves("a", "b");
        ItemStack[] ofB = stack(size);
        live.setContents(ofB);
        assertMoves("b", "a");
        assertThat(live.getContents()).isSameAs(ofA);

        option(option, false);
        assertMoves("a", "b");
        option(option, true);
        ItemStack[] changed = stack(size);
        live.setContents(changed);

        assertMoves("b", "a");
        assertThat(live.getContents()).as("the contents of a never left the player").isSameAs(changed);
        assertMoves("a", "b");
        assertThat(live.getContents()).as("b was not overwritten").isSameAs(ofB);
        assertMoves("b", "a");
        assertThat(live.getContents()).isSameAs(changed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ender chest", "inventory"})
    void contentsCarriedWhileTheOptionWasOffReturnToTheirGroupFromAnyOther(String option) {
        option(option, true);
        Inventory live = contentsOf(option);
        ItemStack[] ofA = live.getContents();
        joinIn("a");
        option(option, false);
        assertMoves("a", "b", "hub");
        assertThat(rows("hub")).isEmpty();
        option(option, true);

        assertMoves("hub", "b");
        assertThat(live.getContents()).as("b has never saved any").containsOnlyNulls();
        assertMoves("b", "hub");
        assertThat(live.getContents()).as("hub has never saved any").containsOnlyNulls();
        assertMoves("hub", "a");
        assertThat(live.getContents()).isSameAs(ofA);
        assertThat(table.getAll()).hasSize(3);
    }

    @Test
    void experienceCarriedWhileItsOptionWasOffReturnsToItsGroup() {
        doAnswer(call -> {
            level(call.getArgument(0));
            return null;
        }).when(player).setLevel(anyInt());
        level(30);
        assertMoves("a", "b");
        level(4);
        assertMoves("b", "a");
        when(config.isSeparateExperience()).thenReturn(false);
        assertMoves("a", "b");
        when(config.isSeparateExperience()).thenReturn(true);
        level(10);

        assertMoves("b", "a");
        assertThat(player.getLevel()).isEqualTo(10);
        assertMoves("a", "b");
        assertThat(player.getLevel()).isEqualTo(4);
    }

    /** Leaves the chest of a on a player who stands in b, with the option on again. */
    private ItemStack[] carryChestOfAIntoB(ItemStack[] ofB) {
        option("ender chest", true);
        assertMoves("a", "b");
        player.getEnderChest().setContents(ofB);
        assertMoves("b", "a");
        option("ender chest", false);
        assertMoves("a", "b");
        option("ender chest", true);
        ItemStack[] changed = stack(27);
        player.getEnderChest().setContents(changed);
        return changed;
    }

    @Test
    void failedSwitchRestoresEveryRowItWrote() {
        ItemStack[] carried = carryChestOfAIntoB(stack(27));
        List<WorldInventory> before = table.getAll();
        doThrow(new IllegalStateException("apply")).doNothing().when(player).setLevel(anyInt());

        assertThat(move("b", "hub")).isEqualTo(TransitionResult.FAILED);
        assertThat(table.getAll()).containsExactlyInAnyOrderElementsOf(before);
        assertThat(player.getEnderChest().getContents()).isSameAs(carried);
        assertMoves("hub", "b", "a");
        assertThat(player.getEnderChest().getContents()).isSameAs(carried);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failedRestoreKeepsBothGroupsWhateverTheOptionSaysOnReturn(boolean stillOn) {
        ItemStack[] ofB = stack(27);
        ItemStack[] carried = carryChestOfAIntoB(ofB);
        doThrow(new IllegalStateException("apply")).doThrow(new IllegalStateException("restore")).doNothing()
                .when(player).setLevel(anyInt());
        assertThat(move("b", "hub")).isEqualTo(TransitionResult.FAILED);
        assertThat(marked("inventory_recovery")).isTrue();
        option("ender chest", stillOn);

        assertMoves("hub", "b");
        assertThat(player.getEnderChest().getContents()).isSameAs(ofB);
        option("ender chest", true);
        assertMoves("b", "a");
        assertThat(player.getEnderChest().getContents()).isSameAs(carried);
        assertMoves("a", "b");
        assertThat(player.getEnderChest().getContents()).isSameAs(ofB);
    }

    @Test
    void optionTurnedOnBeforeRecoveryKeepsContentsTheSavedCopyNeverHeld() {
        ItemStack[] ofB = stack(27);
        ItemStack[] carried = carryChestOfAIntoB(ofB);
        option("ender chest", false);
        doThrow(new IllegalStateException("apply")).doThrow(new IllegalStateException("restore")).doNothing()
                .when(player).setLevel(anyInt());
        assertThat(move("b", "hub")).isEqualTo(TransitionResult.FAILED);
        option("ender chest", true);

        assertMoves("hub", "b", "a");
        assertThat(player.getEnderChest().getContents()).isSameAs(carried);
        assertMoves("a", "b");
        assertThat(player.getEnderChest().getContents()).isSameAs(ofB);
    }

    @Test
    void ownersAreIgnoredOnceTheGroupWasRecordedWithoutThem() {
        ItemStack[] ofA = player.getEnderChest().getContents();
        option("ender chest", true);
        assertMoves("a", "b");
        // A build between 3.0.0 and this change records only the group. 3.0.0 records nothing (see README).
        ItemStack[] ofHub = stack(27);
        player.getEnderChest().setContents(ofHub);
        player.getPersistentDataContainer().set(new NamespacedKey("ultiworlds", "inventory_group"),
                PersistentDataType.STRING, "hub");

        assertMoves("hub", "a");
        assertThat(player.getEnderChest().getContents()).isSameAs(ofA);
        assertMoves("a", "hub");
        assertThat(player.getEnderChest().getContents()).isSameAs(ofHub);
        assertThat(rows("b")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"world deleted", "world joined a group", "group removed", "group without worlds"})
    void contentsOwnedByAGroupNobodyCanEnterBecomeAnAnnouncedRecoveryCopy(String change) {
        boolean grouped = change.startsWith("group");
        if (grouped) regroup("group_7=x,y");
        option("inventory", true);
        joinIn("x");
        option("inventory", false);
        assertMoves("x", "b");
        ItemStack[] everything = stack(36);
        player.getInventory().setContents(everything);
        option("inventory", true);
        switch (change) {
            case "world deleted" -> gone.add("x");
            case "world joined a group" -> regroup("group_7=x,y");
            case "group removed" -> regroup("group_8=y,z");
            default -> gone.addAll(Set.of("x", "y"));
        }

        assertMoves("b", "a");
        assertThat(player.getInventory().getContents()).containsOnlyNulls();
        assertThat(rows("recovery/")).singleElement().satisfies(copy -> {
            assertThat(encoded.get(copy.getInventoryData())).isSameAs(everything);
            verify(UltiWorldsTestHelper.getMockLogger()).warn(contains(copy.getWorldGroup()));
            verify(player).sendMessage(any(Component.class));
        });
        assertThat(rows("x")).allSatisfy(row -> assertThat(row.getInventoryData()).isNull());
        assertThat(rows("group/")).allSatisfy(row -> assertThat(row.getInventoryData()).isNull());
        assertMoves("a", "b", "a");
        assertThat(rows("recovery/")).as("the copy is made once").hasSize(1);
    }

    private void regroup(String entry) {
        when(config.getSharedWorldGroups()).thenReturn(List.of("c,d", entry));
        service.init();
    }

    @Test
    void retryOfARecoveryCopyForAMissingGroupUpdatesIt() {
        option("ender chest", true);
        joinIn("x");
        option("ender chest", false);
        assertMoves("x", "b");
        option("ender chest", true);
        gone.add("x");
        doAnswer(call -> {
            call.callRealMethod();
            throw new DataAccessException("read timed out");
        }).doCallRealMethod().when(table).transaction(any(Runnable.class));

        assertThat(move("b", "a")).isEqualTo(TransitionResult.FAILED);
        assertThat(rows("recovery/")).hasSize(1);
        verify(UltiWorldsTestHelper.getMockLogger(), never()).warn(contains("recovery/"));
        assertMoves("a", "hub");
        assertThat(rows("recovery/")).hasSize(1);
        verify(UltiWorldsTestHelper.getMockLogger()).warn(contains("recovery/"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failedSwitchKeepsTheRecoveryCopyOnlyWhenThePlayerLostItsContents(boolean restoreFails) {
        option("ender chest", true);
        joinIn("x");
        option("ender chest", false);
        assertMoves("x", "b");
        option("ender chest", true);
        gone.add("x");
        ItemStack[] carried = player.getEnderChest().getContents();
        var levels = doThrow(new IllegalStateException("apply"));
        if (restoreFails) levels = levels.doThrow(new IllegalStateException("restore"));
        levels.doNothing().when(player).setLevel(anyInt());

        assertThat(move("b", "a")).isEqualTo(TransitionResult.FAILED);
        assertThat(rows("recovery/")).hasSize(restoreFails ? 1 : 0);
        assertMoves("a", "b");
        if (restoreFails) assertThat(player.getEnderChest().getContents()).containsOnlyNulls();
        else assertThat(player.getEnderChest().getContents()).isSameAs(carried);
        assertMoves("b", "a");
        assertThat(rows("recovery/")).hasSize(1);
        assertThat(encoded.get(rows("recovery/").getFirst().getEnderChestData())).isSameAs(carried);
    }

    @Test
    void firstSwitchRecordsItsOwnerEvenWhenTheCommitIsNotConfirmed() {
        joinIn("a");
        option("ender chest", true);
        ItemStack[] ofA = player.getEnderChest().getContents();
        doAnswer(call -> {
            call.callRealMethod();
            throw new DataAccessException("read timed out");
        }).doCallRealMethod().when(table).transaction(any(Runnable.class));
        assertThat(move("a", "b")).isEqualTo(TransitionResult.FAILED);
        option("ender chest", false);
        assertMoves("b", "hub");
        option("ender chest", true);

        assertMoves("hub", "a");
        assertThat(player.getEnderChest().getContents()).isSameAs(ofA);
        assertThat(rows("hub")).allSatisfy(row -> assertThat(row.getEnderChestData()).isNull());
    }

    @Test
    void failedAnnouncementDoesNotUndoTheSwitch() {
        option("ender chest", true);
        joinIn("x");
        option("ender chest", false);
        assertMoves("x", "b");
        option("ender chest", true);
        gone.add("x");
        doThrow(new IllegalStateException("closed")).when(player).sendMessage(any(Component.class));

        assertMoves("b", "a");
        assertThat(marked("inventory_owner")).isFalse();
        assertThat(rows("recovery/")).hasSize(1);
        verify(UltiWorldsTestHelper.getMockLogger()).error(contains("recovery/"), any(Exception.class));
    }
}
