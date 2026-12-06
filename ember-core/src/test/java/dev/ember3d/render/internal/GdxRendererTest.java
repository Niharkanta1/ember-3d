package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogSink;
import dev.ember3d.render.QualityTier;
import java.util.ArrayList;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Phase 0 renderer (F3-004): camera, clear, screen size, safe area. */
class GdxRendererTest {

    final List<String> gl = new ArrayList<>();
    GdxRenderer renderer;

    @BeforeEach
    void install() {
        HeadlessGdx.install();
        GL20 recording = HeadlessGdx.recorder(GL20.class, (name, args) -> gl.add(name + Arrays.toString(args)));
        Gdx.gl = recording;
        Gdx.gl20 = recording;
        renderer = new GdxRenderer(QualityTier.SEMIREALISTIC, new Color(0.25f, 0.5f, 0.75f, 1f),
                HeadlessGdx.stub(Batch.class));
        renderer.resize(800, 600);
    }

    @AfterEach
    void clear() {
        HeadlessGdx.clear();
        LogConfig.resetToDefaults();
    }

    /** A GL30 stub whose glGetString answers like a driver. */
    static GL30 driver() {
        GL30 stub = HeadlessGdx.stub(GL30.class);
        return (GL30) Proxy.newProxyInstance(GL30.class.getClassLoader(), new Class<?>[] {GL30.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("glGetString")) {
                        return switch ((Integer) args[0]) {
                            case GL20.GL_VERSION -> "3.3.0 Core";
                            case GL20.GL_VENDOR -> "Acme";
                            case GL20.GL_RENDERER -> "Acme GPU";
                            default -> null;
                        };
                    }
                    return method.invoke(stub, args);
                });
    }

    @Test
    void everyFrameSetsTheViewportAndClearsColourAndDepth() {
        renderer.beginFrame();
        renderer.endFrame(0f);
        renderer.beginFrame();

        String clear = "glClear[" + (GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT) + "]";
        assertThat(gl).containsSubsequence("glViewport[0, 0, 800, 600]", "glClearColor[0.25, 0.5, 0.75, 1.0]",
                "glDepthMask[true]", clear, "glViewport[0, 0, 800, 600]", clear);
        assertThat(gl.stream().filter(clear::equals)).hasSize(2);
    }

    @Test
    void theClearColourIsCopiedAndCanChange() {
        Color out = new Color();
        assertThat(renderer.getClearColor(out)).isSameAs(out).isEqualTo(new Color(0.25f, 0.5f, 0.75f, 1f));
        out.set(Color.RED);
        assertThat(renderer.getClearColor(new Color())).as("a copy").isEqualTo(new Color(0.25f, 0.5f, 0.75f, 1f));

        renderer.setClearColor(0f, 0f, 1f, 1f);
        renderer.beginFrame();
        assertThat(gl).contains("glClearColor[0.0, 0.0, 1.0, 1.0]");
    }

    @Test
    void theCameraStartsBehindTheOriginAndFollowsTheWindowsAspect() {
        PerspectiveCamera camera = renderer.camera();
        assertThat(camera.position).isEqualTo(new Vector3(0f, 5f, -10f));
        Vector3 toOrigin = new Vector3(0f, -5f, 10f).nor();
        assertThat(camera.direction.epsilonEquals(toOrigin, 1e-6f)).as("looks at the origin, along +Z").isTrue();
        assertThat(camera.fieldOfView).isEqualTo(60f);
        assertThat(camera.near).isEqualTo(0.1f);
        assertThat(camera.far).isEqualTo(1000f);
        assertThat(camera.viewportWidth / camera.viewportHeight).isCloseTo(800f / 600f, within(1e-6f));

        renderer.resize(1920, 1080);
        assertThat(camera.viewportWidth / camera.viewportHeight).isCloseTo(16f / 9f, within(1e-6f));
        assertThat(new int[] {renderer.screenWidth(), renderer.screenHeight()}).containsExactly(1920, 1080);

        camera.position.set(1f, 2f, 3f);
        renderer.beginFrame();
        Vector3 projected = camera.project(new Vector3(1f, 2f, 3f).add(camera.direction), 0f, 0f, 1920f, 1080f);
        assertThat(projected.x).as("the camera was updated before the frame").isCloseTo(960f, within(0.01f));
    }

    @Test
    void theSafeAreaLeavesOutTheInsets() {
        renderer.setSafeInsets(10, 20, 30, 40);
        Rectangle out = new Rectangle();
        assertThat(renderer.getSafeArea(out)).isSameAs(out).isEqualTo(new Rectangle(10f, 40f, 760f, 540f));
        renderer.setSafeInsets(-5, 0, 0, 0);
        assertThat(renderer.getSafeArea(out)).isEqualTo(new Rectangle(0f, 0f, 800f, 600f));
    }

    @Test
    void tierAndDrawCallsAndNoRendererWithoutOpenGl() {
        assertThat(renderer.qualityTier()).isEqualTo(QualityTier.SEMIREALISTIC);
        assertThat(renderer.renderCallsLastFrame()).isZero();
        Gdx.gl = null;
        assertThat(GdxRenderer.create(QualityTier.LOW_POLY, Color.BLACK)).isNull();
    }

    @Test
    void withoutGl30BootFailsWithAClearMessage() {
        Gdx.gl = driver();   // a GL 2.0 context: Gdx.gl30 stays null
        Gdx.gl20 = Gdx.gl;
        Gdx.gl30 = null;

        assertThatThrownBy(() -> GdxRenderer.create(QualityTier.LOW_POLY, Color.BLACK))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("needs OpenGL 3.3 (desktop) or OpenGL ES 3.0 (Android)")
                .hasMessageContaining("only OpenGL 2.0 (driver: 3.3.0 Core, Acme, Acme GPU)")
                .hasMessageContaining("DesktopGraphics.configure");
    }

    @Test
    void withGl30TheDriverIsLogged() {
        List<String> lines = new ArrayList<>();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogSink sink = (level, category, message, error) -> lines.add(level + " " + category + " " + message);
        LogConfig.addSink(sink);
        GL30 gl30 = driver();
        Gdx.gl = gl30;
        Gdx.gl20 = gl30;
        Gdx.gl30 = gl30;

        GdxRenderer.checkOpenGl();

        assertThat(lines).containsExactly("INFO render OpenGL 3.3.0 Core | Acme | Acme GPU");
    }
}
