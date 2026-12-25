package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.internal.ClipSet;
import java.util.Arrays;

/**
 * Writes poses into one model instance (F3-067): its nodes' matrices and the bone matrices of its parts. It does what
 * {@code ModelInstance.calculateTransforms} does, with each bone matrix worked out once, also when several parts use
 * it, and with products that leave out the matrices' constant last row.
 */
final class Skeleton {

    final ModelInstance instance;
    final ClipSet set;
    private final float[][] local;
    private final float[][] global;
    private final float[][] bones;
    private final float[][] inverse;
    private final int[] joint;

    Skeleton(ClipSet set, ModelInstance instance) {
        this.set = set;
        this.instance = instance;
        Array<Node> nodes = ClipSet.nodesOf(instance.nodes);
        if (nodes.size != set.nodes) {
            throw new IllegalArgumentException("The instance has " + nodes.size + " nodes, its model " + set.nodes);
        }
        local = new float[nodes.size][];
        global = new float[nodes.size][];
        for (int i = 0; i < nodes.size; i++) {
            Node n = nodes.get(i);
            n.isAnimated = true;   // calculateTransforms keeps the pose then
            local[i] = n.localTransform.val;
            global[i] = n.globalTransform.val;
        }
        Array<Matrix4> shared = new Array<>();
        Array<float[]> inverses = new Array<>();
        IntArray joints = new IntArray();
        for (Node n : nodes) {
            for (NodePart part : n.parts) {
                if (part.bones == null || part.invBoneBindTransforms == null) {
                    continue;
                }
                for (int i = 0; i < part.bones.length; i++) {
                    int node = nodes.indexOf(part.invBoneBindTransforms.getKeyAt(i), true);
                    float[] inv = part.invBoneBindTransforms.getValueAt(i).val;
                    int same = 0;
                    while (same < shared.size && (joints.get(same) != node
                            || !Arrays.equals(inverses.get(same), inv))) {
                        same++;
                    }
                    if (same == shared.size) {
                        shared.add(part.bones[i]);
                        inverses.add(inv);
                        joints.add(node);
                    }
                    part.bones[i] = shared.get(same);
                }
            }
        }
        bones = new float[shared.size][];
        inverse = new float[shared.size][];
        joint = joints.toArray();
        for (int i = 0; i < bones.length; i++) {
            bones[i] = shared.get(i).val;
            inverse[i] = inverses.get(i);
        }
    }

    /** Shows the pose. */
    void show(Pose p) {
        for (int n = 0; n < local.length; n++) {
            compose(p, n, local[n]);
        }
        refresh();
    }

    /** Works out the nodes and the skin from the nodes' own matrices. */
    void refresh() {
        for (int n = 0; n < local.length; n++) {
            int parent = set.parent[n];
            if (parent < 0) {
                System.arraycopy(local[n], 0, global[n], 0, 16);
            } else {
                multiply(global[parent], local[n], global[n]);
            }
        }
        for (int i = 0; i < bones.length; i++) {
            multiply(global[joint[i]], inverse[i], bones[i]);
        }
    }

    private static void compose(Pose p, int n, float[] m) {
        int q = n * 4;
        int v = n * 3;
        float x = p.r[q];
        float y = p.r[q + 1];
        float z = p.r[q + 2];
        float w = p.r[q + 3];
        float sx = p.s[v];
        float sy = p.s[v + 1];
        float sz = p.s[v + 2];
        m[0] = (1f - 2f * (y * y + z * z)) * sx;
        m[1] = 2f * (x * y + w * z) * sx;
        m[2] = 2f * (x * z - w * y) * sx;
        m[3] = 0f;
        m[4] = 2f * (x * y - w * z) * sy;
        m[5] = (1f - 2f * (x * x + z * z)) * sy;
        m[6] = 2f * (y * z + w * x) * sy;
        m[7] = 0f;
        m[8] = 2f * (x * z + w * y) * sz;
        m[9] = 2f * (y * z - w * x) * sz;
        m[10] = (1f - 2f * (x * x + y * y)) * sz;
        m[11] = 0f;
        m[12] = p.t[v];
        m[13] = p.t[v + 1];
        m[14] = p.t[v + 2];
        m[15] = 1f;
    }

    /** out = a * b for matrices whose last row is 0 0 0 1. */
    private static void multiply(float[] a, float[] b, float[] out) {
        float a0 = a[0];
        float a1 = a[1];
        float a2 = a[2];
        float a4 = a[4];
        float a5 = a[5];
        float a6 = a[6];
        float a8 = a[8];
        float a9 = a[9];
        float a10 = a[10];
        for (int c = 0; c < 16; c += 4) {
            float x = b[c];
            float y = b[c + 1];
            float z = b[c + 2];
            out[c] = a0 * x + a4 * y + a8 * z;
            out[c + 1] = a1 * x + a5 * y + a9 * z;
            out[c + 2] = a2 * x + a6 * y + a10 * z;
        }
        out[3] = 0f;
        out[7] = 0f;
        out[11] = 0f;
        out[12] += a[12];
        out[13] += a[13];
        out[14] += a[14];
        out[15] = 1f;
    }
}
