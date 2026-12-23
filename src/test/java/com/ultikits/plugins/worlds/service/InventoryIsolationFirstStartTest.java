package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.config.ConfigOverride;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the configuration file as the module's start left it, so nothing in this class may change it. */
@UltiToolsTest(value = UltiWorlds.class, config = @ConfigOverride(module = UltiWorlds.class,
        entity = WorldConfig.class, key = "world_isolation.enabled", value = "true"))
class InventoryIsolationFirstStartTest {
    @Autowired
    private UltiWorlds module;

    @Test
    void firstStartWritesTheGroupIdsWithoutBlockingTheFrameworksOwnConfigurationWrite() throws IOException {
        var file = Path.of(module.getResourceFolderPath(), "config/worlds.yml");
        assertThat(YamlConfiguration.loadConfiguration(file.toFile()).getStringList("world_isolation.shared_worlds"))
                .containsExactly("group_0=world,world_nether,world_the_end");
        // The shipped file has no comment above shared_worlds: the framework adds it in the write that
        // follows bean creation, and drops that write if the file changed in the meantime.
        assertThat(Files.readString(file)).contains("# Shared inventories (group_0=world,world_nether).");
    }
}
