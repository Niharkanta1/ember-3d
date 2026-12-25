package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * Decals (F3-018), available as {@code renderer.decals()}: bullet holes, scorch marks and other flat marks stuck on
 * walls and floors. Each is a textured quad facing along a surface normal, drawn alpha blended after the opaque
 * models, in one draw call per texture: unlit, or lit with a {@link DecalStyle#material}. A fixed number are kept ({@link #capacity()}); when full, the oldest is
 * replaced. They are cleared when the scene's world changes and are never saved.
 *
 * <pre>{@code
 * DecalStyle scorch = new DecalStyle("texture.scorch").setSize(0.8f).setLifetime(20f, 2f);
 * renderer.decals().spawn(scorch, hitX, hitY, hitZ, normalX, normalY, normalZ, MathUtils.random(360f));
 * }</pre>
 *
 * <p>{@link #spawn} and {@link #despawn} are constant time and allocate nothing.
 */
@PublicApi
public interface Decals {

    /** Decals kept at most when nothing else is set. */
    int DEFAULT_CAPACITY = 256;

    /**
     * Places a decal of {@code style} at a point of a surface, facing along the surface normal (any length but zero),
     * turned by {@code rotation} degrees about the normal. It sits 1 cm off the surface. Returns a handle for
     * {@link #despawn}.
     *
     * @throws IllegalArgumentException for a null style or texture, a zero normal or a size that is not positive
     */
    int spawn(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
            float rotation);

    /** Removes the decal; false when it is already gone (faded, replaced, despawned or cleared). */
    boolean despawn(int handle);

    /** Removes every decal. */
    void clear();

    /** Decals alive now. */
    int count();

    /** Decals kept at most. */
    int capacity();

    /**
     * Sets how many decals are kept; the oldest are dropped when it is smaller than {@link #count()}, and handles
     * from before no longer work. Reallocates: call it at load time.
     *
     * @throws IllegalArgumentException when {@code capacity} is below 1
     */
    void setCapacity(int capacity);
}
