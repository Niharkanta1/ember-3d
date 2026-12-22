package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import org.junit.jupiter.api.Test;

/** An open tile map: its file, its steps, and what they cost (F3-110). */
class TileMapEditTest {

    private static final String FILE = """
            { "version": 1, "set": "tileset.s", "groups": { "f": "floor", "w": "wall" }, "storeys": [
              { "storey": 0, "x": -2, "z": 3, "cells": ["ff.", "f"], "walls-x": ["ww"], "walls-z": ["w", "w"],
                "fixed": [ { "x": -1, "z": 3, "wall": "x", "piece": "door", "turn": 180 } ] },
              { "storey": 2, "x": 40, "z": 0, "cells": ["f"] } ] }
            """;

    private static TileMapDocument read(String text) {
        return new TileMapDocument("tilemap.t", new JsonReader().parse(text));
    }

    @Test
    void aFileIsReadAndWrittenWithoutALoss() {
        TileMapDocument document = read(FILE);
        TileState state = document.content();

        assertThat(state.cells()).isEqualTo(4);
        assertThat(state.group(new Place(TileState.CELLS, -2, 4, 0))).isEqualTo("floor");
        assertThat(state.fixed(new Place(TileState.WALLS_X, -1, 3, 0))).isEqualTo(new Fixed("door", 2));
        assertThat(state.storeys()).containsExactly(0, 2);
        String text = document.text().get();
        assertThat(read(text).content().sameAs(state)).isTrue();
        assertThat(read(text).text().get()).isEqualTo(text);
        assertThat(text).contains("\"f\": \"floor\"", "\"piece\": \"door\", \"turn\": 180").doesNotContain("\r");
    }

    @Test
    void mapsWithPartsFarApartStaySmall() {
        TileMapDocument document = read(FILE);
        document.show(document.content().paint().set(new Place(TileState.CELLS, 7000, 7000, 0), "floor").done());

        String text = document.text().get();
        assertThat(text.length()).isLessThan(3000);
        assertThat(read(text).content().sameAs(document.content())).isTrue();
    }

    @Test
    void whatCannotBeKeptIsRefused() {
        assertThatThrownBy(() -> read(FILE.replace("\"ff.\"", "\"fq.\""))).hasMessageContaining("'q'");
        assertThatThrownBy(() -> read(FILE.replace("\"x\": -1", "\"x\": 9"))).hasMessageContaining("nothing");
        assertThatThrownBy(() -> read("{ \"version\": 2, \"set\": \"s\", \"storeys\": [] }"))
                .hasMessageContaining("version 1");
    }

    @Test
    void aStrokeIsOneStepAndUndoBringsAllBack() {
        TileMapDocument document = read(FILE);
        TileState before = document.content();
        Place wall = new Place(TileState.WALLS_X, -1, 3, 0);
        document.beginStep("Erase tiles");
        document.change(document.stepStart().paint().set(new Place(TileState.WALLS_X, -2, 3, 0), null).done());
        document.change(document.content().paint().set(wall, null).done());
        document.endStep();

        assertThat(document.content().group(wall)).isNull();
        assertThat(document.content().chunks.values()).as("the other storey is the same one")
                .anySatisfy(c -> assertThat(before.chunks.values()).contains(c));
        document.history.undo();
        assertThat(document.content().sameAs(before)).isTrue();
        assertThat(document.content().fixed(wall)).isEqualTo(new Fixed("door", 2));

        document.beginStep("Nothing");
        document.change(document.stepStart().paint().set(wall, null).set(wall, "wall")
                .fix(wall, new Fixed("door", 2)).done());
        document.endStep();
        assertThat(document.history.undoLabel()).isNull();
    }

    @Test
    void neighboursLeaveAPieceSetByHandAlone() {
        TileMapDocument document = read(FILE);
        Place door = new Place(TileState.WALLS_X, -1, 3, 0);
        TileState now = document.content().paint().set(new Place(TileState.WALLS_X, 0, 3, 0), "wall")
                .set(new Place(TileState.WALLS_X, -2, 3, 0), null).done();
        assertThat(now.fixed(door)).isEqualTo(new Fixed("door", 2));
        assertThat(now.withGroup("wall", "brick").group(door)).isEqualTo("brick");
    }

    @Test
    void aStrokeOnTenThousandCellsTouchesItsChunkOnly() {
        TileState.Painter all = TileState.empty("s").paint();
        TileShapes.rectangle(0, 0, 99, 99, 0).forEach(p -> all.set(p, "floor"));
        TileState large = all.done();
        TileMapDocument document = new TileMapDocument("tilemap.large", TileMapDocument.empty("s"));
        document.show(large);

        TileState changed = large.paint().set(new Place(TileState.CELLS, 50, 50, 0), "grass").done();
        assertThat(changed.ownChunks(large)).isEqualTo(1);
        int[] places = new int[1];
        changed.different(large, p -> places[0]++);
        assertThat(places[0]).isEqualTo(1);
        assertThat(document.edit(large, changed, "Paint").bytes()).isLessThan(3000L);
    }

    @Test
    void aMapListsItsTilesAsObjectsAndWritesThemApart() {
        JsonValue json = MapDocumentTest.json("{ \"version\": 4, \"objects\": [ { \"name\": \"a\" } ], \"tiles\": "
                + "[ { \"map\": \"tilemap.house\" }, { \"name\": \"b\", \"map\": \"tilemap.house\", "
                + "\"position\": [1, 0, 2], \"rotation\": 90, \"later\": true } ] }");
        MapDocument map = new MapDocument("map.m", json);

        assertThat(map.state().items()).extracting(MapDocument.Item::kind).containsExactly("marker", "tiles", "tiles");
        MapDocument.Item b = map.state().items().get(2);
        assertThat(b.numbers("rotation")).containsExactly(90f, 0f, 0f);
        assertThat(PrefabFiles.inline(map.json().get("tiles"))).isEqualTo("[{ \"map\": \"tilemap.house\" }, "
                + "{ \"name\": \"b\", \"map\": \"tilemap.house\", \"position\": [1, 0, 2], \"rotation\": 90, "
                + "\"later\": true }]");
        assertThat(PrefabFiles.inline(new MapDocument("map.m", MapDocumentTest.json(MapFiles.text(map.json()))).json()))
                .isEqualTo(PrefabFiles.inline(map.json()));

        assertThat(b.withNumbers("rotation", 45f, 10f, 5f).numbers("rotation")).containsExactly(45f, 0f, 0f);
        assertThat(b.withNumbers("scale", 2f, 2f, 2f)).isSameAs(b);
        MapTree tree = new MapTree(map.state());
        assertThat(tree.reparented(java.util.List.of(2), 0)).as("the file has no parents for them")
                .isSameAs(map.state());
        assertThat(tree.reparented(java.util.List.of(0), 2)).isSameAs(map.state());
        assertThat(map.state().without(java.util.List.of(1, 2)).items()).hasSize(1);
        map.show(map.state().without(java.util.List.of(1, 2)));
        assertThat(map.json().getInt("version")).as("an older game reads it again").isEqualTo(1);
    }
}
