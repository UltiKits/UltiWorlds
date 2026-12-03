package com.ultikits.plugins.worlds.service;

import net.kyori.adventure.nbt.BinaryTagIO;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;

final class WorldLocations {
    private final Path index;

    WorldLocations(Path index) {
        this.index = index;
    }

    record Identity(String name, NamespacedKey key, UUID uuid, World.Environment environment) {
        boolean matches(World world) {
            return name.equals(world.getName()) && key.equals(world.getKey()) && uuid.equals(world.getUID());
        }

        WorldCreator creator() {
            WorldCreator byKey = WorldCreator.ofKey(key);
            if (name.equals(byKey.name())) {
                return byKey.environment(environment);
            }
            try {
                WorldCreator byName = WorldCreator.name(name);
                return key.equals(byName.key()) ? byName.environment(environment) : null;
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
    }

    Identity lookup(String name) throws IOException {
        Properties properties = read();
        Identity identity = lookup(properties, name);
        if (identity == null && List.of("name", "key", "uuid", "environment").stream()
                .anyMatch(field -> properties.containsKey(prefix(name) + "." + field))) {
            throw new IOException("Invalid world location record for " + name);
        }
        return identity;
    }

    List<Identity> identities() throws IOException {
        Properties properties = read();
        return properties.stringPropertyNames().stream()
                .filter(property -> property.endsWith(".name"))
                .map(properties::getProperty)
                .map(name -> lookup(properties, name))
                .filter(Objects::nonNull)
                .toList();
    }

    private Identity lookup(Properties properties, String name) {
        String prefix = prefix(name);
        String canonicalName = properties.getProperty(prefix + ".name");
        String key = properties.getProperty(prefix + ".key");
        String uuid = properties.getProperty(prefix + ".uuid");
        String environment = properties.getProperty(prefix + ".environment");
        if (canonicalName == null || !canonicalName.equalsIgnoreCase(name) || key == null || uuid == null || environment == null) {
            return null;
        }
        try {
            NamespacedKey parsedKey = NamespacedKey.fromString(key);
            if (parsedKey == null || !safeKey(parsedKey)) {
                return null;
            }
            return new Identity(canonicalName, parsedKey, UUID.fromString(uuid), World.Environment.valueOf(environment));
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    void remember(World world) throws IOException {
        Properties properties = read();
        String name = world.getName();
        String prefix = prefix(name);
        properties.setProperty(prefix + ".name", name);
        properties.setProperty(prefix + ".key", world.getKey().toString());
        properties.setProperty(prefix + ".uuid", world.getUID().toString());
        properties.setProperty(prefix + ".environment", world.getEnvironment().name());
        write(properties);
    }

    void forget(String name) throws IOException {
        Properties properties = read();
        String prefix = prefix(name);
        if (properties.remove(prefix + ".name") != null) {
            properties.remove(prefix + ".key");
            properties.remove(prefix + ".uuid");
            properties.remove(prefix + ".environment");
            write(properties);
        }
    }

    private Properties read() throws IOException {
        Properties properties = new Properties();
        if (!Files.notExists(index, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(index, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("World location index is not a regular file: " + index);
            }
            try (var input = Files.newInputStream(index, LinkOption.NOFOLLOW_LINKS)) {
                properties.load(input);
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Malformed world location index: " + index, malformed);
            }
        }
        return properties;
    }

    private void write(Properties properties) throws IOException {
        Path temporary = Files.createTempFile(index.getParent(), "world-locations-", ".tmp");
        try {
            try (var output = Files.newOutputStream(temporary)) {
                properties.store(output, null);
            }
            Files.move(temporary, index, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String prefix(String worldName) {
        return worldName.toLowerCase(Locale.ROOT);
    }

    static Path dimensionDirectory(Path level, NamespacedKey key) {
        return key != null && safeKey(key) ? level.resolve("dimensions").resolve(key.getNamespace()).resolve(key.getKey()) : null;
    }

    private static boolean safeKey(NamespacedKey key) {
        if (!WorldService.isFilesystemSafeWorldName(key.getNamespace())) {
            return false;
        }
        for (String part : key.getKey().split("/", -1)) {
            if (!WorldService.isFilesystemSafeWorldName(part)) {
                return false;
            }
        }
        return true;
    }

    static boolean isRealDirectory(Path path) {
        if (path == null || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            for (Path directory = path.toAbsolutePath().normalize(); directory != null; directory = directory.getParent()) {
                if (Files.isSymbolicLink(directory) || !directory.toRealPath().equals(directory)) {
                    return false;
                }
            }
            return true;
        } catch (IOException failure) {
            return false;
        }
    }

    static boolean hasRealExistingParent(Path directory) {
        Path parent = directory.getParent();
        while (parent != null && Files.notExists(parent, LinkOption.NOFOLLOW_LINKS)) {
            parent = parent.getParent();
        }
        return isRealDirectory(parent);
    }

    static boolean matchesPaperUuid(Path directory, UUID expected) throws IOException {
        Path metadata = directory.resolve("data/paper/metadata.dat");
        if (!isRealDirectory(metadata.getParent()) || !Files.isRegularFile(metadata, LinkOption.NOFOLLOW_LINKS)
                || !metadata.toRealPath().equals(metadata)) {
            return false;
        }
        try (var input = Files.newInputStream(metadata, LinkOption.NOFOLLOW_LINKS)) {
            int[] uuid = BinaryTagIO.reader().read(input, BinaryTagIO.Compression.GZIP).getCompound("data").getIntArray("uuid");
            return uuid.length == 4 && expected.equals(new UUID(
                    ((long) uuid[0] << 32) | Integer.toUnsignedLong(uuid[1]),
                    ((long) uuid[2] << 32) | Integer.toUnsignedLong(uuid[3])));
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Malformed Paper world metadata: " + metadata, malformed);
        }
    }

    static boolean hasLegacyEntry(Path container, String name, Path actual) throws IOException {
        if (!WorldService.isFilesystemSafeWorldName(name)) {
            return true;
        }
        try (var entries = Files.list(container)) {
            return entries.anyMatch(entry -> entry.getFileName().toString().equalsIgnoreCase(name) && !entry.equals(actual));
        }
    }

    static boolean hasNestedWorld(Path directory) throws IOException {
        try (var descendants = Files.find(directory, Integer.MAX_VALUE,
                (path, attributes) -> attributes.isRegularFile() && path.endsWith("data/paper/metadata.dat"))) {
            Path ownMetadata = directory.resolve("data/paper/metadata.dat");
            return descendants.anyMatch(metadata -> !metadata.equals(ownMetadata));
        }
    }

    static Identity legacyIdentity(Path level, String name) throws IOException {
        if (!isRealDirectory(level)) {
            throw new IOException("Main level path or an ancestor is missing or redirected: " + level);
        }
        Path legacy;
        try (var entries = Files.newDirectoryStream(level.getParent(),
                entry -> entry.getFileName().toString().equalsIgnoreCase(name))) {
            var matches = entries.iterator();
            if (!matches.hasNext()) {
                return null;
            }
            legacy = matches.next();
            if (matches.hasNext()) {
                throw new IOException("Multiple legacy entries match " + name);
            }
        } catch (DirectoryIteratorException failure) {
            throw failure.getCause();
        }
        String canonicalName = legacy.getFileName().toString();
        if (legacy.equals(level) || !isRealDirectory(legacy) || !isRealFile(legacy.resolve("level.dat"))) {
            throw new IOException("Not a standalone, unredirected legacy save: " + legacy);
        }
        NamespacedKey key;
        try {
            key = WorldCreator.name(canonicalName).key();
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Paper cannot use the legacy name: " + canonicalName, invalid);
        }
        Path dimension = dimensionDirectory(level, key);
        if (dimension == null || !Files.notExists(dimension, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("The target dimension already exists or has an invalid key: " + key);
        }
        if (!hasRealExistingParent(dimension)) {
            throw new IOException("The target dimension has a redirected or invalid ancestor: " + dimension);
        }
        requireNoMatchingDimension(level.resolve("dimensions"), canonicalName, dimension.getFileName().toString());
        return new Identity(canonicalName, key, legacyUuid(legacy), legacyEnvironment(legacy));
    }

    private static UUID legacyUuid(Path legacy) throws IOException {
        Path uid = legacy.resolve("uid.dat");
        if (!isRealFile(uid)) {
            throw new IOException("Missing or redirected legacy uid.dat: " + uid);
        }
        try (var input = new DataInputStream(Files.newInputStream(uid, LinkOption.NOFOLLOW_LINKS))) {
            UUID uuid = new UUID(input.readLong(), input.readLong());
            if (input.read() != -1) {
                throw new IOException("Invalid legacy uid.dat length: " + uid);
            }
            return uuid;
        }
    }

    private static boolean isRealFile(Path path) throws IOException {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && path.toRealPath().equals(path);
    }

    private static World.Environment legacyEnvironment(Path legacy) throws IOException {
        String[] markers = {"region", "DIM-1", "DIM1"};
        World.Environment[] environments = {World.Environment.NORMAL, World.Environment.NETHER, World.Environment.THE_END};
        World.Environment result = null;
        for (int index = 0; index < markers.length; index++) {
            Path marker = legacy.resolve(markers[index]);
            if (Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            Path region = index == 0 ? marker : marker.resolve("region");
            if (result != null || !isRealDirectory(region)) {
                throw new IOException("Ambiguous or redirected legacy terrain layout: " + legacy);
            }
            result = environments[index];
        }
        if (result == null) {
            throw new IOException("No legacy region directory identifies the environment: " + legacy);
        }
        return result;
    }

    private static void requireNoMatchingDimension(Path dimensions, String name, String keyLeaf) throws IOException {
        if (Files.notExists(dimensions, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!isRealDirectory(dimensions)) {
            throw new IOException("Dimensions tree is not a real directory: " + dimensions);
        }
        Files.walkFileTree(dimensions, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attributes) throws IOException {
                if (!path.toRealPath().equals(path)) {
                    throw new IOException("Redirected directory in the dimensions tree: " + path);
                }
                if (dimensions.relativize(path).getNameCount() >= 2) {
                    requireDifferentName(path);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) throws IOException {
                if (attributes.isSymbolicLink() && dimensions.relativize(path).getNameCount() >= 2) {
                    requireDifferentName(path);
                }
                return FileVisitResult.CONTINUE;
            }

            private void requireDifferentName(Path path) throws IOException {
                String entry = path.getFileName().toString();
                if (entry.equalsIgnoreCase(name) || entry.equalsIgnoreCase(keyLeaf)) {
                    throw new IOException("A same-name entry already exists in the dimensions tree: " + path);
                }
            }
        });
    }

    static void removeDirectory(Path directory) throws IOException {
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attributes) throws IOException {
                if (!path.toRealPath().equals(path)) {
                    throw new IOException("Refusing to traverse a redirected world directory: " + path);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path path, IOException failure) throws IOException {
                if (failure != null) {
                    throw failure;
                }
                Files.delete(path);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
