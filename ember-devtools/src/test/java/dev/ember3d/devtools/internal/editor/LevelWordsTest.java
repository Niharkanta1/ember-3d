package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.ecs.World;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A module's level word in the map and prefab editor (F3-062), with one made up here: it stands for {@code body}. */
class LevelWordsTest {

    /** Made by the word {@code skin}. */
    public static final class Skin {
        public String kind = "none";
        public final Vector3 size = new Vector3(1f, 1f, 1f);
        public final Vector3 middle = new Vector3();
        public String from;
        public float shine = 0.5f;   // no word sets it
    }

    private static final LevelWord SKIN = new LevelWord() {
        @Override
        public String key() {
            return "skin";
        }

        @Override
        public List<String> values() {
            return List.of("tight", "of-model");
        }

        @Override
        public String apply(World world, int entity, MeshRef mesh, String value) {
            if (mesh.bounds() == null) {
                return "no mesh";
            }
            Skin skin = new Skin();
            skin.kind = value;
            if (value.equals("tight")) {
                mesh.bounds().getDimensions(skin.size);
                mesh.bounds().getCenter(skin.middle);
            } else {
                skin.from = mesh.model();
            }
            world.add(entity, skin);
            return null;
        }
    };

    private final ComponentRegistry registry = new ComponentRegistry().register(Skin.class, Skin::new)
            .registerLevelWord(SKIN);
    private final FitWords fit = new FitWords(registry);

    private static MeshRef mesh(float width) {
        return new MeshRef("model.crate", null,
                new BoundingBox(new Vector3(0f, 0f, 0f), new Vector3(width, 2f, 1.00000012f)));
    }

    @Test
    void aWordGoesBehindTheColliderInAMap() {
        MapDocument.Item wall = new MapDocument.Item(1, new JsonReader().parse(
                "{ \"name\": \"wall\", \"scale\": 2, \"set\": { \"Outline.width\": 4 } }"));

        JsonValue with = wall.with("skin", new JsonValue("tight")).with("collider", new JsonValue("box")).json();

        assertThat(PrefabFiles.inline(with)).isEqualTo("{ \"name\": \"wall\", \"scale\": 2, \"collider\": \"box\", "
                + "\"skin\": \"tight\", \"set\": { \"Outline.width\": 4 } }");
        assertThat(wall.with("skin", new JsonValue("tight")).with("skin", null).json().size).isEqualTo(3);
        assertThat(PrefabFiles.inline(new MapDocument.Item(1, new JsonReader().parse("{ \"name\": \"a\" }"))
                .with("skin", new JsonValue("tight")).json())).isEqualTo("{ \"name\": \"a\", \"skin\": \"tight\" }");
    }

    @Test
    void fittingSetsWhatTheWordSetsAndKeepsTheRest() {
        assertThat(fit.values("Skin")).containsExactly("tight", "of-model");
        assertThat(fit.values("Collider")).isEmpty();

        Map<String, JsonValue> tight = fit.fit("Skin", "tight", mesh(3f), new Vector3(1f, 1f, 1f));
        assertThat(tight).containsOnlyKeys("kind", "size", "middle", "from");
        assertThat(tight.get("from")).as("back to the default").isNull();

        PrefabDocument document = new PrefabDocument("prefab.x", new JsonReader().parse(
                "{\"version\": 1, \"components\": {\"Skin\": {\"shine\": 0.9, \"from\": \"model.old\"}}}"),
                new Schema(registry));
        JsonValue after = document.withValues(document.json(), "Skin", tight);
        assertThat(PrefabFiles.inline(after.get("components").get("Skin"))).isEqualTo(
                "{ \"shine\": 0.9, \"kind\": \"tight\", \"size\": [3, 2, 1], \"middle\": [1.5, 1, 0.5] }");
    }

    @Test
    void fittingIsOneStepOfUndo() {
        PrefabDocument document = new PrefabDocument("prefab.x", new JsonReader().parse(
                "{\"version\": 1, \"components\": {\"Skin\": {\"size\": [9, 9, 9]}}}"), new Schema(registry));
        EditHistory history = new EditHistory(10);
        String before = PrefabFiles.inline(document.json());

        // a size like the default must still replace the old one
        history.run(document.edit(document.withValues(document.json(), "Skin",
                fit.fit("Skin", "of-model", mesh(1f), new Vector3(1f, 1f, 1f))), "Fit"));
        assertThat(document.value("Skin", "size")).isNull();
        assertThat(document.value("Skin", "from").asString()).isEqualTo("model.crate");

        history.undo();
        assertThat(PrefabFiles.inline(document.json())).isEqualTo(before);
        assertThat(history.undo()).isFalse();
    }

    @Test
    void aWordThatRefusesGivesNothing() {
        assertThat(fit.fit("Skin", "tight", MeshRef.NONE, new Vector3(1f, 1f, 1f))).isNull();
    }
}
