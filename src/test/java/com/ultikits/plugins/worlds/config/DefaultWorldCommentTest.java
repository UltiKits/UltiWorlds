package com.ultikits.plugins.worlds.config;

import com.ultikits.plugins.worlds.UltiWorlds;
import com.ultikits.plugins.worlds.i18n.CatalogueText;
import com.ultikits.ultitools.annotations.Autowired;
import com.ultikits.ultitools.testkit.UltiToolsTest;
import org.junit.jupiter.params.ParameterizedTest;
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
}
