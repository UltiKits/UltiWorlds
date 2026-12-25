package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.testsupport.BlockWorld;
import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
@DisplayName("A world's own spawn point does not hurt the player who is sent there (UltiWorlds#158)")
class ArrivalSafetyTest {
    private static final String NETHER = "lavaworld";
    private static final String NO_SAFE_PLACE = "World lavaworld has no safe place to arrive near its spawn point, so you "
            + "were not teleported. An administrator can enter it in creative or spectator mode and run /world setspawn.";

    @Autowired
    private WorldConfig config;
    @Autowired
    private WorldService worlds;

    private ServerMock server;
    private World lobby;
    private BlockWorld nether;
    private PlayerMock player;
    private String originalDefault;

    @BeforeEach
    void setUp(ServerMock server) {
        this.server = server;
        UltiTools.getInstance().getConfig().set("language", "en");
        originalDefault = config.getDefaultWorld();
        lobby = server.addSimpleWorld("lobby");
        nether = new BlockWorld(NETHER, World.Environment.NETHER);
        nether.fill(-20, 30, -20, 20, 31, 20, Material.LAVA);
        nether.setSpawnLocation(0, 31, 0);
        server.addWorld(nether);
        player = server.addPlayer();
        player.setGameMode(GameMode.SURVIVAL);
        player.teleport(lobby.getSpawnLocation());
        replies();
    }

    @AfterEach
    void tearDown() {
        config.setDefaultWorld(originalDefault);
        config.setUseSpawnLocation(true);
        worlds.changeSettings(NETHER, settings -> {
            settings.setPostTeleportCommands(null);
            settings.setSpawnX(0);
            settings.setSpawnY(0);
            settings.setSpawnZ(0);
        });
        List.copyOf(server.getOnlinePlayers()).forEach(PlayerMock::disconnect);
        server.unloadWorld(nether, false);
        server.unloadWorld(lobby, false);
    }

    @Test
    void aSpawnInLavaIsReplacedByTheNearestSafePlace() {
        nether.put(7, 31, 0, Material.NETHERRACK).put(3, 31, 0, Material.NETHERRACK);

        assertThat(worlds.teleportToWorld(player, NETHER)).isTrue();

        assertThat(position()).isEqualTo("lavaworld 3.5 32.0 0.5");
        assertThat(replies()).containsExactly("Teleported to world: lavaworld");
    }

    @Test
    void aHarmlessSpawnIsUsedUnchanged() {
        nether.fill(-2, 31, -2, 2, 31, 2, Material.NETHERRACK);
        nether.setSpawnLocation(0, 32, 0);

        assertThat(worlds.teleportToWorld(player, NETHER)).isTrue();

        assertThat(position()).isEqualTo("lavaworld 0.0 32.0 0.0");
    }

    @Test
    void withoutASafePlaceNothingHappensExceptTheExplanation() {
        worlds.changeSettings(NETHER, settings -> settings.setPostTeleportCommands("say arrived"));
        String before = position();

        assertThat(worlds.teleportToWorld(player, NETHER)).isFalse();

        assertThat(position()).isEqualTo(before);
        assertThat(replies()).containsExactly(NO_SAFE_PLACE);
        assertThat(worlds.canTeleport(player.getUniqueId())).isTrue();
        assertThat(server.getConsoleSender().nextComponentMessage()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = GameMode.class, names = {"CREATIVE", "SPECTATOR"})
    void creativeAndSpectatorPlayersGoStraightToTheSpawn(GameMode mode) {
        player.setGameMode(mode);

        assertThat(worlds.teleportToWorld(player, NETHER)).isTrue();

        assertThat(position()).isEqualTo("lavaworld 0.0 31.0 0.0");
    }

    @Test
    void aSavedSpawnIsUsedAsItIs() {
        worlds.setWorldSpawn(NETHER, new Location(nether, 5.25, 31, 5.75));

        assertThat(worlds.teleportToWorld(player, NETHER)).isTrue();

        assertThat(position()).isEqualTo("lavaworld 5.25 31.0 5.75");
    }

    @Test
    void theSavedSpawnDoesNotCountWhenItIsSwitchedOff() {
        worlds.setWorldSpawn(NETHER, new Location(nether, 5.25, 31, 5.75));
        config.setUseSpawnLocation(false);

        assertThat(worlds.teleportToWorld(player, NETHER)).isFalse();

        assertThat(replies()).containsExactly(NO_SAFE_PLACE);
    }

    @Test
    void playersMovedOutOfAWorldArriveAtTheNearestSafePlaceToo() {
        nether.put(3, 31, 0, Material.NETHERRACK);
        config.setDefaultWorld(NETHER);

        assertThat(worlds.unloadWorld("lobby", false)).isTrue();

        assertThat(position()).isEqualTo("lavaworld 3.5 32.0 0.5");
    }

    @Test
    void playersMovedOutLeaveEvenWithoutASafePlace() {
        config.setDefaultWorld(NETHER);

        assertThat(worlds.unloadWorld("lobby", false)).isTrue();

        assertThat(position()).isEqualTo("lavaworld 0.0 31.0 0.0");
    }

    @Test
    void theSearchForAGroupOfPlayersIsMadeOnce() {
        config.setDefaultWorld(NETHER);
        PlayerMock second = server.addPlayer();
        second.teleport(lobby.getSpawnLocation());
        PlayerMock builder = server.addPlayer();
        builder.setGameMode(GameMode.CREATIVE);
        builder.teleport(lobby.getSpawnLocation());
        nether.put(3, 31, 0, Material.NETHERRACK);

        assertThat(worlds.unloadWorld("lobby", false)).isTrue();

        assertThat(position()).isEqualTo("lavaworld 3.5 32.0 0.5");
        assertThat(second.getLocation()).isEqualTo(player.getLocation());
        assertThat(builder.getLocation().getX()).isZero();
        assertThat(nether.chunksRead()).isLessThanOrEqualTo(9);
    }

    private String position() {
        Location at = player.getLocation();
        return at.getWorld().getName() + " " + at.getX() + " " + at.getY() + " " + at.getZ();
    }

    private List<String> replies() {
        List<String> lines = new ArrayList<>();
        for (Component line; (line = player.nextComponentMessage()) != null; ) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(line));
        }
        return lines;
    }
}
