package dev.ember3d.render;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.core.PublicApi;

/**
 * One camera's picture of the world (F3-123), from {@link RenderViews}: on a part of the screen, or in a texture that
 * materials and the UI use. Setters return the view and take effect with the next frame.
 */
@PublicApi
public interface RenderView {

    /** The camera it is drawn through. */
    PerspectiveCamera camera();

    /**
     * Draws to a part of the screen, in shares of it from 0 to 1, from the lower left corner. A view over less than the
     * whole window is drawn into a picture first, without the window's multisampling.
     *
     * @throws IllegalArgumentException for a part outside the screen or without a size
     */
    RenderView setScreen(float x, float y, float width, float height);

    /**
     * Draws into a texture of this size in pixels. Materials use it by its ID like a texture of the manifest:
     * {@code MaterialParams.setTexture(name, id)}; the UI uses {@link #texture()}. What they show is the picture of the
     * frame before. An object that shows the texture is left out of this view. The added view's own effects and the
     * environment's grading apply; the debug shapes do not show unless switched on.
     *
     * @throws IllegalStateException for the main view
     * @throws IllegalArgumentException for a size outside 1 to 4096, or an ID that another view or the manifest has
     */
    RenderView setTexture(String id, int width, int height);

    /** The texture's ID, or null for a view on the screen. */
    String textureId();

    /** The texture, the right way up for the UI; null for a view on the screen and without a GPU. It is the view's. */
    Texture texture();

    /**
     * Draws a texture view only every {@code frames}-th frame; 1 at start.
     *
     * @throws IllegalStateException for a view on the screen, which has to be drawn in every frame
     */
    RenderView setEvery(int frames);

    /** Its place on the screen in back-buffer pixels, y up; for a texture its size. Returns {@code out}. */
    Rectangle getArea(Rectangle out);

    /** Its part of the screen in shares, as {@link #setScreen} got it. Returns {@code out}. */
    Rectangle getScreen(Rectangle out);

    /** The colour behind the world; {@code renderer.setClearColor} counts until this is called. */
    RenderView setClearColor(float r, float g, float b, float a);

    /** Which models it draws: a bit for each {@link Model#layer}. All at start. */
    RenderView setLayers(int mask);

    int layers();

    /**
     * Off: nothing is drawn, and a texture keeps its last picture. On at start. A texture that is switched on again is
     * drawn in the next frame, whatever {@link #setEvery} says.
     */
    RenderView setEnabled(boolean enabled);

    boolean isEnabled();

    /**
     * Whether the sun's shadows show; on at start. Switch them off for a view far away from the main one, where the
     * shadow map does not reach. The first frame without them compiles shader variants. The main view keeps them on:
     * {@link Lighting#shadows} switches them off for all.
     *
     * @throws IllegalStateException for the main view
     */
    RenderView setShadows(boolean shadows);

    /** How models are drawn; {@link RenderLook#LIT} at start. */
    RenderView setLook(RenderLook look);

    RenderLook look();

    /** Without perspective, as {@link Renderer#setFlatView}: metres from the lower to the upper edge, or 0. */
    RenderView setFlatView(float height);

    /** Whether the debug overlay's shapes show in it; on for the screen, off for a texture. */
    RenderView setDebugShapes(boolean shown);

    /** The view's own effects; none at start. For the main view {@link Renderer#postEffects()}. */
    PostEffects postEffects();

    /**
     * Draws the main view's effects in place of its own, with their values, so that both players of a split screen see
     * the same look. Off at start.
     *
     * @throws IllegalStateException for the main view
     */
    RenderView sharePostEffects(boolean share);

    /**
     * The view's own see-through window (F3-181), off at start; for the main view {@link Renderer#seeThrough()}, which
     * opens in no other.
     */
    SeeThroughWindow seeThrough();

    /**
     * The ray through a point of the view, as of the last frame drawn; see {@link Picking#ray}.
     *
     * @param x window pixels, y down, as {@code input.pointerScreen} gives them; for a texture its pixels
     */
    Ray ray(float x, float y, Ray out);

    /**
     * Takes the view away, with its texture; no material may name that any more.
     *
     * @throws IllegalStateException for the main view
     */
    void remove();
}
