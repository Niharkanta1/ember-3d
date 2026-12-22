package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import org.junit.jupiter.api.Test;

/** Parts of a tile map copied, turned and mirrored (F3-110). */
class TileSelectionTest {

    private static final Place NORTH_DOOR = new Place(TileState.WALLS_X, 5, 5, 0);
    private static final Place EAST_WINDOW = new Place(TileState.WALLS_Z, 8, 6, 0);

    /** A room of 3 x 2 cells from 5, 5 on: a door in the first cell's -Z wall, a window at +X, stairs, an attic. */
    private static TileState room() {
        TileState.Painter out = TileState.empty("s").paint();
        var cells = TileShapes.rectangle(5, 5, 7, 6, 0);
        cells.forEach(p -> out.set(p, "floor"));
        TileShapes.round(cells).forEach(p -> out.set(p, "wall"));
        out.fix(NORTH_DOOR, new Fixed("door", 0)).fix(EAST_WINDOW, new Fixed("window", 0));
        out.fix(new Place(TileState.CELLS, 7, 5, 0), new Fixed("stairs", 1));
        out.set(new Place(TileState.CELLS, 5, 6, 1), "roof");
        return out.done();
    }

    private static final TilePart.Box BOX = new TilePart.Box(5, 5, 0, 7, 6, 1);

    @Test
    void aBoxHoldsItsCellsWithTheWallsRoundThem() {
        TilePart part = TilePart.of(room(), BOX);

        assertThat(part.entries()).hasSize(6 + 10 + 1);
        assertThat(TilePart.cleared(room(), BOX).chunks).isEmpty();
        TileState copy = part.over(room(), 20, 5, 0);
        assertThat(copy.fixed(new Place(TileState.WALLS_X, 20, 5, 0))).isEqualTo(new Fixed("door", 0));
        assertThat(copy.fixed(NORTH_DOOR)).isEqualTo(new Fixed("door", 0));
        assertThat(TilePart.all(copy)).satisfies(all -> assertThat(all.width()).isEqualTo(18));
    }

    @Test
    void aTurnedRoomHasItsDoorAtTheRightSide() {
        TileState turned = TilePart.of(room(), BOX).turned().alone("s");

        // -Z becomes -X: the door is in the wall of the cell at -X and the far end of +Z.
        Place door = new Place(TileState.WALLS_Z, 0, 2, 0);
        assertThat(turned.fixed(door)).isEqualTo(new Fixed("door", 0));
        // +X becomes -Z; along Z a piece stands a quarter further already, so two are added.
        assertThat(turned.fixed(new Place(TileState.WALLS_X, 1, 0, 0))).isEqualTo(new Fixed("window", 2));
        assertThat(turned.fixed(new Place(TileState.CELLS, 0, 0, 0))).isEqualTo(new Fixed("stairs", 2));
        assertThat(turned.group(new Place(TileState.CELLS, 1, 2, 1))).isEqualTo("roof");
        assertThat(turned.group(new Place(TileState.CELLS, 1, 2, 0))).isEqualTo("floor");
        assertThat(turned.cells()).isEqualTo(7);
    }

    @Test
    void fourTurnsAndTwoMirrorsChangeNothing() {
        TilePart part = TilePart.of(room(), BOX);
        TileState as = part.alone("s");

        assertThat(part.turned().turned().turned().turned().alone("s").sameAs(as)).isTrue();
        assertThat(part.turned().alone("s").sameAs(as)).isFalse();
        assertThat(part.mirrored().mirrored().alone("s").sameAs(as)).isTrue();
        assertThat(part.mirrored().alone("s").fixed(new Place(TileState.WALLS_X, 2, 0, 0)))
                .isEqualTo(new Fixed("door", 0));
        assertThat(part.mirrored().alone("s").fixed(new Place(TileState.WALLS_Z, 0, 1, 0)))
                .isEqualTo(new Fixed("window", 2));
    }
}
