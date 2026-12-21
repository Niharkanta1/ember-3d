package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;

/**
 * A floor of 48 x 48 m cut in two by a wall at x 24, with a gap at z 8 to 12 and one far off at z 36 to 40; as an input
 * and tile by tile.
 */
final class TwoGaps implements NavTileSource {

    static final float TILE = 16f;
    static final Vector3 WEST = new Vector3(14f, 0f, 10f);
    static final Vector3 EAST = new Vector3(34f, 0f, 10f);
    /** In the near gap. */
    static final Vector3 GAP = new Vector3(24.5f, 0f, 10f);
    static final BoundingBox DOOR = new BoundingBox(new Vector3(23.5f, 0f, 7f), new Vector3(25.5f, 2f, 13f));

    final NavInput level;
    final NavMeshSettings settings = NavMeshBuilderTest.settings(TILE);
    /** How often each tile was asked for. */
    final IntArray asked = new IntArray();

    TwoGaps() {
        this(floor());
    }

    TwoGaps(NavInput level) {
        this.level = level;
    }

    private static NavInput floor() {
        NavInput in = new NavInput();
        TestLevel.floor(in, 0f, 0f, 0f, 48f, 48f);
        TestLevel.box(in, 24f, 0f, -1f, 25f, 3f, 8f);
        TestLevel.box(in, 24f, 0f, 12f, 25f, 3f, 36f);
        TestLevel.box(in, 24f, 0f, 40f, 25f, 3f, 49f);
        return in;
    }

    static TwoGaps withDoor() {
        TwoGaps level = new TwoGaps();
        level.level.markBox(DOOR, NavAreas.DOOR);
        return level;
    }

    NavMesh build() {
        return new NavMeshBuilder(settings).build(level);
    }

    /** The same from the input of each tile by itself, as obstacles have them built. */
    NavMesh buildByTile() {
        NavMesh mesh = new NavMesh(settings, level.bounds(new BoundingBox()));
        NavMeshBuilder builder = new NavMeshBuilder(settings);
        NavTileData tile = new NavTileData();
        for (int z = 0; z < 4; z++) {
            for (int x = 0; x < 4; x++) {
                NavInput input = new NavInput();
                if (mesh.mayHave(x, z) && tileInput(x, z, input) && builder.buildTile(input, x, z, tile)) {
                    mesh.addTile(tile);
                }
            }
        }
        asked.clear();
        return mesh;
    }

    @Override
    public boolean tileInput(int tileX, int tileZ, NavInput out) {
        asked.add(NavTilesChanged.pack(tileX, tileZ));
        FloatArray v = level.data.vertices;
        IntArray triangles = level.data.triangles;
        float x0 = tileX * TILE - settings.tileMargin();
        float z0 = tileZ * TILE - settings.tileMargin();
        float x1 = (tileX + 1) * TILE + settings.tileMargin();
        float z1 = (tileZ + 1) * TILE + settings.tileMargin();
        float[] corners = new float[9];
        for (int t = 0; t < triangles.size; t += 3) {
            float minX = Float.MAX_VALUE;
            float minZ = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE;
            float maxZ = -Float.MAX_VALUE;
            for (int k = 0; k < 3; k++) {
                int at = triangles.get(t + k) * 3;
                System.arraycopy(v.items, at, corners, k * 3, 3);
                minX = Math.min(minX, v.get(at));
                maxX = Math.max(maxX, v.get(at));
                minZ = Math.min(minZ, v.get(at + 2));
                maxZ = Math.max(maxZ, v.get(at + 2));
            }
            if (maxX >= x0 && minX <= x1 && maxZ >= z0 && minZ <= z1) {
                out.addTriangles(corners, 3, new int[] {0, 1, 2}, 3, level.data.areas.get(t / 3));
            }
        }
        out.data.volumes.addAll(level.data.volumes);
        return out.triangleCount() > 0;
    }

    /** Metres of the way between two points, or -1 when it does not get there. */
    static float way(NavMesh mesh, Vector3 from, Vector3 to) {
        NavMeshPath path = new NavMeshPath();
        if (!new NavQuery(mesh).findPath(from, to, new NavFilter(), path) || path.partial()) {
            return -1f;
        }
        return path.length();
    }

    static boolean on(NavMesh mesh, float x, float y, float z) {
        NavPoint found = new NavPoint();
        return new NavQuery(mesh).nearest(new Vector3(x, y, z), new Vector3(0.05f, 0.6f, 0.05f), new NavFilter(),
                found);
    }
}
