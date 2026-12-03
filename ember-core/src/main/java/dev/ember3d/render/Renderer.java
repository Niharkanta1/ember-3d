package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Rectangle;
import dev.ember3d.core.PublicApi;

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

    /** Draw calls of the world pass in the last frame, not counting the UI and overlays; 0 in Phase 0. */
    int renderCallsLastFrame();
}
