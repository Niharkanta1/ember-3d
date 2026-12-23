package dev.ember3d.demo.levels;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The demo stands without the model pack (F3-117, criterion 5): nothing names it, and every file named is there. */
class NoPackTest {

    private static final Path ASSETS = Path.of("assets");

    @Test
    void nothingNamesThePack() throws IOException {
        try (Stream<Path> files = Files.walk(ASSETS)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                if (!ASSETS.relativize(file).startsWith("synty")) {
                    assertThat(Files.readString(file, StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT))
                            .as(file.toString()).doesNotContain("synty");
                }
            }
        }
    }

    @Test
    void everyFileOfTheManifestIsThere() throws IOException {
        List<String> lines = Files.readAllLines(ASSETS.resolve("manifest.json"));
        int found = 0;
        for (String line : lines) {
            if (line.contains("\"path\": \"")) {
                String path = line.replaceFirst(".*\"path\": \"([^\"]+)\".*", "$1");
                assertThat(ASSETS.resolve(path)).exists();
                found++;
            }
        }
        assertThat(found).isGreaterThan(60);
    }
}
