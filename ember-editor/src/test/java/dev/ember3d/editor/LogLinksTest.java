package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.LogLevel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Log panel's lines and what can be clicked in them (F3-118). */
class LogLinksTest {

    private static final Path PLAYER = Path.of("Player.java");
    private static final LogLinks.Names NAMES = new LogLinks.Names() {
        @Override
        public boolean isAsset(String id) {
            return Set.of("map.yard", "crate").contains(id);
        }

        @Override
        public Path file(String name) {
            return name.equals("Player.java") || name.equals("maps/yard.map.json") ? Path.of(name) : null;
        }
    };

    private static List<String> found(String line) {
        return LogLinks.find(line, NAMES).stream().map(l -> line.substring(l.from(), l.to()) + " -> "
                + (l.file() != null ? l.file().getFileName() : l.asset() + (l.object() == null ? ""
                        : " / " + l.object()))).toList();
    }

    @Test
    void findsAssetsObjectsAndFiles() {
        assertThat(found("map.yard, object crate-1")).containsExactly("map.yard -> map.yard",
                "crate-1 -> map.yard / crate-1");
        assertThat(found("12:00:00  data: map.yard, object \"big crate\": unknown key \"x\""))
                .containsExactly("map.yard -> map.yard", "big crate -> map.yard / big crate");
        assertThat(found("Opened map.yard.")).containsExactly("map.yard -> map.yard");
        assertThat(found("    at a.b.Player.jump (Player.java:35)")).containsExactly("Player.java -> Player.java");
        assertThat(LogLinks.find("(Player.java:35)", NAMES).get(0).file()).isEqualTo(PLAYER);
        assertThat(found("Saved maps/yard.map.json")).containsExactly("maps/yard.map.json -> yard.map.json");
        assertThat(found("must be an object of names; 3.5 s, object 4, an object")).isEmpty();
        assertThat(found("")).isEmpty();
    }

    @Test
    void opensOnlyTextsAndPicturesInsideTheProject(@TempDir Path dir) throws IOException {
        Path assets = Files.createDirectories(dir.resolve("core/assets"));
        Files.writeString(assets.resolve("a.json"), "{}");
        Files.writeString(assets.resolve("run.bat"), "");
        Files.writeString(dir.resolve("secret.json"), "{}");
        Path source = Files.createDirectories(dir.resolve("core/src/main/java/a")).resolve("A.java");
        Files.writeString(source, "");
        Files.writeString(Files.createDirectories(dir.resolve("core/build/a")).resolve("B.java"), "");
        SourceFiles files = new SourceFiles(assets, List.of(dir));
        assertThat(files.find("a.json")).isEqualTo(assets.resolve("a.json").toAbsolutePath());
        assertThat(files.find("A.java")).isEqualTo(source);
        assertThat(files.find("B.java")).as("what a build made").isNull();
        assertThat(files.find("run.bat")).isNull();
        assertThat(files.find("../../secret.json")).isNull();
    }

    @Test
    void filtersWholeMessagesByLevelAndText() {
        LogLines lines = new LogLines();
        lines.write(LogLevel.INFO, "scene", "Entered Yard", null);
        lines.write(LogLevel.ERROR, "editor", "Broken", new IllegalStateException("no wheels"));
        lines.write(LogLevel.DEBUG, "assets", "Loaded", null);
        assertThat(lines.filtered(LogLevel.INFO, "")).extracting(LogLines.Line::first).startsWith(true, true, false);
        assertThat(lines.filtered(LogLevel.DEBUG, "loaded")).hasSize(1);
        List<LogLines.Line> error = lines.filtered(LogLevel.WARN, "WHEELS");
        assertThat(error.get(0).text()).endsWith("editor: Broken");
        assertThat(error.get(2).text()).contains("(LogLinksTest.java:");
        for (int i = 0; i < 3000; i++) {
            lines.write(LogLevel.INFO, "a", "line " + i, null);
        }
        assertThat(lines.filtered(LogLevel.DEBUG, "")).hasSize(2000);
        int revision = lines.revision();
        lines.clear();
        assertThat(lines.revision()).isNotEqualTo(revision);
        assertThat(lines.filtered(LogLevel.DEBUG, "")).isEmpty();
    }
}
