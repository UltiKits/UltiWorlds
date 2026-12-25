package com.ultikits.plugins.worlds.commands;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.plugins.worlds.testsupport.DeleteTestStorage;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** The module's own listener and commands run together here, so its teleport check sees every move. */
@UltiToolsTest(UltiWorlds.class)
@DisplayName("The module can move players out without a permission for the default world (UltiWorlds#148)")
class MovePlayersOutTest {
    private static final String ARENA = "arena";
    private static final String MAIN = DeleteTestStorage.MAIN;
    private static final String BLOCKED_OUT = "World arena has been blocked, you have been teleported out";
    private static final String UNLOAD_OUT = "World is being unloaded, you have been teleported to the default world";
    private static final String NO_PERMISSION = "You don't have permission to enter this world!";
    private static final String ONE_LEFT =
            "1 player(s) could not be moved to the default world and are still in world arena.";

    @Autowired
    private WorldConfig config;
    @Autowired
    private WorldService worlds;

    @TempDir
    private Path temporary;

    private final Listener otherPlugin = new Listener() {
    };
    private DeleteTestStorage storage;
    private ServerMock server;
    private World main;
    private World arena;
    private PlayerMock admin;
    private PlayerMock visitor;

    @BeforeEach
    void setUp(ServerMock server) throws Exception {
        this.server = server;
        storage = new DeleteTestStorage(server, worlds, config, temporary);
        storage.mount(MAIN);
        storage.mount(ARENA);
        main = server.getWorld(MAIN);
        arena = server.getWorld(ARENA);
        UltiTools.getInstance().getConfig().set("language", "en");
        admin = server.addPlayer();
        admin.teleport(main.getSpawnLocation());
        admin.setOp(true);
        visitor = visitorInArena();
        config.setPermissionPerWorld(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        HandlerList.unregisterAll(otherPlugin);
        config.setPermissionPerWorld(false);
        for (String world : List.of(MAIN, ARENA)) {
            worlds.changeSettings(world, settings -> {
                settings.setBlocked(false);
                settings.setLocked(false);
            });
        }
        // A player left inside would keep its world loaded for the next test.
        List.copyOf(server.getOnlinePlayers()).forEach(PlayerMock::disconnect);
        storage.close();
    }

    @Test
    void blockingMovesThePlayerOut() {
        run("world block arena");

        assertThat(visitor.getWorld()).isSameAs(main);
        assertThat(replies(visitor)).containsExactly(BLOCKED_OUT);
        assertThat(replies(admin)).containsExactly("World arena has been blocked");
    }

    @Test
    void unloadingMovesThePlayerOutAndCompletes() {
        run("world unload arena");

        assertThat(visitor.getWorld()).isSameAs(main);
        assertThat(replies(visitor)).containsExactly(UNLOAD_OUT);
        assertThat(replies(admin)).containsExactly("World arena has been unloaded");
        assertThat(server.getWorld(ARENA)).isNull();
    }

    @Test
    void removingMovesThePlayerOutAndCompletes() {
        assertThat(worlds.deleteWorld(ARENA)).isPresent();

        assertThat(visitor.getWorld()).isSameAs(main);
        assertThat(server.getWorld(ARENA)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"blocked", "locked"})
    void aBlockedOrLockedDefaultWorldStillTakesThePlayersMovedOut(String option) {
        run("world set world " + option + " true");
        replies(admin);

        run("world block arena");

        assertThat(visitor.getWorld()).isSameAs(main);
        assertThat(replies(visitor)).containsExactly(BLOCKED_OUT);
    }

    @Test
    void thePlayersOwnVisitIsStillRefusedBeforeAndAfterBeingMovedOut() {
        assertThat(visitor.teleport(main.getSpawnLocation())).isFalse();
        assertThat(replies(visitor)).containsExactly(NO_PERMISSION);

        run("world block arena");
        assertThat(visitor.getWorld()).isSameAs(main);
        run("world unblock arena");
        assertThat(visitor.teleport(arena.getSpawnLocation())).isTrue();
        replies(visitor);

        assertThat(visitor.teleport(main.getSpawnLocation())).isFalse();
        assertThat(replies(visitor)).containsExactly(NO_PERMISSION);
    }

    @Test
    void aMoveCancelledByAnotherPluginIsNotAnnouncedAndLeavesNoExemption() {
        onTeleport(EventPriority.LOWEST, event -> event.setCancelled(true));

        run("world block arena");

        assertThat(visitor.getWorld()).isSameAs(arena);
        assertThat(replies(visitor)).isEmpty();
        assertThat(replies(admin)).containsExactly("World arena has been blocked", ONE_LEFT);
        assertOwnVisitRefused();
    }

    @Test
    void anUnloadStoppedByAnotherPluginSaysHowManyPlayersAreLeft() {
        PlayerMock second = visitorInArena();
        onTeleport(EventPriority.HIGHEST, event -> event.setCancelled(event.getPlayer() == visitor));

        run("world unload arena");

        assertThat(server.getWorld(ARENA)).isSameAs(arena);
        assertThat(replies(admin)).containsExactly(ONE_LEFT, "Failed to unload the world!");
        assertThat(replies(visitor)).isEmpty();
        assertThat(second.getWorld()).isSameAs(main);
        assertThat(replies(second)).containsExactly(UNLOAD_OUT);
        assertOwnVisitRefused();
    }

    @Test
    void aRemovalStoppedByAnotherPluginSaysHowManyPlayersAreLeft() {
        onTeleport(EventPriority.HIGHEST, event -> event.setCancelled(true));

        assertThat(server.dispatchCommand(server.getConsoleSender(), "world delete arena")).isTrue();
        assertThat(server.dispatchCommand(server.getConsoleSender(), "world delete arena")).isTrue();

        List<String> replies = new ArrayList<>();
        for (Component line; (line = server.getConsoleSender().nextComponentMessage()) != null; ) {
            replies.add(PlainTextComponentSerializer.plainText().serialize(line));
        }
        assertThat(replies).containsSubsequence(ONE_LEFT, "Could not finish removing the world from UltiWorlds "
                + "management. No save files were deleted. Check the server log.");
        assertThat(server.getWorld(ARENA)).isSameAs(arena);
        assertThat(replies(visitor)).isEmpty();
    }

    @Test
    void aMoveThatThrowsLeavesNoExemption() {
        visitor = new PlayerMock(server, "throwing") {
            private boolean broken = true;

            @Override
            public boolean teleport(Location location) {
                if (broken && location.getWorld() == main && config.isPermissionPerWorld()) {
                    broken = false;
                    throw new IllegalStateException("teleport failed");
                }
                return super.teleport(location);
            }
        };
        config.setPermissionPerWorld(false);
        server.addPlayer(visitor);
        visitor.teleport(arena.getSpawnLocation());
        config.setPermissionPerWorld(true);
        visitor.addAttachment(UltiTools.getInstance(), "ultiworlds.world.arena", true);
        replies(visitor);

        try {
            worlds.unloadWorld(ARENA, true);
        } catch (IllegalStateException expected) {
            assertThat(expected).hasMessage("teleport failed");
        }

        assertOwnVisitRefused();
    }

    @Test
    void onlyThePlayerBeingMovedIsExempt() {
        PlayerMock bystander = visitorInArena();
        List<Boolean> bystanderMoved = new ArrayList<>();
        onTeleport(EventPriority.LOWEST, event -> {
            if (event.getPlayer() == visitor) {
                bystanderMoved.add(bystander.teleport(main.getSpawnLocation()));
            }
        });

        run("world block arena");

        assertThat(bystanderMoved).containsExactly(false);
        assertThat(visitor.getWorld()).isSameAs(main);
        assertThat(bystander.getWorld()).isSameAs(main);
    }

    @Test
    void aMoveRedirectedToAnotherWorldIsStillChecked() throws Exception {
        storage.mount("vault");
        World vault = server.getWorld("vault");
        onTeleport(EventPriority.LOWEST, event -> event.setTo(vault.getSpawnLocation()));

        run("world block arena");

        assertThat(visitor.getWorld()).isSameAs(arena);
        assertThat(replies(visitor)).containsExactly(NO_PERMISSION);
    }

    @Test
    void blockingTheDefaultWorldDoesNotClaimThatItsPlayersWereMoved() {
        run("world block world");

        assertThat(admin.getWorld()).isSameAs(main);
        assertThat(replies(admin)).containsExactly("World world has been blocked",
                "1 player(s) could not be moved to the default world and are still in world world.");
    }

    private void assertOwnVisitRefused() {
        HandlerList.unregisterAll(otherPlugin);
        assertThat(visitor.teleport(main.getSpawnLocation())).isFalse();
        assertThat(replies(visitor)).containsExactly(NO_PERMISSION);
    }

    private PlayerMock visitorInArena() {
        boolean checked = config.isPermissionPerWorld();
        config.setPermissionPerWorld(false);
        PlayerMock player = server.addPlayer();
        player.teleport(arena.getSpawnLocation());
        player.addAttachment(UltiTools.getInstance(), "ultiworlds.world.arena", true);
        config.setPermissionPerWorld(checked);
        assertThat(player.getWorld()).isSameAs(arena);
        replies(player);
        return player;
    }

    private void onTeleport(EventPriority priority, Consumer<PlayerTeleportEvent> action) {
        server.getPluginManager().registerEvent(PlayerTeleportEvent.class, otherPlugin, priority,
                (listener, event) -> action.accept((PlayerTeleportEvent) event), UltiTools.getInstance());
    }

    private void run(String command) {
        assertThat(server.dispatchCommand(admin, command)).isTrue();
    }

    private static List<String> replies(PlayerMock player) {
        List<String> lines = new ArrayList<>();
        for (Component line; (line = player.nextComponentMessage()) != null; ) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(line));
        }
        return lines;
    }
}
