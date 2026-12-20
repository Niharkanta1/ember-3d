package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.PlaceRules;
import dev.ember3d.kit.procgen.PlaceSolids;
import dev.ember3d.kit.procgen.Theme;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.scene3d.MapFile;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The map editor's place on sample ground and its Check, without a window (F3-090). */
class PlaceSampleTest {

    static final Themes THEMES = Themes.of(
            theme("forest", "{ 'roughness': 0.7, 'terraceHeight': 2.0, 'waterLevel': -0.5 }"),
            theme("quarry", "{ 'roughness': 0.8, 'terraceHeight': 2.5, 'waterLevel': -1.0 }"),
            theme("ruins", "{ 'roughness': 0.5, 'terraceHeight': 3.0, 'waterLevel': 0.0 }"));
    static final String GATES = "[ { 'side': 'south', 'offset': 16 }, { 'side': 'north', 'offset': 16 } ]";

    /** Boxes from {@code Box.half}, movers from {@code Mover.by}, as a game's solids would read its components. */
    static final PlaceSolids SOLIDS = new PlaceSolids() {
        @Override
        public boolean box(MapFile.MapObject object, Vector3 offset, Vector3 halfExtents) {
            JsonValue half = (JsonValue) object.set().get("Box.half");
            if (half == null) {
                return false;
            }
            offset.setZero();
            halfExtents.set(half.getFloat(0), half.getFloat(1), half.getFloat(2));
            return true;
        }

        @Override
        public boolean moves(MapFile.MapObject object, String[] path, Vector3 by) {
            JsonValue b = (JsonValue) object.set().get("Mover.by");
            path[0] = null;
            if (b != null) {
                by.set(b.getFloat(0), b.getFloat(1), b.getFloat(2));
            }
            return b != null;
        }

        @Override
        public int pointOf(MapFile.MapObject object, String path) {
            return -1;
        }
    };

    private static Theme theme(String id, String json) {
        String colours = ", 'colours': { 'low': '#5f8a3c', 'high': '#8fb35a', 'slope': '#6d6a4a', 'cliff': '#5c5548',"
                + " 'path': '#b49b6c', 'shore': '#a59a72' } }";
        json = json.substring(0, json.lastIndexOf('}')) + colours;
        return Theme.parse(id, new JsonReader().parse(json.replace('\'', '"')), id + ".theme.json");
    }

    /** A map made a place in the editor, with two gates and these objects. */
    private static MapDocument place(String objects) {
        MapDocument document = new MapDocument("map.arena", MapDocument.empty(null));
        JsonValue header = PrefabPanel.with(PlaceSample.newPlace(), "gates",
                new JsonReader().parse(GATES.replace('\'', '"')));
        MapDocument.State state = document.state().withPlace(header);
        for (JsonValue v = new JsonReader().parse(("[" + objects + "]").replace('\'', '"')).child; v != null;
                v = v.next) {
            state = state.with(document.make(v.getString("name"), v));
        }
        return new MapDocument("map.arena", jsonOf(document, state));
    }

    private static JsonValue jsonOf(MapDocument document, MapDocument.State state) {
        return document.json(state.base(), state.environment(), state.items(), state.place());
    }

    private static List<String> check(MapDocument document, long seed, Theme theme) {
        PlaceRules rules = PlaceSample.rules(document.id(), document.json());
        AreaGround ground = AreaGround.of(PlaceSample.rule(rules, seed, THEMES),
                PlaceSample.plan(rules, seed, THEMES, theme));
        return PlaceSample.check(document.id(), document.json(), ground, SOLIDS);
    }

    private static String box(String name, float y, float z, float hx, float hy, float hz, String more) {
        return "{ 'name': '" + name + "', 'position': [16, " + y + ", " + z + "], 'set': { 'Box.half': [" + hx + ", "
                + hy + ", " + hz + "]" + more + " } }";
    }

    @Test
    void aNewPlaceIsWrittenAsVersionTwoAndReadBack() {
        MapDocument document = new MapDocument("map.camp", MapDocument.empty(null));
        JsonValue written = jsonOf(document, document.state().withPlace(PlaceSample.newPlace()));
        assertThat(written.getInt("version")).isEqualTo(2);
        MapDocument again = new MapDocument("map.camp", written);
        assertThat(again.state().place().getString("ground")).isEqualTo("flatten");
        assertThat(again.json().getInt("version")).isEqualTo(2);
        assertThat(PlaceSample.problems("map.camp", again.json())).isEmpty();
        assertThat(document.json().getInt("version")).as("a map that is no place stays version 1").isEqualTo(1);
        assertThat(document.json().has("place")).isFalse();
    }

    @Test
    void aMistakeInTheHeaderIsAProblemOfTheMap() {
        MapDocument document = place("");
        JsonValue wrong = PrefabPanel.with(document.state().place(), "footprint",
                new JsonReader().parse("[200, 32]"));
        JsonValue json = jsonOf(document, document.state().withPlace(wrong));
        assertThat(PlaceSample.problems("map.arena", json)).singleElement().asString().contains("footprint");
    }

    @Test
    void aGoodPlacePassesOnEverySeedAndTheme() {
        MapDocument document = place(box("pillar", 0f, 10f, 1f, 3f, 1f, ""));
        for (Theme theme : THEMES.list()) {
            for (long seed = 1; seed <= 4; seed++) {
                assertThat(check(document, seed, theme)).as(theme.id() + " seed " + seed).isEmpty();
            }
        }
    }

    @Test
    void checkFindsTheThreeFailures() {
        Theme forest = THEMES.get("forest");
        List<String> deck = check(place(box("deck", 3f, 24f, 5f, 0.2f, 3f, "")), 7L, forest);
        assertThat(deck.get(0)).startsWith("floor over floor");
        assertThat(deck).anyMatch(line -> line.contains("lies above"));
        List<String> wall = check(place(box("wall", 0f, 16f, 16f, 6f, 1f, "")), 7L, forest);
        assertThat(wall.get(0)).startsWith("gate unreachable");
        assertThat(wall).anyMatch(line -> line.contains("is not reached on foot"));
        List<String> raft = check(place(box("raft", 0.1f, 8f, 1f, 0.1f, 1f, ", 'Mover.by': [0, 0, 30]")), 7L,
                forest);
        assertThat(raft.get(0)).startsWith("platform outside");
        assertThat(raft).anyMatch(line -> line.contains("reaches outside the footprint"));
    }
}
