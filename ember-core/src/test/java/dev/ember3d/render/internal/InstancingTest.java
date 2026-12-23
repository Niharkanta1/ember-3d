package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import dev.ember3d.render.QualityTier;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Instancing without GL (F3-018): the per-instance data the world pass uploads, the shader side the built-in shaders
 * share, and which shaders take part. Drawing runs in {@code demo-shaders} on desktop, the emulator and the phone.
 */
class InstancingTest {

    @Test
    void eachInstanceIsItsWorldMatrixColumnByColumnAndTheArrayGrows() {
        InstancedGroup group = new InstancedGroup("model.bolt", null);
        Matrix4 m = new Matrix4().set(new com.badlogic.gdx.math.Vector3(1f, 2f, 3f),
                new Quaternion().setEulerAngles(90f, 0f, 0f), new com.badlogic.gdx.math.Vector3(2f, 2f, 2f));
        for (int i = 0; i < 40; i++) {
            group.add(m);
        }

        assertThat(group.count).isEqualTo(40);
        assertThat(group.data.length).as("grown from 16 instances in doubling steps").isEqualTo(64 * 20);
        assertThat(group.data[39 * 20 + 12]).as("translation x in column 3, a_i_world[3].x").isEqualTo(1f);
        assertThat(group.data[39 * 20 + 13]).isEqualTo(2f);
        assertThat(group.data[39 * 20 + 14]).isEqualTo(3f);
        // one mat4 attribute: libGDX binds column `unit` at the location plus the unit, and keys locations by unit
        assertThat(InstancedGroup.attributes()).extracting(a -> a.alias).containsExactly("a_i_world", "a_i_world",
                "a_i_world", "a_i_world", "a_i_unit");
        assertThat(InstancedGroup.attributes()).extracting(a -> a.unit).containsExactly(0, 1, 2, 3, 0);
    }

    @Test
    void everyBuiltInMaterialShaderOnTheStandardVertexStageTakesPartInInstancing() {
        MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, false);
        List<String> missing = new ArrayList<>();
        for (String id : MaterialLibrary.BUILT_IN) {
            ShaderEntry entry = library.entry(id);
            if (!entry.file.features().contains("instanced")) {
                missing.add(id);
            }
            assertThat(entry.vertex.text).as(id).contains("#ifdef instancedFlag")
                    .contains("attribute mat4 a_i_world;")
                    .contains("#define EMBER_MODEL_MATRIX (ember_instanceMatrix() * u_worldTrans)");
            assertThat(BuiltInShadersTest.count(entry.vertex.text, "^uniform mat4 u_worldTrans;", true))
                    .as(id + " declares u_worldTrans once in its vertex stage").isEqualTo(1);
        }
        assertThat(missing).as("built-in shaders without the feature \"instanced\"").isEmpty();
        assertThat(library.entry(MaterialLibrary.OUTLINE_SHADER).file.features()).as("outlines skip instanced models")
                .doesNotContain("instanced");
    }

    @Test
    void decalsDrawWithTheUnlitShaderBeforeOtherTransparentMaterials() {
        assertThat(DecalDraw.SHADER).isEqualTo("ember.unlit");
        assertThat(DecalDraw.QUEUE).isNegative();
        assertThat(DecalPool.VERTEX_FLOATS).isEqualTo(3 + 2 + 4);
    }
}
