package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.World;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** Mistakes with queries, zones and hits give a message (F3-061, acceptance 10). */
class QueryMisuseTest {

    private static void refused(String part, ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(part);
    }

    @Test
    void wrongArgumentsAreNamed() {
        Vector3 at = new Vector3();
        Vector3 down = new Vector3(0f, -1f, 0f);
        Vector3 broken = new Vector3(Float.NaN, 0f, 0f);
        CastHit hit = new CastHit();
        IntArray out = new IntArray();
        Scene scene = new Scene();
        Physics p = scene.physics;
        refused("raycast", () -> p.raycast(broken, down, 1f, ~0, hit));
        refused("raycast: direction", () -> p.raycast(at, broken, 1f, ~0, hit));
        refused("maxDistance is -1", () -> p.raycast(at, down, -1f, ~0, hit));
        refused("maxDistance is NaN", () -> p.raycast(at, down, Float.NaN, ~0, hit));
        refused("sphereCast: radius is 0", () -> p.sphereCast(at, 0f, down, 1f, ~0, World.NONE, hit));
        refused("halfExtents.y", () -> p.boxCast(at, new Vector3(1f, 0f, 1f), null, down, 1f, ~0, World.NONE, hit));
        refused("not a rotation", () -> p.boxCast(at, new Vector3(1f, 1f, 1f), new Quaternion(0f, 0f, 0f, 0f), down,
                1f, ~0, World.NONE, hit));
        refused("capsuleCast: height", () -> p.capsuleCast(at, 1f, -1f, null, down, 1f, ~0, World.NONE, hit));
        refused("overlapSphere: radius", () -> p.overlapSphere(at, Float.POSITIVE_INFINITY, ~0, out));
        refused("overlapBox", () -> p.overlapBox(broken, new Vector3(1f, 1f, 1f), null, ~0, out));
        refused("overlapCapsule: radius", () -> p.overlapCapsule(at, -1f, 1f, null, ~0, out));
        assertThatThrownBy(() -> p.raycast(at, down, 1f, ~0, null)).isInstanceOf(NullPointerException.class)
                .hasMessage("out");
        assertThatThrownBy(() -> p.inside(0, null)).isInstanceOf(NullPointerException.class);
        assertThat(p.inside(99, out)).isZero();
        scene.close();
        assertThatThrownBy(() -> p.raycast(at, down, 1f, ~0, hit)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("disposed");
    }

    private static String logged(boolean events, RigidBody body) {
        try (Scene scene = events ? Scene.withEvents() : new Scene(); LogCapture log = LogCapture.start()) {
            int entity = scene.add(body, 0f, 0f, 0f);
            scene.steps(5);
            assertThat(log.messages()).hasSize(1);
            assertThat(scene.physics.inside(entity, new IntArray())).isZero();
            return log.messages().get(0);
        }
    }

    @Test
    void zonesAndHitsThatCannotWorkAreNamed() {
        RigidBody falling = Scene.crate();
        falling.trigger = true;
        assertThat(logged(true, falling)).contains("no physics zone").contains("DYNAMIC");
        RigidBody surface = Scene.ground(true);
        surface.trigger = true;
        assertThat(logged(true, surface)).contains("MESH").contains("HULL");
        RigidBody flat = Scene.box(RigidBody.Type.STATIC, 1f, 0f, 1f);
        flat.trigger = true;
        assertThat(logged(true, flat)).contains("halfExtents");
        RigidBody negative = Scene.crate();
        negative.hitSpeed = -1f;
        assertThat(logged(true, negative)).contains("RigidBody.hitSpeed is -1.0");
        RigidBody silent = Scene.box(RigidBody.Type.STATIC, 1f, 1f, 1f);
        silent.trigger = true;
        assertThat(logged(false, silent)).contains("RigidBody.trigger").contains("no events");
        RigidBody unheard = Scene.crate();
        unheard.hitSpeed = 1f;
        assertThat(logged(false, unheard)).contains("RigidBody.hitSpeed").contains("no events");
    }

    @Test
    void aZoneIsNoBody() {
        try (Scene scene = Scene.withEvents()) {
            RigidBody zone = Scene.box(RigidBody.Type.STATIC, 1f, 1f, 1f);
            zone.trigger = true;
            int entity = scene.add(zone, 0f, 0f, 0f);
            refused("it is a trigger", () -> scene.physics.addImpulse(entity, 1f, 0f, 0f));
        }
    }
}
