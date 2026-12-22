package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.PointLightsAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.SpotLightsAttribute;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.SpotLight;
import java.lang.management.ManagementFactory;
import net.mgsx.gltf.scene3d.attributes.FogAttribute;
import net.mgsx.gltf.scene3d.lights.PointLightEx;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Lights from components (F3-013), headless: the default sun, the shadow caster first, positions and directions from
 * parented transforms, the light budget, shadow texel snapping, fog, validation and no allocation per frame. Shadows
 * are off here (the shadow map needs OpenGL); the demo checks them on desktop and the phone.
 */
class SceneLightsTest {

    final World world = new World(false);
    final Lighting lighting = new Lighting();
    final PerspectiveCamera camera = new PerspectiveCamera(60f, 16f, 9f);
    final Environment env = new Environment();
    final EnvironmentStage stage = new EnvironmentStage(lighting, Color.SKY, () -> null, () -> true);
    final SceneLights lights = new SceneLights(QualityTier.LOW_POLY, size -> {
        throw new AssertionError("no shadow map in headless tests");
    });

    SceneLightsTest() {
        lighting.shadows = false;
    }

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    private void update(boolean devMode) {
        lights.update(world, 1f, lighting, camera, Color.SKY, devMode, env, stage);
    }

    private int entity(String name, float x, float y, float z, Object component) {
        int e = world.create();
        world.setName(e, name);
        Transform t = new Transform();
        t.position.set(x, y, z);
        world.add(e, t);
        world.add(e, component);
        return e;
    }

    private PointLight point(float intensity, float range) {
        PointLight p = new PointLight();
        p.intensity = intensity;
        p.range = range;
        return p;
    }

    @Test
    void aWorldWithoutDirectionalLightsGetsTheDefaultSunUntilOneIsAdded() {
        update(true);
        assertThat(lights.directional).hasSize(1);
        assertThat(lights.directional.first().direction).isEqualTo(SceneLights.SUN_DIRECTION);

        lighting.defaultSun = false;
        update(true);
        assertThat(lights.directional).isEmpty();

        lighting.defaultSun = true;
        DirectionalLight moon = new DirectionalLight();
        moon.castsShadows = false;
        moon.color.set(0.5f, 0.5f, 1f, 1f);
        int m = entity("moon", 0, 10, 0, moon);
        DirectionalLight sun = new DirectionalLight();
        int s = entity("sun", 0, 10, 0, sun);
        world.get(s, Transform.class).lookAt(0f, 0f, 0f);
        update(true);

        assertThat(lights.directional).hasSize(2);
        assertThat(lights.directional.get(0).direction.y).as("the caster first, facing down").isCloseTo(-1f,
                org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(lights.directional.get(1).color).isEqualTo(moon.color);

        world.destroy(s);
        world.destroy(m);
        update(true);
        assertThat(lights.directional).as("back to the default sun").hasSize(1);
        assertThat(lights.directional.first().direction).isEqualTo(SceneLights.SUN_DIRECTION);
    }

    @Test
    void lightsFollowParentedTransforms() {
        int parent = world.create();
        Transform pt = new Transform();
        pt.position.set(10f, 0f, 0f);
        world.add(parent, pt);
        SpotLight spot = new SpotLight();
        int e = entity("torch", 0f, 2f, 0f, spot);
        world.transforms().setParent(e, parent, false);
        world.get(parent, Transform.class).setRotation(90f, 0f, 0f);
        update(true);

        assertThat(lights.spots).hasSize(1);
        Vector3 p = lights.spots.first().position;
        assertThat(p.x).isCloseTo(10f, org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(p.y).isCloseTo(2f, org.assertj.core.data.Offset.offset(1e-4f));
        Vector3 d = lights.spots.first().direction;
        assertThat(d.len()).isCloseTo(1f, org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(Math.abs(d.z)).as("forward turned by the parent's yaw").isLessThan(1e-3f);
    }

    @Test
    void eachModelGetsTheStrongestLightsWithinRangeUpToTheTierSlots() {
        entity("far", 30f, 0f, 0f, point(1000f, 10f));      // out of range
        entity("weak", 1f, 0f, 0f, point(1f, 10f));
        entity("strong", 2f, 0f, 0f, point(50f, 10f));
        entity("mid", 0f, 3f, 0f, point(20f, 10f));
        entity("mid2", 0f, -3f, 0f, point(20f, 10f));       // ties with mid: keeps the order
        entity("dim", 0f, 0f, 5f, point(2f, 10f));
        update(true);

        PointLightsAttribute out = new PointLightsAttribute();
        SpotLightsAttribute spots = new SpotLightsAttribute();
        lights.choose(0f, 0f, 0f, 0.5f, out, spots);

        assertThat(out.lights).hasSize(SceneLights.slots(QualityTier.LOW_POLY).point);
        assertThat(out.lights.get(0).intensity).isEqualTo(50f);
        assertThat(out.lights.get(1).intensity).isEqualTo(20f);
        assertThat(((PointLightEx) out.lights.get(1)).position.y).as("ties keep their order").isEqualTo(3f);
        assertThat(((PointLightEx) out.lights.get(2)).position.y).isEqualTo(-3f);
        assertThat(out.lights).noneMatch(l -> l.intensity == 1000f);
        assertThat(spots.lights).isEmpty();

        lights.choose(40f, 0f, 0f, 0.5f, out, spots);
        assertThat(out.lights).as("only 'far' is within 10 m, and it is").hasSize(1);
    }

    @Test
    void theShadowBiasIsTheSameLengthAtEveryShadowDistance() {
        for (float distance : new float[] {25f, 40f, 60f}) {
            float depth = distance + SceneLights.SHADOW_DEPTH_MARGIN - 0.1f;
            assertThat(SceneLights.depthBias(0.01f, distance) * depth).isCloseTo(0.01f, within(1e-6f));
        }
    }

    @Test
    void theShadowCentreMovesInWholeTexels() {
        Vector3 dir = new Vector3(-0.5f, -1f, -0.35f).nor();
        Vector3 r = new Vector3();
        Vector3 u = new Vector3();
        float texel = 30f / 1024f;
        SceneLights.snap(new Vector3(), dir, texel, r, u);   // fills the light-space axes
        Vector3 a = new Vector3(r).scl(100.5f * texel).mulAdd(u, -40.5f * texel).mulAdd(dir, 3f);
        Vector3 b = new Vector3(a).mulAdd(r, 0.3f * texel).mulAdd(u, -0.3f * texel).mulAdd(dir, 0.7f);
        SceneLights.snap(a, dir, texel, r, u);
        SceneLights.snap(b, dir, texel, r, u);
        org.assertj.core.data.Offset<Float> e = org.assertj.core.data.Offset.offset(1e-4f);
        assertThat(a.dot(r)).as("same texel across the light").isCloseTo(b.dot(r), e).isCloseTo(100f * texel, e);
        assertThat(a.dot(u)).isCloseTo(b.dot(u), e).isCloseTo(-41f * texel, e);
        assertThat(b.dot(dir) - a.dot(dir)).as("depth along the light is kept").isCloseTo(0.7f, e);
    }

    @Test
    void theShadowMapIsTurnedByItsOwnSunAloneAndLiesOnTheTexelsItSnapsTo() {
        org.assertj.core.data.Offset<Float> e = org.assertj.core.data.Offset.offset(1e-5f);
        for (Vector3 dir : new Vector3[] {new Vector3(-0.5f, -1f, -0.35f).nor(), new Vector3(0f, -1f, 0f)}) {
            com.badlogic.gdx.graphics.OrthographicCamera map = new com.badlogic.gdx.graphics.OrthographicCamera();
            map.up.set(0.3f, 0.2f, -0.9f);   // left by the sun before
            map.up.set(SceneLights.above(dir));
            map.direction.set(dir);
            map.normalizeUp();
            Vector3 r = new Vector3();
            Vector3 u = new Vector3();
            SceneLights.snap(new Vector3(), dir, 0.03f, r, u);
            assertThat(map.up.dot(u)).as("up for " + dir).isCloseTo(1f, e);
        }
    }

    @Test
    void fogAndAmbientGoIntoTheEnvironmentAndEveryModelEnvironmentKeepsItsAttributeTypes() {
        lighting.ambientColor.set(1f, 0.5f, 0.5f, 1f);
        lighting.ambientIntensity = 0.5f;
        update(true);
        assertThat(((ColorAttribute) env.get(ColorAttribute.AmbientLight)).color)
                .isEqualTo(new Color(0.5f, 0.25f, 0.25f, 1f));
        assertThat(env.has(ColorAttribute.Fog)).isFalse();

        lighting.fog = true;
        update(true);
        assertThat(((ColorAttribute) env.get(ColorAttribute.Fog)).color).as("alpha 0: the clear colour")
                .isEqualTo(new Color(Color.SKY.r, Color.SKY.g, Color.SKY.b, 1f));
        assertThat(((FogAttribute) env.get(FogAttribute.FogEquation)).value).isEqualTo(new Vector3(20f, 80f, 1f));
        lighting.fogColor.set(1f, 0f, 0f, 1f);
        update(true);
        assertThat(((ColorAttribute) env.get(ColorAttribute.Fog)).color).isEqualTo(Color.RED);

        ModelLights model = new ModelLights();
        model.sync(env);
        assertThat(model.environment.getMask()).as("same types: the shader chosen with env still fits")
                .isEqualTo(env.getMask());
        assertThat(env.has(PointLightsAttribute.Type)).isTrue();

        lighting.fog = false;
        update(true);
        model.sync(env);
        assertThat(model.environment.getMask()).isEqualTo(env.getMask());
        assertThat(model.environment.has(ColorAttribute.Fog)).isFalse();
    }

    @Test
    void invalidValuesFailInDevRunsAndAreClampedInRelease() {
        PointLight bad = point(5f, -1f);
        entity("torch", 0f, 0f, 0f, bad);
        assertThatThrownBy(() -> update(true)).isInstanceOf(IllegalStateException.class)
                .hasMessageMatching("PointLight on entity \\d+ \\('torch'\\): range must be > 0, got -1.0");
        update(false);
        assertThat(bad.range).isPositive();

        lighting.fogEnd = 1f;
        assertThatThrownBy(() -> update(true))
                .hasMessage("Lighting.fogEnd (1.0) must be greater than fogStart (20.0)");
        update(false);
        assertThat(lighting.fogEnd).isGreaterThan(lighting.fogStart);

        SpotLight spot = new SpotLight();
        spot.innerAngle = 40f;
        entity("lamp", 0f, 0f, 0f, spot);
        assertThatThrownBy(() -> update(true))
                .hasMessageEndingWith("innerAngle must be from 0 to outerAngle (30.0), got 40.0");
    }

    @Test
    void ambientLightHasAColourFromAboveAndOneFromBelow() {
        lighting.ambientColor.set(0.8f, 0.6f, 0.4f, 1f);
        lighting.ambientIntensity = 0.5f;
        update(true);
        assertThat(lights.below.isZero()).as("exactly, so that nothing changes without an environment").isTrue();
        stage.endFrame();

        stage.values().ambientGround.set(0.2f, 0.6f, 1f, 1f);
        update(true);
        com.badlogic.gdx.graphics.Color above = ((com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute)
                env.get(com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute.AmbientLight)).color;
        assertThat(above.r).isEqualTo(0.4f);
        assertThat(above.r + lights.below.x).isCloseTo(0.1f, within(1e-6f));
        assertThat(above.g + lights.below.y).isCloseTo(0.3f, within(1e-6f));
        assertThat(above.b + lights.below.z).isCloseTo(0.5f, within(1e-6f));
    }

    @Test
    void theEnvironmentsSunShinesBesideTheLevelsAndCastsTheShadowIfNoneOfThemDoes() {
        DirectionalLight quiet = new DirectionalLight();
        quiet.castsShadows = false;
        entity("lamp", 0f, 5f, 0f, quiet);
        update(true);
        assertThat(lights.directional).hasSize(1);

        stage.values().sunIntensity = 2f;   // as a file with a sun does
        update(true);
        assertThat(lights.directional).hasSize(2);
        assertThat(intensity(0)).as("first: it casts the shadow").isEqualTo(2f);

        DirectionalLight caster = new DirectionalLight();
        caster.castsShadows = true;
        caster.intensity = 7f;
        entity("sun", 0f, 5f, 0f, caster);
        update(true);
        assertThat(lights.directional).as("the slots of the tier").hasSize(2);
        assertThat(intensity(0)).as("the level's keeps it").isEqualTo(7f);
        assertThat(intensity(1)).isEqualTo(2f);
    }

    private float intensity(int index) {
        return ((net.mgsx.gltf.scene3d.lights.DirectionalLightEx) lights.directional.get(index)).intensity;
    }

    @Test
    void gatheringLightsAndChoosingBudgetsAllocatesNothingPerFrame() {
        for (int i = 0; i < 16; i++) {
            entity("p" + i, i * 2f, 1f, 0f, point(10f, 8f));
        }
        for (int i = 0; i < 4; i++) {
            entity("s" + i, 0f, 3f, i * 3f, new SpotLight());
        }
        entity("sun", 0f, 10f, 0f, new DirectionalLight());
        lighting.fog = true;
        PointLightsAttribute out = new PointLightsAttribute();
        SpotLightsAttribute spots = new SpotLightsAttribute();
        Runnable frame = () -> {
            update(true);
            for (int m = 0; m < 50; m++) {
                lights.choose(m * 0.7f, 0f, m * 0.3f, 1f, out, spots);
            }
        };
        for (int i = 0; i < 200; i++) {
            frame.run();
        }
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int w = 0; w < 5; w++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1000; i++) {
                frame.run();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes allocated by 1000 frames of 21 lights and 50 models (fewest of five windows)")
                .isZero();
    }
}
