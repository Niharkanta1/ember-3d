package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Attribute;
import com.badlogic.gdx.math.Vector3;

/**
 * Ambient light on faces that look down, less that on faces that look up (F3-072); linear, and negative where the
 * ground is darker. In the environment only while the two differ, because it makes its own shader variants.
 */
final class AmbientBelowAttribute extends Attribute {

    static final String ALIAS = "emberAmbientBelow";
    static final long TYPE = register(ALIAS);

    final Vector3 value = new Vector3();

    AmbientBelowAttribute() {
        super(TYPE);
    }

    @Override
    public Attribute copy() {
        AmbientBelowAttribute copy = new AmbientBelowAttribute();
        copy.value.set(value);
        return copy;
    }

    @Override
    public int compareTo(Attribute other) {
        return Long.compare(type, other.type);
    }
}
