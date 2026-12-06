package dev.ember3d.collision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** Moves with sliding (F3-023, acceptance criteria 1-4). */
class CollisionMoveTest {

    private final CollisionWorld w = new CollisionWorld();

    @Test
    void stopsAtAWallAndSlidesAlongIt() {
        int wall = w.box(0f, 2f, 5f, 0.5f, 0f);   // z 1.5 .. 2.5
        int m = w.mover(0f, 0f, 0.5f);
        w.step();

        MoveResult r = w.collision.move(m, 1f, 3f);   // diagonal into the wall

        assertThat(r.hit).isTrue();
        assertThat(r.entity).isEqualTo(wall);
        assertThat(r.normalZ).isCloseTo(-1f, within(1e-4f));
        assertThat(w.t(m).position.z).isCloseTo(1f, within(1e-3f));      // touching: 1.5 - 0.5
        assertThat(w.t(m).position.x).isCloseTo(1f, within(1e-3f));      // the x part is kept: it slid
        Mover mover = w.world.get(m, Mover.class);
        assertThat(mover.hit).isTrue();
        assertThat(mover.hitEntity).isEqualTo(wall);
    }

    @Test
    void neverTunnelsThroughAThinWallAtSpeed() {
        w.box(0f, 3f, 5f, 0.05f, 0f);   // 10 cm thick
        int m = w.mover(0f, 0f, 0.3f);
        w.step();

        w.collision.move(m, 0f, 8f);   // more than 4 radii in one move

        assertThat(w.t(m).position.z).isLessThan(3f - 0.05f - 0.3f + 1e-3f);
    }

    @Test
    void cornersAndTurnedBoxesAndPolygonsNeverLeaveTheMoverInside() {
        w.box(2f, 0f, 0.5f, 3f, 0f);
        w.box(0f, 2f, 3f, 0.5f, 0f);       // an inside corner at (1.5, 1.5)
        int turned = w.box(-3f, -3f, 1f, 1f, 45f);
        int poly = w.polygon(3f, -3f, -1f, -1f, 1f, -1f, 0f, 1.5f);
        int m = w.mover(0f, 0f, 0.4f);
        w.step();

        for (int i = 0; i < 60; i++) {   // push into the corner, then round the room
            w.collision.move(m, 0.2f, 0.2f);
        }
        assertThat(w.collision.overlapCircle(w.t(m).position.x, w.t(m).position.z, 0.399f, 1f, ~0, new com.badlogic.gdx.utils.IntArray()))
                .as("inside the corner").isEqualTo(1);   // only itself
        assertThat(w.t(m).position.x).isLessThan(1.5f - 0.4f + 1e-3f);
        assertThat(w.t(m).position.z).isLessThan(1.5f - 0.4f + 1e-3f);

        w.t(m).position.set(-3f, 0f, 0f);
        w.step();
        w.collision.move(m, 0f, -3f);   // onto the turned box's corner
        assertThat(w.collision.overlaps(m, turned)).isFalse();

        w.t(m).position.set(3f, 0f, 0f);
        w.step();
        w.collision.move(m, 0f, -3f);   // onto the polygon's tip
        assertThat(w.collision.overlaps(m, poly)).isFalse();
        assertThat(w.world.get(m, Mover.class).hitEntity).isEqualTo(poly);
    }

    @Test
    void moversDoNotBlockEachOtherAndTriggersDoNotBlock() {
        int other = w.mover(1f, 0f, 0.5f);
        int trigger = w.box(0f, 1f, 1f, 0.2f, 0f);
        w.c(trigger).trigger = true;
        int m = w.mover(0f, 0f, 0.5f);
        w.step();

        assertThat(w.collision.move(m, 1f, 0f).hit).isFalse();
        assertThat(w.collision.move(m, 0f, 1f).hit).isFalse();
        assertThat(w.t(m).position.x).isCloseTo(1f, within(1e-5f));
        assertThat(w.t(m).position.z).isCloseTo(1f, within(1e-5f));
        assertThat(other).isNotEqualTo(World.NONE);
    }

    @Test
    void heightRangesAndLayersDecideWhatBlocks() {
        int high = w.box(0f, 2f, 5f, 0.5f, 0f);
        w.t(high).position.y = 3f;                 // 3 .. 5 m: above a 0 .. 2 m mover
        int otherLayer = w.box(0f, -2f, 5f, 0.5f, 0f);
        w.c(otherLayer).layer = 4;
        int m = w.mover(0f, 0f, 0.5f);
        w.c(m).mask = ~(1 << 4);                  // the mover ignores layer 4
        w.step();

        assertThat(w.collision.move(m, 0f, 3f).hit).as("passes under").isFalse();
        assertThat(w.collision.move(m, 0f, -6f).hit).as("other layer").isFalse();

        w.c(m).mask = ~0;
        w.c(otherLayer).mask = ~1;                // layer 4 ignores layer 0: one side is enough to pass
        w.step();
        assertThat(w.collision.move(m, 0f, 3f).hit).isFalse();
    }

    @Test
    void misuseIsReported() {
        int noMover = w.circle(0f, 0f, 0.5f);
        int box = w.box(3f, 0f, 0.5f, 0.5f, 0f);
        w.world.add(box, new Mover());

        assertThatThrownBy(() -> w.collision.move(noMover, 1f, 0f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mover");
        assertThatThrownBy(() -> w.collision.move(box, 1f, 0f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("BOX");
    }
}
