package com.ultikits.plugins.worlds.config;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import com.ultikits.ultitools.abstracts.AbstractConfigEntity;
import com.ultikits.ultitools.annotations.ConfigEntity;
import com.ultikits.ultitools.annotations.ConfigEntry;
import com.ultikits.ultitools.annotations.config.NotEmpty;
import com.ultikits.ultitools.annotations.config.Range;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import lombok.Getter;
import lombok.Setter;

/**
 * World management configuration.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@Getter
@Setter
@ConfigEntity("config/worlds.yml")
public class WorldConfig extends AbstractConfigEntity {

    /**
     * The longest {@code tp_to_world.cooldown} the setting accepts, in seconds. The teleport cooldown
     * table keeps an entry for this long, so a raised cooldown still counts it.
     */
    public static final int MAX_TP_COOLDOWN_SECONDS = 300;

    @NotEmpty
    @ConfigEntry(path = "default_world", comment = "{worlds.config.default_world}",
            previousComments = {"Default world name", "默认世界名称"})
    private String defaultWorld = "world";

    @ConfigEntry(path = "protected_worlds", comment = "{worlds.config.protected_worlds}")
    private List<String> protectedWorlds = Arrays.asList("world", "world_nether", "world_the_end");

    @ConfigEntry(path = "load_worlds_on_start", comment = "{worlds.config.load_worlds_on_start}")
    private List<String> loadWorldsOnStart = Arrays.asList();

    // ==================== Auto-Unload Settings ====================

    @ConfigEntry(path = "auto_unload.enabled", comment = "{worlds.config.auto_unload.enabled}")
    private boolean autoUnloadEmptyWorlds = false;

    /**
     * Seconds between two auto-unload checks, and before the first one after load. Bound to
     * {@code WorldService#checkAutoUnloadEmptyWorlds} through the framework's config-bound
     * {@code @Scheduled}: 1 to 107374182, enforced by the framework's binding, not by {@code @Range}.
     * A module {@code @Range} on a bound field would make an out-of-range {@code /ul reload} throw
     * from the config reload and abort the rest of this module's reload, instead of keeping the
     * running interval. An invalid value refuses the module at load and is ignored, with a WARNING,
     * at {@code /ul reload}. At least 10 seconds is recommended; the old minimum of 10 is no longer
     * enforced.
     * <p>
     * The module never writes this entry. The comment is a literal, which the framework
     * writes only when it inserts a missing key, so an existing file keeps the comment it has, byte
     * for byte. The old text is registered in {@code previousComments} so that, should this entry's
     * comment ever become a catalogue token, the old line is recognised as the framework's and the
     * operator's own comments stay untouched; for a literal comment the framework ignores the list.
     * When converting this entry to a catalogue token, add every shipped literal to
     * {@code previousComments} in that same change, including
     * {@code Check interval in seconds (1 to 107374182; at least 10 recommended)}. Otherwise that
     * literal stays untouched as an operator comment and never follows the catalogue (issue #60).
     */
    @ConfigEntry(path = "auto_unload.check_interval",
            comment = "{worlds.config.auto_unload.check_interval}",
            previousComments = {"Check interval in seconds"})
    private int emptyWorldCheckInterval = 60;

    @Range(min = 60, max = 86400)
    @ConfigEntry(path = "auto_unload.unload_after", comment = "{worlds.config.auto_unload.unload_after}")
    private int emptyWorldUnloadAfter = 300;
    
    // ==================== Teleport Settings ====================

    @ConfigEntry(path = "tp_to_world.enabled", comment = "{worlds.config.tp_to_world.enabled}",
            previousComments = {"Allow players to teleport between worlds", "允许玩家在世界间传送"})
    private boolean tpToWorldEnabled = true;

    @ConfigEntry(path = "tp_to_world.permission_per_world", comment = "{worlds.config.tp_to_world.permission_per_world}")
    private boolean permissionPerWorld = false;

    @Range(min = 0, max = MAX_TP_COOLDOWN_SECONDS)
    @ConfigEntry(path = "tp_to_world.cooldown", comment = "{worlds.config.tp_to_world.cooldown}")
    private int tpCooldown = 10;
    
    @ConfigEntry(path = "world_spawn.use_spawn_location", comment = "{worlds.config.world_spawn.use_spawn_location}",
            previousComments = {"Teleport to world spawn instead of last location", "传送到世界出生点，而非上次所在位置"})
    private boolean useSpawnLocation = true;

    @ConfigEntry(path = "tp_to_world.show_description", comment = "{worlds.config.tp_to_world.show_description}")
    private boolean showDescriptionOnTeleport = true;

    // ==================== Inventory Isolation Settings ====================
    
    @ConfigEntry(path = "world_isolation.enabled", comment = "{worlds.config.world_isolation.enabled}")
    private boolean inventoryIsolation = false;
    
    @ConfigEntry(path = "world_isolation.separate_inventory", comment = "{worlds.config.world_isolation.separate_inventory}")
    private boolean separateInventory = true;
    
    @ConfigEntry(path = "world_isolation.separate_ender_chest", comment = "{worlds.config.world_isolation.separate_ender_chest}")
    private boolean separateEnderChest = true;
    
    @ConfigEntry(path = "world_isolation.separate_experience", comment = "{worlds.config.world_isolation.separate_experience}")
    private boolean separateExperience = false;
    
    @ConfigEntry(path = "world_isolation.separate_health", comment = "{worlds.config.world_isolation.separate_health}")
    private boolean separateHealth = false;
    
    @ConfigEntry(path = "world_isolation.separate_hunger", comment = "{worlds.config.world_isolation.separate_hunger}")
    private boolean separateHunger = false;
    
    @ConfigEntry(path = "world_isolation.separate_effects", comment = "{worlds.config.world_isolation.separate_effects}")
    private boolean separateEffects = false;
    
    @ConfigEntry(path = "world_isolation.shared_worlds", comment = "{worlds.config.world_isolation.shared_worlds}")
    private List<String> sharedWorldGroups = Arrays.asList("world,world_nether,world_the_end");

    @ConfigEntry(path = "world_isolation.shared_world_ids_migrated", comment = "{worlds.config.world_isolation.shared_world_ids_migrated}")
    private boolean sharedWorldIdsMigrated;

    /** Binding to List<String> may drop nulls or convert other scalars, losing legacy positions. */
    public boolean sharedGroupsMatchFile() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(new File(getUltiToolsPlugin().getResourceFolderPath(), getConfigFilePath()));
            return sharedWorldGroups.equals(yaml.getList("world_isolation.shared_worlds"));
        } catch (IOException | InvalidConfigurationException failure) {
            return false;
        }
    }

    public WorldConfig(String configFilePath) {
        super(configFilePath);
    }
}
