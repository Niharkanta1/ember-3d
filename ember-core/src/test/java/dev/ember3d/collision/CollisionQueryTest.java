package dev.ember3d.collision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.IntArray;
import org.junit.jupiter.api.Test;

/** Rays, circle casts and overlaps (F3-023, acceptance criterion 5). */
class CollisionQueryTest {

    private final CollisionWorld w = new CollisionWorld();
    private final RayHit hit = new RayHit();

    @Test
    void raycastFindsTheNearestShapeWithPointAndNormal() {
        int far = w.box(0f, 10f, 2f, 0.5f, 0f);
        int near = w.circle(0f, 5f, 1f);
        w.step();

        assertThat(w.collision.raycast(0f, 0f, 0f, 2f, 30f, 1f, ~0, hit)).isTrue();   // direction not unit length

        assertThat(hit.entity).isEqualTo(near);
        assertThat(hit.distance).isCloseTo(4f, within(1e-4f));
        assertThat(hit.z).isCloseTo(4f, within(1e-4f));
        assertThat(hit.normalZ).isCloseTo(-1f, within(1e-4f));
        assertThat(far).isNotEqualTo(near);
    }

    @Test
    void raycastHitsTurnedBoxesAndPolygons() {
        int turned = w.box(0f, 5f, 1f, 1f, 45f);   // a diamond: nearest corner at z = 5 - sqrt(2)
        w.step();
        assertThat(w.collision.raycast(0f, 0f, 0f, 1f, 30f, 1f, ~0, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(turned);
        assertThat(hit.distance).isCloseTo(5f - (float) Math.sqrt(2), within(1e-3f));

        CollisionWorld p = new CollisionWorld();
        int poly = p.polygon(5f, 0f, 0f, -1f, 1f, 0f, 0f, 1f, -1f, 0f);   // diamond at x 4 .. 6
        p.step();
        assertThat(p.collision.raycast(0f, 0.5f, 1f, 0f, 30f, 1f, ~0, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(poly);
        assertThat(hit.distance).isCloseTo(4.5f, within(1e-4f));
        assertThat(hit.normalX).isCloseTo(-(float) Math.sqrt(0.5), within(1e-4f));
        assertThat(hit.normalZ).isCloseTo((float) Math.sqrt(0.5), within(1e-4f));
    }

    @Test
    void circleCastTouchesEdgesAndCorners() {
        int box = w.box(0f, 5f, 1f, 1f, 0f);   // z 4 .. 6, x -1 .. 1
        w.step();
        assertThat(w.collision.circleCast(0f, 0f, 0f, 1f, 30f, 0.5f, 1f, ~0, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(box);
        assertThat(hit.distance).isCloseTo(3.5f, within(1e-4f));
        assertThat(hit.z).isCloseTo(3.5f, within(1e-4f));

        // passing beside the corner at x = 1.3: a ray misses, a 0.5 m circle grazes the corner
        assertThat(w.collision.raycast(1.3f, 0f, 0f, 1f, 30f, 1f, ~0, hit)).isFalse();
        assertThat(w.collision.circleCast(1.3f, 0f, 0f, 1f, 30f, 0.5f, 1f, ~0, hit)).isTrue();
        assertThat(hit.distance).isCloseTo(4f - (float) Math.sqrt(0.25f - 0.09f), within(1e-3f));
        assertThat(hit.normalX).isGreaterThan(0f);
    }

    @Test
    void startingInsideHitsAtZero() {
        int box = w.box(0f, 0f, 1f, 1f, 0f);
        w.step();
        assertThat(w.collision.raycast(0f, 0f, 1f, 0f, 5f, 1f, ~0, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(box);
        assertThat(hit.distance).isZero();
        assertThat(hit.normalX).isCloseTo(-1f, within(1e-5f));
    }

    @Test
    void masksHeightsAndTriggersFilterQueries() {
        int low = w.box(0f, 3f, 2f, 0.5f, 0f);
        w.c(low).maxY = 0.8f;                     // low cover
        int enemy = w.circle(0f, 6f, 0.5f);
        w.c(enemy).layer = 2;
        int trigger = w.box(0f, 1.5f, 2f, 0.2f, 0f);
        w.c(trigger).trigger = true;
        w.step();

        assertThat(w.collision.raycast(0f, 0f, 0f, 1f, 30f, 1f, ~0, hit)).isTrue();
        assertThat(hit.entity).as("over the cover, through the trigger").isEqualTo(enemy);
        assertThat(w.collision.raycast(0f, 0f, 0f, 1f, 30f, 0.5f, ~0, hit)).isTrue();
        assertThat(hit.entity).as("at 0.5 m the cover is hit").isEqualTo(low);
        assertThat(w.collision.raycast(0f, 0f, 0f, 1f, 30f, 1f, ~(1 << 2), hit)).as("enemy masked out").isFalse();

        w.collision.setQueryTriggers(true);
        assertThat(w.collision.raycast(0f, 0f, 0f, 1f, 30f, 1f, ~0, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(trigger);
    }

    @Test
    void overlapsFindWhatIsInAnArea() {
        int a = w.circle(0f, 0f, 0.5f);
        int b = w.box(1.2f, 0f, 0.5f, 0.5f, 0f);
        w.circle(5f, 5f, 0.5f);
        w.step();
        IntArray out = new IntArray();

        assertThat(w.collision.overlapCircle(0.6f, 0f, 0.2f, 1f, ~0, out)).isEqualTo(2);
        assertThat(out.contains(a) && out.contains(b)).isTrue();
        assertThat(w.collision.overlapPoint(1.2f, 0.4f, 1f, ~0, out)).isEqualTo(1);
        assertThat(out.first()).isEqualTo(b);
        assertThat(w.collision.overlapPoint(3f, 3f, 1f, ~0, out)).isZero();
        assertThat(w.collision.overlaps(a, b)).isFalse();
        w.t(b).position.x = 0.9f;
        w.step();
        assertThat(w.collision.overlaps(a, b)).isTrue();
    }
}
