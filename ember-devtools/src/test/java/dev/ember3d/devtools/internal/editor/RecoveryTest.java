package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Copies of unsaved documents for after a crash (F3-103). */
class RecoveryTest {

    @TempDir
    Path dir;

    private long now;
    private Recovery recovery;

    private Recovery start() {
        recovery = new Recovery(dir.resolve("recovery"), () -> now);
        return recovery;
    }

    @AfterEach
    void close() {
        recovery.close();
    }

    /** As a crash does: the folder is let go, and nothing is removed. */
    private Recovery crashAndStart() {
        recovery.close();
        return start();
    }

    private static MapDocument map() {
        MapDocument map = new MapDocument("map.yard", new JsonReader().parse(MapDocumentTest.YARD));
        map.path = "maps/yard.map.json";
        map.manifest = "manifest.json";
        map.onDisk = MapDocumentTest.YARD;
        return map;
    }

    private static void change(MapDocument map, String environment) {
        map.perform(map.edit(map.state(), map.state().withEnvironment(environment), "Environment"));
    }

    @Test
    void anUnsavedDocumentIsAtMostAMinuteOld() throws IOException {
        start();
        MapDocument map = map();
        change(map, "env.old");
        now = Recovery.NANOS - 1;
        recovery.follow(List.of(map));
        recovery.await();
        assertThat(recovery.found()).isEmpty();
        now++;
        recovery.follow(List.of(map));
        change(map, "env.new");
        now += Recovery.NANOS;
        recovery.follow(List.of(map));

        List<Recovery.Found> found = crashAndStart().found();
        assertThat(found).hasSize(1);
        assertThat(found.get(0).id()).isEqualTo("map.yard");
        assertThat(found.get(0).time()).isNotNull();
        KeptFile kept = recovery.restore(found.get(0));
        MapDocument back = (MapDocument) kept.document();
        assertThat(back.text().get()).isEqualTo(map.text().get());
        assertThat(back.onDisk).isEqualTo(MapDocumentTest.YARD);
        assertThat(back.path).isEqualTo(map.path);
        assertThat(kept.unsaved()).isTrue();
        assertThat(back.history.undo()).as("back to the file").isTrue();
        assertThat(back.text().get()).isEqualTo(MapDocumentTest.YARD);
        assertThat(kept.unsaved()).isFalse();
    }

    @Test
    void theCopyStaysUntilTheRestoredDocumentIsSaved() throws IOException {
        start();
        MapDocument map = map();
        change(map, "env.x");
        recovery.write(List.of(map));
        KeptFile kept = crashAndStart().restore(recovery.found().get(0));
        recovery.follow(List.of(kept.document()));
        recovery.await();
        assertThat(recovery.found()).as("another crash loses nothing").hasSize(1);
        recovery.follow(List.of());
        recovery.await();
        assertThat(recovery.found()).isEmpty();
    }

    @Test
    void aNewPrefabComesBackAsNew() throws IOException {
        start();
        PrefabDocument prefab = new PrefabDocument("prefab.x", PrefabDocument.empty(1), null);
        prefab.path = "prefabs/x.json";
        prefab.manifest = "manifest.json";
        prefab.isNew = true;
        prefab.perform(prefab.add("Health"));
        recovery.write(List.of(prefab));
        KeptFile kept = crashAndStart().restore(recovery.found().get(0));
        assertThat(kept.document().isNew).isTrue();
        assertThat(kept.document().onDisk).isNull();
        assertThat(kept.document().text().get()).isEqualTo(prefab.text().get());
    }

    @Test
    void aNormalEndLeavesNothing() {
        start();
        MapDocument map = map();
        change(map, "env.x");
        recovery.write(List.of(map));
        recovery.clear();
        assertThat(crashAndStart().found()).isEmpty();
    }

    @Test
    void anotherEditorDoesNotTouchTheCopies() {
        start();
        MapDocument map = map();
        change(map, "env.x");
        recovery.write(List.of(map));
        recovery.await();
        try (Recovery second = new Recovery(dir.resolve("recovery"), () -> now)) {
            assertThat(second.found()).isEmpty();
            second.write(List.of(map));
            second.clear();
        }
        assertThat(recovery.found()).hasSize(1);
    }

    @Test
    void aBrokenCopyIsPassedOver() throws IOException {
        start();
        Files.writeString(dir.resolve("recovery/x.recovery.json"), "{ \"id\": ");
        assertThat(recovery.found()).isEmpty();
    }

    @Test
    @Tag("timing")
    void takesNoTimeOfAFrame() {
        start();
        MapDocument map = new MapDocument("map.big", MapDocument.empty(null));
        List<MapDocument.Item> items = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            items.add(map.make("crate-" + i, MapDocumentTest.json(
                    "{ \"prefab\": \"prefab.crate\", \"position\": [1.5, 2, 3], \"set\": { \"Outline.width\": 4 } }")));
        }
        map.path = "maps/big.map.json";
        map.manifest = "manifest.json";
        map.isNew = true;
        map.show(new MapDocument.State(null, null, items));
        recovery.write(List.of(map));   // loads the classes
        recovery.await();
        long least = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {   // another program may be in the way once
            map.show(new MapDocument.State("room.x", null, items));
            long start = System.nanoTime();
            recovery.write(List.of(map));
            least = Math.min(least, System.nanoTime() - start);
        }
        assertThat(least).isLessThan(5_000_000);
        recovery.await();
        assertThat(recovery.found()).hasSize(1);
    }
}
