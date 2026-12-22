package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;

/**
 * Quads that face the camera, such as particles (F3-031), drawn by the world pass after the other transparent
 * materials. The source keeps its own state without GL; every frame the world pass calls {@link #update} and then
 * {@link #write}, and draws each group (one texture and one blend mode) in one draw call with {@code ember.unlit}.
 * Engine packages that may use {@code ember.render} implement it; the app hands them to the renderer.
 */
public interface BillboardSource {

    /** Floats per vertex: position (3), texture coordinates (2), colour (4), as {@link DecalPool#VERTEX_FLOATS}. */
    int VERTEX_FLOATS = DecalPool.VERTEX_FLOATS;

    /** A {@link #groupTexture} that is no asset: the engine's picture of a leaf (F3-074). */
    String LEAF = "ember.leaf";

    /** The camera of the coming frame; called before {@link #update}. */
    default void look(Camera camera) {
    }

    /** Advances the quads by {@code delta} seconds (the scaled frame delta). */
    void update(float delta);

    /** Removes every quad; called when the world drawn changes. */
    void clear();

    /** Live quads. */
    int count();

    /** Quads at most; {@link #write}'s output holds {@code capacity() * 4 * VERTEX_FLOATS} floats. */
    int capacity();

    /** Groups so far (they grow, never shrink); each has one texture and one blend mode. */
    int groups();

    /** The manifest ID of group {@code g}'s texture, or null for the built-in soft round dot. */
    String groupTexture(int g);

    /** Whether group {@code g} is added to the colour behind (true) or alpha blended (false). */
    boolean groupAdditive(int g);

    /** Whether group {@code g} repeats its texture to the sides (F3-121). */
    default boolean groupRepeats(int g) {
        return false;
    }

    /** Where to ask for bones from now on (F3-121), as they are posed when {@link #update} is called. */
    default void bones(BoneLookup bones) {
    }

    /** Metres over which group {@code g} fades out in front of what stands behind it (F3-120); 0 for a hard edge. */
    default float groupSoft(int g) {
        return 0f;
    }

    /** The light of the scene in the open, for quads that take it (F3-120); 1 is white and full. */
    default void light(float r, float g, float b) {
    }

    /** Quads of group {@code g} in the last {@link #write}. */
    int groupCount(int g);

    /** The first quad of group {@code g} in the last {@link #write}'s vertices. */
    int groupStart(int g);

    /**
     * Writes every live quad, facing {@code camera}, into {@code out} as 4 vertices each (corners in the order of
     * texture coordinates (0,1), (1,1), (1,0), (0,0)), grouped by group in index order. Returns the quads written.
     */
    int write(float[] out, Camera camera);
}
