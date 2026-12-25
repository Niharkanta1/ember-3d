package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.core.PublicApi;
import dev.ember3d.render.internal.ParamTable;

/**
 * A shader plus parameter values and render state (F3-011). A material from a {@code material} asset
 * ({@link Materials#get}) is shared by every model that uses it: a change shows on all of them. A material from
 * {@link Materials#create} belongs to the caller, who destroys it. Parameters the material does not set use the
 * shader's defaults. Setting a parameter that is already set does not allocate.
 */
@PublicApi
public final class Material {

    /** How the material's colour combines with what is behind it. */
    public enum Blend { OPAQUE, ALPHA, ADDITIVE, MULTIPLY }

    /** Which faces are not drawn. */
    public enum Cull { BACK, FRONT, NONE }

    private final String id;
    private ShaderFile shader;
    final ParamTable table = new ParamTable();
    private Blend blend = Blend.OPAQUE;
    private Cull cull = Cull.BACK;
    private boolean depthTest = true;
    private boolean depthWrite = true;
    private int queue;
    private boolean occlusion = true;
    private int stateVersion;
    boolean destroyed;

    Material(String id, ShaderFile shader) {
        this.id = id;
        this.shader = shader;
    }

    /** The material asset ID, or null for a material made in code. */
    public String id() {
        return id;
    }

    /** The shader ID. */
    public String shader() {
        return shader.id();
    }

    /** A float, int or bool ({@code 0}/{@code 1}) parameter. Returns this. */
    public Material set(String name, float value) {
        check(name, 1, false);
        table.set(name, 1, false, value, 0f, 0f, 0f);
        return this;
    }

    /** A vec2 parameter. Returns this. */
    public Material set(String name, float x, float y) {
        check(name, 2, false);
        table.set(name, 2, false, x, y, 0f, 0f);
        return this;
    }

    /** A vec3 parameter. Returns this. */
    public Material set(String name, float x, float y, float z) {
        check(name, 3, false);
        table.set(name, 3, false, x, y, z, 0f);
        return this;
    }

    /** A vec4 or colour parameter. Returns this. */
    public Material set(String name, float x, float y, float z, float w) {
        check(name, 4, false);
        table.set(name, 4, false, x, y, z, w);
        return this;
    }

    /** A colour parameter (also fits a vec3). Returns this. */
    public Material set(String name, Color color) {
        check(name, 4, true);
        table.set(name, 4, true, color.r, color.g, color.b, color.a);
        return this;
    }

    /** A texture parameter by asset ID, resolved when drawn. Returns this. */
    public Material setTexture(String name, String textureId) {
        if (textureId == null || textureId.isBlank()) {
            throw new IllegalArgumentException("Texture ID for parameter '" + name + "' must not be blank");
        }
        check(name, 0, false);
        table.setTexture(name, textureId);
        return this;
    }

    /** The first number of a parameter: the material's value, else the shader's default. */
    public float getFloat(String name) {
        int slot = table.find(name);
        if (slot >= 0) {
            return table.value(slot, 0);
        }
        return param(name).value()[0];
    }

    /** A parameter's four numbers as a colour: the material's value, else the shader's default. Returns {@code out}. */
    public Color getColor(String name, Color out) {
        int slot = table.find(name);
        if (slot >= 0) {
            return out.set(table.value(slot, 0), table.value(slot, 1), table.value(slot, 2), table.value(slot, 3));
        }
        float[] v = param(name).value();
        return out.set(v[0], v[1], v[2], v[3]);
    }

    /** A texture parameter's asset ID: the material's value, else the shader's default (may be null). */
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

    /** Whether the material sets this parameter itself (not the shader's default). */
    public boolean has(String name) {
        return table.find(name) >= 0;
    }

    /** How it mixes with what is behind it. Takes effect from the next frame for every model that uses this material, instanced ones too. Returns this. */
    public Material setBlend(Blend blend) {
        alive();
        if (blend == null) {
            throw new IllegalArgumentException("blend must not be null");
        }
        this.blend = blend;
        stateVersion++;
        return this;
    }

    public Blend blend() {
        return blend;
    }

    /** Which faces are left out. Takes effect from the next frame for every model that uses this material, instanced ones too. Returns this. */
    public Material setCull(Cull cull) {
        alive();
        if (cull == null) {
            throw new IllegalArgumentException("cull must not be null");
        }
        this.cull = cull;
        stateVersion++;
        return this;
    }

    public Cull cull() {
        return cull;
    }

    /** Whether nearer things hide it. Takes effect from the next frame for every model that uses this material, instanced ones too. Returns this. */
    public Material setDepthTest(boolean on) {
        alive();
        depthTest = on;
        stateVersion++;
        return this;
    }

    public boolean depthTest() {
        return depthTest;
    }

    /** Whether it hides farther things. Takes effect from the next frame for every model that uses this material, instanced ones too. Returns this. */
    public Material setDepthWrite(boolean on) {
        alive();
        depthWrite = on;
        stateVersion++;
        return this;
    }

    public boolean depthWrite() {
        return depthWrite;
    }

    /**
     * Draw order within opaque or within transparent objects: lower first. Takes effect from the next frame for every
     * model that uses this material, instanced ones too. Returns this.
     */
    public Material setQueue(int queue) {
        alive();
        this.queue = queue;
        stateVersion++;
        return this;
    }

    public int queue() {
        return queue;
    }

    /**
     * Whether corners and gaps get less light from around on it (F3-157, {@link Occlusion}); on at first. Other things
     * are darker beside it all the same. Returns this.
     */
    public Material setOcclusion(boolean on) {
        alive();
        occlusion = on;
        return this;
    }

    public boolean occlusion() {
        return occlusion;
    }

    /** Increases when blend, cull, depth or queue change (the renderer re-applies them). */
    int stateVersion() {
        return stateVersion;
    }

    ShaderFile shaderFile() {
        return shader;
    }

    void setShaderFile(ShaderFile file) {
        this.shader = file;
        stateVersion++;
    }

    @Override
    public String toString() {
        return "Material(" + describe() + ")";
    }

    private String describe() {
        return (id == null ? "made in code" : "'" + id + "'") + ", shader '" + shader.id() + "'";
    }

    private void check(String name, int count, boolean color) {
        alive();
        MaterialParams.checkName(name);
        Param p = shader.param(name);
        if (p == null) {
            throw new IllegalArgumentException("Material " + (id == null ? "(made in code)" : "'" + id + "'")
                    + " (shader '" + shader.id() + "') has no parameter '" + name + "'; parameters: "
                    + shader.paramNames());
        }
        if (!ParamTable.fits(p.type(), count, color)) {
            throw new IllegalArgumentException("parameter '" + name + "' of shader '" + shader.id() + "' is a "
                    + p.type().fileName() + "; " + ParamTable.howToSet(p.type()));
        }
    }

    private Param param(String name) {
        Param p = shader.param(name);
        if (p == null) {
            throw new IllegalArgumentException("Material (" + describe() + ") has no parameter '" + name
                    + "'; parameters: " + shader.paramNames());
        }
        return p;
    }

    private void alive() {
        if (destroyed) {
            throw new IllegalStateException("Material (" + describe() + ") was destroyed");
        }
    }
}
