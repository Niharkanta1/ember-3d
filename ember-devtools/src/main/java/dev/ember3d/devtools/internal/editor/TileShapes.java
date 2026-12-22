package dev.ember3d.devtools.internal.editor;

import dev.ember3d.devtools.internal.editor.TileState.Place;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The places that a line, a rectangle or a fill of the tile builder takes (F3-110). */
final class TileShapes {

    /** A fill that gets further is not closed in. */
    static final int MOST_FILLED = 10_000;

    private TileShapes() {
    }

    /** The cells from one to another, without gaps between them. */
    static List<Place> line(int x0, int z0, int x1, int z1, int storey) {
        List<Place> out = new ArrayList<>();
        int dx = Math.abs(x1 - x0);
        int dz = Math.abs(z1 - z0);
        int x = x0;
        int z = z0;
        int error = dx - dz;
        while (true) {
            out.add(new Place(TileState.CELLS, x, z, storey));
            if (x == x1 && z == z1) {
                return out;
            }
            if (2 * error > -dz) {   // one step at a time, so that the cells share sides
                error -= dz;
                x += Integer.signum(x1 - x0);
            } else {
                error += dx;
                z += Integer.signum(z1 - z0);
            }
        }
    }

    /** The edges between two corners of cells, along the longer way: walls are straight. */
    static List<Place> walls(int x0, int z0, int x1, int z1, int storey) {
        List<Place> out = new ArrayList<>();
        if (Math.abs(x1 - x0) >= Math.abs(z1 - z0)) {
            for (int x = Math.min(x0, x1); x < Math.max(x0, x1); x++) {
                out.add(new Place(TileState.WALLS_X, x, z0, storey));
            }
        } else {
            for (int z = Math.min(z0, z1); z < Math.max(z0, z1); z++) {
                out.add(new Place(TileState.WALLS_Z, x0, z, storey));
            }
        }
        return out;
    }

    static List<Place> rectangle(int x0, int z0, int x1, int z1, int storey) {
        List<Place> out = new ArrayList<>();
        for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) {
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
                out.add(new Place(TileState.CELLS, x, z, storey));
            }
        }
        return out;
    }

    /** The edges between these cells and all others. */
    static List<Place> round(List<Place> cells) {
        Set<Place> in = Set.copyOf(cells);
        List<Place> out = new ArrayList<>();
        for (Place p : cells) {
            for (int side = 0; side < 4; side++) {
                if (!in.contains(beside(p, side))) {
                    out.add(edge(p, side));
                }
            }
        }
        return out;
    }

    /** The cell beside one: 0 is +Z, 1 +X, 2 -Z and 3 -X, as quarter turns lead. */
    static Place beside(Place p, int side) {
        return new Place(p.layer(), p.x() + (side == 1 ? 1 : side == 3 ? -1 : 0),
                p.z() + (side == 0 ? 1 : side == 2 ? -1 : 0), p.storey());
    }

    /** The edge on a side of a cell. */
    static Place edge(Place p, int side) {
        return new Place(side == 0 || side == 2 ? TileState.WALLS_X : TileState.WALLS_Z, p.x() + (side == 1 ? 1 : 0),
                p.z() + (side == 0 ? 1 : 0), p.storey());
    }

    /**
     * The cells with the same content as this one that can be reached without going through a wall; empty when an
     * empty place is not closed in.
     */
    static List<Place> fill(TileState state, Place from) {
        String group = state.group(from);
        Set<Place> found = new LinkedHashSet<>(List.of(from));
        Deque<Place> open = new ArrayDeque<>(found);
        while (!open.isEmpty()) {
            Place p = open.remove();
            for (int side = 0; side < 4; side++) {
                Place next = beside(p, side);
                if (state.group(edge(p, side)) == null && java.util.Objects.equals(state.group(next), group)
                        && found.add(next)) {
                    open.add(next);
                }
            }
            if (found.size() > MOST_FILLED) {
                return List.of();
            }
        }
        return List.copyOf(found);
    }
}
