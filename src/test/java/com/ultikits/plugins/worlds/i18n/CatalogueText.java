package com.ultikits.plugins.worlds.i18n;

import com.ultikits.plugins.worlds.i18n.UltiWorldsLanguageCatalogueTest.Catalogue;

import org.mockito.stubbing.Answer;

import java.util.Map;

/**
 * Provides raw catalogue values to tests that validate translation definitions rather than rendering.
 */
public final class CatalogueText {

    private CatalogueText() {
    }

    /** The catalogue for {@code code} ({@code "en"} or {@code "zh"}) as a key-to-text map. */
    public static Map<String, String> entries(String code) {
        try {
            for (Catalogue c : UltiWorldsLanguageCatalogueTest.loadModuleCatalogues()) {
                if (c.code.equals(code)) {
                    return c.entries;
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("cannot read the module's catalogues", e);
        }
        throw new IllegalArgumentException("no catalogue for language " + code);
    }

    /** The text {@code key} has in {@code code}'s catalogue; fails loudly when the key is missing. */
    public static String text(String code, String key) {
        String text = entries(code).get(key);
        if (text == null) {
            throw new AssertionError("messages/" + code + " has no key " + key);
        }
        return text;
    }

    /** Looks up a raw template without rendering arguments. */
    public static Answer<String> answer(String code) {
        Map<String, String> entries = entries(code);
        return invocation -> {
            String key = invocation.getArgument(invocation.getArguments().length - 1);
            return entries.getOrDefault(key, key);
        };
    }
}
