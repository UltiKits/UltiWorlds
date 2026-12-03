package com.ultikits.plugins.worlds.commands;

import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Text;
import com.ultikits.plugins.worlds.conversation.WorldCreateConversation;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.gui.WorldDeleteConfirmPage;
import com.ultikits.plugins.worlds.gui.WorldListPage;
import com.ultikits.plugins.worlds.service.DeleteConfirmationWindow;
import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.abstracts.command.BaseCommandExecutor;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.annotations.command.*;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.ui.UiService;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Difficulty;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * World management command executor.
 * Migrated to BaseCommandExecutor with improved annotations.
 *
 * <p>Sender restriction: the class admits both players and the console only so that
 * {@code /world delete} can reach the console (UltiKits/UltiWorlds#19). Every other mapping carries
 * its own {@code @CmdTarget(PLAYER)} and so stays player-only, exactly as it was when the whole
 * class was player-only. A new mapping must carry one too unless the console is meant to reach it.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@CmdTarget(CmdTarget.CmdTargetType.BOTH)
@CmdExecutor(
    alias = {"world", "worlds"},
    permission = "ultiworlds.use",
    description = "worlds.command.description"
)
public class WorldCommand extends BaseCommandExecutor {

    /**
     * The options handled by the boolean-token parser in {@code set &lt;world&gt; &lt;option&gt; &lt;value&gt;}.
     */
    private static final List<String> BOOLEAN_OPTIONS = Arrays.asList(
            "pvp", "monsters", "animals", "weather", "hidden", "locked", "blocked",
            "autounload", "protectbreak", "protectplace", "protectinteract", "protectexplosion");

    @Autowired
    private Messages messages;

    @Autowired
    private UiService ui;

    @Autowired
    private Scheduler scheduler;

    @Autowired
    private WorldService worldService;


    /** The console's pending {@code /world delete} requests (UltiKits/UltiWorlds#19). */
    private final ConsoleDeleteConfirmations consoleDeleteConfirmations = new ConsoleDeleteConfirmations();

    // ==================== Basic Commands ====================
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "")
    public void openWorldList(@CmdSender Player player) {
        new WorldListPage(player, worldService, ui, scheduler, messages).open();
    }
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "list")
    public void listWorlds(@CmdSender Player player) {
        // The same filter the world list window applies: a world marked hidden is not listed
        // (UltiKits/UltiWorlds#48).
        List<World> worlds = worldService.getVisibleWorlds();
        
        messages.send(player, messages.key("worlds.world.list.header"), Arg.string("count", String.valueOf(worlds.size())));
        for (World world : worlds) {
            WorldSettings settings = worldService.getOrCreateSettings(world.getName());
            String displayName = settings.getDisplayName() != null ? settings.getDisplayName() : world.getName();
            messages.send(player, messages.key("worlds.world.list.item"),
                Arg.string("name", displayName),
                Arg.string("players", String.valueOf(world.getPlayers().size())));
        }
    }
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "tp <world>")
    @CmdCD(5)
    public void teleportToWorld(@CmdSender Player player, @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        if (!worldService.getConfig().isTpToWorldEnabled()) {
            messages.send(player, messages.key("worlds.world.tp.disabled"));
            return;
        }
        
        worldService.teleportToWorld(player, worldName);
    }
    
    // ==================== Create Commands ====================
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "wizard")
    public void startWizard(@CmdSender Player player) {
        if (!player.hasPermission("ultiworlds.admin.create")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        new WorldCreateConversation(worldService, messages, scheduler).beginConversation(player);
    }
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "create <name>")
    public void createWorld(@CmdSender Player player, @CmdParam("name") String name) {
        if (!player.hasPermission("ultiworlds.admin.create")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        if (Bukkit.getWorld(name) != null) {
            messages.send(player, messages.key("worlds.world.create.exists"), Arg.string("world", name));
            return;
        }
        
        messages.send(player, messages.key("worlds.world.create.creating"), Arg.string("world", name));
        
        if (worldService.createWorld(name, World.Environment.NORMAL, WorldType.NORMAL, null)) {
            messages.send(player, messages.key("worlds.world.create.success"), Arg.string("world", name));
        } else {
            messages.send(player, messages.key("worlds.world.create.failed"));
        }
    }
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "create <name> <type>")
    public void createWorldWithType(@CmdSender Player player,
                                    @CmdParam("name") String name,
                                    @CmdParam(value = "type", suggest = "suggestWorldTypes") String type) {
        if (!player.hasPermission("ultiworlds.admin.create")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        World.Environment environment;
        try {
            environment = World.Environment.valueOf(type.toUpperCase());
        } catch (Exception e) {
            messages.send(player, messages.key("worlds.world.create.invalid_type"));
            return;
        }
        
        messages.send(player, messages.key("worlds.world.create.creating"), Arg.string("world", name));
        
        if (worldService.createWorld(name, environment, WorldType.NORMAL, null)) {
            messages.send(player, messages.key("worlds.world.create.success"), Arg.string("world", name));
        } else {
            messages.send(player, messages.key("worlds.world.create.failed"));
        }
    }
    
    // ==================== Load/Unload Commands ====================
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "load <name>")
    public void loadWorld(@CmdSender Player player, @CmdParam(value = "name", suggest = "suggestSavedWorlds") String name) {
        if (!player.hasPermission("ultiworlds.admin.load")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }

        if (!WorldService.isFilesystemSafeWorldName(name)) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", name));
            return;
        }
        if (Bukkit.getWorld(name) == null && !worldService.hasLoadableWorld(name)) {
            messages.send(player, messages.key("worlds.world.storage_unverified"), Arg.string("world", name));
            return;
        }

        if (worldService.loadWorld(name)) {
            messages.send(player, messages.key("worlds.world.load.success"), Arg.string("world", name));
        } else {
            messages.send(player, messages.key("worlds.world.load.failed"));
        }
    }
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "unload <name>")
    public void unloadWorld(@CmdSender Player player, @CmdParam(value = "name", suggest = "suggestWorlds") String name) {
        if (!player.hasPermission("ultiworlds.admin.unload")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        // Case-insensitive on purpose: CraftServer#getWorld resolves its argument as
        // name.toLowerCase(Locale.ROOT), so an exact comparison here lets "/world unload LOBBY"
        // past the guard and then unloads the real "lobby".
        if (name.equalsIgnoreCase(worldService.getConfig().getDefaultWorld())) {
            messages.send(player, messages.key("worlds.world.unload.default"));
            return;
        }
        
        if (worldService.unloadWorld(name, true)) {
            messages.send(player, messages.key("worlds.world.unload.success"), Arg.string("world", name));
        } else {
            messages.send(player, messages.key("worlds.world.unload.failed"));
        }
    }
    
    @CmdMapping(format = "delete <name>")
    public void deleteWorld(@CmdSender CommandSender sender, @CmdParam(value = "name", suggest = "suggestSavedWorlds") String name) {
        // The class admits any non-player sender, but this command is opened to the server console
        // only (UltiKits/UltiWorlds#19): a command block, a minecart or an /execute proxy repeating
        // the same line would otherwise confirm a deletion with no one at the keyboard.
        boolean fromConsole = sender instanceof ConsoleCommandSender;
        if (!(sender instanceof Player) && !fromConsole) {
            messages.send(sender, messages.key("worlds.world.delete.sender_not_allowed"));
            return;
        }

        if (!passesDeleteChecks(sender, name)) {
            // A refused request or repeat never leaves a console confirmation behind for a later
            // repeat to use: after a refusal the console starts again from the first request.
            if (fromConsole) {
                consoleDeleteConfirmations.discard(sender.getName(), name);
            }
            return;
        }

        if (sender instanceof Player) {
            // Deleting a world cannot be undone, so this command only asks: the deletion happens
            // when the player presses confirm on this page, and cancelling or closing it deletes
            // nothing (UltiKits/UltiWorlds#19). The page repeats the refusals above at that
            // moment, because the world's protection or the player's permission can change while
            // it is open.
            new WorldDeleteConfirmPage((Player) sender, worldService, name, ui, scheduler, messages).open();
            return;
        }

        // The console cannot use the page, so it confirms by repeating this exact command within
        // the window. Every check above has run again on the repeat before this point.
        // The window and the record of deletions are the ones the player's page uses: a request
        // made before this module deleted a world by this name confirms nothing.
        ConsoleDeleteConfirmations.Outcome outcome = consoleDeleteConfirmations.confirm(
            sender.getName(), name, worldService.getDeleteConfirmationWindow());
        if (outcome != ConsoleDeleteConfirmations.Outcome.CONFIRMED) {
            if (outcome == ConsoleDeleteConfirmations.Outcome.INVALIDATED) {
                messages.send(sender, messages.key("worlds.world.delete.invalidated"), Arg.string("world", name));
            }
            messages.send(sender, messages.key("worlds.world.delete.confirm_console"),
                Arg.string("world", name),
                Arg.string("seconds", String.valueOf(DeleteConfirmationWindow.WINDOW_SECONDS)));
            return;
        }

        messages.send(sender, messages.key("worlds.world.delete.deleting"), Arg.string("world", name));
        if (worldService.deleteWorld(name)) {
            messages.send(sender, messages.key("worlds.world.delete.success"), Arg.string("world", name));
        } else {
            messages.send(sender, messages.key("worlds.world.delete.failed"));
        }
    }

    /**
     * Every refusal {@code /world delete} makes, for either sender, in the order it makes them;
     * sends the refusal and returns {@code false} at the first one that applies. Runs on the
     * console's first request and again on its repeat.
     */
    private boolean passesDeleteChecks(CommandSender sender, String name) {
        if (!sender.hasPermission("ultiworlds.admin.delete")) {
            messages.send(sender, messages.key("worlds.error.no_permission"));
            return false;
        }

        if (!requireKnownWorldStorage(sender, name)) {
            return false;
        }

        // Case-insensitive for the same reason as the unload guard above, and additionally so
        // that "/world delete WORLD" is not told it is "listed in protected_worlds" when the real
        // reason is that it is the default world -- a statement about the operator's own
        // configuration has to be true.
        if (name.equalsIgnoreCase(worldService.getConfig().getDefaultWorld())) {
            messages.send(sender, messages.key("worlds.world.delete.default"));
            return false;
        }

        // WorldService#deleteWorld refuses this on its own -- asking here only decides WHICH
        // message the sender gets, so that a protected world is not reported as a generic failure.
        if (worldService.isDeleteProtected(name)) {
            messages.send(sender, messages.key("worlds.world.delete.protected"), Arg.string("world", name));
            return false;
        }
        return true;
    }
    
    // ==================== Settings Commands ====================
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "set <world> <option> <value>")
    public void setWorldOption(@CmdSender Player player,
                               @CmdParam(value = "world", suggest = "suggestWorlds") String worldName,
                               @CmdParam(value = "option", suggest = "suggestOptions") String option,
                               @CmdParam(value = "value", suggest = "suggestBooleans") String value) {
        if (!player.hasPermission("ultiworlds.admin.settings")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return;
        }
        
        Boolean boolValue = null;
        if (BOOLEAN_OPTIONS.contains(option.toLowerCase())) {
            if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("on") || value.equals("1")) {
                boolValue = Boolean.TRUE;
            } else if (value.equalsIgnoreCase("false") || value.equalsIgnoreCase("off") || value.equals("0")) {
                boolValue = Boolean.FALSE;
            } else {
                messages.send(player, messages.key("worlds.error.invalid_value"));
                return;
            }
        }

        // Only the field this option names is changed, on the row as stored now, and written
        // conditionally: another server's change to any other setting of this world is kept
        // (UltiKits/UltiWorlds#55).
        final boolean flag = Boolean.TRUE.equals(boolValue);
        Consumer<WorldSettings> change;
        // Applied to the world only after the change: the change's first read of a world's settings
        // applies the stored difficulty to the world, and would put the old value back.
        Difficulty newDifficulty = null;
        switch (option.toLowerCase()) {
            case "pvp":
                change = settings -> settings.setPvpEnabled(flag);
                break;
            case "monsters":
                change = settings -> settings.setMonstersEnabled(flag);
                break;
            case "animals":
                change = settings -> settings.setAnimalsEnabled(flag);
                break;
            case "weather":
                change = settings -> settings.setWeatherEnabled(flag);
                break;
            case "hidden":
                change = settings -> settings.setHidden(flag);
                break;
            case "locked":
                change = settings -> settings.setLocked(flag);
                break;
            case "blocked":
                change = settings -> settings.setBlocked(flag);
                break;
            case "autounload":
                change = settings -> settings.setAutoUnload(flag);
                break;
            case "protectbreak":
                change = settings -> settings.setProtectBreak(flag);
                break;
            case "protectplace":
                change = settings -> settings.setProtectPlace(flag);
                break;
            case "protectinteract":
                change = settings -> settings.setProtectInteract(flag);
                break;
            case "protectexplosion":
                change = settings -> settings.setProtectExplosion(flag);
                break;
            case "displayname":
            case "name":
                change = settings -> settings.setDisplayName(value);
                break;
            case "description":
            case "desc":
                change = settings -> settings.setDescription(value);
                break;
            case "icon":
                // A name that is no item was stored and silently shown as the default icon.
                Material icon = Material.matchMaterial(value);
                if (icon == null || !icon.isItem()) {
                    messages.send(player, messages.key("worlds.world.set.invalid_icon"), Arg.string("value", value));
                    return;
                }
                change = settings -> settings.setIcon(icon.name());
                break;
            case "difficulty":
                try {
                    Difficulty diff = Difficulty.valueOf(value.toUpperCase());
                    change = settings -> settings.setDifficulty(diff.name());
                    newDifficulty = diff;
                } catch (IllegalArgumentException e) {
                    messages.send(player, messages.key("worlds.error.invalid_difficulty"));
                    return;
                }
                break;
            default:
                messages.send(player, messages.key("worlds.world.set.invalid_option"));
                return;
        }
        
        worldService.changeSettings(world.getName(), change);
        // A thrown storage failure must not leave the live flag ahead of the held settings (#58).
        // A returned memory-only change still applies, preserving changeSettings' fallback contract.
        if (option.equalsIgnoreCase("pvp")) {
            world.setPVP(flag);
        }
        if (newDifficulty != null) {
            World w = Bukkit.getWorld(worldName);
            if (w != null) {
                w.setDifficulty(newDifficulty);
            }
        }
        // One pass: a value (a description, say) is shown as written, never rescanned for {WORLD}.
        messages.send(player, messages.key("worlds.world.set.success"),
            Arg.string("option", option),
            Arg.string("value", value),
            Arg.string("world", worldName));
    }
    
    // ==================== Protection Commands ====================
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "protect <world>")
    public void protectWorld(@CmdSender Player player, @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        if (!player.hasPermission("ultiworlds.admin.protect")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return;
        }
        
        worldService.changeSettings(world.getName(), WorldSettings::enableFullProtection);
        
        messages.send(player, messages.key("worlds.world.protect.enabled"), Arg.string("world", worldName));
    }
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "unprotect <world>")
    public void unprotectWorld(@CmdSender Player player, @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        if (!player.hasPermission("ultiworlds.admin.protect")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return;
        }
        
        worldService.changeSettings(world.getName(), WorldSettings::disableAllProtection);
        
        messages.send(player, messages.key("worlds.world.protect.disabled"), Arg.string("world", worldName));
    }
    
    // ==================== Block Commands ====================
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "block <world>")
    public void blockWorld(@CmdSender Player player, @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        if (!player.hasPermission("ultiworlds.admin.block")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return;
        }
        
        worldService.changeSettings(world.getName(), settings -> settings.setBlocked(true));
        
        // Kick all players from the world
        World defaultWorld = Bukkit.getWorld(worldService.getConfig().getDefaultWorld());
        if (defaultWorld == null) {
            defaultWorld = Bukkit.getWorlds().get(0);
        }
        
        for (Player p : world.getPlayers()) {
            p.teleport(defaultWorld.getSpawnLocation());
            messages.send(p, messages.key("worlds.world.block.kicked"), Arg.string("world", worldName));
        }
        
        messages.send(player, messages.key("worlds.world.block.enabled"), Arg.string("world", worldName));
    }
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "unblock <world>")
    public void unblockWorld(@CmdSender Player player, @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        if (!player.hasPermission("ultiworlds.admin.block")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return;
        }
        
        worldService.changeSettings(world.getName(), settings -> settings.setBlocked(false));
        
        messages.send(player, messages.key("worlds.world.block.disabled"), Arg.string("world", worldName));
    }
    
    // ==================== Other Commands ====================
    
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "setspawn")
    public void setWorldSpawn(@CmdSender Player player) {
        if (!player.hasPermission("ultiworlds.admin.setspawn")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }
        
        worldService.setWorldSpawn(player.getWorld().getName(), player.getLocation());
        messages.send(player, messages.key("worlds.world.setspawn.success"), Arg.string("world", player.getWorld().getName()));
    }
    
    // ==================== Difficulty Command ====================

    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "difficulty <world> <level>")
    public void setDifficulty(@CmdSender Player player,
                              @CmdParam(value = "world", suggest = "suggestWorlds") String worldName,
                              @CmdParam(value = "level", suggest = "suggestDifficulties") String level) {
        if (!player.hasPermission("ultiworlds.admin.settings")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }

        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            messages.send(player, messages.key("worlds.error.world_not_found"), Arg.string("world", worldName));
            return;
        }

        Difficulty difficulty;
        try {
            difficulty = Difficulty.valueOf(level.toUpperCase());
        } catch (IllegalArgumentException e) {
            messages.send(player, messages.key("worlds.error.invalid_difficulty"));
            return;
        }

        worldService.changeSettings(world.getName(), settings -> settings.setDifficulty(difficulty.name()));
        world.setDifficulty(difficulty);

        messages.send(player, messages.key("worlds.success.difficulty_set"),
            Arg.string("value", difficulty.name()),
            Arg.string("world", worldName));
    }

    // ==================== Post-Teleport Command Management ====================

    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "postcmd <world> add <command...>")
    public void addPostCmd(@CmdSender Player player,
                           @CmdParam(value = "world", suggest = "suggestWorlds") String worldName,
                           @CmdParam("command") String[] command) {
        if (!player.hasPermission("ultiworlds.admin.settings")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }

        if (!requireWorld(player, worldName)) {
            return;
        }

        // Varargs binding hands back a zero-length array (never null) when the caller supplied no
        // trailing words -- see BaseCommandExecutor#parseParameterValue -- so an empty join is the
        // signal to refuse, not a NullPointerException to guard against.
        String joinedCommand = String.join(" ", command);
        if (joinedCommand.isEmpty()) {
            messages.send(player, messages.key("worlds.error.invalid_value"));
            return;
        }

        // Appended to the list as stored now, so a command another server added is kept.
        worldService.changeSettings(serverNameOf(worldName), settings -> {
            String existing = settings.getPostTeleportCommands();
            if (existing == null || existing.isEmpty()) {
                settings.setPostTeleportCommands(joinedCommand);
            } else {
                settings.setPostTeleportCommands(existing + "\n" + joinedCommand);
            }
        });

        messages.send(player, messages.key("worlds.success.post_cmd_added"), Arg.string("world", worldName));
    }

    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "postcmd <world> list")
    public void listPostCmd(@CmdSender Player player,
                            @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        if (!player.hasPermission("ultiworlds.admin.settings")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }

        if (!requireWorld(player, worldName)) {
            return;
        }

        WorldSettings settings = worldService.getOrCreateSettings(serverNameOf(worldName));
        String commands = settings.getPostTeleportCommands();

        messages.send(player, messages.key("worlds.success.post_cmd_list_header"), Arg.string("world", worldName));
        if (commands == null || commands.isEmpty()) {
            messages.send(player, messages.key("worlds.success.post_cmd_empty"));
        } else {
            for (String cmd : commands.split("\\n")) {
                messages.send(player, messages.key("worlds.success.post_cmd_list_item"), Arg.string("command", cmd.trim()));
            }
        }
    }

    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "postcmd <world> clear")
    public void clearPostCmd(@CmdSender Player player,
                             @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        if (!player.hasPermission("ultiworlds.admin.settings")) {
            messages.send(player, messages.key("worlds.error.no_permission"));
            return;
        }

        if (!requireWorld(player, worldName)) {
            return;
        }

        worldService.changeSettings(serverNameOf(worldName), settings -> settings.setPostTeleportCommands(null));

        messages.send(player, messages.key("worlds.success.post_cmd_cleared"), Arg.string("world", worldName));
    }

    // ==================== Info Command ====================

    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "info")
    public void worldInfo(@CmdSender Player player) {
        showInfo(player, player.getWorld());
    }

    /**
     * {@code /world info <world>}: the same lines for a named loaded world (UltiKits/UltiWorlds#17).
     *
     * @param player    the sender
     * @param worldName the world to show
     */
    @CmdTarget(CmdTarget.CmdTargetType.PLAYER)
    @CmdMapping(format = "info <world>")
    public void worldInfo(@CmdSender Player player,
                          @CmdParam(value = "world", suggest = "suggestWorlds") String worldName) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return;
        }
        showInfo(player, world);
    }

    /**
     * Every setting a world stores, one line each: all twelve flags by name, so each can be read
     * back after {@code /world set} (UltiKits/UltiWorlds#17).
     */
    private void showInfo(Player player, World world) {
        WorldSettings settings = worldService.getOrCreateSettings(world.getName());

        messages.send(player, messages.key("worlds.world.info.header"));
        messages.send(player, messages.key("worlds.world.info.name"), Arg.string("value", world.getName()));
        messages.send(player, messages.key("worlds.world.info.displayname"),
            Arg.string("value", settings.getDisplayName() != null ? settings.getDisplayName() : world.getName()));
        messages.send(player, messages.key("worlds.world.info.environment"), Arg.string("value", world.getEnvironment().name()));
        messages.send(player, messages.key("worlds.world.info.seed"), Arg.string("value", String.valueOf(world.getSeed())));
        messages.send(player, messages.key("worlds.world.info.players"),
            Arg.string("value", String.valueOf(world.getPlayers().size())));
        messages.send(player, messages.key("worlds.world.info.difficulty"),
            Arg.string("value", String.valueOf(world.getDifficulty())));
        messages.send(player, messages.key("worlds.world.info.pvp"),
            Arg.text("value", settings.isPvpEnabled() ? Text.of(messages.key("worlds.common.enabled")) : Text.of(messages.key("worlds.common.disabled"))));
        messages.send(player, messages.key("worlds.world.info.monsters"),
            Arg.text("value", settings.isMonstersEnabled() ? Text.of(messages.key("worlds.common.enabled")) : Text.of(messages.key("worlds.common.disabled"))));
        messages.send(player, messages.key("worlds.world.info.animals"), Arg.text("value", enabled(settings.isAnimalsEnabled())));
        messages.send(player, messages.key("worlds.world.info.weather"), Arg.text("value", enabled(settings.isWeatherEnabled())));
        messages.send(player, messages.key("worlds.world.info.protect_break"), Arg.text("value", enabled(settings.isProtectBreak())));
        messages.send(player, messages.key("worlds.world.info.protect_place"), Arg.text("value", enabled(settings.isProtectPlace())));
        messages.send(player, messages.key("worlds.world.info.protect_interact"),
            Arg.text("value", enabled(settings.isProtectInteract())));
        messages.send(player, messages.key("worlds.world.info.protect_explosion"),
            Arg.text("value", enabled(settings.isProtectExplosion())));
        messages.send(player, messages.key("worlds.world.info.hidden"), Arg.text("value", yes(settings.isHidden())));
        messages.send(player, messages.key("worlds.world.info.locked"), Arg.text("value", yes(settings.isLocked())));
        messages.send(player, messages.key("worlds.world.info.blocked"), Arg.text("value", yes(settings.isBlocked())));
        messages.send(player, messages.key("worlds.world.info.auto_unload"), Arg.text("value", yes(settings.isAutoUnload())));
    }

    private Text enabled(boolean value) {
        return value ? Text.of(messages.key("worlds.common.enabled")) : Text.of(messages.key("worlds.common.disabled"));
    }

    private Text yes(boolean value) {
        return value ? Text.of(messages.key("worlds.common.yes")) : Text.of(messages.key("worlds.common.no"));
    }
    
    public void help(Player player) {
        messages.send(player, messages.key("worlds.help.header"));
        messages.send(player, messages.key("worlds.help.list"));
        messages.send(player, messages.key("worlds.help.tp"));
        messages.send(player, messages.key("worlds.help.info"));
        messages.send(player, messages.key("worlds.help.wizard"));
        
        if (player.hasPermission("ultiworlds.admin")) {
            messages.send(player, messages.key("worlds.help.admin_header"));
            messages.send(player, messages.key("worlds.help.create"));
            messages.send(player, messages.key("worlds.help.load"));
            messages.send(player, messages.key("worlds.help.unload"));
            messages.send(player, messages.key("worlds.help.delete"));
            messages.send(player, messages.key("worlds.help.setspawn"));
            messages.send(player, messages.key("worlds.help.set"));
            messages.send(player, messages.key("worlds.help.protect"));
            messages.send(player, messages.key("worlds.help.block"));
            messages.send(player, messages.key("worlds.command.help.unprotect"));
            messages.send(player, messages.key("worlds.command.help.unblock"));
            messages.send(player, messages.key("worlds.command.help.difficulty"));
            messages.send(player, messages.key("worlds.command.help.postcmd"));
        }
    }
    
    @Override
    protected void handleHelp(CommandSender sender) {
        if (sender instanceof Player) {
            help((Player) sender);
            return;
        }
        if (!(sender instanceof ConsoleCommandSender)) {
            messages.send(sender, messages.key("worlds.world.delete.sender_not_allowed"));
            return;
        }
        messages.send(sender, messages.key("worlds.help.header"));
        messages.send(sender, messages.key("worlds.help.delete_console"),
            Arg.string("seconds", String.valueOf(DeleteConfirmationWindow.WINDOW_SECONDS)));
    }
    
    // ==================== Suggestion Methods ====================
    
    /**
     * Suggest world names for tab completion.
     */
    public List<String> suggestWorlds(Player player, String input) {
        return Bukkit.getWorlds().stream()
            .map(World::getName)
            .filter(name -> name.toLowerCase().startsWith(input.toLowerCase()))
            .collect(Collectors.toList());
    }
    
    public List<String> suggestSavedWorlds(CommandSender sender, String input) {
        String prefix = input.toLowerCase(Locale.ROOT);
        return Stream.concat(Bukkit.getWorlds().stream().map(World::getName), worldService.recordedWorldNames().stream())
                .distinct()
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                .toList();
    }

    /**
     * Suggest world types for tab completion.
     */
    public List<String> suggestWorldTypes(Player player, String input) {
        return Arrays.asList("NORMAL", "NETHER", "THE_END").stream()
            .filter(type -> type.toLowerCase().startsWith(input.toLowerCase()))
            .collect(Collectors.toList());
    }
    
    /**
     * Suggest setting options for tab completion.
     */
    public List<String> suggestOptions(Player player, String input) {
        return Arrays.asList("pvp", "monsters", "animals", "weather", "hidden",
            "locked", "blocked", "autoUnload", "protectBreak", "protectPlace", "protectInteract",
            "protectExplosion", "displayname", "description", "icon", "difficulty").stream()
            .filter(opt -> opt.toLowerCase().startsWith(input.toLowerCase()))
            .collect(Collectors.toList());
    }
    
    /**
     * Suggest boolean values for tab completion.
     */
    public List<String> suggestBooleans(Player player, String input) {
        return Arrays.asList("true", "false", "on", "off").stream()
            .filter(val -> val.startsWith(input.toLowerCase()))
            .collect(Collectors.toList());
    }

    /**
     * Suggest difficulty levels for tab completion.
     */
    public List<String> suggestDifficulties(Player player, String input) {
        return Arrays.asList("PEACEFUL", "EASY", "NORMAL", "HARD").stream()
            .filter(d -> d.toLowerCase().startsWith(input.toLowerCase()))
            .collect(Collectors.toList());
    }
    
    /**
     * The server's own spelling of a world name the operator typed. {@code Bukkit#getWorld} resolves
     * a name ignoring case, but a world's settings are stored, cached and read by
     * {@code World#getName()}, so every command that touches settings must key them by this
     * spelling, never by the text as typed (UltiKits/UltiWorlds#46). The typed text is returned
     * unchanged when it names no loaded world.
     */
    private static String serverNameOf(String typedName) {
        World world = Bukkit.getWorld(typedName);
        return world != null ? world.getName() : typedName;
    }

    /**
     * Refuse a name that is not filesystem-safe, or that does not name a loaded world. Sends the
     * same refusal message the other validating handlers already send.
     *
     * <p>This deliberately does not apply the creation wizard's narrower alphanumeric/length
     * naming convention ({@link WorldCreateConversation#WORLD_NAME_PATTERN}): the world this checks
     * already exists, so it may have been named before the wizard shipped, or by other tooling.
     * See {@link WorldService#isFilesystemSafeWorldName(String)}.
     *
     * @return true if the caller should continue, false if a refusal was already sent
     */
    private boolean requireWorld(Player player, String worldName) {
        if (!WorldService.isFilesystemSafeWorldName(worldName)
                || Bukkit.getWorld(worldName) == null) {
            messages.send(player, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return false;
        }
        return true;
    }

    private boolean requireKnownWorldStorage(CommandSender sender, String worldName) {
        if (!WorldService.isFilesystemSafeWorldName(worldName)) {
            messages.send(sender, messages.key("worlds.world.not_found"), Arg.string("world", worldName));
            return false;
        }
        if (Bukkit.getWorld(worldName) == null && !worldService.hasRecordedWorld(worldName)) {
            messages.send(sender, messages.key("worlds.world.storage_unverified"), Arg.string("world", worldName));
            return false;
        }
        return true;
    }

}
