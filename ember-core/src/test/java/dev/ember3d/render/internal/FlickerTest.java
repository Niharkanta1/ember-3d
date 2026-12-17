package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Flicker;
import dev.ember3d.render.LightCone;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.SpotLight;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Flickering lights (F3-074, criterion 7) and what light cones are drawn with. */
class FlickerTest {

    private final World world = new World(false);
    private final Lighting lighting = new Lighting();
    private final PerspectiveCamera camera = new PerspectiveCamera(60f, 16f, 9f);

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    private SceneLights lights() {
        lighting.shadows = false;
        return new SceneLights(QualityTier.LOW_POLY, size -> null);
    }

    private void frame(SceneLights lights, float delta) {
        lights.advance(delta);
        lights.update(world, 1f, lighting, camera, Color.SKY, true, new Environment(),
                new EnvironmentStage(lighting, Color.SKY, () -> null, () -> true));
    }

    private int torch(Flicker flicker) {
        int e = world.create();
        world.add(e, new Transform()).position.set(1f, 2f, 3f);
        world.add(e, new PointLight()).intensity = 10f;
        world.add(e, flicker);
        return e;
    }

    @Test
    void itIsTheSameAtAnyFrameRateAndStandsStillInAPause() {
        Flicker flicker = new Flicker();
        flicker.amount = 0.4f;
        flicker.move = 0.1f;
        int e = torch(flicker);
        SceneLights slow = lights();
        SceneLights fast = lights();
        float least = 99f;
        float most = 0f;
        for (int i = 0; i < 300; i++) {
            frame(slow, 1f / 32f);
            frame(fast, 1f / 64f);
            frame(fast, 1f / 64f);
            float now = slow.points.first().intensity;
            assertThat(fast.points.first().intensity).isEqualTo(now, within(1e-4f));
            assertThat(fast.points.first().position.dst(slow.points.first().position)).isLessThan(1e-4f);
            assertThat(slow.points.first().position.dst(1f, 2f, 3f)).isLessThan(0.18f);
            least = Math.min(least, now);
            most = Math.max(most, now);
        }
        assertThat(least).isBetween(6f, 7.2f);
        assertThat(most).isBetween(9f, 10f);
        Vector3 at = new Vector3(slow.points.first().position);
        float now = slow.points.first().intensity;
        frame(slow, 0f);
        assertThat(slow.points.first().intensity).isEqualTo(now);
        assertThat(slow.points.first().position).isEqualTo(at);
        assertThat(world.get(e, PointLight.class).intensity).as("the component").isEqualTo(10f);
        assertThat(world.get(e, Transform.class).position).isEqualTo(new Vector3(1f, 2f, 3f));
    }

    @Test
    void twoTorchesDoNotFlickerTogether() {
        torch(new Flicker());
        torch(new Flicker());
        SceneLights lights = lights();
        float apart = 0f;
        for (int i = 0; i < 60; i++) {
            frame(lights, 1f / 30f);
            apart = Math.max(apart, Math.abs(lights.points.get(0).intensity - lights.points.get(1).intensity));
        }
        assertThat(apart).isGreaterThan(0.5f);
    }

    @Test
    void aWrongAmountIsLoggedAndDoesNotFlicker() {
        Flicker flicker = new Flicker();
        flicker.amount = 3f;
        torch(flicker);
        SceneLights lights = lights();
        frame(lights, 0.1f);
        assertThat(lights.points.first().intensity).isEqualTo(10f);
    }

    @Test
    void aConeTakesItsSpotLightsAngleAndColourAndItsOwnFirst() {
        LightConeDraw draw = new LightConeDraw(null);
        SceneLights lights = lights();
        ViewCulling culling = new ViewCulling();
        culling.setEnabled(false);
        int e = world.create();
        world.setName(e, "lamp");
        Transform at = world.add(e, new Transform());
        at.position.set(0f, 4f, 0f);
        at.rotation.set(Vector3.X, 90f);
        LightCone cone = world.add(e, new LightCone());
        assertThat(draw.gather(world, 1f, lights, culling)).as("no light and no colour: logged").isZero();

        SpotLight spot = world.add(e, new SpotLight());
        spot.outerAngle = 45f;
        spot.color.set(Color.RED);
        assertThat(draw.gather(world, 1f, lights, culling)).isEqualTo(1);
        LightConeDraw.Cone c = draw.cones.first();
        assertThat(c.tangent).isEqualTo(1f, within(1e-3f));
        assertThat(c.color).isEqualTo(Color.RED);
        assertThat(c.point).isEqualTo(new Vector3(0f, 4f, 0f));
        assertThat(c.axis.dst(0f, -1f, 0f)).as("shines down").isLessThan(1e-5f);
        assertThat(new Vector3(0f, 0f, 1f).mul(c.place).dst(0f, 0f, 0f)).as("the far end").isLessThan(1e-5f);
        assertThat(new Vector3(1f, 0f, 1f).mul(c.place).y).as("its rim lies level").isEqualTo(0f, within(1e-5f));
        assertThat(c.place.det()).as("not turned inside out").isGreaterThan(0f);

        cone.angle = 20f;
        cone.color.set(Color.BLUE);
        draw.gather(world, 1f, lights, culling);
        assertThat(c.tangent).isEqualTo(0.364f, within(1e-3f));
        assertThat(c.color).isEqualTo(Color.BLUE);

        cone.length = 0f;
        assertThat(draw.gather(world, 1f, lights, culling)).isZero();
    }
}
