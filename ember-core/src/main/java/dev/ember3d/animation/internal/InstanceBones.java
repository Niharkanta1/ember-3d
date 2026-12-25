package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.animation.Bones;

/** {@link Bones} over a libGDX model instance's nodes (F3-089). */
public final class InstanceBones implements Bones {

    final ModelInstance instance;
    private final Array<Node> nodes = new Array<>(true, 64);
    private int[] parents;
    private final ObjectIntMap<String> byName = new ObjectIntMap<>();
    /** The frame in which each bone's model-space pose was last worked out. */
    private int[] stamps;
    /** By bone, the first one that is not below it: they are numbered from the root down. */
    private int[] ends;
    /** {@link #world} counts what was set in this frame. */
    private boolean live;
    private Skeleton skeleton;
    private int frame;
    private final Matrix4 inverse = new Matrix4();
    private final Matrix4 m = new Matrix4();

    public InstanceBones(ModelInstance instance) {
        this.instance = instance;
        for (Node node : instance.nodes) {
            add(node, -1);
        }
        parents = java.util.Arrays.copyOf(parents == null ? new int[0] : parents, nodes.size);
        stamps = new int[nodes.size];
        ends = new int[nodes.size];
        for (int i = nodes.size - 1; i >= 0; i--) {
            ends[i] = Math.max(ends[i], i + 1);
            if (parents[i] >= 0) {
                ends[parents[i]] = Math.max(ends[parents[i]], ends[i]);
            }
        }
    }

    /** Starts to change a pose that {@code skeleton} has just shown (F3-161). */
    void beginAfter(Skeleton skeleton) {
        this.skeleton = skeleton;
        live = true;
        java.util.Arrays.fill(stamps, ++frame);   // all are worked out
        inverse.set(instance.transform).inv();
    }

    /** Works out the skin once, after all changes. */
    void endAfter() {
        skeleton.refresh();
        skeleton = null;
        live = false;
    }

    private void add(Node node, int parent) {
        int index = nodes.size;
        nodes.add(node);
        if (parents == null) {
            parents = new int[16];
        } else if (parents.length <= index) {
            parents = java.util.Arrays.copyOf(parents, parents.length * 2);
        }
        parents[index] = parent;
        if (node.id != null && !byName.containsKey(node.id)) {
            byName.put(node.id, index);
        }
        for (Node child : node.getChildren()) {
            add(child, index);
        }
    }

    /** Starts a frame: poses set in the last one count as worked out. */
    void begin() {
        frame++;
        inverse.set(instance.transform).inv();
    }

    @Override
    public int count() {
        return nodes.size;
    }

    @Override
    public int find(String name) {
        return byName.get(name, -1);
    }

    @Override
    public String name(int bone) {
        return nodes.get(bone).id;
    }

    @Override
    public int parent(int bone) {
        return parents[bone];
    }

    @Override
    public Matrix4 world(int bone, Matrix4 out) {
        if (live) {
            fresh(bone);
        }
        return out.set(instance.transform).mul(nodes.get(bone).globalTransform);
    }

    @Override
    public void setWorld(int bone, Matrix4 pose) {
        Node node = nodes.get(bone);
        int parent = parents[bone];
        fresh(parent);
        node.isAnimated = true;
        node.globalTransform.set(inverse).mul(pose);
        if (parent < 0) {
            node.localTransform.set(node.globalTransform);
        } else {
            node.localTransform.set(m.set(nodes.get(parent).globalTransform).inv()).mul(node.globalTransform);
        }
        stamps[bone] = frame;
        if (live) {
            java.util.Arrays.fill(stamps, bone + 1, ends[bone], 0);
        }
    }

    /** Works out the model-space pose of a bone above one being set, from its own bone above. */
    private void fresh(int bone) {
        if (bone < 0 || stamps[bone] == frame) {
            return;
        }
        int parent = parents[bone];
        fresh(parent);
        Node node = nodes.get(bone);
        if (parent < 0) {
            node.globalTransform.set(node.localTransform);
        } else {
            node.globalTransform.set(nodes.get(parent).globalTransform).mul(node.localTransform);
        }
        stamps[bone] = frame;
    }

    @Override
    public void apply() {
        if (live) {
            return;
        }
        instance.calculateTransforms();
    }
}
