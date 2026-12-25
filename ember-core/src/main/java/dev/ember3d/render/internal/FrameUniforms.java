package dev.ember3d.render.internal;

/**
 * The built-in uniforms of a frame (F3-011): time, delta, screen size and the camera's near and far planes; and where
 * the scene depth comes from (F3-016).
 */
final class FrameUniforms {

    /** {@code u_time} wraps after an hour, so its float keeps millisecond precision. */
    static final float TIME_WRAP = 3600f;

    float time;
    float delta;
    float screenWidth = 1f;
    float screenHeight = 1f;
    float near = 0.1f;
    float far = 1000f;
    /** The scene depth copy for {@code sceneDepth} shaders (F3-016): returns null when there is none. */
    java.util.function.Supplier<com.badlogic.gdx.graphics.Texture> sceneDepth = () -> null;

    /** Whether there will be one this frame, without making it. */
    java.util.function.BooleanSupplier sceneDepthReady = () -> false;

    /** This frame's fog and shadow extras, the sky, and its pictures' blurred copies (F3-073). */
    ExtrasAttribute extras;
    EnvironmentStage.Look look;
    SkyBlurs blurs;

    /** The renderer's ground shade (F3-147). */
    ShadePicture shade;

    /** Light and reflections from the surroundings (F3-154). */
    Surroundings surroundings;

    /** Shadows of the sun and of lamps on the semirealistic tier (F3-155), or null. */
    ShadowMaps shadows;

    /** The lamps of the view that is drawn, on the same tier (F3-156), or null. */
    LampLists lamps;

    /** Lit fog on the same tier, or null, and the clouds' shadows (F3-166). */
    LitFogCells fog;
    NightSky night;

    /** Darker corners and contact shadows on the same tier, or null (F3-157). */
    OcclusionDraw occlusion;

    /** What walls hide from the main view (F3-159); null while another view is drawn, or where it is not asked. */
    HiddenThings hidden;

    /** This frame's see-through window (F3-081). */
    final WindowFrame window = new WindowFrame();

    void advance(float delta, int width, int height, float near, float far) {
        this.delta = delta;
        time += delta;
        if (time >= TIME_WRAP) {
            time -= TIME_WRAP;
        }
        screenWidth = Math.max(1, width);
        screenHeight = Math.max(1, height);
        this.near = near;
        this.far = far;
    }
}
