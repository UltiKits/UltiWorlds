package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.PvpRule;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.util.LegacyConfigText;
import com.ultikits.ultitools.abstracts.gui.declarative.core.BuildContext;
import com.ultikits.ultitools.abstracts.gui.declarative.core.Widget;
import com.ultikits.ultitools.abstracts.gui.declarative.engine.DeclarativeGui;
import com.ultikits.ultitools.abstracts.gui.declarative.widgets.Container;
import com.ultikits.ultitools.abstracts.gui.declarative.widgets.ItemDisplay;
import com.ultikits.ultitools.item.ItemSpec;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import com.ultikits.ultitools.ui.GridSession;
import com.ultikits.ultitools.ui.UiService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.List;

public final class WorldListPage extends DeclarativeGui {
    private static final int PAGE_SIZE = 45;
    private static final int PREVIOUS_SLOT = 48;
    private static final int NEXT_SLOT = 50;

    private final WorldService worldService;
    private final Messages messages;
    private int page;
    private boolean leaving;

    public WorldListPage(Player player, WorldService worldService, UiService ui, Scheduler scheduler, Messages messages) {
        super(ui, scheduler, player, "world-list", Text.of(messages.key("worlds.gui.title")), 6);
        this.worldService = worldService;
        this.messages = messages;
    }

    @Override
    public Widget build(BuildContext context) {
        var root = Container.builder();
        List<World> worlds = worldService.getVisibleWorlds();
        int lastPage = Math.max(0, (worlds.size() - 1) / PAGE_SIZE);
        page = Math.min(page, lastPage);
        int first = page * PAGE_SIZE;
        for (int index = first; index < Math.min(first + PAGE_SIZE, worlds.size()); index++) {
            World world = worlds.get(index);
            root.child(ItemDisplay.builder(worldIcon(world)).slot(index - first)
                    .onClick(click -> teleportAfterClose(click.session(), world.getName())).build());
        }
        for (int slot = PAGE_SIZE; slot < 54; slot++) {
            if (slot != PREVIOUS_SLOT && slot != NEXT_SLOT) {
                root.child(ItemDisplay.builder(ItemSpec.builder(Material.GRAY_STAINED_GLASS_PANE)
                        .name(Text.plain(" ")).build()).slot(slot).build());
            }
        }
        root.child(navigation(PREVIOUS_SLOT, page > 0, -1, "previous", "first"));
        root.child(navigation(NEXT_SLOT, page < lastPage, 1, "next", "last"));
        return root.build();
    }

    private Widget navigation(int slot, boolean enabled, int offset, String label, String limit) {
        var item = ItemSpec.builder(Material.GREEN_STAINED_GLASS_PANE).name(messages.key("worlds.gui." + label));
        if (!enabled) {
            item.addLore(messages.key("worlds.gui." + limit));
        }
        var display = ItemDisplay.builder(item.build()).slot(slot);
        if (enabled) {
            display.onClick(click -> setState(() -> page += offset));
        }
        return display.build();
    }

    private void teleportAfterClose(GridSession session, String name) {
        if (leaving || !session.isOpen()) {
            return;
        }
        leaving = true;
        session.close();
        session.result().thenRun(() -> {
            Player player = viewer();
            if (player.isOnline()) {
                worldService.teleportToWorld(player, name);
            }
        });
    }

    private ItemSpec worldIcon(World world) {
        WorldSettings settings = worldService.getOrCreateSettings(world.getName());
        Material icon = settings.getIcon() == null ? null : Material.getMaterial(settings.getIcon());
        if (icon == null) {
            icon = switch (world.getEnvironment()) {
                case NETHER -> Material.NETHERRACK;
                case THE_END -> Material.END_STONE;
                default -> Material.GRASS_BLOCK;
            };
        }
        String displayName = settings.getDisplayName() == null ? world.getName() : settings.getDisplayName();
        var item = ItemSpec.builder(icon).name(Text.literal(LegacyConfigText.itemText(displayName).colorIfAbsent(NamedTextColor.GREEN)));
        List<String> description = WorldSettings.descriptionLines(settings.getDescription());
        for (String line : description) {
            item.addLore(Text.literal(LegacyConfigText.itemText(line).colorIfAbsent(NamedTextColor.GRAY)));
        }
        if (!description.isEmpty()) {
            item.addLore(Text.plain(""));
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
        item.addLore(messages.key("worlds.gui.environment"), Arg.text("value", environmentName));
        item.addLore(messages.key("worlds.gui.players"), Arg.number("value", world.getPlayers().size()));
        item.addLore(messages.key("worlds.gui.time"), Arg.text("value", text("time." + timeOfDay)));
        item.addLore(messages.key("worlds.gui.weather"), Arg.text("value", text("weather." + weather)));
        item.addLore(Text.plain(""));
        item.addLore(messages.key("worlds.gui.pvp"), Arg.text("value", enabled(PvpRule.allows(world, settings))));
        item.addLore(messages.key("worlds.gui.monsters"), Arg.text("value", enabled(settings.isMonstersEnabled())));
        if (settings.hasProtection()) {
            item.addLore(Text.plain("")).addLore(text("gui.protected"));
        }
        if (settings.isLocked()) {
            item.addLore(Text.plain("")).addLore(text("gui.locked"));
        }
        if (settings.isBlocked()) {
            item.addLore(Text.plain("")).addLore(text("gui.blocked"));
        }
        return item.addLore(Text.plain("")).addLore(text("gui.click_to_tp")).build();
    }

    private Text enabled(boolean enabled) {
        return Text.literal(Component.empty().color(enabled ? NamedTextColor.GREEN : NamedTextColor.RED)
                .append(messages.render(text(enabled ? "common.enabled" : "common.disabled"), viewer())));
    }

    private Text text(String key) {
        return Text.of(messages.key("worlds." + key));
    }
}
