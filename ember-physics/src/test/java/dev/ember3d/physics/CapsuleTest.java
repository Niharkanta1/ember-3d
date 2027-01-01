package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.sun.management.OperatingSystemMXBean;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Capsules come and go with their components, follow their Transform and name what is wrong (F3-064). */
class CapsuleTest {

    private final CapsuleMove out = new CapsuleMove();

    private static int capsule(Scene scene, float x, float y, float z) {
        int entity = scene.world.create();
        scene.world.setName(entity, "walker");
        scene.world.add(entity, new Transform()).teleport(x, y, z);
        scene.world.add(entity, new CapsuleBody());
        return entity;
    }

    @Test
    void theyFollowEntitiesAndComponents() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int a = capsule(scene, 0f, 0f, 0f);
            int b = capsule(scene, 3f, 0f, 0f);
            scene.steps(1);
            assertThat(scene.physics.bodyCount()).as("bodies only").isEqualTo(1);
            assertThat(scene.physics.hasCapsule(a)).isTrue();
            assertThat(scene.physics.hasBody(a)).isFalse();

            CastHit hit = new CastHit();
            Vector3 from = new Vector3(0f, 5f, 0f);
            Vector3 down = new Vector3(0f, -1f, 0f);
            assertThat(scene.physics.raycast(from, down, 10f, ~0, hit)).isTrue();
            assertThat(hit.entity).isEqualTo(a);
            scene.world.remove(a, CapsuleBody.class);
            assertThat(scene.physics.raycast(from, down, 10f, ~0, hit)).isTrue();
            assertThat(hit.entity).as("gone at once").isNotEqualTo(a);
            assertThat(scene.physics.hasCapsule(a)).isFalse();

            scene.at(b).position.set(0f, 0f, 0f);   // moved by the game
            scene.steps(1);
            assertThat(scene.physics.raycast(from, down, 10f, ~0, hit)).isTrue();
            assertThat(hit.entity).isEqualTo(b);
            scene.world.get(b, CapsuleBody.class).height = 1f;
            scene.physics.refresh(b);
            scene.physics.raycast(from, down, 10f, ~0, hit);
            assertThat(hit.distance).isCloseTo(4f, within(0.03f));
        }
    }

    @Test
    void aChildIsMovedInTheWorld() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int parent = scene.world.create();
            scene.world.add(parent, new Transform()).teleport(2f, 1f, 0f);
            int child = capsule(scene, 0f, -1f, 0f);
            scene.world.transforms().setParent(child, parent, false);
            for (int i = 0; i < 60; i++) {
                scene.physics.moveCapsule(child, new Vector3(1f, 0f, 0f), true, Scene.STEP, out);
                scene.steps(1);
            }
            Vector3 at = scene.world.transforms().getWorldPosition(child, new Vector3());
            assertThat(at.dst(3f, 0f, 0f)).as(at.toString()).isLessThan(0.01f);
            assertThat(out.grounded).isTrue();
        }
    }

    @Test
    void mistakesAreNamed() {
        wrong(c -> c.radius = 0f, "radius");
        wrong(c -> c.radius = Float.NaN, "radius");
        wrong(c -> c.height = 0.6f, "twice the radius");
        wrong(c -> c.maxSlope = 90f, "maxSlope");
        wrong(c -> c.stepHeight = 1f, "stepHeight");
        wrong(c -> c.stepHeight = -1f, "stepHeight");
        wrong(c -> c.mass = 0f, "mass");
        wrong(c -> c.pushMass = -1f, "pushMass");
        wrong(c -> c.layer = 32, "layer");
        try (Scene scene = new Scene()) {
            int entity = capsule(scene, 0f, 0f, 0f);
            assertThatThrownBy(() -> scene.physics.moveCapsule(entity, new Vector3(Float.NaN, 0f, 0f), true,
                    Scene.STEP, out)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("moveCapsule");
            assertThatThrownBy(() -> scene.physics.moveCapsule(World.NONE, new Vector3(), true, Scene.STEP, out))
                    .isInstanceOf(IllegalArgumentException.class);
            int plain = scene.add(Scene.crate(), 5f, 0f, 0f);
            assertThatThrownBy(() -> scene.physics.capsuleFits(plain, new Vector3()))
                    .hasMessageContaining("needs a CapsuleBody");
        }
    }

    private void wrong(Consumer<CapsuleBody> mistake, String part) {
        try (Scene scene = new Scene()) {
            int entity = capsule(scene, 0f, 0f, 0f);
            mistake.accept(scene.world.get(entity, CapsuleBody.class));
            scene.steps(2);   // goes on
            assertThatThrownBy(() -> scene.physics.moveCapsule(entity, new Vector3(), true, Scene.STEP, out))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(part)
                    .hasMessageContaining("walker");
        }
    }

    @Test
    void manyOfThemDoNotGrowTheProcess() {
        assertThat(LifecycleTest.leastOf(this::grown, 5f)).as("MB grown by 2000 scenes").isLessThan(5f);
    }

    private float grown() {
        long[] memory = new long[9];
        for (int i = 1; i <= 4000; i++) {
            try (Scene scene = new Scene()) {
                scene.floor();
                int[] made = new int[20];
                for (int k = 0; k < made.length; k++) {
                    made[k] = capsule(scene, k, 0f, 0f);
                    scene.world.get(made[k], CapsuleBody.class).radius = 0.2f + 0.01f * k;
                }
                for (int step = 0; step < 3; step++) {
                    for (int entity : made) {
                        scene.physics.moveCapsule(entity, new Vector3(0f, 0f, 1f), true, Scene.STEP, out);
                    }
                    scene.steps(1);
                }
                for (int k = 0; k < made.length; k += 2) {
                    scene.world.destroy(made[k]);
                }
                scene.steps(1);
            }
            if (i >= 2000 && i % 250 == 0) {   // Java itself still grows in the first ones
                System.gc();
                memory[i / 250 - 8] = ((OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean())
                        .getCommittedVirtualMemorySize() - Runtime.getRuntime().totalMemory();
            }
        }
        long[] stretches = new long[8];
        for (int i = 0; i < stretches.length; i++) {
            stretches[i] = memory[i + 1] - memory[i];
        }
        Arrays.sort(stretches);
        float grown = 8f * (stretches[3] + stretches[4]) / 2f / 1048576f;
        System.out.println("grown by 2000 scenes with 20 capsules: " + grown + " MB");
        return grown;
    }
}
