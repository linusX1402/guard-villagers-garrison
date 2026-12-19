package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.command.GuardInteractionEvents;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** A dedicated server must be able to load everything this step ships outside the {@code client} package. */
class NoClientClassesTest {
    private static Path classesDir(Class<?> any) throws URISyntaxException {
        return Path.of(any.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    @Test
    void commonClassesReferenceNoClientCode() throws IOException, URISyntaxException {
        Path root = classesDir(GarrisonNetwork.class);
        List<String> forbidden = List.of("net/minecraft/client", "net/neoforged/neoforge/client", "com/mojang/blaze3d");
        List<Path> scanned;
        try (Stream<Path> files = Files.walk(root)) {
            scanned = files.filter(p -> p.toString().replace('\\', '/').contains("/garrison/")
                    && p.toString().endsWith(".class")
                    && !p.toString().replace('\\', '/').contains("/garrison/client/")
                    && !p.toString().replace('\\', '/').contains("/garrison/mixin/client/")).toList(); // client-only mixins
        }
        assertTrue(scanned.size() > 40, "scanned the mod's common classes");
        assertNotNull(GuardInteractionEvents.class);
        for (Path file : scanned) {
            String text = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
            for (String f : forbidden) assertFalse(text.contains(f), file.getFileName() + " references " + f);
        }
    }
}
