package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g3d.Environment;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.core.LogConfig;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.SeeThroughWindow;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.mgsx.gltf.scene3d.lights.DirectionalShadowLight;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The renderer applies graphics levels (F3-083), headless. */
class GraphicsLevelTest {

    private final Lighting lighting = new Lighting();
    private final World world = new World(false);
    private PerspectiveCamera camera;
    private final Environment env = new Environment();
    private final EnvironmentStage stage = new EnvironmentStage(lighting, Color.SKY, () -> null, () -> true);
    private final List<Integer> made = new ArrayList<>();
    private int disposed;
    private SceneLights lights;
    private GdxRenderer renderer;

    @BeforeEach
    void install() {
        HeadlessGdx.install();
        camera = new PerspectiveCamera(60f, 16f, 9f);   // needs libGDX's natives
        GL20 gl = withFramebuffers();
        Gdx.gl = gl;
        Gdx.gl20 = gl;
        renderer = new GdxRenderer(QualityTier.LOW_POLY, Color.BLACK, HeadlessGdx.stub(Batch.class));
        lights = new SceneLights(QualityTier.LOW_POLY, size -> {
            made.add(size);
            return new DirectionalShadowLight(size, size) {
                @Override
                public void dispose() {
                    disposed++;
                }
            };
        });
    }

    @AfterEach
    void clear() {
        HeadlessGdx.clear();
        LogConfig.resetToDefaults();
    }

    /** A GL stub on which frame buffers can be made, for the shadow map. */
    private static GL20 withFramebuffers() {
        GL20 stub = HeadlessGdx.stub(GL20.class);
        return (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
                (proxy, method, args) -> method.getName().equals("glCheckFramebufferStatus")
                        ? GL20.GL_FRAMEBUFFER_COMPLETE : method.invoke(stub, args));
    }

    private void frame() {
        lights.update(world, 1f, lighting, camera, Color.SKY, true, env, stage);
    }

    @Test
    void aLevelSetsTheRenderScaleAndTheSeeThroughRuleAtOnce() {
        SeeThroughWindow window = renderer.seeThrough().setStyle(SeeThroughWindow.Style.SMOOTH);

        renderer.setGraphicsLevel(GraphicsLevel.MEDIUM);
        assertThat(renderer.graphicsLevel()).isEqualTo(GraphicsLevel.MEDIUM);
        assertThat(renderer.renderScale()).isEqualTo(0.75f);
        assertThat(window.effectiveStyle()).isEqualTo(SeeThroughWindow.Style.DITHERED);

        renderer.setGraphicsLevel(GraphicsLevel.HIGH);
        assertThat(renderer.renderScale()).isEqualTo(1f);
        assertThat(window.effectiveStyle()).isEqualTo(SeeThroughWindow.Style.SMOOTH);

        renderer.setRenderScale(0.5f);
        assertThat(renderer.renderScale()).as("a game's own resolution setting").isEqualTo(0.5f);
        assertThat(renderer.graphics().renderScale).as("the level's own value stays").isEqualTo(1f);
    }

    @Test
    void whatAGameChangesStaysWithItsLevelAndIsClampedWhenApplied() {
        renderer.setGraphicsLevel(GraphicsLevel.LOW);
        renderer.graphics().renderScale = 3f;
        renderer.graphics().grassDensity = 0.2f;
        assertThat(renderer.renderScale()).as("not before the level is set again").isEqualTo(0.6f);

        renderer.setGraphicsLevel(GraphicsLevel.LOW);
        assertThat(renderer.renderScale()).isEqualTo(1f);
        renderer.setGraphicsLevel(GraphicsLevel.HIGH);
        assertThat(renderer.graphics().grassDensity).isEqualTo(1f);
        renderer.setGraphicsLevel(GraphicsLevel.LOW);
        assertThat(renderer.graphics().grassDensity).isEqualTo(0.2f);
    }

    @Test
    void theShadowMapIsMadeAgainOnceForANewSizeAndTheOldOneDisposed() {
        lights.setShadowMapSize(1024);
        frame();
        frame();
        assertThat(made).containsExactly(1024);

        lights.setShadowMapSize(2048);
        frame();
        frame();
        lights.setShadowMapSize(2048);
        frame();
        assertThat(made).containsExactly(1024, 2048);
        assertThat(disposed).isEqualTo(1);

        lighting.shadowMapSize = 512;   // the game's own value goes first
        frame();
        assertThat(made).containsExactly(1024, 2048, 512);
        assertThat(disposed).isEqualTo(2);
        lights.dispose();
        assertThat(disposed).as("nothing left").isEqualTo(made.size());
    }

    @Test
    void theShadowDistanceIsTheLevelsUnlessTheGameNamesOne() {
        stage.setLevelShadowDistance(40f);
        frame();
        assertThat(stage.look.v[EnvironmentStage.SHADOW_DISTANCE]).isEqualTo(40f);

        lighting.shadowDistance = 15f;
        frame();
        assertThat(stage.look.v[EnvironmentStage.SHADOW_DISTANCE]).isEqualTo(15f);

        lighting.reset();
        frame();
        assertThat(stage.look.v[EnvironmentStage.SHADOW_DISTANCE]).isEqualTo(40f);
    }
}
