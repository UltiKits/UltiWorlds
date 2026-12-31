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
import static com.ultikits.plugins.worlds.gui.WorldPanel.*;
import static com.ultikits.ultitools.ui.layout.FontSize.*;
import com.ultikits.ultitools.ui.layout.UiComponent;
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
    record Info(Material icon, Text name, Text detail, List<Text> lines, Text type, boolean locked, int players) {}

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
        var title = text("panel.title");
        var heading = Text.of(worlds.size() == 1 ? messages.key("worlds.panel.count_one") : messages.key("worlds.panel.count"),
                Arg.number("count", worlds.size()));
        if (worlds.isEmpty()) {
            var empty = text("gui.empty");
            return WorldPanel.page(text("gui.title"), null, new UiComponent<Action>() {
                @Override
                public Node<Action> build(com.ultikits.ultitools.ui.layout.BuildScope scope) {
                    var panel = new WorldPanel<Action>(scope, 288, 90);
                    panel.header(title, heading);
                    panel.canvas.at(136, 37, Node.icon(UiIcon.item(Material.MAP), 16));
                    Text caption = panel.fit(empty, BODY, false, 276);
                    panel.label((288 - scope.width(caption, BODY, false)) / 2, 63, caption, BODY, MUTED, false);
                    return panel.canvas.build();
                }

                @Override
                public Node<Action> buildPlain(com.ultikits.ultitools.ui.layout.BuildScope scope) {
                    return com.ultikits.ultitools.ui.layout.EmptyState.<Action>builder(empty).build();
                }
            });
        }
        int start = (page - 1) * PAGE_SIZE;
        var count = Text.of(worlds.size() == 1 ? messages.key("worlds.gui.count_one") : messages.key("worlds.gui.count"),
                Arg.number("count", worlds.size()));
        // Auto-conversion counts the heading as one of eight entries, splitting the last card off.
        var plain = Choice.<Action>builder(Text.of(messages.key("worlds.gui.title"))).theme(Theme.DARK).columns(2).addBody(count);
        var cards = new ArrayList<UiComponent<Action>>();
        for (World world : worlds.subList(start, Math.min(start + PAGE_SIZE, worlds.size()))) {
            cards.add(card(world, plain, Math.min(PAGE_SIZE, worlds.size() - start) == 1 ? 288 : 142));
        }
        if (page > 1) plain.option(new Page(page - 1), Text.of(messages.key("worlds.gui.previous")));
        if (page < total) plain.option(new Page(page + 1), Text.of(messages.key("worlds.gui.next")));
        return WorldPanel.page(text("gui.title"), plain.build(), scope -> {
            var panel = new WorldPanel<Action>(scope, 288, 162);
            panel.header(title, heading);
            for (int i = 0; i < cards.size(); i++) {
                panel.canvas.at(i % 2 * 146, 32 + i / 2 * 27, cards.get(i).build(scope));
            }
            panel.label(3, 144, panel.fit(text("panel.travel"), BODY, false, 174), BODY, MUTED, false);
            if (total > 1) {
                panel.pageKey(false, text("gui.previous"), page > 1 ? new Page(page - 1) : null);
                panel.pageKey(true, text("gui.next"), page < total ? new Page(page + 1) : null);
                Text number = Text.plain(page + " / " + total);
                panel.label(235 - scope.width(number, BODY, false) / 2, 144, number, BODY, WHITE, false);
            }
            return panel.canvas.build();
        });
    }

    private UiComponent<Action> card(World world, Choice.Builder<Action> plain, int width) {
        Info info = info(world);
        Component name = messages.render(info.name(), player);
        Text panelName = Text.plain(LegacyConfigText.plain(name).replaceAll("\\R", " "));
        var icon = Node.<Action>icon(UiIcon.item(panelIcon(info.icon())), 16);
        var environment = world.getEnvironment();
        Component hint = Component.empty().append(name).appendNewline().append(Component.text(world.getName()));
        // Group already-coloured lines under their common colour. Unstyled overrides
        // must keep the client's default colour, so leave those groups unstyled.
        Component details = Component.empty();
        boolean coloured = true;
        for (Text line : info.lines()) {
            Component rendered = messages.render(line, player);
            coloured &= rendered.color() != null || rendered.equals(Component.empty());
            details = details.appendNewline().append(rendered);
        }
        var panelDetails = coloured ? details.color(NamedTextColor.GRAY) : details;
        var visit = new Visit(world.getUID(), world.getName());
        Text tooltip = Text.literal(hint.append(details));
        plain.option(ChoiceOption.<Action>builder(visit, info.name()).detail(info.detail()).tooltip(tooltip).build());
        Text fullHint = Text.literal(panelHint(hint.append(panelDetails)).compact());
        return scope -> {
            var c = new WorldPanel<Action>(scope, width, 24);
            boolean nether = environment == World.Environment.NETHER;
            boolean end = environment == World.Environment.THE_END;
            int background = nether ? 0x442b39 : end ? 0x332e4e : 0x1e3b40;
            c.tile(0, 0, width, 24, background);
            c.tile(1, 1, 24, 22, nether ? 0x743544 : end ? 0x53437a : 0x375967);
            c.rect(2, 19, 22, 4, nether ? 0xba5c39 : end ? 0x8066a9 : 0x467270);
            c.canvas.at(5, 4, icon);
            c.name(panelName, width - 33);
            c.label(29, 13, c.fit(info.type(), SMALL, false, 42), SMALL, nether ? 0xffb18c : end ? 0xd8b8ff : GREEN, false);
            if (info.locked()) {
                var lock = c.fit(text("panel.locked"), SMALL, false, 34);
                int x = width - 13 - scope.width(lock, SMALL, false);
                c.lock(x, background);
                c.right(width - 4, 13, lock, SMALL, GOLD, false);
                c.right(x - 4, 13, Text.plain(String.valueOf(info.players())), SMALL, MUTED, false);
            } else {
                Text online = Text.of(messages.key("worlds.panel.online"), Arg.number("count", info.players()));
                c.right(width - 6, 13, c.fit(online, SMALL, false, 60), SMALL, MUTED, false);
            }
            return Node.target(panelName, visit, c.canvas.build()).key("world-" + visit.id()).hint(fullHint);
        };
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
        var name = displayName.equals(world.getName()) ? Text.plain(displayName)
                : Text.literal(LegacyConfigText.itemText(displayName));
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
        return new Info(icon, name, detail, List.copyOf(lines), environmentName, settings.isLocked(), world.getPlayers().size());
    }

    private Text enabled(boolean enabled) {
        return Text.literal(Component.empty().color(enabled ? NamedTextColor.GREEN : NamedTextColor.RED)
                .append(messages.render(text(enabled ? "common.enabled" : "common.disabled"), player)));
    }

    private Text text(String key) {
        return Text.of(messages.key("worlds." + key));
    }
}
