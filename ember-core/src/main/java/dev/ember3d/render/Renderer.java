package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Rectangle;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * The world renderer (F3-004), available as {@code context.renderer()}. In Phase 0 it owns the world camera and clears
 * the screen every frame; Phase 1 adds models, materials, lights, passes and post-processing behind this interface.
 *
 * <p>Conventions: Y up, metres, degrees (F3-001). Screen sizes are back-buffer pixels with y up, as OpenGL uses them.
 */
@PublicApi
public interface Renderer {

    /**
     * The world camera, owned by the engine. The renderer calls {@code camera.update()} at the start of every
     * {@code RENDER} phase and keeps its aspect ratio equal to the window's, so writing its position or direction is
     * enough to aim it. The pointer rays (F3-002) use it. Phase 1 camera rigs drive it.
     */
    PerspectiveCamera camera();

    /**
     * Draws the world without perspective, as the editor's views from the front, the side and the top do (F3-107).
     * Pointer rays and culling follow. What is behind the camera shows too. Effects that read the scene's depth, such
     * as the shore of water, look wrong in such a view.
     *
     * @param height metres from the lower to the upper edge of the window; 0 or less for perspective, the default
     */
    void setFlatView(float height);

    /**
     * Draws the models of one {@code Model.layer} in front of everything else in the main camera's picture, with a
     * field of view of their own (F3-128): hands and weapons, which never go into walls that way. They have the world's
     * light and shadows, cast none themselves, and are in no other view; for post effects that read the depth
     * they are right at the camera. Outlines and instancing are left out.
     *
     * @param layer 1 to 31; -1 for none, the default
     * @param fieldOfView vertical, in degrees
     */
    void setNearLayer(int layer, float fieldOfView);

    /** The layer of {@link #setNearLayer}, or -1. */
    int nearLayer();

    /** The vertical field of view of the near layer, in degrees. */
    float nearFieldOfView();

    /** The colour the screen is cleared to before the world is drawn, copied into {@code out}. Returns {@code out}. */
    Color getClearColor(Color out);

    /** Sets the clear colour; starts as {@code EngineConfig.backgroundColor}. */
    void setClearColor(float r, float g, float b, float a);

    /** Window width in back-buffer pixels. */
    int screenWidth();

    /** Window height in back-buffer pixels. */
    int screenHeight();

    /**
     * The part of the window clear of notches, cut-outs and rounded corners, in back-buffer pixels with y up; the whole
     * window when the device reports no insets. Returns {@code out}.
     */
    Rectangle getSafeArea(Rectangle out);

    /** The quality tier the game runs with ({@code EngineConfig.qualityTier}). */
    QualityTier qualityTier();

    /**
     * How bright the picture is taken, by itself or as told, and how bright colours end up on the screen (F3-153).
     * An environment file's {@code "exposure"} and {@code "toneMap"} are used in place of these.
     */
    Exposure exposure();

    /**
     * Fog that sun, moon and lamps shine into (F3-166), on {@link QualityTier#SEMIREALISTIC} alone. An environment
     * file's {@code "litFog"} is used in place of it.
     */
    LitFog litFog();

    /**
     * Darker corners and gaps (F3-157), on {@link QualityTier#SEMIREALISTIC} alone. An environment file's
     * {@code "occlusion"} is used in place of it.
     */
    Occlusion occlusion();

    /**
     * Light and reflections from the sky, and the pictures of {@link ReflectionProbe}s (F3-154); on
     * {@link QualityTier#SEMIREALISTIC} alone.
     */
    SkyLight skyLight();

    /**
     * Takes the picture of a {@link ReflectionProbe} now, as the content of a {@code .probe.hdr} file for its
     * {@link ReflectionProbe#picture} (F3-154). For editors: it takes up to 30 ms.
     *
     * @param probe an entity with a {@code Transform} and a {@code ReflectionProbe}
     * @return null when it has no size, and on {@link QualityTier#LOW_POLY}
     */
    byte[] probePicture(World world, int probe);

    /** Materials and shaders (F3-011): asset materials, materials made in code, and shader warm-up. */
    Materials materials();

    /**
     * Scene-wide light settings (F3-013): ambient light, the default sun, the shadow map and fog, read every frame.
     * The lights themselves are components: {@link DirectionalLight}, {@link PointLight}, {@link SpotLight}.
     */
    Lighting lighting();

    /**
     * The environment (F3-072): sky, sun, ambient light, fog and grading from an {@code *.env.json} file, with blends
     * from one to the next. None is shown at start.
     */
    Environments environment();

    /**
     * The post effect chain (F3-014): full-screen effects drawn after the world and before the UI, such as
     * {@code ember.glow}, {@code ember.vignette} or a game's own post shader. Empty at start; with no enabled effect
     * the world draws straight to the window.
     */
    PostEffects postEffects();

    /**
     * Decals (F3-018): flat marks on walls and floors, such as bullet holes and scorch marks, drawn in one draw call
     * per texture and cleared when the scene's world changes.
     */
    Decals decals();

    /**
     * The see-through window (F3-081): keeps a point, usually the player, in sight by opening what stands in front of
     * it. Off at start; materials take part with the parameter {@code seeThrough} set to 1.
     */
    SeeThroughWindow seeThrough();

    /** Darkens parts of the world seen from above (F3-147), such as what nobody sees; off at start. */
    GroundShade groundShade();

    /**
     * The share of the window's width and height the world is drawn at, 0.25 to 1 (F3-052); 1 at start. Below 1 the
     * world is drawn smaller and scaled up smoothly, which saves a GPU limited by its pixels; the UI stays sharp. Not
     * used while {@code ember.pixelate} is on, which sets its own size. The graphics level sets it at the start and
     * whenever it is applied (F3-083).
     */
    float renderScale();

    /**
     * Sets {@link #renderScale()} from the next frame on, in place of the graphics level's, until the next
     * {@link #setGraphicsLevel}: a game with a resolution setting of its own calls this after it.
     *
     * @throws IllegalArgumentException outside 0.25 to 1
     */
    void setRenderScale(float scale);

    /** The graphics level in force (F3-083); {@code EngineConfig.graphicsLevel} or the device's default at start. */
    GraphicsLevel graphicsLevel();

    /**
     * Applies a level's settings from the next frame on: render scale, shadow map and distance, instanced shadows and
     * whether the see-through window may be smooth. Grass, ragdolls and generated areas follow {@link #graphics()}
     * when they are next made. Setting the same level again applies what the game changed in its settings; values out
     * of range are clamped, with a warning in dev runs. A new shadow map size re-creates the map, so do not call it
     * every frame.
     */
    void setGraphicsLevel(GraphicsLevel level);

    /** The live settings of {@link #graphicsLevel()}, for systems that build or spawn by level; see there. */
    GraphicsSettings graphics();

    /**
     * Whether a part of a dark mood is drawn on this device, at this graphics level (F3-167): the game asked for it in
     * {@code EngineConfig.features}, {@link GraphicsSettings#features} leaves it on, and the device can. On
     * {@link QualityTier#SEMIREALISTIC} only {@link GraphicsSettings} may have turned something off.
     */
    boolean has(RenderFeature feature);

    /** Draw calls of the world pass in the last frame, not counting the UI and overlays; 0 in Phase 0. */
    int renderCallsLastFrame();

    /**
     * Models the world pass skipped in the last frame because they were outside the camera's view (F3-036); each
     * instance of an instanced model counts. 0 when culling is off ({@code EngineConfig.viewCulling}).
     */
    int culledLastFrame();

    /**
     * Models and joined meshes on the screen that a wall hid from the main view in the last frame (F3-159): the GPU
     * leaves them out. 0 where it cannot be asked, and while too little is hidden for it to be worth it.
     */
    int hiddenLastFrame();

    /** Models with {@code Model.fixed} that are drawn in joined meshes (F3-159). */
    int joinedLastFrame();

    /**
     * Whether models with {@code Model.fixed} are joined (F3-159); on at start. The editor switches it off while a map is
     * edited, where everything moves.
     */
    void setJoinFixed(boolean on);

    /**
     * The most point and spot lights that shine on one part of the main view in the last frame (F3-156): what a
     * picture with many lamps costs grows with it. 0 on {@link QualityTier#LOW_POLY}.
     */
    int mostLampsLastFrame();

    /**
     * Picking with rays (F3-020): which entity with a {@link Model} a ray (for example {@code input.pointerRay(ray)})
     * hits, and the world boxes of models.
     */
    Picking picking();

    /** The cameras the world is drawn through (F3-123): split screen, monitors in the world, a map in a corner. */
    RenderViews views();

    /** Compiled shader variants alive now (F3-020, dev tools); 0 before the first world is drawn. */
    int shaderVariants();
}
