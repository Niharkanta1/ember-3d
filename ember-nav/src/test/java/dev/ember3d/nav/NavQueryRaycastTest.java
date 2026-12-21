package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Points, straight walks and steps along the surface (F3-096, criterion 3). */
class NavQueryRaycastTest {

    private final NavFilter filter = new NavFilter();
    private final NavPoint from = new NavPoint();
    private final NavPoint to = new NavPoint();
    private final NavRayHit hit = new NavRayHit();

    /** 16 x 16 m with a block from x 10 to 12, z 4 to 12. */
    private static NavInput room() {
        NavInput in = NavMeshBuilderTest.plane(16f);
        TestLevel.box(in, 10f, 0f, 4f, 12f, 1.5f, 12f);
        return in;
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 8f})
    void aRayIsFreeOnTheFloorAndStoppedByAWall(float tileSize) {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(room(), tileSize));
        assertThat(query.nearest(new Vector3(3f, 0f, 7f), filter, from)).isTrue();
        assertThat(query.raycast(from, new Vector3(4f, 0f, 14f), filter, hit)).isTrue();
        assertThat(hit.blocked).isFalse();
        assertThat(hit.fraction).isEqualTo(1f);
        assertThat(hit.normal.isZero()).isTrue();
        assertThat(hit.point.epsilonEquals(4f, 0.2f, 14f, 0.21f)).isTrue();

        assertThat(query.raycast(from, new Vector3(13f, 0f, 9f), filter, hit)).isFalse();
        assertThat(hit.blocked).isTrue();
        assertThat(hit.normal.epsilonEquals(-1f, 0f, 0f, 0.15f)).as("%s", hit.normal).isTrue();
        assertThat(hit.point.x).as("the agent's radius before it").isCloseTo(9.5f, within(0.35f));
        assertThat(hit.fraction).isCloseTo((hit.point.x - 3f) / 10f, within(0.01f));
    }

    @Test
    void groundThatIsNotAllowedStopsARay() {
        NavInput in = NavMeshBuilderTest.plane(16f);
        in.markBox(new BoundingBox(new Vector3(8f, -1f, -1f), new Vector3(12f, 1f, 17f)), NavAreas.WATER);
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(in, 0f));
        query.nearest(new Vector3(3f, 0f, 7f), filter, from);
        assertThat(query.raycast(from, new Vector3(14f, 0f, 7f), filter, hit)).isTrue();
        filter.includeAreas &= ~(1 << NavAreas.WATER);
        assertThat(query.raycast(from, new Vector3(14f, 0f, 7f), filter, hit)).isFalse();
        assertThat(hit.point.x).isCloseTo(8f, within(0.35f));
    }

    @Test
    void theNearestPointIsOnTheFloorOneStandsOn() {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(TestLevel.build(), 16f));
        assertThat(query.nearest(new Vector3(8f, 3.9f, 17f), filter, to)).isTrue();
        assertThat(to.position.y).as("the bridge").isGreaterThan(3.7f);
        assertThat(query.nearest(new Vector3(8f, 0.1f, 17f), filter, to)).isTrue();
        assertThat(to.position.y).as("the road").isLessThan(0.5f);
        // Over the 20 degree ramp near its foot, 2.4 m up: the ramp's box is there, the ramp is not.
        Vector3 over = new Vector3(-11f, 3f, 3f);
        assertThat(query.nearest(over, new Vector3(0.1f, 0.3f, 0.1f), filter, to)).isFalse();
        assertThat(to.valid()).isFalse();
        assertThat(query.nearest(over, filter, to)).isTrue();
        assertThat(to.valid()).isTrue();
        assertThat(to.position.x).isEqualTo(-11f);
        assertThat(to.position.z).isEqualTo(3f);
    }

    @Test
    void aStepSlidesAlongAWall() {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(room(), 8f));
        query.nearest(new Vector3(9f, 0f, 7f), filter, from);
        assertThat(query.moveAlongSurface(from, new Vector3(9.2f, 5f, 7.5f), filter, to)).isTrue();
        assertThat(to.position.x).isCloseTo(9.2f, within(0.01f));
        assertThat(to.position.z).isCloseTo(7.5f, within(0.01f));
        assertThat(to.position.y).isLessThan(0.41f);

        for (int i = 0; i < 40; i++) {   // always towards the wall and along it, across the tile border at z 8
            Vector3 p = from.position;
            assertThat(query.moveAlongSurface(from, new Vector3(p.x + 0.1f, p.y, p.z + 0.1f), filter, from)).isTrue();
        }
        assertThat(from.position.z).isCloseTo(11f, within(0.2f));
        assertThat(from.position.x).as("still before the block").isBetween(9.2f, 9.8f);
    }

    @Test
    void aStepGoesUpARamp() {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(TestLevel.build(), 16f));
        query.nearest(new Vector3(-11f, 0f, 6f), filter, from);
        for (int i = 0; i < 110; i++) {
            query.moveAlongSurface(from, new Vector3(-11f, 0f, from.position.z - 0.1f), filter, from);
        }
        assertThat(from.position.z).isCloseTo(-5f, within(0.05f));
        assertThat(from.position.y).as("on the platform").isBetween(2.9f, 3.4f);
        Vector3 height = new Vector3();
        from.position.y = 9f;
        assertThat(query.heightAt(from, height)).isTrue();
        assertThat(height.y).isBetween(2.9f, 3.4f);
    }

    @Test
    void aPointOfATileTakenAwayIsRefused() {
        NavMesh mesh = NavMeshBuilderTest.build(room(), 8f);
        NavQuery query = new NavQuery(mesh);
        query.nearest(new Vector3(3f, 0f, 3f), filter, from);
        mesh.removeTile(0, 0);
        assertThat(query.raycast(from, new Vector3(4f, 0f, 4f), filter, hit)).isFalse();
        assertThat(hit.blocked).isTrue();
        assertThat(query.heightAt(from, new Vector3())).isFalse();
        assertThat(query.moveAlongSurface(from, new Vector3(4f, 0f, 4f), filter, to)).isFalse();
        assertThat(query.randomPointAround(from, 2f, filter, new RandomXS128(1), to)).isFalse();
        assertThat(query.heightAt(new NavPoint(), new Vector3())).as("no point at all").isFalse();
    }
}
