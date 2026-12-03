package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.Renderer;
import java.util.Objects;

/**
 * The Phase 0 renderer (F3-004): updates the world camera, sets the viewport and clears colour and depth every frame.
 * It also owns the screen-space batch that the UI, transitions, touch controls and the debug panel draw with. Phase 1
 * draws the world between {@link #beginFrame()} and {@link #endFrame()}.
 */
public final class GdxRenderer implements Renderer, Disposable {

    /** Default vertical field of view, in degrees. */
    public static final float FIELD_OF_VIEW = 60f;
    /** Default near plane, in metres. */
    public static final float NEAR = 0.1f;
    /** Default far plane, in metres. */
    public static final float FAR = 1000f;

    private static final Log LOG = Log.get("render");

    private final QualityTier tier;
    private final Color clearColor;
    private final PerspectiveCamera camera;
    private final Batch batch;
    private int screenWidth = 1;
    private int screenHeight = 1;
    private int insetLeft;
    private int insetTop;
    private int insetRight;
    private int insetBottom;

    /**
     * For the engine and tests: a renderer drawing its overlays with {@code batch}. Call {@link #resize} before the
     * first frame.
     */
    public GdxRenderer(QualityTier tier, Color background, Batch batch) {
        this.tier = Objects.requireNonNull(tier, "tier");
        this.clearColor = new Color(Objects.requireNonNull(background, "background"));
        this.batch = Objects.requireNonNull(batch, "batch");
        this.camera = new PerspectiveCamera(FIELD_OF_VIEW, 1f, 1f);
        camera.near = NEAR;
        camera.far = FAR;
        camera.position.set(0f, 5f, -10f);
        camera.lookAt(0f, 0f, 0f);
        camera.update();
    }

    /**
     * The engine's renderer sized to the window, or null without OpenGL (headless backends).
     *
     * @throws IllegalStateException if the context is older than OpenGL 3.3 / OpenGL ES 3.0 (F3-005)
     */
    public static GdxRenderer create(QualityTier tier, Color background) {
        if (Gdx.gl == null) {
            return null;
        }
        checkOpenGl();
        GdxRenderer renderer = new GdxRenderer(tier, background, new SpriteBatch());
        renderer.resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        return renderer;
    }

    /**
     * Logs the GL version, vendor and renderer, and fails when libGDX fell back to OpenGL 2.0 because it could not
     * create a 3.x context (F3-005). Needs {@code Gdx.gl}.
     */
    static void checkOpenGl() {
        GL20 gl = Gdx.gl;
        String version = gl.glGetString(GL20.GL_VERSION);
        String vendor = gl.glGetString(GL20.GL_VENDOR);
        String device = gl.glGetString(GL20.GL_RENDERER);
        if (Gdx.gl30 == null) {
            throw new IllegalStateException("Ember3D needs OpenGL 3.3 (desktop) or OpenGL ES 3.0 (Android); this "
                    + "device offers only OpenGL 2.0 (driver: " + version + ", " + vendor + ", " + device + "). "
                    + "On desktop, call DesktopGraphics.configure(window, config) in the launcher, and update the "
                    + "graphics driver if that does not help.");
        }
        LOG.info("OpenGL " + version + " | " + vendor + " | " + device);
    }

    /** Sets the window size in back-buffer pixels; the camera's aspect ratio follows it. */
    public void resize(int width, int height) {
        screenWidth = Math.max(1, width);
        screenHeight = Math.max(1, height);
        camera.viewportWidth = screenWidth;
        camera.viewportHeight = screenHeight;
        camera.update();
    }

    /** Start of {@code RENDER}: updates the camera, sets the viewport and clears colour and depth. */
    public void beginFrame() {
        camera.update();
        GL20 gl = Gdx.gl;
        gl.glViewport(0, 0, screenWidth, screenHeight);
        gl.glClearColor(clearColor.r, clearColor.g, clearColor.b, clearColor.a);
        gl.glDepthMask(true);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
    }

    /** End of the world pass: restores the whole-window viewport for the UI and overlays. */
    public void endFrame() {
        Gdx.gl.glViewport(0, 0, screenWidth, screenHeight);
    }

    /** The screen-space batch for the UI and overlays; each user begins and ends it with its own projection. */
    public Batch batch() {
        return batch;
    }

    /** Safe-area insets in back-buffer pixels (window edges: left, top, right, bottom). */
    public void setSafeInsets(int left, int top, int right, int bottom) {
        insetLeft = Math.max(0, left);
        insetTop = Math.max(0, top);
        insetRight = Math.max(0, right);
        insetBottom = Math.max(0, bottom);
    }

    @Override
    public PerspectiveCamera camera() {
        return camera;
    }

    @Override
    public Color getClearColor(Color out) {
        return out.set(clearColor);
    }

    @Override
    public void setClearColor(float r, float g, float b, float a) {
        clearColor.set(r, g, b, a);
    }

    @Override
    public int screenWidth() {
        return screenWidth;
    }

    @Override
    public int screenHeight() {
        return screenHeight;
    }

    @Override
    public Rectangle getSafeArea(Rectangle out) {
        return out.set(insetLeft, insetBottom, Math.max(0, screenWidth - insetLeft - insetRight),
                Math.max(0, screenHeight - insetTop - insetBottom));
    }

    @Override
    public QualityTier qualityTier() {
        return tier;
    }

    @Override
    public int renderCallsLastFrame() {
        return 0;   // Phase 0 draws nothing in the world pass
    }

    @Override
    public void dispose() {
        batch.dispose();
    }
}
