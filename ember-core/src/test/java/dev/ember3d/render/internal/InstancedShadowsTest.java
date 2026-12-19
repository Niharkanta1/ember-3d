package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.mgsx.gltf.scene3d.shaders.PBRDepthShaderProvider;
import org.junit.jupiter.api.Test;

/**
 * The shadow pass's side of instanced shadows (F3-080), headless: gdx-gltf's depth vertex stage learns the instance
 * matrix. Drawing runs in demo-ground on desktop, where instanced trees cast shadows.
 */
class InstancedShadowsTest {

    @Test
    void theDepthStageRebuildsItsMatrixFromTheInstanceUnderInstancedFlagOnly() throws java.io.IOException {
        String vertex = EmberDepthShaders.instancing(gltfDepthVertex());

        int anchor = vertex.indexOf(EmberDepthShaders.ANCHOR);
        int block = vertex.indexOf("#ifdef instancedFlag");
        assertThat(anchor).isNotNegative();
        assertThat(block).as("after the uniform, before its uses").isGreaterThan(anchor)
                .isLessThan(vertex.indexOf("u_projViewWorldTrans *"));
        assertThat(vertex).contains("attribute mat4 a_i_world;")
                .contains("#define u_projViewWorldTrans (u_projViewTrans * a_i_world * u_worldTrans)");
        assertThat(BuiltInShadersTest.count(vertex, "^\\s*#\\s*if", true))
                .isEqualTo(BuiltInShadersTest.count(vertex, "^\\s*#\\s*endif", true));
    }

    @Test
    void aDepthStageWithoutTheAnchorIsAnErrorNotASilentShadowlessTree() {
        assertThatThrownBy(() -> EmberDepthShaders.instancing("void main() {}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("need a new anchor");
    }

    /** What {@link PBRDepthShaderProvider#getDefaultVertexShader} reads, without Gdx.files. */
    private static String gltfDepthVertex() throws java.io.IOException {
        try (java.io.InputStream in = PBRDepthShaderProvider.class.getResourceAsStream(
                "/net/mgsx/gltf/shaders/depth.vs.glsl")) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }
}
