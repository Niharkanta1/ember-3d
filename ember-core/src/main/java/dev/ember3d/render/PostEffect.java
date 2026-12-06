package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.core.PublicApi;
import dev.ember3d.render.internal.ParamTable;

/**
 * One effect of the post effect chain (F3-014): a post shader and its own parameter values, from
 * {@link PostEffects#add}. Values the effect does not set use the shader's defaults. Setting a value that is already
 * set does not allocate. Each effect is one full-screen draw ({@code ember.glow}: five, four at a quarter size).
 */
@PublicApi
public final class PostEffect {

    /** Whether the chain runs this effect; a disabled effect costs nothing and keeps its values. */
    public boolean enabled = true;

    private ShaderFile shader;
    final ParamTable table = new ParamTable();

    PostEffect(ShaderFile shader) {
        this.shader = shader;
    }

    /** The post shader's ID. */
    public String shader() {
        return shader.id();
    }

    /** A float, int or bool ({@code 0}/{@code 1}) parameter. Returns this. */
    public PostEffect set(String name, float value) {
        check(name, 1, false);
        table.set(name, 1, false, value, 0f, 0f, 0f);
        return this;
    }

    /** A vec2 parameter. Returns this. */
    public PostEffect set(String name, float x, float y) {
        check(name, 2, false);
        table.set(name, 2, false, x, y, 0f, 0f);
        return this;
    }

    /** A vec3 parameter. Returns this. */
    public PostEffect set(String name, float x, float y, float z) {
        check(name, 3, false);
        table.set(name, 3, false, x, y, z, 0f);
        return this;
    }

    /** A vec4 or colour parameter. Returns this. */
    public PostEffect set(String name, float x, float y, float z, float w) {
        check(name, 4, false);
        table.set(name, 4, false, x, y, z, w);
        return this;
    }

    /** A colour parameter (also fits a vec3). Returns this. */
    public PostEffect set(String name, Color color) {
        check(name, 4, true);
        table.set(name, 4, true, color.r, color.g, color.b, color.a);
        return this;
    }

    /** A texture parameter by asset ID, resolved when drawn. Returns this. */
    public PostEffect setTexture(String name, String textureId) {
        if (textureId == null || textureId.isBlank()) {
            throw new IllegalArgumentException("Texture ID for parameter '" + name + "' must not be blank");
        }
        check(name, 0, false);
        table.setTexture(name, textureId);
        return this;
    }

    /** The first number of a parameter: this effect's value, else the shader's default. */
    public float getFloat(String name) {
        int slot = table.find(name);
        return slot >= 0 ? table.value(slot, 0) : param(name).value()[0];
    }

    /** A parameter's four numbers as a colour: this effect's value, else the shader's default. Returns {@code out}. */
    public Color getColor(String name, Color out) {
        int slot = table.find(name);
        if (slot >= 0) {
            return out.set(table.value(slot, 0), table.value(slot, 1), table.value(slot, 2), table.value(slot, 3));
        }
        float[] v = param(name).value();
        return out.set(v[0], v[1], v[2], v[3]);
    }

    /** A texture parameter's asset ID: this effect's value, else the shader's default (may be null). */
    public String getTexture(String name) {
        int slot = table.find(name);
        return slot >= 0 ? table.texture(slot) : param(name).texture();
    }

    /** The number of parameters its shader declares (F3-020, dev tools). */
    public int paramCount() {
        return shader.params().size();
    }

    /** The name of the shader's parameter at {@code index}, in declaration order. */
    public String paramName(int index) {
        return shader.params().get(index).name();
    }

    /**
     * The type of the shader's parameter at {@code index}, as shader files name it: {@code "float"}, {@code "vec2"},
     * {@code "vec3"}, {@code "vec4"}, {@code "color"}, {@code "int"}, {@code "bool"} or {@code "texture"}. Read any
     * vector with {@code getColor} (four numbers) and a texture with {@code getTexture}.
     */
    public String paramType(int index) {
        return shader.params().get(index).type().fileName();
    }

    /** Whether this effect sets the value itself (not the shader's default). */
    public boolean has(String name) {
        return table.find(name) >= 0;
    }

    ShaderFile shaderFile() {
        return shader;
    }

    void setShaderFile(ShaderFile file) {
        this.shader = file;
    }

    @Override
    public String toString() {
        return "PostEffect('" + shader.id() + "'" + (enabled ? "" : ", disabled") + ")";
    }

    private void check(String name, int count, boolean color) {
        MaterialParams.checkName(name);
        Param p = param(name);
        if (!ParamTable.fits(p.type(), count, color)) {
            throw new IllegalArgumentException("parameter '" + name + "' of post shader '" + shader.id() + "' is a "
                    + p.type().fileName() + "; " + ParamTable.howToSet(p.type()));
        }
    }

    private Param param(String name) {
        Param p = shader.param(name);
        if (p == null) {
            throw new IllegalArgumentException("PostEffect '" + shader.id() + "' has no parameter '" + name
                    + "'; parameters: " + shader.paramNames());
        }
        return p;
    }
}
