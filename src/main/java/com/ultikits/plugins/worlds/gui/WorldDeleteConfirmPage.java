package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.service.DeleteConfirmationWindow;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import com.ultikits.ultitools.ui.CloseReason;
import com.ultikits.ultitools.ui.Confirm;
import com.ultikits.ultitools.ui.ShowOptions;
import com.ultikits.ultitools.ui.UiResult;
import com.ultikits.ultitools.ui.UiService;
import com.ultikits.ultitools.ui.layout.Theme;
import com.ultikits.ultitools.ui.Tone;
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
        Confirm prompt = Confirm.builder(Text.of(messages.key("worlds.gui.delete.title"), world))
                .theme(Theme.DARK).yesTone(Tone.DANGER).icon(UiIcon.item(Material.BARRIER))
                .summary(Text.of(messages.key("worlds.gui.delete.summary"), world))
                .addBody(Text.of(messages.key("worlds.gui.delete.body"), world))
                .yes(Text.of(messages.key("worlds.gui.delete.ok"), world))
                .no(Text.of(messages.key("worlds.gui.delete.cancel")))
                .build();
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
