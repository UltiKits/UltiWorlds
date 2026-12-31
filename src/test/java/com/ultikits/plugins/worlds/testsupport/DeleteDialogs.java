package com.ultikits.plugins.worlds.testsupport;

import com.ultikits.plugins.worlds.commands.WorldCommand;
import com.ultikits.ultitools.ui.CloseReason;
import com.ultikits.ultitools.ui.Layout;
import com.ultikits.ultitools.ui.Choice;
import com.ultikits.ultitools.ui.ShowOptions;
import com.ultikits.ultitools.ui.UiResult;
import com.ultikits.ultitools.ui.UiService;
import com.ultikits.ultitools.ui.UiSession;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Capture the public UI boundary while dispatching real commands through the testkit. */
public final class DeleteDialogs implements AutoCloseable {
    private final Field field = WorldCommand.class.getDeclaredField("ui");
    private final WorldCommand command;
    private final Object original;
    private Dialog latest;

    @SuppressWarnings("unchecked")
    public DeleteDialogs(WorldCommand command) throws ReflectiveOperationException {
        this.command = command;
        field.setAccessible(true);
        original = field.get(command);
        UiService ui = mock(UiService.class);
        when(ui.show(any(Player.class), any(Layout.class), any(ShowOptions.class))).thenAnswer(call -> {
            if (latest != null) {
                latest.dismiss(CloseReason.REPLACED);
            }
            latest = new Dialog(call.getArgument(0), call.getArgument(1), call.getArgument(2),
                    new CompletableFuture<>());
            UiSession<Boolean> session = mock(UiSession.class);
            when(session.result()).thenReturn(latest.result());
            when(session.viewer()).thenReturn(latest.player());
            return session;
        });
        field.set(command, ui);
    }

    public Dialog current() {
        return latest;
    }

    public Dialog shownTo(Player player) {
        assertThat(latest).isNotNull();
        assertThat(latest.player()).isSameAs(player);
        assertThat(latest.result()).isNotDone();
        return latest;
    }

    @Override
    public void close() throws IllegalAccessException {
        field.set(command, original);
    }

    public record Dialog(Player player, Layout<Boolean> layout, ShowOptions options,
                         CompletableFuture<UiResult<Boolean>> result) {
        public Choice<Boolean> intent() { return (Choice<Boolean>) layout.fallback(); }

        public void dismiss(CloseReason reason) {
            result.complete(new UiResult.Closed<>(reason));
        }

        public void answer(boolean yes) {
            result.complete(new UiResult.Completed<>(yes));
        }
    }
}
