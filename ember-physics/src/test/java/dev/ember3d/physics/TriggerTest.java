package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.TriggerEntered;
import dev.ember3d.collision.TriggerExited;
import org.junit.jupiter.api.Test;

/** Zones (F3-061, acceptance 5, 6 and 12). */
class TriggerTest {

    private static RigidBody zone(RigidBody.Type type, float half) {
        RigidBody body = Scene.box(type, half, half, half);
        body.trigger = true;
        return body;
    }

    private static int inside(Scene scene, int zone) {
        return scene.physics.inside(zone, new IntArray());
    }

    @Test
    void aFallingBodyEntersOnceAndLeavesOnceAndIsNotStopped() {
        try (Scene scene = Scene.withEvents()) {
            int zone = scene.add(zone(RigidBody.Type.STATIC, 1f), 0f, 0f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 3f, 0f);
            int held = 0;
            for (int i = 0; i < 120; i++) {
                scene.steps(1);
                float y = scene.at(crate).position.y;
                if (Math.abs(Math.abs(y) - 1.3f) > 0.03f) {
                    assertThat(inside(scene, zone)).as("at " + y).isEqualTo(Math.abs(y) < 1.3f ? 1 : 0);
                }
                held += inside(scene, zone);
            }
            assertThat(held).isGreaterThan(10);
            assertThat(scene.sent).containsExactly(new TriggerEntered(zone, crate), new TriggerExited(zone, crate));
            assertThat(scene.velocity(crate).y).as("not stopped").isLessThan(-15f);
            assertThat(scene.physics.hasBody(zone)).isFalse();
            assertThat(scene.physics.bodyCount()).isEqualTo(1);
        }
    }

    @Test
    void sleepingTeleportedAndDestroyedBodiesAreFollowed() {
        try (Scene scene = Scene.withEvents()) {
            scene.floor();
            int zone = scene.add(zone(RigidBody.Type.STATIC, 1f), 0f, 0f, 0f);
            int a = scene.add(Scene.crate(), 0f, 0.3f, 0f);
            int b = scene.add(Scene.crate(), 5f, 0.3f, 0f);
            scene.seconds(2f);
            assertThat(scene.physics.awakeCount()).as("a zone keeps nothing awake").isZero();
            assertThat(scene.sent).containsExactly(new TriggerEntered(zone, a));
            assertThat(inside(scene, zone)).isEqualTo(1);

            scene.sent.clear();
            scene.at(b).teleport(0f, 2.5f, 0f);
            scene.steps(1);
            assertThat(scene.sent).isEmpty();
            scene.at(b).teleport(0f, 1f, 0f);
            assertThat(scene.steps(1).sent).containsExactly(new TriggerEntered(zone, b));
            scene.at(b).teleport(5f, 0.3f, 0f);
            assertThat(scene.steps(1).sent).hasSize(2).last().isEqualTo(new TriggerExited(zone, b));

            scene.seconds(2f);
            scene.sent.clear();
            scene.physics.refresh(zone);
            assertThat(scene.steps(1).sent).as("a refresh reports nothing anew").isEmpty();
            scene.world.destroy(a);
            assertThat(scene.steps(1).sent).containsExactly(new TriggerExited(zone, a));
            assertThat(inside(scene, zone)).isZero();

            int c = scene.add(Scene.crate(), 0f, 0.3f, 0f);
            scene.steps(1);
            scene.world.remove(c, RigidBody.class);
            assertThat(scene.steps(1).sent).endsWith(new TriggerEntered(zone, c), new TriggerExited(zone, c));
        }
    }

    @Test
    void aZoneThatGoesLetsEverythingLeave() {
        try (Scene scene = Scene.withEvents()) {
            scene.floor();
            int a = scene.add(Scene.crate(), 0f, 0.3f, 0f);
            scene.seconds(2f);
            assertThat(scene.physics.awakeCount()).isZero();
            int zone = scene.add(zone(RigidBody.Type.STATIC, 1f), 0f, 0f, 0f);
            assertThat(scene.steps(1).sent).as("a new zone sees who sleeps in it")
                    .containsExactly(new TriggerEntered(zone, a));
            scene.world.destroy(zone);
            assertThat(scene.steps(1).sent).hasSize(2).last().isEqualTo(new TriggerExited(zone, a));
            assertThat(inside(scene, zone)).isZero();

            int solid = scene.add(zone(RigidBody.Type.STATIC, 1f), 0f, 0f, 0f);
            scene.steps(1);
            scene.world.get(solid, RigidBody.class).trigger = false;
            scene.physics.refresh(solid);
            assertThat(scene.physics.hasBody(solid)).isTrue();
            assertThat(scene.steps(1).sent).last().isEqualTo(new TriggerExited(solid, a));
        }
    }

    @Test
    void aKinematicZoneFindsASleepingBodyWithoutWakingIt() {
        try (Scene scene = Scene.withEvents()) {
            scene.floor();
            int a = scene.add(Scene.crate(), 0f, 0.3f, 0f);
            int carrier = scene.add(Scene.box(RigidBody.Type.STATIC, 0.1f, 0.1f, 0.1f), 5f, 9f, 0f);
            RigidBody range = zone(RigidBody.Type.KINEMATIC, 1f);
            range.offset.set(0f, 0f, 1f);
            int zone = scene.add(range, 0f, 0f, 0f);
            scene.at(zone).position.set(0f, -9f, -1f);
            scene.world.transforms().setParent(zone, carrier, false);
            scene.seconds(2f);
            assertThat(scene.sent).isEmpty();
            for (int i = 0; i < 100; i++) {
                scene.at(carrier).position.x -= 0.1f;
                scene.steps(1);
                boolean near = Math.abs(scene.at(carrier).position.x) < 1.29f;
                boolean far = Math.abs(scene.at(carrier).position.x) > 1.31f;
                assertThat(inside(scene, zone)).isBetween(near ? 1 : 0, far ? 0 : 1);
            }
            assertThat(scene.sent).containsExactly(new TriggerEntered(zone, a), new TriggerExited(zone, a));
            assertThat(scene.physics.isAwake(a)).isFalse();
        }
    }

    @Test
    void zonesNoticeMovingBodiesOfTheirLayersOnly() {
        try (Scene scene = Scene.withEvents()) {
            RigidBody z = zone(RigidBody.Type.STATIC, 1f);
            z.layer = 2;
            z.mask = 1 << 5 | 1 << 6;
            int zone = scene.add(z, 0f, 0f, 0f);
            scene.add(zone(RigidBody.Type.KINEMATIC, 1f), 0f, 0f, 0f);
            RigidBody wall = Scene.box(RigidBody.Type.STATIC, 1f, 1f, 1f);
            wall.layer = 5;
            scene.add(wall, 0f, 0f, 0f);
            scene.add(Scene.box(RigidBody.Type.KINEMATIC, 1f, 1f, 1f), 0f, 0f, 0f);   // layer 0
            RigidBody shy = Scene.box(RigidBody.Type.KINEMATIC, 1f, 1f, 1f);
            shy.layer = 6;
            shy.mask = ~(1 << 2);
            scene.add(shy, 0f, 0f, 0f);
            RigidBody seen = Scene.box(RigidBody.Type.KINEMATIC, 0.1f, 0.1f, 0.1f);
            seen.layer = 6;
            int entity = scene.add(seen, 0f, 0f, 0f);
            scene.steps(1);
            IntArray out = new IntArray();
            assertThat(scene.physics.inside(zone, out)).isEqualTo(1);
            assertThat(out.get(0)).isEqualTo(entity);

            CastHit hit = new CastHit();
            assertThat(scene.physics.raycast(new Vector3(0f, 9f, 0f), new Vector3(0f, -1f, 0f), 20f, 1 << 2, hit))
                    .as("rays do not find zones").isFalse();
        }
    }

    @Test
    void turnedAndOffsetZonesAreWhereTheyShouldBe() {
        try (Scene scene = Scene.withEvents()) {
            RigidBody z = Scene.hull();   // a hull's centre of mass need not be its origin
            z.type = RigidBody.Type.STATIC;
            z.trigger = true;
            z.offset.set(2f, 0f, 0f);
            int zone = scene.add(z, 0f, 5f, 0f);
            scene.at(zone).rotation.set(Vector3.Y, 90f);   // 2 along X becomes -2 along Z
            RigidBody probe = Scene.ball(0.05f);
            probe.gravityScale = 0f;
            int there = scene.add(probe, 0f, 5f, -2f);
            RigidBody probe2 = Scene.ball(0.05f);
            probe2.gravityScale = 0f;
            scene.add(probe2, 2f, 5f, 0f);
            assertThat(scene.steps(1).sent).containsExactly(new TriggerEntered(zone, there));
        }
    }
}
