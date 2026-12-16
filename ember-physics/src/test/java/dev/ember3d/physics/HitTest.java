package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Hits (F3-061, acceptance 7 and 8). */
class HitTest {

    private static List<BodiesHit> hits(Scene scene) {
        return scene.sent.stream().filter(BodiesHit.class::isInstance).map(BodiesHit.class::cast).toList();
    }

    @Test
    void aFallenBallReportsOneHitAtItsSpeed() {
        try (Scene scene = Scene.withEvents()) {
            int floor = scene.floor();
            RigidBody body = Scene.ball(0.3f);
            body.hitSpeed = 1f;
            int ball = scene.add(body, 2f, 3f, 1f);
            scene.seconds(3f);
            assertThat(hits(scene)).hasSize(1);
            BodiesHit hit = hits(scene).get(0);
            assertThat(hit.a()).isEqualTo(ball);
            assertThat(hit.b()).isEqualTo(floor);
            assertThat(hit.speed()).isCloseTo(7.28f, within(0.22f));
            assertThat(new Vector3(hit.x(), hit.y(), hit.z()).dst(2f, 0f, 1f)).isLessThan(0.02f);
            assertThat(hit.normalY()).as("from the floor to the ball").isCloseTo(1f, within(0.01f));
        }
    }

    @Test
    void theFloorMayAskToo() {
        try (Scene scene = Scene.withEvents()) {
            RigidBody plate = Scene.box(RigidBody.Type.STATIC, 5f, 0.5f, 5f);
            plate.hitSpeed = 2f;
            int floor = scene.add(plate, 0f, -0.5f, 0f);
            int slow = scene.add(Scene.ball(0.3f), 2f, 0.35f, 0f);
            int fast = scene.add(Scene.ball(0.3f), 0f, 3f, 0f);
            scene.seconds(2f);
            assertThat(hits(scene)).singleElement().satisfies(hit -> {
                assertThat(hit.a()).isEqualTo(floor);
                assertThat(hit.b()).isEqualTo(fast).isNotEqualTo(slow);
                assertThat(hit.normalY()).as("from the ball to the floor").isCloseTo(-1f, within(0.01f));
            });
        }
    }

    @Test
    void slidingAndRestingAreNoHits() {
        try (Scene scene = Scene.withEvents()) {
            scene.add(Scene.ground(true), 0f, 0f, 0f);
            RigidBody sliding = Scene.crate();
            sliding.hitSpeed = 0.5f;
            sliding.friction = 0f;
            sliding.startVelocity.set(8f, 0f, 0f);
            scene.add(sliding, -10f, 0.3f, 0.2f);
            RigidBody rolling = Scene.ball(0.3f);
            rolling.hitSpeed = 0.5f;
            rolling.startVelocity.set(5f, 0f, 0f);
            scene.add(rolling, -10f, 0.3f, 3.2f);
            scene.seconds(2f);
            assertThat(hits(scene)).isEmpty();
        }
    }

    @Test
    void aFastBallReportsItsWallAndAPairIsReportedOnce() {
        try (Scene scene = Scene.withEvents()) {
            int wall = scene.add(Scene.box(RigidBody.Type.STATIC, 0.05f, 2f, 2f), 5f, 0f, 0f);
            RigidBody shot = Scene.ball(0.1f);
            shot.fast = true;
            shot.gravityScale = 0f;
            shot.startVelocity.set(57f, 0f, 0f);
            shot.hitSpeed = 10f;
            int ball = scene.add(shot, 0f, 0f, 0f);
            scene.seconds(0.5f);
            assertThat(hits(scene)).singleElement().satisfies(hit -> {
                assertThat(hit.a()).isEqualTo(ball);
                assertThat(hit.b()).isEqualTo(wall);
                assertThat(hit.speed()).isCloseTo(57f, within(1f));
                assertThat(hit.x()).isCloseTo(4.95f, within(0.02f));
                assertThat(hit.normalX()).isCloseTo(-1f, within(0.01f));
            });
        }
        try (Scene scene = Scene.withEvents()) {
            int[] pair = new int[2];
            for (int i = 0; i < 2; i++) {
                RigidBody crate = Scene.crate();
                crate.gravityScale = 0f;
                crate.hitSpeed = 1f;
                crate.startVelocity.set(i == 0 ? 3f : -3f, 0f, 0f);
                pair[i] = scene.add(crate, i == 0 ? -1f : 1f, 0f, 0f);
            }
            scene.seconds(1f);
            assertThat(hits(scene)).as("both ask").singleElement().satisfies(hit -> {
                assertThat(hit.a()).isEqualTo(pair[0]);
                assertThat(hit.b()).isEqualTo(pair[1]);
                assertThat(hit.speed()).isCloseTo(6f, within(0.2f));
                assertThat(hit.normalX()).as("from b to a").isCloseTo(-1f, within(0.01f));
            });
        }
    }

    @Test
    void theCornerOfATumblingBodyCounts() {
        try (Scene scene = Scene.withEvents()) {
            scene.floor();
            RigidBody plank = Scene.box(RigidBody.Type.DYNAMIC, 1f, 0.1f, 0.1f);
            plank.hitSpeed = 0.5f;
            plank.startSpin.set(0f, 0f, 360f);   // its ends move at 6.3 m/s
            plank.gravityScale = 0f;
            scene.add(plank, 0f, 0.5f, 0f);
            scene.seconds(0.3f);
            assertThat(hits(scene)).isNotEmpty();
            assertThat(hits(scene).get(0).speed()).as("more than its centre, which stands still").isGreaterThan(4f);
        }
    }

    @Test
    void handlersMayDestroyAddAndAsk() {
        try (Scene scene = Scene.withEvents()) {
            scene.floor();
            IntArray found = new IntArray();
            int[] seen = new int[1];
            scene.events.on(BodiesHit.class, hit -> {
                if (!scene.world.isAlive(hit.a())) {
                    return;
                }
                seen[0]++;
                scene.physics.overlapSphere(new Vector3(hit.x(), hit.y(), hit.z()), 3f, ~0, found);
                scene.world.destroy(hit.a());
                if (scene.world.isAlive(hit.b())) {
                    scene.world.destroy(hit.b());
                }
                if (seen[0] < 5) {
                    scene.add(breakable(), seen[0], 2f, 0f);
                    scene.floor();
                }
            });
            scene.add(breakable(), 0f, 2f, 0f);
            scene.seconds(8f);
            assertThat(seen[0]).isEqualTo(5);
            assertThat(found.size).isPositive();
            assertThat(scene.physics.bodyCount()).isZero();
        }
    }

    private static RigidBody breakable() {
        RigidBody body = Scene.crate();
        body.hitSpeed = 2f;
        return body;
    }

    @Test
    void anExceptionInAHandlerLeavesThePhysicsUsable() {
        try (Scene scene = Scene.withEvents()) {
            scene.floor();
            int crate = scene.add(breakable(), 0f, 2f, 0f);
            scene.events.on(BodiesHit.class, hit -> {
                throw new IllegalStateException("the game's mistake");
            });
            assertThatThrownBy(() -> scene.seconds(2f)).hasStackTraceContaining("the game's mistake");
            scene.seconds(2f);
            assertThat(scene.at(crate).position.y).isCloseTo(0.3f, within(0.02f));
        }
    }

    @Test
    void manyHitsInOneStepAreAllReportedOnce() {
        try (Scene scene = Scene.withEvents()) {
            scene.floor();
            for (int i = 0; i < 400; i++) {
                scene.add(breakable(), i % 20 - 10f, 1f, i / 20 - 10f);
            }
            scene.seconds(1f);
            assertThat(hits(scene)).hasSize(400);
            assertThat(hits(scene).stream().map(BodiesHit::a).distinct()).hasSize(400);
        }
    }
}
