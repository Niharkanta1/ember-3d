package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.nav.internal.MeshProbe;
import dev.ember3d.scene3d.MapFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Guards walk on greybox shapes and up their stairs without another word (F3-170, part 1). */
class NavLevelInputShapesTest {

    private static final String HOUSE = """
            { "version": 6, "objects": [
              { "name": "floor", "position": [0, -0.2, 0], "shape": { "kind": "box", "size": [40, 0.2, 40] } },
              { "name": "stairs", "position": [-10, 0, 0], "shape": { "kind": "stairs", "size": [3, 3, 6], "steps": 15 } },
              { "name": "upstairs", "position": [-10, 0, -8], "shape": { "kind": "box", "size": [8, 3, 10] } },
              { "name": "ramp", "position": [10, 0, 0], "shape": { "kind": "ramp", "size": [3, 3, 8] } },
              { "name": "roof", "position": [10, 0, -8], "shape": { "kind": "box", "size": [8, 3, 8] } },
              { "name": "wall", "position": [0, 0, 14], "shape": { "kind": "wall", "size": [40, 3, 0.3],
                "openings": [ { "at": [5, 0], "size": [2, 2.4] } ] } },
              { "name": "block", "position": [0, 0, 5], "nav": "block",
                "shape": { "kind": "cylinder", "radius": 2, "height": 1 } },
              { "name": "glass", "position": [0, 0, -5], "nav": "ignore", "shape": { "kind": "box", "size": [2, 2, 2] } },
              { "name": "ghost", "position": [0, 0, -12], "collider": "none",
                "shape": { "kind": "box", "size": [2, 2, 2] } },
              { "name": "pond", "position": [0, -0.5, 9], "collider": "none", "nav": "water",
                "shape": { "kind": "box", "size": [4, 1, 3] } }
            ] }
            """;

    @TempDir
    Path folder;

    @Test
    void loadedOrOnlyReadTheMeshIsTheSame() throws Exception {
        try (TestAssets game = new TestAssets(folder, TestAssets.tower(), HOUSE)) {
            NavInput loaded = new NavInput();
            new NavLevelInput(game.assets).add(game.load("map.yard"), loaded);
            NavInput read = new NavInput();
            List<String> problems = new ArrayList<>();
            new NavLevelInput(game.assets).add(MapFile.read("map.yard", game.assets.get("map.yard", JsonValue.class),
                    problems), null, read);
            assertThat(problems).isEmpty();
            assertThat(loaded.triangleCount()).isEqualTo(read.triangleCount()).isPositive();
            for (NavInput input : List.of(loaded, read)) {
                MeshProbe probe = new MeshProbe(new NavMeshBuilder(NavMeshBuilderTest.settings(0f)).build(input)
                        .detour());
                assertThat(probe.reaches(-10f, 0f, 6f, -10f, 3f, -9f)).as("up the stairs").isTrue();
                assertThat(probe.reaches(10f, 0f, 7f, 10f, 3f, -9f)).as("up the ramp").isTrue();
                assertThat(probe.reaches(5f, 0f, 10f, 5f, 0f, 17f)).as("through the door").isTrue();
                assertThat(probe.on(-5f, 0f, 14f)).as("in the wall").isFalse();
                assertThat(probe.on(0f, 1f, 5f)).as("on what blocks").isFalse();
                assertThat(probe.on(0f, 0f, 5f)).as("in what blocks").isFalse();
                assertThat(probe.on(0f, 0f, -5f)).as("at what is ignored").isTrue();
                assertThat(probe.on(0f, 0f, -12f)).as("in air").isTrue();
                assertThat(probe.areaAt(0f, 0f, 9f)).as("the pond").isEqualTo(NavAreas.WATER);
            }
        }
    }
}
