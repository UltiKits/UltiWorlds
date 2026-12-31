package com.ultikits.plugins.worlds.service;

import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Text;
import com.ultikits.plugins.worlds.util.WorldText;
import com.ultikits.plugins.worlds.util.LegacyConfigText;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.conversation.WorldCreateConversation;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldLocations.Rejection;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.annotations.PostConstruct;
import com.ultikits.ultitools.annotations.Scheduled;
import com.ultikits.ultitools.annotations.Service;
import com.ultikits.ultitools.entities.WhereCondition;
import com.ultikits.ultitools.exceptions.DataAccessException;
import com.ultikits.ultitools.interfaces.DataOperator;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.Difficulty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Service for world management operations.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@Service
public class WorldService {
    private static final String DIMENSION_MISSING = "dimension_missing";

    public enum CreateResult { CREATED, OPENED_EXISTING, FAILED }

    public record WorldCreationResult(World world, boolean openedExisting) { }

    public enum LoadAvailability { AVAILABLE, MISSING, UNVERIFIED }
    
    @Autowired
    private Messages messages;

    @Autowired
    private UltiToolsPlugin plugin;

    @Autowired
    private WorldConfig config;

    private DataOperator<WorldSettings> dataOperator;
    
    /**
     * Read cache of each world's settings row, keyed by the world's own name. Only ever read from, and
     * replaced by the row a change wrote ({@link #changeSettings}); nothing is ever written back from it
     * (UltiKits/UltiWorlds#55).
     */
    private final Map<String, WorldSettings> settingsCache = new ConcurrentHashMap<>();
    
    // Teleport cooldowns
    private final Map<UUID, Long> tpCooldowns = new ConcurrentHashMap<>();

    /**
     * Time source for teleport cooldowns and empty worlds, in milliseconds. A field so a test can hold time
     * still: a cooldown boundary read off the real clock depends on whether it ticks between two
     * calls (UltiKits/UltiWorlds#30).
     */
    private java.util.function.LongSupplier clock = System::currentTimeMillis;

    // Empty world timer (tracks how long a world has been empty)
    private final Map<String, Long> emptyWorldTimers = new ConcurrentHashMap<>();

    /** The move {@link #movePlayersOut} is making right now, or {@code null}. Used on the server thread only. */
    private MoveOut currentMove;

    private record MoveOut(Player player, World from, World to) {
    }

    // The time limit and the deletion record both /world delete confirmations follow
    // (UltiKits/UltiWorlds#19); every deletion below voids earlier confirmations before it starts.
    private DeleteConfirmationWindow deleteConfirmationWindow = new DeleteConfirmationWindow();

    /**
     * Initialize the service with @PostConstruct.
     */
    @PostConstruct
    public void init() {
        this.dataOperator = plugin.getDataOperator(WorldSettings.class);

        // Load configured worlds on start; an entry that cannot be loaded is named, not skipped
        // silently (maintainer decision 2026-09-27: refuse and name).
        for (String worldName : config.getLoadWorldsOnStart()) {
            if (!loadWorld(worldName)) {
                plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.load_on_start_failed"),
                    Arg.string("world", String.valueOf(worldName))));
            }
        }
        warnAboutUnknownDefaultWorld();

        // Initialize settings for existing worlds
        for (World world : Bukkit.getWorlds()) {
            getOrCreateSettings(world.getName());
        }
        warnAboutRowsUnderAnotherSpelling();
    }

    /**
     * Lists each stored settings row whose name is no loaded world's name but equals one ignoring
     * letter case, with one warning per row naming the row and the world. Before
     * UltiKits/UltiWorlds#46 a command typed in another case than the world's name stored its
     * result under the typed text. Settings are now always read and written under the server's own
     * spelling, so such a row is no longer used; it is listed, never merged or deleted (maintainer
     * decision of 2026-09-29).
     */
    private void warnAboutRowsUnderAnotherSpelling() {
        List<World> loaded = Bukkit.getWorlds();
        Set<String> exact = new HashSet<>();
        for (World world : loaded) {
            exact.add(world.getName());
        }
        for (WorldSettings row : dataOperator.getAll()) {
            String rowName = row.getWorldName();
            if (rowName == null || exact.contains(rowName)) {
                continue;
            }
            for (World world : loaded) {
                if (rowName.equalsIgnoreCase(world.getName())) {
                    plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.settings_row_case_mismatch"),
                        Arg.string("row", rowName),
                        Arg.string("world", world.getName())));
                    break;
                }
            }
        }
    }

    /**
     * Names a {@code default_world} that is no loaded world, with the world players are sent to
     * instead: the server's first world. It was silent, so a typo quietly redirected every player
     * moved out of an unloaded or blocked world. Run at start and on every reload of the module.
     */
    public void warnAboutUnknownDefaultWorld() {
        String configured = config.getDefaultWorld();
        if (configured == null || Bukkit.getWorld(configured) != null || Bukkit.getWorlds().isEmpty()) {
            return;
        }
        plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.default_world_unknown"),
            Arg.string("value", configured),
            Arg.string("fallback", Bukkit.getWorlds().get(0).getName())));
    }

    /**
     * Auto-unload empty worlds: when {@code auto_unload.enabled} is true right now, unloads every
     * non-protected, {@code autoUnload}-eligible world that has been empty for
     * {@code auto_unload.unload_after} seconds; otherwise only clears the empty timers.
     * <p>
     * Timing is bound to {@code auto_unload.check_interval} (seconds) through the framework's
     * config-bound {@code @Scheduled}; the default lives only in {@link WorldConfig}. The same key is
     * the first delay, so the first check comes one full interval after the module loads. The value
     * must be 1 to 107374182 ({@code Integer.MAX_VALUE / 20}); at least 10 is recommended. An invalid
     * value refuses the module at load, and at {@code /ul reload} is not applied: the running interval
     * is kept, a WARNING names the key, and the reload is reported as partial. A changed valid value
     * applies at {@code /ul reload}, keeping the task's place in its cycle (the next check is the last
     * check plus the new interval, or the next tick if that moment has passed); a panel edit applies
     * at the next {@code /ul reload}. The binding is sync only, so the check runs on the main thread,
     * and requires {@code api-version: 630} in {@code plugin.yml}.
     * <p>
     * Before UltiKits/UltiWorlds#38 the key was read by nothing and the check ran every 60 seconds;
     * until this module declared {@code api-version: 630} a one-second counting tick applied the key
     * instead of the framework's binding.
     */
    @Scheduled(config = WorldConfig.class, periodKey = "auto_unload.check_interval", delayKey = "auto_unload.check_interval")
    public void checkAutoUnloadEmptyWorlds() {
        if (!config.isAutoUnloadEmptyWorlds()) {
            // Time spent switched off is not empty time (UltiKits/UltiWorlds#135).
            emptyWorldTimers.clear();
            return;
        }

        long now = clock.getAsLong();
        int unloadAfter = config.getEmptyWorldUnloadAfter(); // in seconds

        for (World world : Bukkit.getWorlds()) {
            String worldName = world.getName();
            WorldSettings settings = getOrCreateSettings(worldName);

            // Skip if world should not auto-unload
            if (!settings.isAutoUnload() || isDeleteProtected(worldName)) {
                resetEmptyWorldTimer(worldName);
                continue;
            }

            if (world.getPlayers().isEmpty()) {
                // Start or check timer
                Long emptyStart = emptyWorldTimers.get(worldName);
                if (emptyStart == null) {
                    emptyWorldTimers.put(worldName, now);
                } else if (now - emptyStart >= unloadAfter * 1000L) {
                    // World has been empty long enough, unload it
                    plugin.getLogger().info(
                        WorldText.plain(messages, messages.key("worlds.log.auto_unload"), Arg.string("world", worldName))
                    );
                    unloadWorld(worldName, true);
                    resetEmptyWorldTimer(worldName);
                }
            } else {
                // World has players, reset timer
                resetEmptyWorldTimer(worldName);
            }
        }
    }
    
    /** Start a fresh empty period at the next check after a visit or world load. */
    public void resetEmptyWorldTimer(String worldName) {
        emptyWorldTimers.remove(worldName);
    }

    /**
     * Get or create world settings.
     */
    public WorldSettings getOrCreateSettings(String worldName) {
        if (settingsCache.containsKey(worldName)) {
            return settingsCache.get(worldName);
        }

        WorldSettings settings = dataOperator.query()
            .where("world_name").eq(worldName)
            .first();

        if (settings == null) {
            settings = createSettings(worldName);
        }

        settingsCache.put(worldName, settings);

        // Apply difficulty if configured
        if (settings.getDifficulty() != null) {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                try {
                    world.setDifficulty(Difficulty.valueOf(settings.getDifficulty()));
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.invalid_difficulty"),
                        Arg.string("world", worldName),
                        Arg.string("value", String.valueOf(settings.getDifficulty()))));
                }
            }
        }

        return settings;
    }
    
    /**
     * Create only a missing world's row (#57). Existing rows keep their IDs because the name lookup
     * happens first. A portable, name-derived UUID lets the storage primary key arbitrate two first
     * inserts without a migration or a JVM-local lock. The exact name is retained, as in the lookup.
     * <p>
     * Relational stores throw on a duplicate ID; recover only if that ID now holds this world's row.
     * JSON silently ignores an existing ID, so read back after a successful insert too: the stored
     * winner may have settings different from the defaults we attempted to insert. A successful
     * insert with no row left to read retains the previous return-of-created-settings behavior.
     * Existing duplicates are never merged or removed, and older random-ID writers are not fenced.
     */
    private WorldSettings createSettings(String worldName) {
        WorldSettings created = WorldSettings.createDefault(worldName);
        created.setId(UUID.nameUUIDFromBytes(("UltiWorlds:world_settings:" + worldName)
            .getBytes(StandardCharsets.UTF_8)).toString());
        try {
            dataOperator.insert(created);
        } catch (DataAccessException failure) {
            WorldSettings winner;
            try {
                winner = dataOperator.getById(created.getId());
            } catch (DataAccessException readFailure) {
                // A failed read cannot establish that the insert lost a creation race.
                throw failure;
            }
            if (winner != null && worldName.equals(winner.getWorldName())) {
                return winner;
            }
            throw failure;
        }
        WorldSettings stored = dataOperator.getById(created.getId());
        return stored != null && worldName.equals(stored.getWorldName()) ? stored : created;
    }

    /**
     * At most this many read-and-write attempts for one settings change before it gives up as contended
     * (UltiKits/UltiWorlds#55).
     */
    static final int MAX_WRITE_ATTEMPTS = 3;

    /**
     * Change one world's stored settings so that the change can never revert a change another server
     * sharing the database made to the same row (UltiKits/UltiWorlds#55; maintainer decision of
     * 2026-10-06 00:04 -- the pattern UltiEconomy's balances and UltiTrade#54 follow).
     * <p>
     * The row is read from the database -- never from the read cache -- {@code change} is applied to it,
     * and it is written with {@code DataOperator#updateIf} conditioned on the values it was read with
     * ({@link #valuesAsRead}). {@code updateIf} writes every column, so the condition is what makes the
     * write change only what {@code change} changed: if another writer changed the row after the read,
     * nothing is written, the row is read again and {@code change} applied to the new values, at most
     * {@link #MAX_WRITE_ATTEMPTS} times. {@code change} therefore runs once per attempt, on a freshly
     * read row, and must set values from its own inputs or from the row it is given -- never from
     * another copy.
     * <p>
     * After a write the read cache holds the row as written, so this server's running checks also see
     * the other servers' changes that write was built on. The read cache is not otherwise refreshed from
     * the database: a change made on another server reaches this server's checks when this server next
     * changes any setting of that world, or after a restart.
     * <p>
     * Failures keep the behaviour of UltiKits/UltiWorlds#51: when no stored row exists any more (deleted
     * by another server or by hand), when every attempt lost to another writer, or when the entity's
     * fields cannot be read, {@code log.settings_update_failed} is logged, nothing is written, and the
     * change is kept in this server's memory only. Any other storage failure propagates, as before.
     *
     * @param worldName the world's own name ({@code World#getName()}), the key its settings are stored under
     * @param change    sets the fields this change is about on the row it is given
     * @return the settings this server now holds for the world
     */
    public WorldSettings changeSettings(String worldName, Consumer<WorldSettings> change) {
        // As every command did before it changed a setting: a world this server never read settings for
        // gets its row now.
        WorldSettings held = getOrCreateSettings(worldName);
        WorldSettings attempted = null;
        for (int attempt = 1; attempt <= MAX_WRITE_ATTEMPTS; attempt++) {
            WorldSettings row = readStoredRow(worldName);
            if (row == null) {
                change.accept(held);
                plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.settings_update_failed")));
                return held;
            }
            WhereCondition[] asRead = valuesAsRead(row);
            change.accept(row);
            try {
                if (dataOperator.updateIf(row, asRead)) {
                    settingsCache.put(worldName, row);
                    return row;
                }
            } catch (DataAccessException e) {
                // updateIf wraps the entity-field reflection failure as its cause; any other data
                // failure was never caught here and is not.
                if (!(e.getCause() instanceof IllegalAccessException)) {
                    throw e;
                }
                plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.settings_update_failed")), e.getCause());
                settingsCache.put(worldName, row);
                return row;
            }
            attempted = row;
        }
        plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.settings_update_failed")));
        settingsCache.put(worldName, attempted);
        return attempted;
    }

    /** The world's settings row as it is now in the database, or {@code null}. */
    private WorldSettings readStoredRow(String worldName) {
        return dataOperator.query()
            .where("world_name").eq(worldName)
            .first();
    }

    /**
     * One condition per stored column, holding the value {@code row} was read with -- the
     * compare-and-set of {@link #changeSettings}. The values are the field values themselves, bound
     * exactly as the framework binds them when it writes the row, so a column compares equal to the
     * value it was read as.
     * <p>
     * A column read as {@code null} ({@code difficulty} and {@code post_teleport_commands} of a world
     * that never had them set) is compared too, with a {@code null} value: {@code updateIf} reads a
     * {@code null} expected value as {@code IS NULL} on SQLite and MySQL, and as an absent or
     * {@code null} field on JSON. A value another server writes into such a column between this
     * change's read and its write therefore makes the write miss, and the change is read again and
     * re-applied on top of it, as for any other column (maintainer decision of 2026-10-06).
     * <p>
     * Two kinds of column are left out, each documented:
     * <ul>
     *   <li>{@code spawn_yaw} and {@code spawn_pitch}: declared {@code FLOAT}, which MySQL stores in
     *       single precision and compares with a bound value in double precision, so most values read
     *       back would never compare equal and every change would give up as contended. They are only
     *       ever written together with {@code spawn_x}, {@code spawn_y} and {@code spawn_z}, which are
     *       compared.</li>
     *   <li>{@code id}, which {@code updateIf} matches itself.</li>
     * </ul>
     */
    static WhereCondition[] valuesAsRead(WorldSettings row) {
        List<WhereCondition> conditions = new ArrayList<>();
        addCondition(conditions, "world_name", row.getWorldName());
        addCondition(conditions, "display_name", row.getDisplayName());
        addCondition(conditions, "description", row.getDescription());
        addCondition(conditions, "icon", row.getIcon());
        addCondition(conditions, "pvp_enabled", row.isPvpEnabled());
        addCondition(conditions, "monsters_enabled", row.isMonstersEnabled());
        addCondition(conditions, "animals_enabled", row.isAnimalsEnabled());
        addCondition(conditions, "weather_enabled", row.isWeatherEnabled());
        addCondition(conditions, "difficulty", row.getDifficulty());
        addCondition(conditions, "post_teleport_commands", row.getPostTeleportCommands());
        addCondition(conditions, "hidden", row.isHidden());
        addCondition(conditions, "locked", row.isLocked());
        addCondition(conditions, "blocked", row.isBlocked());
        addCondition(conditions, "auto_unload", row.isAutoUnload());
        addCondition(conditions, "protect_break", row.isProtectBreak());
        addCondition(conditions, "protect_place", row.isProtectPlace());
        addCondition(conditions, "protect_interact", row.isProtectInteract());
        addCondition(conditions, "protect_explosion", row.isProtectExplosion());
        addCondition(conditions, "spawn_x", row.getSpawnX());
        addCondition(conditions, "spawn_y", row.getSpawnY());
        addCondition(conditions, "spawn_z", row.getSpawnZ());
        addCondition(conditions, "created_at", row.getCreatedAt());
        return conditions.toArray(new WhereCondition[0]);
    }

    private static void addCondition(List<WhereCondition> conditions, String column, Object value) {
        conditions.add(WhereCondition.builder().column(column).value(value).build());
    }
    
    /**
     * Get all worlds.
     */
    public List<World> getAllWorlds() {
        return new ArrayList<>(Bukkit.getWorlds());
    }
    
    /**
     * Get all visible worlds.
     */
    public List<World> getVisibleWorlds() {
        List<World> visible = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            WorldSettings settings = getOrCreateSettings(world.getName());
            if (!settings.isHidden()) {
                visible.add(world);
            }
        }
        return visible;
    }
    
    /**
     * Check if player can enter world.
     */
    public boolean canEnterWorld(Player player, String worldName) {
        WorldSettings settings = getOrCreateSettings(worldName);
        
        // Check if blocked
        if (settings.isBlocked() && !player.hasPermission("ultiworlds.bypass.blocked")) {
            return false;
        }
        
        // Check if locked
        if (settings.isLocked() && !player.hasPermission("ultiworlds.bypass.locked")) {
            return false;
        }
        
        // Check permission
        if (config.isPermissionPerWorld() && 
            !player.hasPermission("ultiworlds.world." + worldName) &&
            !player.hasPermission("ultiworlds.world.*")) {
            return false;
        }
        
        return true;
    }
    
    /**
     * Teleport player to world.
     */
    public boolean teleportToWorld(Player player, String typedName) {
        World world = Bukkit.getWorld(typedName);
        if (world == null) {
            messages.send(player, messages.key("worlds.error.world_not_found"), Arg.string("world", typedName));
            return false;
        }

        // The server's own spelling: Bukkit#getWorld ignores case, but settings are keyed by
        // World#getName(), so a name typed in another case must not look up (or create) a row
        // under the typed text, where a blocked or locked world would read as open.
        String worldName = world.getName();
        WorldSettings settings = getOrCreateSettings(worldName);

        if (!checkTeleportPermissions(player, worldName, settings)) {
            return false;
        }

        Component displayName = LegacyConfigText.displayName(settings, worldName);
        Location destination = resolveDestination(player, world, settings);
        if (destination == null) {
            messages.send(player, messages.key("worlds.error.no_safe_place"), Arg.component("world", displayName));
            return false;
        }
        // Another plugin can cancel the teleport (UltiKits/UltiWorlds#140).
        if (!player.teleport(destination)) {
            messages.send(player, messages.key("worlds.error.teleport_failed"), Arg.component("world", displayName));
            return false;
        }
        setTpCooldown(player.getUniqueId());

        messages.send(player, messages.key("worlds.success.teleported"), Arg.component("world", displayName));

        sendDescription(player, displayName, settings);
        executePostTeleportCommands(player.getName(), worldName, settings);

        return true;
    }

    private boolean checkTeleportPermissions(Player player, String worldName, WorldSettings settings) {
        if (settings.isBlocked() && !player.hasPermission("ultiworlds.bypass.blocked")) {
            messages.send(player, messages.key("worlds.error.world_blocked"));
            return false;
        }
        if (settings.isLocked() && !player.hasPermission("ultiworlds.bypass.locked")) {
            messages.send(player, messages.key("worlds.error.world_locked"));
            return false;
        }
        if (config.isPermissionPerWorld()
                && !player.hasPermission("ultiworlds.world." + worldName)
                && !player.hasPermission("ultiworlds.world.*")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return false;
        }
        if (!canTeleport(player.getUniqueId())) {
            int remaining = getRemainingCooldown(player.getUniqueId());
            messages.send(player, messages.key("worlds.error.cooldown"), Arg.string("time", String.valueOf(remaining)));
            return false;
        }
        return true;
    }

    private Location resolveDestination(Player player, World world, WorldSettings settings) {
        if (config.isUseSpawnLocation() && settings.hasStoredSpawn()) {
            return new Location(world,
                settings.getSpawnX(), settings.getSpawnY(), settings.getSpawnZ(),
                settings.getSpawnYaw(), settings.getSpawnPitch());
        }
        return arrivalAtSpawn(player, world);
    }

    /**
     * Where a player arrives who is sent to a world's own spawn point: the point itself, or the nearest safe place if
     * a player would be hurt there (UltiKits/UltiWorlds#158). Players in creative or spectator mode always get the point.
     *
     * @return the place, or {@code null} if a player would be hurt and there is no safe place nearby
     */
    public Location arrivalAtSpawn(Player player, World world) {
        Location spawn = world.getSpawnLocation();
        return canBeHurt(player) ? SafeArrival.near(world, spawn) : spawn;
    }

    private static boolean canBeHurt(Player player) {
        return player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR;
    }

    private void sendDescription(Player player, Component displayName, WorldSettings settings) {
        if (!config.isShowDescriptionOnTeleport()) {
            return;
        }
        for (String line : WorldSettings.descriptionLines(settings.getDescription())) {
            // The name is inserted as a component, so its colours end with it.
            player.sendMessage(LegacyConfigText.text(line.replace("{player}", player.getName()))
                    .replaceText(replace -> replace.matchLiteral("{world}").replacement(displayName)));
        }
    }

    private void executePostTeleportCommands(String playerName, String worldName, WorldSettings settings) {
        String commands = settings.getPostTeleportCommands();
        if (commands == null || commands.isEmpty()) {
            return;
        }
        for (String cmd : commands.split("\\n")) {
            String parsed = cmd.trim()
                .replace("{player}", playerName)
                .replace("{world}", worldName);
            if (!parsed.isEmpty()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
            }
        }
    }
    
    /**
     * Create a new world with all options or reopen a verified save.
     */
    public WorldCreationResult createWorld(String name, World.Environment environment, WorldType type,
                                           Boolean generateStructures, String seed) {
        if (!isNewWorldName(name)) {
            return null;
        }

        WorldCreator creator = new WorldCreator(name);
        CreateResult mode = creationMode(creator, environment);
        if (mode == CreateResult.FAILED) {
            return null;
        }
        creator.environment(environment);
        creator.type(type);
        
        if (generateStructures != null) {
            creator.generateStructures(generateStructures);
        }
        
        if (seed != null && !seed.isEmpty()) {
            try {
                creator.seed(Long.parseLong(seed));
            } catch (NumberFormatException e) {
                // Use string hash as seed
                creator.seed(seed.hashCode());
            }
        }
        
        World world = createInPaper(creator);
        if (world != null) {
            rememberWorld(world);
            getOrCreateSettings(world.getName());
            return new WorldCreationResult(world, mode == CreateResult.OPENED_EXISTING);
        }
        return null;
    }
    
    /**
     * Create a new world.
     */
    public CreateResult createWorld(String name, World.Environment environment, WorldType type, String generator) {
        if (!isNewWorldName(name)) {
            return CreateResult.FAILED;
        }

        WorldCreator creator = new WorldCreator(name);
        CreateResult result = creationMode(creator, environment);
        if (result == CreateResult.FAILED) {
            return result;
        }
        creator.environment(environment);
        creator.type(type);
        
        if (generator != null && !generator.isEmpty()) {
            creator.generator(generator);
        }
        
        World world = createInPaper(creator);
        if (world != null) {
            rememberWorld(world);
            getOrCreateSettings(world.getName());
            return result;
        }
        return CreateResult.FAILED;
    }

    private boolean isNewWorldName(String name) {
        if (!WorldCreateConversation.WORLD_NAME_PATTERN.matcher(name).matches()) {
            logStorageFailure("create_failed", name, new Rejection("invalid_name"));
            return false;
        }
        if (Bukkit.getWorld(name) != null) {
            logStorageFailure("create_failed", name, new Rejection("already_loaded"));
            return false;
        }
        return true;
    }

    /** The world Paper created, or {@code null} after logging why there is none. */
    private World createInPaper(WorldCreator creator) {
        RuntimeException cause = null;
        try {
            World world = creator.createWorld();
            if (world != null) {
                return world;
            }
        } catch (RuntimeException failure) {
            cause = failure;
        }
        logStorageFailure("create_failed", creator.name(),
                new Rejection(cause == null ? "paper_create_refused" : "paper_create_failed", cause));
        return null;
    }

    private CreateResult creationMode(WorldCreator creator, World.Environment environment) {
        try {
            Path level = levelDirectory();
            Path dimension = WorldLocations.dimensionDirectory(level, creator.key());
            if (dimension == null || Bukkit.getWorld(creator.key()) != null) {
                throw new Rejection("target_conflict", Arg.string("key", String.valueOf(creator.key())));
            }
            if (WorldLocations.hasLegacyEntry(level.getParent(), creator.name(), null)) {
                throw new Rejection("sibling_exists", Arg.string("path", level.getParent().toString()));
            }
            WorldLocations locations = worldLocations();
            WorldLocations.Identity recorded = locations == null ? null : locations.lookup(creator.name());
            if (recorded != null) {
                Rejection problem = dimensionProblem(recorded, level);
                if (problem == null) {
                    if (!creator.key().equals(recorded.key())) {
                        throw new Rejection("dimension_identity_mismatch", Arg.string("key", recorded.key().toString()));
                    }
                    if (recorded.environment() != environment) {
                        throw new Rejection("other_environment", Arg.string("environment", recorded.environment().name()));
                    }
                    return CreateResult.OPENED_EXISTING;
                }
                if (!DIMENSION_MISSING.equals(problem.reason)) {
                    throw problem;
                }
            }
            if (!Files.notExists(dimension, LinkOption.NOFOLLOW_LINKS)) {
                throw new Rejection("target_conflict", Arg.string("key", creator.key().toString()));
            }
            if (!WorldLocations.hasRealExistingParent(dimension)) {
                throw new Rejection("target_ancestor_unverified", Arg.string("path", dimension.toString()));
            }
            return CreateResult.CREATED;
        } catch (IOException failure) {
            logStorageFailure("create_failed", creator.name(), failure);
            return CreateResult.FAILED;
        }
    }

    /**
     * Load a verified dimension or ask Paper to import a verified legacy save.
     */
    public boolean loadWorld(String name) {
        if (!isFilesystemSafeWorldName(name)) {
            return false;
        }
        World loaded = Bukkit.getWorld(name);
        if (loaded != null) {
            rememberWorld(loaded);
            return true;
        }
        try {
            WorldLocations locations = worldLocations();
            if (locations == null) {
                return false;
            }
            WorldLocations.Identity identity = locations.lookup(name);
            World world;
            if (identity == null) {
                Path level = levelDirectory();
                WorldLocations.Identity legacy = legacyIdentityForLoad(level, name);
                if (legacy == null) {
                    return false;
                }
                try {
                    world = loadVerifiedWorld(legacy, WorldLocations.dimensionDirectory(level, legacy.key()));
                } catch (RuntimeException failure) {
                    throw new Rejection("paper_import_failed", failure);
                }
                if (world != null) {
                    try {
                        locations.remember(world);
                    } catch (IOException failure) {
                        unloadUnverifiedWorld(world);
                        logLocationFailure(legacy.name(), failure);
                        return false;
                    }
                }
            } else {
                world = loadRecordedWorld(requireAvailableDimension(identity));
                if (world != null) {
                    rememberWorld(world);
                }
            }
            if (world == null) {
                return false;
            }
            getOrCreateSettings(world.getName());
            return true;
        } catch (IOException failure) {
            logStorageFailure("load_failed", name, failure);
            return false;
        }
    }

    public LoadAvailability loadAvailability(String name) {
        if (!isFilesystemSafeWorldName(name)) {
            return LoadAvailability.UNVERIFIED;
        }
        WorldLocations locations = worldLocations();
        if (locations == null) {
            return LoadAvailability.UNVERIFIED;
        }
        try {
            WorldLocations.Identity identity = locations.lookup(name);
            if (identity == null) {
                return legacyIdentityForLoad(levelDirectory(), name) != null ? LoadAvailability.AVAILABLE : LoadAvailability.UNVERIFIED;
            }
            requireAvailableDimension(identity);
            return LoadAvailability.AVAILABLE;
        } catch (IOException failure) {
            logStorageFailure("load_failed", name, failure);
            return failure instanceof Rejection rejection && DIMENSION_MISSING.equals(rejection.reason)
                    ? LoadAvailability.MISSING : LoadAvailability.UNVERIFIED;
        }
    }

    private WorldLocations.Identity legacyIdentityForLoad(Path level, String name) throws IOException {
        WorldLocations.Identity identity = WorldLocations.legacyIdentity(level, name);
        if (identity == null) {
            plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.storage.no_record_or_legacy"),
                    Arg.string("world", name)));
        }
        return identity;
    }

    public boolean hasRecordedWorld(String name) {
        try {
            if (recordedWorld(name) != null) {
                return true;
            }
            refuseDeletion(name, "no_record");
        } catch (IOException failure) {
            logDeletionFailure(name, failure);
        }
        return false;
    }

    public List<String> recordedWorldNames() {
        WorldLocations locations = worldLocations();
        if (locations == null) {
            return List.of();
        }
        try {
            List<String> names = new ArrayList<>();
            for (WorldLocations.Identity identity : locations.identities()) {
                try {
                    if (dimensionProblem(identity, levelDirectory()) == null) {
                        names.add(identity.name());
                    }
                } catch (IOException failure) {
                    logLocationFailure(identity.name(), failure);
                }
            }
            return names;
        } catch (IOException failure) {
            logLocationFailure("world locations", failure);
            return List.of();
        }
    }

    /**
     * The server's spelling of a world players can still get into: a loaded one, or an unloaded one with a verified
     * save and stored settings. {@code /world delete} keeps the location record but removes the settings.
     *
     * @return the name, or {@code null} when there is no such world
     */
    public String availableWorld(String name) {
        World loaded = Bukkit.getWorld(name);
        if (loaded != null) {
            return loaded.getName();
        }
        return recordedWorldNames().stream()
                .filter(recorded -> recorded.equalsIgnoreCase(name) && readStoredRow(recorded) != null)
                .findFirst().orElse(null);
    }

    private WorldLocations.Identity recordedWorld(String name) throws IOException {
        if (!isFilesystemSafeWorldName(name)) {
            return null;
        }
        WorldLocations locations = worldLocations();
        WorldLocations.Identity identity = locations == null ? null : locations.lookup(name);
        return identity == null ? null : requireAvailableDimension(identity);
    }

    private Rejection dimensionProblem(WorldLocations.Identity identity, Path level) throws IOException {
        if (!isFilesystemSafeWorldName(identity.name())) {
            return new Rejection("unsupported_record");
        }
        Path directory = WorldLocations.dimensionDirectory(level, identity.key());
        if (directory != null && Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)
                && WorldLocations.hasRealExistingParent(directory)) {
            return new Rejection(DIMENSION_MISSING, Arg.string("path", directory.toString()));
        }
        if (!WorldLocations.isRealDirectory(directory)) {
            return new Rejection("dimension_unverified", Arg.string("path", String.valueOf(directory)));
        }
        if (identity.environment() == World.Environment.CUSTOM) {
            return new Rejection("unsupported_record");
        }
        if (WorldLocations.hasLegacyEntry(level.getParent(), identity.name(), directory)) {
            return new Rejection("layout_conflict");
        }
        if (!WorldLocations.matchesPaperUuid(directory, identity.uuid()) || identity.creator() == null) {
            return new Rejection("dimension_identity_mismatch", Arg.string("key", identity.key().toString()));
        }
        return null;
    }

    private WorldLocations.Identity requireAvailableDimension(WorldLocations.Identity identity) throws IOException {
        Rejection problem = dimensionProblem(identity, levelDirectory());
        if (problem != null) {
            throw problem;
        }
        return identity;
    }

    private World loadRecordedWorld(WorldLocations.Identity identity) {
        return loadVerifiedWorld(identity, null);
    }

    private World loadVerifiedWorld(WorldLocations.Identity identity, Path importedDirectory) {
        if (identity == null || Bukkit.getWorld(identity.key()) != null || Bukkit.getWorld(identity.name()) != null) {
            return null;
        }
        WorldCreator creator = identity.creator();
        World world = creator == null ? null : creator.createWorld();
        if (world != null && (!identity.matches(world) || (importedDirectory != null
                && (!importedDirectory.equals(world.getWorldFolder().toPath().toAbsolutePath().normalize())
                || !WorldLocations.isRealDirectory(importedDirectory))))) {
            plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.storage.paper_world_mismatch"),
                    Arg.string("world", identity.name())));
            unloadUnverifiedWorld(world);
            return null;
        }
        return world;
    }

    private void unloadUnverifiedWorld(World world) {
        if (!Bukkit.unloadWorld(world, false)) {
            plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.storage.paper_unload_refused"),
                    Arg.string("world", world.getName())));
        }
    }

    private WorldLocations worldLocations() {
        String moduleDirectory = plugin.getResourceFolderPath();
        return moduleDirectory == null ? null : new WorldLocations(Path.of(moduleDirectory, "world-locations.properties"));
    }

    private void rememberWorld(World world) {
        WorldLocations locations = worldLocations();
        if (locations != null) {
            try {
                locations.remember(world);
            } catch (IOException failure) {
                logLocationFailure(world.getName(), failure);
            }
        }
    }

    private void logLocationFailure(String worldName, IOException failure) {
        logStorageFailure("record_failed", worldName, failure);
    }

    /** Logs an error that ended a creation outside {@code createWorld}, such as one while saving settings. */
    public void logCreationError(String worldName, RuntimeException failure) {
        plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.create_unfinished"),
                Arg.string("world", worldName)), failure);
    }

    private void logStorageFailure(String operation, String worldName, IOException failure) {
        Arg reason = failure instanceof Rejection rejection ? storageReason(rejection.reason, rejection.details)
                : storageReason("io_failed");
        plugin.getLogger().warn(failure, WorldText.plain(messages, messages.key("worlds.log.storage." + operation),
                Arg.string("world", worldName), reason));
    }

    private Arg storageReason(String reason, Arg... details) {
        return Arg.text("reason", Text.of(messages.key("worlds.log.storage.reason." + reason), details));
    }

    private static Path levelDirectory() {
        return Bukkit.getServer().getLevelDirectory().toAbsolutePath().normalize();
    }

    /**
     * Moves every player out of a world, to the spawn point of the default world or the nearest safe place around it.
     * This module's own teleport check lets these moves pass (UltiKits/UltiWorlds#148); another plugin can still stop
     * them.
     *
     * @param arrived     sent to each player who has left the world
     * @param playersLeft receives a line with the number of players still inside, if there are any
     * @return whether nobody is left inside
     */
    public boolean movePlayersOut(World world, Text arrived, Consumer<Text> playersLeft) {
        World defaultWorld = Bukkit.getWorld(config.getDefaultWorld());
        if (defaultWorld == null) {
            defaultWorld = Bukkit.getWorlds().get(0);
        }
        int left = 0;
        Location spawn = defaultWorld.getSpawnLocation();
        Location safePlace = null;
        for (Player player : world.getPlayers()) {
            Location destination = spawn;
            if (canBeHurt(player)) {
                if (safePlace == null) {
                    // These players have to leave: without a safe place they still go to the spawn point.
                    safePlace = Objects.requireNonNullElse(SafeArrival.near(defaultWorld, spawn), spawn);
                }
                destination = safePlace;
            }
            currentMove = new MoveOut(player, world, defaultWorld);
            try {
                player.teleport(destination);
            } finally {
                currentMove = null;
            }
            // Where the player is now, not what teleport returned: another plugin can also redirect the move.
            if (world.equals(player.getWorld())) {
                left++;
            } else {
                messages.send(player, arrived);
            }
        }
        if (left > 0) {
            playersLeft.accept(Text.of(left == 1
                    ? messages.key("worlds.error.players_left_one") : messages.key("worlds.error.players_left"),
                    Arg.string("count", String.valueOf(left)), Arg.string("world", world.getName())));
        }
        return left == 0;
    }

    /**
     * Whether this teleport is the move {@link #movePlayersOut} is making right now. Answers
     * {@code true} at most once for each move, so no other teleport can use its exemption.
     */
    public boolean claimMoveOut(Player player, World from, World to) {
        if (!new MoveOut(player, from, to).equals(currentMove)) {
            return false;
        }
        currentMove = null;
        return true;
    }

    /**
     * Unload a world.
     *
     */
    public boolean unloadWorld(String name, boolean save) {
        return unloadWorld(name, save, line -> { });
    }

    /**
     * Unload a world. {@code playersLeft} is as in {@link #movePlayersOut}.
     */
    public boolean unloadWorld(String name, boolean save, Consumer<Text> playersLeft) {
        World world = Bukkit.getWorld(name);
        if (world == null) {
            return false;
        }

        rememberWorld(world);
        return moveOutForUnload(world, playersLeft) && Bukkit.unloadWorld(world, save);
    }

    private boolean moveOutForUnload(World world, Consumer<Text> playersLeft) {
        return movePlayersOut(world, Text.of(messages.key("worlds.success.world_unloading_tp")), playersLeft);
    }
    
    /**
     * Save, unload and remove the world from this module's management, leaving its save in place.
     */
    public Optional<Text> deleteWorld(String name) {
        return deleteWorld(name, line -> { });
    }

    /** {@link #deleteWorld(String)}; {@code playersLeft} is as in {@link #movePlayersOut}. */
    public Optional<Text> deleteWorld(String name, Consumer<Text> playersLeft) {
        if (!isFilesystemSafeWorldName(name)) {
            return refuseDeletion(name, "invalid_name");
        }
        if (isDeleteProtected(name)) {
            plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.delete.refused_protected"), Arg.string("world", name)));
            return Optional.empty();
        }
        deleteConfirmationWindow.invalidate(name);

        World world = Bukkit.getWorld(name);
        try {
            if (world == null) {
                world = loadRecordedWorld(recordedWorld(name));
            }
            if (world == null) {
                return refuseDeletion(name, "no_verified_world");
            }
            String canonicalName = world.getName();
            Path directory = world.getWorldFolder().toPath().toAbsolutePath().normalize();
            NamespacedKey key = world.getKey();
            if (isDeleteProtected(canonicalName) || levelDirectory().equals(directory)
                    || NamespacedKey.minecraft("overworld").equals(key) || NamespacedKey.minecraft("the_nether").equals(key)
                    || NamespacedKey.minecraft("the_end").equals(key)) {
                return refuseDeletion(canonicalName, "canonical_name_protected");
            }
            if (!moveOutForUnload(world, playersLeft)) {
                return refuseDeletion(canonicalName, "players_left");
            }
            if (!Bukkit.unloadWorld(world, true)) {
                return refuseDeletion(canonicalName, "unload_refused");
            }
            return finishRemovingWorld(canonicalName, directory);
        } catch (IOException failure) {
            logDeletionFailure(name, failure);
            return Optional.empty();
        }
    }

    private Optional<Text> finishRemovingWorld(String name, Path directory) {
        Arg world = Arg.string("world", name);
        Arg path = Arg.string("path", directory.toString());
        try {
            removeFromStartupWorlds(name);
        } catch (IOException failure) {
            plugin.getLogger().warn(failure, WorldText.plain(messages, messages.key("worlds.log.delete.startup_cleanup_failed"), world, path));
            return Optional.empty();
        }
        try {
            dataOperator.query().where("world_name").eq(name).delete();
            settingsCache.remove(name);
        } catch (DataAccessException failure) {
            plugin.getLogger().warn(failure, WorldText.plain(messages, messages.key("worlds.log.delete.settings_cleanup_failed"), world, path));
            return Optional.empty();
        }
        var message = messages.key("worlds.world.delete.success");
        plugin.getLogger().info(WorldText.plain(messages, message, world, path));
        return Optional.of(Text.of(message, world, path));
    }

    private void removeFromStartupWorlds(String name) throws IOException {
        List<String> previous = config.getLoadWorldsOnStart();
        List<String> remaining = previous.stream().filter(entry -> !name.equalsIgnoreCase(entry)).toList();
        if (remaining.size() == previous.size()) {
            return;
        }
        config.setLoadWorldsOnStart(remaining);
        try {
            config.saveOperatorChange("load_worlds_on_start");
        } catch (IOException failure) {
            config.setLoadWorldsOnStart(previous);
            throw failure;
        }
    }

    private Optional<Text> refuseDeletion(String name, String reason, Arg... details) {
        plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.delete.refused"),
                Arg.string("world", String.valueOf(name)), storageReason(reason, details)));
        return Optional.empty();
    }

    private void logDeletionFailure(String name, IOException failure) {
        logStorageFailure("delete_failed", name, failure);
    }

    /**
     * Whether {@code name} names a world this module refuses to delete or auto-unload: the configured
     * {@code default_world}, or any entry of {@code protected_worlds}, whose own declared comment
     * reads "Worlds that cannot be auto-unloaded or deleted".
     *
     * <p>The comparison is case-insensitive, which is deliberately wider than the exact
     * {@code contains} check this list was originally read with. {@code CraftServer#getWorld} looks
     * its argument up as {@code name.toLowerCase(Locale.ROOT)}, so an exact-match guard here is
     * bypassable on every platform by typing a protected world's name in another case.
     *
     * <p>{@link String#equalsIgnoreCase(String)} is locale-independent, so this does not inherit
     * the Turkish dotted-I trap that a {@code toLowerCase()} without an explicit locale would.
     *
     * @param name the world name as typed by the caller
     * @return true if deleting this world must be refused
     */
    public boolean isDeleteProtected(String name) {
        if (name == null) {
            return false;
        }
        return name.equalsIgnoreCase(config.getDefaultWorld()) || isInProtectedWorlds(name);
    }

    /**
     * Case-insensitive membership test against {@code protected_worlds}.
     */
    private boolean isInProtectedWorlds(String name) {
        List<String> protectedWorlds = config.getProtectedWorlds();
        if (protectedWorlds == null) {
            return false;
        }
        for (String protectedWorld : protectedWorlds) {
            if (name.equalsIgnoreCase(protectedWorld)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code name} is safe to combine with {@link Bukkit#getWorldContainer()} to build a
     * {@link File} that always resolves to a direct child of that container.
     *
     * <p>This is deliberately narrower than {@link WorldCreateConversation#WORLD_NAME_PATTERN}: that
     * pattern is the creation wizard's own naming convention for <em>new</em> worlds, but
     * {@link #loadWorld}, {@link #deleteWorld}, and the per-world management commands operate on
     * worlds that may already exist -- created before the wizard shipped, or by other tooling -- so
     * they must not reject a name just because it does not follow the wizard's narrower
     * alphanumeric/length convention (for example, a name containing a dot). All this check rules
     * out is a directory separator or a parent-directory segment, either of which would let the
     * resulting {@code File} resolve to something other than a direct child of the world container.
     */
    public static boolean isFilesystemSafeWorldName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        if (name.contains("/") || name.contains("\\")) {
            return false;
        }
        return !".".equals(name) && !"..".equals(name);
    }

    /**
     * Set world spawn. The five spawn columns are written as one change through {@link #changeSettings},
     * so they are never mixed with another server's spawn and no other setting is written back.
     */
    public void setWorldSpawn(String worldName, Location location) {
        changeSettings(worldName, settings -> {
            settings.setSpawnX(location.getX());
            settings.setSpawnY(location.getY());
            settings.setSpawnZ(location.getZ());
            settings.setSpawnYaw(location.getYaw());
            settings.setSpawnPitch(location.getPitch());
        });
        
        World world = Bukkit.getWorld(worldName);
        if (world != null) {
            world.setSpawnLocation(location);
        }
    }
    
    /**
     * Check teleport cooldown.
     */
    public boolean canTeleport(UUID playerUuid) {
        Long lastTp = liveCooldownEntry(playerUuid);
        if (lastTp == null) {
            return true;
        }
        return clock.getAsLong() - lastTp > config.getTpCooldown() * 1000L;
    }

    /**
     * A player's last teleport time, or {@code null}. An entry older than the longest cooldown the
     * setting accepts can no longer block anyone (strictly older: {@link #canTeleport} still blocks at
     * exactly the cooldown), so it is dropped here and whenever a teleport is
     * recorded: the table holds only players who teleported within that window. An entry past the
     * current cooldown but inside it is kept, so raising the cooldown and reloading still counts it.
     */
    private Long liveCooldownEntry(UUID playerUuid) {
        Long lastTp = tpCooldowns.get(playerUuid);
        if (lastTp != null && clock.getAsLong() - lastTp > KEEP_COOLDOWN_MS) {
            tpCooldowns.remove(playerUuid, lastTp);
            return null;
        }
        return lastTp;
    }

    private static final long KEEP_COOLDOWN_MS = WorldConfig.MAX_TP_COOLDOWN_SECONDS * 1000L;
    
    /**
     * Set teleport cooldown.
     */
    public void setTpCooldown(UUID playerUuid) {
        long now = clock.getAsLong();
        tpCooldowns.values().removeIf(time -> now - time > KEEP_COOLDOWN_MS);
        tpCooldowns.put(playerUuid, now);
    }
    
    /**
     * Get remaining cooldown.
     */
    public int getRemainingCooldown(UUID playerUuid) {
        Long lastTp = liveCooldownEntry(playerUuid);
        if (lastTp == null) {
            return 0;
        }
        long remaining = (config.getTpCooldown() * 1000L) - (clock.getAsLong() - lastTp);
        return Math.max(0, (int) (remaining / 1000));
    }
    
    public WorldConfig getConfig() {
        return config;
    }

    /** The time limit and deletion record both {@code /world delete} confirmations follow. */
    public DeleteConfirmationWindow getDeleteConfirmationWindow() {
        return deleteConfirmationWindow;
    }
}
