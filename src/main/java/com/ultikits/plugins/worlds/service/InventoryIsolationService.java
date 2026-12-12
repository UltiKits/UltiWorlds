package com.ultikits.plugins.worlds.service;

import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.plugins.worlds.util.WorldText;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.annotations.ConditionalOnConfig;
import com.ultikits.ultitools.annotations.PostConstruct;
import com.ultikits.ultitools.annotations.Service;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.utils.ItemStackUtils;

import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for managing per-world inventory isolation.
 * Only registered when world_isolation.enabled is true in config.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@Service
@ConditionalOnConfig(value = "config/worlds.yml", path = "world_isolation.enabled")
public class InventoryIsolationService {
    
    private static final NamespacedKey INVENTORY_ORIGIN = new NamespacedKey("ultiworlds", "inventory_origin");
    private static final String GROUPS = "world_isolation.shared_worlds";
    private static final String MIGRATED = "world_isolation.shared_world_ids_migrated";
    private final Set<String> blockedWorlds = new HashSet<>();
    private boolean unavailable;

    @Autowired
    private Messages messages;

    @Autowired
    private UltiToolsPlugin plugin;

    @Autowired
    private WorldConfig config;

    private DataOperator<WorldInventory> dataOperator;
    
    // Cache world groups for fast lookup, keyed by the world name folded to lower case
    private final Map<String, String> worldGroupCache = new ConcurrentHashMap<>();
    
    @PostConstruct
    public void init() {
        this.dataOperator = plugin.getDataOperator(WorldInventory.class);
        
        // Parse shared world groups
        parseWorldGroups();
    }
    
    // Only an intact legacy list defines positional keys. Never infer missing IDs on later boots.
    private List<String> migrateGroups(List<String> entries) {
        if (config.isSharedWorldIdsMigrated()) return entries;

        List<String> identified = entries;
        if (entries.stream().noneMatch(entry -> entry.contains("="))) {
            identified = new ArrayList<>();
            for (String entry : entries) {
                identified.add("group_" + identified.size() + "=" + entry);
            }
            config.setSharedWorldGroups(identified);
        }
        config.setSharedWorldIdsMigrated(true);
        try {
            config.saveOperatorChange(GROUPS, MIGRATED);
            return identified;
        } catch (IOException | RuntimeException failure) {
            config.setSharedWorldGroups(entries);
            config.setSharedWorldIdsMigrated(false);
            plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.group_migration_failed")), failure);
            return entries;
        }
    }

    private void parseWorldGroups() {
        worldGroupCache.clear();
        blockedWorlds.clear();
        List<String> entries = config.getSharedWorldGroups();
        unavailable = config.isLastLoadUnparseable() || config.isLastInitIncomplete()
                || !config.isPresentInFile(GROUPS) || entries == null
                || entries.stream().anyMatch(Objects::isNull)
                || (!config.isSharedWorldIdsMigrated() && !config.sharedGroupsMatchFile());
        if (unavailable) {
            plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.group_mapping_unavailable")));
            return;
        }
        List<String> groups = migrateGroups(entries);
        Set<String> ids = new HashSet<>();
        Set<String> duplicates = new HashSet<>();
        for (String group : groups) {
            String id = group.split("=", 2)[0].trim();
            if (!ids.add(id)) duplicates.add(id);
        }

        Map<String, String> firstEntries = new HashMap<>();
        for (String group : groups) {
            String[] parts = group.split("=", 2);
            String groupName = parts[0].trim();
            String[] worlds = parts[parts.length - 1].split(",", -1);
            if (parts.length != 2 || !groupName.matches("group_(0|[1-9][0-9]*)")
                    || duplicates.contains(groupName) || Arrays.stream(worlds).anyMatch(String::isBlank)) {
                plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.invalid_shared_group"),
                        Arg.string("entry", group)));
                for (String world : worlds) blockedWorlds.add(fold(world.trim()));
                continue;
            }
            for (String world : worlds) {
                String entry = world.trim();
                String key = fold(entry);
                String first = firstEntries.putIfAbsent(key, entry);
                if (first != null) {
                    // The server names worlds ignoring case, so two entries that differ only by case
                    // name one world: the first one keeps it (UltiKits/UltiWorlds#34).
                    plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.shared_world_duplicate"),
                        Arg.string("entry", entry),
                        Arg.string("first", first)));
                    continue;
                }
                worldGroupCache.put(key, groupName);
            }
        }
    }
    
    private boolean isBlocked(String worldName) {
        return unavailable || blockedWorlds.contains(fold(worldName));
    }

    /**
     * Get the world group for a world.
     * Worlds not in any group are their own group, under the name the server gives them, as
     * before. The lookup ignores case, like the server's own world lookup, so an entry typed in
     * another case still applies (UltiKits/UltiWorlds#34).
     */
    public String getWorldGroup(String worldName) {
        return worldGroupCache.getOrDefault(fold(worldName), worldName);
    }

    /** A world name folded for comparison: lower case in {@code Locale.ROOT}, whatever the server's locale. */
    private static String fold(String worldName) {
        return worldName.toLowerCase(Locale.ROOT);
    }
    
    /**
     * Check if two worlds share the same inventory group.
     */
    public boolean areWorldsShared(String world1, String world2) {
        return getWorldGroup(world1).equals(getWorldGroup(world2));
    }
    
    /**
     * Save player inventory for current world.
     */
    public void saveInventory(Player player, String worldName) {
        if (isBlocked(worldName)) return;
        String group = getWorldGroup(worldName);
        WorldInventory inv = getOrCreateInventory(player.getUniqueId(), group);
        
        try {
            // Save inventory
            if (config.isSeparateInventory()) {
                inv.setInventoryData(ItemStackUtils.serializeItems(player.getInventory().getContents()));
                inv.setArmorData(ItemStackUtils.serializeItems(player.getInventory().getArmorContents()));
                inv.setOffHandData(ItemStackUtils.serializeItem(player.getInventory().getItemInOffHand()));
            }
            
            // Save ender chest
            if (config.isSeparateEnderChest()) {
                inv.setEnderChestData(ItemStackUtils.serializeItems(player.getEnderChest().getContents()));
            }
            
            // Save experience
            if (config.isSeparateExperience()) {
                inv.setExperienceLevel(player.getLevel());
                inv.setExperiencePoints(player.getExp());
            }
            
            // Save health
            if (config.isSeparateHealth()) {
                inv.setHealth(player.getHealth());
                inv.setMaxHealth(player.getMaxHealth());
            }
            
            // Save hunger
            if (config.isSeparateHunger()) {
                inv.setFoodLevel(player.getFoodLevel());
                inv.setSaturation(player.getSaturation());
            }
            
            // Save effects
            if (config.isSeparateEffects()) {
                inv.setEffectsData(serializeEffects(player.getActivePotionEffects()));
            }
            
            // The counted update says whether a stored row was written. A row that vanished since it
            // was read (deleted by another writer, or another server on a shared database) matches
            // nothing, and on every storage type that is the same failure a thrown write is
            // (UltiKits/UltiWorlds#49, UltiTools-Reborn#558).
            if (dataOperator.updateCounted(inv) == 0) {
                plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.inventory.save_failed"), Arg.string("player", player.getName())));
            }
        } catch (Exception e) {
            plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.inventory.save_failed"), Arg.string("player", player.getName())), e);
        }
    }
    
    /**
     * Load player inventory for target world.
     */
    public void loadInventory(Player player, String worldName) {
        if (isBlocked(worldName)) return;
        String group = getWorldGroup(worldName);
        WorldInventory inv = getOrCreateInventory(player.getUniqueId(), group);
        
        try {
            // Load inventory
            if (config.isSeparateInventory()) {
                if (inv.getInventoryData() != null) {
                    ItemStack[] contents = ItemStackUtils.deserializeItems(inv.getInventoryData());
                    player.getInventory().setContents(contents);
                } else {
                    player.getInventory().clear();
                }
                
                if (inv.getArmorData() != null) {
                    ItemStack[] armor = ItemStackUtils.deserializeItems(inv.getArmorData());
                    player.getInventory().setArmorContents(armor);
                }
                
                if (inv.getOffHandData() != null) {
                    ItemStack offHand = ItemStackUtils.deserializeItem(inv.getOffHandData());
                    player.getInventory().setItemInOffHand(offHand);
                }
            }
            
            // Load ender chest
            if (config.isSeparateEnderChest() && inv.getEnderChestData() != null) {
                ItemStack[] enderContents = ItemStackUtils.deserializeItems(inv.getEnderChestData());
                player.getEnderChest().setContents(enderContents);
            }
            
            // Load experience
            if (config.isSeparateExperience()) {
                player.setLevel(inv.getExperienceLevel());
                player.setExp(inv.getExperiencePoints());
            }
            
            // Load health
            if (config.isSeparateHealth()) {
                player.setMaxHealth(inv.getMaxHealth());
                player.setHealth(Math.min(inv.getHealth(), inv.getMaxHealth()));
            }
            
            // Load hunger
            if (config.isSeparateHunger()) {
                player.setFoodLevel(inv.getFoodLevel());
                player.setSaturation(inv.getSaturation());
            }
            
            // Load effects
            if (config.isSeparateEffects()) {
                // Clear existing effects
                for (PotionEffect effect : player.getActivePotionEffects()) {
                    player.removePotionEffect(effect.getType());
                }
                // Apply saved effects
                if (inv.getEffectsData() != null) {
                    deserializeAndApplyEffects(player, inv.getEffectsData());
                }
            }
        } catch (Exception e) {
            plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.inventory.load_failed"), Arg.string("player", player.getName())), e);
        }
    }
    
    /**
     * Get or create inventory record.
     */
    private WorldInventory getOrCreateInventory(UUID playerUuid, String worldGroup) {
        WorldInventory existing = dataOperator.query()
            .where("player_uuid").eq(playerUuid.toString())
            .where("world_group").eq(worldGroup)
            .first();

        if (existing != null) {
            return existing;
        }

        WorldInventory inv = WorldInventory.create(playerUuid, worldGroup);
        dataOperator.insert(inv);
        return inv;
    }
    
    /**
     * Serialize potion effects to string.
     */
    private String serializeEffects(Collection<PotionEffect> effects) {
        StringBuilder sb = new StringBuilder();
        for (PotionEffect effect : effects) {
            if (sb.length() > 0) sb.append(";");
            sb.append(effect.getType().getName())
              .append(",")
              .append(effect.getDuration())
              .append(",")
              .append(effect.getAmplifier())
              .append(",")
              .append(effect.isAmbient())
              .append(",")
              .append(effect.hasParticles());
        }
        return sb.toString();
    }
    
    /**
     * Deserialize and apply potion effects.
     */
    private void deserializeAndApplyEffects(Player player, String data) {
        if (data == null || data.isEmpty()) return;
        
        String[] effects = data.split(";");
        for (String effectStr : effects) {
            String[] parts = effectStr.split(",");
            if (parts.length >= 3) {
                try {
                    PotionEffectType type = PotionEffectType.getByName(parts[0]);
                    if (type != null) {
                        int duration = Integer.parseInt(parts[1]);
                        int amplifier = Integer.parseInt(parts[2]);
                        boolean ambient = parts.length > 3 && Boolean.parseBoolean(parts[3]);
                        boolean particles = parts.length <= 4 || Boolean.parseBoolean(parts[4]);
                        
                        player.addPotionEffect(new PotionEffect(type, duration, amplifier, ambient, particles));
                    }
                } catch (Exception ignored) {
                    // Skip invalid effects
                }
            }
        }
    }
    
    /**
     * Handle player world change.
     */
    public void onWorldChange(Player player, World from, World to) {
        // Bukkit has already moved the player. Keep the live inventory's origin with the
        // player across detours and restarts until both sides of a swap can be resolved.
        var data = player.getPersistentDataContainer();
        String pending = data.get(INVENTORY_ORIGIN, PersistentDataType.STRING);
        String origin = pending == null ? from.getName() : pending;
        if (isBlocked(origin) || isBlocked(to.getName())) {
            if (pending == null) data.set(INVENTORY_ORIGIN, PersistentDataType.STRING, origin);
            return;
        }
        if (!areWorldsShared(origin, to.getName())) {
            saveInventory(player, origin);
            loadInventory(player, to.getName());
        }
        if (pending != null) data.remove(INVENTORY_ORIGIN);
    }
}
