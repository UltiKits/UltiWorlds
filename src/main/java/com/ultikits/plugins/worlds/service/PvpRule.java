package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.entity.WorldSettings;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;

/** A world's own PvP rule, which other plugins and {@code /gamerule} change too. */
public final class PvpRule {

    /** Saved with the world, like the rule itself: this module turned the rule off. */
    private static final NamespacedKey TURNED_OFF = new NamespacedKey("ultiworlds", "pvp_turned_off");

    private PvpRule() {
    }

    public static void set(World world, boolean enabled) {
        world.setPVP(enabled);
        var data = world.getPersistentDataContainer();
        if (enabled) data.remove(TURNED_OFF);
        else data.set(TURNED_OFF, PersistentDataType.BOOLEAN, true);
    }

    /** Applies the setting, but leaves a rule that something else turned off as it is. */
    public static void follow(World world, WorldSettings settings) {
        if (!settings.isPvpEnabled() || world.getPersistentDataContainer().has(TURNED_OFF)) {
            set(world, settings.isPvpEnabled());
        }
    }

    /** Players can fight only while both the setting and the rule allow it. */
    public static boolean allows(World world, WorldSettings settings) {
        return settings.isPvpEnabled() && world.getPVP();
    }
}
