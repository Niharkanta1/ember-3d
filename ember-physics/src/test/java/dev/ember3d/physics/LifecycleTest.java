package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.debug.DebugOverlay;
import com.sun.management.OperatingSystemMXBean;
import dev.ember3d.ecs.World;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Bodies come and go with their components, and scenes free their memory (F3-060, acceptance 8). */
class LifecycleTest {

    private static final Vector3 FROM = new Vector3(0f, 8f, 0f);
    private static final Vector3 DOWN = new Vector3(0f, -1f, 0f);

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
    void manyScenesDoNotGrowTheProcess() {
        // F3-060 allows 5 MB for 400
        assertThat(leastOf(this::scenes, 10f)).as("MB grown by 2000 scenes").isLessThan(10f);
    }

    private float scenes() {
        CastHit hit = new CastHit();
        IntArray found = new IntArray();
        long javaHeap = 0L;
        long[] memory = new long[9];   // after 1000, 1250, ... 3000 scenes
        for (int i = 1; i <= 3000; i++) {
            try (Scene scene = Scene.withEvents()) {
                scene.add(Scene.ground(false), 0f, 0f, 0f);
                for (int k = 0; k < 20; k++) {
                    RigidBody body = k % 2 == 0 ? Scene.hull() : Scene.capsule();
                    body.offset.set(0f, 0.1f, 0f);
                    body.hitSpeed = k % 3;
                    scene.add(body, k % 5, 1f + k, k % 3);
                }
                for (int k = 0; k < 4; k++) {
                    RigidBody zone = k % 2 == 0 ? Scene.hull() : Scene.box(RigidBody.Type.KINEMATIC, 1f, 1f, 1f);
                    zone.type = RigidBody.Type.KINEMATIC;
                    zone.trigger = true;
                    zone.layer = k;
                    scene.add(zone, k, 1f, 0f);
                }
                scene.steps(5);
                for (int k = 0; k < 12; k++) {   // more capsule sizes than are kept
                    scene.physics.capsuleCast(FROM, 0.2f, 1f + k, null, DOWN, 20f, 1 << k, 0, hit);
                    scene.physics.overlapSphere(FROM, 5f, ~0, found);
                    scene.physics.raycast(FROM, DOWN, 20f, ~0, hit);
                }
                scene.world.destroy(scene.add(Scene.crate(), 0f, 1f, 0f));
            }
            if (i >= 1000 && i % 250 == 0) {
                memory[i / 250 - 4] = outsideTheJavaHeap();
                if (i == 1000) {
                    javaHeap = usedJavaHeap();
                }
            }
        }
        // The library keeps some Java objects for good (HitListener), which the numbers below would not show.
        float kept = (usedJavaHeap() - javaHeap) / 1048576f;
        System.out.println("kept in the Java heap: " + kept + " MB");
        assertThat(kept).as("MB kept in the Java heap by 2000 scenes").isLessThan(2f);
        // Java's own memory jumps by some MB now and then, up or down; a leak grows in every stretch. So the median
        // of the eight stretches counts, for all eight.
        float grown = median(memory);
        System.out.println("grown by 2000 scenes: " + grown + " MB");
        return grown;
    }

    @Test
    void levelsHullsAndDrawingsDoNotGrowTheProcess() {
        assertThat(leastOf(this::levels, 5f)).as("MB grown by 800 levels").isLessThan(5f);
    }

    /** The other programs and Java itself move these numbers too; what leaks grows every time. */
    static float leastOf(Supplier<Float> grown, float allowed) {
        float least = grown.get();
        for (int i = 0; i < 2 && least >= allowed; i++) {
            least = Math.min(least, grown.get());
        }
        return least;
    }

    private float levels() {
        try (Models models = new Models()) {
            DebugOverlay debug = new DebugOverlay(true, true);
            long[] memory = new long[9];
            for (int i = 1; i <= 1400; i++) {   // Java itself still grows in the first 600
                try (Scene scene = models.scene()) {
                    models.loader().load(scene.world, "level.bodies");
                    RigidBody table = new RigidBody();
                    table.type = RigidBody.Type.DYNAMIC;
                    table.shape = RigidBody.Shape.HULLS;
                    table.model = "model.table";
                    int entity = scene.add(table, 3f, 4f, 2f);
                    scene.physics.makeBodies();
                    scene.steps(2);
                    // a new drawing each time, so nothing is kept
                    assertThat(new BodyDrawing().draw(scene.world, entity, table, models.assets, debug)).isNull();
                    debug.toggle();
                    debug.toggle();
                }
                if (i >= 600 && i % 100 == 0) {
                    memory[i / 100 - 6] = outsideTheJavaHeap();
                }
            }
            float grown = median(memory);
            System.out.println("grown by 800 levels: " + grown + " MB");
            return grown;
        }
    }

    @Test
    void jointsAndMoversDoNotGrowTheProcess() {
        assertThat(leastOf(this::joints, 5f)).as("MB grown by 800 scenes with 48 000 joints").isLessThan(5f);
    }

    private float joints() {
        long[] memory = new long[9];
        for (int i = 1; i <= 1200; i++) {
            try (Scene scene = new Scene()) {
                int post = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 0.1f, 1f, 0.1f), 0f, 0f, 0f);
                scene.world.add(post, new PathMover()).by.x = 2f;
                int[] held = new int[40];
                for (int k = 0; k < held.length; k++) {
                    held[k] = scene.add(Scene.crate(), k, 0f, k % 3);
                    Joint joint = scene.world.add(held[k], new Joint());
                    joint.type = Joint.Type.values()[k % 4];
                    joint.other = k % 3 == 0 ? null : scene.world.ref(k % 3 == 1 ? post : held[k - 1]);
                    joint.max = 1f;
                    joint.spring = k % 5;
                }
                scene.steps(3);
                for (int k = 0; k < held.length; k += 2) {
                    if (k % 4 == 0) {
                        scene.physics.refresh(held[k]);
                    } else {
                        scene.world.destroy(held[k]);
                    }
                }
                scene.steps(2);
            }
            if (i >= 400 && i % 100 == 0) {
                memory[i / 100 - 4] = outsideTheJavaHeap();
            }
        }
        float grown = median(memory);
        System.out.println("grown by 800 scenes with joints: " + grown + " MB");
        return grown;
    }

    /** The middle one of the eight stretches between the numbers, for all eight, in MB. */
    private static float median(long[] memory) {
        long[] stretches = new long[8];
        for (int i = 0; i < stretches.length; i++) {
            stretches[i] = memory[i + 1] - memory[i];
        }
        Arrays.sort(stretches);
        return (stretches[3] + stretches[4]) / 2f * stretches.length / 1048576f;
    }

    private static long usedJavaHeap() {
        System.gc();
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    /** The process's memory without the Java heap, whose size the garbage collector changes as it likes. */
    private static long outsideTheJavaHeap() {
        System.gc();
        OperatingSystemMXBean os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        return os.getCommittedVirtualMemorySize() - Runtime.getRuntime().totalMemory();
    }
}
