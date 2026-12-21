package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.nav.internal.MeshProbe;
import org.junit.jupiter.api.Test;

/** Tiles against a solo mesh (F3-095, criterion 2), and tiles that come and go. */
class NavMeshTilesTest {

    private static final float TILE = 16f;

    @Test
    void tilesCoverTheSameGroundAsASoloMesh() {
        MeshProbe solo = new MeshProbe(NavMeshBuilderTest.build(TestLevel.build(), 0f).detour());
        MeshProbe tiled = new MeshProbe(NavMeshBuilderTest.build(TestLevel.build(), TILE).detour());
        int compared = 0;
        for (float y : new float[] {0f, 0.3f, 0.6f, 1.5f, 3f, 4f}) {
            for (float z = TestLevel.MIN; z <= TestLevel.MAX; z += 0.5f) {
                for (float x = TestLevel.MIN; x <= TestLevel.MAX; x += 0.5f) {
                    // Well inside one: at the rim both follow their own cells, which do not lie on each other.
                    if (inside(solo, x, y, z)) {
                        assertThat(tiled.on(x, y, z)).as("tiles at %s, %s, %s", x, y, z).isTrue();
                        compared++;
                    }
                    if (inside(tiled, x, y, z)) {
                        assertThat(solo.on(x, y, z)).as("solo at %s, %s, %s", x, y, z).isTrue();
                    }
                }
            }
        }
        assertThat(compared).isGreaterThan(5000);
    }

    private static boolean inside(MeshProbe probe, float x, float y, float z) {
        return probe.on(x, y, z, 0.25f) && probe.on(x + 0.6f, y, z) && probe.on(x - 0.6f, y, z)
                && probe.on(x, y, z + 0.6f) && probe.on(x, y, z - 0.6f);
    }

    @Test
    void tilesAreCountedFromTheWorldsOrigin() {
        NavMesh mesh = NavMeshBuilderTest.build(TestLevel.build(), TILE);
        assertThat(mesh.tileX(-0.1f)).isEqualTo(-1);
        assertThat(mesh.tileZ(16f)).isEqualTo(1);
        assertThat(mesh.tileCount()).isEqualTo(9);
        assertThat(mesh.hasTile(-1, -1)).isTrue();
        assertThat(mesh.hasTile(2, 0)).isFalse();
    }

    @Test
    void aTileTakenAwayLeavesAGapAndClosesItAgain() {
        NavInput level = TestLevel.build();
        NavMeshBuilder builder = new NavMeshBuilder(NavMeshBuilderTest.settings(TILE));
        NavMesh mesh = builder.build(level);
        byte[] whole = NavMeshBytes.write(mesh);
        int polygons = mesh.polygonCount();
        assertThat(mesh.removeTile(1, 1)).isTrue();
        assertThat(mesh.removeTile(1, 1)).isFalse();
        assertThat(mesh.tileCount()).isEqualTo(8);
        assertThat(mesh.polygonCount()).isLessThan(polygons);
        assertThat(new MeshProbe(mesh.detour()).on(24f, 0f, 24f)).isFalse();

        NavTileData tile = new NavTileData();
        assertThat(builder.buildTile(level, 1, 1, tile)).isTrue();
        mesh.addTile(tile);
        assertThat(new MeshProbe(mesh.detour()).reaches(24f, 0f, 24f, 0f, 0f, 24f)).isTrue();
        assertThat(mesh.polygonCount()).isEqualTo(polygons);
        assertThat(NavMeshBytes.write(mesh)).isEqualTo(whole);
    }

    @Test
    void aTileReplacesTheOneThereAndAnEmptyOneClearsIt() {
        NavMeshBuilder builder = new NavMeshBuilder(NavMeshBuilderTest.settings(TILE));
        NavInput plane = NavMeshBuilderTest.plane(TILE);
        NavMesh mesh = new NavMesh(NavMeshBuilderTest.settings(TILE), plane.bounds(new BoundingBox()));
        NavTileData tile = new NavTileData();
        builder.buildTile(plane, 0, 0, tile);
        mesh.addTile(tile);
        assertThatThrownBy(() -> mesh.addTile(tile)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("added already");

        TestLevel.box(plane, 6f, 0f, 6f, 10f, 1.5f, 10f);
        builder.buildTile(plane, 0, 0, tile);
        mesh.addTile(tile);
        assertThat(mesh.tileCount()).isOne();
        assertThat(new MeshProbe(mesh.detour()).on(8f, 0f, 8f)).isFalse();

        assertThat(builder.buildTile(new NavInput(), 0, 0, tile)).isFalse();
        mesh.addTile(tile);
        assertThat(mesh.tileCount()).isZero();
        assertThat(mesh.polygonCount()).isZero();
    }

    @Test
    void wrongTilesAreRefused() {
        NavMeshSettings settings = NavMeshBuilderTest.settings(TILE);
        BoundingBox world = new BoundingBox(new Vector3(0f, 0f, 0f), new Vector3(30f, 0f, 30f));
        NavMesh mesh = new NavMesh(settings, world);
        NavInput plane = NavMeshBuilderTest.plane(64f);
        NavTileData tile = new NavTileData();
        new NavMeshBuilder(settings).buildTile(plane, 3, 0, tile);
        assertThatThrownBy(() -> mesh.addTile(tile)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("outside");
        settings.agentRadius = 1f;
        new NavMeshBuilder(settings).buildTile(plane, 0, 0, tile);
        assertThatThrownBy(() -> mesh.addTile(tile)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("other settings");

        NavMesh solo = NavMeshBuilderTest.build(plane, 0f);
        assertThatThrownBy(() -> solo.removeTile(0, 0)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new NavMesh(NavMeshBuilderTest.settings(0f), world))
                .isInstanceOf(IllegalArgumentException.class);
        mesh.dispose();
        mesh.dispose();
        assertThatThrownBy(mesh::tileCount).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("disposed");
    }
}
