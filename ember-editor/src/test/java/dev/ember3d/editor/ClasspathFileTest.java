package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClasspathFileTest {

    @TempDir
    Path dir;
    private Path file;
    private Path source;
    private Path classes;

    @BeforeEach
    void aBuiltProject() throws IOException {
        source = Files.createDirectories(dir.resolve("src/main"));
        classes = Files.createDirectories(dir.resolve("classes"));
        Files.writeString(source.resolve("A.java"), "class A {}");
        file = dir.resolve("classpath.json");
        Files.writeString(file, "{ \"version\": 1, \"folders\": [\"" + path(classes) + "\"], \"libraries\": [], "
                + "\"sources\": [\"" + path(source) + "\"] }");
        age(source.resolve("A.java"), 100);
        age(source, 100);
        age(file, 50);
    }

    private static String path(Path p) {
        return p.toString().replace("\\", "\\\\");
    }

    private static void age(Path p, int seconds) throws IOException {
        Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis() - seconds * 1000L));
    }

    @Test
    void nothingChangedNeedsNoBuild() throws IOException {
        assertThat(ClasspathFile.isCurrent(file)).isTrue();
        assertThat(ClasspathFile.read(file).urls()).containsExactly(classes.toUri().toURL());
    }

    @Test
    void aChangedAddedOrDeletedSourceNeedsOne() throws IOException {
        age(source.resolve("A.java"), 10);
        assertThat(ClasspathFile.isCurrent(file)).isFalse();
        aBuiltProject();
        Files.delete(source.resolve("A.java"));   // the folder's time changes
        assertThat(ClasspathFile.isCurrent(file)).isFalse();
    }

    @Test
    void cleanedOrUnreadableNeedsOne() throws IOException {
        Files.delete(classes);
        assertThat(ClasspathFile.isCurrent(file)).isFalse();
        Files.writeString(file, "{ \"version\": 9 }");
        assertThat(ClasspathFile.isCurrent(file)).isFalse();
        assertThatThrownBy(() -> ClasspathFile.read(file)).hasMessageContaining("another version");
        assertThat(ClasspathFile.isCurrent(dir.resolve("none"))).isFalse();
    }
}
