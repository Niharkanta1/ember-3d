package dev.ember3d.render;

import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * The post effect chain (F3-014), from {@code renderer.postEffects()}: full-screen effects drawn in list order after
 * the world and before the UI. Built-in effects: {@code ember.glow}, {@code ember.pixelate}, {@code ember.grade},
 * {@code ember.vignette}, {@code ember.fade}; a game adds its own as {@code shader} assets with the feature
 * {@code post}.
 *
 * <p>Cost: with no enabled effect the world draws straight to the window and nothing extra exists. With effects, the
 * world draws into a window-sized colour and depth target and each effect is one full-screen draw. The chain belongs to
 * the renderer, not to a scene: {@link #clear()} in {@code Scene.enter} starts fresh.
 *
 * <p>An environment can bring effects of its own (F3-124). They run before these, are not in this list, and nothing
 * here changes them.
 */
@PublicApi
public interface PostEffects {

    /**
     * Adds an effect of a post shader at the end of the chain.
     *
     * @throws IllegalArgumentException for an unknown shader or one that is not a post effect
     */
    PostEffect add(String shaderId);

    /**
     * Adds an effect at {@code index} (0 = first, {@link #size()} = last).
     *
     * @throws IllegalArgumentException for an unknown shader or one that is not a post effect
     * @throws IndexOutOfBoundsException when {@code index} is outside 0 to {@link #size()}
     */
    PostEffect insert(int index, String shaderId);

    /** Removes an effect; returns whether it was in the chain. The effect keeps its values. */
    boolean remove(PostEffect effect);

    /** Removes every effect. */
    void clear();

    /** The number of effects, enabled or not. */
    int size();

    /**
     * The effect at {@code index}.
     *
     * @throws IndexOutOfBoundsException when {@code index} is outside 0 to {@code size() - 1}
     */
    PostEffect get(int index);

    /** The first effect of this shader, or null. */
    PostEffect find(String shaderId);

    /**
     * An effect of a post shader that is in no list and is not drawn: for asking what its shader has (F3-124).
     *
     * @throws IllegalArgumentException for an unknown shader or one that is not a post effect
     */
    PostEffect create(String shaderId);

    /** The IDs of the shaders that are post effects: the engine's own and the loaded {@code shader} assets. */
    List<String> shaders();
}
