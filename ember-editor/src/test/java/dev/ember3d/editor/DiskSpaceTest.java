package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.editor.DiskSpace.Kind;
import dev.ember3d.editor.DiskSpace.Piece;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the editor may remove from the disk, and what never (F3-172). */
class DiskSpaceTest {

    private static final long DAY = 86_400_000L;

    @TempDir
    Path repo;

    private Path put(String path, int bytes, int daysOld) throws IOException {
        Path file = repo.resolve(path);
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[bytes]);
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() - daysOld * DAY));
        return file;
    }

    @BeforeEach
    void aRepository() throws IOException {
        put("build.gradle", 1, 0);
        put("games/a/project.json", 1, 0);
        put("games/a/core/build.gradle", 1, 0);
        put("games/a/core/src/main/java/A.java", 10, 90);
        put("games/a/core/assets/reports/list.json", 10, 90);
        put("games/a/core/build/classes/A.class", 10, 90);
        put("games/a/core/build/libs/a.jar", 10, 90);
        put("games/a/core/build/editor/recovery/map.json", 10, 90);
        put("games/a/core/build/reports/tests/index.html", 100, 90);
        put("games/a/build/editor/thumbs/1.png", 200, 1);
        put("games/a/android/build.gradle", 1, 0);
        put("games/a/android/build/intermediates/dex/classes.dex", 5000, 10);
        put("games/a/android/build/outputs/apk/release/a.apk", 3000, 10);
        put("games/a/android/build/outputs/mapping/release/mapping.txt", 10, 90);
        put("games/a/desktop/build.gradle", 1, 0);
        put("games/a/desktop/logs/a-dev.log", 50, 90);
        put("games/a/desktop/logs/notes.txt", 50, 90);
        put("exports/a/a.exe", 50, 90);
        put("documents/build/plan.md", 50, 90);   // not of a module
    }

    @Test
    void onlyWhatCanBeMadeAgainIsFound() throws IOException {
        List<Piece> all = new DiskSpace(repo).look();
        assertThat(DiskSpace.sizes(all)).isEqualTo(Map.of(Kind.ANDROID_STEPS, 5000L, Kind.ANDROID_APPS, 3000L,
                Kind.CHECKS, 100L, Kind.PICTURES, 200L, Kind.LOGS, 50L));
    }

    @Test
    void cleaningLeavesEverythingElse() throws IOException {
        DiskSpace disk = new DiskSpace(repo);
        DiskSpace.Cleaned done = disk.clean(disk.look(), System.nanoTime() + 5_000_000_000L);
        assertThat(done).isEqualTo(new DiskSpace.Cleaned(8350L, 0));
        assertThat(disk.look()).isEmpty();
        for (String stays : List.of("games/a/core/src/main/java/A.java", "games/a/core/assets/reports/list.json",
                "games/a/core/build/classes/A.class", "games/a/core/build/libs/a.jar",
                "games/a/core/build/editor/recovery/map.json", "games/a/android/build/outputs/mapping/release/mapping.txt",
                "games/a/desktop/logs/notes.txt", "exports/a/a.exe", "documents/build/plan.md")) {
            assertThat(repo.resolve(stays)).exists();
        }
    }

    @Test
    void byItselfOnlyWhatIsOldGoesAndNeverAnApp() throws IOException {
        List<Piece> all = new DiskSpace(repo).look();
        assertThat(DiskSpace.old(all, 3, System.currentTimeMillis())).extracting(Piece::kind)
                .containsExactlyInAnyOrder(Kind.ANDROID_STEPS, Kind.CHECKS, Kind.LOGS);
        assertThat(DiskSpace.old(all, 30, System.currentTimeMillis())).extracting(Piece::kind)
                .containsExactlyInAnyOrder(Kind.CHECKS, Kind.LOGS);
        put("games/a/android/build/intermediates/dex/new.dex", 1, 0);
        assertThat(DiskSpace.old(new DiskSpace(repo).look(), 3, System.currentTimeMillis())).extracting(Piece::kind)
                .as("a build that was used today stays whole").doesNotContain(Kind.ANDROID_STEPS);
    }

    @Test
    void otherPlacesAreRefused() {
        DiskSpace disk = new DiskSpace(repo);
        for (Path path : List.of(repo.resolve("games/a/core/src"), repo.resolve("../build"), repo)) {
            assertThatThrownBy(() -> disk.clean(List.of(new Piece(Kind.LOGS, path, 0, 0)), Long.MAX_VALUE))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(repo.resolve("games/a/core/src/main/java/A.java")).exists();
    }

    @Test
    void afterItsTimeNothingMoreIsRemoved() throws IOException {
        DiskSpace disk = new DiskSpace(repo);
        assertThat(disk.clean(disk.look(), System.nanoTime() - 1).bytes()).isZero();
        assertThat(repo.resolve("games/a/desktop/logs/a-dev.log")).exists();
    }

    @Test
    void sizesAreWrittenShort() {
        assertThat(List.of(DiskSpace.size(0), DiskSpace.size(1), DiskSpace.size(5L << 20), DiskSpace.size(3L << 29)))
                .containsExactly("0 KB", "1 KB", "5 MB", "1.5 GB");
    }
}
