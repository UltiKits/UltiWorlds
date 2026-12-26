package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.plugins.worlds.service.InventoryIsolationService.TransitionResult;
import com.ultikits.plugins.worlds.testsupport.SharedSqliteDatabase;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.utils.ItemStackUtils;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Maximum health through inventory groups, for a player whose potions, equipment or other plugins raise it. */
class InventoryIsolationMaxHealthTest {

    @TempDir
    Path directory;

    private final InventoryIsolationService service = new InventoryIsolationService();
    private final Map<String, ItemStack[]> encoded = new HashMap<>();
    private WorldConfig config;
    private DataOperator<WorldInventory> table;
    private MockedStatic<ItemStackUtils> codec;
    private BoostedPlayer player;

    /**
     * A player with the server's own order of events: a potion changes the maximum at once, equipment only on
     * the next tick, and health above a lowered maximum is cut when a potion ends and on every tick.
     */
    private static final class BoostedPlayer extends PlayerMock {
        private static final NamespacedKey POTION = NamespacedKey.minecraft("effect.health_boost");
        private static final NamespacedKey ARMOR = NamespacedKey.minecraft("armor.body");
        private boolean failNextHealth;

        BoostedPlayer(ServerMock server) {
            super(server, "Boosted", UUID.randomUUID());
        }

        private AttributeInstance maximum() {
            return getAttribute(Attribute.MAX_HEALTH);
        }

        private void boost(NamespacedKey key, boolean on) {
            maximum().removeModifier(key);
            if (on) maximum().addModifier(new AttributeModifier(key, 20, AttributeModifier.Operation.ADD_NUMBER));
        }

        private void cut() {
            if (getHealth() > getMaxHealth()) super.setHealth(getMaxHealth());
        }

        void nextTick() {
            ItemStack chestplate = getInventory().getChestplate();
            boost(ARMOR, chestplate != null && chestplate.getType() == Material.DIAMOND_CHESTPLATE);
            cut();
        }

        @Override
        public boolean addPotionEffect(PotionEffect effect) {
            boolean added = super.addPotionEffect(effect);
            boost(POTION, hasPotionEffect(PotionEffectType.HEALTH_BOOST));
            return added;
        }

        @Override
        public void removePotionEffect(PotionEffectType type) {
            super.removePotionEffect(type);
            boost(POTION, hasPotionEffect(PotionEffectType.HEALTH_BOOST));
            cut();
        }

        @Override
        public void setHealth(double health) {
            if (failNextHealth) {
                failNextHealth = false;
                throw new IllegalStateException("Health refused");
            }
            super.setHealth(health);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        UltiWorldsTestHelper.setUp();
        table = SharedSqliteDatabase.in(directory).openAs(WorldInventory.class);
        config = UltiWorldsTestHelper.createDefaultConfig();
        when(config.isPresentInFile("world_isolation.shared_worlds")).thenReturn(true);
        when(config.isSharedWorldIdsMigrated()).thenReturn(true);
        when(config.getSharedWorldGroups()).thenReturn(List.of());
        when(config.isSeparateInventory()).thenReturn(false);
        when(config.isSeparateEnderChest()).thenReturn(false);
        when(config.isSeparateHealth()).thenReturn(true);
        when(UltiWorldsTestHelper.getMockPlugin().getDataOperator(WorldInventory.class)).thenReturn(table);
        UltiWorldsTestHelper.setField(service, "config", config);
        UltiWorldsTestHelper.setField(service, "plugin", UltiWorldsTestHelper.getMockPlugin());
        UltiWorldsTestHelper.setField(service, "messages", UltiWorldsTestHelper.messages());
        var worlds = mock(WorldService.class);
        when(worlds.availableWorld(any())).thenAnswer(call -> call.getArgument(0));
        UltiWorldsTestHelper.setField(service, "worldService", worlds);
        service.init();

        codec = mockStatic(ItemStackUtils.class);
        codec.when(() -> ItemStackUtils.serializeItems(any())).thenAnswer(call -> {
            String key = "items-" + encoded.size();
            encoded.put(key, call.getArgument(0));
            return key;
        });
        codec.when(() -> ItemStackUtils.serializeItem(any())).thenReturn("hand");
        codec.when(() -> ItemStackUtils.deserializeItems(any())).thenAnswer(call -> {
            String key = call.getArgument(0);
            return key.equals("hand") ? new ItemStack[1] : encoded.get(key);
        });

        ServerMock server = MockBukkit.getMock();
        player = new BoostedPlayer(server);
        server.addPlayer(player);
    }

    @AfterEach
    void tearDown() throws Exception {
        codec.close();
        UltiWorldsTestHelper.tearDown();
    }

    private static World world(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        return world;
    }

    private void move(String from, String to) {
        assertThat(service.transition(player, world(from), world(to))).isEqualTo(TransitionResult.SUCCESS);
    }

    private void drinkHealthBoost() {
        player.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST, 12_000, 4));
    }

    private void assertHealth(double base, double maximum, double health) {
        assertThat(player.maximum().getBaseValue()).as("base value").isEqualTo(base);
        assertThat(player.getMaxHealth()).as("maximum with bonuses").isEqualTo(maximum);
        assertThat(player.getHealth()).as("current health").isEqualTo(health);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aPotionBonusLeavesTheBaseValueUnchanged(boolean separateEffects) {
        when(config.isSeparateEffects()).thenReturn(separateEffects);
        drinkHealthBoost();
        player.setHealth(35);

        for (int trip = 0; trip < 3; trip++) {
            move("a", "b");
            assertHealth(20, separateEffects ? 20 : 40, 20);
            move("b", "a");
            assertHealth(20, 40, 35);
        }

        player.removePotionEffect(PotionEffectType.HEALTH_BOOST);
        assertHealth(20, 20, 20);
    }

    @Test
    void aBonusFromArmorThatChangesWithTheGroupKeepsBaseAndCurrentHealth() {
        when(config.isSeparateInventory()).thenReturn(true);
        player.getInventory().setChestplate(ItemStack.of(Material.DIAMOND_CHESTPLATE));
        player.nextTick();
        player.setHealth(35);

        for (int trip = 0; trip < 3; trip++) {
            move("a", "b");
            player.nextTick();
            assertHealth(20, 20, 20);
            move("b", "a");
            player.nextTick();
            assertHealth(20, 40, 35);
        }
    }

    @Test
    void healthIsCutWhenTheBonusIsGoneOnReturn() {
        drinkHealthBoost();
        player.setHealth(35);
        move("a", "b");
        player.removePotionEffect(PotionEffectType.HEALTH_BOOST);

        move("b", "a");

        assertHealth(20, 20, 20);
    }

    @Test
    void eachGroupKeepsItsOwnBaseValue() {
        player.maximum().setBaseValue(30);
        drinkHealthBoost();
        player.setHealth(45);
        move("a", "b");
        assertHealth(20, 40, 20);
        move("b", "a");
        assertHealth(30, 50, 45);
        assertThat(table.getAll()).extracting(WorldInventory::getMaxHealth).containsExactlyInAnyOrder(20.0, 30.0);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aFailedSwapPutsTheLiveHealthBack(boolean separateEffects) {
        when(config.isSeparateEffects()).thenReturn(separateEffects);
        player.maximum().setBaseValue(30);
        drinkHealthBoost();
        player.setHealth(45);
        player.failNextHealth = true;

        assertThat(service.transition(player, world("a"), world("b"))).isEqualTo(TransitionResult.FAILED);

        assertThat(player.failNextHealth).isFalse();
        assertHealth(30, 50, 45);
    }
}
