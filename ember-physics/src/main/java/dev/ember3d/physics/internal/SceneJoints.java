package dev.ember3d.physics.internal;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jolt.JoltNew;
import jolt.enums.EMotorState;
import jolt.enums.ESwingType;
import jolt.math.Quat;
import jolt.math.TwoBodyConstraintSettings;
import jolt.math.Vec3;
import jolt.physics.PhysicsSystem;
import jolt.physics.body.BodyID;
import jolt.physics.body.BodyInterface;
import jolt.physics.collision.CollisionGroup;
import jolt.physics.collision.GroupFilterTable;
import jolt.physics.constraints.DistanceConstraint;
import jolt.physics.constraints.DistanceConstraintSettings;
import jolt.physics.constraints.FixedConstraintSettings;
import jolt.physics.constraints.HingeConstraint;
import jolt.physics.constraints.HingeConstraintSettings;
import jolt.physics.constraints.SliderConstraint;
import jolt.physics.constraints.SliderConstraintSettings;
import jolt.physics.constraints.SpringSettings;
import jolt.physics.constraints.SwingTwistConstraintSettings;
import jolt.physics.constraints.TwoBodyConstraint;

/**
 * The joints of one scene (F3-063). The library counts a joint's users; the scene is the only one here, so removing a
 * joint from it frees it. Two joined bodies pass through each other by a table of pairs in which every joined body has
 * a number of its own.
 */
public final class SceneJoints {

    /** A joint of the library. */
    public static final class Made {
        final TwoBodyConstraint constraint;
        final PhysicsScene.Body held;
        /** Null: the world. */
        final PhysicsScene.Body to;
        final JointData data;
        /** Typed views of the same joint; one of them, or none. */
        HingeConstraint hinge;
        SliderConstraint slider;
        /** A spring's place when it last moved on, and the seconds since. */
        private float mark;
        private float since;
        private boolean slept;
        private boolean gone;

        Made(TwoBodyConstraint constraint, PhysicsScene.Body held, PhysicsScene.Body to, JointData data) {
            this.constraint = constraint;
            this.held = held;
            this.to = to;
            this.data = data;
        }

        /** Whether it was removed, with one of its bodies or by itself. */
        public boolean gone() {
            return gone;
        }
    }

    /** Joined bodies the first table has room for; 64 KB. */
    private static final int ROOM = 1024;
    /** A spring that moved less than this in {@link #STILL_SECONDS} may fall asleep: 1 degree or 1 cm. */
    private static final float STILL_ANGLE = (float) Math.toRadians(1.0);
    private static final float STILL_WAY = 0.01f;
    private static final float STILL_SECONDS = 2f;

    private final PhysicsSystem system;
    private final BodyInterface bodies;
    private final BodyID world = new BodyID();
    private final Vec3 v = JoltNew.Vec3();
    private final Quat q = JoltNew.Quat(0f, 0f, 0f, 1f);
    private final List<Made> springs = new ArrayList<>();
    private int count;

    private GroupFilterTable table;
    private int room;
    private final BitSet numbers = new BitSet();
    private PhysicsScene.Body[] grouped = new PhysicsScene.Body[ROOM];
    /** How many joints keep a pair apart. */
    private final Map<Long, Integer> pairs = new HashMap<>();

    /** The place of the two sides now, for making a joint and reading a distance. */
    private final Vector3 p1 = new Vector3();
    private final Vector3 p2 = new Vector3();
    private final Quaternion r1 = new Quaternion();
    private final Quaternion r2 = new Quaternion();
    private final Vector3 t = new Vector3();
    private final Vector3 u = new Vector3();

    SceneJoints(PhysicsSystem system, BodyInterface bodies) {
        this.system = system;
        this.bodies = bodies;
    }

    /** Joints in the scene. */
    public int count() {
        return count;
    }

    /** Holds a body to another one, or to the world for null, and wakes both. The data is kept. */
    public Made add(PhysicsScene.Body held, PhysicsScene.Body to, JointData data) {
        pose(to, p1, r1);
        pose(held, p2, r2);
        TwoBodyConstraintSettings settings = switch (data.kind) {
            case JointData.FIXED -> fixed(data);
            case JointData.HINGE -> hinge(data);
            case JointData.SLIDER -> slider(data);
            case JointData.SWING_TWIST -> swingTwist(data);
            default -> distance(data);
        };
        TwoBodyConstraint constraint = TwoBodyConstraint.native_new();
        // What the call returns is a view that the next call overwrites.
        constraint.native_copy(bodies.CreateConstraint(settings, to == null ? world : to.id, held.id));
        settings.dispose();
        Made made = new Made(constraint, held, to, data);
        if (data.kind == JointData.HINGE) {
            made.hinge = HingeConstraint.native_new();
            made.hinge.native_copy(constraint);
            if (data.spring > 0f) {
                spring(made.hinge.GetMotorSettings().get_mSpringSettings(), data);
                made.hinge.SetMotorState(EMotorState.Position);
                made.hinge.SetTargetAngle(0f);
            }
        } else if (data.kind == JointData.SLIDER) {
            made.slider = SliderConstraint.native_new();
            made.slider.native_copy(constraint);
            if (data.spring > 0f) {
                spring(made.slider.GetMotorSettings().get_mSpringSettings(), data);
                made.slider.SetMotorState(EMotorState.Position);
                made.slider.SetTargetPosition(0f);
            }
        } else if (data.kind == JointData.DISTANCE && data.min == 0f) {
            // At a distance of exactly 0 a smallest one of 0 would hold the two where they are.
            DistanceConstraint rope = DistanceConstraint.native_new();
            rope.native_copy(constraint);
            rope.SetDistance(-1f, data.max);
        }
        system.AddConstraint(constraint);
        count++;
        if (data.spring > 0f) {
            made.mark = position(made);
            springs.add(made);
        }
        join(held, made);
        if (to != null) {
            join(to, made);
            if (!data.collide) {
                apart(held, to);
            }
        }
        wake(held);
        wake(to);
        return made;
    }

    private static void spring(SpringSettings spring, JointData data) {
        spring.set_mFrequency(data.spring);
        spring.set_mDamping(data.damping);
    }

    private static void join(PhysicsScene.Body body, Made made) {
        if (body.joints == null) {
            body.joints = new ArrayList<>(2);
        }
        body.joints.add(made);
    }

    // ---- settings, in the world's space ---------------------------------------------------------------------------

    private Vec3 point(Vector3 local, Vector3 place, Quaternion turn) {
        turn.transform(t.set(local)).add(place);
        v.Set(t.x, t.y, t.z);
        return v;
    }

    private Vec3 direction(Vector3 local, Quaternion turn) {
        turn.transform(t.set(local)).nor();
        v.Set(t.x, t.y, t.z);
        return v;
    }

    private TwoBodyConstraintSettings fixed(JointData d) {
        FixedConstraintSettings s = new FixedConstraintSettings();
        s.set_mPoint1(point(d.point1, p1, r1));
        s.set_mAxisX1(direction(d.axis1, r1));
        s.set_mAxisY1(direction(d.normal1, r1));
        s.set_mPoint2(point(d.point2, p2, r2));
        s.set_mAxisX2(direction(d.axis2, r2));
        s.set_mAxisY2(direction(d.normal2, r2));
        return s;
    }

    private TwoBodyConstraintSettings hinge(JointData d) {
        HingeConstraintSettings s = new HingeConstraintSettings();
        s.set_mPoint1(point(d.point1, p1, r1));
        s.set_mHingeAxis1(direction(d.axis1, r1));
        s.set_mNormalAxis1(direction(d.normal1, r1));
        s.set_mPoint2(point(d.point2, p2, r2));
        s.set_mHingeAxis2(direction(d.axis2, r2));
        s.set_mNormalAxis2(direction(d.normal2, r2));
        if (d.limited) {
            s.set_mLimitsMin(d.min);
            s.set_mLimitsMax(d.max);
        }
        s.set_mMaxFrictionTorque(d.friction);
        return s;
    }

    private TwoBodyConstraintSettings slider(JointData d) {
        SliderConstraintSettings s = new SliderConstraintSettings();
        s.set_mPoint1(point(d.point1, p1, r1));
        s.set_mSliderAxis1(direction(d.axis1, r1));
        s.set_mNormalAxis1(direction(d.normal1, r1));
        s.set_mPoint2(point(d.point2, p2, r2));
        s.set_mSliderAxis2(direction(d.axis2, r2));
        s.set_mNormalAxis2(direction(d.normal2, r2));
        if (d.limited) {
            s.set_mLimitsMin(d.min);
            s.set_mLimitsMax(d.max);
        }
        s.set_mMaxFrictionForce(d.friction);
        return s;
    }

    private TwoBodyConstraintSettings swingTwist(JointData d) {
        SwingTwistConstraintSettings s = new SwingTwistConstraintSettings();
        s.set_mPosition1(point(d.point1, p1, r1));
        s.set_mTwistAxis1(direction(d.axis1, r1));
        s.set_mPlaneAxis1(direction(d.normal1, r1));
        s.set_mPosition2(point(d.point2, p2, r2));
        s.set_mTwistAxis2(direction(d.axis2, r2));
        s.set_mPlaneAxis2(direction(d.normal2, r2));
        s.set_mSwingType(ESwingType.Pyramid);   // S3-09
        s.set_mNormalHalfConeAngle(d.swing);
        s.set_mPlaneHalfConeAngle(d.swing);
        s.set_mTwistMinAngle(d.limited ? d.min : 0f);
        s.set_mTwistMaxAngle(d.limited ? d.max : 0f);
        return s;
    }

    private TwoBodyConstraintSettings distance(JointData d) {
        DistanceConstraintSettings s = new DistanceConstraintSettings();
        s.set_mPoint1(point(d.point1, p1, r1));
        s.set_mPoint2(point(d.point2, p2, r2));
        s.set_mMinDistance(d.min);
        s.set_mMaxDistance(d.max);
        return s;
    }

    private void pose(PhysicsScene.Body body, Vector3 place, Quaternion turn) {
        if (body == null) {
            place.setZero();
            turn.idt();
            return;
        }
        bodies.GetPositionAndRotation(body.id, v, q);
        place.set(v.GetX(), v.GetY(), v.GetZ());
        turn.set(q.GetX(), q.GetY(), q.GetZ(), q.GetW());
    }

    // ---- while it runs ------------------------------------------------------------------------------------------

    /**
     * HINGE: radians from the start, SLIDER: metres from the start, DISTANCE: metres, SWING_TWIST: metres the two sides
     * of the joint are apart (0 while it holds), FIXED: 0.
     */
    public float position(Made made) {
        if (made.hinge != null) {
            return made.hinge.GetCurrentAngle();
        }
        if (made.slider != null) {
            return made.slider.GetCurrentPosition();
        }
        if (made.data.kind == JointData.FIXED) {
            return 0f;
        }
        pose(made.to, p1, r1);
        pose(made.held, p2, r2);
        r1.transform(t.set(made.data.point1)).add(p1);
        r2.transform(u.set(made.data.point2)).add(p2);
        return t.dst(u);
    }

    /**
     * Keeps bodies awake that a spring still moves: the library lets slow ones fall asleep half way. Call it before
     * every step.
     */
    void springs(float delta) {
        for (int i = 0; i < springs.size(); i++) {
            Made made = springs.get(i);
            if (!awake(made.held) && !awake(made.to)) {
                made.slept = true;
                continue;
            }
            float now = position(made);
            if (made.slept || Math.abs(now - made.mark) > (made.hinge != null ? STILL_ANGLE : STILL_WAY)) {
                made.slept = false;
                made.mark = now;
                made.since = 0f;
            } else {
                made.since += delta;
            }
            if (made.since < STILL_SECONDS) {
                bodies.ResetSleepTimer(made.held.mass > 0f ? made.held.id : made.to.id);
            }
        }
    }

    private boolean awake(PhysicsScene.Body body) {
        return body != null && body.moves && bodies.IsActive(body.id);
    }

    private void wake(PhysicsScene.Body body) {
        if (body != null && body.moves) {
            bodies.ActivateBody(body.id);
        }
    }

    // ---- removing -----------------------------------------------------------------------------------------------

    /** Removes a joint and wakes its bodies; nothing if it is gone already. */
    public void remove(Made made) {
        remove(made, true);
    }

    private void remove(Made made, boolean wake) {
        if (made.gone) {
            return;
        }
        made.gone = true;
        if (made.data.spring > 0f) {
            springs.remove(made);
        }
        if (wake) {
            wake(made.held);
            wake(made.to);
        }
        system.RemoveConstraint(made.constraint);   // frees it
        count--;
        made.held.joints.remove(made);
        if (made.to != null) {
            made.to.joints.remove(made);
            if (!made.data.collide) {
                together(made.held, made.to);
            }
        }
    }

    void removeAll(PhysicsScene.Body body, boolean wake) {
        while (body.joints != null && !body.joints.isEmpty()) {
            remove(body.joints.get(body.joints.size() - 1), wake);
        }
    }

    /** Call it after the last joint was removed. */
    void close() {
        if (table != null) {
            table.Release();
            table = null;
        }
        world.dispose();
        v.dispose();
        q.dispose();
    }

    // ---- passing through each other -------------------------------------------------------------------------------

    private static long pair(PhysicsScene.Body a, PhysicsScene.Body b) {
        int low = Math.min(a.group, b.group);
        int high = Math.max(a.group, b.group);
        return (long) high << 32 | low;
    }

    private void apart(PhysicsScene.Body a, PhysicsScene.Body b) {
        enter(a);
        enter(b);
        if (pairs.merge(pair(a, b), 1, Integer::sum) == 1) {
            table.DisableCollision(a.group, b.group);
        }
    }

    private void together(PhysicsScene.Body a, PhysicsScene.Body b) {
        long pair = pair(a, b);
        if (pairs.merge(pair, -1, Integer::sum) == 0) {
            pairs.remove(pair);
            table.EnableCollision(a.group, b.group);
        }
        leave(a);
        leave(b);
    }

    /**
     * Lets two bodies pass through each other without a joint between them (F3-089: the trunk of a ragdoll). Undo it with
     * {@link #letMeet} before either body is removed.
     */
    public void keepApart(PhysicsScene.Body a, PhysicsScene.Body b) {
        a.kept++;
        b.kept++;
        apart(a, b);
    }

    /** Undoes one {@link #keepApart} of the two. */
    public void letMeet(PhysicsScene.Body a, PhysicsScene.Body b) {
        if (a.kept <= 0 || b.kept <= 0 || a.group < 0 || b.group < 0 || !pairs.containsKey(pair(a, b))) {
            return;
        }
        a.kept--;
        b.kept--;
        together(a, b);
    }

    private void enter(PhysicsScene.Body body) {
        if (body.group >= 0) {
            return;
        }
        int number = numbers.nextClearBit(0);
        if (number >= room) {
            grow();
        }
        numbers.set(number);
        grouped[number] = body;
        body.group = number;
        give(body);
    }

    private void leave(PhysicsScene.Body body) {
        if (body.kept > 0) {
            return;
        }
        if (body.joints != null) {
            for (Made made : body.joints) {
                if (made.to != null && !made.data.collide) {
                    return;
                }
            }
        }
        numbers.clear(body.group);
        grouped[body.group] = null;
        body.group = -1;
        CollisionGroup none = new CollisionGroup();
        bodies.SetCollisionGroup(body.id, none);
        none.dispose();
    }

    private void give(PhysicsScene.Body body) {
        CollisionGroup group = new CollisionGroup(table, 0, body.group);
        bodies.SetCollisionGroup(body.id, group);
        group.dispose();
    }

    /** A table has a fixed size, so a larger one takes its place. The old one goes when no body uses it any more. */
    private void grow() {
        GroupFilterTable old = table;
        room = room == 0 ? ROOM : room * 2;
        table = new GroupFilterTable(room);
        table.AddRef();
        for (long pair : pairs.keySet()) {
            table.DisableCollision((int) pair, (int) (pair >>> 32));
        }
        if (old == null) {
            return;
        }
        grouped = Arrays.copyOf(grouped, room);
        for (PhysicsScene.Body body : grouped) {
            if (body != null) {
                give(body);
            }
        }
        old.Release();
    }
}
