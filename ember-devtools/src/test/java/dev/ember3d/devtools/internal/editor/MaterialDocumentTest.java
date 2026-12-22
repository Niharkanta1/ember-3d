package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.MeshData;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A material's file, its changes and what shows it (F3-107). */
class MaterialDocumentTest {

    private static final String BOLT = """
            { "version": 1, "shader": "ember.emissive", "blend": "alpha",
              "params": { "emission": "#ff3d8a", "emissionStrength": 1, "toon": true } }
            """;

    private final MaterialDocument bolt = new MaterialDocument("material.bolt", MapDocumentTest.json(BOLT));

    private void change(JsonValue after) {
        bolt.beginStep("Change");
        bolt.change(after);
        bolt.endStep();
    }

    @Test
    void theTextIsAsAPersonWritesIt() {
        assertThat(MaterialDocument.text(bolt.content())).isEqualTo(BOLT);
        assertThat(MaterialDocument.text(MaterialDocument.empty()))
                .isEqualTo("{ \"version\": 1, \"shader\": \"ember.pbr\" }\n");
    }

    @Test
    void longParametersAreWrappedAndReadBack() {
        JsonValue json = bolt.content();
        for (int i = 0; i < 12; i++) {
            json = MaterialDocument.withParam(json, "parameter" + i, PrefabPanel.array(i, 0.5f, 1f));
        }
        String text = MaterialDocument.text(json);
        assertThat(text.lines()).allMatch(line -> line.length() <= PrefabFiles.WIDTH);
        assertThat(PrefabDocument.same(new JsonReader().parse(text), json)).isTrue();
    }

    @Test
    void valuesAreSetTakenBackAndUndone() {
        change(MaterialDocument.withParam(bolt.content(), "emissionStrength", new JsonValue(2.5)));
        assertThat(bolt.param("emissionStrength").asFloat()).isEqualTo(2.5f);
        change(MaterialDocument.withParam(bolt.content(), "toon", null));
        assertThat(bolt.param("toon")).isNull();
        bolt.history.undo();
        assertThat(bolt.param("toon").asBoolean()).isTrue();
        bolt.history.undo();
        assertThat(MaterialDocument.text(bolt.content())).isEqualTo(BOLT);
        assertThat(bolt.unsaved()).isFalse();
    }

    @Test
    void whatIsNormalIsNotWritten() {
        JsonValue json = MaterialDocument.with(bolt.content(), "blend", new JsonValue("opaque"));
        assertThat(json.has("blend")).isFalse();
        json = MaterialDocument.with(json, "depthWrite", new JsonValue(false));
        assertThat(json.getBoolean("depthWrite")).isFalse();
        json = MaterialDocument.with(json, "depthWrite", new JsonValue(true));
        assertThat(json.has("depthWrite")).isFalse();
        for (String name : List.of("emission", "emissionStrength", "toon")) {
            json = MaterialDocument.withParam(json, name, null);
        }
        assertThat(json.has("params")).isFalse();
    }

    @Test
    void anotherShaderKeepsWhatItKnows() {
        JsonValue json = MaterialDocument.withShader(bolt.content(), "ember.toon", Set.of("emission")::contains);
        assertThat(json.getString("shader")).isEqualTo("ember.toon");
        assertThat(json.get("params").size).isEqualTo(1);
        assertThat(json.getString("blend")).isEqualTo("alpha");
    }

    @Test
    void otherFilesAreRefused() {
        assertThatThrownBy(() -> new MaterialDocument("x", MapDocumentTest.json("{ \"version\": 1 }")))
                .hasMessageContaining("not a material");
    }

    /** Seen from outside every triangle is counter-clockwise, and everything stands on the ground. */
    @Test
    void theBallAndTheCubeAreClosedAndFaceOutwards() {
        for (MeshData mesh : List.of(MaterialEditor.ball(16, 8), MaterialEditor.cube())) {
            mesh.check("test");
            Vector3 middle = new Vector3(0f, 0.5f, 0f);
            for (int i = 0; i < mesh.indexCount; i += 3) {
                Vector3 a = at(mesh, i);
                Vector3 b = at(mesh, i + 1);
                Vector3 c = at(mesh, i + 2);
                Vector3 normal = b.cpy().sub(a).crs(c.cpy().sub(a));
                if (normal.len() > 1e-6f) {
                    assertThat(normal.dot(a.add(b).add(c).scl(1f / 3f).sub(middle))).isPositive();
                }
                assertThat(at(mesh, i).y).isBetween(-1e-6f, 1f + 1e-6f);
            }
        }
    }

    private static Vector3 at(MeshData mesh, int index) {
        int v = mesh.indices[index] * 3;
        return new Vector3(mesh.positions[v], mesh.positions[v + 1], mesh.positions[v + 2]);
    }
}
