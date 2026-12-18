package dev.ember3d.spike.s309;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import jolt.JoltNew;
import jolt.enums.EActivation;
import jolt.enums.EConstraintSpace;
import jolt.enums.EMotionType;
import jolt.enums.ESwingType;
import jolt.physics.body.BodyCreationSettings;
import jolt.physics.body.BodyID;
import jolt.physics.collision.CollisionGroup;
import jolt.physics.collision.GroupFilterTable;
import jolt.physics.collision.shape.CapsuleShape;
import jolt.physics.constraints.SwingTwistConstraintSettings;
import jolt.physics.constraints.TwoBodyConstraint;

/**
 * A ragdoll of the KayKit dummy (throwaway): twelve capsules on the main bones, joined by swing-twist joints, made from
 * the pose the model has now. xJolt's own {@code Ragdoll} cannot be used: its settings have no way to set the skeleton
 * that Jolt needs. Bones point along their +Y to their child, so a capsule lies along the bone's Y.
 */
final class Ragdoll implements AutoCloseable {

    /** Bone, length to the end of the part and radius in model units, parent part, swing and twist in degrees. */
    private record Part(String bone, float length, float radius, int parent, float swing, float twist) {
    }

    static final int PARTS = 12;
    private static final Part[] SPEC = {
        new Part("hips", 0.19f, 0.17f, -1, 0f, 0f),
        new Part("spine", 0.37f, 0.19f, 0, 20f, 15f),
        new Part("chest", 0.27f, 0.21f, 1, 20f, 15f),
        new Part("head", 0.55f, 0.32f, 2, 35f, 40f),
        new Part("upperarm.l", 0.24f, 0.07f, 2, 75f, 40f),
        new Part("lowerarm.l", 0.36f, 0.065f, 4, 70f, 10f),
        new Part("upperarm.r", 0.24f, 0.07f, 2, 75f, 40f),
        new Part("lowerarm.r", 0.36f, 0.065f, 6, 70f, 10f),
        new Part("upperleg.l", 0.23f, 0.1f, 0, 55f, 20f),
        new Part("lowerleg.l", 0.28f, 0.09f, 8, 65f, 5f),
        new Part("upperleg.r", 0.23f, 0.1f, 0, 55f, 20f),
        new Part("lowerleg.r", 0.28f, 0.09f, 10, 65f, 5f),
    };

    /** One table for all ragdolls: a part does not meet its parent, or the other parts of the trunk. */
    static GroupFilterTable table() {
        GroupFilterTable table = new GroupFilterTable(PARTS);
        table.AddRef();
        for (int i = 0; i < PARTS; i++) {
            if (SPEC[i].parent >= 0) {
                table.DisableCollision(i, SPEC[i].parent);
            }
        }
        table.DisableCollision(0, 2);
        table.DisableCollision(1, 3);
        table.DisableCollision(4, 1);
        table.DisableCollision(6, 1);
        table.DisableCollision(8, 10);
        return table;
    }

    private final JoltWorld world;
    private final Node[] nodes = new Node[PARTS];
    private final BodyID[] ids = new BodyID[PARTS];
    private final TwoBodyConstraint[] joints = new TwoBodyConstraint[PARTS];
    private final CapsuleShape[] shapes = new CapsuleShape[PARTS];
    /** The world scale of each bone, and half the length of its part in world metres. */
    private final float[] scale = new float[PARTS];
    private final float[] half = new float[PARTS];
    private final Matrix4[] model = new Matrix4[PARTS];
    /** Where each bone sits on its parent's bone, in metres along the parent's axes. */
    private final Vector3[] anchor = new Vector3[PARTS];
    private final Matrix4 inverse = new Matrix4();
    private final Matrix4 m = new Matrix4();
    private final Vector3 p = new Vector3();
    private final Vector3 a = new Vector3();
    private final Quaternion r = new Quaternion();

    /**
     * Makes the bodies in the instance's present pose, each moving with {@code velocity} (m/s); the chest also gets
     * {@code push} (N·s).
     */
    Ragdoll(JoltWorld world, ModelInstance instance, GroupFilterTable table, int group, Vector3 velocity, Vector3 push) {
        this.world = world;
        for (int i = 0; i < PARTS; i++) {
            Part part = SPEC[i];
            nodes[i] = instance.getNode(part.bone, true);
            if (nodes[i] == null) {
                throw new IllegalArgumentException("The model has no bone " + part.bone);
            }
            m.set(instance.transform).mul(nodes[i].globalTransform);
            m.getTranslation(p);
            m.getRotation(r, true);
            scale[i] = m.getScaleX();
            half[i] = part.length * scale[i] / 2f;
            float radius = part.radius * scale[i];
            shapes[i] = new CapsuleShape(Math.max(0.01f, half[i] - radius), radius);
            shapes[i].AddRef();
            a.set(0f, half[i], 0f).mul(r).add(p);
            world.v.Set(a.x, a.y, a.z);
            world.q.Set(r.x, r.y, r.z, r.w);
            BodyCreationSettings s = JoltNew.BodyCreationSettings(shapes[i], world.v, world.q, EMotionType.Dynamic,
                    JoltWorld.MOVING);
            s.set_mFriction(0.7f);
            s.set_mAngularDamping(0.4f);
            CollisionGroup g = new CollisionGroup(table, group, i);
            s.set_mCollisionGroup(g);
            BodyID made = world.bodies.CreateAndAddBody(s, EActivation.Activate);
            ids[i] = new BodyID(made.GetIndexAndSequenceNumber());
            g.dispose();
            s.dispose();
            world.v.Set(velocity.x, velocity.y, velocity.z);
            world.bodies.SetLinearVelocity(ids[i], world.v);
            model[i] = new Matrix4();
            anchor[i] = nodes[i].localTransform.getTranslation(new Vector3());
        }
        for (int i = 0; i < PARTS; i++) {
            Part part = SPEC[i];
            if (part.parent < 0) {
                continue;
            }
            m.set(instance.transform).mul(nodes[i].globalTransform);
            m.getTranslation(p);
            m.getRotation(r, true);
            SwingTwistConstraintSettings s = new SwingTwistConstraintSettings();
            s.set_mSpace(EConstraintSpace.WorldSpace);
            world.v.Set(p.x, p.y, p.z);
            s.set_mPosition1(world.v);
            s.set_mPosition2(world.v);
            a.set(0f, 1f, 0f).mul(r);
            world.v.Set(a.x, a.y, a.z);
            s.set_mTwistAxis1(world.v);
            s.set_mTwistAxis2(world.v);
            a.set(1f, 0f, 0f).mul(r);
            world.v.Set(a.x, a.y, a.z);
            s.set_mPlaneAxis1(world.v);
            s.set_mPlaneAxis2(world.v);
            s.set_mSwingType(ESwingType.Pyramid);
            s.set_mNormalHalfConeAngle(part.swing * MathUtils.degRad);
            s.set_mPlaneHalfConeAngle(part.swing * MathUtils.degRad);
            s.set_mTwistMinAngle(-part.twist * MathUtils.degRad);
            s.set_mTwistMaxAngle(part.twist * MathUtils.degRad);
            joints[i] = TwoBodyConstraint.native_new();
            // What the call returns is a view that the next call overwrites.
            joints[i].native_copy(world.bodies.CreateConstraint(s, ids[part.parent], ids[i]));
            s.dispose();
            world.system.AddConstraint(joints[i]);
        }
        world.v.Set(push.x, push.y, push.z);
        world.bodies.AddImpulse(ids[2], world.v);
        world.noRotation();
    }

    /** Writes the parts' poses to the model's bones and recomputes its skin. */
    void pose(ModelInstance instance) {
        inverse.set(instance.transform).inv();
        for (int i = 0; i < PARTS; i++) {
            world.bodies.GetPositionAndRotation(ids[i], world.v, world.q);
            r.set(world.q.GetX(), world.q.GetY(), world.q.GetZ(), world.q.GetW());
            a.set(0f, -half[i], 0f).mul(r).add(world.v.GetX(), world.v.GetY(), world.v.GetZ());
            m.set(a, r, p.set(scale[i], scale[i], scale[i]));
            model[i].set(inverse).mul(m);
            Node node = nodes[i];
            node.isAnimated = true;
            int parent = SPEC[i].parent;
            if (parent < 0) {
                node.localTransform.set(node.getParent().globalTransform).inv().mul(model[i]);
            } else {
                node.localTransform.set(model[parent]).inv().mul(model[i]);
            }
        }
        world.noRotation();
        instance.calculateTransforms();
    }

    /** The part that was deepest in the last {@link #lowest}. */
    String deepest = "";

    /** How far the lowest point of any part's capsule is above the ground below it, in metres. */
    float lowest(java.util.function.BiFunction<Float, Float, Float> ground) {
        float low = Float.MAX_VALUE;
        for (int i = 0; i < PARTS; i++) {
            world.bodies.GetPositionAndRotation(ids[i], world.v, world.q);
            float radius = SPEC[i].radius * scale[i];
            r.set(world.q.GetX(), world.q.GetY(), world.q.GetZ(), world.q.GetW());
            a.set(0f, Math.max(0.01f, half[i] - radius), 0f).mul(r);
            float clear = world.v.GetY() - Math.abs(a.y) - radius - ground.apply(world.v.GetX(), world.v.GetZ());
            if (clear < low) {
                low = clear;
                deepest = SPEC[i].bone;
            }
        }
        world.noRotation();
        return low;
    }

    /** The largest gap at a joint between where the child's and the parent's part put it, in metres. */
    float gap() {
        float worst = 0f;
        for (int i = 0; i < PARTS; i++) {
            int parent = SPEC[i].parent;
            if (parent < 0) {
                continue;
            }
            // The child's root end, and the same bone's origin as its parent part sees it.
            Vector3 child = end(i, -half[i], new Vector3());
            Vector3 fromParent = new Vector3(anchor[i]).scl(scale[parent]).add(0f, -half[parent], 0f);
            world.bodies.GetPositionAndRotation(ids[parent], world.v, world.q);
            r.set(world.q.GetX(), world.q.GetY(), world.q.GetZ(), world.q.GetW());
            fromParent.mul(r).add(world.v.GetX(), world.v.GetY(), world.v.GetZ());
            worst = Math.max(worst, child.dst(fromParent));
        }
        world.noRotation();
        return worst;
    }

    private Vector3 end(int i, float along, Vector3 out) {
        world.bodies.GetPositionAndRotation(ids[i], world.v, world.q);
        r.set(world.q.GetX(), world.q.GetY(), world.q.GetZ(), world.q.GetW());
        return out.set(0f, along, 0f).mul(r).add(world.v.GetX(), world.v.GetY(), world.v.GetZ());
    }

    /** Whether any part is still awake. */
    boolean awake() {
        for (BodyID id : ids) {
            if (world.bodies.IsActive(id)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void close() {
        for (int i = 0; i < PARTS; i++) {
            if (joints[i] != null) {
                world.system.RemoveConstraint(joints[i]);   // frees it
                joints[i] = null;
            }
        }
        for (int i = 0; i < PARTS; i++) {
            world.bodies.RemoveBody(ids[i]);
            world.bodies.DestroyBody(ids[i]);
            ids[i].dispose();
            shapes[i].Release();
        }
    }
}
