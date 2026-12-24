package dev.ember3d.render.internal;

import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.render.Material;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.SkyLight;

/**
 * Lets the renderer create {@link Material}s and read the values of materials and {@link MaterialParams}, whose
 * constructors and tables are not public API. {@code ember.render} installs the hooks when {@code MaterialParams} is
 * first used.
 */
public final class RenderAccess {

    /** Implemented in {@code ember.render}. */
    public interface Hooks {
        /** A material of a shader; {@code id} is null for one made in code. */
        Material newMaterial(String id, ShaderFile shader);

        /** Points a material at a reloaded shader file (hot reload). */
        void setShader(Material material, ShaderFile shader);

        ParamTable table(Material material);

        ParamTable table(MaterialParams params);

        /** Increases when the material's blend, cull, depth or queue change. */
        int stateVersion(Material material);

        /** Marks a material destroyed; later calls on it throw. */
        void destroy(Material material);

        /** A post effect of a post shader (F3-014). */
        PostEffect newPostEffect(ShaderFile shader);

        ParamTable table(PostEffect effect);

        /** The post shader file an effect draws with. */
        ShaderFile shaderFile(PostEffect effect);

        /** Points an effect at a reloaded shader file (hot reload). */
        void setShader(PostEffect effect, ShaderFile shader);

        /** How often {@code SkyLight.refresh} was called (F3-154). */
        int refreshes(SkyLight light);

        /** The written records of a {@link ModelInstances} (F3-080), positioned at 0 and limited to its count. */
        java.nio.ByteBuffer records(ModelInstances instances);
    }

    private static Hooks hooks;

    private RenderAccess() {
    }

    /** Called once by {@code ember.render}. */
    public static void install(Hooks h) {
        hooks = h;
    }

    public static Hooks hooks() {
        if (hooks == null) {
            new MaterialParams();   // its class initialiser installs the hooks
        }
        return hooks;
    }
}
