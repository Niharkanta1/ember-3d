package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Attribute;
import dev.ember3d.assets.internal.ShaderFiles;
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
    /** The reflection probe of models drawn together (F3-154); null for the sky, and with {@link #lights}. */
    ProbeChoice probes;
    /** The alpha of its vertex colours has the dark corners that the importer baked (F3-167). */
    boolean corners;
    /** The model's flash colour (F3-016, {@code Model.flash}), read every draw; null draws no flash. */
    com.badlogic.gdx.graphics.Color flash;
    /** {@code Model.tint} (F3-143), read every draw; null for white. */
    com.badlogic.gdx.graphics.Color tint;

    /** The share of a change between {@code DetailLevels} (F3-159, {@code ember/detail_fade.glsl}); 0 for none. */
    float fade;
    /** Whether a wall may hide it (F3-159); null when that is not asked. */
    HiddenThings.Thing thing;

    /** Drawn blended although the material is opaque: a smooth see-through window is on (F3-081). */
    boolean smoothWindow;

    EmberMaterialAttribute() {
        super(TYPE);
    }

    /** Whether the see-through window opens the part (F3-081): the shader can, and {@code seeThrough} is on. */
    boolean seeThrough() {
        if (entry == null || !entry.seesThrough) {
            return false;
        }
        ParamTable table = overrides == null ? null : RenderAccess.hooks().table(overrides);
        int slot = table == null ? -1 : table.find(ShaderFiles.SEE_THROUGH);
        if (slot < 0 && material != null) {
            table = RenderAccess.hooks().table(material);
            slot = table.find(ShaderFiles.SEE_THROUGH);
        }
        return (slot >= 0 ? table.value(slot, 0) : entry.file.param(ShaderFiles.SEE_THROUGH).value()[0]) > 0.5f;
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
        a.probes = probes;
        a.flash = flash;
        a.tint = tint;
        a.smoothWindow = smoothWindow;
        a.fade = fade;
        a.corners = corners;
        a.thing = thing;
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
