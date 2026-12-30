package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.PvpRule;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.util.LegacyConfigText;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import com.ultikits.ultitools.ui.Choice;
import com.ultikits.ultitools.ui.ChoiceOption;
import com.ultikits.ultitools.ui.Layout;
import com.ultikits.ultitools.ui.UiIcon;
import com.ultikits.ultitools.ui.UiPage;
import com.ultikits.ultitools.ui.UiResult;
import com.ultikits.ultitools.ui.UiService;
import com.ultikits.ultitools.ui.layout.Badge;
import com.ultikits.ultitools.ui.layout.BadgePart;
import com.ultikits.ultitools.ui.layout.Card;
import com.ultikits.ultitools.ui.layout.CardPart;
import com.ultikits.ultitools.ui.layout.Controls;
import com.ultikits.ultitools.ui.layout.EmptyState;
import com.ultikits.ultitools.ui.layout.FontSize;
import com.ultikits.ultitools.ui.layout.Node;
import com.ultikits.ultitools.ui.layout.Theme;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class WorldListPage {
    private static final int PAGE_SIZE = 8;
    record Page(int number) implements Action {}
    sealed interface Action permits Page, Visit {}
    record Visit(UUID id, String name) implements Action {}
    record Info(Material icon, Text name, Text detail, List<Text> lines) {}

    private final Player player;
    private final WorldService worldService;
    private final Messages messages;
    private final UiService ui;
    private final Scheduler scheduler;
    private Visit selected;

    public WorldListPage(Player player, WorldService worldService, UiService ui, Scheduler scheduler, Messages messages) {
        this.player = player;
        this.worldService = worldService;
        this.messages = messages;
        this.ui = ui;
        this.scheduler = scheduler;
    }

    public void open() {
        World origin = player.getWorld();
        var session = UiPage.of(new Page(1)).<Action>view(this::layout).on((state, action) -> {
            if (action instanceof Page page) return UiPage.next(page);
            selected = (Visit) action;
            return UiPage.end();
        }).show(ui, player);
        // Wait for dismissal so a post-teleport command can open another screen.
        session.result().thenAcceptAsync(result -> {
            if (result instanceof UiResult.Completed<?> && selected != null && session.viewer() == player
                    && player.isOnline() && !player.isDead() && player.getWorld() == origin) {
                visit(selected);
            }
        }, scheduler.entity(player));
    }

    private void visit(Visit target) {
        if (!player.hasPermission("ultiworlds.use")) {
            messages.send(player, messages.key("worlds.error.no_command_permission"), Arg.string("permission", "ultiworlds.use"));
        } else if (worldService.getVisibleWorlds().stream().noneMatch(world ->
                world.getUID().equals(target.id()) && world.getName().equals(target.name()))) {
            messages.send(player, messages.key("worlds.error.world_not_found"), Arg.string("world", target.name()));
        } else {
            worldService.teleportToWorld(player, target.name());
        }
    }

    Layout<Action> layout(Page state) {
        List<World> worlds = worldService.getVisibleWorlds();
        int total = Math.max(1, (worlds.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.min(state.number(), total);
        var layout = Layout.<Action>builder(Text.of(messages.key("worlds.gui.title"))).theme(Theme.DARK).appearance(Layout.Appearance.PANEL);
        if (worlds.isEmpty()) {
            return layout.root(EmptyState.<Action>builder(Text.of(messages.key("worlds.gui.empty"))).build()).build();
        }
        int start = (page - 1) * PAGE_SIZE;
        var count = Text.of(messages.key("worlds.gui.count"), Arg.number("count", worlds.size()));
        // Auto-conversion counts the heading as one of eight entries, splitting the last card off.
        var plain = Choice.<Action>builder(Text.of(messages.key("worlds.gui.title"))).theme(Theme.DARK).columns(2).addBody(count);
        var cards = new ArrayList<Node<Action>>();
        for (World world : worlds.subList(start, Math.min(start + PAGE_SIZE, worlds.size()))) {
            cards.add(card(world, plain));
        }
        if (page > 1) plain.option(new Page(page - 1), Text.of(messages.key("worlds.gui.previous")));
        if (page < total) plain.option(new Page(page + 1), Text.of(messages.key("worlds.gui.next")));
        if (total > 1) layout.footer(Controls.pages(page, total, Page::new));
        return layout.fallback(plain.build()).root(Node.column(2, Node.<Action>text(count).size(FontSize.SMALL), Node.grid(2, 2, cards)))
                .build();
    }

    private Node<Action> card(World world, Choice.Builder<Action> plain) {
        Info info = info(world);
        Component name = messages.render(info.name(), player);
        Text panelName = Text.plain(LegacyConfigText.plain(name).replaceAll("\\R", " "));
        var content = Node.<Action>row(3, Node.icon(UiIcon.item(panelIcon(info.icon())), 16),
                Node.flexible(Node.column(0, Node.<Action>text(panelName).overflow(Node.Overflow.ELLIPSIS),
                        Badge.<Action>of(info.detail()).style(BadgePart.BODY, (style, state) -> style.padding(1))
                                .style(BadgePart.LABEL, (style, state) -> style.fontSize(FontSize.SMALL)))));
        var card = Card.<Action>builder().content(content).build().style(CardPart.BODY, (style, state) -> style.padding(2));
        Component hint = Component.empty().append(name).appendNewline().append(Component.text(world.getName()));
        for (Text line : info.lines()) {
            hint = hint.appendNewline().append(messages.render(line, player));
        }
        var visit = new Visit(world.getUID(), world.getName());
        Text tooltip = Text.literal(hint);
        plain.option(ChoiceOption.<Action>builder(visit, info.name()).detail(info.detail()).tooltip(tooltip).build());
        return Node.target(panelName, visit, card).key("world-" + world.getUID()).hint(Text.literal(panelHint(hint)));
    }

    // Common stored items without a flat sprite in the 7.15 panel pack.
    private static Material panelIcon(Material icon) {
        return switch (icon) {
            case GRASS_BLOCK -> Material.OAK_SAPLING;
            case CHEST, TRAPPED_CHEST, BARREL -> Material.BUNDLE;
            case ENDER_CHEST -> Material.ENDER_PEARL;
            case TNT -> Material.FIRE_CHARGE;
            case COMPASS, CLOCK -> Material.MAP;
            case SHIELD -> Material.IRON_HELMET;
            case PLAYER_HEAD -> Material.LEATHER_HELMET;
            default -> icon;
        };
    }

    // The panel renderer checks even hover-only text for unsupported decorations.
    private static Component panelHint(Component text) {
        return text.decoration(TextDecoration.ITALIC, TextDecoration.State.NOT_SET)
                .decoration(TextDecoration.UNDERLINED, TextDecoration.State.NOT_SET)
                .decoration(TextDecoration.STRIKETHROUGH, TextDecoration.State.NOT_SET)
                .children(text.children().stream().map(WorldListPage::panelHint).toList());
    }

    Info info(World world) {
        WorldSettings settings = worldService.getOrCreateSettings(world.getName());
        Material icon = settings.getIcon() == null ? null : Material.getMaterial(settings.getIcon());
        if (icon == null || !icon.isItem() || icon.isAir()) {
            icon = switch (world.getEnvironment()) {
                case NETHER -> Material.NETHERRACK;
                case THE_END -> Material.END_STONE;
                default -> Material.OAK_SAPLING;
            };
        }
        String displayName = settings.getDisplayName() == null ? world.getName() : settings.getDisplayName();
        var name = Text.literal(LegacyConfigText.itemText(displayName));
        var lines = new ArrayList<Text>();
        List<String> description = WorldSettings.descriptionLines(settings.getDescription());
        for (String line : description) {
            lines.add(Text.literal(LegacyConfigText.itemText(line).colorIfAbsent(NamedTextColor.GRAY)));
        }
        if (!description.isEmpty()) {
            lines.add(Text.plain(""));
        }
        World.Environment environment = world.getEnvironment();
        Text environmentName = switch (environment) {
            case NORMAL -> text("environment.normal");
            case NETHER -> text("environment.nether");
            case THE_END -> text("environment.the_end");
            default -> Text.plain(environment.name());
        };
        long time = world.getTime();
        String timeOfDay = time < 6000 ? "morning" : time < 12000 ? "noon" : time < 18000 ? "evening" : "night";
        String weather = world.isThundering() ? "thunder" : world.hasStorm() ? "rain" : "clear";
        lines.add(Text.of(messages.key("worlds.gui.environment"), Arg.text("value", environmentName)));
        lines.add(Text.of(messages.key("worlds.gui.players"), Arg.number("value", world.getPlayers().size())));
        lines.add(Text.of(messages.key("worlds.gui.time"), Arg.text("value", text("time." + timeOfDay))));
        lines.add(Text.of(messages.key("worlds.gui.weather"), Arg.text("value", text("weather." + weather))));
        lines.add(Text.plain(""));
        lines.add(Text.of(messages.key("worlds.gui.pvp"), Arg.text("value", enabled(PvpRule.allows(world, settings)))));
        lines.add(Text.of(messages.key("worlds.gui.monsters"), Arg.text("value", enabled(settings.isMonstersEnabled()))));
        if (settings.hasProtection()) {
            lines.add(Text.plain(""));
            lines.add(text("gui.protected"));
        }
        if (settings.isLocked()) {
            lines.add(Text.plain(""));
            lines.add(text("gui.locked"));
        }
        if (settings.isBlocked()) {
            lines.add(Text.plain(""));
            lines.add(text("gui.blocked"));
        }
        Text detail = Text.of(messages.key("worlds.gui.detail"), Arg.text("type", environmentName),
                Arg.number("count", world.getPlayers().size()));
        return new Info(icon, name, detail, List.copyOf(lines));
    }

    private Text enabled(boolean enabled) {
        return Text.literal(Component.empty().color(enabled ? NamedTextColor.GREEN : NamedTextColor.RED)
                .append(messages.render(text(enabled ? "common.enabled" : "common.disabled"), player)));
    }

    private Text text(String key) {
        return Text.of(messages.key("worlds." + key));
    }
}
