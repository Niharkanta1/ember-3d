package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.Shader;
import com.badlogic.gdx.graphics.g3d.shaders.DepthShader;
import net.mgsx.gltf.scene3d.shaders.PBRCommon;
import net.mgsx.gltf.scene3d.shaders.PBRDepthShader;
import net.mgsx.gltf.scene3d.shaders.PBRDepthShaderProvider;
import net.mgsx.gltf.scene3d.shaders.PBRShaderProvider;

/**
 * The shadow pass's shaders: gdx-gltf's depth shaders, which can also draw instanced models (F3-080), whose world
 * matrix arrives per instance as {@code a_i_world} (F3-018). An instanced mesh gets its own shader variant under
 * {@code instancedFlag}.
 */
final class EmberDepthShaders extends PBRDepthShaderProvider {

    /** Put into gdx-gltf's depth vertex stage after its matrix uniform; under instancedFlag the matrix is rebuilt. */
    static final String INSTANCING = "\n#ifdef instancedFlag\n"
            + "attribute mat4 a_i_world;\n"
            + "uniform mat4 u_projViewTrans;\n"
            + "uniform mat4 u_worldTrans;\n"
            + "#define u_projViewWorldTrans (u_projViewTrans * a_i_world * u_worldTrans)\n"
            + "#endif\n";
    static final String ANCHOR = "uniform mat4 u_projViewWorldTrans;";

    EmberDepthShaders(int numBones) {
        super(config(numBones));
    }

    private static DepthShader.Config config(int numBones) {
        DepthShader.Config config = PBRShaderProvider.createDefaultDepthConfig();
        config.numBones = numBones;
        config.vertexShader = instancing(config.vertexShader != null ? config.vertexShader
                : PBRDepthShaderProvider.getDefaultVertexShader());
        return config;
    }

    /** gdx-gltf's depth vertex stage with {@link #INSTANCING} after its matrix uniform. */
    static String instancing(String vertex) {
        int at = vertex.indexOf(ANCHOR);
        if (at < 0) {
            throw new IllegalStateException("gdx-gltf's depth vertex shader no longer declares \"" + ANCHOR
                    + "\": instanced shadows need a new anchor");
        }
        at += ANCHOR.length();
        return vertex.substring(0, at) + INSTANCING + vertex.substring(at);
    }

    @Override
    protected Shader createShader(Renderable renderable) {
        PBRCommon.checkVertexAttributes(renderable);
        boolean instanced = renderable.meshPart.mesh.isInstanced();
        String prefix = (instanced ? "#define instancedFlag\n" : "") + DepthShader.createPrefix(renderable, config)
                + morphTargetsPrefix(renderable);
        return new Variant(renderable, config, prefix, instanced);
    }

    /** One depth shader, instanced or not. */
    private static final class Variant extends PBRDepthShader {
        private final boolean instanced;

        Variant(Renderable renderable, DepthShader.Config config, String prefix, boolean instanced) {
            super(renderable, config, prefix);
            this.instanced = instanced;
        }

        @Override
        public boolean canRender(Renderable renderable) {
            return renderable.meshPart.mesh.isInstanced() == instanced && super.canRender(renderable);
        }
    }
}
