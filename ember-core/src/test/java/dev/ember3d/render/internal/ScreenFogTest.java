package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Which lamps the fog of LOW_POLY takes in (F3-167), without drawing. */
class ScreenFogTest {

    private final World world = new World(false);
    private final Lighting lighting = new Lighting();
    private final EnvironmentStage stage = new EnvironmentStage(lighting, Color.SKY, () -> null, () -> true);
    private PerspectiveCamera camera;
    private SceneLights lights;
    private ScreenFog fog;

    @BeforeEach
    void install() {
        HeadlessGdx.install();
        camera = new PerspectiveCamera(60f, 16f, 9f);
        camera.direction.set(0f, 0f, -1f);
        camera.near = 0.1f;
        camera.far = 100f;
        camera.update();
        lights = new SceneLights(QualityTier.LOW_POLY, f -> true, size -> null);
        lighting.shadows = false;
        fog = new ScreenFog(stage, path -> null);
        stage.look.v[EnvironmentStage.LIT_THICKNESS] = 0.1f;
    }

    @AfterEach
    void clear() {
        HeadlessGdx.clear();
    }

    private void lamp(float x, float z, float intensity, float fogAmount) {
        PointLight p = new PointLight();
        p.intensity = intensity;
        p.range = 5f;
        p.fogAmount = fogAmount;
        int e = world.create();
        Transform t = new Transform();
        t.position.set(x, 0f, z);
        world.add(e, t);
        world.add(e, p);
    }

    private void frame() {
        lights.update(world, 1f, lighting, camera, Color.SKY, true, new Environment(), stage);
        stage.look.v[EnvironmentStage.LIT_THICKNESS] = 0.1f;   // the update took the game's, which has no fog
        fog.follow(camera, lights, false, true);
    }

    @Test
    void theStrongestLampsInTheViewComeFirst() {
        for (int i = 0; i < 20; i++) {
            lamp(i % 5 - 2f, -10f, 1f + i, 1f);
        }
        lamp(0f, 50f, 1000f, 1f);   // behind the camera
        lamp(0f, -10f, 1000f, 0f);   // shines in no fog
        frame();
        assertThat(fog.on()).isTrue();
        assertThat(fog.lampCount).isEqualTo(ScreenFog.LAMPS);
        assertThat(fog.lampColors[0]).isEqualTo(20f);
        for (int i = 1; i < ScreenFog.LAMPS; i++) {
            assertThat(fog.lampColors[i * 3]).isLessThan(fog.lampColors[i * 3 - 3]);
            assertThat(new Vector3(fog.lamps[i * 4], fog.lamps[i * 4 + 1], fog.lamps[i * 4 + 2]).z).isEqualTo(-10f);
            assertThat(fog.lamps[i * 4 + 3]).isEqualTo(5f);
        }
    }

    @Test
    void thereIsNoneWithoutThicknessOrAtLevelZero() {
        fog.level = 0;
        frame();
        assertThat(fog.on()).isFalse();
        fog.level = 1;
        frame();
        assertThat(fog.on()).isTrue();
        stage.look.v[EnvironmentStage.LIT_THICKNESS] = 0f;
        fog.follow(camera, lights, false, true);
        assertThat(fog.on()).isFalse();
        assertThat(fog.wanted()).isFalse();
    }
}
