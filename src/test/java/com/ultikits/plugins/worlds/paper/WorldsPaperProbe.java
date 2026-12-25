package com.ultikits.plugins.worlds.paper;

import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.abstracts.AbstractConfigEntity;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.utils.ItemStackUtils;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.zip.ZipInputStream;

public final class WorldsPaperProbe extends JavaPlugin {
    private static final String WORLD = "ultitest_arena";
    private static final String LEGACY_STARTUP = "probe_normal";
    private static final String LEGACY_EXPLICIT = "probe_nether";
    private static final UUID LEGACY_NORMAL_UUID = UUID.fromString("70509d3f-ece8-4b8a-b50b-397002ff5a9b");
    private static final UUID LEGACY_NETHER_UUID = UUID.fromString("11d85e2b-afee-4ce1-9a4d-3eff026f9f64");
    private static final Set<String> LEGACY_FILES = Set.of("probe_normal/level.dat", "probe_normal/uid.dat",
            "probe_normal/region/r.0.0.mca", "probe_nether/level.dat", "probe_nether/uid.dat",
            "probe_nether/DIM-1/region/r.0.0.mca");

    @Override
    public void onLoad() {
        Path module = moduleDirectory();
        Path container = getServer().getWorldContainer().toPath();
        try (var resource = Objects.requireNonNull(getResource("legacy-1.21.11-worlds.zip.b64"));
             var archive = new ZipInputStream(Base64.getMimeDecoder().wrap(resource))) {
            require(Files.notExists(module.resolve("world-locations.properties")), "startup fixture has no location records");
            Files.createDirectories(module.resolve("config"));
            Files.writeString(module.resolve("config/worlds.yml"), "load_worlds_on_start: [" + LEGACY_STARTUP + "]\n",
                    StandardOpenOption.CREATE_NEW);
            for (var entry = archive.getNextEntry(); entry != null; entry = archive.getNextEntry()) {
                require(LEGACY_FILES.contains(entry.getName()), "known legacy fixture entry");
                Path target = container.resolve(entry.getName());
                Files.createDirectories(target.getParent());
                Files.copy(archive, target);
            }
            getLogger().info("WorldProbe staged unrecorded legacy worlds before server enable");
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot stage the legacy world startup fixtures", failure);
        }
    }

    private Path moduleDirectory() {
        var framework = Objects.requireNonNull(getServer().getPluginManager().getPlugin("UltiTools"));
        return framework.getDataFolder().toPath().resolve("pluginConfig/UltiWorlds");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] arguments) {
        if (arguments.length != 1 || !List.of("storage", "console", "startup", "arrival").contains(arguments[0])) {
            return false;
        }
        String operation = arguments[0];
        getServer().getScheduler().runTask(this, () -> runProbe(operation));
        sender.sendMessage("WorldProbe scheduled " + operation);
        return true;
    }

    private void runProbe(String operation) {
        try {
            if (operation.equals("console")) {
                for (String command : List.of("world help", "world", "world list")) {
                    getLogger().info("WorldProbe " + command);
                    dispatchConsole(command);
                }
            } else if (operation.equals("storage")) {
                verifyLegacyInventory();
                verifyWorldStorage(false);
                getLogger().info("WorldProbe storage=verified inventory=verified legacy-explicit-load=verified");
            } else if (operation.equals("arrival")) {
                verifyArrival();
                getLogger().info("WorldProbe arrival=verified");
            } else {
                verifyWorldStorage(true);
                getLogger().info("WorldProbe legacy-startup=verified");
            }
        } catch (ReflectiveOperationException | IOException | RuntimeException | AssertionError | LinkageError failure) {
            getLogger().log(Level.SEVERE, "World probe failed", failure);
        } finally {
            getLogger().info("WorldProbe done " + operation);
        }
    }

    private void dispatchConsole(String command) {
        require(getServer().getCommandMap().dispatch(getServer().getConsoleSender(), command), "dispatch " + command);
    }

    private void verifyWorldStorage(boolean startup) throws ReflectiveOperationException, IOException {
        var framework = (UltiTools) getServer().getPluginManager().getPlugin("UltiTools");
        var module = framework.getPluginManager().getPluginList().stream()
                .filter(candidate -> "UltiWorlds".equals(candidate.getPluginName())).findFirst().orElseThrow();
        var serviceType = module.getClass().getClassLoader().loadClass("com.ultikits.plugins.worlds.service.WorldService");
        var service = module.getBeanRegistry().getBean(serviceType);
        if (startup) {
            verifyLegacyWorldStorage(serviceType, service, LEGACY_STARTUP, World.Environment.NORMAL, LEGACY_NORMAL_UUID, true);
            return;
        }
        var wizardCreate = serviceType.getMethod("createWorld", String.class, World.Environment.class,
                WorldType.class, Boolean.class, String.class);
        var created = wizardCreate.invoke(service, WORLD, World.Environment.NORMAL, WorldType.FLAT, false, "77");
        require(created != null, "world creation returns a result");
        var resultType = created.getClass();
        var resultWorld = resultType.getMethod("world");
        var openedExisting = resultType.getMethod("openedExisting");
        require(Boolean.FALSE.equals(openedExisting.invoke(created)), "new save is reported as created");
        World world = (World) resultWorld.invoke(created);
        require(world != null, "create the temporary world");
        Path storage = world.getWorldPath().toAbsolutePath().normalize();
        Path dimensions = getServer().getLevelDirectory().toAbsolutePath().normalize().resolve("dimensions");
        require(storage.startsWith(dimensions) && !storage.equals(dimensions), "Paper dimension path");
        var uuid = world.getUID();
        world.getBlockAt(0, 90, 0).setType(Material.DIAMOND_BLOCK, false);

        var unload = serviceType.getMethod("unloadWorld", String.class, boolean.class);
        require(Boolean.TRUE.equals(unload.invoke(service, WORLD, true)), "unload with save");
        require(Bukkit.getWorld(WORLD) == null, "world is no longer loaded");
        require(Files.isRegularFile(storage.resolve("data/paper/metadata.dat")), "persisted Paper metadata");
        require(Files.isRegularFile(storage.resolve("region/r.0.0.mca")), "persisted chunk data");

        require(Boolean.TRUE.equals(serviceType.getMethod("loadWorld", String.class).invoke(service, "ULTITEST_ARENA")),
                "load the recorded name in a different case");
        World reloaded = Bukkit.getWorld(WORLD);
        require(reloaded != null && uuid.equals(reloaded.getUID()), "reloaded world UUID");
        require(reloaded.getBlockAt(0, 90, 0).getType() == Material.DIAMOND_BLOCK, "reloaded block data");
        var config = (AbstractConfigEntity) serviceType.getMethod("getConfig").invoke(service);
        config.getClass().getMethod("setLoadWorldsOnStart", List.class).invoke(config, List.of(LEGACY_STARTUP, WORLD));
        config.saveOperatorChange("load_worlds_on_start");
        var settingsType = module.getClass().getClassLoader().loadClass("com.ultikits.plugins.worlds.entity.WorldSettings");
        var settings = (DataOperator<?>) module.getClass().getMethod("getDataOperator", Class.class).invoke(module, settingsType);
        require(settings.query().where("world_name").eq(WORLD).first() != null, "managed world has a settings row");
        Path index = moduleDirectory().resolve("world-locations.properties");
        String originalIndex = Files.readString(index);
        require(originalIndex.contains(WORLD + ".name="), "managed world has a location record");

        Path marker = storage.resolve("world-probe.marker");
        byte[] original = {19, 21, 26};
        Files.write(marker, original, StandardOpenOption.CREATE_NEW);
        reloaded.getBlockAt(0, 90, 0).setType(Material.EMERALD_BLOCK, false);
        dispatchConsole("world delete " + WORLD);
        require(Bukkit.getWorld(WORLD) == reloaded, "first request does not unload the world");
        dispatchConsole("world delete " + WORLD);
        require(Bukkit.getWorld(WORLD) == null && Files.isDirectory(storage), "confirmed removal unloads and keeps the directory");
        require(Arrays.equals(Files.readAllBytes(marker), original), "non-Paper save bytes are unchanged");
        require(settings.query().where("world_name").eq(WORLD).first() == null, "world settings row removed");
        require(Files.readString(index).equals(originalIndex), "world location record retained unchanged");
        var startupConfig = YamlConfiguration.loadConfiguration(moduleDirectory().resolve("config/worlds.yml").toFile());
        require(startupConfig.getStringList("load_worlds_on_start").equals(List.of(LEGACY_STARTUP)), "world removed from persisted startup list only");
        require(Files.isDirectory(getServer().getLevelDirectory()), "main world directory was preserved");

        require(Boolean.TRUE.equals(serviceType.getMethod("loadWorld", String.class).invoke(service, WORLD)),
                "UltiWorlds reloads the retained save");
        World reopened = Bukkit.getWorld(WORLD);
        require(reopened != null && uuid.equals(reopened.getUID()), "retained save opens with its original UUID");
        require(reopened.getEnvironment() == World.Environment.NORMAL, "retained save opens in its original environment");
        require(storage.equals(reopened.getWorldPath().toAbsolutePath().normalize()), "reopened the exact retained path");
        require(reopened.getBlockAt(0, 90, 0).getType() == Material.EMERALD_BLOCK, "confirmed removal saved the last block change");
        require(settings.query().where("world_name").eq(WORLD).first() != null, "reload recreates the settings row");
        long savedSeed = reopened.getSeed();
        require(Bukkit.unloadWorld(reopened, true), "unload the reopened save");
        getLogger().info("WorldProbe reloaded retained save from " + storage);
        var existing = wizardCreate.invoke(service, WORLD, World.Environment.NORMAL, WorldType.NORMAL, true,
                Long.toString(savedSeed + 1));
        require(existing != null && Boolean.TRUE.equals(openedExisting.invoke(existing)), "wizard reports the existing save");
        World opened = (World) resultWorld.invoke(existing);
        require(opened != null && uuid.equals(opened.getUID()) && savedSeed == opened.getSeed(),
                "wizard opens the original UUID and seed despite different options");
        require(opened.getBlockAt(0, 90, 0).getType() == Material.EMERALD_BLOCK, "wizard opens the original terrain");
        require(Bukkit.unloadWorld(opened, true), "unload the save reopened by the wizard");
        getLogger().info("WorldProbe wizard-open-existing=verified");
        verifyReplacementAfterManualRemoval(serviceType, service, storage, index, uuid);
        verifyLegacyWorldStorage(serviceType, service, LEGACY_EXPLICIT, World.Environment.NETHER, LEGACY_NETHER_UUID, false);
    }

    private void verifyReplacementAfterManualRemoval(Class<?> serviceType, Object service, Path storage, Path index,
                                                     UUID originalId) throws IOException, ReflectiveOperationException {
        Path backup = getServer().getLevelDirectory().resolve("world-probe-removed-save");
        Files.move(storage, backup);
        var availability = (Enum<?>) serviceType.getMethod("loadAvailability", String.class).invoke(service, WORLD);
        require(availability.name().equals("MISSING"), "manually removed save is classified as missing");
        require(Boolean.FALSE.equals(serviceType.getMethod("loadWorld", String.class).invoke(service, WORLD)),
                "UltiWorlds refuses to load the missing save");
        require(Files.notExists(storage), "load did not recreate the missing directory");

        var result = (Enum<?>) serviceType.getMethod("createWorld", String.class, World.Environment.class,
                        WorldType.class, String.class).invoke(service, WORLD, World.Environment.NORMAL, WorldType.FLAT, null);
        require(result.name().equals("CREATED"), "UltiWorlds creates a new save under the same name");
        World replacement = Bukkit.getWorld(WORLD);
        require(replacement != null && !originalId.equals(replacement.getUID()), "replacement world has a new UUID");
        require(replacement.getWorldPath().toAbsolutePath().normalize().equals(storage), "replacement uses the original path");
        String locations = Files.readString(index);
        require(locations.contains(WORLD + ".uuid=" + replacement.getUID()) && !locations.contains(originalId.toString()),
                "location record now holds the replacement UUID");
        require(Files.isRegularFile(backup.resolve("world-probe.marker")), "manually moved save is still intact");
        require(Bukkit.unloadWorld(replacement, true), "unload the replacement save");
        getLogger().info("WorldProbe recreated save with a new UUID after manual removal");
    }

    private void verifyLegacyWorldStorage(Class<?> serviceType, Object service, String name, World.Environment environment,
                                          UUID originalId, boolean startup) throws IOException, ReflectiveOperationException {
        Path level = getServer().getLevelDirectory().toAbsolutePath().normalize();
        var load = serviceType.getMethod("loadWorld", String.class);
        var unload = serviceType.getMethod("unloadWorld", String.class, boolean.class);
        Path oldDirectory = level.resolveSibling(name);
        Path newDirectory = level.resolve("dimensions/minecraft").resolve(name);
        if (!startup) {
            require(Bukkit.getWorld(name) == null && Files.isRegularFile(oldDirectory.resolve("uid.dat"))
                    && Files.notExists(newDirectory), name + " starts in the old layout only");
            require(Boolean.TRUE.equals(load.invoke(service, name)), name + " imports via the explicit module load");
        }
        verifyMigratedWorld(Bukkit.getWorld(name), name, environment, originalId, newDirectory);
        require(Files.notExists(oldDirectory), name + " old sibling directory no longer exists after Paper imports it");
        Properties locations = new Properties();
        try (var input = Files.newInputStream(moduleDirectory().resolve("world-locations.properties"))) {
            locations.load(input);
        }
        require(name.equals(locations.getProperty(name + ".name"))
                && ("minecraft:" + name).equals(locations.getProperty(name + ".key"))
                && originalId.toString().equals(locations.getProperty(name + ".uuid")),
                name + " has the original identity in its location record immediately after import");
        require(Boolean.TRUE.equals(unload.invoke(service, name, true)), name + " unloads with save");
        require(Boolean.TRUE.equals(load.invoke(service, name)), name + " reloads from its recorded location");
        verifyMigratedWorld(Bukkit.getWorld(name), name, environment, originalId, newDirectory);
        require(Boolean.TRUE.equals(unload.invoke(service, name, true)), name + " fixture unloaded after verification");
    }

    private static void verifyMigratedWorld(World world, String name, World.Environment environment, UUID originalId, Path path) {
        require(world != null && world.getEnvironment() == environment && world.getUID().equals(originalId),
                name + " preserves the environment and UUID");
        require(world.getWorldPath().toAbsolutePath().normalize().equals(path), name + " Paper reports the dimension directory");
        require(world.getBlockAt(0, 90, 0).getType() == Material.DIAMOND_BLOCK, name + " preserves the saved marker block");
    }

    /** The collision shapes, fluids and chunk loading of the real server; the unit tests can only imitate them. */
    private void verifyArrival() throws ReflectiveOperationException {
        var module = ((UltiTools) getServer().getPluginManager().getPlugin("UltiTools")).getPluginManager().getPluginList()
                .stream().filter(candidate -> "UltiWorlds".equals(candidate.getPluginName())).findFirst().orElseThrow();
        Method near = module.getClass().getClassLoader().loadClass("com.ultikits.plugins.worlds.service.SafeArrival")
                .getDeclaredMethod("near", World.class, Location.class);
        near.setAccessible(true);
        World built = new WorldCreator("probe_arrival").type(WorldType.FLAT).generateStructures(false).createWorld();
        for (Material harmless : List.of(Material.AIR, Material.WATER, Material.STONE_SLAB, Material.OAK_STAIRS,
                Material.WHITE_CARPET, Material.SNOW, Material.SHORT_GRASS)) {
            Location wanted = floor(built, harmless, Material.STONE);
            require(near.invoke(null, built, wanted) == wanted, harmless + " at the feet is kept");
        }
        for (Material floor : List.of(Material.STONE_SLAB, Material.SOUL_SAND, Material.DIRT_PATH, Material.GLASS)) {
            Location wanted = floor(built, Material.AIR, floor);
            require(near.invoke(null, built, wanted) == wanted, floor + " below is kept");
        }
        for (Material harmful : List.of(Material.LAVA, Material.FIRE, Material.CAMPFIRE, Material.CACTUS,
                Material.POWDER_SNOW, Material.STONE)) {
            requireMoved(near, built, floor(built, harmful, Material.STONE), 6, harmful + " at the feet");
        }
        requireMoved(near, built, floor(built, Material.AIR, Material.MAGMA_BLOCK), 6, "magma below");
        Location beside = floor(built, Material.AIR, Material.STONE);
        built.getBlockAt(1, 100, 0).setType(Material.LAVA, false);
        requireMoved(near, built, beside, 6, "lava beside the feet");
        for (Material shore : List.of(Material.SOUL_SAND, Material.MUD)) {
            Location wanted = floor(built, Material.AIR, shore);
            built.getBlockAt(0, 99, -1).setType(Material.LAVA, false);
            built.getBlockAt(0, 99, 0).setType(Material.LAVA, false);
            requireMoved(near, built, wanted, 6, shore + " shore of a lava lake");
        }
        Location underLeaves = floor(built, Material.AIR, Material.STONE);
        built.getBlockAt(-1, 101, -1).setType(Material.OAK_LEAVES, false);
        require(near.invoke(null, built, underLeaves) == underLeaves, "leaves at the eyes are kept");
        built.getBlockAt(-1, 101, -1).setType(Material.GLOWSTONE, false);
        requireMoved(near, built, underLeaves, 6, "glowstone at the eyes");
        built.getBlockAt(-1, 101, -1).setType(Material.AIR, false);
        Location above = floor(built, Material.AIR, Material.AIR);
        requireMoved(near, built, above, 6, "a deep fall");
        Bukkit.unloadWorld(built, false);

        for (long seed : new long[]{1002, 1003}) {
            World nether = new WorldCreator("probe_arrival_" + seed).environment(World.Environment.NETHER).seed(seed).createWorld();
            Location spawn = nether.getSpawnLocation();
            require(spawn.getBlock().getType().isOccluding(), "the spawn point of seed " + seed + " is inside solid blocks");
            requireMoved(near, nether, spawn, 28, "nether spawn of seed " + seed);
            requireMoved(near, nether, spawn, 28, "nether spawn of seed " + seed + " again");
            Bukkit.unloadWorld(nether, false);
        }
        World valley = new WorldCreator("probe_arrival_4242").environment(World.Environment.NETHER).seed(4242).createWorld();
        requireMoved(near, valley, new Location(valley, -80, 32, 960), 28, "natural soul sand shore");
        Bukkit.unloadWorld(valley, false);
        for (World.Environment environment : List.of(World.Environment.NETHER, World.Environment.NORMAL, World.Environment.THE_END)) {
            // Every place in reach is outside the border, so all nine chunks are read and every place in them is looked at.
            World closed = new WorldCreator("probe_arrival_" + environment.name().toLowerCase(Locale.ROOT))
                    .environment(environment).seed(1004).createWorld();
            closed.getWorldBorder().setCenter(100_000, 100_000);
            closed.getWorldBorder().setSize(10);
            Location wanted = new Location(closed, 1000, closed.getMinHeight() + 1.0, 1000);
            for (String when : List.of("generated on the way", "loaded")) {
                long start = System.nanoTime();
                require(near.invoke(null, closed, wanted) == null, "no place outside the border of " + closed.getName());
                logArrival("nine chunks of " + environment + ", " + when + ", without a place", start);
            }
            Bukkit.unloadWorld(closed, false);
        }
    }

    /** A platform with the wanted place in its middle, where four blocks meet. */
    private static Location floor(World world, Material feet, Material floor) {
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                boolean middle = x >= -1 && x <= 0 && z >= -1 && z <= 0;
                boolean hole = floor == Material.AIR && Math.abs(x) < 4 && Math.abs(z) < 4;
                world.getBlockAt(x, 99, z).setType(middle ? floor : hole ? Material.AIR : Material.STONE, false);
                world.getBlockAt(x, 100, z).setType(middle ? feet : Material.AIR, false);
            }
        }
        return new Location(world, 0, 100, 0, 90, 10);
    }

    private void requireMoved(Method near, World world, Location wanted, double reach, String what) throws ReflectiveOperationException {
        long start = System.nanoTime();
        Location place = (Location) near.invoke(null, world, wanted);
        logArrival(what + ", at " + (place == null ? null : place.toVector()), start);
        require(place != null && !place.equals(wanted) && place.distance(wanted) <= reach, what + " is replaced, by " + place);
        require(near.invoke(null, world, place) == place, what + " is replaced by a harmless place");
        // On soul sand or mud the feet are a little below the top of the block they stand on.
        Block room = place.clone().add(0, 0.5, 0).getBlock();
        require(room.isPassable() && room.getRelative(BlockFace.UP).isPassable(), what + " leaves room to stand");
        require(room.getRelative(BlockFace.DOWN).isSolid(), what + " leaves ground to stand on");
    }

    private void logArrival(String what, long start) {
        getLogger().info(String.format(Locale.ROOT, "WorldProbe arrival time %.1f ms: %s", (System.nanoTime() - start) / 1e6, what));
    }

    private void verifyLegacyInventory() throws IOException {
        try (var input = Objects.requireNonNull(getResource("legacy-6.3.0-inventory.b64"))) {
            ItemStack[] restored = ItemStackUtils.deserializeItems(new String(input.readAllBytes(), StandardCharsets.UTF_8).strip());
            require(restored != null && restored.length == 3 && restored[0] != null && restored[2] != null, "inventory shape");
            require(restored[1] == null, "empty slot");
            require(restored[2].getType() == Material.DIAMOND && restored[2].getAmount() == 17, "diamond count");
            ItemStack sword = restored[0];
            require(sword.getType() == Material.DIAMOND_SWORD && sword.getAmount() == 1, "sword material and count");
            require(sword.getEnchantmentLevel(Enchantment.SHARPNESS) == 3, "sharpness");
            require(Objects.equals(sword.getItemMeta().displayName(), Component.text("Legacy blade", NamedTextColor.GOLD)), "name");
            require(Objects.equals(sword.getItemMeta().lore(), List.of(Component.text("Kept lore", NamedTextColor.AQUA))), "lore");
            require(Objects.equals(sword.getData(DataComponentTypes.MAX_DAMAGE), 1777), "max-damage data component");
            require(Objects.equals(sword.getPersistentDataContainer().get(new NamespacedKey("m3worlds", "token"),
                    PersistentDataType.STRING), "kept-tag"), "persistent data");
        }
    }

    private static void require(boolean condition, String detail) {
        if (!condition) {
            throw new AssertionError(detail);
        }
    }
}
