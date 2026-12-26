package com.ultikits.plugins.worlds.service;

import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.plugins.worlds.util.WorldText;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.plugins.worlds.entity.WorldInventory;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.annotations.ConditionalOnConfig;
import com.ultikits.ultitools.annotations.Service;
import com.ultikits.ultitools.interfaces.DataOperator;
import com.ultikits.ultitools.utils.ItemStackUtils;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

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
    // Only a continuous player session can vouch for items carried through a blocked world.
    private final Map<Player, Integer> detourEntityIds = new WeakHashMap<>();
    private boolean unavailable;

    @Autowired
    private Messages messages;

    @Autowired
    private UltiToolsPlugin plugin;

    @Autowired
    private WorldConfig config;

    @Autowired
    private WorldService worldService;

    private DataOperator<WorldInventory> dataOperator;
    
    // Cache world groups for fast lookup, keyed by the world name folded to lower case
    private final Map<String, String> worldGroupCache = new ConcurrentHashMap<>();
    
    /** Called from {@code UltiWorlds#registerSelf}, once the framework has written the configuration file. */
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
        detourEntityIds.clear();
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
     * Standalone worlds keep their names unless they resemble a group ID.
     * The lookup ignores case, like the server's own world lookup, so an entry typed in
     * another case still applies (UltiKits/UltiWorlds#34).
     */
    public String getWorldGroup(String worldName) {
        String group = worldGroupCache.get(fold(worldName));
        if (group != null) return group;
        return GROUP_ID.matcher(worldName).matches() ? WORLD_KEY + worldName : worldName;
    }

    // A slash cannot occur in a world directory name. Keep ordinary singleton keys unchanged.
    private static final String WORLD_KEY = "world/";
    private static final String GROUP_KEY = "group/";
    private static final Pattern GROUP_ID =
            Pattern.compile("group_(0|[1-9][0-9]*)", Pattern.CASE_INSENSITIVE);

    private String inventoryKey(String worldName) {
        String group = getWorldGroup(worldName);
        return GROUP_ID.matcher(group).matches() ? GROUP_KEY + group : group;
    }

    // A legacy key has only one surviving inventory. Never offer it to both owners.
    private String legacyOwner(String key) {
        if (!GROUP_ID.matcher(key).matches()) return key;
        return (worldGroupCache.containsValue(key) ? GROUP_KEY : WORLD_KEY) + key;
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
    private static final NamespacedKey LIVE_GROUP = new NamespacedKey("ultiworlds", "inventory_group");

    // A failed crossing takes precedence over the last successful group.
    private static final NamespacedKey OWNER = new NamespacedKey("ultiworlds", "inventory_owner");

    private static final String RECOVERY_PREFIX = "recovery/";

    // Kept until the recovery succeeds, so a retry updates the copy an unconfirmed commit may have stored.
    private static final NamespacedKey RECOVERY_KEY = new NamespacedKey("ultiworlds", "inventory_recovery_key");

    private static final NamespacedKey RECOVERY = new NamespacedKey("ultiworlds", "inventory_recovery");

    // Before the first isolated load, Bukkit can still hold the old group's live inventory.
    private static final NamespacedKey SPLIT = new NamespacedKey("ultiworlds", "inventory_split");

    /** One {@code separate_*} option: the row fields it covers, and who owns the player's live copy of them. */
    private enum Part {
        INVENTORY, ENDER_CHEST, EXPERIENCE, HEALTH, HUNGER, EFFECTS;

        private static final String SAVED = "";

        /**
         * Saved with the player: the group the live contents belong to. It stays the same while the option is
         * off, because the contents then follow the player through other groups. {@link #SAVED} marks contents
         * that a failed restore left damaged after they had been saved.
         */
        private final NamespacedKey owner =
                new NamespacedKey("ultiworlds", "inventory_owner_" + name().toLowerCase(Locale.ROOT));

        void copy(WorldInventory from, WorldInventory to) {
            switch (this) {
                case INVENTORY -> {
                    to.setInventoryData(from.getInventoryData());
                    to.setArmorData(from.getArmorData());
                    to.setOffHandData(from.getOffHandData());
                }
                case ENDER_CHEST -> to.setEnderChestData(from.getEnderChestData());
                case EXPERIENCE -> {
                    to.setExperienceLevel(from.getExperienceLevel());
                    to.setExperiencePoints(from.getExperiencePoints());
                }
                case HEALTH -> {
                    to.setHealth(from.getHealth());
                    to.setMaxHealth(from.getMaxHealth());
                }
                case HUNGER -> {
                    to.setFoodLevel(from.getFoodLevel());
                    to.setSaturation(from.getSaturation());
                }
                case EFFECTS -> to.setEffectsData(from.getEffectsData());
            }
        }
    }

    // Builds between 3.0.0 and the part owners move the live group without them, so the owners only count while both
    // agree. 3.0.0 itself writes no player data, and a rollback to it cannot be detected.
    private static final NamespacedKey OWNERS_GROUP = new NamespacedKey("ultiworlds", "inventory_owners_group");

    private Set<Part> enabledParts() {
        Set<Part> parts = EnumSet.noneOf(Part.class);
        if (config.isSeparateInventory()) parts.add(Part.INVENTORY);
        if (config.isSeparateEnderChest()) parts.add(Part.ENDER_CHEST);
        if (config.isSeparateExperience()) parts.add(Part.EXPERIENCE);
        if (config.isSeparateHealth()) parts.add(Part.HEALTH);
        if (config.isSeparateHunger()) parts.add(Part.HUNGER);
        if (config.isSeparateEffects()) parts.add(Part.EFFECTS);
        return parts;
    }

    private static boolean ownersCurrent(PersistentDataContainer data) {
        return Objects.equals(data.get(LIVE_GROUP, PersistentDataType.STRING),
                data.get(OWNERS_GROUP, PersistentDataType.STRING));
    }

    private static String partOwner(Player player, Part part, String liveGroup) {
        var data = player.getPersistentDataContainer();
        String owner = ownersCurrent(data) ? data.get(part.owner, PersistentDataType.STRING) : null;
        return owner == null || owner.equals(Part.SAVED) ? liveGroup : owner;
    }

    private static void recordGroup(Player player, String group, Set<Part> loaded) {
        var data = player.getPersistentDataContainer();
        if (!ownersCurrent(data)) {
            for (Part part : Part.values()) data.remove(part.owner);
        }
        data.set(LIVE_GROUP, PersistentDataType.STRING, group);
        data.set(OWNERS_GROUP, PersistentDataType.STRING, group);
        for (Part part : loaded) data.set(part.owner, PersistentDataType.STRING, group);
    }

    // The live contents belong to the group unless an earlier record says otherwise.
    private void recordOwners(Player player, String group) {
        recordGroup(player, group, Set.of());
        var data = player.getPersistentDataContainer();
        for (Part part : enabledParts()) {
            if (!data.has(part.owner)) data.set(part.owner, PersistentDataType.STRING, group);
        }
    }

    // A deleted world, or a changed shared_worlds list, can leave a group that no player can enter again.
    private boolean reachable(String owner) {
        if (owner.startsWith(GROUP_KEY)) {
            String group = owner.substring(GROUP_KEY.length());
            return worldGroupCache.entrySet().stream().anyMatch(world -> group.equals(world.getValue())
                    && worldService.availableWorld(world.getKey()) != null);
        }
        String name = owner.startsWith(WORLD_KEY) ? owner.substring(WORLD_KEY.length()) : owner;
        return !isBlocked(name) && owner.equals(inventoryKey(name)) && name.equals(worldService.availableWorld(name));
    }

    private static String recoveryKey(Player player) {
        var data = player.getPersistentDataContainer();
        String key = data.get(RECOVERY_KEY, PersistentDataType.STRING);
        if (key == null) {
            key = RECOVERY_PREFIX + UUID.randomUUID();
            data.set(RECOVERY_KEY, PersistentDataType.STRING, key);
        }
        return key;
    }

    private void announceRecovery(Player player, String key) {
        var notice = messages.key("worlds.inventory.carried_saved");
        var name = Arg.string("player", player.getName());
        var location = Arg.string("location", key);
        plugin.getLogger().warn(WorldText.plain(messages, notice, name, location));
        messages.send(player, notice, name, location);
    }

    // The copy is final: the player no longer holds its contents, so nothing may overwrite it.
    private void finishRecovery(Player player, List<Change> changes) {
        for (Change change : changes) {
            String key = change.row().getWorldGroup();
            if (!key.startsWith(RECOVERY_PREFIX)) continue;
            player.getPersistentDataContainer().remove(RECOVERY_KEY);
            try {
                announceRecovery(player, key);
            } catch (RuntimeException failure) {
                // The swap is already done. Reporting it as failed would give these contents to the wrong group.
                plugin.getLogger().error("Could not announce " + key + " of " + player.getName(), failure);
            }
        }
    }

    private String liveOwner(Player player, String key) {
        if (key.startsWith(WORLD_KEY) && !player.getPersistentDataContainer().has(SPLIT)) {
            return legacyOwner(key.substring(WORLD_KEY.length()));
        }
        return key;
    }

    public enum TransitionResult { UNCHANGED, SUCCESS, FAILED }

    public void saveInventory(Player player, String worldName) {
        if (isBlocked(worldName)) return;
        String group = liveOwner(player, inventoryKey(worldName));
        var data = player.getPersistentDataContainer();
        if (data.has(OWNER) || data.has(INVENTORY_ORIGIN)) return;
        try {
            String live = player.getPersistentDataContainer().get(LIVE_GROUP, PersistentDataType.STRING);
            if (live != null && !group.equals(legacyOwner(live))) return;
            WorldInventory stored = find(player.getUniqueId(), group);
            Set<Part> parts = enabledParts();
            write(changes(player, group, stored, snapshot(player, group, stored, parts), null), null);
        } catch (Exception e) {
            String message = WorldText.plain(messages, messages.key("worlds.log.inventory.save_failed"),
                    Arg.string("player", player.getName()));
            plugin.getLogger().error(message, e);
        }
    }

    private record Snapshot(WorldInventory row, ItemStack[] contents, ItemStack[] armor, ItemStack hand,
                            ItemStack[] chest, Collection<PotionEffect> effects, Set<Part> parts) {}

    /** A row to write and its stored version, or null for a new row. */
    private record Change(WorldInventory row, WorldInventory previous) {}

    // Operators may return a cached entity. Keep other fields without editing that entity.
    private static WorldInventory copyOrCreate(Player player, String group, WorldInventory stored) {
        if (stored == null) return WorldInventory.create(player.getUniqueId(), group);
        WorldInventory row = stored.copyWithoutId();
        row.setId(stored.getId());
        row.setWorldGroup(group);
        return row;
    }

    private Snapshot snapshot(Player player, String group, WorldInventory stored, Set<Part> parts) {
        WorldInventory inv = copyOrCreate(player, group, stored);
        ItemStack[] contents = null;
        ItemStack[] armor = null;
        ItemStack hand = null;
        ItemStack[] chest = null;
        Collection<PotionEffect> effects = List.of();
        if (parts.contains(Part.INVENTORY)) {
            contents = player.getInventory().getContents();
            armor = player.getInventory().getArmorContents();
            hand = player.getInventory().getItemInOffHand();
            inv.setInventoryData(encode(contents, "inventory"));
            inv.setArmorData(encode(armor, "armor"));
            inv.setOffHandData(hand == null ? null :
                    Objects.requireNonNull(ItemStackUtils.serializeItem(hand), "off-hand serialization failed"));
        }

        if (parts.contains(Part.ENDER_CHEST)) {
            chest = player.getEnderChest().getContents();
            inv.setEnderChestData(encode(chest, "ender chest"));
        }

        if (parts.contains(Part.EXPERIENCE)) {
            inv.setExperienceLevel(player.getLevel());
            inv.setExperiencePoints(player.getExp());
        }

        if (parts.contains(Part.HEALTH)) {
            inv.setHealth(player.getHealth());
            // Potions, equipment and other plugins add to this value on their own.
            inv.setMaxHealth(player.getAttribute(Attribute.MAX_HEALTH).getBaseValue());
        }

        if (parts.contains(Part.HUNGER)) {
            inv.setFoodLevel(player.getFoodLevel());
            inv.setSaturation(player.getSaturation());
        }

        if (parts.contains(Part.EFFECTS)) {
            effects = List.copyOf(player.getActivePotionEffects());
            inv.setEffectsData(serializeEffects(effects));
        }

        validate(inv, parts);
        return new Snapshot(inv, contents, armor, hand, chest, effects, parts);
    }

    private static String encode(ItemStack[] items, String field) {
        return Objects.requireNonNull(ItemStackUtils.serializeItems(items), field + " serialization failed");
    }

    /**
     * The live contents go to the groups that own them, or to a recovery copy if nobody can enter that group. The row of the group being left always gets written, but
     * keeps the parts that belong elsewhere.
     */
    private List<Change> changes(Player player, String source, WorldInventory stored, Snapshot live,
                                 WorldInventory destination) {
        Map<String, Change> changes = new LinkedHashMap<>();
        changes.put(source, new Change(copyOrCreate(player, source, stored), stored));
        for (Part part : live.parts()) {
            String recorded = partOwner(player, part, source);
            boolean entering = destination != null && recorded.equals(destination.getWorldGroup());
            String saved = entering || recorded.equals(source) || reachable(recorded) ? recorded : recoveryKey(player);
            Change change = changes.computeIfAbsent(saved, owner -> {
                WorldInventory previous = entering ? destination : find(player.getUniqueId(), owner);
                if (previous != null && previous.getId() == null) previous = null;
                return new Change(copyOrCreate(player, owner, previous), previous);
            });
            part.copy(live.row(), change.row());
        }
        return List.copyOf(changes.values());
    }

    private void write(List<Change> changes, String destinationId) {
        for (Change change : changes) {
            if (change.previous() == null) change.row().setId(newRowId(change.row()));
        }
        // A plain counted JSON update can still be waiting for its first disk checkpoint.
        dataOperator.transaction(() -> {
            for (Change change : changes) {
                if (change.previous() == null) dataOperator.insert(change.row());
                update(change.row());
            }
            // Make this the first transactional read so a repeatable-read snapshot cannot predate the write.
            if (destinationId != null && dataOperator.getById(destinationId) == null) {
                throw new IllegalStateException("Destination was deleted during the transfer");
            }
        });
    }

    private void update(WorldInventory row) {
        int rows = dataOperator.updateCounted(row);
        if (rows != 1) throw new IllegalStateException("Expected one row, wrote " + rows);
    }

    /**
     * A first save that timed out may still complete. Deriving the ID from the player and group makes a
     * retry collide with it instead of adding a second row. Rows that already exist keep their own ID.
     */
    private String newRowId(WorldInventory row) {
        String id = UUID.nameUUIDFromBytes(("UltiWorlds:ulti_world_inventory:" + row.getPlayerUuid() + ":"
                + row.getWorldGroup()).getBytes(StandardCharsets.UTF_8)).toString();
        // JSON storage ignores an insert under a used ID, and the update after it would replace that row.
        WorldInventory holder = dataOperator.getById(id);
        if (holder == null) return id;
        if (row.getPlayerUuid().equals(holder.getPlayerUuid()) && row.getWorldGroup().equals(holder.getWorldGroup())) {
            throw new IllegalStateException("The inventory was saved by another write");
        }
        // Someone moved the row to another player or group. Leave it alone.
        return UUID.randomUUID().toString();
    }

    // Compensate a committed write only after a failed restore.
    private void rollback(List<Change> written, RuntimeException failure) {
        try {
            dataOperator.transaction(() -> {
                for (Change change : written) {
                    if (change.previous() == null) dataOperator.delById(change.row().getId());
                    else update(change.previous().copyForRestore());
                }
            });
        } catch (RuntimeException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }

    /**
     * Load player inventory for target world.
     */
    public void loadInventory(Player player, String worldName) {
        if (isBlocked(worldName)) return;
        String group = inventoryKey(worldName);
        var data = player.getPersistentDataContainer();
        if (data.has(OWNER) || data.has(INVENTORY_ORIGIN)) return;
        try {
            String current = inventoryKey(player.getWorld().getName());
            Set<Part> parts = enabledParts();
            Snapshot live = snapshot(player, current, null, parts);
            Snapshot destination = prepare(player, group, live, parts, group.equals(current));
            applyOrRestore(player, destination, live);
            recordGroup(player, group, parts);
        } catch (Exception failure) {
            plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.inventory.load_failed"),
                    Arg.string("player", player.getName())), failure);
        }
    }

    /**
     * Contents the row never held start empty, like a group without a row. When the live contents already
     * belong to the group ({@code owned}), they were never saved anywhere else and must stay.
     */
    private Snapshot prepare(Player player, String group, Snapshot live, Set<Part> parts,
                             boolean owned) {
        WorldInventory row = find(player.getUniqueId(), group);
        if (row == null) {
            return new Snapshot(WorldInventory.create(player.getUniqueId(), group),
                    null, null, null, null, List.of(), parts);
        }
        validate(row, parts);
        ItemStack[] contents = null;
        ItemStack[] armor = null;
        ItemStack hand = null;
        // One missing part of a saved inventory is damage, not an inventory that was never saved.
        boolean inventorySaved = row.getInventoryData() != null || row.getArmorData() != null
                || row.getOffHandData() != null;
        if (parts.contains(Part.INVENTORY) && inventorySaved) {
            contents = decode(row.getInventoryData(), live.contents().length, "inventory");
            armor = decode(row.getArmorData(), live.armor().length, "armor");
            // A serialized AIR item decodes to a valid one-slot array containing null.
            if (row.getOffHandData() != null) {
                hand = decode(row.getOffHandData(), 1, "off-hand")[0];
            }
        } else if (owned) {
            contents = live.contents();
            armor = live.armor();
        }
        ItemStack[] chest = owned ? live.chest() : null;
        if (parts.contains(Part.ENDER_CHEST) && row.getEnderChestData() != null) {
            chest = decode(row.getEnderChestData(), live.chest().length, "ender chest");
        }
        Collection<PotionEffect> effects = parts.contains(Part.EFFECTS)
                ? decodeEffects(row.getEffectsData(), player) : List.of();
        // Only migrate after every enabled field has passed validation and decoding.
        if (!group.equals(row.getWorldGroup())) {
            row = row.copyForRestore();
            row.setWorldGroup(group);
            WorldInventory migrated = row;
            dataOperator.transaction(() -> update(migrated));
        }
        return new Snapshot(row, contents, armor, hand, chest, effects, parts);
    }

    private static ItemStack[] decode(String data, int size, String field) {
        ItemStack[] items = ItemStackUtils.deserializeItems(data);
        if (items == null || items.length != size) {
            throw new IllegalArgumentException("Invalid " + field + " data");
        }
        return items;
    }

    private static void validate(WorldInventory row, Set<Part> parts) {
        if (parts.contains(Part.EXPERIENCE) && (row.getExperienceLevel() < 0
                || !inRange(row.getExperiencePoints(), 0, 1))) {
            throw new IllegalArgumentException("Invalid experience");
        }
        if (parts.contains(Part.HEALTH) && (!Double.isFinite(row.getMaxHealth()) || row.getMaxHealth() <= 0
                || !inRange(row.getHealth(), 0, Double.MAX_VALUE))) {
            throw new IllegalArgumentException("Invalid health");
        }
        if (parts.contains(Part.HUNGER) && (!inRange(row.getFoodLevel(), 0, 20)
                || !inRange(row.getSaturation(), 0, 20))) {
            throw new IllegalArgumentException("Invalid hunger");
        }
    }

    private static boolean inRange(double value, double min, double max) {
        return value >= min && value <= max;
    }

    private static final class RestoreFailure extends IllegalStateException {
        RestoreFailure(RuntimeException applyFailure, RuntimeException restoreFailure) {
            super("Could not restore live inventory after " + applyFailure, restoreFailure);
            addSuppressed(applyFailure);
        }
    }

    private void applyOrRestore(Player player, Snapshot destination, Snapshot live) {
        try {
            apply(player, destination);
            if (destination.row().getWorldGroup().startsWith(WORLD_KEY)) {
                player.getPersistentDataContainer().set(SPLIT, PersistentDataType.BOOLEAN, true);
            }
        } catch (RuntimeException failure) {
            try {
                apply(player, live);
            } catch (RuntimeException restoreFailure) {
                throw new RestoreFailure(failure, restoreFailure);
            }
            throw failure;
        }
    }

    private static void apply(Player player, Snapshot state) {
        WorldInventory row = state.row();
        Set<Part> parts = state.parts();
        if (parts.contains(Part.INVENTORY)) {
            if (state.contents() == null) {
                player.getInventory().clear();
            } else {
                player.getInventory().setContents(state.contents());
                player.getInventory().setArmorContents(state.armor());
                // Older rows may carry the off-hand only in the full inventory.
                if (row.getOffHandData() != null) player.getInventory().setItemInOffHand(state.hand());
            }
        }
        if (parts.contains(Part.ENDER_CHEST)) {
            if (state.chest() == null) player.getEnderChest().clear();
            else player.getEnderChest().setContents(state.chest());
        }
        if (parts.contains(Part.EXPERIENCE)) {
            player.setLevel(row.getExperienceLevel());
            player.setExp(row.getExperiencePoints());
        }
        if (parts.contains(Part.HUNGER)) {
            player.setFoodLevel(row.getFoodLevel());
            player.setSaturation(row.getSaturation());
        }
        if (parts.contains(Part.EFFECTS)) {
            for (PotionEffect effect : player.getActivePotionEffects()) {
                player.removePotionEffect(effect.getType());
            }
            state.effects().forEach(player::addPotionEffect);
        }
        // Last, because the restored effects can raise the maximum.
        if (parts.contains(Part.HEALTH)) {
            AttributeInstance maximum = player.getAttribute(Attribute.MAX_HEALTH);
            maximum.setBaseValue(row.getMaxHealth());
            double missing = row.getHealth() - player.getMaxHealth();
            // The server counts restored equipment only on its next tick, and then cuts health above the maximum.
            boolean equipmentPending = missing > 0 && parts.contains(Part.INVENTORY);
            if (equipmentPending) maximum.setBaseValue(row.getMaxHealth() + missing);
            player.setHealth(Math.min(row.getHealth(), player.getMaxHealth()));
            if (equipmentPending) maximum.setBaseValue(row.getMaxHealth());
        }
    }

    /**
     * Find an inventory without creating a placeholder.
     */
    private WorldInventory find(UUID playerUuid, String worldGroup) {
        WorldInventory current = lookup(playerUuid, worldGroup);
        if (current != null || !(worldGroup.startsWith(GROUP_KEY) || worldGroup.startsWith(WORLD_KEY))) {
            return current;
        }
        String legacy = worldGroup.substring(worldGroup.indexOf('/') + 1);
        if (!legacyOwner(legacy).equals(worldGroup)) return null;

        WorldInventory old = lookup(playerUuid, legacy);
        // A case-insensitive SQL collation can also match another legacy spelling.
        return old != null && legacy.equals(old.getWorldGroup()) ? old : null;
    }

    private WorldInventory lookup(UUID playerUuid, String worldGroup) {
        return dataOperator.query()
            .where("player_uuid").eq(playerUuid.toString())
            .where("world_group").eq(worldGroup)
            .first();
    }

    /**
     * Serialize potion effects to string.
     */
    private String serializeEffects(Collection<PotionEffect> effects) {
        StringBuilder sb = new StringBuilder();
        for (PotionEffect effect : effects) {
            if (sb.length() > 0) sb.append(";");
            sb.append(effect.getType().getKey())
              .append(",")
              .append(effect.getDuration())
              .append(",")
              .append(effect.getAmplifier())
              .append(",")
              .append(effect.isAmbient())
              .append(",")
              .append(effect.hasParticles())
              .append(',')
              .append(effect.hasIcon());
        }
        return sb.toString();
    }
    
    private static PotionEffectType resolveEffect(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        PotionEffectType type = key == null ? null : Registry.MOB_EFFECT.get(key);
        if (type != null) return type;
        // Older snapshots used Bukkit names such as JUMP for minecraft:jump_boost.
        for (PotionEffectType candidate : Registry.MOB_EFFECT) {
            if (candidate.getName().equalsIgnoreCase(name)) return candidate;
        }
        return null;
    }

    private List<PotionEffect> decodeEffects(String data, Player player) {
        if (data == null || data.isEmpty()) return List.of();
        List<PotionEffect> effects = new ArrayList<>();
        for (String encoded : data.split(";", -1)) {
            String[] parts = encoded.split(",", -1);
            if (parts.length < 3 || parts.length > 6) throw new IllegalArgumentException("Invalid effect");
            int duration = Integer.parseInt(parts[1]);
            int amplifier = Integer.parseInt(parts[2]);
            if (duration < -1 || !inRange(amplifier, 0, 255)) {
                throw new IllegalArgumentException("Invalid effect duration or amplifier");
            }
            boolean ambient = parts.length > 3 && flag(parts[3]);
            boolean particles = parts.length <= 4 || flag(parts[4]);
            boolean icon = parts.length > 5 ? flag(parts[5]) : particles;
            PotionEffectType type = resolveEffect(parts[0]);
            if (type == null) {
                plugin.getLogger().warn(WorldText.plain(messages, messages.key("worlds.log.inventory.unknown_effect"),
                        Arg.string("effect", parts[0]), Arg.string("player", player.getName())));
                continue;
            }
            effects.add(new PotionEffect(type, duration, amplifier, ambient, particles, icon));
        }
        return effects;
    }

    private static boolean flag(String value) {
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Invalid effect flag");
        };
    }

    /**
     * Handle player world change.
     */
    public void onWorldChange(Player player, World from, World to) {
        transition(player, from, to);
    }

    /** Legacy player data has no group. Adopt the live inventory without touching storage. */
    public void onJoin(Player player) {
        var data = player.getPersistentDataContainer();
        if (data.has(OWNER) || data.has(INVENTORY_ORIGIN)) return;
        World current = player.getWorld();
        // A blocked current world cannot be adopted as the live owner.
        if (transition(player, current, current) != TransitionResult.UNCHANGED) return;
        String target = inventoryKey(current.getName());
        String owner = liveOwner(player, target);
        String source = legacyOwner(data.getOrDefault(LIVE_GROUP, PersistentDataType.STRING, owner));
        if (source.equals(owner)) {
            recordOwners(player, owner);
        } else {
            try {
                transfer(player, source, target);
            } catch (Exception failure) {
                failedTransition(player, source, target, failure);
            }
        }
    }

    /** Called on the server thread after the world changes. */
    public TransitionResult transition(Player player, World from, World to) {
        var data = player.getPersistentDataContainer();
        // A failed transfer already has a trusted group, even while passing through a
        // blocked world. Otherwise keep the origin world until its group can be resolved.
        String owner = data.get(OWNER, PersistentDataType.STRING);
        String pending = data.get(INVENTORY_ORIGIN, PersistentDataType.STRING);
        String origin = pending == null ? from.getName() : pending;
        if (isBlocked(to.getName()) || (owner == null && isBlocked(origin))) {
            if (owner == null && pending == null) {
                data.set(INVENTORY_ORIGIN, PersistentDataType.STRING, origin);
                if (!isBlocked(origin)) detourEntityIds.put(player, player.getEntityId());
            }
            // Joining passes the same world twice: nothing was to be switched then.
            if (!from.equals(to)) tellNotSwitched(player);
            return TransitionResult.FAILED;
        }
        String previous = inventoryKey(origin);
        String target = inventoryKey(to.getName());
        String live = data.getOrDefault(LIVE_GROUP, PersistentDataType.STRING, liveOwner(player, previous));
        String source = legacyOwner(owner == null ? live : owner);
        try {
            if (pending != null) {
                // A persisted world name does not prove this session loaded its inventory.
                // Keep the marker through any failure so a later crossing must retry the load.
                if (!Objects.equals(detourEntityIds.remove(player), player.getEntityId())) {
                    restoreAfterDetour(player, target);
                    data.remove(INVENTORY_ORIGIN);
                    data.remove(RECOVERY_KEY);
                    return complete(player, target, enabledParts());
                }
                data.remove(INVENTORY_ORIGIN);
            }
            if (previous.equals(target) && !isBlocked(origin)) return TransitionResult.UNCHANGED;
            if (data.has(RECOVERY)) {
                // Only the committed copy is trustworthy. Never save a partially restored player.
                if (!source.equals(target)) throw new IllegalStateException("Return to " + source + " for recovery");
                // Load what the failed swap saved, even if an option changed since. Older versions left no record.
                Set<Part> parts = EnumSet.noneOf(Part.class);
                for (Part part : Part.values()) {
                    if (Part.SAVED.equals(data.get(part.owner, PersistentDataType.STRING))) parts.add(part);
                }
                boolean unrecorded = parts.isEmpty();
                if (unrecorded) parts = enabledParts();
                Snapshot current = snapshot(player, source, null, parts);
                Snapshot saved = prepare(player, source, current, parts, unrecorded);
                if (saved.row().getId() == null) throw new IllegalStateException("Recovery row is missing");
                applyOrRestore(player, saved, current);
                data.remove(RECOVERY);
                return complete(player, target, parts);
            }
            if (source.equals(target)) {
                // Reversing a failed crossing reunites the live items with their owner.
                return complete(player, target, Set.of());
            }
            return transfer(player, source, target);
        } catch (Exception failure) {
            return failedTransition(player, source, target, failure);
        }
    }

    private void restoreAfterDetour(Player player, String target) {
        // Neither group owns the items collected during a blocked crossing.
        var data = player.getPersistentDataContainer();
        String key = recoveryKey(player);
        WorldInventory stored = lookup(player.getUniqueId(), key);
        Set<Part> parts = enabledParts();
        Snapshot carried = snapshot(player, key, stored, parts);
        Snapshot destination = prepare(player, target, carried, parts, false);
        write(List.of(new Change(carried.row(), stored)), destination.row().getId());

        announceRecovery(player, key);
        try {
            applyOrRestore(player, destination, carried);
        } catch (RestoreFailure failure) {
            // The player no longer holds everything the copy does, so a retry must not overwrite it.
            data.remove(RECOVERY_KEY);
            throw failure;
        }
    }

    private TransitionResult transfer(Player player, String source, String target) {
        Set<Part> parts = enabledParts();
        WorldInventory stored = find(player.getUniqueId(), source);
        Snapshot live = snapshot(player, source, stored, parts);
        // Contents that already belong to the target stay on the player.
        Set<Part> loaded = EnumSet.copyOf(parts);
        loaded.removeIf(part -> partOwner(player, part, source).equals(target));
        Snapshot destination = prepare(player, target, live, loaded, false);
        List<Change> changes = changes(player, source, stored, live, destination.row());
        // The commit may go through without a confirmation, so the owners must be known before it.
        recordOwners(player, source);
        write(changes, destination.row().getId());
        try {
            applyOrRestore(player, destination, live);
        } catch (RestoreFailure failure) {
            var data = player.getPersistentDataContainer();
            data.set(RECOVERY, PersistentDataType.BOOLEAN, true);
            for (Part part : Part.values()) {
                if (parts.contains(part)) data.set(part.owner, PersistentDataType.STRING, Part.SAVED);
                else if (Part.SAVED.equals(data.get(part.owner, PersistentDataType.STRING))) data.remove(part.owner);
            }
            finishRecovery(player, changes);
            throw failure;
        } catch (RuntimeException failure) {
            rollback(changes, failure);
            throw failure;
        }
        finishRecovery(player, changes);
        return complete(player, target, parts);
    }

    private TransitionResult failedTransition(Player player, String source, String target, Exception failure) {
        var data = player.getPersistentDataContainer();
        if (!data.has(INVENTORY_ORIGIN)) data.set(OWNER, PersistentDataType.STRING, source);
        plugin.getLogger().error(WorldText.plain(messages, messages.key("worlds.log.inventory.transition_failed"),
                Arg.string("player", player.getName()), Arg.string("source", source),
                Arg.string("target", target), Arg.string("reason", failure.toString())), failure);
        tellNotSwitched(player);
        return TransitionResult.FAILED;
    }

    private void tellNotSwitched(Player player) {
        if (player.getPersistentDataContainer().has(RECOVERY)) {
            messages.send(player, messages.key("worlds.inventory.recovery_required"));
        } else {
            messages.send(player, messages.key("worlds.inventory.transition_failed"));
        }
    }

    private TransitionResult complete(Player player, String target, Set<Part> loaded) {
        var data = player.getPersistentDataContainer();
        recordGroup(player, target, loaded);
        data.remove(OWNER);
        return TransitionResult.SUCCESS;
    }
}
