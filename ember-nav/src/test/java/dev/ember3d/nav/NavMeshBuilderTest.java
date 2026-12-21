package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.nav.internal.MeshProbe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What a mesh covers (F3-095, criterion 1), areas, volumes, links and misuse. */
class NavMeshBuilderTest {

    static NavMeshSettings settings(float tileSize) {
        NavMeshSettings settings = new NavMeshSettings();
        settings.tileSize = tileSize;
        return settings;
    }

    static NavMesh build(NavInput input, float tileSize) {
        return new NavMeshBuilder(settings(tileSize)).build(input);
    }

    static NavInput plane(float size) {
        NavInput in = new NavInput();
        TestLevel.floor(in, 0f, 0f, 0f, size, size);
        return in;
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 16f, 32f})
    void coversWhatAnAgentCanWalk(float tileSize) {
        MeshProbe probe = new MeshProbe(build(TestLevel.build(), tileSize).detour());

        // The 20 degree ramp and its platform, from the ground.
        assertThat(probe.on(-11f, 1.5f, -4f + 1.5f / TestLevel.tan(20f))).isTrue();
        assertThat(probe.reaches(-11f, 0f, 10f, -11f, 3f, -8f)).isTrue();
        // Not the 50 degree one: its platform has a mesh that nobody reaches.
        assertThat(probe.on(-1f, 1.5f, -4f + 1.5f / TestLevel.tan(50f))).isFalse();
        assertThat(probe.reaches(-1f, 0f, 10f, -1f, 3f, -8f)).isFalse();
        // The step of 0.3 m, not the one of 0.6 m.
        assertThat(probe.reaches(9f, 0f, 0f, 9f, 0.3f, -9f)).isTrue();
        assertThat(probe.reaches(19f, 0f, 0f, 19f, 0.6f, -9f)).isFalse();
        // The bridge and the road under it.
        assertThat(probe.reaches(8f, 0f, 10f, 8f, 4f, 17f)).isTrue();
        assertThat(probe.reaches(8f, 0f, 10f, 8f, 0f, 17f)).isTrue();
        // The agent's radius from the edge.
        assertThat(probe.on(TestLevel.MIN + 0.2f, 0f, 10f)).isFalse();
        assertThat(probe.on(TestLevel.MIN + 1.2f, 0f, 10f)).isTrue();
    }

    @Test
    void trianglesAreWalkedOnTheirFront() {
        NavInput below = new NavInput();
        TestLevel.quad(below, new float[] {0f, 0f, 0f, 8f, 0f, 0f, 8f, 0f, 8f, 0f, 0f, 8f}, NavAreas.GROUND);
        assertThat(build(below, 0f).polygonCount()).isZero();

        NavInput mirrored = new NavInput();
        float[] floor = {0f, 0f, 0f, 0f, 0f, 8f, 8f, 0f, 8f, 8f, 0f, 0f};
        mirrored.addTriangles(floor, 4, new int[] {0, 1, 2, 0, 2, 3}, 6, new Matrix4().setToScaling(-1f, 1f, 1f),
                NavAreas.GROUND);
        assertThat(new MeshProbe(build(mirrored, 0f).detour()).on(-4f, 0f, 4f)).isTrue();
    }

    @Test
    void trianglesAndVolumesGiveAreas() {
        NavInput in = plane(16f);
        TestLevel.quad(in, new float[] {16f, 0f, 0f, 16f, 0f, 16f, 24f, 0f, 16f, 24f, 0f, 0f}, NavAreas.GRASS);
        in.markBox(new BoundingBox(new Vector3(2f, -1f, 2f), new Vector3(6f, 0f, 6f)), NavAreas.WATER);
        in.markPrism(new float[] {8f, 8f, 14f, 8f, 8f, 14f}, -1f, 1f, NavAreas.NONE);
        in.markBox(new BoundingBox(new Vector3(8f, 3f, 2f), new Vector3(12f, 5f, 6f)), NavAreas.WATER);
        for (float tileSize : new float[] {0f, 16f}) {
            MeshProbe probe = new MeshProbe(build(in, tileSize).detour());
            assertThat(probe.areaAt(4f, 0f, 4f)).isEqualTo(NavAreas.WATER);
            assertThat(probe.areaAt(9f, 0f, 9f)).as("cut out by a triangle").isEqualTo(-1);
            assertThat(probe.areaAt(13f, 0f, 13f)).as("beside the triangle").isEqualTo(NavAreas.GROUND);
            assertThat(probe.areaAt(10f, 0f, 4f)).as("under a volume").isEqualTo(NavAreas.GROUND);
            assertThat(probe.areaAt(20f, 0f, 8f)).isEqualTo(NavAreas.GRASS);
        }
    }

    @Test
    void whatCannotBeWalkedStillBlocks() {
        NavInput in = plane(16f);
        TestLevel.quad(in, new float[] {4f, 1f, 4f, 4f, 1f, 12f, 12f, 1f, 12f, 12f, 1f, 4f}, NavAreas.NONE);
        MeshProbe probe = new MeshProbe(build(in, 0f).detour());
        assertThat(probe.on(8f, 1f, 8f)).isFalse();
        assertThat(probe.on(8f, 0f, 8f)).as("too low to stand under").isFalse();
        assertThat(probe.on(2f, 0f, 2f)).isTrue();
    }

    @Test
    void heightsAreGroundAndNaNIsAHole() {
        int n = 33;
        float[] heights = new float[n * n];
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                heights[z * n + x] = x * 0.5f * 0.25f;   // rises 1 m in 4
            }
        }
        for (int z = 20; z < 25; z++) {
            for (int x = 20; x < 25; x++) {
                heights[z * n + x] = Float.NaN;
            }
        }
        NavInput in = new NavInput();
        in.addHeights(0f, 0f, 0.5f, n, n, heights, NavAreas.GROUND);
        assertThat(in.bounds(new BoundingBox()).max).isEqualTo(new Vector3(16f, 4f, 16f));
        MeshProbe probe = new MeshProbe(build(in, 16f).detour());
        assertThat(probe.on(4f, 1f, 4f)).isTrue();
        assertThat(probe.reaches(2f, 0.5f, 2f, 14f, 3.5f, 4f)).isTrue();
        assertThat(probe.on(11f, 2.75f, 11f)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 16f})
    void linksJoinWhatTheMeshDoesNot(float tileSize) {
        NavInput in = TestLevel.build();
        // From the platform of the 50 degree ramp down to the ground on its west side, across the border at x = 0.
        Vector3 top = new Vector3(1f, 3f, -8f);
        Vector3 foot = new Vector3(-5.5f, 0f, -8f);
        in.addLink(top, foot, 0.5f, false, NavLinkKind.DROP, 7);
        MeshProbe down = new MeshProbe(build(in, tileSize).detour());
        assertThat(down.links()).isEqualTo("1>7");
        assertThat(down.reaches(-1f, 3f, -8f, 4f, 0f, 2f)).isTrue();
        assertThat(down.reaches(4f, 0f, 2f, -1f, 3f, -8f)).as("one way").isFalse();

        in.addLink(top, foot, 0.5f, true, NavLinkKind.LADDER, -3);
        MeshProbe both = new MeshProbe(build(in, tileSize).detour());
        assertThat(both.links()).isEqualTo("1>7 2=-3");
        assertThat(both.reaches(4f, 0f, 2f, -1f, 3f, -8f)).isTrue();
    }

    @Test
    void theSameInputGivesTheSameMesh() {
        assertThat(NavMeshBytes.write(build(TestLevel.build(), 16f)))
                .isEqualTo(NavMeshBytes.write(build(TestLevel.build(), 16f)));
    }

    @Test
    void nothingToWalkOnIsAnEmptyMesh() {
        for (float tileSize : new float[] {0f, 32f}) {
            NavMesh none = build(new NavInput(), tileSize);
            assertThat(none.polygonCount()).isZero();
            assertThat(none.tileCount()).isZero();
            assertThat(none.bounds(new BoundingBox()).isValid()).isFalse();
            assertThat(build(plane(0.5f), tileSize).polygonCount()).as("smaller than the agent").isZero();
        }
    }

    @Test
    void wrongSettingsAreNamed() {
        NavMeshSettings settings = new NavMeshSettings();
        settings.cellHeight = 0f;
        assertThatThrownBy(() -> new NavMeshBuilder(settings)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cellHeight");
        settings.cellHeight = Float.NaN;
        assertThatThrownBy(() -> new NavMeshBuilder(settings)).hasMessageContaining("cellHeight");
        settings.cellHeight = 0.2f;
        settings.tileSize = 1f;
        assertThatThrownBy(() -> new NavMeshBuilder(settings)).hasMessageContaining("tileSize");
        settings.tileSize = -1f;
        assertThatThrownBy(() -> new NavMeshBuilder(settings)).hasMessageContaining("tileSize");
    }

    @Test
    void aBuilderCopiesItsSettings() {
        NavMeshSettings settings = settings(0f);
        NavMeshBuilder builder = new NavMeshBuilder(settings);
        settings.cellSize = 5f;
        NavMesh mesh = builder.build(plane(8f));
        assertThat(mesh.settings().cellSize).isEqualTo(0.3f);
        assertThat(mesh.settings().hash()).isNotEqualTo(settings.hash());
    }

    @Test
    void wrongInputIsRefused() {
        NavInput in = new NavInput();
        float[] three = {0f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 1f};
        assertThatThrownBy(() -> in.addTriangles(three, 3, new int[] {0, 1, 3}, 3, NavAreas.GROUND))
                .hasMessageContaining("vertex 3");
        assertThatThrownBy(() -> in.addTriangles(three, 3, new int[] {0, 1, 2}, 3, 32)).hasMessageContaining("32");
        three[4] = Float.NaN;
        assertThatThrownBy(() -> in.addTriangles(three, 3, new int[] {0, 1, 2}, 3, NavAreas.GROUND))
                .hasMessageContaining("Vertex 1");
        assertThatThrownBy(() -> in.markPrism(new float[] {0f, 0f, 1f, 1f}, 0f, 1f, NavAreas.WATER))
                .hasMessageContaining("three points");
        assertThatThrownBy(() -> in.addLink(new Vector3(), new Vector3(), 0f, false, NavLinkKind.JUMP, 0))
                .hasMessageContaining("radius");
        assertThat(in.triangleCount()).isZero();
        assertThat(in.data.vertices.isEmpty()).isTrue();
    }
}
