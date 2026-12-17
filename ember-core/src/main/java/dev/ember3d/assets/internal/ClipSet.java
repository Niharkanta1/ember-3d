package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodeKeyframe;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.mgsx.gltf.loaders.shared.animation.Interpolation;
import net.mgsx.gltf.scene3d.animation.NodeAnimationHack;
import net.mgsx.gltf.scene3d.model.CubicQuaternion;
import net.mgsx.gltf.scene3d.model.CubicVector3;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/**
 * A model's skeleton and animation clips in flat arrays (F3-067), made once when the model loads and shared by all its
 * characters. It holds no nodes, and the model owns it: it goes when the model is unloaded. Nodes are numbered parents
 * first, alike for a model and its instances ({@link #nodesOf}).
 */
public final class ClipSet implements Disposable {

    private static final Log LOG = Log.get("animation");
    /** Values closer than this are the same: a channel that never leaves the rest pose is left out. */
    private static final float SAME = 1e-6f;

    /** How one property of one node moves in a clip. */
    public static final class Channel {
        /** The node's number. */
        public final int node;
        /** 3 for a translation or scale, 4 for a rotation. */
        public final int size;
        /** Seconds, never falling. */
        public final float[] times;
        /** {@link #size} numbers a key; for {@link #cubic} three times as many: tangent in, value, tangent out. */
        public final float[] keys;
        public final boolean step;
        public final boolean cubic;

        Channel(int node, int size, float[] times, float[] keys, boolean step, boolean cubic) {
            this.node = node;
            this.size = size;
            this.times = times;
            this.keys = keys;
            this.step = step;
            this.cubic = cubic;
        }
    }

    /** One clip: the channels that move something; everything else keeps the rest pose. */
    public static final class Clip {
        public final String name;
        /** Its place among the set's clips. */
        public final int index;
        /** Seconds. */
        public final float duration;
        public final Channel[] translations;
        public final Channel[] rotations;
        public final Channel[] scales;

        Clip(String name, int index, float duration, Array<Channel> t, Array<Channel> r, Array<Channel> s) {
            this.name = name;
            this.index = index;
            this.duration = duration;
            translations = t.toArray(Channel[]::new);
            rotations = r.toArray(Channel[]::new);
            scales = s.toArray(Channel[]::new);
        }
    }

    /** The number of nodes. */
    public final int nodes;
    /** Each node's parent, or -1. */
    public final int[] parent;
    /** The rest pose: 3 numbers a node, 4 for rotations. */
    public final float[] restTranslation;
    public final float[] restRotation;
    public final float[] restScale;
    /** The topmost bone of the model's skins, or -1 without a skin. */
    public final int topJoint;
    private final String[] names;
    private final Map<String, Clip> clips = new LinkedHashMap<>();
    private boolean morphs;

    private ClipSet(Model model, String asset) {
        Array<Node> order = nodesOf(model.nodes);
        Map<Node, Integer> index = new IdentityHashMap<>();
        nodes = order.size;
        names = new String[nodes];
        parent = new int[nodes];
        restTranslation = new float[nodes * 3];
        restRotation = new float[nodes * 4];
        restScale = new float[nodes * 3];
        for (int i = 0; i < nodes; i++) {
            Node n = order.get(i);
            index.put(n, i);
            names[i] = n.id;
            parent[i] = n.getParent() == null ? -1 : index.get(n.getParent());
            put(restTranslation, i * 3, n.translation);
            put(restRotation, i * 4, n.rotation);
            put(restScale, i * 3, n.scale);
        }
        topJoint = topJoint(order, index);
        for (Animation a : model.animations) {
            String problem = problem(a);
            if (problem == null) {
                clips.put(a.id, bake(a, index));
            } else {
                LOG.error("The clip '" + a.id + "' of " + asset + " cannot be used: " + problem);
            }
        }
    }

    private static int topJoint(Array<Node> nodes, Map<Node, Integer> index) {
        int top = -1;
        for (Node n : nodes) {
            for (NodePart part : n.parts) {
                for (int i = 0; part.invBoneBindTransforms != null && i < part.invBoneBindTransforms.size; i++) {
                    Integer joint = index.get(part.invBoneBindTransforms.getKeyAt(i));
                    if (joint != null && (top < 0 || joint < top)) {
                        top = joint;
                    }
                }
            }
        }
        return top;
    }

    /** The clips of a loaded model asset; null when it is not loaded. */
    public static ClipSet ofAsset(Assets assets, String id) {
        return assets.isLoaded(id) ? of(assets.get(id, SceneAsset.class).scene.model) : null;
    }

    /** The model's clips, made now if they were not made when it loaded. */
    public static ClipSet of(Model model) {
        return of(model, "a model");
    }

    static ClipSet of(Model model, String asset) {
        for (Disposable d : model.getManagedDisposables()) {
            if (d instanceof ClipSet set) {
                return set;
            }
        }
        ClipSet set = new ClipSet(model, asset);
        model.manageDisposable(set);
        return set;
    }

    /** Nothing to free: the model only has to keep this while it lives. */
    @Override
    public void dispose() {
    }

    /** Whether characters are posed from these arrays: there are clips, and none of them moves morph targets. */
    public boolean posable() {
        return !morphs && !clips.isEmpty();
    }

    /** The clip, or null. */
    public Clip clip(String name) {
        return clips.get(name);
    }

    /** The clips' names, in the order of the file. */
    public Iterable<String> clipNames() {
        return clips.keySet();
    }

    public int clipCount() {
        return clips.size();
    }

    /** The number of the node with this name, or -1. */
    public int node(String name) {
        for (int i = 0; i < nodes; i++) {
            if (names[i].equals(name)) {
                return i;
            }
        }
        return -1;
    }

    public String nodeName(int node) {
        return names[node];
    }

    /** All nodes, parents first. */
    public static Array<Node> nodesOf(Iterable<Node> roots) {
        Array<Node> out = new Array<>();
        collect(roots, out);
        return out;
    }

    private static void collect(Iterable<Node> nodes, Array<Node> out) {
        for (Node n : nodes) {
            out.add(n);
            collect(n.getChildren(), out);
        }
    }

    // ---- making the arrays -----------------------------------------------------------------------------------------

    private static String problem(Animation a) {
        for (NodeAnimation n : a.nodeAnimations) {
            String p = n.node == null ? "a channel has no node" : null;
            p = p == null ? problem(n.translation, n, "translation") : p;
            p = p == null ? problem(n.rotation, n, "rotation") : p;
            p = p == null ? problem(n.scaling, n, "scale") : p;
            if (p != null) {
                return p;
            }
        }
        return null;
    }

    private static <T> String problem(Array<NodeKeyframe<T>> keys, NodeAnimation n, String what) {
        if (keys == null) {
            return null;
        }
        if (keys.size == 0) {
            return "the " + what + " of '" + n.node.id + "' has no keys";
        }
        for (int i = 1; i < keys.size; i++) {
            if (!(keys.get(i).keytime >= keys.get(i - 1).keytime)) {
                return "the times of the " + what + " of '" + n.node.id + "' are out of order at "
                        + keys.get(i).keytime + " s";
            }
        }
        return null;
    }

    private Clip bake(Animation a, Map<Node, Integer> index) {
        Array<Channel> t = new Array<>();
        Array<Channel> r = new Array<>();
        Array<Channel> s = new Array<>();
        for (NodeAnimation n : a.nodeAnimations) {
            Integer node = index.get(n.node);
            if (node == null) {
                continue;   // a node of another scene of the file
            }
            NodeAnimationHack modes = n instanceof NodeAnimationHack h ? h : null;
            morphs |= modes != null && modes.weights != null;
            add(t, n.translation, node, 3, modes == null ? null : modes.translationMode, restTranslation);
            add(r, n.rotation, node, 4, modes == null ? null : modes.rotationMode, restRotation);
            add(s, n.scaling, node, 3, modes == null ? null : modes.scalingMode, restScale);
        }
        Clip same = clips.get(a.id);   // of two clips with one name the later one is used
        return new Clip(a.id, same == null ? clips.size() : same.index, a.duration, t, r, s);
    }

    private static <T> void add(Array<Channel> to, Array<NodeKeyframe<T>> keys, int node, int size,
            Interpolation mode, float[] rest) {
        if (keys == null) {
            return;
        }
        boolean cubic = mode == Interpolation.CUBICSPLINE;
        int stride = cubic ? size * 3 : size;
        float[] times = new float[keys.size];
        float[] values = new float[keys.size * stride];
        for (int i = 0; i < keys.size; i++) {
            times[i] = keys.get(i).keytime;
            Object v = keys.get(i).value;
            int o = i * stride;
            if (!cubic) {
                put(values, o, v);
            } else {
                put(values, o, v instanceof CubicVector3 c ? c.tangentIn : ((CubicQuaternion) v).tangentIn);
                put(values, o + size, v);
                put(values, o + size * 2, v instanceof CubicVector3 c ? c.tangentOut
                        : ((CubicQuaternion) v).tangentOut);
            }
        }
        if (!cubic && constant(values, size)) {
            boolean still = true;
            for (int i = 0; i < size; i++) {
                still &= Math.abs(values[i] - rest[node * size + i]) <= SAME;
            }
            if (still) {
                return;   // it only says what the rest pose says
            }
            times = new float[] {0f};
            values = java.util.Arrays.copyOf(values, size);
        }
        to.add(new Channel(node, size, times, values, mode == Interpolation.STEP, cubic));
    }

    private static boolean constant(float[] values, int size) {
        for (int i = size; i < values.length; i++) {
            if (Math.abs(values[i] - values[i % size]) > SAME) {
                return false;
            }
        }
        return true;
    }

    private static void put(float[] to, int at, Object value) {
        if (value instanceof Vector3 v) {
            to[at] = v.x;
            to[at + 1] = v.y;
            to[at + 2] = v.z;
        } else {
            Quaternion q = (Quaternion) value;
            to[at] = q.x;
            to[at + 1] = q.y;
            to[at + 2] = q.z;
            to[at + 3] = q.w;
        }
    }
}
