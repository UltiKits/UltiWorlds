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
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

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
    
    /**
     * Parse world groups from config.
     */
    private void parseWorldGroups() {
        worldGroupCache.clear();
        // folded name -> the entry as the operator typed it, to name both sides of a duplicate
        Map<String, String> firstEntries = new HashMap<>();
        int groupIndex = 0;
        
        for (String groupStr : config.getSharedWorldGroups()) {
            String groupName = "group_" + groupIndex++;
            String[] worlds = groupStr.split(",");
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
    
    // Saved alongside the live inventory by Bukkit, including on quit.
    private static final NamespacedKey OWNER = new NamespacedKey("ultiworlds", "inventory_owner");

    public enum TransitionResult { UNCHANGED, SUCCESS, FAILED }

    public void saveInventory(Player player, String worldName) {
        String group = getWorldGroup(worldName);
        if (player.getPersistentDataContainer().has(OWNER)) return;
        try {
            WorldInventory stored = find(player.getUniqueId(), group);
            write(snapshot(player, group, stored), stored == null);
        } catch (Exception e) {
            String message = WorldText.plain(messages, messages.key("worlds.log.inventory.save_failed"),
                    Arg.string("player", player.getName()));
            plugin.getLogger().error(message, e);
        }
    }

    private WorldInventory snapshot(Player player, String group, WorldInventory stored) {
        // Operators may return a cached entity. Keep disabled fields without editing that entity.
        WorldInventory inv = stored == null ? WorldInventory.create(player.getUniqueId(), group)
                : stored.copyWithoutId();
        if (stored != null) inv.setId(stored.getId());
        if (config.isSeparateInventory()) {
            inv.setInventoryData(Objects.requireNonNull(
                    ItemStackUtils.serializeItems(player.getInventory().getContents()), "inventory serialization failed"));
            inv.setArmorData(Objects.requireNonNull(
                    ItemStackUtils.serializeItems(player.getInventory().getArmorContents()), "armor serialization failed"));
            ItemStack hand = player.getInventory().getItemInOffHand();
            inv.setOffHandData(hand == null ? null :
                    Objects.requireNonNull(ItemStackUtils.serializeItem(hand), "off-hand serialization failed"));
        }

        if (config.isSeparateEnderChest()) {
            inv.setEnderChestData(Objects.requireNonNull(
                    ItemStackUtils.serializeItems(player.getEnderChest().getContents()), "ender chest serialization failed"));
        }

        if (config.isSeparateExperience()) {
            inv.setExperienceLevel(player.getLevel());
            inv.setExperiencePoints(player.getExp());
        }

        if (config.isSeparateHealth()) {
            inv.setHealth(player.getHealth());
            inv.setMaxHealth(player.getMaxHealth());
        }

        if (config.isSeparateHunger()) {
            inv.setFoodLevel(player.getFoodLevel());
            inv.setSaturation(player.getSaturation());
        }

        if (config.isSeparateEffects()) {
            inv.setEffectsData(serializeEffects(player.getActivePotionEffects()));
        }

        return inv;
    }

    private void write(WorldInventory snapshot, boolean fresh) {
        if (fresh) dataOperator.insert(snapshot);
        try {
            int rows = dataOperator.updateCounted(snapshot);
            if (rows != 1) throw new IllegalStateException("Expected one source row, wrote " + rows);
        } catch (RuntimeException failure) {
            if (fresh) dataOperator.delById(snapshot.getId());
            throw failure;
        }
    }

    /**
     * Load player inventory for target world.
     */
    public void loadInventory(Player player, String worldName) {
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
     * Find an inventory without creating a placeholder.
     */
    private WorldInventory find(UUID playerUuid, String worldGroup) {
        return dataOperator.query()
            .where("player_uuid").eq(playerUuid.toString())
            .where("world_group").eq(worldGroup)
            .first();
    }

    private WorldInventory getOrCreateInventory(UUID playerUuid, String worldGroup) {
        WorldInventory existing = find(playerUuid, worldGroup);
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
        transition(player, from, to);
    }

    public TransitionResult transition(Player player, World from, World to) {
        String previous = getWorldGroup(from.getName());
        String target = getWorldGroup(to.getName());
        if (previous.equals(target)) return TransitionResult.UNCHANGED;

        var data = player.getPersistentDataContainer();
        String source = data.getOrDefault(OWNER, PersistentDataType.STRING, previous);
        if (source.equals(target)) {
            // Reversing a failed crossing reunites the live items with their owner.
            data.remove(OWNER);
            return TransitionResult.SUCCESS;
        }

        try {
            WorldInventory stored = find(player.getUniqueId(), source);
            WorldInventory live = snapshot(player, source, stored);
            write(live, stored == null);
            loadInventory(player, to.getName());
            data.remove(OWNER);
            return TransitionResult.SUCCESS;
        } catch (Exception failure) {
            data.set(OWNER, PersistentDataType.STRING, source);
            plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.inventory.transition_failed"),
                    Arg.string("player", player.getName()), Arg.string("source", source),
                    Arg.string("target", target), Arg.string("reason", failure.toString())), failure);
            messages.send(player, messages.key("worlds.inventory.transition_failed"));
            return TransitionResult.FAILED;
        }
    }
}
