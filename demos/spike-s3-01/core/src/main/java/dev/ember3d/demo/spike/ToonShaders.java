package dev.ember3d.demo.spike;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Attributes;
import com.badlogic.gdx.graphics.g3d.Renderable;
import net.mgsx.gltf.scene3d.shaders.PBRShader;
import net.mgsx.gltf.scene3d.shaders.PBRShaderConfig;
import net.mgsx.gltf.scene3d.shaders.PBRShaderProvider;

/**
 * Spike S3-01: cartoon shading and inverted-hull outlines made by patching gdx-gltf's PBR shader source. Every patch
 * fails loudly when its anchor text is missing (a new gdx-gltf version).
 */
final class ToonShaders {

    static final int MAX_BONES = 4;
    static final float OUTLINE_WIDTH = 0.035f;

    private static final String OUTLINE_FRAGMENT = ""
            + "#ifdef GL_ES\nprecision mediump float;\n#endif\n"
            + "#ifdef GLSL3\nout vec4 out_FragColor;\n#else\n#define out_FragColor gl_FragColor\n#endif\n"
            + "void main() { out_FragColor = vec4(0.10, 0.08, 0.12, 1.0); }\n";

    private ToonShaders() {
    }

    /** GLSL 330 core on desktop, 300 es on Android; null (gdx-gltf's default) without GL 3. */
    static String glslVersion() {
        if (Gdx.gl30 == null) {
            return null;
        }
        return Gdx.app.getType() == Application.ApplicationType.Android
                ? "#version 300 es\n#define GLSL3\n"
                : "#version 330\n#define GLSL3\n";
    }

    static PBRShaderConfig baseConfig() {
        PBRShaderConfig config = PBRShaderProvider.createDefaultConfig();
        config.numBones = MAX_BONES;
        config.numDirectionalLights = 1;
        config.numPointLights = 3;
        config.numSpotLights = 0;
        config.glslVersion = glslVersion();
        return config;
    }

    /** The colour pass: banded diffuse, a hard highlight and a stepped shadow. */
    static PBRShaderProvider toonProvider() {
        PBRShaderConfig config = baseConfig();
        String fs = PBRShaderProvider.getDefaultFragmentShader();
        fs = patch(fs, "// Light contribution calculation independent of light type",
                "float toonBands(float x) { return x < 0.15 ? 0.25 : (x < 0.55 ? 0.6 : 1.0); }\n"
                        + "// Light contribution calculation independent of light type");
        fs = patch(fs, "vec3 factor = color * NdotL;", "vec3 factor = color * toonBands(NdotL);");
        fs = patch(fs, "vec3 specContrib = F * G * D / (4.0 * NdotL * NdotV);",
                "vec3 specContrib = F * step(0.6, G * D / (4.0 * NdotL * NdotV));");
        fs = patch(fs, "float shadows = getShadow();", "float shadows = mix(0.35, 1.0, step(0.5, getShadow()));");
        config.fragmentShader = fs;
        config.vertexShader = PBRShaderProvider.getDefaultVertexShader();
        return new PBRShaderProvider(config);
    }

    /** The outline pass: the mesh again, front faces culled, pushed out along its (skinned) normal. */
    static PBRShaderProvider outlineProvider() {
        PBRShaderConfig config = baseConfig();
        String vs = PBRShaderProvider.getDefaultVertexShader();
        vs = patch(vs, "uniform mat4 u_worldTrans;", "uniform mat4 u_worldTrans;\nuniform vec4 u_cameraPosition;");
        vs = patch(vs, "v_position = vec3(pos.xyz) / pos.w;", ""
                + "#ifdef skinningFlag\n"
                + "vec3 o_normal = normalize((u_worldTrans * skinning * vec4(a_normal, 0.0)).xyz);\n"
                + "#else\n"
                + "vec3 o_normal = normalize((u_worldTrans * vec4(a_normal, 0.0)).xyz);\n"
                + "#endif\n"
                + "pos.xyz += o_normal * (" + OUTLINE_WIDTH + " * length(u_cameraPosition.xyz - pos.xyz) / 10.0);\n"
                + "v_position = vec3(pos.xyz) / pos.w;");
        config.vertexShader = vs;
        config.fragmentShader = OUTLINE_FRAGMENT;
        return new PBRShaderProvider(config) {
            @Override
            protected PBRShader createShader(Renderable renderable, PBRShaderConfig shaderConfig, String prefix) {
                return new OutlineShader(renderable, shaderConfig, prefix);
            }
        };
    }

    private static String patch(String source, String anchor, String replacement) {
        if (!source.contains(anchor)) {
            throw new IllegalStateException("gdx-gltf shader anchor not found: " + anchor);
        }
        return source.replace(anchor, replacement);
    }

    /** A PBR shader that culls front faces, so only the pushed-out back faces show around the model. */
    static final class OutlineShader extends PBRShader {

        OutlineShader(Renderable renderable, PBRShaderConfig config, String prefix) {
            super(renderable, config, prefix);
        }

        @Override
        protected void bindMaterial(Attributes attributes) {
            super.bindMaterial(attributes);
            context.setCullFace(GL20.GL_FRONT);
        }
    }
}
