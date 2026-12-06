package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;
import dev.ember3d.render.internal.ParamTable;
import dev.ember3d.render.internal.RenderAccess;

/**
 * Per-entity shader parameter values on top of the entity's materials (F3-011), for a hit flash, a dissolve amount
 * or a tint. A component: add it next to {@link Model}. Values are matched to the shader's parameters by name when
 * the entity is drawn; a name the shader does not declare is ignored, and a value of the wrong type fails in dev runs
 * (logged once in release builds). Setting or reading a name that is already set does not allocate.
 *
 * <p>In prefab JSON: {@code "MaterialParams": { "flash": 0, "tint": "#ffffff", "offset": [0, 1] }} (numbers,
 * {@code true}/{@code false}, colours, lists of 2-4 numbers, or texture IDs).
 */
@PublicApi
public final class MaterialParams {

    static {
        RenderAccess.install(new Access());
    }

    final ParamTable table = new ParamTable();

    public MaterialParams() {
    }

    /** A float, int ({@code 3f}) or bool ({@code 0f}/{@code 1f}) parameter. Returns this. */
    public MaterialParams set(String name, float value) {
        table.set(checkName(name), 1, false, value, 0f, 0f, 0f);
        return this;
    }

    /** A vec2 parameter. Returns this. */
    public MaterialParams set(String name, float x, float y) {
        table.set(checkName(name), 2, false, x, y, 0f, 0f);
        return this;
    }

    /** A vec3 parameter. Returns this. */
    public MaterialParams set(String name, float x, float y, float z) {
        table.set(checkName(name), 3, false, x, y, z, 0f);
        return this;
    }

    /** A vec4 or colour parameter. Returns this. */
    public MaterialParams set(String name, float x, float y, float z, float w) {
        table.set(checkName(name), 4, false, x, y, z, w);
        return this;
    }

    /** A colour parameter (also fits a vec3, as r, g, b). Returns this. */
    public MaterialParams set(String name, Color color) {
        table.set(checkName(name), 4, true, color.r, color.g, color.b, color.a);
        return this;
    }

    /** Replaces every value with copies of another's (pools, prefab resets). Returns this. */
    public MaterialParams set(MaterialParams other) {
        table.copyFrom(other.table);
        return this;
    }

    /** A texture parameter by asset ID, resolved when drawn. Returns this. */
    public MaterialParams setTexture(String name, String textureId) {
        if (textureId == null || textureId.isBlank()) {
            throw new IllegalArgumentException("Texture ID for parameter '" + name + "' must not be blank");
        }
        table.setTexture(checkName(name), textureId);
        return this;
    }

    /** The first number of a value; 0 if the name is not set or is a texture. */
    public float getFloat(String name) {
        int slot = table.find(name);
        return slot < 0 ? 0f : table.value(slot, 0);
    }

    /** A value's four numbers as a colour (unset numbers are 0); {@code out} is unchanged if the name is not set. */
    public Color getColor(String name, Color out) {
        int slot = table.find(name);
        if (slot >= 0) {
            out.set(table.value(slot, 0), table.value(slot, 1), table.value(slot, 2), table.value(slot, 3));
        }
        return out;
    }

    /** A texture value's asset ID, or null. */
    public String getTexture(String name) {
        int slot = table.find(name);
        return slot < 0 ? null : table.texture(slot);
    }

    public boolean has(String name) {
        return table.find(name) >= 0;
    }

    /** Number of values set. */
    public int size() {
        return table.size();
    }

    /** Removes a value, so the material's value (or the shader's default) applies again. Returns this. */
    public MaterialParams remove(String name) {
        table.remove(name);
        return this;
    }

    /** Removes every value. Returns this. */
    public MaterialParams clear() {
        table.clear();
        return this;
    }

    static String checkName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Parameter name must not be blank");
        }
        return name;
    }
}
