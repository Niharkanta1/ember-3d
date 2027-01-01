package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.assets.Assets;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandBaker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The land of demo-wilds as the editor's Check looks at it, and its far view (F3-185). */
class WildsLandTest {

    private static final Path ASSETS = Path.of("..", "demos", "demo-wilds", "core", "assets");
    /** What it may weigh in an APK. */
    private static final long MOST_BYTES = 40_000_000L;

    @Test
    void theCheckFindsNothingAndTheFarViewIsUpToDate() throws IOException {
        Assets assets = DiskAssets.of(ASSETS);
        Land land = Land.read(assets, "land.wilds");
        assertThat(land.across() * land.pieceSize()).isEqualTo(1024f);
        assertThat(LandFiles.problems(assets, land)).isEmpty();
        assertThat(land.far()).isNotNull();
        for (int z = 0; z < land.down(); z++) {
            for (int x = 0; x < land.across(); x++) {
                assertThat(land.far().isLike(x, z, LandBaker.terrain(assets, land.map(x, z))))
                        .as(land.map(x, z)).isTrue();
            }
        }
        long bytes = 0;
        try (Stream<Path> files = Files.list(ASSETS.resolve("lands/wilds"))) {
            for (Path each : files.toList()) {
                bytes += Files.size(each);
            }
        }
        assertThat(bytes).isLessThan(MOST_BYTES);
    }
}
