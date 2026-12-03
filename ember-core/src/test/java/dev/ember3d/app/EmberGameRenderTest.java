package dev.ember3d.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.resolvers.InternalFileHandleResolver;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.NoGl20;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.render.internal.GdxRenderer;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** EmberGame with the Phase 0 renderer (F3-004): clearing, overlays, pointer rays and no per-frame allocation. */
class EmberGameRenderTest {

    /** A window of 800 x 600 whose frames last 1/60 s; a real class, so reading it does not allocate. */
    static final class Window extends MockGraphics {
        @Override
        public int getWidth() {
            return 800;
        }

        @Override
        public int getHeight() {
            return 600;
        }

        @Override
        public int getBackBufferWidth() {
            return 800;
        }

        @Override
        public int getBackBufferHeight() {
            return 600;
        }

        @Override
        public float getDeltaTime() {
            return 1f / 60f;
        }
    }

    final List<String> gl = new ArrayList<>();
    final List<String> batch = new ArrayList<>();
    EmberGame game;

    @BeforeEach
    void install() {
        LogConfig.removeSink(LogConfig.consoleSink());
        HeadlessGdx.install();
        Gdx.graphics = new Window();
        GL20 recording = HeadlessGdx.recorder(GL20.class, (name, args) -> gl.add(name + Arrays.toString(args)));
        Gdx.gl = recording;
        Gdx.gl20 = recording;
    }

    @AfterEach
    void clear() {
        if (game != null) {
            game.dispose();
        }
        HeadlessGdx.clear();
        LogConfig.resetToDefaults();
    }

    EmberGame game(EngineConfig config) {
        Batch recordingBatch = recordingBatch();
        game = new EmberGame(config, c -> new GdxAssets(AssetManifest.empty("test"), new InternalFileHandleResolver()),
                c -> {
                    GdxRenderer renderer = new GdxRenderer(c.qualityTier, c.backgroundColor, recordingBatch);
                    renderer.resize(800, 600);
                    return renderer;
                });
        return game;
    }

    /** A batch that records its calls; Scene2D needs real matrices and a colour from it. */
    Batch recordingBatch() {
        Matrix4 transform = new Matrix4();
        Matrix4 projection = new Matrix4();
        Color color = new Color(Color.WHITE);
        Batch stub = HeadlessGdx.stub(Batch.class);
        return (Batch) Proxy.newProxyInstance(Batch.class.getClassLoader(), new Class<?>[] {Batch.class},
                (proxy, method, args) -> {
                    batch.add(method.getName());
                    return switch (method.getName()) {
                        case "getTransformMatrix" -> transform;
                        case "getProjectionMatrix" -> projection;
                        case "getColor" -> color;
                        default -> method.invoke(stub, args);
                    };
                });
    }

    /** A scene with one entity and one system. */
    static final class Arena extends Scene {
        int player;
        boolean withUi;

        Arena(boolean withUi) {
            this.withUi = withUi;
        }

        @Override
        protected void enter(EngineContext ctx) {
            player = world().create();
            world().add(player, new Transform());
            world().addSystem(new EntitySystem(Phase.FIXED, world().family(Transform.class)) {
                @Override
                protected void process(int entity, float delta) {
                    world().get(entity, Transform.class).position.x += delta;
                }
            });
            if (withUi) {
                ui().root().add(new Label("Arena", ui().skin()));
            }
        }
    }

    @Test
    void everyFrameClearsAndTheUiDrawsWithTheScreenBatch() {
        EngineConfig config = new EngineConfig();
        config.backgroundColor.set(0.1f, 0.2f, 0.3f, 1f);
        config.firstScene = () -> new Arena(true);
        game(config).create();
        gl.clear();

        game.render();
        game.render();

        String clear = "glClear[" + (GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT) + "]";
        assertThat(gl.stream().filter(clear::equals)).hasSize(2);
        assertThat(gl).contains("glClearColor[0.1, 0.2, 0.3, 1.0]");
        assertThat(batch).as("the scene's UI drew with the renderer's screen batch").contains("begin", "end");
        assertThat(game.context().renderer().qualityTier()).isEqualTo(config.qualityTier);
    }

    @Test
    void theTransitionCoverDrawsOverTheFrame() {
        EngineConfig config = new EngineConfig();
        config.firstScene = () -> new Arena(false);
        game(config).create();
        game.context().scenes().replace(new Arena(false), Transition.fade(1f));
        batch.clear();

        game.render();   // starts the fade: the cover is still fully transparent
        game.render();
        game.render();

        assertThat(game.context().scenes().inTransition()).isTrue();
        assertThat(batch.stream().filter("begin"::equals).count()).as("the cover, from the second frame").isEqualTo(2);
    }

    @Test
    void thePointerUsesTheRenderersCamera() {
        game(new EngineConfig()).create();
        DefaultInput input = (DefaultInput) game.context().input();
        input.source().mouseMoved(400, 300);   // the middle of the window
        game.render();

        Ray ray = game.context().input().pointerRay(new Ray());

        Vector3 direction = game.context().renderer().camera().direction;
        assertThat(ray.direction.dot(direction)).as("through the middle: the view direction").isCloseTo(1f,
                within(1e-4f));
        Vector3 floor = new Vector3();
        assertThat(game.context().input().pointerOnPlane(0f, floor)).isTrue();
        assertThat(floor.x).isCloseTo(0f, within(1e-3f));
        assertThat(floor.z).as("the camera looks at the origin").isCloseTo(0f, within(1e-3f));
    }

    @Test
    void withoutARendererThePointerHasNoCamera() {
        game = new EmberGame(new EngineConfig(),
                c -> new GdxAssets(AssetManifest.empty("test"), new InternalFileHandleResolver()), c -> null);
        game.create();

        assertThatThrownBy(() -> game.context().input().pointerRay(new Ray()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("needs a camera");
        assertThatThrownBy(() -> game.context().renderer()).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no renderer");
    }

    @Test
    void theEnginesFrameWorkDoesNotAllocate() {
        Gdx.gl = new NoGl20();   // Proxy stubs box their arguments
        Gdx.gl20 = Gdx.gl;
        EngineConfig config = new EngineConfig();
        config.firstScene = () -> new Arena(false);
        game(config).create();
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int i = 0; i < 20_000; i++) {   // warm up (JIT)
            game.render();
        }
        long id = Thread.currentThread().getId();
        threads.getThreadAllocatedBytes(id);   // the first call may allocate inside the bean
        // A rare one-off allocation (JIT recompilation) can land in any window; per-frame work would show in all five.
        long allocated = Long.MAX_VALUE;
        for (int window = 0; window < 5; window++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                game.render();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }

        assertThat(game.context().time().fixedTick()).as("fixed steps ran").isGreaterThan(20_000L);
        assertThat(allocated).as("bytes allocated by 1000 frames (fewest of five windows)").isZero();
    }
}
