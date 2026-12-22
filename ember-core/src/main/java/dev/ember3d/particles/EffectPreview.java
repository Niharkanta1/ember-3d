package dev.ember3d.particles;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;

/** For tools that show effects, trails and beams while they are made (F3-122), from {@link Particles#preview}. */
@PublicApi
public interface EffectPreview {

    /**
     * Uses other content than the file's for an effect or a trail, with or without an asset of this name; what plays
     * goes on with it. {@code null} brings the file's back.
     *
     * @param trail whether it is a trail file and no effect
     * @throws IllegalArgumentException for content with problems, one on each line; nothing changes then
     */
    void show(String id, boolean trail, JsonValue content);

    /** How fast all effects, trails and beams go on: 1 as in a game, 0 not at all. */
    void pace(float speed);

    /** Moves everything on by {@code seconds} now, in one step. */
    void advance(float seconds);

    /** Writes the four corners (x, y, z) of each thing that is drawn; how many there are, as far as there is room. */
    int corners(float[] out, Camera camera);

    /** What effects, trails and beams cost in the last frame. */
    Cost cost();

    /** @param millis of the processor, for moving and writing them */
    record Cost(int particles, int trails, int draws, float millis) {
    }
}
