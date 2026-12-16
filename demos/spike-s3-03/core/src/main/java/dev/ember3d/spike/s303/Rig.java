package dev.ember3d.spike.s303;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodeKeyframe;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A model's skeleton and clips in flat arrays, made once per model and shared by its instances: the pose blender of
 * spike S3-03. Nodes are numbered parents first, the same for a model and its instances. Nothing here allocates after
 * the constructor except {@link #pose()}, {@link #nodesOf} and {@link #maskFrom}.
 */
final class Rig {

    /** Translation (3), rotation (4) and scale (3) of every node. */
    static final class Pose {
        final float[] t;
        final float[] r;
        final float[] s;

        Pose(int nodes) {
            t = new float[nodes * 3];
            r = new float[nodes * 4];
            s = new float[nodes * 3];
        }

        void set(Pose other) {
            System.arraycopy(other.t, 0, t, 0, t.length);
            System.arraycopy(other.r, 0, r, 0, r.length);
            System.arraycopy(other.s, 0, s, 0, s.length);
        }
    }

    /** One clip: per animated node its keys, or null where the clip leaves the rest value. */
    static final class Clip {
        final String id;
        final float duration;
        int[] node;
        float[][] tTime;
        float[][] tKey;
        float[][] rTime;
        float[][] rKey;
        float[][] sTime;
        float[][] sKey;

        Clip(String id, float duration) {
            this.id = id;
            this.duration = duration;
        }
    }

    final List<String> names = new ArrayList<>();
    final Pose rest;
    final Map<String, Clip> clips = new HashMap<>();
    private final int[] parent;

    Rig(Model model) {
        Array<Node> order = nodesOf(model.nodes);
        Map<Node, Integer> index = new IdentityHashMap<>();
        rest = new Pose(order.size);
        parent = new int[order.size];
        for (int i = 0; i < order.size; i++) {
            Node n = order.get(i);
            index.put(n, i);
            names.add(n.id);
            parent[i] = n.getParent() == null ? -1 : index.get(n.getParent());
            put(rest.t, i, n.translation);
            put(rest.r, i, n.rotation);
            put(rest.s, i, n.scale);
        }
        for (Animation a : model.animations) {
            clips.put(a.id, bake(a, index));
        }
    }

    private static Clip bake(Animation a, Map<Node, Integer> index) {
        Clip c = new Clip(a.id, a.duration);
        int n = a.nodeAnimations.size;
        c.node = new int[n];
        c.tTime = new float[n][];
        c.tKey = new float[n][];
        c.rTime = new float[n][];
        c.rKey = new float[n][];
        c.sTime = new float[n][];
        c.sKey = new float[n][];
        for (int i = 0; i < n; i++) {
            NodeAnimation na = a.nodeAnimations.get(i);
            c.node[i] = index.get(na.node);
            c.tTime[i] = times(na.translation);
            c.rTime[i] = times(na.rotation);
            c.sTime[i] = times(na.scaling);
            c.tKey[i] = vectors(na.translation);
            c.sKey[i] = vectors(na.scaling);
            if (na.rotation != null) {
                float[] keys = new float[na.rotation.size * 4];
                for (int k = 0; k < na.rotation.size; k++) {
                    put(keys, k, na.rotation.get(k).value);
                }
                c.rKey[i] = keys;
            }
        }
        return c;
    }

    private static <T> float[] times(Array<NodeKeyframe<T>> keys) {
        if (keys == null) {
            return null;
        }
        float[] out = new float[keys.size];
        for (int i = 0; i < out.length; i++) {
            out[i] = keys.get(i).keytime;
        }
        return out;
    }

    private static float[] vectors(Array<NodeKeyframe<Vector3>> keys) {
        if (keys == null) {
            return null;
        }
        float[] out = new float[keys.size * 3];
        for (int i = 0; i < keys.size; i++) {
            put(out, i, keys.get(i).value);
        }
        return out;
    }

    private static void put(float[] a, int i, Vector3 v) {
        a[i * 3] = v.x;
        a[i * 3 + 1] = v.y;
        a[i * 3 + 2] = v.z;
    }

    private static void put(float[] a, int i, Quaternion q) {
        a[i * 4] = q.x;
        a[i * 4 + 1] = q.y;
        a[i * 4 + 2] = q.z;
        a[i * 4 + 3] = q.w;
    }

    Pose pose() {
        return new Pose(names.size());
    }

    int node(String name) {
        int i = names.indexOf(name);
        if (i < 0) {
            throw new IllegalArgumentException("No node " + name);
        }
        return i;
    }

    /** 1 for the named node and everything below it, 0 elsewhere. */
    float[] maskFrom(String name) {
        float[] mask = new float[names.size()];
        mask[node(name)] = 1f;
        for (int i = 0; i < mask.length; i++) {
            if (parent[i] >= 0 && mask[parent[i]] > 0f) {
                mask[i] = 1f;
            }
        }
        return mask;
    }

    /** Parents first, the same order for a model and its instances. */
    static Array<Node> nodesOf(Iterable<Node> roots) {
        Array<Node> out = new Array<>();
        for (Node n : roots) {
            out.add(n);
            out.addAll(nodesOf(n.getChildren()));
        }
        return out;
    }

    // ---- poses ----------------------------------------------------------------------------------------------------

    /** The clip's pose at {@code time} (0 to its duration); nodes it does not animate get their rest values. */
    void sample(Clip c, float time, Pose out) {
        out.set(rest);
        for (int i = 0; i < c.node.length; i++) {
            int n = c.node[i];
            if (c.tTime[i] != null) {
                vector(c.tTime[i], c.tKey[i], time, out.t, n * 3);
            }
            if (c.rTime[i] != null) {
                rotation(c.rTime[i], c.rKey[i], time, out.r, n * 4);
            }
            if (c.sTime[i] != null) {
                vector(c.sTime[i], c.sKey[i], time, out.s, n * 3);
            }
        }
    }

    /** The last key at or before {@code time}. */
    private static int key(float[] times, float time) {
        int i = Arrays.binarySearch(times, time);
        return i >= 0 ? i : Math.max(0, -i - 2);
    }

    static void vector(float[] times, float[] keys, float time, float[] out, int o) {
        int k = key(times, time);
        int a = k * 3;
        if (k + 1 >= times.length || time <= times[k]) {
            out[o] = keys[a];
            out[o + 1] = keys[a + 1];
            out[o + 2] = keys[a + 2];
            return;
        }
        float f = (time - times[k]) / (times[k + 1] - times[k]);
        out[o] = keys[a] + (keys[a + 3] - keys[a]) * f;
        out[o + 1] = keys[a + 1] + (keys[a + 4] - keys[a + 1]) * f;
        out[o + 2] = keys[a + 2] + (keys[a + 5] - keys[a + 2]) * f;
    }

    private static void rotation(float[] times, float[] keys, float time, float[] out, int o) {
        int k = key(times, time);
        if (k + 1 >= times.length || time <= times[k]) {
            System.arraycopy(keys, k * 4, out, o, 4);
            return;
        }
        mix(keys, k * 4, keys, k * 4 + 4, (time - times[k]) / (times[k + 1] - times[k]), out, o);
    }

    /** Test only: mixes as libGDX's Quaternion.slerp, which leaves rotations up to 52 degrees apart not normalised. */
    static boolean likeGdx;

    /** Mix of two rotations the short way round: linear and normalised when they are close, else along the arc. */
    private static void mix(float[] a, int i, float[] b, int j, float f, float[] out, int o) {
        float dot = a[i] * b[j] + a[i + 1] * b[j + 1] + a[i + 2] * b[j + 2] + a[i + 3] * b[j + 3];
        float e = 1f - f;
        float g = f;
        float near = Math.abs(dot);
        if (near < (likeGdx ? 0.9f : 0.995f)) {   // more than about 11 degrees apart
            double angle = Math.acos(near);
            double sin = Math.sin(angle);
            e = (float) (Math.sin(e * angle) / sin);
            g = (float) (Math.sin(f * angle) / sin);
        }
        g = dot < 0f ? -g : g;
        float x = a[i] * e + b[j] * g;
        float y = a[i + 1] * e + b[j + 1] * g;
        float z = a[i + 2] * e + b[j + 2] * g;
        float w = a[i + 3] * e + b[j + 3] * g;
        float l = likeGdx ? 1f : 1f / (float) Math.sqrt(x * x + y * y + z * z + w * w);
        out[o] = x * l;
        out[o + 1] = y * l;
        out[o + 2] = z * l;
        out[o + 3] = w * l;
    }

    /** Mix of two rotations, linear and normalised: cheaper, and good enough between poses. */
    private static void linear(float[] a, int i, float[] b, int j, float f, float[] out, int o) {
        float dot = a[i] * b[j] + a[i + 1] * b[j + 1] + a[i + 2] * b[j + 2] + a[i + 3] * b[j + 3];
        float g = dot < 0f ? -f : f;
        float e = 1f - f;
        float x = a[i] * e + b[j] * g;
        float y = a[i + 1] * e + b[j + 1] * g;
        float z = a[i + 2] * e + b[j + 2] * g;
        float w = a[i + 3] * e + b[j + 3] * g;
        float l = 1f / (float) Math.sqrt(x * x + y * y + z * z + w * w);
        out[o] = x * l;
        out[o + 1] = y * l;
        out[o + 2] = z * l;
        out[o + 3] = w * l;
    }

    /** Moves {@code into} towards {@code other} by {@code weight}, per node times {@code mask} (null: all nodes). */
    static void blend(Pose into, Pose other, float weight, float[] mask) {
        for (int n = 0; n < into.r.length / 4; n++) {
            float f = mask == null ? weight : weight * mask[n];
            if (f <= 0f) {
                continue;
            }
            for (int k = n * 3; k < n * 3 + 3; k++) {
                into.t[k] += (other.t[k] - into.t[k]) * f;
                into.s[k] += (other.s[k] - into.s[k]) * f;
            }
            if (f >= 1f) {
                System.arraycopy(other.r, n * 4, into.r, n * 4, 4);
            } else {
                linear(into.r, n * 4, other.r, n * 4, f, into.r, n * 4);
            }
        }
    }

    /** Writes the pose to an instance's nodes ({@link #nodesOf} of the instance), without the matrices below. */
    static void write(Pose p, Array<Node> nodes) {
        for (int n = 0; n < nodes.size; n++) {
            Node node = nodes.get(n);
            node.isAnimated = true;   // keep localTransform in calculateTransforms
            int v = n * 3;
            int q = n * 4;
            node.localTransform.set(p.t[v], p.t[v + 1], p.t[v + 2], p.r[q], p.r[q + 1], p.r[q + 2], p.r[q + 3],
                    p.s[v], p.s[v + 1], p.s[v + 2]);
        }
    }

    static void apply(Pose p, Array<Node> nodes, ModelInstance instance) {
        write(p, nodes);
        instance.calculateTransforms();
    }

    /**
     * An instance's bone matrices, each worked out once (libGDX does it again for every part of a model) and with
     * products that leave out the matrices' constant last row.
     */
    static final class Skin {
        private final Array<Node> nodes;
        private final int[] parent;
        private final Array<Matrix4> bones = new Array<>();
        private final Array<float[]> inverse = new Array<>();
        private final IntArray joint = new IntArray();
        int products;

        Skin(Rig rig, ModelInstance instance) {
            nodes = nodesOf(instance.nodes);
            parent = rig.parent;
            for (Node n : nodes) {
                for (NodePart part : n.parts) {
                    if (part.bones == null || part.invBoneBindTransforms == null) {
                        continue;
                    }
                    for (int i = 0; i < part.bones.length; i++) {
                        products++;
                        part.bones[i] = shared(nodes.indexOf(part.invBoneBindTransforms.getKeyAt(i), true),
                                part.invBoneBindTransforms.getValueAt(i).val, part.bones[i]);
                    }
                }
            }
        }

        private Matrix4 shared(int node, float[] inv, Matrix4 own) {
            for (int i = 0; i < bones.size; i++) {
                if (joint.get(i) == node && Arrays.equals(inverse.get(i), inv)) {
                    return bones.get(i);
                }
            }
            joint.add(node);
            inverse.add(inv);
            bones.add(own);
            return own;
        }

        int size() {
            return bones.size;
        }

        /** In place of {@link Rig#apply}; does not keep the nodes' localTransform up to date. */
        void apply(Pose p) {
            for (int n = 0; n < nodes.size; n++) {
                float[] m = nodes.get(n).globalTransform.val;
                compose(p, n, m);
                if (parent[n] >= 0) {
                    multiply(nodes.get(parent[n]).globalTransform.val, m, m);
                }
            }
            for (int i = 0; i < bones.size; i++) {
                multiply(nodes.get(joint.get(i)).globalTransform.val, inverse.get(i), bones.get(i).val);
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

        /** out = a * b for matrices whose last row is 0 0 0 1; out may be b. */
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

    // ---- root motion and events -----------------------------------------------------------------------------------

    /** Where the clip has its root at {@code time}. */
    void root(Clip c, int rootNode, float time, float[] out) {
        for (int i = 0; i < c.node.length; i++) {
            if (c.node[i] == rootNode && c.tTime[i] != null) {
                vector(c.tTime[i], c.tKey[i], time, out, 0);
                return;
            }
        }
        System.arraycopy(rest.t, rootNode * 3, out, 0, 3);
    }

    /** A looping clip's time, its root motion and its marks. */
    static final class Player {
        final Rig rig;
        final Clip clip;
        final int rootNode;
        final float[] marks;
        final int[] fired;
        float time;
        /** Moved in the last {@link #advance}, in the model's space. */
        float dx;
        float dz;
        private final float[] a = new float[3];
        private final float[] b = new float[3];

        Player(Rig rig, String clip, float... marks) {
            this.rig = rig;
            this.clip = rig.clips.get(clip);
            this.rootNode = rig.node("root");
            this.marks = marks;
            this.fired = new int[marks.length];
        }

        void advance(float dt) {
            dx = 0f;
            dz = 0f;
            float from = time;
            float to = time + dt;
            while (to >= clip.duration) {
                part(from, clip.duration);
                to -= clip.duration;
                from = 0f;
            }
            part(from, to);
            time = to;
        }

        /** Each mark belongs to exactly one part: the one with from <= mark < to. */
        private void part(float from, float to) {
            rig.root(clip, rootNode, from, a);
            rig.root(clip, rootNode, to, b);
            dx += b[0] - a[0];
            dz += b[2] - a[2];
            for (int i = 0; i < marks.length; i++) {
                if (marks[i] >= from && marks[i] < to) {
                    fired[i]++;
                }
            }
        }

        /** Takes the root's way out of the pose, as the character moves by it instead. */
        void inPlace(Pose p) {
            rig.root(clip, rootNode, 0f, a);
            p.t[rootNode * 3] = a[0];
            p.t[rootNode * 3 + 2] = a[2];
        }
    }
}
