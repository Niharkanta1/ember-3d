package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.animation.BoneAttachment;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.internal.ModelAnimator;

/** Places what hangs on bones (F3-135), what it hangs on first. Allocates only for what is new. */
final class Attachments {

    /** What is known of one attached entity. */
    private static final class Hung {
        ModelInstance instance;
        String bone;
        /** Null: the model has no such bone. */
        Node node;
        int frame;
        /** Its parent when that has the model and hangs on nothing itself, as most do; else {@link World#NONE}. */
        int plain = World.NONE;
    }

    private final IntMap<Hung> all = new IntMap<>();
    private final Matrix4 pose = new Matrix4();
    private final Matrix4 parentPose = new Matrix4();
    private final Quaternion turned = new Quaternion();
    private final Quaternion parentTurned = new Quaternion();
    private World world;
    private Family family;
    private Characters characters;
    private int frame;

    void place(World world, Characters characters, float alpha, ModelAnimator.Poser poser) {
        if (world != this.world) {
            this.world = world;
            family = world.family(BoneAttachment.class);
            all.clear();
        }
        this.characters = characters;
        IntArray entities = family.entities();
        if (entities.size == 0 && all.size == 0) {
            return;
        }
        frame++;
        for (int i = 0; i < entities.size; i++) {
            place(entities.get(i), alpha, poser);
        }
        if (all.size > entities.size) {
            IntMap.Keys keys = all.keys();
            while (keys.hasNext) {
                if (all.get(keys.next()).frame != frame) {
                    keys.remove();
                }
            }
        }
    }

    private void place(int entity, float alpha, ModelAnimator.Poser poser) {
        Hung hung = all.get(entity);
        if (hung == null) {
            hung = new Hung();
            all.put(entity, hung);
        }
        if (hung.frame == frame) {
            return;
        }
        hung.frame = frame;
        Transform t = world.get(entity, Transform.class);
        if (t != null && t.getParent() != World.NONE && t.getParent() == hung.plain
                && world.transforms().getParent(hung.plain) == World.NONE) {
            ModelInstance instance = poser.pose(hung.plain);
            if (instance != null) {
                hang(entity, t, hung, hung.plain, instance, alpha);
            }
            return;
        }
        hung.plain = World.NONE;
        if (t == null || t.getParent() == World.NONE) {
            characters.report(world, entity, "BoneAttachment/" + entity, "BoneAttachment",
                    t == null ? "it needs a Transform" : "it hangs on nothing: give it a parent with a Model");
            return;
        }
        int owner = World.NONE;
        for (int e = t.getParent(); e != World.NONE; e = world.transforms().getParent(e)) {
            if (owner == World.NONE && world.has(e, Model.class)) {
                owner = e;
            }
            if (world.has(e, BoneAttachment.class)) {
                place(e, alpha, poser);   // which sees to those above it
                break;
            }
        }
        for (int e = t.getParent(); owner == World.NONE && e != World.NONE; e = world.transforms().getParent(e)) {
            owner = world.has(e, Model.class) ? e : World.NONE;
        }
        ModelInstance instance = owner == World.NONE ? null : poser.pose(owner);
        if (instance == null) {
            if (owner == World.NONE) {
                characters.report(world, entity, "BoneAttachment/" + entity, "BoneAttachment",
                        "none of its parents has a Model");
            }
            return;
        }
        if (owner == t.getParent() && world.transforms().getParent(owner) == World.NONE) {
            hung.plain = owner;
        }
        hang(entity, t, hung, owner, instance, alpha);
    }

    private void hang(int entity, Transform t, Hung hung, int owner, ModelInstance instance, float alpha) {
        BoneAttachment a = world.get(entity, BoneAttachment.class);
        if (hung.instance != instance || a.bone == null || !a.bone.equals(hung.bone)) {
            hung.instance = instance;
            hung.bone = a.bone;
            hung.node = a.bone == null ? null : instance.getNode(a.bone, true);
            if (hung.node == null) {
                Model model = world.get(owner, Model.class);
                characters.report(world, entity, "BoneAttachment/" + model.asset + "/" + a.bone, "BoneAttachment",
                        "'" + model.asset + "' has no bone '" + a.bone + "' (bones: " + names(instance) + ")");
            }
        }
        if (hung.node == null) {
            return;
        }
        if (owner == t.getParent()) {   // the bone's pose is in the parent's space already
            t.position.set(a.offset).mul(hung.node.globalTransform);
            hung.node.globalTransform.getRotation(t.rotation, true);
        } else {
            pose.set(instance.transform).mul(hung.node.globalTransform);
            world.transforms().getInterpolatedWorldMatrix(t.getParent(), alpha, parentPose);
            parentPose.getRotation(parentTurned, true);
            t.position.set(a.offset).mul(pose).mul(parentPose.inv());
            pose.getRotation(t.rotation, true);
            t.rotation.mulLeft(parentTurned.conjugate());
        }
        if (!a.turn.isZero()) {
            t.rotation.mul(turned.setEulerAngles(a.turn.y, a.turn.x, a.turn.z)).nor();
        }
        t.settle();
    }

    private static String names(ModelInstance instance) {
        StringBuilder out = new StringBuilder();
        for (Node node : instance.nodes) {
            names(node, out);
        }
        return out.toString();
    }

    private static void names(Node node, StringBuilder out) {
        out.append(out.length() == 0 ? "" : ", ").append(node.id);
        for (Node child : node.getChildren()) {
            names(child, out);
        }
    }
}
