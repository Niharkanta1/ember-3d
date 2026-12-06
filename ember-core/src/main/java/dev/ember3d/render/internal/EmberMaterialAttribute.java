package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Attribute;
import dev.ember3d.render.Material;
import dev.ember3d.render.MaterialParams;

/**
 * Marks a model part's material with what Ember3D draws it with (F3-011): the shader, the material (null for the
 * glTF material's own values), the entity's {@link MaterialParams} and the draw queue. The world pass sets it on each
 * model instance's own copy of the glTF materials, and updates the overrides every frame.
 */
final class EmberMaterialAttribute extends Attribute {

    static final String ALIAS = "emberMaterial";
    static final long TYPE = register(ALIAS);

    int entity;
    ShaderEntry entry;
    Material material;
    MaterialParams overrides;
    int queue;
    /** The material's state version last applied to the part (-1: never). */
    int stateVersion = -1;
    /** The model's own lights (F3-013), or null. */
    ModelLights lights;
    /** The model's flash colour (F3-016, {@code Model.flash}), read every draw; null draws no flash. */
    com.badlogic.gdx.graphics.Color flash;

    EmberMaterialAttribute() {
        super(TYPE);
    }

    @Override
    public Attribute copy() {
        EmberMaterialAttribute a = new EmberMaterialAttribute();
        a.entity = entity;
        a.entry = entry;
        a.material = material;
        a.overrides = overrides;
        a.queue = queue;
        a.stateVersion = stateVersion;
        a.lights = lights;
        a.flash = flash;
        return a;
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + (entry == null ? 0 : entry.id.hashCode());
    }

    @Override
    public int compareTo(Attribute o) {
        if (type != o.type) {
            return type < o.type ? -1 : 1;
        }
        EmberMaterialAttribute other = (EmberMaterialAttribute) o;
        if (queue != other.queue) {
            return queue < other.queue ? -1 : 1;
        }
        String a = entry == null ? "" : entry.id;
        String b = other.entry == null ? "" : other.entry.id;
        return a.compareTo(b);
    }
}
