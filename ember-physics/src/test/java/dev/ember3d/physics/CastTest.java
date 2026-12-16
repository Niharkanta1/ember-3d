package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** Rays and casts of shapes (F3-061, acceptance 1, 2 and 4). */
class CastTest {

    private static final int ALL = ~0;
    private static final Vector3 DOWN = new Vector3(0f, -1f, 0f);
    private static final Vector3 UP = new Vector3(0f, 1f, 0f);

    private final CastHit hit = new CastHit();

    private static Vector3 v(float x, float y, float z) {
        return new Vector3(x, y, z);
    }

    private static RigidBody still(RigidBody body) {
        body.type = RigidBody.Type.STATIC;
        return body;
    }

    private void check(int entity, float distance, Vector3 point, Vector3 normal, float exact) {
        assertThat(hit.entity).isEqualTo(entity);
        assertThat(hit.distance).isCloseTo(distance, within(exact));
        assertThat(hit.point.dst(point)).as("point " + hit.point).isLessThan(exact);
        assertThat(hit.normal.dst(normal)).as("normal " + hit.normal).isLessThan(0.01f);
    }

    @Test
    void aRayHitsEveryShapeWhereItIs() {
        try (Scene scene = new Scene()) {
            int box = scene.add(Scene.box(RigidBody.Type.STATIC, 1f, 0.5f, 1f), 0f, 1f, 0f);
            int ball = scene.add(still(Scene.ball(0.5f)), 5f, 1f, 0f);
            int capsule = scene.add(still(Scene.capsule()), 10f, 1f, 0f);
            int hull = scene.add(still(Scene.hull()), 15f, 1f, 0f);
            int mesh = scene.add(Scene.ground(true), 0f, 0f, 30f);
            scene.steps(1);
            Physics p = scene.physics;

            assertThat(p.raycast(v(0.3f, 5f, 0.2f), v(0f, -7f, 0f), 10f, ALL, hit)).isTrue();
            check(box, 3.5f, v(0.3f, 1.5f, 0.2f), UP, 0.001f);
            assertThat(p.raycast(v(-5f, 1f, 0f), v(1f, 0f, 0f), 10f, ALL, hit)).isTrue();
            check(box, 4f, v(-1f, 1f, 0f), v(-1f, 0f, 0f), 0.001f);
            assertThat(p.raycast(v(5f, 5f, 0f), DOWN, 10f, ALL, hit)).isTrue();
            check(ball, 3.5f, v(5f, 1.5f, 0f), UP, 0.001f);
            assertThat(p.raycast(v(10f, 5f, 0f), DOWN, 10f, ALL, hit)).isTrue();
            check(capsule, 3.5f, v(10f, 1.5f, 0f), UP, 0.001f);
            assertThat(p.raycast(v(15f, 5f, 0f), DOWN, 10f, ALL, hit)).isTrue();
            check(hull, 3.75f, v(15f, 1.25f, 0f), UP, 0.001f);
            assertThat(p.raycast(v(0.3f, 5f, 30.2f), DOWN, 10f, ALL, hit)).isTrue();
            check(mesh, 5f, v(0.3f, 0f, 30.2f), UP, 0.001f);
            assertThat(p.raycast(v(0.3f, -5f, 30.2f), UP, 10f, ALL, hit)).as("from below").isTrue();
            check(mesh, 5f, v(0.3f, 0f, 30.2f), DOWN, 0.001f);

            hit.entity = -7;
            assertThat(p.raycast(v(0f, 5f, 0f), DOWN, 3.4f, ALL, hit)).as("too short").isFalse();
            assertThat(p.raycast(v(0f, 5f, 0f), v(0f, 0f, 0f), 10f, ALL, hit)).as("no direction").isFalse();
            assertThat(hit.entity).as("left as it was").isEqualTo(-7);
            assertThat(p.raycast(v(0f, 1f, 0f), DOWN, 10f, ALL, hit)).as("from inside").isTrue();
            check(box, 0f, v(0f, 1f, 0f), UP, 0.001f);
            assertThat(p.raycast(v(0f, 1f, 0f), DOWN, 0f, ALL, hit)).as("inside, no distance").isTrue();
            assertThat(hit.distance).isZero();
            assertThat(p.raycast(v(0f, 50f, 0f), DOWN, Float.MAX_VALUE, ALL, hit)).isTrue();
            check(box, 48.5f, v(0f, 1.5f, 0f), UP, 0.02f);
            assertThat(p.raycast(v(0f, 5f, 0f), v(0f, -1e30f, 0f), 10f, ALL, hit)).as("long direction").isTrue();
            assertThat(p.raycast(v(0f, 5f, 0f), v(0f, -1e-30f, 0f), 10f, ALL, hit)).as("tiny direction").isTrue();
        }
    }

    @Test
    void shapesStopWhereTheyTouch() {
        try (Scene scene = new Scene()) {
            int box = scene.add(Scene.box(RigidBody.Type.STATIC, 1f, 0.5f, 1f), 0f, 1f, 0f);
            int mesh = scene.add(Scene.ground(true), 0f, 0f, 30f);
            scene.steps(1);
            Physics p = scene.physics;
            int none = World.NONE;

            assertThat(p.sphereCast(v(0.2f, 5f, 0f), 0.5f, DOWN, 10f, ALL, none, hit)).isTrue();
            check(box, 3f, v(0.2f, 1.5f, 0f), UP, 0.01f);
            assertThat(p.sphereCast(v(1.2f, 5f, 0f), 0.5f, DOWN, 10f, ALL, none, hit)).as("at the edge").isTrue();
            assertThat(hit.normal.x).isBetween(0.3f, 0.5f);
            assertThat(p.sphereCast(v(1.6f, 5f, 0f), 0.5f, DOWN, 10f, ALL, none, hit)).as("beside it").isFalse();
            assertThat(p.capsuleCast(v(0f, 5f, 0f), 0.3f, 2f, null, DOWN, 10f, ALL, none, hit)).isTrue();
            check(box, 2.5f, v(0f, 1.5f, 0f), UP, 0.01f);
            Quaternion lying = new Quaternion(Vector3.Z, 90f);
            assertThat(p.capsuleCast(v(0f, 5f, 0f), 0.3f, 2f, lying, DOWN, 10f, ALL, none, hit)).isTrue();
            assertThat(hit.distance).isCloseTo(3.2f, within(0.01f));
            assertThat(p.capsuleCast(v(0f, 5f, 0f), 0.3f, 0.1f, null, DOWN, 10f, ALL, none, hit)).as("a ball").isTrue();
            assertThat(hit.distance).isCloseTo(3.2f, within(0.01f));
            Vector3 flat = v(1f, 0.1f, 0.2f);
            assertThat(p.boxCast(v(0f, 5f, 0f), flat, null, DOWN, 10f, ALL, none, hit)).isTrue();
            assertThat(hit.distance).isCloseTo(3.4f, within(0.01f));
            assertThat(p.boxCast(v(0f, 5f, 0f), flat, lying, DOWN, 10f, ALL, none, hit)).as("on end").isTrue();
            assertThat(hit.distance).isCloseTo(2.5f, within(0.01f));
            assertThat(p.boxCast(v(1.5f, 5f, 0f), flat, lying, DOWN, 10f, ALL, none, hit)).as("past it").isFalse();

            assertThat(p.sphereCast(v(0f, 1.8f, 0f), 0.5f, DOWN, 10f, ALL, none, hit)).as("overlapping").isTrue();
            assertThat(hit.distance).isZero();
            assertThat(hit.normal.y).isCloseTo(1f, within(0.01f));
            assertThat(p.sphereCast(v(0.3f, 5f, 30.2f), 0.5f, DOWN, 10f, ALL, none, hit)).isTrue();
            check(mesh, 4.5f, v(0.3f, 0f, 30.2f), UP, 0.01f);
            assertThat(p.sphereCast(v(0.3f, -5f, 30.2f), 0.5f, UP, 10f, ALL, none, hit)).as("from below").isTrue();
            check(mesh, 4.5f, v(0.3f, 0f, 30.2f), DOWN, 0.01f);
        }
    }

    @Test
    void masksAndTheIgnoredEntityAreFollowed() {
        try (Scene scene = new Scene()) {
            int[] plates = new int[4];
            for (int i = 0; i < plates.length; i++) {
                RigidBody plate = Scene.box(RigidBody.Type.STATIC, 1f, 0.1f, 1f);
                if (i % 2 == 1) {
                    plate.type = RigidBody.Type.KINEMATIC;
                }
                plate.layer = i == 3 ? 31 : i;
                plate.mask = 0;   // a query does not ask the body's own mask
                plates[i] = scene.add(plate, 0f, 5f - i, 0f);
                scene.steps(1);
                for (int round = 0; round < 2; round++) {   // masks in turn, also while layers are still being added
                    for (int k = 0; k <= i; k++) {
                        int mask = 1 << (k == 3 ? 31 : k);
                        assertThat(scene.physics.raycast(v(0f, 9f, 0f), DOWN, 20f, mask, hit)).isTrue();
                        assertThat(hit.entity).isEqualTo(plates[k]);
                        assertThat(scene.physics.sphereCast(v(0f, 9f, 0f), 0.2f, DOWN, 20f, mask, World.NONE, hit))
                                .isTrue();
                        assertThat(hit.entity).isEqualTo(plates[k]);
                    }
                }
            }
            assertThat(scene.physics.raycast(v(0f, 9f, 0f), DOWN, 20f, 0, hit)).isFalse();
            assertThat(scene.physics.raycast(v(0f, 9f, 0f), DOWN, 20f, 1 << 9, hit)).isFalse();

            assertThat(scene.physics.raycast(v(0f, 9f, 0f), DOWN, 20f, ALL, plates[0], hit)).isTrue();
            assertThat(hit.entity).as("behind the ignored one").isEqualTo(plates[1]);
            assertThat(scene.physics.sphereCast(v(0f, 9f, 0f), 0.2f, DOWN, 20f, ALL, plates[0], hit)).isTrue();
            assertThat(hit.entity).isEqualTo(plates[1]);
            assertThat(scene.physics.raycast(v(0f, 9f, 0f), DOWN, 20f, ALL, hit)).isTrue();
            assertThat(hit.entity).as("only that call ignored it").isEqualTo(plates[0]);
            assertThat(scene.physics.raycast(v(0f, 9f, 0f), DOWN, 20f, ALL, 123456, hit)).isTrue();
        }
    }

    @Test
    void whatWasDestroyedSinceTheLastStepIsNotHit() {
        try (Scene scene = new Scene()) {
            int top = scene.add(Scene.box(RigidBody.Type.STATIC, 1f, 0.1f, 1f), 0f, 2f, 0f);
            int below = scene.add(Scene.box(RigidBody.Type.STATIC, 1f, 0.1f, 1f), 0f, 1f, 0f);
            scene.steps(1);
            scene.world.destroy(top);
            assertThat(scene.physics.raycast(v(0f, 9f, 0f), DOWN, 20f, ALL, hit)).isTrue();
            assertThat(hit.entity).isEqualTo(below);
            scene.world.remove(below, RigidBody.class);
            assertThat(scene.physics.sphereCast(v(0f, 9f, 0f), 0.1f, DOWN, 20f, ALL, World.NONE, hit)).isFalse();
            assertThat(scene.steps(1).physics.bodyCount()).isZero();
        }
    }
}
