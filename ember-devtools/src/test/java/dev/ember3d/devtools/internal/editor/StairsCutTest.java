package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Stairs leave the floor above out (F3-110). */
class StairsCutTest {

    private static final JsonValue SET = new JsonReader().parse("""
            { "version": 1, "groups": [ { "name": "floor", "pieces": [ { "model": "m" } ] },
              { "name": "stairs", "pieces": [ { "name": "stairs", "model": "m", "size": [1, 2], "opens": true } ] } ] }
            """);

    private static TileState twoFloors() {
        TileState.Painter out = TileState.empty("s").paint();
        for (int storey = 0; storey < 2; storey++) {
            TileShapes.rectangle(0, 0, 4, 4, storey).forEach(p -> out.set(p, "floor"));
        }
        return out.done();
    }

    @Test
    void theCellsTheStairsLeadThroughAreCutAboveAndTurnWithThem() {
        Place at = new Place(TileState.CELLS, 2, 2, 0);
        int[][] second = {{2, 1}, {1, 2}, {2, 3}, {3, 2}};
        for (int turn = 0; turn < 4; turn++) {
            TileState cut = new TileStroke("stairs", false, "stairs", turn).apply(twoFloors(), SET, List.of(at));

            assertThat(cut.group(at)).isEqualTo("stairs");
            assertThat(cut.group(at.on(1))).isNull();
            Place other = new Place(TileState.CELLS, second[turn][0], second[turn][1], 1);
            assertThat(cut.group(other)).as("turn " + turn).isNull();
            assertThat(cut.group(other.on(0))).as("the floor below stays").isEqualTo("floor");
            assertThat(cut.cells()).isEqualTo(48);
        }
    }

    @Test
    void otherPiecesCutNothing() {
        TileState state = new TileStroke("floor", false, null, 0).apply(twoFloors(), SET,
                List.of(new Place(TileState.CELLS, 2, 2, 0)));
        assertThat(state.cells()).isEqualTo(50);
    }
}
