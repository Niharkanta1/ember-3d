package dev.ember3d.render;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.List;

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

    /**
     * Lays another environment over what is shown (F3-124), as {@link EnvironmentAreaSystem} does: the parts its file
     * has take the place of those below by the share, the parts it leaves out stay. Later calls lie over earlier ones,
     * eight at most. It lasts until {@link #clearOver}. The first call for an ID reads its file;
     * after that calls make no objects.
     *
     * @param share 0 for none of it to 1 for all of it
     * @throws IllegalArgumentException as {@link #show(String)} does
     */
    void over(String id, float share);

    /** Takes away everything that {@link #over} laid over the shown environment. */
    void clearOver();

    /** The time of day, 0 to 24, of a shown environment that has a {@code "day"} (F3-124); -1 for any other. */
    float hour();

    /** Sets the time of day, 0 to 24. Showing an environment with a {@code "day"} sets its own start. */
    void setHour(float hour);

    /**
     * Uses other content than the file's for an environment, wherever it is drawn, for the editor's unsaved changes
     * (F3-124). It lasts until {@code null}, which brings the file's back.
     *
     * @return the mistakes in its list of post effects, which do not keep the rest from running
     * @throws IllegalArgumentException for an unknown ID or content with other problems (all of them, one a line);
     *     nothing changes then
     */
    List<String> preview(String id, JsonValue content);

    /** Measures from now on what each post effect of the shown environment takes, on desktops only (F3-124). */
    void measure(boolean on);

    /**
     * What an entry of the shown environment's list of post effects takes on the graphics card, in milliseconds,
     * smoothed; -1 while that is not known.
     */
    float milliseconds(int entry);
}
