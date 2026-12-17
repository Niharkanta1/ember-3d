package dev.ember3d.demo.platformer3d;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.demo.platformer.fixture.HeadlessLevel;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** The hero runs over the whole valley, over the edges of its pieces in both directions (F3-071, criterion 4). */
class GroundWalkTest {

    /** Ways that are free of trees and buildings: from x, z to x, z. */
    private static final float[][] WAYS = {
            {0, -31, 2, -20}, {2, -20, 10, -14}, {14, -21, -9, -22}, {-9, -22, -20, -25}, {-20, -25, -9, -22},
            {2, 5, -6, 7}, {-6, 7, 9, 10}, {9, 10, 17, 13}, {17, 13, 2, 5}};

    @Test
    void theHeroIsNotCaughtOnTheGround() throws Exception {
        try (HeadlessLevel play = new HeadlessLevel("map.valley")) {
            play.run.start();
            play.rest(0.3f);
            for (float[] way : WAYS) {
                play.world.get(play.run.hero(), Transform.class).teleport(way[0], 12f, way[1]);
                play.until("standing", 5f, () -> play.controller().grounded);
                Vector3 start = new Vector3(play.feet());
                float before = play.run.seconds();
                play.runTo(way[2], way[3]);
                float flat = (float) Math.hypot(way[2] - start.x, way[3] - start.z);
                float speed = flat / (play.run.seconds() - before);
                assertThat(speed).as("metres a second from %s, %s to %s, %s", way[0], way[1], way[2], way[3])
                        .isGreaterThan(3.3f);
            }
        }
    }
}
