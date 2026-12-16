package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.management.OperatingSystemMXBean;
import dev.ember3d.ecs.World;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Bodies come and go with their components, and scenes free their memory (F3-060, acceptance 8). */
class LifecycleTest {

    @Test
    void bodiesFollowEntitiesAndComponents() {
        try (Scene scene = new Scene()) {
            int a = scene.add(Scene.crate(), 0f, 0f, 0f);
            int b = scene.add(Scene.crate(), 2f, 0f, 0f);
            assertThat(scene.physics.bodyCount()).as("noticed at the next step").isZero();
            assertThat(scene.steps(1).physics.bodyCount()).isEqualTo(2);

            scene.world.destroy(a);
            int c = scene.add(Scene.crate(), 4f, 0f, 0f);   // takes the slot of a
            scene.steps(1);
            assertThat(scene.physics.bodyCount()).isEqualTo(2);
            assertThat(scene.physics.hasBody(a)).isFalse();
            assertThat(scene.physics.hasBody(c)).isTrue();

            scene.world.remove(b, RigidBody.class);
            assertThat(scene.steps(1).physics.bodyCount()).isEqualTo(1);

            RigidBody ball = scene.world.add(c, Scene.ball(0.5f));   // replaces the box
            ball.mass = 3f;
            assertThat(scene.steps(1).physics.getMass(c)).isEqualTo(3f);
            scene.world.destroy(c);
            assertThat(scene.steps(1).physics.bodyCount()).as("the last one too").isZero();
        }
    }

    @Test
    void clearingTheWorldFreesThePhysics() {
        Scene scene = new Scene();
        scene.floor();
        int crate = scene.add(Scene.crate(), 0f, 1f, 0f);
        scene.steps(10);

        scene.world.clear();

        assertThat(scene.physics.bodyCount()).isZero();
        assertThatThrownBy(() -> scene.physics.addImpulse(crate, 0f, 1f, 0f)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("disposed");
        scene.physics.dispose();   // a second time does nothing
    }

    @Test
    void aPhysicsBelongsToOneWorld() {
        try (Scene scene = new Scene()) {
            World other = new World(true);
            assertThatThrownBy(() -> new PhysicsSystem(other, scene.physics))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void fiveHundredScenesDoNotGrowTheProcess() {
        long[] memory = new long[9];   // after 100, 150, ... 500 scenes
        for (int i = 1; i <= 500; i++) {
            try (Scene scene = new Scene()) {
                scene.add(Scene.ground(false), 0f, 0f, 0f);
                for (int k = 0; k < 20; k++) {
                    RigidBody body = k % 2 == 0 ? Scene.hull() : Scene.capsule();
                    body.offset.set(0f, 0.1f, 0f);
                    scene.add(body, k % 5, 1f + k, k % 3);
                }
                scene.steps(5);
                scene.world.destroy(scene.add(Scene.crate(), 0f, 1f, 0f));
            }
            if (i >= 100 && i % 50 == 0) {
                memory[i / 50 - 2] = outsideTheJavaHeap();
            }
        }
        // Java's own memory jumps by some MB now and then, up or down; a leak grows in every stretch. So the median
        // of the eight stretches counts, for all eight.
        long[] stretches = new long[8];
        for (int i = 0; i < stretches.length; i++) {
            stretches[i] = memory[i + 1] - memory[i];
        }
        Arrays.sort(stretches);
        float grown = (stretches[3] + stretches[4]) / 2f * stretches.length / 1048576f;
        System.out.println("grown by 400 scenes: " + grown + " MB");
        assertThat(grown).as("MB grown by 400 scenes").isLessThan(2f);   // F3-060 allows 5; 0.6 is the noise
    }

    /** The process's memory without the Java heap, whose size the garbage collector changes as it likes. */
    private static long outsideTheJavaHeap() {
        System.gc();
        OperatingSystemMXBean os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        return os.getCommittedVirtualMemorySize() - Runtime.getRuntime().totalMemory();
    }
}
