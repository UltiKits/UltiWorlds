package com.ultikits.plugins.worlds.paper;

import com.ultikits.ultitools.UltiTools;
import com.ultikits.ultitools.utils.ItemStackUtils;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.zip.ZipInputStream;

public final class WorldsPaperProbe extends JavaPlugin {
    private static final String WORLD = "ultitest_arena";
    private static final Set<String> LEGACY_FILES = Set.of("probe_normal/level.dat", "probe_normal/uid.dat",
            "probe_normal/region/r.0.0.mca", "probe_nether/level.dat", "probe_nether/uid.dat",
            "probe_nether/DIM-1/region/r.0.0.mca");

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] arguments) {
        if (arguments.length != 1 || !List.of("storage", "console").contains(arguments[0])) {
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
            } else {
                verifyLegacyInventory();
                verifyWorldStorage();
                getLogger().info("WorldProbe storage=verified inventory=verified legacy-worlds=verified");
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

    private void verifyWorldStorage() throws ReflectiveOperationException, IOException {
        var framework = (UltiTools) getServer().getPluginManager().getPlugin("UltiTools");
        var module = framework.getPluginManager().getPluginList().stream()
                .filter(candidate -> "UltiWorlds".equals(candidate.getPluginName())).findFirst().orElseThrow();
        var serviceType = module.getClass().getClassLoader().loadClass("com.ultikits.plugins.worlds.service.WorldService");
        var service = module.getContext().getBean(serviceType);
        World world = (World) serviceType.getMethod("createWorld", String.class, World.Environment.class,
                        WorldType.class, Boolean.class, String.class)
                .invoke(service, WORLD, World.Environment.NORMAL, WorldType.FLAT, false, "77");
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
        require(Boolean.TRUE.equals(unload.invoke(service, WORLD, true)), "unload before mapped deletion");
        dispatchConsole("world delete " + WORLD);
        require(Bukkit.getWorld(WORLD) == null && Files.isDirectory(storage), "first request leaves the unloaded world intact");
        dispatchConsole("world delete " + WORLD);
        require(Bukkit.getWorld(WORLD) == null && Files.notExists(storage), "exact world directory is gone");
        require(Files.isDirectory(getServer().getLevelDirectory()), "main world directory was preserved");
        verifyLegacyWorldStorage(serviceType, service);
    }

    private void verifyLegacyWorldStorage(Class<?> serviceType, Object service) throws IOException, ReflectiveOperationException {
        Path level = getServer().getLevelDirectory().toAbsolutePath().normalize();
        Path container = level.getParent();
        try (var resource = Objects.requireNonNull(getResource("legacy-1.21.11-worlds.zip.b64"));
             var archive = new ZipInputStream(Base64.getMimeDecoder().wrap(resource))) {
            for (var entry = archive.getNextEntry(); entry != null; entry = archive.getNextEntry()) {
                require(LEGACY_FILES.contains(entry.getName()), "known legacy fixture entry");
                Path target = container.resolve(entry.getName());
                Files.createDirectories(target.getParent());
                Files.copy(archive, target);
            }
        }
        var load = serviceType.getMethod("loadWorld", String.class);
        var unload = serviceType.getMethod("unloadWorld", String.class, boolean.class);
        for (var environment : List.of(World.Environment.NORMAL, World.Environment.NETHER)) {
            String name = "probe_" + environment.name().toLowerCase(java.util.Locale.ROOT);
            Path oldDirectory = container.resolve(name);
            Path newDirectory = level.resolve("dimensions/minecraft").resolve(name);
            require(Bukkit.getWorld(name) == null && Files.notExists(newDirectory), name + " starts in the old layout only");
            UUID originalId;
            try (var uid = new DataInputStream(Files.newInputStream(oldDirectory.resolve("uid.dat")))) {
                originalId = new UUID(uid.readLong(), uid.readLong());
            }
            require(Boolean.FALSE.equals(load.invoke(service, name)), name + " is refused before its first Paper load");
            require(Files.isRegularFile(oldDirectory.resolve("level.dat")) && Files.notExists(newDirectory),
                    name + " refusal leaves both storage locations unchanged");

            World migrated = new WorldCreator(name).environment(environment).createWorld();
            verifyMigratedWorld(migrated, name, environment, originalId, newDirectory);
            require(Files.notExists(oldDirectory), name + " old sibling directory no longer exists after Paper imports it");
            require(Boolean.TRUE.equals(load.invoke(service, name)), name + " records the migrated world while it is loaded");
            require(Boolean.TRUE.equals(unload.invoke(service, name, true)), name + " unloads with save");
            require(Boolean.TRUE.equals(load.invoke(service, name)), name + " reloads from its recorded location");
            verifyMigratedWorld(Bukkit.getWorld(name), name, environment, originalId, newDirectory);
            require(Boolean.TRUE.equals(unload.invoke(service, name, true)), name + " fixture unloaded after verification");
        }
    }

    private static void verifyMigratedWorld(World world, String name, World.Environment environment, UUID originalId, Path path) {
        require(world != null && world.getEnvironment() == environment && world.getUID().equals(originalId),
                name + " preserves the environment and UUID");
        require(world.getWorldPath().toAbsolutePath().normalize().equals(path), name + " Paper reports the dimension directory");
        require(world.getBlockAt(0, 90, 0).getType() == Material.DIAMOND_BLOCK, name + " preserves the saved marker block");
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
