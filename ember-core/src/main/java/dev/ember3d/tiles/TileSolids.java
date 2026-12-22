package dev.ember3d.tiles;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.data.SolidParts;
import dev.ember3d.tiles.TileSet.Group;
import dev.ember3d.tiles.TileSet.Kind;
import dev.ember3d.tiles.TileSet.Solid;
import java.util.LinkedHashMap;
import java.util.Map;

/** What is solid of one chunk: boxes joined where they touch, and the triangles of pieces that ask for them. */
final class TileSolids {

    private static final class Parts {
        final FloatArray boxes = new FloatArray();
        final FloatArray vertices = new FloatArray();
        final IntArray indices = new IntArray();

        SolidParts done() {
            return new SolidParts(boxes.toArray(), vertices.toArray(), indices.toArray());
        }
    }

    /** By what they are to a navmesh. */
    final Map<String, SolidParts> byNav = new LinkedHashMap<>();
    /** All of them, for a physics body. */
    final SolidParts all;
    /** Walls and blocks for planar collision: centre x, z, half sizes x, z, and height, from the storey's ground. */
    final FloatArray planar = new FloatArray();

    private final TileSet set;
    private final TileGrid.Chunk chunk;
    private final Map<String, Parts> parts = new LinkedHashMap<>();
    /** What is still to be boxed, by place: the first group that is solid alike; 0 for nothing. */
    private final int[] open = new int[TileGrid.SIZE * TileGrid.SIZE];

    TileSolids(Assets assets, TileSet set, TileGrid.Chunk chunk) {
        this.set = set;
        this.chunk = chunk;
        for (int layer = 0; layer < 3; layer++) {
            mark(assets, layer);
            for (int at = 0; at < open.length; at++) {
                if (open[at] != 0) {
                    join(layer, at);
                }
            }
        }
        Parts whole = new Parts();
        for (Map.Entry<String, Parts> each : parts.entrySet()) {
            Parts p = each.getValue();
            byNav.put(each.getKey(), p.done());
            int first = whole.vertices.size / 3;
            whole.boxes.addAll(p.boxes);
            whole.vertices.addAll(p.vertices);
            for (int i = 0; i < p.indices.size; i++) {
                whole.indices.add(first + p.indices.get(i));
            }
        }
        all = whole.done();
    }

    private Parts parts(Group group) {
        return parts.computeIfAbsent(group.nav, nav -> new Parts());
    }

    private void mark(Assets assets, int layer) {
        Matrix4 pose = new Matrix4();
        for (int at = 0; at < open.length; at++) {
            int number = chunk.layers[layer][at] & 0xff;
            open[at] = 0;
            if (number == 0) {
                continue;
            }
            Group group = set.group(number);
            Solid solid = group.solid;
            int fixed = chunk.fixed == null ? -1 : chunk.fixed.get(layer << 8 | at, -1);
            TileSet.Piece piece = null;
            int turn = 0;
            if (fixed >= 0) {
                piece = group.pieces.get(fixed >> 2);
                solid = piece.solid;
                turn = (fixed & 3) + Math.max(0, piece.turn) + (layer == TileGrid.WALLS_Z ? 1 : 0) & 3;
            } else if (solid == Solid.MESH) {   // whatever the rules choose, solid is the plain piece
                piece = group.of(group.kind == Kind.WALL ? TileSet.Role.STRAIGHT : TileSet.Role.MIDDLE).get(0);
                turn = Math.max(0, piece.turn) + (layer == TileGrid.WALLS_Z ? 1 : 0) & 3;
            }
            if (solid == Solid.BOX) {
                open[at] = group.alike;
            } else if (solid == Solid.MESH) {
                triangles(piece.geometry(assets), pose(set.cell, layer, at & 15, at >> 4, turn, piece.offset, pose),
                        parts(group));
            }
        }
    }

    private static void triangles(ModelGeometry from, Matrix4 pose, Parts to) {
        int first = to.vertices.size / 3;
        Vector3 v = new Vector3();
        for (int i = 0; i < from.vertices.length; i += 3) {
            v.set(from.vertices[i], from.vertices[i + 1], from.vertices[i + 2]).mul(pose);
            to.vertices.add(v.x, v.y, v.z);
        }
        for (int index : from.indices) {
            to.indices.add(first + index);
        }
    }

    /** Where a piece stands in its chunk. {@code layer} 3 is a post. */
    static Matrix4 pose(float cell, int layer, int x, int z, int turn, Vector3 offset, Matrix4 out) {
        float cos = turn == 0 ? 1f : turn == 2 ? -1f : 0f;
        float sin = turn == 1 ? 1f : turn == 3 ? -1f : 0f;
        out.idt();
        out.val[Matrix4.M00] = cos;
        out.val[Matrix4.M02] = sin;
        out.val[Matrix4.M20] = -sin;
        out.val[Matrix4.M22] = cos;
        out.val[Matrix4.M03] = (x + (layer == TileGrid.CELLS || layer == TileGrid.WALLS_X ? 0.5f : 0f)) * cell;
        out.val[Matrix4.M23] = (z + (layer == TileGrid.CELLS || layer == TileGrid.WALLS_Z ? 0.5f : 0f)) * cell;
        return out.translate(offset);
    }

    /** One box from a place on: as far as it goes along, and for cells as many equal rows as there are. */
    private void join(int layer, int at) {
        int alike = open[at];
        int x = at & 15;
        int z = at >> 4;
        int along = 1;
        int rows = 1;
        if (layer == TileGrid.WALLS_Z) {
            while (z + rows < TileGrid.SIZE && open[at + rows * TileGrid.SIZE] == alike) {
                rows++;
            }
        } else {
            while (x + along < TileGrid.SIZE && open[at + along] == alike) {
                along++;
            }
            while (layer == TileGrid.CELLS && z + rows < TileGrid.SIZE
                    && row(at + rows * TileGrid.SIZE, along, alike)) {
                rows++;
            }
        }
        for (int row = 0; row < rows; row++) {
            for (int i = 0; i < along; i++) {
                open[at + row * TileGrid.SIZE + i] = 0;
            }
        }
        Group group = set.group(alike);
        float cell = set.cell;
        float thin = group.thickness / 2f;
        float hx = layer == TileGrid.WALLS_Z ? thin : along * cell / 2f;
        float hz = layer == TileGrid.WALLS_X ? thin : rows * cell / 2f;
        float cx = layer == TileGrid.WALLS_Z ? x * cell : x * cell + hx;
        float cz = layer == TileGrid.WALLS_X ? z * cell : z * cell + hz;
        if (layer == TileGrid.WALLS_X) {   // over the ends, so that corners are closed
            hx += thin;
        } else if (layer == TileGrid.WALLS_Z) {
            hz += thin;
        }
        boolean floor = group.kind == Kind.FLOOR;
        float hy = floor ? thin : group.height / 2f;
        parts(group).boxes.addAll(cx, floor ? -hy : hy, cz, hx, hy, hz);
        if (!floor) {
            planar.addAll(cx, cz, hx, hz, group.height);
        }
    }

    private boolean row(int from, int along, int alike) {
        for (int i = 0; i < along; i++) {
            if (open[from + i] != alike) {
                return false;
            }
        }
        return true;
    }
}
