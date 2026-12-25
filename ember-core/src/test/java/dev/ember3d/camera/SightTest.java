package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** The shot goes through what one aims with, wherever the weapon sways (F3-163, criterion 1). */
class SightTest {

    private final HeldWeapon w = new HeldWeapon();
    private final Vector3 from = new Vector3();
    private final Vector3 way = new Vector3();
    private final RandomXS128 random = new RandomXS128(163);
    private float yaw;
    private float pitch;

    /** A frame of turning about, now and then with a shot. */
    private void sway(int frame) {
        yaw += (random.nextFloat() - 0.5f) * 6f;
        pitch += (random.nextFloat() - 0.5f) * 3f - pitch * 0.05f;
        w.look(yaw, pitch);
        if (frame % 9 == 0) {
            w.m.kick();
        }
        w.h.frame(1.0 / 60);
        w.models.aim(w.gun, from, way);
    }

    private Vector3 hit(float distance) {
        return new Vector3(way).scl(distance).add(from);
    }

    @Test
    void throughTheDot() {
        w.sight.kind = ViewSight.Kind.DOT;
        w.m.aimed = 1f;
        w.m.swayTurn = 0.4f;
        float moved = 0f;
        for (int i = 0; i < 300; i++) {
            sway(i);
            for (float distance : new float[] {10f, 50f, 200f}) {
                Vector3 seen = w.main(hit(distance));
                assertThat(seen.x).isCloseTo(w.sight.x * w.h.camera.viewportWidth, within(0.5f));
                assertThat(seen.y).isCloseTo(w.sight.y * w.h.camera.viewportHeight, within(0.5f));
            }
            moved = Math.max(moved, Math.abs(w.sight.x - 0.5f) + Math.abs(w.sight.y - 0.5f));
        }
        assertThat(moved).as("the dot moves with the weapon").isGreaterThan(0.01f);
    }

    @Test
    void throughTheCrossOfTheScopeAsLargeAsItSays() {
        w.sight.kind = ViewSight.Kind.SCOPE;
        w.sight.zoom = 6f;
        w.sight.eyeDistance = 0.08f;
        w.m.aimed = 1f;
        w.m.swayTurn = 0.4f;
        for (int i = 0; i < 300; i++) {
            sway(i);
            assertThat(w.scopeDrawn).isTrue();
            for (float distance : new float[] {10f, 50f, 200f}) {
                Vector3 seen = w.scope.project(hit(distance), 0f, 0f, 512f, 512f);
                assertThat(seen.x).isCloseTo(256f, within(0.5f));
                assertThat(seen.y).isCloseTo(256f, within(0.5f));
            }
        }
        // half a degree beside the way: in the glass six times as far as beside it
        w.look(yaw, pitch);
        w.h.frames(200, 1.0 / 60);
        w.models.aim(w.gun, from, way);
        Vector3 beside = hit(100f).add(new Vector3(way).crs(Vector3.Y).nor().scl(0.8f));
        float glass = Math.abs(w.scope.project(new Vector3(beside), 0f, 0f, 512f, 512f).x - 256f) / 256f;
        // the glass is as wide on the screen as the near layer shows it
        Vector3 middle = w.point(w.sight.place);
        Vector3 rim = w.point(new Vector3(w.sight.place).add(w.sight.radius, 0f, 0f));
        float half = Math.abs(w.near(rim).x - w.near(middle).x);
        float plain = Math.abs(w.main(beside).x - w.main(hit(100f)).x);
        assertThat(glass * half / plain).isCloseTo(6f, within(0.06f));
        w.m.aimed = 0.3f;
        w.h.frame(1.0 / 60);
        assertThat(w.scopeDrawn).as("no second picture while it is not aimed").isFalse();
    }

    @Test
    void throughThePost() {
        w.m.aimed = 1f;
        for (int i = 0; i < 300; i++) {
            sway(i);
            Vector3 post = w.near(w.point(w.sight.front));
            for (float distance : new float[] {10f, 50f, 200f}) {
                Vector3 seen = w.main(hit(distance));
                assertThat(seen.x).isCloseTo(post.x, within(0.5f));
                assertThat(seen.y).isCloseTo(post.y, within(0.5f));
            }
        }
    }

    @Test
    void aimedTheNotchIsRightBeforeTheEye() {
        w.m.aimed = 1f;
        w.sight.place.set(0.01f, 0.09f, -0.1f);
        w.h.frames(120, 1.0 / 60);
        Vector3 place = w.point(w.sight.place).sub(w.h.camera.position);
        assertThat(place.epsilonEquals(new Vector3(w.h.camera.direction).scl(w.sight.eyeDistance), 1e-4f))
                .as(place.toString()).isTrue();
    }
}
