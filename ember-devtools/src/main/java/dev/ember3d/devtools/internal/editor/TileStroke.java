package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * What one stroke of the tile builder paints (F3-110), and where the pointer meets the tiles. No ImGui and no GL.
 *
 * @param group what is painted; null erases
 * @param walls whether it stands on edges
 * @param piece set by hand by its name, or null for what the rules choose
 * @param turn quarter turns of that piece
 */
record TileStroke(String group, boolean walls, String piece, int turn) {

    enum Tool { BRUSH, LINE, RECTANGLE, ROOM, FILL, PICK, SELECT }

    /** Metres from an edge, as a part of a cell, within which a wall brush paints it while it is dragged. */
    private static final float NEAR = 0.3f;

    /**
     * Where the pointer meets a storey.
     *
     * @param fx in cells from the map's corner; {@code x} is its whole part
     * @param side the nearest one of the cell: 0 is +Z, 1 +X, 2 -Z, 3 -X
     * @param wall the painted wall in front of that place, or null
     */
    record Hit(float fx, float fz, int x, int z, int storey, int side, Place wall) {

        Place cell() {
            return new Place(TileState.CELLS, x, z, storey);
        }

        /** The wall that is pointed at, or else the nearest edge. */
        Place edge() {
            return wall != null ? wall : TileShapes.edge(cell(), side);
        }

        int cornerX() {
            return Math.round(fx);
        }

        int cornerZ() {
            return Math.round(fz);
        }

        /** Whether the pointer is so near to the edge that a drag means it. */
        boolean isNearEdge() {
            float x = fx - this.x;
            float z = fz - this.z;
            return (side == 0 ? 1f - z : side == 1 ? 1f - x : side == 2 ? z : x) < NEAR;
        }
    }

    /**
     * Meets the floor of a storey and the walls on it.
     *
     * @param ray in the world
     * @param pose the tile map's
     * @return null when the ray misses the storey
     */
    static Hit hit(Ray ray, Matrix4 pose, float cell, float height, int storey, Predicate<Place> isWall) {
        Ray local = new Ray().set(ray).mul(new Matrix4(pose).inv());
        Vector3 o = local.origin;
        Vector3 d = local.direction;
        float floor = storey * height;
        if (Math.abs(d.y) < 1e-4f) {
            return null;
        }
        float end = (floor - o.y) / d.y;
        if (end <= 0f) {
            return null;
        }
        float fx = (o.x + d.x * end) / cell;
        float fz = (o.z + d.z * end) / cell;
        if (Math.abs(fx) > TileState.FAR || Math.abs(fz) > TileState.FAR) {
            return null;
        }
        int x = (int) Math.floor(fx);
        int z = (int) Math.floor(fz);
        float px = fx - x;
        float pz = fz - z;
        float least = Math.min(Math.min(px, 1f - px), Math.min(pz, 1f - pz));
        int side = least == 1f - pz ? 0 : least == 1f - px ? 1 : least == pz ? 2 : 3;
        float start = Math.max(0f, (floor + height - o.y) / d.y);   // through the storey's ceiling
        Place wall = null;
        if (d.y < 0f && start < end) {
            wall = wall(o, d, start, end, cell, storey, isWall);
        }
        return new Hit(fx, fz, x, z, storey, side, wall);
    }

    /** The first wall between two places on the ray. */
    private static Place wall(Vector3 o, Vector3 d, float start, float end, float cell, int storey,
            Predicate<Place> isWall) {
        Place found = null;
        float nearest = end;
        for (int axis = 0; axis < 2; axis++) {
            float from = axis == 0 ? o.x : o.z;
            float way = axis == 0 ? d.x : d.z;
            if (Math.abs(way) < 1e-5f) {
                continue;
            }
            float a = (from + way * start) / cell;
            float b = (from + way * end) / cell;
            for (int line = (int) Math.ceil(Math.min(a, b)); line <= Math.max(a, b); line++) {
                float t = (line * cell - from) / way;
                int other = (int) Math.floor((axis == 0 ? o.z + d.z * t : o.x + d.x * t) / cell);
                Place p = axis == 0 ? new Place(TileState.WALLS_Z, line, other, storey)
                        : new Place(TileState.WALLS_X, other, line, storey);
                if (t < nearest && isWall.test(p)) {
                    nearest = t;
                    found = p;
                }
            }
        }
        return found;
    }

    /** The places of a drag from one hit to another; those of a brush are only the last one's. */
    static List<Place> places(Tool tool, boolean walls, TileState state, Hit from, Hit to) {
        return switch (tool) {
            case BRUSH -> List.of(walls ? to.edge() : to.cell());
            case LINE -> walls ? TileShapes.walls(from.cornerX(), from.cornerZ(), to.cornerX(), to.cornerZ(),
                    from.storey) : TileShapes.line(from.x, from.z, to.x, to.z, from.storey);
            case RECTANGLE, ROOM -> {
                List<Place> cells = TileShapes.rectangle(from.x, from.z, to.x, to.z, from.storey);
                yield walls ? TileShapes.round(cells) : cells;
            }
            case FILL -> {
                List<Place> cells = TileShapes.fill(state, from.cell());
                yield walls ? TileShapes.round(cells) : cells;
            }
            default -> List.of();
        };
    }

    /** The state with these places painted. @param set the tile set, for pieces that open the floor above */
    TileState apply(TileState state, JsonValue set, List<Place> places) {
        TileState.Painter out = state.paint();
        Fixed fixed = piece == null ? null : new Fixed(piece, turn & 3);
        for (Place p : places) {
            out.set(p, group);
            if (group != null) {
                out.fix(p, fixed);
                for (Place above : opening(set, group, piece, p, turn)) {
                    out.set(above, null);
                }
            }
        }
        return out.done();
    }

    /** The state with the rules' choice again at these places. */
    static TileState automatic(TileState state, List<Place> places) {
        TileState.Painter out = state.paint();
        places.forEach(p -> out.fix(p, null));
        return out.done();
    }

    /** The cells of the storey above that stairs lead through; empty for every other piece. */
    static List<Place> opening(JsonValue set, String group, String piece, Place at, int turn) {
        JsonValue its = TileSetDocument.group(set, group);
        if (its == null || at.layer() != TileState.CELLS) {
            return List.of();
        }
        JsonValue stairs = piece != null ? TileSetDocument.piece(its, piece)
                : TileSetDocument.pieces(its).stream().filter(p -> p.getBoolean("opens", false)).findFirst()
                .orElse(null);
        return stairs == null || !stairs.getBoolean("opens", false) ? List.of()
                : footprint(stairs, at.on(at.storey() + 1), piece == null ? 0 : turn);
    }

    /** The cells a piece takes: from its own one towards +X and -Z, turned with it. */
    static List<Place> footprint(JsonValue piece, Place at, int turn) {
        JsonValue size = piece.get("size");
        int across = size == null ? 1 : Math.max(1, Math.round(size.get(0).asFloat()));
        int along = size == null ? 1 : Math.max(1, Math.round(size.get(1).asFloat()));
        JsonValue own = piece.get("turn");
        int quarter = turn + (own != null && own.isNumber() ? Math.round(own.asFloat() / 90f) : 0) & 3;
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < across; i++) {
            for (int k = 0; k < along; k++) {
                int x = quarter == 0 ? i : quarter == 1 ? -k : quarter == 2 ? -i : k;
                int z = quarter == 0 ? -k : quarter == 1 ? -i : quarter == 2 ? k : i;
                out.add(new Place(TileState.CELLS, at.x() + x, at.z() + z, at.storey()));
            }
        }
        return out;
    }
}
