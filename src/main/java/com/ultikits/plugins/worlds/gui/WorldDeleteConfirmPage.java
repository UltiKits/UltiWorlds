package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.service.DeleteConfirmationWindow;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import com.ultikits.ultitools.ui.CloseReason;
import com.ultikits.ultitools.ui.Choice;
import com.ultikits.ultitools.ui.Layout;
import com.ultikits.ultitools.ui.layout.Node;
import static com.ultikits.plugins.worlds.gui.WorldPanel.*;
import static com.ultikits.ultitools.ui.layout.FontSize.*;
import com.ultikits.ultitools.ui.ShowOptions;
import com.ultikits.ultitools.ui.UiResult;
import com.ultikits.ultitools.ui.UiService;
import com.ultikits.ultitools.ui.layout.Theme;
import com.ultikits.ultitools.ui.UiIcon;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.concurrent.RejectedExecutionException;

public final class WorldDeleteConfirmPage {
    private static final String DELETE_PERMISSION = "ultiworlds.admin.delete";

    private final Player player;
    private final UiService ui;
    private final Scheduler scheduler;
    private final WorldService worldService;
    private final Messages messages;
    private final String worldName;
    private final DeleteConfirmationWindow window;
    private final long openedAt;

    public WorldDeleteConfirmPage(Player player, WorldService worldService, String worldName,
                                  UiService ui, Scheduler scheduler, Messages messages) {
        this.player = player;
        this.ui = ui;
        this.scheduler = scheduler;
        this.worldService = worldService;
        this.messages = messages;
        this.worldName = worldName;
        this.window = worldService.getDeleteConfirmationWindow();
        this.openedAt = window.now();
    }

    public void open() {
        var origin = player.getWorld();
        Arg world = Arg.string("world", worldName);
        Layout<Boolean> prompt = prompt();
        ShowOptions options = ShowOptions.builder()
                .timeout(Duration.ofSeconds(DeleteConfirmationWindow.WINDOW_SECONDS)).build();
        var session = ui.show(player, prompt, options);
        session.result().thenAcceptAsync(result -> {
            if (session.viewer() != player || !player.isOnline() || player.isDead() || player.getWorld() != origin) {
                return;
            }
            if (result instanceof UiResult.Completed<Boolean> answer) {
                if (Boolean.TRUE.equals(answer.value())) {
                    confirm();
                } else {
                    messages.send(player, messages.key("worlds.command.delete.cancelled"));
                }
            } else if (result instanceof UiResult.Closed<Boolean> closed) {
                if (closed.reason() == CloseReason.TIMED_OUT) {
                    expired(world);
                } else if (closed.reason() == CloseReason.UNSUPPORTED) {
                    messages.send(player, messages.key("worlds.gui.delete.unavailable"), world);
                }
            }
        }, scheduler.entity(player)).exceptionally(error -> {
            Throwable cause = error instanceof CompletionException ? error.getCause() : error;
            if (!(cause instanceof RejectedExecutionException)) {
                System.getLogger(WorldDeleteConfirmPage.class.getName()).log(System.Logger.Level.ERROR, error::toString, error);
            }
            return null;
        });
    }

    Layout<Boolean> prompt() {
        Arg world = Arg.string("world", worldName);
        var cancel = Text.of(messages.key("worlds.gui.delete.cancel"));
        var plain = Choice.<Boolean>builder(Text.of(messages.key("worlds.gui.delete.title"), world))
                .theme(Theme.DARK).columns(2).cancel(Text.of(messages.key("worlds.panel.leave")))
                .summary(Text.of(messages.key("worlds.gui.delete.summary"), world))
                .addBody(Text.of(messages.key("worlds.gui.delete.body"), world))
                .option(false, cancel).option(true, Text.of(messages.key("worlds.gui.delete.ok"), world)).build();
        Text title = Text.of(messages.key("worlds.panel.remove"));
        return WorldPanel.page(title, plain, scope -> {
            // Imported worlds can exceed the 32-character creation limit.
            Text name = Text.plain(worldName);
            boolean multiline = scope.width(name, SMALL, true) > 276;
            int extra = multiline ? 36 : 0;
            var p = new WorldPanel<Boolean>(scope, 288, 126 + extra);
            p.header(title, Text.of(messages.key("worlds.panel.window"),
                    Arg.number("seconds", DeleteConfirmationWindow.WINDOW_SECONDS)));
            Text kept = p.fit(Text.of(messages.key("worlds.panel.kept")), BODY, false, 100);
            p.tile(0, 31, 288, 28 + extra, CARD);
            if (scope.width(name, MEDIUM, true) + scope.width(kept, BODY, false) <= 240) {
                p.canvas.at(7, 37, Node.icon(UiIcon.item(Material.OAK_BOAT), 16));
                p.label(30, 36, name, MEDIUM, WHITE, true);
                p.right(278, 36, kept, BODY, GREEN, false);
            } else {
                int y = 36;
                for (int start = 0; start < worldName.length(); y += 9) {
                    int end = worldName.offsetByCodePoints(start, 1);
                    while (end < worldName.length()) {
                        int next = worldName.offsetByCodePoints(end, 1);
                        if (scope.width(Text.plain(worldName.substring(start, next)), SMALL, true) > 276) break;
                        end = next;
                    }
                    p.label(6, y, Text.plain(worldName.substring(start, end)), SMALL, WHITE, true);
                    start = end;
                }
            }
            Text effect = Text.of(messages.key("worlds.panel.effect"), world);
            if (scope.width(effect, BODY, false) > 276) {
                effect = Text.of(messages.key("worlds.panel.effect_short"));
            }
            var size = scope.width(effect, BODY, false) > 276 ? SMALL : BODY;
            p.label(6, 72 + extra, p.fit(effect, size, false, 276), size, WHITE, false);
            p.label(6, 90 + extra, p.fit(Text.of(messages.key("worlds.panel.save")), BODY, false, 276), BODY, GREEN, false);
            p.button(0, 103 + extra, cancel, false, "cancel", false);
            p.button(147, 103 + extra, Text.of(messages.key("worlds.panel.ok")), true, "remove", true);
            return p.canvas.build();
        });
    }

    private void expired(Arg world) {
        messages.send(player, messages.key("worlds.world.delete.expired"), world,
                Arg.number("seconds", DeleteConfirmationWindow.WINDOW_SECONDS));
    }

    private void confirm() {
        Arg world = Arg.string("world", worldName);
        if (!window.isInside(openedAt, window.now())) {
            expired(world);
        } else if (window.deletedSince(worldName, openedAt)) {
            messages.send(player, messages.key("worlds.world.delete.invalidated"), world);
        } else if (!player.hasPermission(DELETE_PERMISSION)) {
            messages.send(player, messages.key("worlds.error.no_command_permission"),
                    Arg.string("permission", DELETE_PERMISSION));
        } else if (worldName.equalsIgnoreCase(worldService.getConfig().getDefaultWorld())) {
            messages.send(player, messages.key("worlds.world.delete.default"));
        } else if (worldService.isDeleteProtected(worldName)) {
            messages.send(player, messages.key("worlds.world.delete.protected"), world);
        } else {
            worldService.deleteWorld(worldName, line -> messages.send(player, line)).ifPresentOrElse(
                    success -> messages.send(player, success),
                    () -> messages.send(player, messages.key("worlds.world.delete.failed")));
        }
    }
}
