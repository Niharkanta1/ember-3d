package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Attributes;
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
 * {@code instancedFlag}, and one whose poses come from a picture another (F3-143).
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

    /**
     * The stages for baked poses: in GLSL 3, which gdx-gltf's depth shaders are not written in, with the bones out of
     * {@code ember/poses.glsl}.
     */
    static String[] baked(String vertex, String fragment) {
        String text = vertex;
        for (int i = 0; i < 8; i++) {
            String w = "a_boneWeight" + i;
            String old = "(" + w + ".y) * u_bones[int(" + w + ".x)]";
            if (!text.contains(old)) {
                throw new IllegalStateException("gdx-gltf's depth vertex shader no longer has \"" + old
                        + "\": the shadows of baked models need a new anchor");
            }
            text = text.replace(old, "ember_weighted(" + w + ")");
        }
        String start = "mat4 skinning = mat4(0.0);";
        if (!text.contains(start)) {
            throw new IllegalStateException("gdx-gltf's depth vertex shader no longer has \"" + start + "\"");
        }
        text = text.replace(start, "mat4 skinning = EMBER_FIRST_BONE;");
        String header = "#ifdef GL_ES\nprecision highp float;\nprecision highp int;\n#define HIGH highp\n#else\n"
                + "#define HIGH\n#endif\n#define attribute in\n#define varying out\n#define texture2D texture\n"
                + "#ifdef boneWeight0Flag\n#define EMBER_FIRST_BONE mat4(0.0)\n#else\n#define skinningFlag\n"
                + "#define EMBER_FIRST_BONE ember_bone(0.0)\n#endif\n";
        String in = "#ifdef GL_ES\nprecision highp float;\n#endif\n#define varying in\n#define texture2D texture\n"
                + "out vec4 ember_FragColor;\n#define gl_FragColor ember_FragColor\n";
        return new String[] {header + GlslAssembler.chunk("ember/poses.glsl") + text, in + fragment};
    }

    @Override
    protected Shader createShader(Renderable renderable) {
        PBRCommon.checkVertexAttributes(renderable);
        boolean instanced = renderable.meshPart.mesh.isInstanced();
        String prefix = (instanced ? "#define instancedFlag\n" : "") + DepthShader.createPrefix(renderable, config)
                + morphTargetsPrefix(renderable);
        if (BakedPart.of(renderable) == null) {
            return new Variant(renderable, config, prefix, instanced, false);
        }
        String vertex = config.vertexShader;
        String fragment = config.fragmentShader;
        String[] stages = baked(vertex, fragment);
        config.vertexShader = stages[0];
        config.fragmentShader = stages[1];
        try {
            return new Variant(renderable, config, Glsl.versionPrefix() + "#define emberBakedFlag\n" + prefix, instanced,
                    true);
        } finally {
            config.vertexShader = vertex;
            config.fragmentShader = fragment;
        }
    }

    /** One depth shader, instanced or not. */
    private static final class Variant extends PBRDepthShader {
        private final boolean instanced;
        private final boolean baked;
        private int uPoses;
        private int uPoseFirst;

        Variant(Renderable renderable, DepthShader.Config config, String prefix, boolean instanced, boolean baked) {
            super(renderable, config, prefix);
            this.instanced = instanced;
            this.baked = baked;
        }

        @Override
        public void init() {
            super.init();
            uPoses = program.fetchUniformLocation("u_emberPoses", false);
            uPoseFirst = program.fetchUniformLocation("u_emberPoseFirst", false);
        }

        @Override
        public void render(Renderable renderable, Attributes combinedAttributes) {
            if (baked) {
                BakedPart part = BakedPart.of(renderable);
                program.setUniformi(uPoseFirst, part.firstBone);
                program.setUniformi(uPoses, context.textureBinder.bind(part.clips.texture()));
            }
            super.render(renderable, combinedAttributes);
        }

        @Override
        public boolean canRender(Renderable renderable) {
            return renderable.meshPart.mesh.isInstanced() == instanced
                    && baked == (BakedPart.of(renderable) != null) && super.canRender(renderable);
        }
    }
}
