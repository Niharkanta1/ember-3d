package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A map's room settings and its sockets on cell edges (F3-059). */
class MapRoomTest {

    private static final float CELL = 12f;
    private static final JsonValue BASE = MapDocumentTest.json(
            "{ \"room\": \"normal\", \"width\": 2, \"depth\": 2, \"weight\": 0.7, \"tags\": \"\" }");

    private final MapDocument map = new MapDocument("map.den", MapDocumentTest.json("""
            { "version": 1, "objects": [
              { "name": "room", "properties": { "room": "normal", "width": 2, "depth": 1, "mood": "dark" } },
              { "name": "door-1", "position": [0.02, 0, 6], "properties": { "socket": "door" } },
              { "name": "door-2", "position": [18, 0, 0], "rotation": [90, 0, 0],
                "properties": { "socket": "door", "width": 2 } },
              { "name": "lamp", "position": [1, 2, 3] }
            ] }"""));

    private MapDocument.Item item(MapDocument.State state, String name) {
        return state.items().stream().filter(i -> i.name().equals(name)).findFirst().orElseThrow();
    }

    private MapDocument.State change(MapDocument.Item changed) {
        return MapRoom.snapped(map.state(), map.state().with(changed), null, CELL);
    }

    @Test
    void theMapsRoomCountsBeforeTheBases() {
        MapRoom own = MapRoom.of(map.state(), BASE);
        assertThat(own.number()).isEqualTo(item(map.state(), "room").number());
        assertThat(own.depth()).isEqualTo(1);
        assertThat(own.weight()).isEqualTo(1f);

        MapDocument.State without = map.state().without(Set.of(own.number()));
        assertThat(MapRoom.of(without, BASE)).isEqualTo(new MapRoom(-1, "normal", 2, 2, 0.7f, ""));
        assertThat(MapRoom.of(without, null)).isNull();
    }

    @Test
    void settingsAreWrittenWithoutDefaultsAndOthersAreKept() {
        JsonValue old = MapDocument.value(item(map.state(), "room").json(), "properties");
        assertThat(PrefabFiles.inline(new MapRoom(-1, "boss", 2, 3, 0.25f, "cave").properties(old))).isEqualTo(
                "{ \"room\": \"boss\", \"width\": 2, \"depth\": 3, \"mood\": \"dark\", \"weight\": 0.25, "
                        + "\"tags\": \"cave\" }");
        assertThat(PrefabFiles.inline(MapRoom.NEW.properties(null)))
                .isEqualTo("{ \"room\": \"normal\", \"width\": 1, \"depth\": 1 }");
        assertThat(PrefabFiles.inline(MapRoom.socket("door", 0f))).isEqualTo("{ \"socket\": \"door\" }");
        assertThat(PrefabFiles.inline(MapRoom.socket("door", 2.5f)))
                .isEqualTo("{ \"socket\": \"door\", \"width\": 2.5 }");
    }

    @Test
    void aMovedSocketGoesToTheNearestEdgeAndPointsOut() {
        MapDocument.State state = change(item(map.state(), "door-1").withNumbers("position", 13f, 0f, -4f));
        assertThat(item(state, "door-1").numbers("position")).containsExactly(12f, 0f, -6f);
        assertThat(item(state, "door-1").numbers("rotation")).containsExactly(180f, 0f, 0f);

        state = change(item(map.state(), "door-1").withNumbers("position", -5f, 0f, 0f));
        assertThat(item(state, "door-1").numbers("position")).containsExactly(-6f, 0f, 0f);
        assertThat(item(state, "door-1").numbers("rotation")).containsExactly(-90f, 0f, 0f);
    }

    @Test
    void onlySocketsThatTheChangeConcernsMove() {
        MapDocument.State state = change(item(map.state(), "lamp").withNumbers("position", 5f, 5f, 5f));
        assertThat(item(state, "lamp").numbers("position")).containsExactly(5f, 5f, 5f);
        assertThat(item(state, "door-1").json()).as("2 cm off, as written").isSameAs(item(map.state(), "door-1").json());

        MapDocument.Item room = item(map.state(), "room");
        state = change(room.with("properties", new MapRoom(-1, "normal", 1, 1, 1f, "").properties(null)));
        assertThat(item(state, "door-1").numbers("position")).containsExactly(0f, 0f, 6f);
        assertThat(item(state, "door-2").numbers("position")).as("the cell it was on is gone")
                .containsExactly(6f, 0f, 0f);

        state = change(room.with("properties", new MapRoom(-1, "normal", 3, 2, 1f, "").properties(null)));
        assertThat(item(state, "door-1").numbers("position")).as("still the +Z side").containsExactly(0f, 0f, 18f);
        assertThat(item(state, "door-2").numbers("position")).as("still the +X side").containsExactly(30f, 0f, 0f);
        assertThat(item(state, "door-2").numbers("rotation")).containsExactly(90f, 0f, 0f);
    }

    @Test
    void withoutASizeOrCellsNothingMoves() {
        MapDocument.Item moved = item(map.state(), "door-1").withNumbers("position", 1f, 0f, 1f);
        MapDocument.State after = map.state().with(moved);
        assertThat(MapRoom.snapped(map.state(), after, null, 0f)).isSameAs(after);
        MapDocument.State broken = after.with(item(after, "room").with("properties",
                new MapRoom(-1, "normal", 0, 1, 1f, "").properties(null)));
        assertThat(MapRoom.snapped(map.state(), broken, null, CELL)).isSameAs(broken);
    }
}
