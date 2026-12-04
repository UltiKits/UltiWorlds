package com.ultikits.plugins.worlds.util;

import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.MessageKey;
import com.ultikits.ultitools.text.Messages;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public final class WorldText {
    private WorldText() {
    }

    public static String plain(Messages messages, MessageKey key, Arg... args) {
        return PlainTextComponentSerializer.plainText().serialize(messages.render(key, Audience.empty(), args));
    }
}
