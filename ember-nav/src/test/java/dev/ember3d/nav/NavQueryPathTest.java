package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Ways over ramps, round water and through links (F3-096, criteria 1 and 2). */
class NavQueryPathTest {

    private final NavFilter filter = new NavFilter();
    private final NavMeshPath path = new NavMeshPath();
    private final Vector3 tmp = new Vector3();

    private Vector3 end() {
        return path.corner(path.size() - 1, tmp);
    }

    private float farthestZ() {
        float z = 0f;
        for (int i = 0; i < path.size(); i++) {
            z = Math.max(z, path.corner(i, tmp).z);
        }
        return z;
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 16f})
    void theWayToTheBridgeGoesUpARamp(float tileSize) {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(TestLevel.build(), tileSize));
        assertThat(query.findPath(new Vector3(8f, 0f, 17f), new Vector3(8f, 4f, 17f), filter, path)).isTrue();
        assertThat(path.partial()).isFalse();
        assertThat(end().epsilonEquals(8f, 4f, 17f, 0.4f)).as("%s", end()).isTrue();
        // Out from under the bridge, 17 m along it to a ramp's foot, and up: far more than the 4 m between them.
        assertThat(path.length()).isBetween(28f, 45f);
        for (int i = 0; i < path.size(); i++) {
            assertThat(path.kind(i)).isEqualTo(NavCornerKind.WALK);
            assertThat(path.linkUserId(i)).isEqualTo(-1);
        }

        // The platform with the 50 degree slope: only up to its foot.
        assertThat(query.findPath(new Vector3(-1f, 0f, 10f), new Vector3(-1f, 3f, -8f), filter, path)).isTrue();
        assertThat(path.partial()).isTrue();
        assertThat(end().y).isLessThan(1f);
    }

    /** 24 x 24 m with water across it from x 8 to 16, from z 0 up to the given z. */
    private static NavInput pool(float toZ) {
        NavInput in = NavMeshBuilderTest.plane(24f);
        in.markBox(new BoundingBox(new Vector3(8f, -1f, -1f), new Vector3(16f, 1f, toZ)), NavAreas.WATER);
        return in;
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 8f})
    void aWayGoesRoundWaterThatCostsMore(float tileSize) {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(pool(16f), tileSize));
        Vector3 from = new Vector3(4f, 0f, 10f);
        Vector3 to = new Vector3(20f, 0f, 10f);
        assertThat(query.findPath(from, to, filter, path)).isTrue();
        assertThat(farthestZ()).as("round it").isGreaterThan(15.5f);
        assertThat(path.length()).isBetween(19f, 23f);

        filter.setCost(NavAreas.WATER, 1f);
        assertThat(query.findPath(from, to, filter, path)).isTrue();
        assertThat(path.length()).as("through it").isCloseTo(16f, within(0.1f));
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 8f})
    void withoutAWayThePathEndsAtTheShore(float tileSize) {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(pool(30f), tileSize));
        filter.excludeAreas = 1 << NavAreas.WATER;
        assertThat(query.findPath(new Vector3(4f, 0f, 3f), new Vector3(20f, 0f, 12f), filter, path)).isTrue();
        assertThat(path.partial()).isTrue();
        assertThat(end().x).as("the shore").isBetween(7.2f, 8.3f);
        assertThat(end().z).as("across from the goal").isCloseTo(12f, within(0.7f));

        // A goal in the water itself is walked up to as well.
        assertThat(query.findPath(new Vector3(4f, 0f, 3f), new Vector3(12f, 0f, 20f), filter, path)).isTrue();
        assertThat(path.partial()).isTrue();
        assertThat(end().x).isBetween(7.2f, 8.3f);
        assertThat(end().z).isCloseTo(20f, within(0.7f));

        // And one who stands in it gets out.
        assertThat(query.findPath(new Vector3(12f, 0f, 20f), new Vector3(4f, 0f, 20f), filter, path)).isTrue();
        assertThat(path.partial()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 16f})
    void aLinkIsTwoCornersWithItsNumber(float tileSize) {
        NavInput in = TestLevel.build();
        in.addLink(new Vector3(1.5f, 3f, -8f), new Vector3(3.5f, 0f, -8f), 0.6f, true, NavLinkKind.JUMP, 9);
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(in, tileSize));
        Vector3 top = new Vector3(-1f, 3f, -8f);
        Vector3 ground = new Vector3(4.5f, 0f, -8f);
        assertThat(query.findPath(top, ground, filter, path)).isTrue();
        assertThat(path.partial()).isFalse();
        assertThat(path.size()).isEqualTo(4);
        assertThat(path.kind(0)).isEqualTo(NavCornerKind.WALK);
        for (int i = 1; i <= 2; i++) {
            assertThat(path.kind(i)).isEqualTo(NavCornerKind.JUMP);
            assertThat(path.linkUserId(i)).isEqualTo(9);
        }
        assertThat(path.kind(3)).isEqualTo(NavCornerKind.WALK);
        assertThat(path.corner(1, tmp).epsilonEquals(1.5f, 3f, -8f, 0.7f)).as("%s", tmp).isTrue();
        assertThat(path.corner(2, tmp).epsilonEquals(3.5f, 0f, -8f, 0.7f)).as("%s", tmp).isTrue();

        assertThat(query.findPath(ground, top, filter, path)).as("and back").isTrue();
        assertThat(path.kind(1)).isEqualTo(NavCornerKind.JUMP);
        assertThat(path.corner(1, tmp).y).isLessThan(0.5f);
        assertThat(path.corner(2, tmp).y).isGreaterThan(2.5f);

        filter.includeLinks = ~(1 << NavLinkKind.JUMP.ordinal());
        assertThat(query.findPath(top, ground, filter, path)).isTrue();
        assertThat(path.partial()).as("no other way down").isTrue();
    }

    @Test
    void withoutDropsTheWayGoesRound() {
        NavInput in = TestLevel.build();
        in.addLink(new Vector3(-8.6f, 3f, -12f), new Vector3(-6.5f, 0f, -12f), 0.6f, false, NavLinkKind.DROP, 7);
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(in, 16f));
        Vector3 top = new Vector3(-11f, 3f, -12f);
        Vector3 beside = new Vector3(-6f, 0f, -12f);
        assertThat(query.findPath(top, beside, filter, path)).isTrue();
        assertThat(path.partial()).isFalse();
        assertThat(path.kind(1)).isEqualTo(NavCornerKind.DROP);
        assertThat(path.linkUserId(1)).isEqualTo(7);
        float down = path.length();

        filter.includeLinks &= ~(1 << NavLinkKind.DROP.ordinal());
        assertThat(query.findPath(top, beside, filter, path)).isTrue();
        assertThat(path.partial()).isFalse();
        assertThat(path.length()).isGreaterThan(down + 15f);
        for (int i = 0; i < path.size(); i++) {
            assertThat(path.kind(i)).isEqualTo(NavCornerKind.WALK);
        }
    }

    @Test
    void aPathFromTheStartOfALinkBeginsWithIt() {
        NavInput in = TestLevel.build();
        in.addLink(new Vector3(1.4f, 3f, -8f), new Vector3(3.5f, 0f, -8f), 0.6f, false, NavLinkKind.DROP, 1);
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(in, 0f));
        query.findPath(new Vector3(-1f, 3f, -8f), new Vector3(5f, 0f, -8f), filter, path);
        Vector3 start = path.corner(1, new Vector3());
        assertThat(query.findPath(start, new Vector3(5f, 0f, -8f), filter, path)).isTrue();
        assertThat(path.size()).isEqualTo(3);
        assertThat(path.kind(0)).isEqualTo(NavCornerKind.DROP);
        assertThat(path.kind(1)).isEqualTo(NavCornerKind.DROP);
        assertThat(path.kind(2)).isEqualTo(NavCornerKind.WALK);
    }

    @Test
    void aWayTooLongForThePathOrTheSearchIsPartial() {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(TestLevel.build(), 16f));
        Vector3 from = new Vector3(8f, 0f, 17f);
        Vector3 to = new Vector3(8f, 4f, 17f);
        assertThat(query.findPath(from, to, filter, path)).isTrue();
        assertThat(path.size()).isGreaterThan(3);
        NavMeshPath small = new NavMeshPath(3);
        assertThat(query.findPath(from, to, filter, small)).isTrue();
        assertThat(small.size()).isEqualTo(3);
        assertThat(small.partial()).isTrue();
        assertThat(small.corner(2, new Vector3())).isEqualTo(path.corner(2, tmp));

        NavQuery hasty = new NavQuery(NavMeshBuilderTest.build(TestLevel.build(), 16f), 3);
        assertThat(hasty.findPath(from, to, filter, path)).isTrue();
        assertThat(path.partial()).isTrue();
    }

    @Test
    void aLinkIsNeverCutInHalf() {
        NavInput in = TestLevel.build();
        in.addLink(new Vector3(1.5f, 3f, -8f), new Vector3(3.5f, 0f, -8f), 0.6f, true, NavLinkKind.JUMP, 9);
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(in, 0f));
        NavMeshPath small = new NavMeshPath(2);
        query.findPath(new Vector3(-1f, 3f, -8f), new Vector3(4.5f, 0f, -8f), filter, small);
        assertThat(small.partial()).isTrue();
        assertThat(small.size()).isEqualTo(2);
        assertThat(small.kind(1)).isEqualTo(NavCornerKind.WALK);
    }

    @Test
    void pointsOffTheMeshGiveNoPath() {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(8f), 0f));
        Vector3 on = new Vector3(4f, 0f, 4f);
        assertThat(query.findPath(on, on, filter, path)).isTrue();
        assertThat(path.length()).isZero();
        assertThat(query.findPath(on, new Vector3(20f, 0f, 4f), filter, path)).isFalse();
        assertThat(path.size()).isZero();
        assertThat(query.findPath(new Vector3(4f, 9f, 4f), on, filter, path)).isFalse();
        assertThat(query.findPath(new Vector3(Float.NaN, 0f, 4f), on, filter, path)).isFalse();
        assertThat(new NavQuery(NavMeshBuilderTest.build(new NavInput(), 0f)).findPath(on, on, filter, path))
                .as("an empty mesh").isFalse();
    }

    @Test
    void misuseIsNamed() {
        NavMesh mesh = NavMeshBuilderTest.build(NavMeshBuilderTest.plane(8f), 0f);
        NavQuery query = new NavQuery(mesh);
        assertThatThrownBy(() -> new NavQuery(mesh, 0)).hasMessageContaining("maxNodes");
        assertThatThrownBy(() -> new NavMeshPath(1)).hasMessageContaining("2 corners");
        assertThatThrownBy(() -> filter.setCost(NavAreas.WATER, 0f)).hasMessageContaining("excludeAreas");
        assertThatThrownBy(() -> filter.setCost(NavAreas.WATER, Float.NaN)).hasMessageContaining("NaN");
        assertThatThrownBy(() -> filter.setCost(40, 1f)).hasMessageContaining("40");
        assertThatThrownBy(() -> path.kind(0)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThat(filter.cost(NavAreas.WATER)).isEqualTo(3f);
        mesh.dispose();
        assertThatThrownBy(() -> query.findPath(tmp, tmp, filter, path)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("disposed");
    }
}
