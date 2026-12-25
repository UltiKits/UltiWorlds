package com.ultikits.plugins.worlds.gui;

import com.ultikits.plugins.worlds.service.DeleteConfirmationWindow;
import com.ultikits.plugins.worlds.service.WorldService;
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
import com.ultikits.ultitools.ui.Ack;
import com.ultikits.ultitools.ui.GridSession;
import com.ultikits.ultitools.ui.UiResult;
import com.ultikits.ultitools.ui.UiService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class WorldDeleteConfirmPage extends DeclarativeGui {
    private static final int CANCEL_SLOT = 21;
    private static final int OK_SLOT = 23;
    private static final String DELETE_PERMISSION = "ultiworlds.admin.delete";

    private final WorldService worldService;
    private final Messages messages;
    private final String worldName;
    private final DeleteConfirmationWindow window;
    private final long openedAt;
    private boolean disarmed;

    public WorldDeleteConfirmPage(Player player, WorldService worldService, String worldName,
                                  UiService ui, Scheduler scheduler, Messages messages) {
        super(ui, scheduler, player, "delete-" + worldName,
                Text.of(messages.key("worlds.gui.delete.title"), Arg.string("world", worldName)), 3);
        this.worldService = worldService;
        this.messages = messages;
        this.worldName = worldName;
        this.window = worldService.getDeleteConfirmationWindow();
        this.openedAt = window.now();
    }

    @Override
    public Widget build(BuildContext context) {
        var root = Container.builder();
        for (int slot = 18; slot < 27; slot++) {
            if (slot != CANCEL_SLOT && slot != OK_SLOT) {
                root.child(ItemDisplay.builder(ItemSpec.builder(Material.GRAY_STAINED_GLASS_PANE)
                        .name(Text.plain(" ")).build()).slot(slot).build());
            }
        }
        root.child(ItemDisplay.builder(ItemSpec.builder(Material.RED_STAINED_GLASS_PANE)
                .name(messages.key("worlds.gui.delete.cancel")).build()).slot(CANCEL_SLOT)
                .onClick(click -> finish(click.session(), false)).build());
        root.child(ItemDisplay.builder(ItemSpec.builder(Material.GREEN_STAINED_GLASS_PANE)
                .name(messages.key("worlds.gui.delete.ok")).build()).slot(OK_SLOT)
                .onClick(click -> finish(click.session(), true)).build());
        return root.build();
    }

    private void finish(GridSession session, boolean confirm) {
        if (disarmed || !session.isOpen() || session.viewer() != viewer()) {
            return;
        }
        disarmed = true;
        if (confirm) {
            confirm();
        } else {
            messages.send(viewer(), messages.key("worlds.command.delete.cancelled"));
        }
        session.close();
    }

    private void confirm() {
        Arg world = Arg.string("world", worldName);
        if (!window.isInside(openedAt, window.now())) {
            messages.send(viewer(), messages.key("worlds.world.delete.expired"), world,
                    Arg.number("seconds", DeleteConfirmationWindow.WINDOW_SECONDS));
        } else if (window.deletedSince(worldName, openedAt)) {
            messages.send(viewer(), messages.key("worlds.world.delete.invalidated"), world);
        } else if (!viewer().hasPermission(DELETE_PERMISSION)) {
            messages.send(viewer(), messages.key("worlds.error.no_command_permission"),
                    Arg.string("permission", DELETE_PERMISSION));
        } else if (worldName.equalsIgnoreCase(worldService.getConfig().getDefaultWorld())) {
            messages.send(viewer(), messages.key("worlds.world.delete.default"));
        } else if (worldService.isDeleteProtected(worldName)) {
            messages.send(viewer(), messages.key("worlds.world.delete.protected"), world);
        } else {
            worldService.deleteWorld(worldName, line -> messages.send(viewer(), line)).ifPresentOrElse(
                    success -> messages.send(viewer(), success),
                    () -> messages.send(viewer(), messages.key("worlds.world.delete.failed")));
        }
    }

    @Override
    protected void onGuiClose(UiResult<Ack> result) {
        disarmed = true;
    }
}
