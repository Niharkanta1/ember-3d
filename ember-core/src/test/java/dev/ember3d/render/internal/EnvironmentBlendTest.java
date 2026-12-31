package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.render.Lighting;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What the environment is in each frame (F3-072): the file over {@link Lighting}, blends, and the game's values. */
class EnvironmentBlendTest {

    private static final String DUSK = """
            { "version": 1,
              "sky":     { "top": "#202040", "horizon": "#e08040", "ground": "#101010", "sunSize": 4, "sunGlow": 1 },
              "sun":     { "yaw": -90, "pitch": 5, "color": "#ff9050", "intensity": 1 },
              "ambient": { "sky": "#404060", "ground": "#201008", "intensity": 0.3 } }
            """;
    private static final float FRAME = 1f / 60f;

    private final Map<String, JsonValue> files = new LinkedHashMap<>();
    private int generation;
    private boolean devMode = true;
    private final Lighting lighting = new Lighting();
    private final Color clear = new Color(0.2f, 0.24f, 0.3f, 1f);
    private final EnvironmentStage stage = new EnvironmentStage(lighting, clear, this::assets, () -> devMode);

    EnvironmentBlendTest() {
        file("env.day", EnvironmentFileTest.DAY);
        file("env.dusk", DUSK);
        file("env.mist", """
                { "version": 1, "sky": { "top": "#202040", "horizon": "#e08040" },
                  "fog": { "start": 5, "end": 50, "low": { "top": 2, "bottom": -2, "amount": 0.6, "color": "#ffffff" } },
                  "shadows": { "softness": 1, "distance": 40, "strength": 0.8 } }""");
        file("env.cave", "{ \"version\": 1, \"fog\": { \"color\": \"#000000\", \"start\": 2, \"end\": 12 } }");
    }

    private void file(String id, String text) {
        files.put(id, new JsonReader().parse(text));
    }

    private Assets assets() {
        return (Assets) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> files.get((String) args[0]);
                    case "contains", "isLoaded" -> files.containsKey((String) args[0]);
                    case "type" -> files.containsKey((String) args[0]) ? "environment" : null;
                    case "ids" -> List.copyOf(files.keySet());
                    case "path" -> args[0];
                    case "generation" -> generation;
                    case "unloads" -> 0;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /** One frame, as the renderer runs it. */
    private float[] frame(float delta) {
        stage.advance(delta);
        stage.resolve(null, null);
        float[] v = stage.look.v.clone();
        stage.endFrame();
        return v;
    }

    /**
     * The largest step of any value between two frames. Distances count in hundredths, as they are large, and the fog
     * as much as it is there: at strength 0 its colour may be any.
     */
    private static float step(float[] a, float[] b) {
        float most = 0f;
        float fogA = a[EnvironmentStage.FOG_COLOR + 3];
        float fogB = b[EnvironmentStage.FOG_COLOR + 3];
        for (int i = 0; i < a.length; i++) {
            boolean distance = i == EnvironmentStage.FOG_START || i == EnvironmentStage.FOG_END;
            boolean color = i >= EnvironmentStage.FOG_COLOR && i < EnvironmentStage.FOG_COLOR + 3
                    || i == EnvironmentStage.FOG_SKY;
            float scale = distance ? 0.01f : 1f;
            float now = distance || color ? Math.abs(a[i] * fogA - b[i] * fogB) : Math.abs(a[i] - b[i]);
            most = Math.max(most, now * scale);
        }
        return most;
    }

    @Test
    void lowFogAndShadowsBlendAndTheMapsSizeChangesAtTheStart() {
        stage.show("env.mist", 2f);
        frame(1f);
        float[] v = stage.look.v;
        assertThat(v[EnvironmentStage.FOG_LOW_AMOUNT]).isCloseTo(0.3f, within(1e-4f));
        assertThat(v[EnvironmentStage.FOG_LOW_TOP]).as("where it will be, from the start").isEqualTo(2f);
        assertThat(v[EnvironmentStage.SHADOW_STRENGTH]).isCloseTo(0.9f, within(1e-4f));
        assertThat(v[EnvironmentStage.SHADOW_DISTANCE]).isEqualTo(40f);
        assertThat(v[EnvironmentStage.SHADOW_SOFTNESS]).isEqualTo(1f);
        assertThat(stage.look.shadowFade).isTrue();
        assertThat(v[EnvironmentStage.FOG_SKY]).as("the other side has no fog to have a colour").isEqualTo(1f);

        stage.show(null, 2f);
        frame(2f);
        frame(FRAME);
        assertThat(stage.plain()).isTrue();
        assertThat(stage.look.v[EnvironmentStage.FOG_LOW_AMOUNT]).isZero();
        lighting.fogSky = true;
        lighting.fog = true;
        assertThat(frame(FRAME)[EnvironmentStage.FOG_SKY]).as("there is no sky").isZero();
    }

    @Test
    void withoutAFileEverythingIsLightings() {
        lighting.ambientIntensity = 0.3f;
        lighting.ambientColor.set(0.5f, 0.6f, 0.7f, 1f);
        float[] v = frame(FRAME);

        assertThat(stage.plain()).isTrue();
        assertThat(stage.grades()).isFalse();
        assertThat(stage.look.sky).isFalse();
        assertThat(stage.look.fog).isFalse();
        assertThat(stage.look.sun).as("the default sun").isTrue();
        assertThat(v[EnvironmentStage.AMBIENT_GROUND + 2]).isEqualTo(0.7f);
        assertThat(v[EnvironmentStage.SUN_DIRECTION]).isEqualTo(SceneLights.SUN_DIRECTION.x);
        stage.resolve(new Vector3(0f, -1f, 0f), Color.WHITE);
        assertThat(stage.look.sun).as("the level has one").isFalse();
        lighting.defaultSun = false;
        frame(FRAME);
        assertThat(stage.look.sun).isFalse();
    }

    @Test
    void aFileGoesOverLightingAndLeavesItAsItWas() {
        stage.show("env.day");
        frame(FRAME);

        assertThat(stage.current()).isEqualTo("env.day");
        assertThat(stage.progress()).isEqualTo(1f);
        assertThat(stage.look.sky).isTrue();
        assertThat(stage.values().sunIntensity).isEqualTo(3.2f);
        assertThat(stage.values().fogColor.r).as("the horizon's").isEqualTo(stage.values().skyHorizon.r);
        assertThat(stage.grades()).isTrue();
        assertThat(lighting.ambientIntensity).isEqualTo(0.45f);
        stage.resolve(new Vector3(0f, -1f, 0f), Color.WHITE);
        assertThat(stage.look.sun).as("the file's sun shines beside the level's").isTrue();

        stage.show("env.cave");
        frame(FRAME);
        assertThat(stage.look.sky).isFalse();
        assertThat(stage.values().ambientIntensity).as("not in the file").isEqualTo(0.45f);
        assertThat(stage.values().fogEnd).isEqualTo(12f);

        stage.show(null);
        frame(FRAME);
        assertThat(stage.current()).isNull();
        assertThat(stage.plain()).isTrue();
    }

    @Test
    void aBlendHasNoJumpAlsoWhenAnotherStartsInItsMiddleOrTheGameIsPaused() {
        float[] before = frame(FRAME);
        float most = 0f;
        for (int i = 0; i < 1200; i++) {
            switch (i) {
                case 10 -> stage.show("env.day", 4f);
                case 130 -> stage.show("env.dusk", 4f);      // in the middle
                case 250 -> stage.show("env.day", 4f);       // and back again
                case 400 -> stage.show("env.cave", 4f);
                case 700 -> stage.show(null, 4f);
                default -> { }
            }
            boolean paused = i > 180 && i < 200;
            float[] now = frame(paused ? 0f : FRAME);
            if (paused) {
                assertThat(step(before, now)).isZero();
            }
            most = Math.max(most, step(before, now));
            before = now;
        }
        // the sun goes from 3.2 to 0 and so on in 240 frames: about 0.014 a frame
        assertThat(most).isLessThan(0.03f);
        assertThat(stage.progress()).isEqualTo(1f);
        assertThat(stage.plain()).isTrue();
    }

    @Test
    void fogComesWithItsOwnDistancesAndTheSunTurnsTheShorterWay() {
        stage.show("env.day");
        frame(FRAME);
        stage.show("env.dusk", 4f);   // has no fog
        for (int i = 0; i < 120; i++) {
            frame(FRAME);
        }
        assertThat(stage.progress()).isCloseTo(0.5f, within(0.01f));
        assertThat(stage.values().fogStart).as("only its strength changes").isEqualTo(25f);
        assertThat(stage.values().fogColor.a).isCloseTo(0.5f, within(0.01f));
        // from yaw 90, pitch 30 to yaw -90, pitch 5 is over the top: 145 degrees
        Vector3 sun = new Vector3(stage.values().sunDirection).scl(-1f);
        assertThat(sun.len()).isCloseTo(1f, within(1e-4f));
        assertThat(Math.toDegrees(Math.acos(sun.dot(EnvironmentTestSupport.toSun(90f, 30f)))))
                .isCloseTo(72.5, within(1.0));
        assertThat(sun.y).isGreaterThan(0.9f);
    }

    @Test
    void whatTheGameWritesLastsOneFrame() {
        stage.show("env.day");
        frame(FRAME);
        stage.values().sunIntensity *= 5f;
        stage.values().skyTop.r = 3f;
        stage.values().ambientIntensity = Float.NaN;
        float[] v = frame(FRAME);
        assertThat(v[EnvironmentStage.SUN_INTENSITY]).isEqualTo(16f);
        assertThat(v[EnvironmentStage.SKY_TOP]).isEqualTo(3f);
        assertThat(v[EnvironmentStage.AMBIENT_INTENSITY]).as("no number").isEqualTo(0.5f);
        assertThat(frame(FRAME)[EnvironmentStage.SUN_INTENSITY]).isEqualTo(3.2f);

        stage.show(null);
        frame(FRAME);
        stage.values().exposure = 2f;   // also without a file
        assertThat(stage.grades()).isTrue();
        frame(FRAME);
        assertThat(stage.look.v[EnvironmentStage.EXPOSURE]).isEqualTo(2f);
        assertThat(stage.grades()).isFalse();
    }

    @Test
    void askingAgainForTheSameOneChangesNothing() {
        stage.show("env.day", 1f);
        for (int i = 0; i < 70; i++) {
            stage.show("env.day", 1f);   // a zone that asks every frame
            frame(FRAME);
        }
        assertThat(stage.progress()).isEqualTo(1f);
        stage.show("env.dusk", 9f);
        frame(FRAME);
        stage.show("env.dusk");   // but at once is at once
        assertThat(stage.progress()).isEqualTo(1f);
    }

    @Test
    void whatCannotBeShownIsSaid() {
        assertThatThrownBy(() -> stage.show("env.dawn")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'env.dawn' (there are: env.day, env.dusk, env.mist, env.cave)");
        assertThatThrownBy(() -> stage.show("env.day", -1f)).isInstanceOf(IllegalArgumentException.class);
        file("env.bad", "{ \"version\": 1, \"fog\": { \"color\": \"#000000\", \"start\": 3, \"end\": 1 }, \"a\": 1 }");
        stage.show("env.day");
        assertThatThrownBy(() -> stage.show("env.bad")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has 2 problems").hasMessageContaining("\"a\"").hasMessageContaining("fog: ");
        devMode = false;
        stage.show("env.bad");
        assertThat(stage.current()).as("a release keeps what is shown").isEqualTo("env.day");
    }

    @Test
    void aChangedFileShowsAtOnceAndABrokenOneKeepsTheOld() {
        stage.show("env.day");
        frame(FRAME);
        file("env.day", EnvironmentFileTest.DAY.replace("3.2", "1.5"));
        generation++;
        assertThat(frame(FRAME)[EnvironmentStage.SUN_INTENSITY]).isEqualTo(1.5f);
        file("env.day", "{ \"version\": 1, \"sun\": {} }");
        generation++;
        assertThat(frame(FRAME)[EnvironmentStage.SUN_INTENSITY]).isEqualTo(1.5f);
    }

    @Test
    void picturesOfTwoSkiesAreMixedAndAThirdFits() {
        EnvironmentStage.Look look = new EnvironmentStage.Look();
        List<SkyPicture> p = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            p.add(new SkyPicture("texture.p" + i, 0f));
        }
        look.add(p.get(0), 0.2f);
        look.add(p.get(1), 0.5f);
        look.add(p.get(0), 0.1f);
        assertThat(look.pictureCount).isEqualTo(2);
        assertThat(look.weights[0]).isCloseTo(0.3f, within(1e-6f));
        look.add(p.get(2), 0.1f);
        look.add(p.get(3), 0.05f);   // weaker than all: left out
        assertThat(look.pictures).containsExactly(p.get(0), p.get(1), p.get(2));
        look.add(p.get(3), 0.2f);    // takes the weakest one's place
        assertThat(look.pictures).containsExactly(p.get(0), p.get(1), p.get(3));
        look.add(p.get(2), 0f);
        assertThat(look.pictureCount).isEqualTo(3);
    }

    @Test
    void aFrameAllocatesNothing() {
        stage.show("env.day");
        stage.show("env.dusk", 1e6f);
        Vector3 down = new Vector3(0f, -1f, 0f);
        EnvironmentStage quiet = new EnvironmentStage(lighting, clear, () -> null, () -> true);
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int w = 0; w < 8; w++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 2000; i++) {
                quiet.advance(FRAME);
                quiet.resolve(down, Color.WHITE);
                quiet.endFrame();
                stage.resolve(down, Color.WHITE);   // advance asks the test's proxy, which allocates
                stage.endFrame();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).isZero();
    }

    @Test
    void theAirAndTheWindAreBlendedAndTheSameEffectIsShared() {
        file("env.rain", "{ \"version\": 1, \"air\": [ { \"effect\": \"rain\", \"amount\": 400 }, "
                + "{ \"effect\": \"dust\", \"amount\": 100 } ], \"wind\": { \"yaw\": 0, \"speed\": 4 } }");
        file("env.drizzle", "{ \"version\": 1, \"air\": [ { \"effect\": \"rain\", \"amount\": 200 } ] }");
        assertThat(air()).isEqualTo("no wind");
        stage.show("env.rain");
        assertThat(air()).isEqualTo("rain 400 dust 100 wind 4.0");
        stage.show("env.drizzle", 2f);
        frame(1f);
        assertThat(air()).isEqualTo("rain 300 dust 50 wind 2.0");
        frame(1f);
        assertThat(air()).isEqualTo("rain 200 no wind");
        stage.show(null, 2f);
        frame(1f);
        assertThat(air()).isEqualTo("rain 100 no wind");
    }

    private String air() {
        StringBuilder b = new StringBuilder();
        stage.air(new AirSink() {
            @Override
            public void beginAir() {
            }

            @Override
            public void air(String effect, float amount, float[] box, float[] direction) {
                b.append(effect).append(' ').append(Math.round(amount)).append(' ');
            }

            @Override
            public void endAir() {
            }

            @Override
            public void wind(boolean has, float x, float z, float gusts) {
                b.append(has ? "wind " + z : "no wind");
            }
        });
        return b.toString();
    }
}
