package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelNode;

/**
 * The upper sides of a level's nodes with {@code "nav": "walk"}, for feet and for taps (F3-101): the demo has no
 * physics to ask, and the navmesh itself lies a little above or below its floors. Triangles are kept by squares of
 * {@value #CELL} m.
 */
final class LevelFloors implements FloorCharacters.Floors {

    private static final float CELL = 4f;
    private static final float HALF = 52f;
    private static final int SIDE = (int) (2f * HALF / CELL);
    /** Flatter than this counts as a floor: the slope of 40 degrees, too. */
    private static final float UP = 0.6f;
    /** How finely a ray is followed, metres. */
    private static final float RAY_STEP = 0.1f;

    /** Nine numbers a triangle. */
    private final FloatArray triangles = new FloatArray();
    private final IntArray[] cells = new IntArray[SIDE * SIDE];
    private final FloatArray found = new FloatArray();

    LevelFloors(World world, Level level, Assets assets) {
        for (int i = 0; i < cells.length; i++) {
            cells[i] = new IntArray(8);
        }
        Matrix4 pose = new Matrix4();
        IntArray entities = level.entities();
        for (int i = 0; i < entities.size; i++) {
            LevelNode node = world.get(entities.get(i), LevelNode.class);
            if (node.properties.replace(" ", "").contains("\"nav\":\"walk\"")) {
                add(ModelGeometry.read(assets, node.level, node.node),
                        world.transforms().getWorldMatrix(entities.get(i), pose));
            }
        }
    }

    private void add(ModelGeometry mesh, Matrix4 pose) {
        Vector3[] p = {new Vector3(), new Vector3(), new Vector3()};
        Vector3 side = new Vector3();
        for (int t = 0; t < mesh.indices.length; t += 3) {
            for (int k = 0; k < 3; k++) {
                int v = mesh.indices[t + k] * 3;
                p[k].set(mesh.vertices[v], mesh.vertices[v + 1], mesh.vertices[v + 2]).mul(pose);
            }
            Vector3 normal = new Vector3(p[1]).sub(p[0]).crs(side.set(p[2]).sub(p[0])).nor();
            if (normal.y < UP) {
                continue;
            }
            int index = triangles.size;
            for (Vector3 corner : p) {
                triangles.add(corner.x, corner.y, corner.z);
            }
            for (int z = cell(min(p[0].z, p[1].z, p[2].z)); z <= cell(-min(-p[0].z, -p[1].z, -p[2].z)); z++) {
                for (int x = cell(min(p[0].x, p[1].x, p[2].x)); x <= cell(-min(-p[0].x, -p[1].x, -p[2].x)); x++) {
                    cells[z * SIDE + x].add(index);
                }
            }
        }
    }

    private static float min(float a, float b, float c) {
        return Math.min(a, Math.min(b, c));
    }

    private static int cell(float at) {
        return MathUtils.clamp(MathUtils.floor((at + HALF) / CELL), 0, SIDE - 1);
    }

    @Override
    public void at(float x, float z, FloatArray out) {
        IntArray cell = cells[cell(z) * SIDE + cell(x)];
        float[] v = triangles.items;
        for (int i = 0; i < cell.size; i++) {
            int t = cell.get(i);
            float x1 = v[t + 3] - v[t];
            float z1 = v[t + 5] - v[t + 2];
            float x2 = v[t + 6] - v[t];
            float z2 = v[t + 8] - v[t + 2];
            float area = x1 * z2 - x2 * z1;
            float px = x - v[t];
            float pz = z - v[t + 2];
            float a = (px * z2 - x2 * pz) / area;
            float b = (x1 * pz - px * z1) / area;
            if (a >= -1e-4f && b >= -1e-4f && a + b <= 1f + 1e-4f) {
                out.add(v[t + 1] + a * (v[t + 4] - v[t + 1]) + b * (v[t + 7] - v[t + 1]));
            }
        }
    }

    /** The floor nearest to a height, at most {@code far} from it; else that height. */
    float near(float x, float z, float height, float far) {
        found.clear();
        at(x, z, found);
        float best = height;
        float away = far;
        for (int i = 0; i < found.size; i++) {
            float off = Math.abs(found.get(i) - height);
            if (off < away) {
                away = off;
                best = found.get(i);
            }
        }
        return best;
    }

    /** Where a ray from above meets the first floor, within {@code distance} metres. */
    boolean pick(Ray ray, float distance, Vector3 out) {
        for (float d = 0f; d < distance; d += RAY_STEP) {
            float above = ray.origin.y + ray.direction.y * d;
            float below = above + ray.direction.y * RAY_STEP;
            float x = ray.origin.x + ray.direction.x * d;
            float z = ray.origin.z + ray.direction.z * d;
            found.clear();
            at(x, z, found);
            for (int i = 0; i < found.size; i++) {
                if (found.get(i) <= above + 1e-3f && found.get(i) >= below - 1e-3f) {
                    out.set(x, found.get(i), z);
                    return true;
                }
            }
        }
        return false;
    }
}
