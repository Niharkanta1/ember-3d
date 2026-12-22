package dev.ember3d.render.internal;

import com.badlogic.gdx.math.Matrix4;

/** Where the bones of the models are that were posed last (F3-121), for what follows them. */
public interface BoneLookup {

    /** Puts a bone's place in the world into {@code out}; false when the entity has no such bone, or no model yet. */
    boolean bone(int entity, String name, Matrix4 out);

    /** The asset of the entity's model, or null when none is drawn for it. */
    String model(int entity);
}
