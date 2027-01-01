package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A world that grows in small groups stays fast to search (F3-062, acceptance 9). */
class SortingTest {

    @Test
    @Tag("timing")
    void groupsOf40StaticBodiesAreSorted() {
        try (Scene scene = new Scene()) {
            for (int i = 0; i < 2000; i++) {
                scene.add(Scene.box(RigidBody.Type.STATIC, 0.5f, 0.5f, 0.5f), i % 50 * 2f, 0f, i / 50 * 2f);
                if (i % 40 == 39) {
                    scene.steps(1);
                }
            }
            CastHit hit = new CastHit();
            Vector3 from = new Vector3();
            Vector3 down = new Vector3(0f, -1f, 0f);
            float best = Float.MAX_VALUE;
            for (int round = 0; round < 10; round++) {
                long start = System.nanoTime();
                for (int i = 0; i < 5000; i++) {
                    scene.physics.raycast(from.set(i % 100, 5f, i / 100 % 80), down, 20f, ~0, hit);
                }
                best = Math.min(best, (System.nanoTime() - start) / 5000f / 1000f);
            }
            System.out.println("a ray over 2000 bodies added in groups of 40: " + best + " us");
            assertThat(best).as("us for a ray").isLessThan(2f);
        }
    }
}
