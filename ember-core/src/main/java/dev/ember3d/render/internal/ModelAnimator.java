package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import dev.ember3d.assets.internal.BakedClips;
import dev.ember3d.ecs.World;

/**
 * The world pass's animation hook (F3-026): called for every visible model with clips, also for those out of view.
 * Models posed from their {@code ClipSet} (F3-067) have no controller and the hook poses them; for the others the world
 * pass advances the controllers by the frame's scaled delta after it. {@code ember.animation} implements it; the app installs
 * it ({@link GdxRenderer#setModelAnimator}). libGDX types only.
 */
public interface ModelAnimator {

    /**
     * Before the first {@link #animate} of a frame; {@code delta} is the frame's scaled time, {@code alpha} its place
     * between the last two fixed steps, as for transforms.
     */
    void beginFrame(World world, float delta, float alpha);

    /**
     * One entity and its model instance, with the instance's animation controller or null; {@code seen}: it is in view
     * or casts a shadow, so its pose is needed.
     */
    void animate(int entity, ModelInstance instance, AnimationController controller, boolean seen);

    /** Gives the instance of an entity's model, placed and posed for this frame; null when there is none. */
    interface Poser {
        ModelInstance pose(int entity);
    }

    /**
     * After {@link #beginFrame} and before everything else, lights too: places entities that hang on bones (F3-135).
     * The {@code poser} calls {@link #animate} for the models it is asked for, and they are not animated again.
     */
    default void attach(Poser poser) {
    }

    /** Whether the entity shows baked clips (F3-143) instead of being animated by {@link #animate}. */
    default boolean baked(World world, int entity) {
        return false;
    }

    /** The row of the entity's pose in {@code clips}; {@code advance} once a frame, to move its clip on. */
    default float bakedRow(int entity, BakedClips clips, boolean advance) {
        return 0f;
    }

    /** After the last {@link #animate} of a frame. */
    void endFrame();
}
