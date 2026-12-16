package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import org.junit.jupiter.api.Test;

/** What overlaps a shape (F3-061, acceptance 3 and 4). */
class OverlapTest {

    private static final int ALL = ~0;

    private final IntArray out = new IntArray();

    private static Vector3 v(float x, float y, float z) {
        return new Vector3(x, y, z);
    }

    @Test
    void eachEntityOnceAndNothingBeside() {
        try (Scene scene = new Scene()) {
            int mesh = scene.add(Scene.ground(true), 0f, 0f, 0f);
            int a = scene.add(Scene.box(RigidBody.Type.STATIC, 0.5f, 0.5f, 0.5f), 0f, 3f, 0f);
            RigidBody other = Scene.box(RigidBody.Type.KINEMATIC, 0.5f, 0.5f, 0.5f);
            other.layer = 4;
            int b = scene.add(other, 2f, 3f, 0f);
            scene.steps(1);
            Physics p = scene.physics;

            assertThat(p.overlapSphere(v(0f, 0.4f, 0f), 2f, ALL, out)).as("many triangles").isEqualTo(1);
            assertThat(out.get(0)).isEqualTo(mesh);
            assertThat(p.overlapSphere(v(0f, -3f, 0f), 2f, ALL, out)).as("below a mesh").isZero();
            assertThat(out.size).as("cleared").isZero();
            assertThat(p.overlapSphere(v(1f, 3f, 0f), 0.6f, ALL, out)).isEqualTo(2);
            assertThat(out.toArray()).containsExactlyInAnyOrder(a, b);
            assertThat(p.overlapSphere(v(1f, 3f, 0f), 0.6f, 1 << 4, out)).isEqualTo(1);
            assertThat(out.get(0)).isEqualTo(b);
            assertThat(p.overlapSphere(v(1f, 3f, 0f), 0.45f, ALL, out)).as("between them").isZero();
            assertThat(p.overlapSphere(v(0f, 3f, 0f), 0.1f, ALL, out)).as("wholly inside").isEqualTo(1);

            Quaternion lying = new Quaternion(Vector3.Z, 90f);
            assertThat(p.overlapBox(v(1f, 3f, 0f), v(0.1f, 0.8f, 0.1f), null, ALL, out)).isZero();
            assertThat(p.overlapBox(v(1f, 3f, 0f), v(0.1f, 0.8f, 0.1f), lying, ALL, out)).isEqualTo(2);
            assertThat(p.overlapCapsule(v(1f, 3f, 0f), 0.1f, 1.6f, null, ALL, out)).isZero();
            assertThat(p.overlapCapsule(v(1f, 3f, 0f), 0.1f, 1.6f, lying, ALL, out)).isEqualTo(2);

            scene.world.destroy(a);
            assertThat(p.overlapSphere(v(1f, 3f, 0f), 0.6f, ALL, out)).as("a is gone").isEqualTo(1);
        }
    }

    @Test
    void moreCapsuleSizesThanAreKeptStillWork() {
        try (Scene scene = new Scene()) {
            scene.floor();
            scene.steps(1);
            for (int round = 0; round < 2; round++) {
                for (int i = 1; i <= 20; i++) {
                    float height = 1f + i * 0.1f;
                    assertThat(scene.physics.overlapCapsule(v(0f, height / 2f + 0.01f, 0f), 0.2f, height, null, ALL,
                            out)).isZero();
                    assertThat(scene.physics.overlapCapsule(v(0f, height / 2f - 0.01f, 0f), 0.2f, height, null, ALL,
                            out)).isEqualTo(1);
                }
            }
        }
    }
}
