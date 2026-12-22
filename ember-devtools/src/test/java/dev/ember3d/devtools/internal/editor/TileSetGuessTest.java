package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A tile set from names and sizes, as packs of models have them (F3-110). */
class TileSetGuessTest {

    private final Map<String, BoundingBox> models = new LinkedHashMap<>();

    private void model(String name, float x0, float y0, float z0, float x1, float y1, float z1) {
        models.put("model." + name, new BoundingBox(new Vector3(x0, y0, z0), new Vector3(x1, y1, z1)));
    }

    private TileSetGuess.Result guess() {
        return TileSetGuess.of(List.copyOf(models.keySet()), models::get);
    }

    private static List<String> of(JsonValue set, String group) {
        return TileSetDocument.pieces(TileSetDocument.group(set, group)).stream().map(PrefabFiles::inline).toList();
    }

    @Test
    void aPackBecomesASet() {
        model("SM_Buildings_Wall_2x3_01", -2f, 0f, -0.1f, 0f, 3f, 0.1f);   // its middle at its end
        model("SM_Buildings_Wall_2x3_01P", -1f, 0f, -0.1f, 1f, 3f, 0.1f);
        model("SM_Buildings_Wall_5x3_01", -5f, 0f, -0.1f, 0f, 3f, 0.1f);
        model("SM_Buildings_WallDoor_2x3_01", -2f, 0f, -0.1f, 0f, 3f, 0.1f);
        model("SM_Buildings_WallWindow_2x3_01", -0.1f, 0f, -1f, 0.1f, 3f, 1f);   // along Z
        model("SM_Buildings_WallCurved_2x2_01", -2f, 0f, -2f, 0f, 2f, 0f);
        model("SM_Buildings_Door_01", 0f, 0f, 0f, 1f, 2f, 0.1f);
        model("SM_Buildings_Floor_2x2_01", -2f, -0.1f, 0f, 0f, 0f, 2f);
        model("SM_Buildings_Floor_5x5_01", -5f, -0.1f, 0f, 0f, 0f, 5f);
        model("SM_Buildings_Column_1x3_01", -0.15f, 0f, -0.15f, 0.15f, 3f, 0.15f);
        model("SM_Buildings_Stairs_1x3_01", -1f, 0f, -3f, 1f, 3f, 1f);
        model("SM_Prop_Barrel_01", -1f, 0f, -1f, 1f, 1f, 1f);

        TileSetGuess.Result found = guess();

        JsonValue set = found.set();
        assertThat(set.getFloat("cell")).isEqualTo(2f);
        assertThat(set.getFloat("storey")).isEqualTo(3f);
        assertThat(TileSetDocument.names(set)).containsExactlyInAnyOrder("wall", "floor", "stairs");
        assertThat(of(set, "wall")).contains(
                "{ \"role\": \"straight\", \"model\": \"model.SM_Buildings_Wall_2x3_01\", \"offset\": [1, 0, 0] }",
                "{ \"name\": \"door\", \"role\": \"door\", \"model\": \"model.SM_Buildings_WallDoor_2x3_01\", "
                        + "\"offset\": [1, 0, 0], \"collider\": \"mesh\" }",
                "{ \"name\": \"window\", \"role\": \"window\", \"model\": \"model.SM_Buildings_WallWindow_2x3_01\", "
                        + "\"turn\": 90, \"collider\": \"mesh\" }",
                "{ \"role\": \"corner\", \"model\": \"model.SM_Buildings_Column_1x3_01\" }").hasSize(7);
        assertThat(of(set, "floor")).containsExactly("{ \"role\": \"middle\", \"model\": "
                + "\"model.SM_Buildings_Floor_2x2_01\", \"offset\": [1, 0, -1] }");
        assertThat(of(set, "stairs")).containsExactly("{ \"name\": \"stairs\", \"role\": \"middle\", \"model\": "
                + "\"model.SM_Buildings_Stairs_1x3_01\", \"opens\": true, \"size\": [1, 2] }");
        assertThat(found.used()).isEqualTo(6);
        assertThat(found.left()).hasSize(6).contains("model.SM_Prop_Barrel_01", "model.SM_Buildings_Wall_2x3_01P");
    }

    @Test
    void aSecondGuessAddsOnlyWhatIsMissing() {
        model("wall", -1f, 0f, -0.1f, 1f, 3f, 0.1f);
        JsonValue once = TileSetDocument.withGuess(TileSetDocument.empty(), guess().set());
        model("wall-red", -1f, 0f, -0.1f, 1f, 3f, 0.1f);
        JsonValue twice = TileSetDocument.withGuess(once, guess().set());

        assertThat(of(twice, "wall")).hasSize(2);
        assertThat(guess().used()).isEqualTo(2);
        assertThat(TileSetGuess.of(List.of(), models::get).used()).isZero();
    }

    @Test
    void theFileKeepsWhatItSaysAndTheTestAreaHasEveryGroup() {
        JsonValue set = new JsonReader().parse("{ \"version\": 1, \"cell\": 2.5, \"later\": [1], \"groups\": [ "
                + "{ \"name\": \"wall\", \"kind\": \"wall\", \"pieces\": [ { \"model\": \"a\" }, { \"name\": \"door\", "
                + "\"role\": \"door\", \"model\": \"b\" } ] }, { \"name\": \"floor\", \"pieces\": [ { \"model\": "
                + "\"c\" } ] } ] }");
        TileSetDocument document = new TileSetDocument("tileset.t", set);

        String text = document.text().get();
        assertThat(PrefabDocument.same(new JsonReader().parse(text), set)).isTrue();
        JsonValue changed = TileSetDocument.withPiece(set, 0, 1, "weight", new JsonValue(3L));
        assertThat(PrefabFiles.inline(changed)).contains("\"weight\": 3");
        assertThat(PrefabFiles.inline(set)).doesNotContain("weight");

        TileState area = TileSetEditor.testArea("tileset.t", set);
        int[] doors = new int[1];
        area.each((place, group, fixed) -> doors[0] += fixed != null && fixed.piece().equals("door") ? 1 : 0);
        assertThat(doors[0]).isEqualTo(1);
        assertThat(area.cells()).isGreaterThan(20);
    }
}
