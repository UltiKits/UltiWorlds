package com.ultikits.plugins.worlds.listener;

import com.ultikits.ultitools.text.Messages;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.InventoryIsolationService;
import com.ultikits.plugins.worlds.service.PvpRule;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.abstracts.UltiToolsPlugin;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.annotations.EventListener;
import com.ultikits.ultitools.annotations.PostConstruct;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Ambient;
import org.bukkit.entity.Animals;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.WaterMob;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.NotePlayEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.weather.ThunderChangeEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Listener for world events including protection.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@EventListener
public class WorldListener implements Listener {

    @Autowired
    private Messages messages;

    @Autowired
    private UltiToolsPlugin plugin;

    @Autowired
    private WorldService worldService;

    @Autowired(required = false)
    private InventoryIsolationService inventoryService;
    
    // ==================== Protection Events ====================
    
    private enum Protection {
        BREAK, PLACE, INTERACT
    }

    // One click can produce several events. Arrows can bounce and lingering clouds can pulse again.
    // Weak keys keep neither disconnected players nor spent damage sources alive.
    private final WeakHashMap<Player, Integer> lastNotice = new WeakHashMap<>();
    private final WeakHashMap<Entity, Boolean> notifiedSources = new WeakHashMap<>();

    private void protect(Cancellable event, Entity actor, World world, Protection rule) {
        Object source = switch (actor) {
            case Projectile projectile -> projectile.getShooter();
            case AreaEffectCloud cloud -> cloud.getSource();
            case null, default -> actor;
        };
        if (!(source instanceof Player player) || player.hasPermission("ultiworlds.bypass.protection")) return;
        WorldSettings settings = worldService.getOrCreateSettings(world.getName());
        boolean enabled = switch (rule) {
            case BREAK -> settings.isProtectBreak();
            case PLACE -> settings.isProtectPlace();
            case INTERACT -> settings.isProtectInteract();
        };
        if (!enabled) return;
        event.setCancelled(true);
        if (actor != player && notifiedSources.put(actor, true) != null) return;
        notifyDenied(player, rule);
    }

    private void notifyDenied(Player player, Protection rule) {
        int tick = player.getTicksLived();
        Integer previous = lastNotice.put(player, tick);
        if (previous == null || previous != tick) {
            switch (rule) {
                case BREAK -> messages.send(player, messages.key("worlds.protection.break_denied"));
                case PLACE -> messages.send(player, messages.key("worlds.protection.place_denied"));
                case INTERACT -> messages.send(player, messages.key("worlds.protection.interact_denied"));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        protect(event, event.getPlayer(), event.getBlock().getWorld(), Protection.BREAK);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        endSecondaryUse(event.getPlayer());
        protect(event, event.getPlayer(), event.getBlock().getWorld(), Protection.PLACE);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null) return;
        Player player = event.getPlayer();
        if (player.hasPermission("ultiworlds.bypass.protection")
                || !worldService.getOrCreateSettings(block.getWorld().getName()).isProtectInteract()) return;
        if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            // Paper checks isCancelled (block DENY) before computing mining progress.
            // Suppress only the side effect of this attack, leaving BlockBreakEvent in charge.
            switch (block.getType().name()) {
                case "DRAGON_EGG", "NOTE_BLOCK", "REDSTONE_ORE", "DEEPSLATE_REDSTONE_ORE" -> {
                    Attack attack = new Attack(player);
                    attacks.put(block, attack);
                    // Note playback runs after the next scheduler heartbeat. Expire before the following world tick.
                    long delay = block.getType() == Material.NOTE_BLOCK ? 2L : 1L;
                    Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("UltiTools"),
                        () -> { if (attacks.get(block) == attack) attacks.remove(block); }, delay);
                }
            }
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            Material item = event.getMaterial();
            if (event.useItemInHand() == Event.Result.DENY) {
                event.setUseInteractedBlock(Event.Result.DENY);
                return;
            }
            if (player.getGameMode() != GameMode.SPECTATOR && isPlacementOrBucket(item)) {
                if (event.getHand() == EquipmentSlot.OFF_HAND) pendingNotices.remove(player, block);
                // Paper 26.3 useItemOn returns PASS before ItemStack.useOn for DENY + ALLOW.
                // Secondary use skips the block but still runs native item and placement events.
                if (canUseBlock(block.getType()) && !player.isSneaking()) beginSecondaryUse(player);
                return;
            }
            event.setCancelled(true);
            if (item.isAir() && !canUseBlock(block.getType())) return;
            // The client may send both hands for one click. Keep the main-hand item denied
            // but let an actual off-hand use own the notice when it follows.
            if (event.getHand() == EquipmentSlot.HAND) {
                var off = player.getInventory().getItemInOffHand();
                if (off != null && isPlacementOrBucket(off.getType())) {
                    pendingNotices.put(player, block);
                    nextTick(() -> {
                        if (pendingNotices.remove(player, block)) notifyDenied(player, Protection.INTERACT);
                    });
                    return;
                }
            }
            notifyDenied(player, Protection.INTERACT);
            return;
        }
        event.setCancelled(true);
        notifyDenied(player, Protection.INTERACT);
    }

    // Paper checks both item and empty-hand use methods, including inherited ones.
    // Older stairs delegated to a base block. Fences can actually bind leashed mobs.
    private static boolean canUseBlock(Material type) {
        return !type.name().endsWith("_STAIRS") && type.isInteractable();
    }

    private static boolean isPlacementOrBucket(Material item) {
        String name = item.name();
        // The item and placed block can have different keys, e.g. string and tripwire.
        var type = item.asItemType();
        return (!item.isAir() && type != null && type.hasBlockType())
            || item == Material.BUCKET || (name.endsWith("_BUCKET") && item != Material.MILK_BUCKET)
            || name.endsWith("_BOAT") || name.endsWith("_RAFT") || name.endsWith("MINECART")
            || name.equals("GLOW_ITEM_FRAME") || item == Material.ITEM_FRAME || item == Material.PAINTING
            || item == Material.ARMOR_STAND || item == Material.END_CRYSTAL;
    }

    private final Map<Player, Block> pendingNotices = new HashMap<>();

    // A failed placement may have no follow-up event. A stale fallback must not
    // restore a later click or a new connection with the same player UUID.
    private final Map<Player, Object> secondaryUse = new IdentityHashMap<>();

    private void beginSecondaryUse(Player player) {
        Object click = new Object();
        secondaryUse.put(player, click);
        nextTick(() -> {
            if (secondaryUse.get(player) == click) endSecondaryUse(player);
        });
        player.setSneaking(true);
    }

    private void endSecondaryUse(Player player) {
        if (secondaryUse.remove(player) == null) return;
        try {
            if (player.getCurrentInput().isSneak()) return;
        } catch (NoSuchMethodError | NoClassDefFoundError olderApi) {
            // Older servers expose no client input snapshot.
        }
        player.setSneaking(false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingNotices.remove(event.getPlayer());
        endSecondaryUse(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        endSecondaryUse(event.getEntity());
    }

    private static void nextTick(Runnable task) {
        Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("UltiTools"), task);
    }

    // Egg movement and ore lighting are synchronous. Note playback is queued by the world.
    private record Attack(Player player) {}
    private final Map<Block, Attack> attacks = new HashMap<>();

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEggMove(BlockFromToEvent event) {
        if (event.getBlock().getType() == Material.DRAGON_EGG) suppressAttack(event, event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onNote(NotePlayEvent event) {
        suppressAttack(event, event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOreLight(EntityChangeBlockEvent event) {
        Attack attack = attacks.get(event.getBlock());
        if (attack != null && attack.player().equals(event.getEntity())
                && event.getBlock().getType().name().endsWith("REDSTONE_ORE")) {
            attacks.remove(event.getBlock());
            event.setCancelled(true);
        }
    }

    private void suppressAttack(Cancellable event, Block block) {
        Attack attack = attacks.remove(block);
        if (attack != null) protect(event, attack.player(), block.getWorld(), Protection.INTERACT);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        endSecondaryUse(event.getPlayer());
        if (event.getItemStack() != null && event.getItemStack().getType() == Material.MILK_BUCKET) return;
        protect(event, event.getPlayer(), event.getBlock().getWorld(), Protection.BREAK);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCapture(PlayerBucketEntityEvent event) {
        endSecondaryUse(event.getPlayer());
        protect(event, event.getPlayer(), event.getEntity().getWorld(), Protection.BREAK);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent event) {
        endSecondaryUse(event.getPlayer());
        protect(event, event.getPlayer(), event.getBlock().getWorld(), Protection.PLACE);
    }

    private static boolean decoration(Entity entity) {
        return entity instanceof Painting || entity instanceof ItemFrame;
    }

    private static boolean vehicle(Entity entity) {
        return entity instanceof Boat || entity instanceof Minecart;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHang(HangingPlaceEvent event) {
        endSecondaryUse(event.getPlayer());
        if (decoration(event.getEntity())) {
            protect(event, event.getPlayer(), event.getEntity().getWorld(), Protection.PLACE);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDetach(HangingBreakByEntityEvent event) {
        if (decoration(event.getEntity())) {
            protect(event, event.getRemover(), event.getEntity().getWorld(), Protection.BREAK);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(EntityPlaceEvent event) {
        endSecondaryUse(event.getPlayer());
        Entity entity = event.getEntity();
        if (vehicle(entity) || entity instanceof ArmorStand || entity instanceof EnderCrystal) {
            protect(event, event.getPlayer(), entity.getWorld(), Protection.PLACE);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent event) {
        if (vehicle(event.getVehicle())) {
            protect(event, event.getAttacker(), event.getVehicle().getWorld(), Protection.BREAK);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProtectedDamage(EntityDamageByEntityEvent event) {
        Entity target = event.getEntity();
        if (target instanceof Player || target instanceof Enemy || event.getCause() == DamageCause.THORNS) return;
        if (target instanceof LivingEntity || decoration(target) || vehicle(target)) {
            protect(event, event.getDamager(), target.getWorld(), Protection.BREAK);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFrame(PlayerInteractEntityEvent event) {
        // Punching out an item goes through onProtectedDamage, independently of this right-click.
        if (event.getRightClicked() instanceof ItemFrame frame) {
            protect(event, event.getPlayer(), frame.getWorld(), Protection.INTERACT);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEquipment(PlayerArmorStandManipulateEvent event) {
        protect(event, event.getPlayer(), event.getRightClicked().getWorld(), Protection.INTERACT);
    }

    /**
     * Handle explosion protection for explosions with a source entity.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        protectFromExplosion(event.getLocation().getWorld(), event.blockList());
    }

    /**
     * The same protection for explosions without a source entity, such as beds and respawn anchors
     * (UltiKits/UltiWorlds#141). The bed or anchor is already removed at this point, so the event's block can
     * be air; its world is still the one the explosion is in.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        protectFromExplosion(event.getBlock().getWorld(), event.blockList());
    }

    private void protectFromExplosion(World world, List<Block> blocks) {
        if (world != null && worldService.getOrCreateSettings(world.getName()).isProtectExplosion()) {
            blocks.clear();
        }
    }
    
    /**
     * Handle PVP toggle: a player's hit on a player in a world with PvP off does no damage. The
     * attacker is told by {@link #onPlayerAttackAttempt}, not here: with the world's own PvP rule
     * off (applied on entering it), the server stops the hit before this event is handled
     * (UltiKits/UltiWorlds#23), so a message sent here never arrived.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (!(event.getDamager() instanceof Player)) return;
        
        World world = event.getEntity().getWorld();
        WorldSettings settings = worldService.getOrCreateSettings(world.getName());
        
        if (!settings.isPvpEnabled()) {
            event.setCancelled(true);
        }
    }

    /** Paper's attack-attempt event; present on Paper builds from November 2022 on (1.19.3 and later). */
    static final String ATTACK_ATTEMPT_EVENT = "io.papermc.paper.event.player.PrePlayerAttackEntityEvent";

    // The event's two accessors, looked up on the first attempt (the event class is not named here).
    private volatile Method attemptAttacked;
    private volatile Method attemptWillAttack;

    /**
     * Registers {@link #onPlayerAttackAttempt} for Paper's attack-attempt event, when the server has
     * it. The event is looked up by name and no method of this class names it: resolving a class's
     * methods resolves their parameter types, so naming a class the server lacks would stop this whole
     * listener from loading on an older server. There, nothing is registered and only the
     * PvP-disabled line is missing. The registration belongs to this listener, so the framework's
     * unregistration of this listener on module unload removes it too.
     */
    @PostConstruct
    public void registerAttackAttemptHandler() {
        Class<? extends Event> type = eventType(ATTACK_ATTEMPT_EVENT);
        Plugin host = Bukkit.getPluginManager().getPlugin("UltiTools");
        if (type == null || host == null) {
            return;
        }
        Bukkit.getPluginManager().registerEvent(type, this, EventPriority.MONITOR,
            (listener, event) -> onPlayerAttackAttempt(event), host, true);
    }

    /** The event class named {@code className}, or {@code null} when this server does not have it. */
    static Class<? extends Event> eventType(String className) {
        try {
            return Class.forName(className).asSubclass(Event.class);
        } catch (ClassNotFoundException | ClassCastException | LinkageError e) {
            return null;
        }
    }

    /**
     * Tells a player who swings at another player in a world with PvP off why the hit does
     * nothing. The attack attempt is announced before any damage logic, whatever stops the hit
     * afterwards, so the line reaches the attacker whenever the protection engages
     * (UltiKits/UltiWorlds#23).
     */
    void onPlayerAttackAttempt(Event event) {
        if (!(event instanceof PlayerEvent)) return;
        Entity attacked;
        boolean willAttack;
        try {
            if (attemptAttacked == null) {
                // willAttack first: a non-null attemptAttacked then implies both are set.
                attemptWillAttack = event.getClass().getMethod("willAttack");
                attemptAttacked = event.getClass().getMethod("getAttacked");
            }
            attacked = (Entity) attemptAttacked.invoke(event);
            willAttack = (Boolean) attemptWillAttack.invoke(event);
        } catch (ReflectiveOperationException | ClassCastException e) {
            return;
        }
        if (!willAttack || !(attacked instanceof Player)) return;

        World world = attacked.getWorld();
        WorldSettings settings = worldService.getOrCreateSettings(world.getName());

        if (!settings.isPvpEnabled()) {
            messages.send(((PlayerEvent) event).getPlayer(), messages.key("worlds.protection.pvp_disabled"));
        }
    }
    
    // ==================== Access Control ====================
    
    /**
     * Block teleport to blocked/locked worlds.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        World toWorld = event.getTo().getWorld();
        if (toWorld == null) return;
        
        // Skip if same world
        if (event.getFrom().getWorld() == toWorld) return;
        
        Player player = event.getPlayer();
        // The module itself is moving this player out of a world (UltiKits/UltiWorlds#148).
        if (worldService.claimMoveOut(player, event.getFrom().getWorld(), toWorld)) return;

        if (!worldService.canEnterWorld(player, toWorld.getName())) {
            event.setCancelled(true);
            
            WorldSettings settings = worldService.getOrCreateSettings(toWorld.getName());
            if (settings.isBlocked()) {
                messages.send(player, messages.key("worlds.error.world_blocked"));
            } else if (settings.isLocked()) {
                messages.send(player, messages.key("worlds.error.world_locked"));
            } else {
                messages.send(player, messages.key("worlds.error.no_permission"));
            }
        }
    }
    
    // ==================== World Rule Events ====================
    
    @EventHandler(priority = EventPriority.HIGH)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        SpawnReason reason = event.getSpawnReason();
        if (reason == SpawnReason.COMMAND || reason == SpawnReason.CUSTOM || reason == SpawnReason.BUCKET
                || reason == SpawnReason.SPAWNER_EGG || reason == SpawnReason.DISPENSE_EGG) {
            return;
        }

        World world = event.getLocation().getWorld();
        if (world == null) return;

        // The End fight needs its dragon to activate the exit portal after a kill.
        EntityType entityType = event.getEntityType();
        if (reason == SpawnReason.DEFAULT && entityType == EntityType.ENDER_DRAGON
                && world.getEnderDragonBattle() != null) {
            return;
        }

        Class<? extends Entity> type = entityType.getEntityClass();
        if (type == null) return;

        WorldSettings settings = worldService.getOrCreateSettings(world.getName());
        // Enemy takes precedence for mobs such as hoglins that also implement Animals.
        if (Enemy.class.isAssignableFrom(type)) {
            if (!settings.isMonstersEnabled()) event.setCancelled(true);
        } else if (Animals.class.isAssignableFrom(type) || WaterMob.class.isAssignableFrom(type)
                || Ambient.class.isAssignableFrom(type)) {
            if (!settings.isAnimalsEnabled()) event.setCancelled(true);
        }
    }
    
    @EventHandler
    public void onWeatherChange(WeatherChangeEvent event) {
        World world = event.getWorld();
        WorldSettings settings = worldService.getOrCreateSettings(world.getName());
        
        if (!settings.isWeatherEnabled() && event.toWeatherState()) {
            event.setCancelled(true);
        }
    }

    /**
     * Rain and thunder are two independent states, so disabled weather also keeps thunder from
     * starting; thunder stopping is always allowed (UltiKits/UltiWorlds#24).
     */
    @EventHandler
    public void onThunderChange(ThunderChangeEvent event) {
        WorldSettings settings = worldService.getOrCreateSettings(event.getWorld().getName());

        if (!settings.isWeatherEnabled() && event.toThunderState()) {
            event.setCancelled(true);
        }
    }
    
    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        worldService.resetEmptyWorldTimer(event.getWorld().getName());
    }

    @EventHandler
    public void onPlayerChangeWorld(PlayerChangedWorldEvent event) {
        endSecondaryUse(event.getPlayer());
        Player player = event.getPlayer();
        World world = player.getWorld();
        // An earlier join or world-change handler may already have redirected the player.
        worldService.resetEmptyWorldTimer(event.getFrom().getName());
        worldService.resetEmptyWorldTimer(world.getName());
        try {
            WorldSettings settings = worldService.getOrCreateSettings(world.getName());
            PvpRule.follow(world, settings);
        } finally {
            // The player has already crossed even if the destination settings are unavailable.
            if (inventoryService != null) {
                inventoryService.onWorldChange(player, event.getFrom(), world);
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        worldService.resetEmptyWorldTimer(event.getPlayer().getWorld().getName());
        if (inventoryService != null) {
            inventoryService.onJoin(event.getPlayer());
        }
    }
}
