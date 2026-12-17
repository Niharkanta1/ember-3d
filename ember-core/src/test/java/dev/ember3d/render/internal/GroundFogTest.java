package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GroundShadow;
import org.junit.jupiter.api.Test;

/** The formula of low fog and the quads of round shadows (F3-073); the shader has the same formula. */
class GroundFogTest {

    private static float fog(float eye, float point, float distance) {
        return ExtrasAttribute.lowFog(eye, point, distance, 2f, -2f, 0.8f);
    }

    @Test
    void aLevelViewIsFullBelowTheBottomAndClearAboveTheTop() {
        assertThat(fog(-5f, -5f, 10f)).as("the amount is what 10 metres hide").isCloseTo(0.8f, within(1e-4f));
        assertThat(fog(-2f, -2f, 10f)).isCloseTo(0.8f, within(1e-4f));
        assertThat(fog(2f, 2f, 1000f)).isZero();
        assertThat(fog(50f, 9f, 1000f)).isZero();
        assertThat(fog(0f, 0f, 1000f)).as("far away it hides all").isGreaterThan(0.999f);
    }

    @Test
    void itIsTheSumAlongTheWayWithoutAnEdgeWhereTheCameraEntersIt() {
        float eye = 4f;
        float point = -3f;
        float distance = 30f;
        double sum = 0;
        int n = 20_000;
        for (int i = 0; i < n; i++) {
            float h = eye + (point - eye) * (i + 0.5f) / n;
            sum += Math.max(0.0, Math.min(1.0, (2.0 - h) / 4.0)) * distance / n;
        }
        assertThat(fog(eye, point, distance)).isCloseTo((float) (1 - Math.pow(0.2, sum / 10)), within(1e-4f));
        float before = fog(4f, -1f, 12f);
        for (float h = 4f; h > -4f; h -= 0.01f) {   // through both edges, and past the height of the point itself
            float now = fog(h, -1f, 12f);
            assertThat(Math.abs(now - before)).as("eye at " + h).isLessThan(0.005f);
            before = now;
        }
    }

    @Test
    void aShadowLiesInItsGroundFadesWithHeightAndMovesBetweenTheSteps() {
        World world = new World(true);
        int hero = world.create();
        world.add(hero, new Transform()).teleport(0f, 3f, 0f);
        GroundShadow s = world.add(hero, new GroundShadow());
        GroundShadowDraw draw = new GroundShadowDraw(null);
        assertThat(draw.write(world, 1f, true)).as("no ground").isZero();

        Vector3 slope = new Vector3(0f, 1f, 1f).nor();
        s.place(new Vector3(0f, 0f, 0f), slope);
        s.place(new Vector3(0f, 1f, 0f), slope);
        assertThat(draw.write(world, 0.5f, true)).isEqualTo(1);
        Vector3 middle = new Vector3();
        for (int corner = 0; corner < 4; corner++) {
            int at = corner * DecalPool.VERTEX_FLOATS;
            Vector3 p = new Vector3(draw.vertices()[at], draw.vertices()[at + 1], draw.vertices()[at + 2]);
            assertThat(p.dot(slope) - 0.5f * slope.y).isCloseTo(DecalPool.LIFT, within(1e-5f));
            middle.mulAdd(p, 0.25f);
        }
        assertThat(middle.y).as("halfway between the steps").isCloseTo(0.5f, within(0.01f));
        assertThat(draw.vertices()[8]).as("darkness at 2.5 of 6 metres").isCloseTo(0.55f * 3.5f / 6f, within(1e-4f));

        assertThat(GroundShadowDraw.darkness(s, 0f, true)).as("the sun's shadow is there").isZero();
        assertThat(GroundShadowDraw.darkness(s, 0f, false)).isEqualTo(0.55f);
        assertThat(GroundShadowDraw.darkness(s, 6f, true)).isZero();
        s.remove();
        assertThat(draw.write(world, 1f, true)).isZero();
    }
}
