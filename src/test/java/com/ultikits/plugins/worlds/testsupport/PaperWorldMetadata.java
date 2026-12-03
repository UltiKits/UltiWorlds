package com.ultikits.plugins.worlds.testsupport;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

public final class PaperWorldMetadata {
    private PaperWorldMetadata() {
    }

    public static void writeUuid(Path folder, UUID uuid) throws IOException {
        Path metadata = Files.createDirectories(folder.resolve("data/paper")).resolve("metadata.dat");
        try (var output = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(metadata)))) {
            output.writeByte(10);
            output.writeUTF("");
            output.writeByte(10);
            output.writeUTF("data");
            output.writeByte(11);
            output.writeUTF("uuid");
            output.writeInt(4);
            output.writeLong(uuid.getMostSignificantBits());
            output.writeLong(uuid.getLeastSignificantBits());
            output.writeByte(0);
            output.writeByte(0);
        }
    }
}
