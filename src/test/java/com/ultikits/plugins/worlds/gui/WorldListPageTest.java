package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.ultitools.testkit.ui.TestLayout;
import com.ultikits.ultitools.testkit.ui.TestDialogs;
import com.ultikits.ultitools.testkit.time.TestTime;
import com.ultikits.ultitools.ui.Choice;
import com.ultikits.ultitools.ui.Layout;
import com.ultikits.ultitools.ui.layout.BuildScope;
import com.ultikits.ultitools.ui.layout.LayoutPart;
import com.ultikits.ultitools.ui.layout.UiComponent;
import com.ultikits.ultitools.ui.layout.Node;
import com.ultikits.ultitools.ui.layout.Theme;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import com.ultikits.ultitools.ui.UiService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.World;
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
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class WorldListPageTest {
    private static final AtomicInteger WORLD_IDS = new AtomicInteger();
    private static final int CONTENT_SLOTS = 8;

    @Autowired
    private WorldService worlds;
    @Autowired
    private Messages messages;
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
        assertThat(inventory.stream()
                .map(item -> plain(messages.render(item.name(), player))).toList()).containsExactlyInAnyOrderElementsOf(visible);
    }

    @ParameterizedTest
    @CsvSource({"NORMAL,OAK_SAPLING", "NETHER,NETHERRACK", "THE_END,END_STONE"})
    void usesEnvironmentIconForNewWorld(World.Environment environment, Material icon, ServerMock server) {
        WorldMock world = addWorld(server, environment);
        assertThat(display(render(), world).icon()).isEqualTo(icon);
    }

    @ParameterizedTest
    @ValueSource(strings = {"&fHub", "&e&oHub", "&a&nHub", "&f&mHu\nb"})
    void panelUsesThemeInkAndKeepsFullHoverText(String name, ServerMock server, TestDialogs dialogs) {
        World world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> {
            settings.setDisplayName(name);
            settings.setDescription("&oFirst\n&nSecond\n&mThird");
        });
        var page = new WorldListPage(player, worlds, ui, scheduler, messages);
        var layout = page.layout(new WorldListPage.Page(1));
        assertThat(layout.explicitTheme()).isEqualTo(Theme.DARK);
        assertThat(layout.footer()).isNull();
        assertThat(layout.fallback().explicitTheme()).isEqualTo(Theme.DARK);
        var resolved = new java.util.ArrayList<Component>();
        var scope = TestLayout.scope(layout, java.util.Locale.ENGLISH, text -> {
            Component value = messages.render(text, player);
            resolved.add(value);
            return value;
        });
        var expected = name.contains("\n") ? "Hu b" : "Hub";
        assertThat(TestLayout.record(layout, scope).lines()).contains(expected);
        assertThat(resolved).contains(Component.text(expected));
        var option = ((Choice<?>) layout.fallback()).options().getFirst();
        var legacy = LegacyComponentSerializer.legacyAmpersand();
        assertThat(legacy.serialize(messages.render(option.label(), player))).isEqualTo(name);
        assertThat(legacy.serialize(messages.render(option.tooltip(), player))).contains(name, "&oFirst", "&nSecond", "&mThird");
        page.open();
        new TestTime(server).advanceTicks(2);
        var packed = dialogs.layout(player).orElseThrow();
        assertThat(packed.targets()).anyMatch(t -> ("world-" + world.getUID()).equals(t.key())
                && t.hint().contains("First\nSecond\nThird"));
    }

    @Test
    void emptyListShowsAnExplanation(ServerMock server, TestDialogs dialogs) {
        new WorldListPage(player, worlds, ui, scheduler, messages).open();
        new TestTime(server).advanceTicks(2);
        assertThat(dialogs.layout(player).orElseThrow().lines()).contains("No visible worlds");
    }

    @Test
    void plainFallbackPagesAndVisits(ServerMock server, TestDialogs dialogs) {
        for (int i = 0; i < 9; i++) addWorld(server, World.Environment.NORMAL);
        World target = worlds.getVisibleWorlds().get(8);
        var page = org.mockito.Mockito.spy(new WorldListPage(player, worlds, ui, scheduler, messages));
        // Force native fallback without depending on a particular unsupported character.
        org.mockito.Mockito.doAnswer(call -> {
            var layout = (com.ultikits.ultitools.ui.Layout<?>) call.callRealMethod();
            return layout.toBuilder().root(Node.space(1, 200)).build();
        }).when(page).layout(org.mockito.Mockito.any());
        page.open();
        var time = new TestTime(server);
        time.advanceTicks(2);
        assertThat(dialogs.layout(player)).isEmpty();
        dialogs.click(player, new WorldListPage.Page(2));
        time.advanceTicks(10);
        assertThat(dialogs.current(player).orElseThrow().buttons()).anyMatch(b -> b.contains(target.getName()));
        dialogs.click(player, new WorldListPage.Visit(target.getUID(), target.getName()));
        time.advanceTicks(5);
        assertThat(player.getWorld()).isSameAs(target);
        assertThat(dialogs.current(player)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"NORMAL,GRASS_BLOCK,OAK_SAPLING", "NETHER,GRASS_BLOCK,OAK_SAPLING", "THE_END,GRASS_BLOCK,OAK_SAPLING",
            "NORMAL,CHEST,BUNDLE", "NORMAL,TRAPPED_CHEST,BUNDLE", "NORMAL,BARREL,BUNDLE", "NORMAL,ENDER_CHEST,ENDER_PEARL",
            "NORMAL,TNT,FIRE_CHARGE", "NORMAL,COMPASS,MAP", "NORMAL,CLOCK,MAP", "NORMAL,SHIELD,IRON_HELMET",
            "NORMAL,PLAYER_HEAD,LEATHER_HELMET", "NORMAL,EMERALD,EMERALD"})
    void substitutesMissingPanelIconsWithoutChangingSettings(World.Environment environment, String stored,
                                                             Material expected, ServerMock server) {
        WorldMock world = addWorld(server, environment);
        worlds.changeSettings(world.getName(), settings -> settings.setIcon(stored));
        var page = new WorldListPage(player, worlds, ui, scheduler, messages);
        try (var nodes = org.mockito.Mockito.mockStatic(Node.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            page.layout(new WorldListPage.Page(1));
            nodes.verify(() -> Node.icon(com.ultikits.ultitools.ui.UiIcon.item(expected), 16));
        }
        assertThat(worlds.getOrCreateSettings(world.getName()).getIcon()).isEqualTo(stored);
    }

    @ParameterizedTest
    @CsvSource({"NORMAL,OAK_SAPLING,normal", "NETHER,NETHERRACK,nether", "THE_END,END_STONE,the_end"})
    void showsEnvironmentAndUsesTheDefaultIconForInvalidConfiguredMaterial(World.Environment environment,
                                                                           Material icon, String key, ServerMock server) {
        WorldMock world = addWorld(server, environment);
        worlds.changeSettings(world.getName(), settings -> settings.setIcon("INVALID_MATERIAL"));
        WorldListPage.Info item = display(render(), world);
        assertThat(item.icon()).isEqualTo(icon);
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
        assertThat(plain(messages.render(display(render(), world).name(), player))).isEqualTo(world.getName());
    }

    @ParameterizedTest
    @CsvSource({"en,Blocked", "zh,已禁止"})
    void blockedTooltipUsesBrightRed(String language, String label, ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", language);
        assertThat(blockedTooltip(server, messages)).contains("&c⛔ " + label);
    }

    @Test
    void blockedTooltipKeepsCustomTextAndColour(ServerMock server) {
        var custom = org.mockito.Mockito.mock(Messages.class, org.mockito.AdditionalAnswers.delegatesTo(messages));
        var override = LegacyComponentSerializer.legacyAmpersand().deserialize("&4Closed for maintenance");
        org.mockito.Mockito.doReturn(override).when(custom)
                .render(Text.of(messages.key("worlds.gui.blocked")), player);
        assertThat(blockedTooltip(server, custom)).contains("&4Closed for maintenance");
    }

    private String blockedTooltip(ServerMock server, Messages catalogue) {
        WorldMock world = addWorld(server, World.Environment.NORMAL);
        worlds.changeSettings(world.getName(), settings -> settings.setBlocked(true));
        var layout = new WorldListPage(player, worlds, ui, scheduler, catalogue).layout(new WorldListPage.Page(1));
        var tooltip = ((Choice<?>) layout.fallback()).options().getFirst().tooltip();
        return LegacyComponentSerializer.legacyAmpersand().serialize(catalogue.render(tooltip, player));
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

    private List<WorldListPage.Info> render() {
        var page = new WorldListPage(player, worlds, ui, scheduler, messages);
        return worlds.getVisibleWorlds().stream().map(page::info).toList();
    }

    private WorldListPage.Info display(List<WorldListPage.Info> inventory, World world) {
        int slot = worlds.getVisibleWorlds().indexOf(world);
        assertThat(slot).isBetween(0, CONTENT_SLOTS - 1);
        return Objects.requireNonNull(inventory.get(slot));
    }

    private List<String> lore(WorldListPage.Info item) {
        return lines(item).stream().map(WorldListPageTest::plain).toList();
    }

    private List<Component> lines(WorldListPage.Info item) {
        return item.lines().stream().map(line -> messages.render(line, player)).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "zh"})
    void fullPageFitsAndPreservesLongNames(String language, ServerMock server) {
        UltiTools.getInstance().getConfig().set("language", language);
        for (int i = 0; i < 9; i++) {
            World world = addWorld(server, World.Environment.NORMAL);
            worlds.changeSettings(world.getName(), settings -> {
                settings.setLocked(true);
                settings.setDescription("One line of description");
                settings.setDisplayName("W世界".repeat(25) + world.getName());
            });
        }
        var page = new WorldListPage(player, worlds, ui, scheduler, messages);
        var layout = page.layout(new WorldListPage.Page(1));
        var locale = java.util.Locale.forLanguageTag(language);
        for (Text label : List.of(layout.title(), Text.of(messages.key("worlds.gui.next")),
                Text.of(messages.key("worlds.gui.previous")), ((Choice<?>) layout.fallback()).options().getFirst().detail())) {
            assertThat(LegacyComponentSerializer.legacySection().serialize(messages.render(label, locale)))
                    .doesNotContain("§", "item.minecraft.", "block.minecraft.");
        }
        var scope = TestLayout.scope(layout, locale, t -> messages.render(t, locale));
        var packed = TestLayout.record(layout, scope);
        assertThat(packed.lines()).contains(language.equals("en") ? "Locked" : "已锁定");
        assertThat(packed.lines()).contains(language.equals("en") ? "Select a world to travel" : "选择世界即可传送");
        assertThat(packed.targets().stream().filter(t -> t.key() != null && t.key().startsWith("world-")))
                .hasSize(8).allMatch(t -> t.hint().contains("W世界".repeat(25)) && t.hint().contains("One line of description"));
        checkSize(layout, scope, language);
        var plain = (com.ultikits.ultitools.ui.Choice<?>) TestLayout.plainPages(layout, scope).getFirst();
        assertThat(plain.options().stream().filter(option -> scope.plain(option.label()).contains("W世界"))
                .map(option -> scope.plain(option.detail()))).hasSize(8)
                .allMatch(label -> label.contains(language.equals("en") ? "Overworld" : "主世界"));
        var first = worlds.getVisibleWorlds().getFirst();
        assertThat(packed.clickKey("world-" + first.getUID()))
                .isEqualTo(new WorldListPage.Visit(first.getUID(), first.getName()));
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

    private static Node.Stack<?> canvas(Layout<?> layout, BuildScope scope) {
        return (Node.Stack<?>) (layout.root() instanceof UiComponent<?> component
                ? component.build(scope) : layout.root());
    }

    // Public layout input only. TestLayout does not expose the client-side font encoding.
    private static void checkSize(Layout<?> layout, BuildScope scope, String page) {
        var leave = layout.parts().style(layout.theme(), LayoutPart.LEAVE, layout.partState());
        assertThat(leave.fill()).isEqualTo(0x252c41);
        assertThat(leave.textColor()).isEqualTo(0xc0c9df);
        assertThat(leave.topLeftRadius()).isZero();
        var root = canvas(layout, scope);
        assertThat(root.width()).isEqualTo(288);
        assertThat(root.height()).isLessThanOrEqualTo(162);
        int size = new com.google.gson.GsonBuilder()
                .registerTypeAdapter(Node.class, (com.google.gson.JsonSerializer<Node<?>>)
                        (node, type, context) -> context.serialize(node, node.getClass()))
                .create().toJson(root).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        System.out.println(page + " layout JSON bytes " + size);
        assertThat(size).isGreaterThan(2000).isLessThan(120 * 1024);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "zh"})
    void removalShowsFullNameAndCancelFirst(String language) {
        String name = "Northern-Aurora-Observatory-" + "W".repeat(90);
        var layout = new WorldDeleteConfirmPage(player, worlds, name, ui, scheduler, messages).prompt();
        var locale = java.util.Locale.forLanguageTag(language);
        var scope = TestLayout.scope(layout, locale, t -> messages.render(t, locale));
        checkSize(layout, scope, "remove-" + language);
        var plain = (Choice<?>) layout.fallback();
        assertThat(plain.options()).extracting(o -> scope.plain(o.label())).first()
                .isEqualTo(language.equals("en") ? "Cancel" : "取消");
        assertThat(scope.plain(plain.cancel())).isEqualTo(language.equals("en") ? "Leave" : "离开");
        var packed = TestLayout.record(layout, scope);
        assertThat(String.join("", packed.lines())).contains(name);
        assertThat(packed.targets()).extracting(t -> t.key()).containsExactly("cancel", "remove");
        assertThat(packed.clickKey("cancel")).isEqualTo(false);
        assertThat(packed.clickKey("remove")).isEqualTo(true);
    }

    @Test
    void oversizedTranslationsKeepPanelActions(ServerMock server) {
        var page = new WorldListPage(player, worlds, ui, scheduler, messages);
        var empty = page.layout(new WorldListPage.Page(1));
        assertThat(TestLayout.record(empty, oversized(empty)).lines()).anyMatch(line -> line.endsWith("..."));
        for (int i = 0; i < 9; i++) {
            var world = addWorld(server, World.Environment.NORMAL);
            if (i % 2 == 0) worlds.changeSettings(world.getName(), s -> s.setLocked(true));
        }
        var list = page.layout(new WorldListPage.Page(1));
        var packed = TestLayout.record(list, oversized(list));
        assertThat(packed.targets()).hasSize(9);
        assertThat(packed.clickKey("pager.NEXT")).isEqualTo(new WorldListPage.Page(2));
        var prompt = new WorldDeleteConfirmPage(player, worlds, "&cHarbor", ui, scheduler, messages).prompt();
        var removal = TestLayout.record(prompt, oversized(prompt));
        assertThat(removal.lines()).contains("&cHarbor");
        assertThat(removal.clickKey("cancel")).isEqualTo(false);
        assertThat(removal.clickKey("remove")).isEqualTo(true);
    }

    @Test
    void literalFolderNameIsNotLegacyMarkup(ServerMock server) {
        var world = server.addSimpleWorld("&cHarbor");
        var page = new WorldListPage(player, worlds, ui, scheduler, messages);
        assertThat(messages.render(page.info(world).name(), player)).isEqualTo(Component.text("&cHarbor"));
    }

    @ParameterizedTest
    @CsvSource({"0,0 worlds", "1,1 world", "2,2 worlds"})
    void visibleWorldCount(int count, String expected, ServerMock server) {
        for (int i = 0; i < count; i++) addWorld(server, World.Environment.NORMAL);
        var layout = new WorldListPage(player, worlds, ui, scheduler, messages).layout(new WorldListPage.Page(1));
        var scope = TestLayout.scope(layout, java.util.Locale.ENGLISH, t -> messages.render(t, player));
        assertThat(TestLayout.record(layout, scope).lines()).contains(expected);
        if (count > 0) assertThat(scope.plain(((Choice<?>) layout.fallback()).body().getFirst()))
                .isEqualTo(expected + " · Select to teleport");
    }

    private BuildScope oversized(Layout<?> layout) {
        return TestLayout.scope(layout, java.util.Locale.ENGLISH, t -> t instanceof Text.Translated
                ? Component.text("Very long translation 世界".repeat(30) + "\nmore").decorate(
                        net.kyori.adventure.text.format.TextDecoration.ITALIC)
                : messages.render(t, player));
    }
}
