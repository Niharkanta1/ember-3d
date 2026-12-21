package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Doors and bridges switched without building (F3-098, criterion 2). */
class NavMeshAreaSwitchTest {

    @ParameterizedTest
    @ValueSource(floats = {0f, 16f, 32f})
    void aShutDoorSendsPathsRoundAndAnOpenOneBack(float tileSize) {
        NavMesh mesh = NavMeshBuilderTest.build(TwoGaps.withDoor().level, tileSize);
        byte[] before = NavMeshBytes.write(mesh);
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).isBetween(19.9f, 21f);

        assertThat(mesh.setArea(TwoGaps.DOOR, NavAreas.NONE)).isPositive();
        assertThat(mesh.setArea(TwoGaps.DOOR, NavAreas.NONE)).as("shut already").isZero();
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).as("by the far gap").isGreaterThan(50f);
        assertThat(TwoGaps.on(mesh, TwoGaps.GAP.x, 0f, TwoGaps.GAP.z)).isFalse();
        NavQuery query = new NavQuery(mesh);
        NavPoint from = new NavPoint();
        NavRayHit hit = new NavRayHit();
        query.nearest(TwoGaps.WEST, new NavFilter(), from);
        assertThat(query.raycast(from, TwoGaps.EAST, new NavFilter(), hit)).as("free").isFalse();
        assertThat(hit.point.x).isBetween(23f, 23.8f);

        mesh.setArea(TwoGaps.DOOR, NavAreas.DOOR);
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).isBetween(19.9f, 21f);
        assertThat(NavMeshBytes.write(mesh)).isEqualTo(before);
    }

    @Test
    void nothingIsLeftWhenBothGapsAreShut() {
        TwoGaps level = TwoGaps.withDoor();
        BoundingBox far = new BoundingBox(new Vector3(23.5f, 0f, 35f), new Vector3(25.5f, 2f, 41f));
        level.level.markBox(far, NavAreas.DOOR);
        NavMesh mesh = level.build();
        mesh.setArea(TwoGaps.DOOR, NavAreas.NONE);
        mesh.setEnabled(far, false);
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).isEqualTo(-1f);
        // One box around both, and only what it is about.
        mesh.setArea(new BoundingBox(new Vector3(23.5f, 0f, 7f), new Vector3(25.5f, 2f, 41f)), NavAreas.DOOR);
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).isBetween(19.9f, 21f);
        assertThat(TwoGaps.on(mesh, 24.5f, 0f, 38f)).as("still off").isFalse();
        mesh.setEnabled(far, true);
        assertThat(TwoGaps.on(mesh, 24.5f, 0f, 38f)).isTrue();
    }

    @Test
    void aBridgeIsSwitchedOffAndTheRoadUnderItStays() {
        NavMesh mesh = NavMeshBuilderTest.build(TestLevel.build(), 16f);
        BoundingBox deck = new BoundingBox(new Vector3(-10f, 1f, 13f), new Vector3(26f, 5f, 21f));
        assertThat(mesh.setEnabled(deck, false)).isPositive();
        assertThat(TwoGaps.on(mesh, 8f, 4f, 17f)).isFalse();
        assertThat(TwoGaps.on(mesh, 8f, 0f, 17f)).isTrue();
        mesh.setEnabled(deck, true);
        assertThat(TwoGaps.on(mesh, 8f, 4f, 17f)).isTrue();
    }

    @Test
    void linksAreSwitchedToo() {
        NavInput in = NavMeshBuilderTest.plane(8f);
        TestLevel.floor(in, 12f, 0f, 0f, 20f, 8f);
        in.addLink(new Vector3(7f, 0f, 4f), new Vector3(13f, 0f, 4f), 0.6f, true, NavLinkKind.JUMP, 7);
        NavMesh mesh = NavMeshBuilderTest.build(in, 0f);
        Vector3 from = new Vector3(3f, 0f, 4f);
        Vector3 to = new Vector3(17f, 0f, 4f);
        BoundingBox middle = new BoundingBox(new Vector3(9f, -1f, 3f), new Vector3(11f, 1f, 5f));
        assertThat(TwoGaps.way(mesh, from, to)).isPositive();
        assertThat(mesh.setEnabled(middle, false)).isOne();
        assertThat(TwoGaps.way(mesh, from, to)).isEqualTo(-1f);
        assertThat(mesh.setEnabled(middle, true)).isOne();
        assertThat(TwoGaps.way(mesh, from, to)).isPositive();
    }

    /** Detour lost them by rounding, for some heights of the level's lowest ground (found with F3-100). */
    @ParameterizedTest
    @ValueSource(floats = {0f, -0.3f, -0.6f, -1f, -2f, -3f})
    void linksFromTheLowestGroundOfATileAreKept(float low) {
        for (float climb : new float[] {0.4f, 0.3f}) {
            NavInput in = new NavInput();
            TestLevel.floor(in, -8f, 0f, -4f, 0f, 4f);
            TestLevel.floor(in, 1.2f, 0f, -4f, 8f, 4f);
            TestLevel.floor(in, 8f, low, -4f, 16f, 4f);
            in.addLink(new Vector3(-1f, 0f, 0f), new Vector3(2.2f, 0f, 0f), 0.5f, false, NavLinkKind.JUMP, 7);
            NavMeshSettings settings = NavMeshBuilderTest.settings(32f);   // the link crosses into another tile
            settings.agentClimb = climb;
            NavMesh mesh = new NavMeshBuilder(settings).build(in);
            assertThat(TwoGaps.way(mesh, new Vector3(-5f, 0f, 1f), new Vector3(5f, 0f, 0f))).isPositive();
        }
    }

    @Test
    void aTileBuiltAnewKeepsItsDoorsAsTheyAre() {
        TwoGaps level = TwoGaps.withDoor();
        NavMesh mesh = level.build();
        byte[] open = NavMeshBytes.write(mesh);
        mesh.setArea(TwoGaps.DOOR, NavAreas.NONE);
        NavTileData tile = new NavTileData();
        new NavMeshBuilder(level.settings).buildTile(level.level, 1, 0, tile);
        mesh.removeTile(1, 0);
        mesh.addTile(tile);
        assertThat(TwoGaps.on(mesh, TwoGaps.GAP.x, 0f, TwoGaps.GAP.z)).isFalse();
        for (int i = 0; i < 100; i++) {
            mesh.setArea(TwoGaps.DOOR, i % 2 == 0 ? NavAreas.DOOR : NavAreas.NONE);
        }
        mesh.setArea(TwoGaps.DOOR, NavAreas.DOOR);
        assertThat(NavMeshBytes.write(mesh)).isEqualTo(open);
    }

    @Test
    void misuseIsNamed() {
        NavMesh mesh = new TwoGaps().build();
        assertThatThrownBy(() -> mesh.setArea(TwoGaps.DOOR, 99)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> mesh.setArea(new BoundingBox().inf(), NavAreas.NONE))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("empty");
        mesh.dispose();
        assertThatThrownBy(() -> mesh.setEnabled(TwoGaps.DOOR, false)).isInstanceOf(IllegalStateException.class);
    }
}
