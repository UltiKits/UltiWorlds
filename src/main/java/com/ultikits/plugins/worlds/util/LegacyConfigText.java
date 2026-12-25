package com.ultikits.plugins.worlds.util;

import com.ultikits.plugins.worlds.entity.WorldSettings;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.Locale;
import java.util.regex.Pattern;

public final class LegacyConfigText {
    private static final Pattern UPPERCASE_CODE = Pattern.compile("&[A-FK-ORX]");
    private static final Pattern ITEM_STYLE_BOUNDARY = Pattern.compile("(?i)&x(?:&[0-9a-f]){6}|&[0-9a-fr]");

    private LegacyConfigText() {
    }

    public static Component text(String value) {
        String normalized = UPPERCASE_CODE.matcher(value).replaceAll(match -> match.group().toLowerCase(Locale.ROOT));
        return LegacyComponentSerializer.legacyAmpersand().deserialize(normalized);
    }

    /** A world's display name for chat, or its own name when it has none. */
    public static Component displayName(WorldSettings settings, String worldName) {
        return text(settings.getDisplayName() == null ? worldName : settings.getDisplayName());
    }

    public static Component itemText(String value) {
        var boundary = ITEM_STYLE_BOUNDARY.matcher(value);
        if (!boundary.find()) {
            return text(value);
        }

        int start = boundary.start();
        var result = Component.text().append(text(value.substring(0, start)));
        while (boundary.find()) {
            result.append(itemRun(value.substring(start, boundary.start())));
            start = boundary.start();
        }
        return result.append(itemRun(value.substring(start))).build().compact();
    }

    private static Component itemRun(String value) {
        return text(value).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String plain(Component value) {
        return PlainTextComponentSerializer.plainText().serialize(value);
    }
}
