package dev.ember3d.physics.internal;

import com.github.xpenatan.jParser.idl.IDLBase;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jolt.JoltNew;
import jolt.core.TempAllocatorImpl;
import jolt.enums.EBackFaceMode;
import jolt.enums.EGroundState;
import jolt.geometry.Plane;
import jolt.math.Quat;
import jolt.math.Vec3;
import jolt.physics.PhysicsSystem;
import jolt.physics.body.BodyID;
import jolt.physics.body.IgnoreMultipleBodiesFilter;
import jolt.physics.character.ArrayCharacterVirtualContact;
import jolt.physics.character.CharacterBase;
import jolt.physics.character.CharacterVirtual;
import jolt.physics.character.CharacterVirtualContact;
import jolt.physics.character.CharacterVirtualSettings;
import jolt.physics.collision.DefaultObjectLayerFilter;
import jolt.physics.collision.ObjectLayerFilter;
import jolt.physics.collision.ShapeFilter;
import jolt.physics.collision.broadphase.BroadPhaseLayerFilter;
import jolt.physics.collision.broadphase.DefaultBroadPhaseLayerFilter;
import jolt.physics.collision.broadphase.ObjectVsBroadPhaseLayerFilterTable;
import jolt.physics.collision.shape.Shape;

/**
 * The upright capsules of a {@link PhysicsScene} on the library's virtual character (F3-064). Results are read from the
 * public fields after {@link #move}.
 *
 * <p>The library keeps a virtual character a little away from what it touches. The shape given to it is smaller by that
 * gap, so the capsule seen from outside has the size asked for and its feet are on the ground. The inner body, which
 * rays, triggers and other bodies meet, is as small.
 */
public final class SceneCapsules {

    /** One capsule. */
    public static final class Capsule {
        final CharacterVirtual character;
        final ObjectLayerFilter layers;
        /** What others meet; it follows the capsule. */
        public final PhysicsScene.Body inner;
        private final float radius;
        /** Metres from the edge of a step to where its round end stands on it and not on a steep edge. */
        float overEdge;

        Capsule(CharacterVirtual character, ObjectLayerFilter layers, PhysicsScene.Body inner, float radius) {
            this.radius = radius;
            this.character = character;
            this.layers = layers;
            this.inner = inner;
        }

        void maxSlope(float angle) {
            overEdge = radius * (1f - (float) Math.sin(angle)) + GAP;
        }
    }

    /** Numbers kept for each contact: normal, the surface's normal, point, distance. */
    public static final int NUMBERS = 10;
    private static final float GAP = 0.02f;
    /** The library's own values for stairs: the shortest step forward, and how far ahead the step must be flat. */
    private static final float LEAST_FORWARD = 0.02f;
    private static final float AHEAD = 0.15f;
    /** Against ground that leans towards the capsule more than this the test goes straight at it. */
    private static final float LEANS = 0.26f;

    /** The feet after {@link #move}. */
    public float x;
    public float y;
    public float z;
    /** The ground under it: its {@link PhysicsScene.Body#index} or -1, whether it is too steep, normal and velocity. */
    public int ground;
    public boolean steep;
    public float normalX;
    public float normalY;
    public float normalZ;
    public float groundX;
    public float groundY;
    public float groundZ;
    /** What it touched or nearly touched: {@link #contact}, {@link #touched} and {@link #number}. */
    public int contacts;

    private int[] indices = new int[16];
    private boolean[] hit = new boolean[16];
    private float[] numbers = new float[16 * NUMBERS];

    private final List<IDLBase> owned = new ArrayList<>();
    private final Map<Integer, ObjectLayerFilter> filters = new HashMap<>();
    /** By {@link PhysicsScene.Body#index}: whether it is dynamic. */
    final boolean[] loose;
    private final PhysicsSystem system;
    private final Layers layers;
    private final TempAllocatorImpl temp;
    private final BroadPhaseLayerFilter broad;
    private final IgnoreMultipleBodiesFilter bodies;
    /** The bodies the next move or placing goes through. */
    private final List<PhysicsScene.Body> through = new ArrayList<>();
    private final ShapeFilter parts;
    private final Vec3 v;
    private final Vec3 up;
    private final Vec3 forward;
    private final Vec3 test;
    private final Vec3 zero;
    private final Vec3 gravity;
    private final Quat upright;
    private final int steepGround = EGroundState.OnSteepGround.getValue();

    SceneCapsules(PhysicsSystem system, Layers layers, ObjectVsBroadPhaseLayerFilterTable versus,
            TempAllocatorImpl temp, int maxBodies) {
        this.system = system;
        this.layers = layers;
        this.temp = temp;
        loose = new boolean[maxBodies];
        broad = own(new DefaultBroadPhaseLayerFilter(versus, Layers.QUERY));   // moving and still bodies
        bodies = own(new IgnoreMultipleBodiesFilter());
        parts = own(new ShapeFilter());
        v = own(JoltNew.Vec3());
        up = own(JoltNew.Vec3());
        forward = own(JoltNew.Vec3());
        test = own(JoltNew.Vec3());
        zero = own(JoltNew.Vec3());
        zero.Set(0f, 0f, 0f);
        gravity = own(JoltNew.Vec3());
        upright = own(JoltNew.Quat(0f, 0f, 0f, 1f));
    }

    private <T extends IDLBase> T own(T object) {
        owned.add(object);
        return object;
    }

    static float gap(float radius) {
        return Math.min(GAP, 0.1f * radius);
    }

    /** Makes a capsule of a shape that {@link PhysicsScene} made; the feet are at the place. */
    Capsule add(Shape shape, int objectLayer, float radius, float maxSlope, float mass, float x, float y, float z) {
        CharacterVirtualSettings s = new CharacterVirtualSettings();
        s.set_mShape(shape);
        s.set_mInnerBodyShape(shape);
        s.set_mInnerBodyLayer(objectLayer);
        s.set_mMaxSlopeAngle(maxSlope);
        s.set_mMass(mass);
        s.set_mMaxStrength(0f);   // Physics pushes, as the library would push any mass
        s.set_mCharacterPadding(gap(radius));
        s.set_mEnhancedInternalEdgeRemoval(true);   // else it catches on the edges inside a mesh
        s.set_mBackFaceMode(EBackFaceMode.IgnoreBackFaces);   // a mesh it is inside of lets it out
        v.Set(0f, 1f, 0f);
        Plane lower = new Plane(v, -radius);   // only what touches the lower round end holds it
        s.set_mSupportingVolume(lower);
        v.Set(x, y, z);
        CharacterVirtual character = new CharacterVirtual(s, v, upright, system);
        lower.dispose();
        s.dispose();
        character.SetListener(CapsuleListener.library());
        int number = character.GetInnerBodyID().GetIndexAndSequenceNumber();
        if (number == -1) {
            character.dispose();
            return null;
        }
        ObjectLayerFilter filter = filters.get(objectLayer);
        if (filter == null) {
            filter = own(new DefaultObjectLayerFilter(layers.pairs, objectLayer));
            filters.put(objectLayer, filter);
        }
        Capsule capsule = new Capsule(character, filter, new PhysicsScene.Body(new BodyID(number), true, 0f, 0f),
                radius);
        capsule.maxSlope(maxSlope);
        return capsule;
    }

    void remove(Capsule capsule) {
        capsule.character.dispose();   // with its inner body
        capsule.inner.id.dispose();
    }

    /** From now on every capsule goes through this body too, until {@link #passAll}. */
    public void pass(PhysicsScene.Body body) {
        through.add(body);
        bodies.IgnoreBody(body.id);
    }

    /** Ends what {@link #pass} began. */
    public void passAll() {
        if (!through.isEmpty()) {
            through.clear();
            bodies.Clear();
        }
    }

    /** Puts it somewhere without a way; what it stands on is looked for there. */
    public void place(Capsule capsule, float x, float y, float z) {
        CapsuleListener.library().begin(loose, system.GetBodyInterfaceNoLock());
        v.Set(x, y, z);
        capsule.character.SetPosition(v);
        capsule.character.SetLinearVelocity(zero);
        capsule.character.RefreshContacts(broad, capsule.layers, bodies, parts, temp);
    }

    /** Radians. */
    public void maxSlope(Capsule capsule, float angle) {
        capsule.character.SetMaxSlopeAngle(angle);
        capsule.maxSlope(angle);
    }

    /** Reads how fast the ground under the feet will move in the next step into {@link #groundX} and so on. */
    public void readGroundVelocity(Capsule capsule) {
        capsule.character.UpdateGroundVelocity();
        Vec3 g = capsule.character.GetGroundVelocity();
        groundX = g.GetX();
        groundY = g.GetY();
        groundZ = g.GetZ();
    }

    /**
     * Moves a capsule and reads what it met.
     *
     * @param vx    to {@code vz}: the velocity, without the ground's
     * @param stick it keeps to the ground: the ground's velocity of {@link #readGroundVelocity} is added, and it
     *              takes steps of {@code stepHeight} up and down
     */
    public void move(Capsule capsule, float vx, float vy, float vz, boolean stick, float stepHeight, float gravityY,
            float delta) {
        CapsuleListener.library().begin(loose, system.GetBodyInterfaceNoLock());
        CharacterVirtual c = capsule.character;
        Vec3 p = c.GetPosition();
        float oldX = p.GetX();
        float oldZ = p.GetZ();
        float carriedX = stick ? groundX : 0f;
        float carriedZ = stick ? groundZ : 0f;
        float down = stick && ground(c) >= 0 ? Math.min(0f, groundY) : 0f;
        v.Set(vx + carriedX, stick ? vy + groundY - down : vy, vz + carriedZ);
        Vec3 allowed = c.CancelVelocityTowardsSteepSlopes(v);
        v.Set(allowed.GetX(), allowed.GetY(), allowed.GetZ());
        c.SetLinearVelocity(v);
        gravity.Set(0f, gravityY, 0f);   // only for its weight on what it stands on
        c.Update(delta, gravity, broad, capsule.layers, bodies, parts, temp);
        if (stick) {
            if (!c.IsSupported()) {
                v.Set(0f, -stepHeight - GAP, 0f);
                c.StickToFloor(v, broad, capsule.layers, bodies, parts, temp);
            }
            stairs(capsule, vx, vz, oldX + carriedX * delta, oldZ + carriedZ * delta, stepHeight, delta);
            if (down < 0f) {
                lower(capsule, down, delta);
            }
        }
        read(c);
    }

    /**
     * Goes down with its platform. That is moved in the step after this, so it is still in the way and must not count
     * here, while everything else does.
     */
    private void lower(Capsule capsule, float velocity, float delta) {
        CharacterVirtual c = capsule.character;
        bodies.IgnoreBody(c.GetGroundBodyID());
        v.Set(0f, velocity, 0f);
        c.SetLinearVelocity(v);
        gravity.Set(0f, 0f, 0f);
        c.Update(delta, gravity, broad, capsule.layers, bodies, parts, temp);
        bodies.Clear();
        for (int i = 0; i < through.size(); i++) {
            bodies.IgnoreBody(through.get(i).id);
        }
        c.SetLinearVelocity(v);
        c.RefreshContacts(broad, capsule.layers, bodies, parts, temp);
    }

    private static int ground(CharacterVirtual c) {
        return c.IsSupported() ? c.GetGroundBodyID().GetIndex() : -1;
    }

    /** Goes up a step if one holds it back; as the library's ExtendedUpdate, but by its own velocity. */
    private void stairs(Capsule capsule, float vx, float vz, float fromX, float fromZ, float height, float delta) {
        float speed = (float) Math.sqrt(vx * vx + vz * vz);
        float wanted = speed * delta;
        if (!(height > 0f) || wanted < 1e-4f) {
            return;
        }
        CharacterVirtual c = capsule.character;
        Vec3 p = c.GetPosition();
        float dirX = vx / speed;
        float dirZ = vz / speed;
        float went = Math.max(0f, (p.GetX() - fromX) * dirX + (p.GetZ() - fromZ) * dirZ);
        v.Set(vx, 0f, vz);
        if (went + 1e-4f >= wanted || !c.CanWalkStairs(v)) {
            return;
        }
        float step = Math.max(LEAST_FORWARD, wanted - went);
        forward.Set(dirX * step, 0f, dirZ * step);
        Vec3 n = c.GetGroundNormal();
        float nx = n.GetX();
        float nz = n.GetZ();
        float flat = (float) Math.sqrt(nx * nx + nz * nz);
        if (flat > 0f && -(nx * dirX + nz * dirZ) > LEANS * flat) {
            test.Set(-nx / flat * AHEAD, 0f, -nz / flat * AHEAD);
        } else {
            test.Set(dirX * AHEAD, 0f, dirZ * AHEAD);
        }
        up.Set(0f, height, 0f);
        if (!c.WalkStairs(delta, up, forward, test, zero, broad, capsule.layers, bodies, parts, temp)
                && step < capsule.overEdge) {
            // From a stand the way is too short to get off the edge of a step, again in every step.
            forward.Set(dirX * capsule.overEdge, 0f, dirZ * capsule.overEdge);
            c.WalkStairs(delta, up, forward, test, zero, broad, capsule.layers, bodies, parts, temp);
        }
    }

    private void read(CharacterVirtual c) {
        Vec3 p = c.GetPosition();
        x = p.GetX();
        y = p.GetY();
        z = p.GetZ();
        // GetGroundState() makes garbage, as it goes through EGroundState.values().
        steep = CharacterBase.internal_native_GetGroundState(c.native_address) == steepGround;
        ground = ground(c);
        Vec3 n = c.GetGroundNormal();
        normalX = n.GetX();
        normalY = n.GetY();
        normalZ = n.GetZ();
        Vec3 g = c.GetGroundVelocity();
        groundX = g.GetX();
        groundY = g.GetY();
        groundZ = g.GetZ();
        ArrayCharacterVirtualContact list = c.GetActiveContacts();
        contacts = list.size();
        if (contacts > indices.length) {
            indices = new int[2 * contacts];
            hit = new boolean[2 * contacts];
            numbers = Arrays.copyOf(numbers, 2 * contacts * NUMBERS);
        }
        for (int i = 0; i < contacts; i++) {
            CharacterVirtualContact contact = list.at(i);
            indices[i] = contact.get_mBodyB().GetIndex();
            hit[i] = contact.get_mHadCollision() && !contact.get_mWasDiscarded();
            int at = i * NUMBERS;
            store(at, contact.get_mContactNormal());
            store(at + 3, contact.get_mSurfaceNormal());
            store(at + 6, contact.get_mPosition());
            numbers[at + 9] = contact.get_mDistance();
        }
    }

    private void store(int at, Vec3 from) {
        numbers[at] = from.GetX();
        numbers[at + 1] = from.GetY();
        numbers[at + 2] = from.GetZ();
    }

    /** The {@link PhysicsScene.Body#index} of what it met. */
    public int contact(int i) {
        return indices[i];
    }

    /** Whether it was really touched, and not only near. */
    public boolean touched(int i) {
        return hit[i];
    }

    /** 0 to 2 the normal towards the capsule, 3 to 5 the surface's, 6 to 8 the point, 9 the distance in metres. */
    public float number(int i, int which) {
        return numbers[i * NUMBERS + which];
    }

    void close() {
        for (int i = owned.size() - 1; i >= 0; i--) {
            owned.get(i).dispose();
        }
        owned.clear();
    }
}
