package com.ultikits.plugins.worlds;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks literal Messages keys in both packaged languages. The AST-based catalogue test covers
 * dynamic keys, annotation keys and argument parity separately.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@DisplayName("Language key coverage")
class LanguageKeyCoverageTest {

    private static final Path SOURCE_ROOT = Paths.get("src", "main", "java");
    private static final Pattern MESSAGE_CALL = Pattern.compile("messages\\.key\\(\"([^\"]+)\"\\)");

    @Test
    @DisplayName("Every literal Messages key resolves in messages/en.yml")
    void everyReferencedKeyResolvesInEnglish() throws IOException {
        assertAllReferencedKeysResolveIn("messages/en.yml");
    }

    @Test
    @DisplayName("Every literal Messages key resolves in messages/zh.yml")
    void everyReferencedKeyResolvesInChinese() throws IOException {
        assertAllReferencedKeysResolveIn("messages/zh.yml");
    }

    private void assertAllReferencedKeysResolveIn(String resourceName) throws IOException {
        Set<String> referencedKeys = collectReferencedKeys();
        assertThat(referencedKeys)
                .as("messages.key(\"...\") call sites found under " + SOURCE_ROOT)
                .isNotEmpty();

        Map<String, Object> resolvedKeys = loadFlattenedLangFile(resourceName);

        Set<String> missing = new TreeSet<>();
        for (String key : referencedKeys) {
            if (!resolvedKeys.containsKey(key)) {
                missing.add(key);
            }
        }

        assertThat(missing)
                .as("keys called via messages.key(...) in src/main/java but absent from " + resourceName)
                .isEmpty();
    }

    private Set<String> collectReferencedKeys() throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        try (Stream<Path> paths = Files.walk(SOURCE_ROOT)) {
            paths.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> {
                        try {
                            String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
                            Matcher matcher = MESSAGE_CALL.matcher(content);
                            while (matcher.find()) {
                                keys.add(matcher.group(1));
                            }
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
        }
        return keys;
    }

    private Map<String, Object> loadFlattenedLangFile(String resourceName) throws IOException {
        Map<String, Object> flattened = new LinkedHashMap<>();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resourceName)) {
            assertThat(in).as("resource " + resourceName + " on the test classpath").isNotNull();
            Yaml yaml = new Yaml();
            Object raw = yaml.load(in);
            flatten("", raw, flattened);
        }
        return flattened;
    }

    /**
     * Flattens nested YAML mappings into dot-separated keys. Deliberately reads keys via {@code
     * Map<?, ?>} rather than {@code Map<String, Object>}: SnakeYAML's default (YAML 1.1) resolver
     * parses a handful of bare mapping keys already present in both lang files ({@code common.on} /
     * {@code common.off}) as {@link Boolean}, not {@link String}. Neither key is referenced by any
     * {@code i18n(...)} call site in this module, so this is a pre-existing quirk of the fixture,
     * not something this fix touches — {@code String.valueOf(...)} on the key just needs to not
     * throw for it, not reproduce SnakeYAML's own string form of "on"/"off".
     */
    private void flatten(String prefix, Object node, Map<String, Object> out) {
        if (!(node instanceof Map)) {
            out.put(prefix, node);
            return;
        }
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) node).entrySet()) {
            String keySegment = String.valueOf(entry.getKey());
            String key = prefix.isEmpty() ? keySegment : prefix + "." + keySegment;
            flatten(key, entry.getValue(), out);
        }
    }
}
