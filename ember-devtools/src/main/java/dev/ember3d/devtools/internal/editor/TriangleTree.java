package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;

/**
 * The triangles of one model sorted by place (F3-169), so that the few near a thing are found without looking at all of
 * them. In the model's own space, so every object with this model shares one.
 */
final class TriangleTree {

    private static final int LEAF = 8;

    final float[] vertices;
    final int[] indices;
    private final int[] order;       // triangles, those of a node side by side
    private final float[] middles;   // three a triangle
    private final float[] boxes;     // six a node: least and most
    private final int[] from;        // of a node in order
    private final int[] count;       // 0 for one that has two below it
    private final int[] below;       // the first of the two; the other follows it
    private int nodes;

    TriangleTree(float[] vertices, int[] indices) {
        this.vertices = vertices;
        this.indices = indices;
        int n = indices.length / 3;
        order = new int[n];
        middles = new float[n * 3];
        for (int t = 0; t < n; t++) {
            order[t] = t;
            for (int a = 0; a < 3; a++) {
                middles[t * 3 + a] = (value(t, 0, a) + value(t, 1, a) + value(t, 2, a)) / 3f;
            }
        }
        int most = Math.max(1, 2 * n);
        boxes = new float[most * 6];
        from = new int[most];
        count = new int[most];
        below = new int[most];
        nodes = 1;
        if (n > 0) {
            build(0, 0, n);
        }
    }

    /** The twelve triangles of a box, for models whose own cannot be read. */
    static TriangleTree of(BoundingBox box) {
        float[] v = new float[24];
        for (int i = 0; i < 8; i++) {
            v[i * 3] = (i & 1) == 0 ? box.min.x : box.max.x;
            v[i * 3 + 1] = (i & 2) == 0 ? box.min.y : box.max.y;
            v[i * 3 + 2] = (i & 4) == 0 ? box.min.z : box.max.z;
        }
        return new TriangleTree(v, new int[] {0, 4, 6, 0, 6, 2, 1, 3, 7, 1, 7, 5, 0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3,
            0, 2, 3, 0, 3, 1, 4, 5, 7, 4, 7, 6});
    }

    private float value(int triangle, int corner, int axis) {
        return vertices[indices[triangle * 3 + corner] * 3 + axis];
    }

    private void build(int node, int first, int many) {
        int box = node * 6;
        for (int a = 0; a < 3; a++) {
            float least = Float.MAX_VALUE;
            float most = -Float.MAX_VALUE;
            for (int i = first; i < first + many; i++) {
                for (int c = 0; c < 3; c++) {
                    float v = value(order[i], c, a);
                    least = Math.min(least, v);
                    most = Math.max(most, v);
                }
            }
            boxes[box + a] = least;
            boxes[box + 3 + a] = most;
        }
        from[node] = first;
        count[node] = many;
        if (many <= LEAF) {
            return;
        }
        int axis = 0;
        for (int a = 1; a < 3; a++) {
            if (boxes[box + 3 + a] - boxes[box + a] > boxes[box + 3 + axis] - boxes[box + axis]) {
                axis = a;
            }
        }
        float half = (boxes[box + axis] + boxes[box + 3 + axis]) / 2f;
        int low = first;
        int high = first + many - 1;
        while (low <= high) {
            if (middles[order[low] * 3 + axis] < half) {
                low++;
            } else {
                int swap = order[low];
                order[low] = order[high];
                order[high--] = swap;
            }
        }
        int left = low - first;
        if (left == 0 || left == many) {
            left = many / 2;   // all lie on one side: any halves do
        }
        int two = nodes;
        nodes += 2;
        count[node] = 0;
        below[node] = two;
        build(two, first, left);
        build(two + 1, first + left, many - left);
    }

    /** Adds the triangles whose boxes meet this one. */
    void near(Vector3 min, Vector3 max, IntArray out) {
        if (order.length > 0) {
            near(0, min, max, out);
        }
    }

    private void near(int node, Vector3 min, Vector3 max, IntArray out) {
        int b = node * 6;
        if (boxes[b] > max.x || boxes[b + 1] > max.y || boxes[b + 2] > max.z || boxes[b + 3] < min.x
                || boxes[b + 4] < min.y || boxes[b + 5] < min.z) {
            return;
        }
        if (count[node] == 0) {
            near(below[node], min, max, out);
            near(below[node] + 1, min, max, out);
            return;
        }
        for (int i = from[node]; i < from[node] + count[node]; i++) {
            int t = order[i];
            boolean meets = true;
            for (int a = 0; a < 3 && meets; a++) {
                float low = a == 0 ? min.x : a == 1 ? min.y : min.z;
                float high = a == 0 ? max.x : a == 1 ? max.y : max.z;
                float p = value(t, 0, a);
                float q = value(t, 1, a);
                float r = value(t, 2, a);
                meets = Math.min(p, Math.min(q, r)) <= high && Math.max(p, Math.max(q, r)) >= low;
            }
            if (meets) {
                out.add(t);
            }
        }
    }
}
