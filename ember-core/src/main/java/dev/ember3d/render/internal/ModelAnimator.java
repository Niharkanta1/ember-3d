package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import dev.ember3d.ecs.World;

/**
 * The world pass's animation hook (F3-026): called for every model drawn this frame, before the instances advance
 * their animation controllers by the frame's scaled delta. {@code ember.animation} implements it; the app installs
 * it ({@link GdxRenderer#setModelAnimator}). libGDX types only.
 */
public interface ModelAnimator {

    /** Before the first {@link #animate} of a frame. */
    void beginFrame(World world);

    /** One drawn entity, its model instance and the instance's animation controller. */
    void animate(int entity, ModelInstance instance, AnimationController controller);

    /** After the last {@link #animate} of a frame. */
    void endFrame();
}
