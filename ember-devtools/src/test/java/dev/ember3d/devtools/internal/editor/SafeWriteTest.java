package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Files are written whole or not at all, and only where something changed (F3-103). */
class SafeWriteTest {

    @TempDir
    Path assets;

    private MapDocument map() throws IOException {
        MapDocument map = new MapDocument("map.yard", new JsonReader().parse(MapDocumentTest.YARD));
        map.path = "maps/yard.map.json";
        map.manifest = "manifest.json";
        Files.createDirectories(assets.resolve("maps"));
        Files.writeString(assets.resolve(map.path), MapDocumentTest.YARD);
        map.onDisk = MapDocumentTest.YARD;
        return map;
    }

    private static void move(MapDocument map) {
        map.beginStep("Move");
        map.change(map.state().with(map.state().items().get(1).withNumbers("position", 7f, 0f, 0.25f)));
        map.endStep();
    }

    @Test
    void replacesAFileAndLeavesNothingElse() throws IOException {
        Path file = assets.resolve("deep/a.json");
        SafeWrite.write(file, "one");
        SafeWrite.write(file, "zwei \u00e4");
        assertThat(Files.readString(file)).isEqualTo("zwei \u00e4");
        try (Stream<Path> all = Files.list(file.getParent())) {
            assertThat(all).containsExactly(file);
        }
    }

    @Test
    void aWriteThatFailsLeavesTheOldFileAndTheChanges() throws IOException {
        MapDocument map = map();
        move(map);
        Path blocked = assets.resolve(map.path + SafeWrite.PART);
        Files.createDirectories(blocked.resolve("in the way"));   // the new text cannot be written
        assertThatThrownBy(() -> map.save(assets)).isInstanceOf(IOException.class);
        assertThat(Files.readString(assets.resolve(map.path))).isEqualTo(MapDocumentTest.YARD);
        assertThat(map.unsaved()).isTrue();
        Files.delete(blocked.resolve("in the way"));
        Files.delete(blocked);
        map.save(assets);
        assertThat(map.unsaved()).isFalse();
    }

    @Test
    void aSwapThatFailsLeavesTheOldThing() throws IOException {
        Path target = assets.resolve("target");
        Files.createDirectories(target.resolve("full"));   // a folder with something in it cannot be replaced
        assertThatThrownBy(() -> SafeWrite.write(target, "text")).isInstanceOf(IOException.class);
        assertThat(target.resolve("full")).isDirectory();
        assertThat(assets.resolve("target" + SafeWrite.PART)).doesNotExist();
    }

    @Test
    void savingAnUnchangedFileDoesNotTouchIt() throws IOException {
        MapDocument map = map();
        String own = MapDocumentTest.YARD.replace("[2, 0, 0]", "[ 2.0, 0, 0 ]");   // laid out by hand
        Files.writeString(assets.resolve(map.path), own);
        map.onDisk = own;
        FileTime old = FileTime.fromMillis(1_000_000);
        Files.setLastModifiedTime(assets.resolve(map.path), old);
        map.save(assets);
        move(map);
        map.history.undo();
        map.save(assets);
        assertThat(Files.readString(assets.resolve(map.path))).isEqualTo(own);
        assertThat(Files.getLastModifiedTime(assets.resolve(map.path))).isEqualTo(old);
    }

    @Test
    void movingOneObjectChangesOneLine() throws IOException {
        MapDocument map = map();
        move(map);
        map.save(assets);
        List<String> now = Files.readAllLines(assets.resolve(map.path));
        List<String> before = MapDocumentTest.YARD.lines().toList();
        assertThat(now).hasSameSizeAs(before);
        int different = 0;
        for (int i = 0; i < now.size(); i++) {
            different += now.get(i).equals(before.get(i)) ? 0 : 1;
        }
        assertThat(different).isEqualTo(1);
    }
}
