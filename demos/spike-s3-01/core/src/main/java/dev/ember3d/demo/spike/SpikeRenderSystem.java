package dev.ember3d.demo.spike;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import java.util.Locale;
import net.mgsx.gltf.loaders.gltf.GLTFLoader;
import net.mgsx.gltf.scene3d.lights.DirectionalLightEx;
import net.mgsx.gltf.scene3d.lights.DirectionalShadowLight;
import net.mgsx.gltf.scene3d.lights.PointLightEx;
import net.mgsx.gltf.scene3d.scene.Scene;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneManager;
import net.mgsx.gltf.scene3d.shaders.PBRShaderProvider;

/**
 * Spike S3-01: renders the test scene with gdx-gltf's {@link SceneManager} and the cartoon shaders, then the outline
 * pass. Cycles four variants every {@link #VARIANT_SECONDS} seconds and logs each one's average frame time and draw
 * calls, skipping the first {@link #WARM_UP_SECONDS} seconds.
 */
final class SpikeRenderSystem extends EntitySystem {

    static final float VARIANT_SECONDS = 12f;
    static final float WARM_UP_SECONDS = 2f;

    private static final Log LOG = Log.get("spike");
    /** Also written to app storage, for phones that drop app output from logcat. */
    static final String RESULTS_FILE = "spike-results.txt";

    private static final String[] VARIANTS = {"full", "no outlines", "no shadow map", "neither"};
    private static final String[] MODELS = {"crate", "rock", "pawn", "column"};

    private final PerspectiveCamera camera;
    private final Array<SceneAsset> assets = new Array<>();
    private final Array<Scene> outlined = new Array<>();
    private SceneManager scenes;
    private DirectionalShadowLight sun;
    private DirectionalLightEx plainSun;
    private ModelBatch outlineBatch;
    private Environment outlineEnvironment;
    private GLProfiler profiler;
    private int variant = -1;
    private float variantTime;
    private float sumSeconds;
    private int frames;
    private long drawCalls;

    SpikeRenderSystem(Family family, PerspectiveCamera camera) {
        super(Phase.RENDER, family);
        this.camera = camera;
    }

    private void create() {
        ShaderProgram.pedantic = false;
        Gdx.files.local(RESULTS_FILE).delete();
        record("GL " + Gdx.gl.glGetString(GL20.GL_VERSION) + " / " + Gdx.gl.glGetString(GL20.GL_RENDERER));
        long start = System.nanoTime();
        SceneAsset[] byName = new SceneAsset[MODELS.length];
        for (int i = 0; i < MODELS.length; i++) {
            byName[i] = new GLTFLoader().load(Gdx.files.internal("models/" + MODELS[i] + ".gltf"));   // one per file
            assets.add(byName[i]);
        }
        long loaded = System.nanoTime();

        scenes = new SceneManager(ToonShaders.toonProvider(), PBRShaderProvider.createDefaultDepth(ToonShaders.MAX_BONES));
        scenes.setCamera(camera);
        scenes.setAmbientLight(0.45f);
        sun = new DirectionalShadowLight(2048, 2048, 36f, 36f, 0.1f, 80f);
        sun.set(new Color(1f, 0.96f, 0.9f, 1f), new Vector3(-0.6f, -1f, -0.45f).nor(), 3f);
        plainSun = new DirectionalLightEx();
        plainSun.set(new Color(1f, 0.96f, 0.9f, 1f), new Vector3(-0.6f, -1f, -0.45f).nor(), 3f);
        scenes.environment.add(sun);
        Color[] colors = {Color.RED, Color.GREEN, Color.BLUE};
        for (int i = 0; i < colors.length; i++) {
            PointLightEx light = new PointLightEx();
            float a = i * MathUtils.PI2 / colors.length;
            light.set(colors[i], new Vector3(MathUtils.cos(a) * 6f, 2.5f, MathUtils.sin(a) * 6f), 20f, 12f);
            scenes.environment.add(light);
        }

        Scene ground = new Scene(byName[0].scene);
        ground.modelInstance.transform.setToTranslation(0f, -0.1f, 0f).scale(30f, 0.1f, 30f);
        scenes.addScene(ground);
        for (int i = 0; i < 40; i++) {
            Scene scene = new Scene(byName[i % 3].scene);
            float ring = 3f + (i / 10) * 2.5f;
            float a = (i % 10) * MathUtils.PI2 / 10f + (i / 10) * 0.3f;
            scene.modelInstance.transform.setToTranslation(MathUtils.cos(a) * ring, 0f, MathUtils.sin(a) * ring)
                    .rotate(Vector3.Y, i * 37f);
            scenes.addScene(scene);
            outlined.add(scene);
        }
        for (int i = 0; i < 10; i++) {
            Scene scene = new Scene(byName[3].scene);
            float a = i * MathUtils.PI2 / 10f + 0.15f;
            scene.modelInstance.transform.setToTranslation(MathUtils.cos(a) * 1.6f, 0f, MathUtils.sin(a) * 1.6f);
            scene.animations.loopAll();
            scenes.addScene(scene);
            outlined.add(scene);
        }
        outlineBatch = new ModelBatch(ToonShaders.outlineProvider());
        outlineEnvironment = new Environment();
        profiler = new GLProfiler(Gdx.graphics);
        profiler.enable();
        record(String.format(Locale.ROOT, "loaded %d models in %.0f ms, set up %d scenes in %.0f ms", MODELS.length,
                (loaded - start) / 1e6, outlined.size + 1, (System.nanoTime() - loaded) / 1e6));
    }

    @Override
    protected void begin() {
        if (scenes == null) {
            create();
        }
    }

    @Override
    protected void process(int entity, float delta) {
        // the scene is drawn once per frame in end()
    }

    @Override
    protected void end() {
        float delta = Gdx.graphics.getDeltaTime();
        variantTime += delta;
        if (variant < 0 || variantTime >= VARIANT_SECONDS) {
            report();
            variant = (variant + 1) % VARIANTS.length;
            variantTime = 0f;
            boolean shadows = variant == 0 || variant == 1;
            scenes.environment.remove(sun);
            scenes.environment.remove(plainSun);
            scenes.environment.add(shadows ? sun : plainSun);
        } else if (variantTime > WARM_UP_SECONDS) {
            sumSeconds += delta;
            frames++;
            drawCalls += profiler.getDrawCalls();
        }
        profiler.reset();

        scenes.update(delta);
        scenes.render();
        if (variant == 0 || variant == 2) {
            Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
            outlineBatch.begin(camera);
            for (Scene scene : outlined) {
                outlineBatch.render(scene.modelInstance, outlineEnvironment);
            }
            outlineBatch.end();
        }
    }

    private void report() {
        if (variant >= 0 && frames > 0) {
            float averageMs = sumSeconds * 1000f / frames;
            record(String.format(Locale.ROOT, "RESULT %s: %.1f ms avg (%d fps), %d draw calls", VARIANTS[variant],
                    averageMs, Math.round(1000f / averageMs), drawCalls / frames));
        }
        sumSeconds = 0f;
        frames = 0;
        drawCalls = 0;
    }

    private static void record(String line) {
        LOG.info(line);
        Gdx.files.local(RESULTS_FILE).writeString(line + "\n", true);
    }

    /** Frees the GL resources; called when the scene exits. */
    void dispose() {
        if (scenes == null) {
            return;
        }
        profiler.disable();
        outlineBatch.dispose();
        scenes.dispose();
        sun.dispose();
        for (SceneAsset asset : assets) {
            asset.dispose();
        }
        scenes = null;
    }
}
