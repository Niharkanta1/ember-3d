package dev.ember3d.collision;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import org.junit.jupiter.api.Test;

/** Trigger events and grid sync (F3-023, acceptance criteria 6 and 7). */
class CollisionTriggerTest {

    private final CollisionWorld w = new CollisionWorld();

    @Test
    void enteringAndLeavingAreReportedOnce() {
        int door = w.box(0f, 3f, 1f, 1f, 0f);
        w.c(door).trigger = true;
        int m = w.mover(0f, 0f, 0.4f);
        w.step();
        assertThat(w.events).isEmpty();

        w.collision.move(m, 0f, 2f);
        w.step();
        w.step();
        assertThat(w.events).containsExactly(new TriggerEntered(door, m));
        IntArray in = new IntArray();
        w.collision.inside(door, in);
        assertThat(in.first()).isEqualTo(m);

        w.collision.move(m, 0f, 3f);
        w.step();
        assertThat(w.events).containsExactly(new TriggerEntered(door, m), new TriggerExited(door, m));
    }

    @Test
    void destroyingReportsLeaving() {
        int zone = w.box(0f, 0f, 2f, 2f, 0f);
        w.c(zone).trigger = true;
        int a = w.circle(0f, 0f, 0.3f);
        int b = w.circle(1f, 0f, 0.3f);
        w.step();
        assertThat(w.events).containsExactly(new TriggerEntered(zone, a), new TriggerEntered(zone, b));

        w.world.destroy(a);
        w.step();
        assertThat(w.events).contains(new TriggerExited(zone, a));

        w.world.destroy(zone);
        w.step();
        assertThat(w.events).contains(new TriggerExited(zone, b));
    }

    @Test
    void triggersRespectLayersAndHeights() {
        int zone = w.box(0f, 0f, 2f, 2f, 0f);
        w.c(zone).trigger = true;
        w.c(zone).mask = 1 << 1;
        int ignored = w.circle(0f, 0f, 0.3f);           // layer 0
        int seen = w.circle(0.5f, 0f, 0.3f);
        w.c(seen).layer = 1;
        int above = w.circle(-0.5f, 0f, 0.3f);
        w.c(above).layer = 1;
        w.t(above).position.y = 5f;
        w.step();

        assertThat(w.events).containsExactly(new TriggerEntered(zone, seen));
        assertThat(ignored).isNotEqualTo(above);
    }

    @Test
    void teleportedAndChangedCollidersAreReindexedByTheStep() {
        int box = w.box(0f, 0f, 0.5f, 0.5f, 0f);
        w.step();
        IntArray out = new IntArray();
        assertThat(w.collision.overlapPoint(0f, 0f, 1f, ~0, out)).isEqualTo(1);

        w.t(box).position.set(20f, 0f, 20f);             // teleport across many cells
        w.step();
        assertThat(w.collision.overlapPoint(0f, 0f, 1f, ~0, out)).isZero();
        assertThat(w.collision.overlapPoint(20f, 20f, 1f, ~0, out)).isEqualTo(1);

        w.c(box).halfX = 5f;                             // grown
        w.step();
        assertThat(w.collision.overlapPoint(24f, 20f, 1f, ~0, out)).isEqualTo(1);

        w.world.remove(box, Collider.class);
        w.step();
        assertThat(w.collision.overlapPoint(20f, 20f, 1f, ~0, out)).isZero();
    }

    @Test
    void invalidCollidersAreSkipped() {
        int bad = w.polygon(0f, 0f, 0f, 0f, 2f, 0f, 1f, 0.2f, 2f, 2f, 0f, 2f);   // concave
        int bad2 = w.box(5f, 0f, 1f, 1f, 0f);
        w.c(bad2).layer = 40;
        w.step();
        IntArray out = new IntArray();
        assertThat(w.collision.overlapPoint(0.5f, 1f, 1f, ~0, out)).isZero();
        assertThat(w.collision.overlapPoint(5f, 0f, 1f, ~0, out)).isZero();
        assertThat(bad).isNotEqualTo(bad2);
    }
}
