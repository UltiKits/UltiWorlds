package com.ultikits.plugins.worlds.testsupport;

import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.service.DeleteConfirmationWindow;
import com.ultikits.plugins.worlds.service.WorldService;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.mockito.MockedStatic;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

public final class DeleteTestStorage implements AutoCloseable {
    public static final String MAIN = "world";

    private final ServerMock server;
    private final Path root;
    private final WorldConfig config;
    private final WorldService worlds;
    private final Field windowField;
    private final DeleteConfirmationWindow originalWindow;
    private final String originalDefault;
    private final List<String> originalProtection;
    private final List<DirectoryWorld> created = new ArrayList<>();
    private final MockedStatic<Bukkit> shim;
    private long now = 100_000;

    public DeleteTestStorage(ServerMock server, WorldService worlds, WorldConfig config, Path root) throws Exception {
        this.server = server;
        this.root = root;
        this.config = config;
        this.worlds = worlds;
        originalDefault = config.getDefaultWorld();
        originalProtection = config.getProtectedWorlds();
        windowField = WorldService.class.getDeclaredField("deleteConfirmationWindow");
        windowField.setAccessible(true);
        originalWindow = worlds.getDeleteConfirmationWindow();
        var storageShim = mock(ServerMock.class, delegatesTo(server));
        doReturn(path(MAIN)).when(storageShim).getLevelDirectory();
        shim = mockStatic(Bukkit.class, CALLS_REAL_METHODS);
        shim.when(Bukkit::getServer).thenReturn(storageShim);
        windowField.set(worlds, new DeleteConfirmationWindow(() -> now));
        config.setDefaultWorld(MAIN);
        config.setProtectedWorlds(List.of(MAIN));
    }

    public void advanceMillis(long elapsed) {
        now += elapsed;
    }

    public void alias(String name, World world) {
        shim.when(() -> Bukkit.getWorld(name)).thenReturn(world);
    }

    public Path path(String name) {
        Path level = root.resolve(MAIN);
        return MAIN.equals(name) ? level : level.resolve("dimensions/minecraft").resolve(name);
    }

    public void mount(String name) throws IOException {
        Path worldPath = path(name);
        Files.createDirectories(worldPath.resolve("region"));
        Path marker = worldPath.resolve("region/r.0.0.mca");
        if (Files.notExists(marker)) {
            Files.createFile(marker);
        }
        DirectoryWorld world = new DirectoryWorld(name, worldPath);
        server.addWorld(world);
        created.add(world);
    }

    public void reopenOnCreate(String name) {
        WorldMock saved = created.stream().filter(world -> world.getName().equals(name)).findFirst().orElseThrow();
        shim.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(call -> {
            WorldCreator creator = call.getArgument(0);
            if (!creator.name().equals(saved.getName()) || !creator.key().equals(saved.getKey())
                    || creator.environment() != saved.getEnvironment()) {
                return null;
            }
            server.addWorld(saved);
            return saved;
        });
    }

    public void mountOnCreate() {
        shim.when(() -> Bukkit.createWorld(any(WorldCreator.class))).thenAnswer(call -> {
            WorldCreator creator = call.getArgument(0);
            mount(creator.name());
            return server.getWorld(creator.name());
        });
    }

    @Override
    public void close() throws IllegalAccessException {
        shim.close();
        for (DirectoryWorld world : created) {
            server.unloadWorld(world, false);
        }
        windowField.set(worlds, originalWindow);
        config.setDefaultWorld(originalDefault);
        config.setProtectedWorlds(originalProtection);
    }

    private static final class DirectoryWorld extends WorldMock {
        private final Path directory;

        DirectoryWorld(String name, Path directory) {
            super(new WorldCreator(name));
            this.directory = directory;
        }

        @Override
        public File getWorldFolder() {
            return directory.toFile();
        }
    }
}
