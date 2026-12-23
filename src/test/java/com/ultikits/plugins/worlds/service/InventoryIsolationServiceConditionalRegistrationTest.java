package com.ultikits.plugins.worlds.service;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.config.WorldConfig;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.context.ConditionalRegistrationEvaluator;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import com.ultikits.ultitools.testkit.config.ConfigOverride;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(value = UltiWorlds.class, config = @ConfigOverride(module = UltiWorlds.class,
        entity = WorldConfig.class, key = IsolationConfigDriftFixture.KEY, value = "false"))
class InventoryIsolationServiceConditionalRegistrationTest extends IsolationConfigDriftFixture {
    @Test
    void coldStartEnabledFalseDoesNotRegisterTheService() {
        assertRegistration(false);
    }

    @Test
    void driftReportedForIsolationFlagFlippedOn() throws IOException {
        assertDrift(false, "enabled, but the component was not registered at startup", "create");
    }
}

@UltiToolsTest(value = UltiWorlds.class, config = @ConfigOverride(module = UltiWorlds.class,
        entity = WorldConfig.class, key = IsolationConfigDriftFixture.KEY, value = "true"))
class InventoryIsolationServiceEnabledTest extends IsolationConfigDriftFixture {
    @Autowired
    private InventoryIsolationService isolation;

    @Test
    void lossyLegacyListIsNotMigrated() throws IOException {
        var file = Path.of(module.getResourceFolderPath(), "config/worlds.yml").toFile();
        var yaml = YamlConfiguration.loadConfiguration(file);
        String groups = "world_isolation.shared_worlds";
        yaml.set("world_isolation.shared_world_ids_migrated", false);
        yaml.set(groups, java.util.Arrays.asList(null, "c,d"));
        yaml.save(file);
        config.reload();
        assertThat(config.getSharedWorldGroups()).containsExactly("c,d");

        isolation.init();

        assertThat(YamlConfiguration.loadConfiguration(file).getList(groups)).isEqualTo(java.util.Arrays.asList(null, "c,d"));
        assertThat(config.isSharedWorldIdsMigrated()).isFalse();
    }

    @Test
    void migratedIdsSurviveReorderingOnDisk() throws IOException {
        var file = Path.of(module.getResourceFolderPath(), "config/worlds.yml").toFile();
        var yaml = YamlConfiguration.loadConfiguration(file);
        String groups = "world_isolation.shared_worlds";
        assertThat(yaml.getBoolean("world_isolation.shared_world_ids_migrated")).isTrue();
        assertThat(yaml.getStringList(groups)).containsExactly("group_0=world,world_nether,world_the_end");

        yaml.set(groups, List.of("group_7=c,d", "group_0=world_nether,world"));
        yaml.save(file);
        config.reload();
        isolation.init();
        assertThat(isolation.getWorldGroup("world")).isEqualTo("group_0");
        assertThat(isolation.getWorldGroup("d")).isEqualTo("group_7");
    }

    @Test
    void coldStartEnabledTrueRegistersTheService() {
        assertRegistration(true);
    }

    @Test
    void driftReportedForIsolationFlagFlippedOff() throws IOException {
        assertDrift(true, "disabled, but the component is already registered", "remove");
    }
}

abstract class IsolationConfigDriftFixture {
    static final String KEY = "world_isolation.enabled";
    private static final String FILE = "config/worlds.yml";

    @Autowired
    UltiWorlds module;
    @Autowired
    WorldConfig config;

    void assertRegistration(boolean registered) {
        assertThat(config.isInventoryIsolation()).isEqualTo(registered);
        assertThat(isServiceRegistered()).isEqualTo(registered);
    }

    void assertDrift(boolean startedEnabled, String newState, String restartAction) throws IOException {
        assertRegistration(startedEnabled);
        List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING && record.getMessage().contains(InventoryIsolationService.class.getName())) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger logger = Logger.getLogger(ConditionalRegistrationEvaluator.class.getName());
        logger.addHandler(handler);
        try {
            module.reloadSelf();
            assertThat(warnings).isEmpty();
            setFlag(!startedEnabled);
            module.reloadSelf();
            assertThat(config.isInventoryIsolation()).isEqualTo(!startedEnabled);
            assertThat(isServiceRegistered()).isEqualTo(startedEnabled);
            assertThat(warnings).singleElement().satisfies(warning -> assertThat(warning)
                    .contains(InventoryIsolationService.class.getName())
                    .contains("(" + FILE + " -> " + KEY + ")")
                    .contains("now evaluates to " + newState)
                    .contains("a restart is required to " + restartAction + " the component."));
        } finally {
            logger.removeHandler(handler);
            setFlag(startedEnabled);
            module.reloadSelf();
        }
    }

    private boolean isServiceRegistered() {
        return !module.getBeanRegistry().getBeansOfType(InventoryIsolationService.class).isEmpty();
    }

    private void setFlag(boolean flag) throws IOException {
        var file = Path.of(module.getResourceFolderPath(), FILE).toFile();
        var yaml = YamlConfiguration.loadConfiguration(file);
        yaml.set(KEY, flag);
        yaml.save(file);
    }
}
