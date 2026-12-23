package dev.ember3d.kit.vehicle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** The way through the points of a track (F3-139, criterion 4 and what drivers ask). */
class TrackTest {

    static final float RADIUS = 60f;

    static int point(World world, int order, float x, float y, float z) {
        int e = world.create();
        world.add(e, new Transform()).position.set(x, y, z);
        world.add(e, new TrackPoint()).order = order;
        return e;
    }

    /** Round the origin, to the right as seen from above: from +Z over -X. */
    static World ring(int points) {
        World world = new World(true);
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            point(world, i, -(float) Math.sin(a) * RADIUS, 0f, (float) Math.cos(a) * RADIUS);
        }
        return world;
    }

    @Test
    void aRingIsRound() {
        Track track = Track.read(ring(12), "track");
        assertThat(track.length()).isCloseTo((float) (2 * Math.PI * RADIUS), within(2f));
        Vector3 at = new Vector3();
        for (float d = -50f; d < track.length() + 50f; d += 7f) {
            assertThat(track.at(d, 0f, at).len()).isCloseTo(RADIUS, within(0.3f));
            assertThat(Math.abs(track.bend(d))).isCloseTo(1f / RADIUS, within(0.004f));
            assertThat(track.way(d, track.nearest(at))).isCloseTo(0f, within(0.05f));
            assertThat(track.way(d, track.nearest(at, d + 10f))).isCloseTo(0f, within(0.05f));
        }
    }

    @Test
    void rightIsRight() {
        Track track = Track.read(ring(12), "track");
        Vector3 at = new Vector3();
        // From (0, 60) towards -X, as seen from above with +Z up the page and +X to the left: a bend to one side only.
        Vector3 way = track.direction(0f, new Vector3());
        assertThat(way.x).isLessThan(-0.99f);
        Vector3 right = new Vector3(way).crs(Vector3.Y);
        track.at(0f, 3f, at);
        assertThat(at.cpy().sub(0f, 0f, RADIUS).dot(right)).isCloseTo(3f, within(0.05f));
        assertThat(track.side(at, 0f)).isCloseTo(3f, within(0.05f));
        // It bends towards the middle of the ring.
        assertThat(Math.signum(track.bend(0f))).isEqualTo(Math.signum(new Vector3(0f, 0f, -1f).dot(right)));
        assertThat(track.yaw(0f)).isCloseTo(-90f, within(1f));
    }

    @Test
    void twoWaysCloseByAreNotMixedUp() {
        World world = new World(true);
        float[][] eight = {{0, 0, 0}, {30, 0, 30}, {60, 0, 0}, {30, 0, -30}, {0, 6, 0}, {-30, 0, 30}, {-60, 0, 0},
                {-30, 0, -30}};
        for (int i = 0; i < eight.length; i++) {
            point(world, i, eight[i][0], eight[i][1], eight[i][2]);
        }
        Track track = Track.read(world, "track");
        Vector3 at = new Vector3();
        float hint = 0f;
        for (float d = 0f; d < track.length(); d += 0.7f) {
            hint = track.nearest(track.at(d, 1f, at), hint);
            assertThat(Math.abs(track.way(d, hint))).as("at %s", d).isLessThan(2f);
        }
    }

    @Test
    void mistakesAreNamed() {
        World world = new World(true);
        point(world, 0, 0f, 0f, 0f);
        point(world, 1, 20f, 0f, 0f);
        int third = point(world, 2, 20f, 0f, 20f);
        assertThat(Track.problem(world, "track")).contains("at least 4 points (has 3)");
        assertThatThrownBy(() -> Track.read(world, "track")).hasMessageContaining("at least 4 points");
        point(world, 2, 0f, 0f, 20f);
        assertThat(Track.problem(world, "track")).contains("two points with order 2");
        TrackPoint p = world.get(third, TrackPoint.class);
        p.order = 5;
        assertThat(Track.problem(world, "track")).isNull();
        world.get(third, Transform.class).position.set(0.5f, 0f, 20f);
        assertThat(Track.problem(world, "track")).contains("points 2 and 5 less than 2 m apart");
        world.get(third, Transform.class).position.set(10f, 0f, 40f);
        p.halfWidth = 0f;
        assertThat(Track.problem(world, "track")).contains("no width at point 5");
    }
}
