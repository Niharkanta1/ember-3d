package dev.ember3d.render;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.core.PublicApi;

/**
 * The cameras the world is drawn through (F3-123), available as {@code renderer.views()}: the main one, and those a
 * game adds for split screen, a monitor in the world or a map in a corner. A game that never calls this is drawn as
 * always.
 *
 * <pre>{@code
 * RenderView left = views.main().setScreen(0f, 0f, 0.5f, 1f);              // split screen
 * RenderView right = views.add(cameraTwo).setScreen(0.5f, 0f, 0.5f, 1f);
 * RenderView monitor = views.add(guardCamera).setTexture("texture.monitor", 256, 256).setEvery(2);
 * world.add(screen, new MaterialParams().setTexture("diffuse", "texture.monitor"));
 * }</pre>
 *
 * <p>Animation, lights and the sun's shadow map are worked out once a frame. The shadow map is fitted to the main view
 * (to the first added screen view while the main one is off), so what another view sees far away from there has no
 * shadow. Views stay when the scene changes: a scene removes its own in {@code exit}.
 */
@PublicApi
public interface RenderViews {

    /** The most views there can be, the main one included. */
    int MAX = 8;

    /** The view of {@link Renderer#camera()}: the whole window at start. It cannot be removed, but switched off. */
    RenderView main();

    /**
     * Adds a view, at first over the whole window. <b>Each view draws the world again</b>: its models are culled,
     * sorted and drawn once more, so a view costs about what the main one does for the same number of pixels and
     * models. Screen views are drawn after the main view and over it, in the order they were added.
     *
     * @param camera the game's; the renderer keeps its aspect ratio and calls {@code update()} before drawing
     * @throws IllegalStateException when there are {@link #MAX} already
     */
    RenderView add(PerspectiveCamera camera);

    /** Number of views, the main one included. */
    int size();

    /** A view; 0 is the main one, then the added ones in their order. */
    RenderView get(int index);

    /**
     * The view on the screen under a point in window pixels, y down as {@code input.pointerScreen} gives it: the last
     * one drawn there. Null where there is none.
     */
    RenderView at(float x, float y);

    /** Removes every added view and shows the main one over the whole window. */
    void clear();
}
