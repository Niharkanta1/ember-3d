package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * The environment (F3-072), from {@code renderer.environment()}: which {@code *.env.json} file gives the world its sky,
 * sun, ambient light, fog and colour grading. At most one is shown. Parts a file leaves out take the values of
 * {@link Lighting}, which is never changed. The environment belongs to the renderer, not to a scene: it stays until the
 * next {@code show}.
 *
 * <pre>{@code
 * Level level = new LevelLoader(assets, prefabs).load(world(), "map.yard");
 * context.renderer().environment().show(level.environment());   // in enter, before materials().warmUp(world())
 * context.renderer().environment().show("env.dusk", 4f);        // later: over four seconds
 * }</pre>
 */
@PublicApi
public interface Environments {

    /**
     * Shows an environment at once; null shows none, as before the first one.
     *
     * @param id an asset ID of type {@code environment}
     * @throws IllegalArgumentException if the manifest has no such environment (names those there are)
     * @throws IllegalStateException if its group is not loaded, or, in dev runs, if the file has problems (all of
     *     them); release builds log them and keep what is shown
     */
    void show(String id);

    /**
     * Blends to an environment from what is shown now, also in the middle of another blend. Time is the game's: a
     * paused game holds the blend. Asking again for the one that is shown or on its way changes nothing, so a zone may
     * call this every frame.
     *
     * @param seconds 0 or more; 0 is at once
     */
    void show(String id, float seconds);

    /** The asset ID of the environment that is shown or blended to; null without one. */
    String current();

    /** How far the running blend is, from 0 to 1; 1 when none is running. */
    float progress();

    /**
     * What is drawn now, after blending. The renderer fills it once a frame; what the game writes is drawn in the next
     * frame and then replaced, so write each frame for as long as it should last, for example for lightning.
     */
    EnvironmentValues values();
}
