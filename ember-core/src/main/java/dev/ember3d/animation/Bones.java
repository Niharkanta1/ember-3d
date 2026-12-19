package dev.ember3d.animation;

import com.badlogic.gdx.math.Matrix4;
import dev.ember3d.core.PublicApi;

/**
 * The bones of one model's skeleton, numbered from 0, for a {@link PoseSource} (F3-089). Poses are matrices in the
 * world, the entity's transform included. A bone set with {@link #setWorld} keeps that pose, and the bones below it
 * follow it; {@link #apply} then works out the skin. Allocates nothing after it is made.
 */
@PublicApi
public interface Bones {

    /** How many there are. */
    int count();

    /** The bone of this name, or -1. */
    int find(String name);

    String name(int bone);

    /** The bone above it, or -1 for a root. */
    int parent(int bone);

    /** Where the bone is in the world, as the model was last posed; returns {@code out}. */
    Matrix4 world(int bone, Matrix4 out);

    /** Puts the bone at {@code pose} in the world. Set a bone after the bones above it in the same frame. */
    void setWorld(int bone, Matrix4 pose);

    /** Works out the bones below those set, and the skin, after the last {@link #setWorld} of a frame. */
    void apply();
}
