package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.render.QualityTier;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.render.internal.EnvironmentTestSupport.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Moon, stars, clouds and lit fog in environment files (F3-166), and the way from evening to morning. */
class NightSkyTest {

    private static final String NIGHT = "{ 'version': 2, 'sky': { 'top': '#101830', 'horizon': '#203050' }, "
            + "'moon': { 'yaw': 200, 'pitch': 40, 'size': 3, 'phase': 0.7, 'color': '#c8d8ff', 'intensity': 0.8 }, "
            + "'stars': { 'amount': 0.6 }, 'clouds': { 'cover': 0.4, 'speed': 2, 'shadows': 0.5 }, "
            + "'litFog': { 'thickness': 0.08, 'height': 4 } }";

    private final Files files = new Files();
    private final World world = new World(false);
    private final PerspectiveCamera camera = new PerspectiveCamera(60f, 16f, 9f);
    private final Environment env = new Environment();
    private final NightSky night = new NightSky(files.stage);
    private final SceneLights lights = new SceneLights(QualityTier.LOW_POLY, size -> null);

    NightSkyTest() {
        files.lighting.shadows = false;
        lights.night = night;
    }

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    private void frame(float delta) {
        files.stage.advance(delta);
        lights.update(world, 1f, files.lighting, camera, Color.SKY, true, env, files.stage);
        night.advance(delta);
        files.stage.endFrame();
    }

    @Test
    void aFileSaysWhatTheNightIs() {
        List<String> problems = new ArrayList<>();
        EnvironmentFile f = EnvironmentFile.read(Files.json(NIGHT), problems);
        assertThat(problems).isEmpty();
        assertThat(f.litFog.thickness()).isEqualTo(0.08f);
        assertThat(f.litFog.top()).as("left out: as LitFog has it").isEqualTo(100f);
        assertThat(f.moon.size()).isEqualTo(3f);
        assertThat(f.moon.phase()).isEqualTo(0.7f);
        assertThat(f.stars).isEqualTo(0.6f);
        assertThat(f.clouds.speed()).isEqualTo(2f);

        f = EnvironmentFile.read(Files.json("{ 'version': 2 }"), problems);
        assertThat(f.litFog).isNull();
        assertThat(f.moon).isNull();
        assertThat(f.stars).isNegative();

        EnvironmentFile.read(Files.json("{ 'version': 2, 'moon': { 'phase': 2 }, 'clouds': { 'cover': -1 }, "
                + "'stars': 3, 'litFog': { 'thicknes': 1 } }"), problems);
        assertThat(problems).containsExactlyInAnyOrder("moon: \"yaw\" is required", "moon: \"pitch\" is required",
                "moon: \"phase\" must be from 0 to 1 (was 2)", "clouds: \"cover\" must be from 0 to 1 (was -1)",
                "stars: must be an object ({ ... })", "litFog: unknown key \"thicknes\" (known: thickness, height, "
                        + "top, uneven, forward, distance, color)");
    }

    @Test
    void aMoonAloneIsTheLightAndThereIsNoDefaultSun() {
        files.file("env.night", NIGHT);
        frame(0f);
        assertThat(lights.directional).hasSize(1);
        assertThat(lights.directional.first().direction).isEqualTo(SceneLights.SUN_DIRECTION);

        files.stage.show("env.night");
        frame(0f);
        assertThat(lights.directional).hasSize(1);
        Vector3 to = EnvironmentTestSupport.toSun(200f, 40f);
        assertThat(lights.directional.first().direction.dst(-to.x, -to.y, -to.z)).isLessThan(1e-4f);
        assertThat(SceneLights.intensity(lights.directional.first())).isEqualTo(0.8f, within(1e-5f));
        assertThat(night.moon()).isTrue();
        assertThat(night.clouds()).isTrue();

        files.stage.show(null);
        frame(0f);
        assertThat(lights.directional.first().direction).isEqualTo(SceneLights.SUN_DIRECTION);
        assertThat(night.moon()).isFalse();
    }

    @Test
    void theBrighterOfSunAndMoonHasTheShadows() {
        String moon = "'moon': { 'yaw': 0, 'pitch': 60, 'color': '#ffffff', 'intensity': 1 } }";
        files.file("env.day", "{ 'version': 2, 'sun': { 'yaw': 90, 'pitch': 40, 'intensity': 3 }, " + moon);
        files.file("env.dark", "{ 'version': 2, 'sun': { 'yaw': 90, 'pitch': 40, 'intensity': 0.2 }, " + moon);
        files.file("env.even", "{ 'version': 2, 'sun': { 'yaw': 90, 'pitch': 40, 'intensity': 1 }, " + moon);
        files.stage.show("env.day");
        frame(0f);
        assertThat(lights.directional.first().direction.x).as("from the sun").isLessThan(-0.5f);
        assertThat(files.stage.look.v[EnvironmentStage.SHADOW_STRENGTH]).isEqualTo(1f);
        files.stage.show("env.dark");
        frame(0f);
        assertThat(lights.directional.first().direction.x).as("from the moon").isEqualTo(0f, within(1e-4f));
        assertThat(files.stage.look.v[EnvironmentStage.SHADOW_STRENGTH]).isEqualTo(1f);
        files.stage.show("env.even");
        frame(0f);
        assertThat(files.stage.look.v[EnvironmentStage.SHADOW_STRENGTH]).as("they may change places").isZero();
    }

    @Test
    void fromEveningToMorningNothingJumps() {
        String clouds = "'clouds': { 'cover': 0.5, 'shadows': 0.8 } }";
        files.file("env.noon", "{ 'version': 2, 'sky': { 'top': '#4080c0', 'horizon': '#a0c0e0' }, "
                + "'sun': { 'yaw': 180, 'pitch': 60, 'intensity': 3 }, 'stars': { 'amount': 0 }, " + clouds);
        files.file("env.dusk", "{ 'version': 2, 'sky': { 'top': '#304060', 'horizon': '#e08040' }, "
                + "'sun': { 'yaw': 270, 'pitch': 4, 'color': '#ff9050', 'intensity': 1 }, "
                + "'moon': { 'yaw': 100, 'pitch': 5, 'color': '#c8d8ff', 'intensity': 0.3 }, " + clouds);
        files.file("env.night", "{ 'version': 2, 'sky': { 'top': '#101830', 'horizon': '#203050' }, "
                + "'sun': { 'yaw': 300, 'pitch': -20, 'color': '#ff9050', 'intensity': 0 }, "
                + "'moon': { 'yaw': 180, 'pitch': 50, 'color': '#c8d8ff', 'intensity': 0.8 }, "
                + "'stars': { 'amount': 1 }, 'litFog': { 'thickness': 0.05, 'color': '#a0b0ff' } }");
        files.file("env.dawn", "{ 'version': 2, 'sky': { 'top': '#405070', 'horizon': '#e0a080' }, "
                + "'sun': { 'yaw': 80, 'pitch': 3, 'color': '#ffb080', 'intensity': 1 }, " + clouds);
        files.file("env.all", "{ 'version': 2, 'day': { 'length': 120, 'start': 18, 'times': ["
                + "{ 'at': 6, 'environment': 'env.dawn' }, { 'at': 12, 'environment': 'env.noon' }, "
                + "{ 'at': 18, 'environment': 'env.dusk' }, { 'at': 23, 'environment': 'env.night' } ] } }");
        files.stage.show("env.all");
        frame(0f);
        float[] before = seen();
        boolean[] first = new boolean[2];
        for (int i = 0; i < 60 * 60; i++) {   // a minute from six to six
            frame(1f / 60f);
            float[] now = seen();
            for (int k = 0; k < now.length; k++) {
                assertThat(Math.abs(now[k] - before[k])).as("value " + k + " at " + files.stage.hour() + " o'clock")
                        .isLessThan(0.02f);
            }
            before = now;
            first[lights.directional.first().color.b > lights.directional.first().color.r ? 1 : 0] = true;
        }
        assertThat(first).as("sun and moon have both been first").containsExactly(true, true);
        assertThat(files.stage.hour()).isEqualTo(6f, within(0.05f));
    }

    /** What there is to see: light on the ground in the open, in a shadow and under a cloud, the discs, stars, fog. */
    private float[] seen() {
        float[] v = files.stage.look.v;
        float open = 0f;
        float dark = 0f;
        float cloudy = 0f;
        for (int i = 0; i < lights.directional.size; i++) {
            DirectionalLight l = lights.directional.get(i);
            float part = SceneLights.intensity(l) * l.color.g * Math.max(0f, -l.direction.y);
            open += part;
            dark += part * (i == 0 ? 1f - v[EnvironmentStage.SHADOW_STRENGTH] : 1f);
            cloudy += part * (i == 0 ? 1f - night.shade : 1f);
        }
        float moon = v[EnvironmentStage.MOON_SHOWN];
        return new float[] {open, dark, cloudy, moon, moon * v[EnvironmentStage.MOON_DIRECTION],
            moon * v[EnvironmentStage.MOON_DIRECTION + 1], moon * v[EnvironmentStage.MOON_DIRECTION + 2],
            v[EnvironmentStage.STARS], v[EnvironmentStage.CLOUD_COVER], v[EnvironmentStage.SKY_TOP],
            v[EnvironmentStage.SKY_HORIZON], v[EnvironmentStage.LIT_THICKNESS] * 10f,
            v[EnvironmentStage.LIT_THICKNESS] * v[EnvironmentStage.LIT_COLOR] * 10f, v[EnvironmentStage.SUN_DIRECTION],
            v[EnvironmentStage.SUN_DIRECTION + 1], v[EnvironmentStage.SUN_DIRECTION + 2]};
    }

    @Test
    void cloudsCoverAsMuchAsTheyAreToldAndGoOnAtTheirEdges() {
        float[] noise = CloudNoise.make(7);
        float[] sorted = noise.clone();
        Arrays.sort(sorted);
        assertThat(sorted[(int) (sorted.length * 0.3f)]).isEqualTo(0.3f, within(0.01f));
        assertThat(sorted[0]).isGreaterThanOrEqualTo(0f);
        assertThat(sorted[sorted.length - 1]).isLessThanOrEqualTo(1f);
        int n = CloudNoise.SIZE;
        double inside = 0;
        double edge = 0;
        for (int i = 0; i < n; i++) {
            inside += Math.abs(noise[i * n + 100] - noise[i * n + 101]);
            edge += Math.abs(noise[i * n + n - 1] - noise[i * n]);
        }
        assertThat(edge).isLessThan(inside * 2.0);
    }

    @Test
    void shadowsOfCloudsLieWhereTheLightGoesThrough() {
        files.file("env.night", NIGHT);
        files.stage.show("env.night");
        frame(0f);
        Vector3 to = EnvironmentTestSupport.toSun(200f, 40f);
        assertThat(night.shadeX).as("up to the light").isEqualTo(to.x / to.y, within(1e-3f));
        assertThat(night.shadeZ).isEqualTo(to.z / to.y, within(1e-3f));
        assertThat(night.shade).isEqualTo(0.5f, within(1e-5f));
        assertThat(lights.extras.bits & ExtrasAttribute.CLOUD_SHADOWS).isNotZero();
        night.shade(new Vector3(1f, -0.01f, 0f).nor(), 1f);
        assertThat(night.shade).as("a light that only grazes the ground").isZero();
    }
}
