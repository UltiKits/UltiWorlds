package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.abstracts.gui.declarative.core.BuildContext;
import com.ultikits.ultitools.abstracts.gui.declarative.widgets.Container;
import com.ultikits.ultitools.abstracts.gui.declarative.widgets.ItemDisplay;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.item.ItemRenderer;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import com.ultikits.ultitools.ui.UiService;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldListPageTest {
    private static final AtomicInteger WORLD_IDS = new AtomicInteger();
    private static final int CONTENT_SLOTS = 45;

    @Autowired
    private WorldService worlds;
    @Autowired
    private Messages messages;
    @Autowired
    private ItemRenderer items;
    @Autowired
    private UiService ui;
    @Autowired
    private Scheduler scheduler;
    private PlayerMock player;

    @BeforeEach
    void setUp(ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", "en");
        player = server.addPlayer();
        player.setOp(true);
        for (World existing : server.getWorlds()) {
            worlds.changeSettings(existing.getName(), settings -> settings.setHidden(true));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void showsExactlyTheVisibleWorldsInTheContentSlots(int count, ServerMock server) {
        var environments = List.of(World.Environment.NORMAL, World.Environment.NETHER, World.Environment.THE_END);
        List<String> visible = IntStream.range(0, count)
                .mapToObj(index -> addWorld(server, environments.get(index)).getName()).toList();
        WorldMock hidden = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(hidden.getName(), settings -> settings.setHidden(true));
        var inventory = render();
        assertThat(IntStream.range(0, CONTENT_SLOTS).mapToObj(inventory::get).filter(Objects::nonNull)
                .map(item -> plain(item.getData(DataComponentTypes.ITEM_NAME))).toList()).containsExactlyInAnyOrderElementsOf(visible);
    }

    @ParameterizedTest
    @CsvSource({"NORMAL,GRASS_BLOCK", "NETHER,NETHERRACK", "THE_END,END_STONE"})
    void usesEnvironmentIconForNewWorld(World.Environment environment, Material icon, ServerMock server) {
        WorldMock world = addWorld(server, environment);
        assertThat(display(render(), world).getType()).isEqualTo(icon);
    }

    @Test
    void honorsStoredGrassBlock(ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NETHER);
        worlds.changeSettings(world.getName(), settings -> settings.setIcon("GRASS_BLOCK"));
        assertThat(display(render(), world).getType()).isEqualTo(Material.GRASS_BLOCK);
    }

    @ParameterizedTest
    @CsvSource({"NORMAL,GRASS_BLOCK,normal", "NETHER,NETHERRACK,nether", "THE_END,END_STONE,the_end"})
    void showsEnvironmentAndUsesTheDefaultIconForInvalidConfiguredMaterial(World.Environment environment,
                                                                           Material icon, String key, ServerMock server) {
        WorldMock world = addWorld(server, environment);
        worlds.changeSettings(world.getName(), settings -> settings.setIcon("INVALID_MATERIAL"));
        ItemStack item = display(render(), world);
        assertThat(item.getType()).isEqualTo(icon);
        assertThat(lore(item)).contains(label("environment", "environment." + key));
    }

    @ParameterizedTest
    @CsvSource({"3000,morning", "9000,noon", "15000,evening", "20000,night"})
    void showsTheTimeOfDay(int tick, String time, ServerMock server) {
        WorldMock world = new WorldMock() {
            @Override
            public long getTime() {
                return tick;
            }
        };
        world.setName("grid_world_" + WORLD_IDS.incrementAndGet());
        server.addWorld(world);
        assertThat(lore(display(render(), world))).contains(label("time", "time." + time));
    }

    @ParameterizedTest
    @CsvSource({"false,false,clear", "true,false,rain", "true,true,thunder"})
    void showsWeather(boolean storm, boolean thunder, String weather, ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        world.setStorm(storm);
        world.setThundering(thunder);
        assertThat(lore(display(render(), world))).contains(label("weather", "weather." + weather));
    }

    @ParameterizedTest
    @CsvSource({"true,true,enabled", "true,false,disabled", "false,true,disabled"})
    void showsPvpOnOnlyWhenBothTheSettingAndTheRuleAreOn(boolean setting, boolean rule, String shown,
                                                         ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> settings.setPvpEnabled(setting));
        world.setPVP(rule);
        assertThat(lore(display(render(), world))).contains(label("pvp", "common." + shown));
    }

    @Test
    void usesTheWorldNameWhenTheDisplayNameIsNull(ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> settings.setDisplayName(null));
        assertThat(plain(display(render(), world).getData(DataComponentTypes.ITEM_NAME))).isEqualTo(world.getName());
    }

    @Test
    void includesProtectionLockedAndBlockedStatus(ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> {
            settings.setProtectBreak(true);
            settings.setLocked(true);
            settings.setBlocked(true);
        });
        assertThat(lore(display(render(), world))).contains(translation("gui.protected"), translation("gui.locked"),
                translation("gui.blocked"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void doesNotInsertADescriptionSeparatorWhenDescriptionIsAbsent(String description, ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> settings.setDescription(description));
        assertThat(lore(display(render(), world)).getFirst()).isEqualTo(label("environment", "environment.normal"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"First line\nSecond line", "First line\r\nSecond line"})
    void showsEachDescriptionLineInGrayAndInOrder(String description, ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> settings.setDescription(description));
        var lore = lines(display(render(), world));
        assertThat(lore.stream().map(LegacyComponentSerializer.legacySection()::serialize).toList())
                .startsWith("§7First line", "§7Second line", "").noneMatch(line -> line.contains("\r") || line.contains("\n"));
    }

    @Test
    void showsOneDescriptionLineFollowedByABlankLine(ServerMock server) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> settings.setDescription("Only line"));
        var lore = lines(display(render(), world));
        assertThat(lore.stream().map(LegacyComponentSerializer.legacySection()::serialize).toList())
                .startsWith("§7Only line", "");
    }

    private WorldMock addWorld(ServerMock server, World.Environment environment) {
        WorldMock world = server.addSimpleWorld("grid_world_" + WORLD_IDS.incrementAndGet());
        world.setEnvironment(environment);
        return world;
    }

    private Map<Integer, ItemStack> render() {
        WorldListPage page = new WorldListPage(player, worlds, ui, scheduler, messages);
        assertThat(page.viewer()).isSameAs(player);
        var layout = (Container) page.build(BuildContext.root(player, "worlds-list", 1));
        return layout.getChildren().stream().map(ItemDisplay.class::cast)
                .collect(Collectors.toMap(ItemDisplay::getSlot, entry -> items.render(entry.getIcon(), player)));
    }

    private ItemStack display(Map<Integer, ItemStack> inventory, World world) {
        int slot = worlds.getVisibleWorlds().indexOf(world);
        assertThat(slot).isBetween(0, CONTENT_SLOTS - 1);
        return Objects.requireNonNull(inventory.get(slot));
    }

    private static List<String> lore(ItemStack item) {
        return lines(item).stream().map(WorldListPageTest::plain).toList();
    }

    private static List<Component> lines(ItemStack item) {
        return Objects.requireNonNull(item.getData(DataComponentTypes.LORE)).lines();
    }

    private String label(String label, String value) {
        return plain(messages.render(messages.key("worlds.gui." + label), player,
                Arg.text("value", Text.of(messages.key("worlds." + value)))));
    }

    private String translation(String key) {
        return plain(messages.render(messages.key("worlds." + key), player));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
