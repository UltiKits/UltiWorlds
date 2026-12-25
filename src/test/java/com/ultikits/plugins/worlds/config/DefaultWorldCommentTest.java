package com.ultikits.plugins.worlds.config;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.i18n.CatalogueText;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@UltiToolsTest(UltiWorlds.class)
class DefaultWorldCommentTest {
    @Autowired
    private WorldConfig config;

    @ParameterizedTest
    @ValueSource(strings = {"Default world name", "默认世界名称", "Our arrival lobby"})
    void upgradesOnlyShippedComments(String comment) throws Exception {
        var plugin = config.getUltiToolsPlugin();
        String path = "config/default-world-upgrade.yml";
        var file = Path.of(plugin.getResourceFolderPath(), path);
        Files.writeString(file, "# " + comment + "\ndefault_world: lobby\n");

        WorldConfig upgraded = new WorldConfig(path);
        upgraded.init(plugin);

        String key = "worlds.config.default_world";
        String contents = Files.readString(file);
        assertThat(upgraded.getDefaultWorld()).isEqualTo("lobby");
        if (comment.equals("Our arrival lobby")) {
            assertThat(contents).contains("# " + comment);
        } else {
            assertThat(contents).containsAnyOf(CatalogueText.text("en", key), CatalogueText.text("zh", key));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "tp_to_world.enabled, Allow players to teleport between worlds",
            "tp_to_world.enabled, 允许玩家在世界间传送",
            "world_spawn.use_spawn_location, Teleport to world spawn instead of last location",
            "world_spawn.use_spawn_location, 传送到世界出生点，而非上次所在位置"})
    void replacesTheMisleadingCommentsOfExistingFiles(String key, String comment) throws Exception {
        var plugin = config.getUltiToolsPlugin();
        String path = "config/comment-upgrade.yml";
        var file = Path.of(plugin.getResourceFolderPath(), path);
        String[] keys = key.split("\\.");
        Files.writeString(file, keys[0] + ":\n  # " + comment + "\n  " + keys[1] + ": false\n");

        new WorldConfig(path).init(plugin);

        String text = "worlds.config." + key;
        assertThat(Files.readString(file)).doesNotContain(comment).contains(keys[1] + ": false")
                .containsAnyOf(CatalogueText.text("en", text), CatalogueText.text("zh", text));
    }
}
