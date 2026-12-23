package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.internal.ShaderFiles;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.ToneMap;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Exposure and tone map (F3-153) without GL: files, blends, what LOW_POLY does and the order of the effects. That
 * automatic exposure settles is checked with real pictures: {@code :demos:demo-shaders:desktop:runHdrChecks}.
 */
class ExposureTest {

    private final EnvironmentTestSupport.Files files = new EnvironmentTestSupport.Files();
    private final EnvironmentStage stage = files.stage;

    private float[] frame(float delta) {
        stage.advance(delta);
        stage.resolve(null, null);
        float[] v = stage.look.v.clone();
        stage.endFrame();
        return v;
    }

    private void bright() {
        stage.setPostShaders(files.library::postShader, QualityTier.SEMIREALISTIC);
    }

    @Test
    void aFileTakesThePlaceOfTheGamesOwnAndBlends() {
        bright();
        files.file("env.night", "{ 'version': 1, 'exposure': { 'stops': -2, 'automatic': true, 'max': 1 },"
                + " 'toneMap': 'filmic' }").file("env.plain", "{ 'version': 1 }");
        stage.exposure().stops = 1f;

        stage.show("env.plain");
        float[] v = frame(0f);
        assertThat(v[EnvironmentStage.STOPS]).as("the game's own").isEqualTo(1f);
        assertThat(v[EnvironmentStage.NEUTRAL]).isEqualTo(1f);

        stage.show("env.night", 2f);
        frame(0f);
        v = frame(1f);
        assertThat(v[EnvironmentStage.STOPS]).isEqualTo(-0.5f, within(1e-4f));
        assertThat(v[EnvironmentStage.AUTOMATIC]).isEqualTo(0.5f, within(1e-4f));
        assertThat(v[EnvironmentStage.NEUTRAL]).isEqualTo(0.5f, within(1e-4f));
        assertThat(v[EnvironmentStage.FILMIC]).isEqualTo(0.5f, within(1e-4f));

        v = frame(1.1f);
        assertThat(v[EnvironmentStage.STOPS]).isEqualTo(-2f);
        assertThat(v[EnvironmentStage.AUTO_MAX]).isEqualTo(1f);
        assertThat(v[EnvironmentStage.FILMIC]).isEqualTo(1f);
        assertThat(stage.values().stops).isEqualTo(-2f);
    }

    @Test
    void onLowPolyTheStopsGoIntoTheLight() {
        float[] before = frame(0f);
        assertThat(stage.lightScale()).isEqualTo(1f);
        assertThat(stage.plain()).as("nothing is changed without stops").isTrue();

        stage.exposure().stops = 1f;
        float[] after = frame(0f);
        assertThat(stage.lightScale()).isEqualTo(2f);
        assertThat(after[EnvironmentStage.SUN_INTENSITY]).isEqualTo(2f * before[EnvironmentStage.SUN_INTENSITY]);
        assertThat(after[EnvironmentStage.AMBIENT_INTENSITY])
                .isEqualTo(2f * before[EnvironmentStage.AMBIENT_INTENSITY]);
        assertThat(frame(0f)[EnvironmentStage.SUN_INTENSITY]).as("it does not add up")
                .isEqualTo(after[EnvironmentStage.SUN_INTENSITY]);

        bright();
        assertThat(frame(0f)[EnvironmentStage.SUN_INTENSITY]).as("the picture is exposed instead")
                .isEqualTo(before[EnvironmentStage.SUN_INTENSITY]);
        assertThat(stage.lightScale()).isEqualTo(1f);
    }

    @Test
    void effectsForLightRunBeforeTheToneMapAndAllOthersAfterIt() {
        files.shader("shader.own", "");
        MaterialLibrary library = new MaterialLibrary(QualityTier.SEMIREALISTIC, true);
        PostChain chain = new PostChain(library);
        chain.setEnvironment(stage);
        PostEffect vignette = chain.add("ember.vignette");
        PostEffect glow = chain.add("ember.glow");

        assertThat(chain.plan()).isEqualTo(3);
        assertThat(chain.planned().get(0)).isSameAs(glow);
        assertThat(chain.planned().get(1).shader()).isEqualTo("ember.tone");
        assertThat(chain.planned().get(2)).isSameAs(vignette);

        chain.clear();
        assertThat(chain.plan()).as("the tone map always runs").isEqualTo(1);

        PostChain low = new PostChain(new MaterialLibrary(QualityTier.LOW_POLY, true));
        low.setEnvironment(stage);
        assertThat(low.plan()).isZero();
        assertThat(low.shaders()).doesNotContain("ember.tone");
    }

    @Test
    void mistakesAreNamed() {
        List<String> problems = new ArrayList<>();
        EnvironmentFile.read(EnvironmentTestSupport.Files.json("{ 'version': 1, 'toneMap': 'aces', 'exposure': {"
                + " 'automatic': 1, 'min': 2, 'max': 1, 'table': 3 } }"), problems);
        assertThat(problems).containsExactly("exposure: \"automatic\" must be true or false",
                "exposure: \"min\" (2) must not be above \"max\" (1)",
                "exposure: \"table\" must be the asset ID of a texture",
                "\"toneMap\" must be \"none\", \"neutral\" or \"filmic\"");

        problems.clear();
        assertThat(ShaderFiles.shader("shader.x", new JsonReader().parse("{ \"version\": 1, \"vertex\": \"a\", "
                + "\"fragment\": \"b\", \"hdr\": true }"), "x.json", problems)).isNull();
        assertThat(problems).containsExactly("x.json: hdr: is for post effects (features: \"post\")");
    }

    @Test
    void resetGoesBackToTheStandard() {
        stage.exposure().toneMap = ToneMap.FILMIC;
        stage.exposure().table = "texture.x";
        assertThat(stage.exposure().reset().toneMap).isEqualTo(ToneMap.NEUTRAL);
        assertThat(stage.exposure().table).isNull();
    }
}
