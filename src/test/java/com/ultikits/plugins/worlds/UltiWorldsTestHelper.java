package com.ultikits.plugins.worlds;

import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.interfaces.impl.logger.PluginLogger;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.internal.ConfiguredLocaleResolver;
import com.ultikits.ultitools.text.internal.TextEngine;
import net.kyori.adventure.audience.Audience;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import org.mockbukkit.mockbukkit.MockBukkit;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Test helper for mocking UltiTools framework dependencies.
 * <p>
 * Since UltiWorlds no longer uses a static singleton, this helper creates
 * a mock UltiToolsPlugin that can be injected into services and commands
 * via reflection (simulating @Autowired injection).
 * <p>
 * Call {@link #setUp()} in {@code @BeforeEach} and {@link #tearDown()} in {@code @AfterEach}.
 */
public final class UltiWorldsTestHelper {

    private UltiWorldsTestHelper() {}

    private static UltiToolsPlugin mockPlugin;
    private static PluginLogger mockLogger;
    private static TextEngine textEngine;
    private static ConfiguredLocaleResolver localeResolver;
    private static String language;

    /**
     * Set up mock dependencies. Must be called before each test.
     */
    @SuppressWarnings("unchecked")
    public static void setUp() throws Exception {
        // Live test-time server bootstrap: resolves registry-backed types
        // (InventoryType/MenuType, PotionEffectType, ItemStack/Material) that a plain Mockito mock
        // cannot satisfy. Centralized here so every class that already calls this helper picks it
        // up with zero per-class edits.
        MockBukkitSupport.ensureCleanState();
        MockBukkit.mock();
        language = "en";

        // Mock UltiToolsPlugin (not UltiWorlds -- no more singleton)
        mockPlugin = mock(UltiToolsPlugin.class);

        // Mock logger
        mockLogger = mock(PluginLogger.class);
        lenient().when(mockPlugin.getLogger()).thenReturn(mockLogger);

        // Mock getDataOperator
        lenient().when(mockPlugin.getDataOperator(any()))
                .thenReturn(mock(DataOperator.class));
    }

    /**
     * Clean up state.
     */
    public static void tearDown() throws Exception {
        mockPlugin = null;
        if (textEngine != null) {
            textEngine.close();
            textEngine = null;
        }
        MockBukkitSupport.safeUnmock();
    }

    public static Messages messages() {
        if (textEngine == null) {
            Logger logger = Logger.getLogger("UltiWorldsTest");
            localeResolver = new ConfiguredLocaleResolver(() -> language, () -> language, logger);
            textEngine = new TextEngine(localeResolver, logger);
            var source = UltiWorlds.class.getProtectionDomain().getCodeSource().getLocation();
            textEngine.publish(textEngine.prepare("worlds", "UltiWorlds", source,
                    Path.of("target", "worlds-test-no-overrides"), Locale.ENGLISH), UltiWorlds.class);
        }
        return textEngine.messagesFor("worlds");
    }

    public static void useLanguage(String code) {
        language = code;
        if (textEngine != null) {
            localeResolver.reload();
        }
    }

    public static UltiToolsPlugin getMockPlugin() {
        return mockPlugin;
    }

    public static PluginLogger getMockLogger() {
        return mockLogger;
    }

    /**
     * Create a default WorldConfig mock with all features enabled.
     */
    public static WorldConfig createDefaultConfig() {
        WorldConfig config = mock(WorldConfig.class);
        lenient().when(config.getDefaultWorld()).thenReturn("world");
        lenient().when(config.isAutoUnloadEmptyWorlds()).thenReturn(false);
        lenient().when(config.getEmptyWorldCheckInterval()).thenReturn(60);
        lenient().when(config.getEmptyWorldUnloadAfter()).thenReturn(300);
        lenient().when(config.isTpToWorldEnabled()).thenReturn(true);
        lenient().when(config.isPermissionPerWorld()).thenReturn(false);
        lenient().when(config.getTpCooldown()).thenReturn(10);
        lenient().when(config.isUseSpawnLocation()).thenReturn(true);
        lenient().when(config.isShowDescriptionOnTeleport()).thenReturn(true);
        lenient().when(config.isInventoryIsolation()).thenReturn(false);
        lenient().when(config.isSeparateInventory()).thenReturn(true);
        lenient().when(config.isSeparateEnderChest()).thenReturn(true);
        lenient().when(config.isSeparateExperience()).thenReturn(false);
        lenient().when(config.isSeparateHealth()).thenReturn(false);
        lenient().when(config.isSeparateHunger()).thenReturn(false);
        lenient().when(config.isSeparateEffects()).thenReturn(false);
        return config;
    }

    /**
     * Stubs {@code WorldService#changeSettings} on a mocked service so that a command's change is applied
     * to whatever the mock's {@code getOrCreateSettings} returns for that world, which is then returned.
     * A command used to mutate that object and pass it to {@code updateSettings}; since
     * UltiKits/UltiWorlds#55 it hands the service the change instead (maintainer decision 2026-10-06
     * 00:04), so tests that assert on the held object need the change applied to it.
     */
    @SuppressWarnings("unchecked")
    public static void applyChangesToHeldSettings(WorldService worldService) {
        lenient().when(worldService.changeSettings(anyString(), any())).thenAnswer(inv -> {
            WorldSettings held = worldService.getOrCreateSettings(inv.getArgument(0));
            ((Consumer<WorldSettings>) inv.getArgument(1)).accept(held);
            return held;
        });
    }

    /** A mocked world that, like a real one, always has persistent data. */
    public static World mockWorld() {
        World world = mock(World.class);
        lenient().when(world.getPersistentDataContainer()).thenReturn(
                new org.mockbukkit.mockbukkit.persistence.PersistentDataContainerMock());
        return world;
    }

    /**
     * Create a mock Player with basic properties.
     */
    public static Player createMockPlayer(String name, UUID uuid) {
        Player player = mock(Player.class);
        lenient().when(player.getPersistentDataContainer()).thenReturn(
                new org.mockbukkit.mockbukkit.persistence.PersistentDataContainerMock());
        lenient().doAnswer(invocation -> {
            Consumer<Audience> recipient = invocation.getArgument(0);
            recipient.accept(player);
            return null;
        }).when(player).forEachAudience(any());
        lenient().when(player.getName()).thenReturn(name);
        lenient().when(player.getUniqueId()).thenReturn(uuid);
        // A mocked world has no blocks to look for a safe place in; ArrivalSafetyTest covers survival players.
        lenient().when(player.getGameMode()).thenReturn(org.bukkit.GameMode.CREATIVE);
        lenient().when(player.getLevel()).thenReturn(30);
        lenient().when(player.getExp()).thenReturn(0.5f);
        lenient().when(player.hasPermission(anyString())).thenReturn(true);
        lenient().when(player.getHealth()).thenReturn(20.0);
        var maximum = new org.mockbukkit.mockbukkit.attribute.AttributeInstanceMock(
                org.bukkit.attribute.Attribute.MAX_HEALTH, 20.0);
        lenient().when(player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH)).thenReturn(maximum);
        lenient().when(player.getMaxHealth()).thenAnswer(call -> maximum.getValue());
        lenient().when(player.getFoodLevel()).thenReturn(20);
        lenient().when(player.getSaturation()).thenReturn(5.0f);

        World world = mock(World.class);
        lenient().when(world.getName()).thenReturn("world");
        Location location = new Location(world, 100.5, 64.0, -200.5);
        lenient().when(player.getLocation()).thenReturn(location);
        lenient().when(player.getWorld()).thenReturn(world);
        lenient().when(player.teleport(any(Location.class))).thenReturn(true);

        PlayerInventory inventory = mock(PlayerInventory.class);
        lenient().when(inventory.getContents()).thenReturn(new ItemStack[36]);
        lenient().when(inventory.getArmorContents()).thenReturn(new ItemStack[4]);
        lenient().when(inventory.getItemInOffHand()).thenReturn(null);
        lenient().when(player.getInventory()).thenReturn(inventory);

        Inventory enderChest = mock(Inventory.class);
        lenient().when(enderChest.getContents()).thenReturn(new ItemStack[27]);
        lenient().when(player.getEnderChest()).thenReturn(enderChest);

        return player;
    }

    /**
     * Create a sample WorldSettings with default values.
     */
    public static WorldSettings createSampleWorldSettings(String worldName) {
        return WorldSettings.builder()
                .worldName(worldName)
                .displayName(worldName)
                .description("Test world")
                .icon("GRASS_BLOCK")
                .pvpEnabled(true)
                .monstersEnabled(true)
                .animalsEnabled(true)
                .weatherEnabled(true)
                .difficulty(null)
                .postTeleportCommands(null)
                .hidden(false)
                .locked(false)
                .blocked(false)
                .autoUnload(true)
                .protectBreak(false)
                .protectPlace(false)
                .protectInteract(false)
                .protectExplosion(false)
                .spawnX(0)
                .spawnY(64)
                .spawnZ(0)
                .spawnYaw(0f)
                .spawnPitch(0f)
                .createdAt(System.currentTimeMillis())
                .build();
    }

    /**
     * Create a sample WorldInventory.
     */
    public static WorldInventory createSampleWorldInventory(UUID playerUuid, String worldGroup) {
        return WorldInventory.create(playerUuid, worldGroup);
    }

    // --- Reflection ---

    public static void setStaticField(Class<?> clazz, String fieldName, Object value)
            throws Exception {
        Field field = clazz.getDeclaredField(fieldName);
        field.setAccessible(true); // NOPMD - test reflection
        field.set(null, value);
    }

    public static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true); // NOPMD - test reflection
        field.set(target, value);
    }
}
