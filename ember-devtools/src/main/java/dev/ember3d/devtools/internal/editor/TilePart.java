package dev.ember3d.devtools.internal.editor;

import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import java.util.ArrayList;
import java.util.List;

/**
 * A piece of a tile map that was copied (F3-110): what is in a box of cells and storeys, with the walls round it.
 * Places count from its first cell and storey. Never changed.
 *
 * @param width in cells along X
 * @param depth in cells along Z
 */
record TilePart(int width, int depth, int storeys, List<Entry> entries) {

    record Entry(Place place, String group, Fixed fixed) {
    }

    /** A box of cells, its corners included. */
    record Box(int x0, int z0, int storey0, int x1, int z1, int storey1) {

        static Box of(int x0, int z0, int x1, int z1, int storey0, int storey1) {
            return new Box(Math.min(x0, x1), Math.min(z0, z1), Math.min(storey0, storey1), Math.max(x0, x1),
                    Math.max(z0, z1), Math.max(storey0, storey1));
        }

        /** Whether a cell is in it, or an edge at one of its cells. */
        boolean has(Place p) {
            return p.storey() >= storey0 && p.storey() <= storey1 && p.x() >= x0
                    && p.x() <= x1 + (p.layer() == TileState.WALLS_Z ? 1 : 0) && p.z() >= z0
                    && p.z() <= z1 + (p.layer() == TileState.WALLS_X ? 1 : 0);
        }
    }

    static TilePart of(TileState state, Box box) {
        List<Entry> out = new ArrayList<>();
        state.each((p, group, fixed) -> {
            if (box.has(p)) {
                out.add(new Entry(new Place(p.layer(), p.x() - box.x0, p.z() - box.z0, p.storey() - box.storey0),
                        group, fixed));
            }
        });
        return new TilePart(box.x1 - box.x0 + 1, box.z1 - box.z0 + 1, box.storey1 - box.storey0 + 1,
                List.copyOf(out));
    }

    /** Everything in a tile map, such as a stamp; null when it is empty. */
    static TilePart all(TileState state) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE,
            Integer.MIN_VALUE};
        state.each((p, group, fixed) -> {
            b[0] = Math.min(b[0], p.x());
            b[1] = Math.min(b[1], p.z());
            b[2] = Math.min(b[2], p.storey());
            b[3] = Math.max(b[3], p.x() - (p.layer() == TileState.WALLS_Z ? 1 : 0));
            b[4] = Math.max(b[4], p.z() - (p.layer() == TileState.WALLS_X ? 1 : 0));
            b[5] = Math.max(b[5], p.storey());
        });
        return b[5] == Integer.MIN_VALUE ? null : of(state, new Box(b[0], b[1], b[2], Math.max(b[0], b[3]),
                Math.max(b[1], b[4]), b[5]));
    }

    static TileState cleared(TileState state, Box box) {
        TileState.Painter out = state.paint();
        state.each((p, group, fixed) -> {
            if (box.has(p)) {
                out.set(p, null);
            }
        });
        return out.done();
    }

    /** The state with this over it; where this has nothing, what was there stays. */
    TileState over(TileState state, int x, int z, int storey) {
        TileState.Painter out = state.paint();
        for (Entry e : entries) {
            Place to = new Place(e.place.layer(), e.place.x() + x, e.place.z() + z, e.place.storey() + storey);
            out.set(to, e.group).fix(to, e.fixed);
        }
        return out.done();
    }

    /** As a tile map of its own, from cell 0, 0 on. */
    TileState alone(String set) {
        return over(TileState.empty(set), 0, 0, 0);
    }

    /** Turned by a quarter as {@code TileSide}s follow each other: what was at +Z is at +X. */
    TilePart turned() {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) {
            Place p = e.place;
            int last = width - 1;   // so that the first cell is 0 again
            Place to = switch (p.layer()) {
                case TileState.CELLS -> new Place(TileState.CELLS, p.z(), last - p.x(), p.storey());
                case TileState.WALLS_X -> new Place(TileState.WALLS_Z, p.z(), last - p.x(), p.storey());
                default -> new Place(TileState.WALLS_X, p.z(), width - p.x(), p.storey());
            };
            // A wall along Z stands a quarter further than its number says already.
            int turn = p.layer() == TileState.CELLS ? 1 : p.layer() == TileState.WALLS_X ? 0 : 2;
            out.add(new Entry(to, e.group, turned(e.fixed, turn)));
        }
        return new TilePart(depth, width, storeys, List.copyOf(out));
    }

    /** Mirrored along X. Pieces are turned to face the right way; their models stay as they are. */
    TilePart mirrored() {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) {
            Place p = e.place;
            boolean along = p.layer() == TileState.WALLS_Z;
            Place to = new Place(p.layer(), (along ? width : width - 1) - p.x(), p.z(), p.storey());
            out.add(new Entry(to, e.group, e.fixed == null ? null
                    : new Fixed(e.fixed.piece(), -e.fixed.turn() + (along ? 2 : 0) & 3)));
        }
        return new TilePart(width, depth, storeys, List.copyOf(out));
    }

    private static Fixed turned(Fixed fixed, int by) {
        return fixed == null ? null : new Fixed(fixed.piece(), fixed.turn() + by & 3);
    }
}
