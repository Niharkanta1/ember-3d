package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import dev.ember3d.devtools.internal.editor.TileStroke.Hit;
import dev.ember3d.devtools.internal.editor.TileStroke.Tool;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What strokes of the tile builder paint, and where the pointer meets the tiles (F3-110). */
class TileStrokeTest {

    private static final TileState EMPTY = TileState.empty("tileset.test");

    private static Place cell(int x, int z) {
        return new Place(TileState.CELLS, x, z, 0);
    }

    private static Hit at(float fx, float fz) {
        return TileStroke.hit(new Ray(new Vector3(fx * 2f, 10f, fz * 2f), new Vector3(0f, -1f, 0f)), new Matrix4(), 2f,
                3f, 0, p -> false);
    }

    private static List<Place> places(Tool tool, boolean walls, Hit from, Hit to) {
        return TileStroke.places(tool, walls, EMPTY, from, to);
    }

    @Test
    void aLineOfCellsHasNoGaps() {
        List<Place> line = places(Tool.LINE, false, at(0.5f, 0.5f), at(4.5f, -2.5f));

        assertThat(line).startsWith(cell(0, 0)).endsWith(cell(4, -3)).hasSize(8).doesNotHaveDuplicates();
        for (int i = 1; i < line.size(); i++) {
            assertThat(Math.abs(line.get(i).x() - line.get(i - 1).x()) + Math.abs(line.get(i).z()
                    - line.get(i - 1).z())).isEqualTo(1);
        }
        assertThat(places(Tool.LINE, false, at(0.5f, 0.5f), at(0.6f, 0.5f))).containsExactly(cell(0, 0));
    }

    @Test
    void aLineOfWallsGoesFromCornerToCornerAlongTheLongerWay() {
        assertThat(places(Tool.LINE, true, at(3.1f, 0.9f), at(0.1f, 1.8f))).containsExactly(
                new Place(TileState.WALLS_X, 0, 1, 0), new Place(TileState.WALLS_X, 1, 1, 0),
                new Place(TileState.WALLS_X, 2, 1, 0));
        assertThat(places(Tool.LINE, true, at(3.1f, 0.1f), at(3.2f, 1.9f))).containsExactly(
                new Place(TileState.WALLS_Z, 3, 0, 0), new Place(TileState.WALLS_Z, 3, 1, 0));
    }

    @Test
    void aRectangleIsFilledAndItsWallsGoRound() {
        assertThat(places(Tool.RECTANGLE, false, at(2.5f, 1.5f), at(0.5f, 0.5f))).hasSize(6)
                .contains(cell(0, 0), cell(2, 1));
        assertThat(places(Tool.RECTANGLE, true, at(2.5f, 1.5f), at(0.5f, 0.5f))).hasSize(10).contains(
                new Place(TileState.WALLS_X, 0, 0, 0), new Place(TileState.WALLS_X, 2, 2, 0),
                new Place(TileState.WALLS_Z, 0, 1, 0), new Place(TileState.WALLS_Z, 3, 0, 0));
    }

    @Test
    void fillingEndsAtWallsAndOtherTilesAndNeedsAClosedPlace() {
        TileState.Painter room = EMPTY.paint();
        TileShapes.round(TileShapes.rectangle(0, 0, 3, 2, 0)).forEach(p -> room.set(p, "wall"));
        room.set(cell(3, 2), "rock");
        TileState state = room.done();

        assertThat(TileStroke.places(Tool.FILL, false, state, at(1.5f, 1.5f), null)).hasSize(11)
                .doesNotContain(cell(3, 2), cell(4, 0));
        assertThat(TileStroke.places(Tool.FILL, false, state, at(3.5f, 2.5f), null)).containsExactly(cell(3, 2));
        assertThat(TileStroke.places(Tool.FILL, false, state, at(9.5f, 2.5f), null)).isEmpty();
    }

    @Test
    void thePointerMeetsTheNearestSideAndTheWallInFront() {
        assertThat(at(1.5f, 0.9f).edge()).isEqualTo(new Place(TileState.WALLS_X, 1, 1, 0));
        assertThat(at(1.1f, 0.5f).edge()).isEqualTo(new Place(TileState.WALLS_Z, 1, 0, 0));
        assertThat(at(-0.1f, 0.5f).edge()).isEqualTo(new Place(TileState.WALLS_Z, 0, 0, 0));
        assertThat(at(1.5f, 0.5f).isNearEdge()).isFalse();

        // From the front and above; the wall between z 0 and 1 hides the floor behind it.
        Place wall = new Place(TileState.WALLS_X, 0, 1, 0);
        Ray ray = new Ray(new Vector3(1f, 6f, 8f), new Vector3(0f, -0.7f, -0.9f).nor());
        Hit hit = TileStroke.hit(ray, new Matrix4(), 2f, 3f, 0, wall::equals);
        assertThat(hit.wall()).isEqualTo(wall);
        assertThat(hit.cell()).isEqualTo(cell(0, 0));
        assertThat(TileStroke.hit(ray, new Matrix4(), 2f, 1f, 0, wall::equals).wall()).as("a low one hides nothing")
                .isNull();
        assertThat(TileStroke.hit(ray, new Matrix4().setToTranslation(20f, 0f, 0f), 2f, 3f, 0, wall::equals).cell()
                .x()).isEqualTo(-10);
        assertThat(TileStroke.hit(new Ray(new Vector3(0f, 1f, 0f), new Vector3(0f, 1f, 0f)), new Matrix4(), 2f, 3f, 0,
                wall::equals)).isNull();
    }

    @Test
    void paintingAgainstARoomKeepsItsDoor() {
        Place wall = new Place(TileState.WALLS_X, 0, 1, 0);
        TileState door = new TileStroke("wall", true, "door", 2).apply(EMPTY, TileSetDocument.empty(), List.of(wall));
        assertThat(door.fixed(wall)).isEqualTo(new Fixed("door", 2));

        TileState again = door.paint().set(wall, "wall").done();
        assertThat(again).isSameAs(door);
        assertThat(new TileStroke("wall", true, null, 0).apply(door, TileSetDocument.empty(), List.of(wall))
                .fixed(wall)).as("painted on purpose").isNull();
        assertThat(TileStroke.automatic(door, List.of(wall)).group(wall)).isEqualTo("wall");
        assertThat(new TileStroke(null, true, null, 0).apply(door, TileSetDocument.empty(), List.of(wall)).chunks)
                .isEmpty();
    }
}
