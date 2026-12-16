package dev.ember3d.physics.internal;

import com.github.xpenatan.jParser.idl.IDLBase;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jolt.JoltNew;
import jolt.core.JobSystemThreadPool;
import jolt.core.TempAllocatorImpl;
import jolt.enums.EActivation;
import jolt.enums.EAllowedDOFs;
import jolt.enums.EBodyType;
import jolt.enums.EMotionQuality;
import jolt.enums.EMotionType;
import jolt.enums.EOverrideMassProperties;
import jolt.geometry.AABox;
import jolt.geometry.Triangle;
import jolt.geometry.TriangleList;
import jolt.math.ArrayVec3;
import jolt.math.Quat;
import jolt.math.Vec3;
import jolt.physics.PhysicsSettings;
import jolt.physics.PhysicsSystem;
import jolt.physics.body.BodyCreationSettings;
import jolt.physics.body.BodyID;
import jolt.physics.body.BodyIDVector;
import jolt.physics.body.BodyInterface;
import jolt.physics.body.MassProperties;
import jolt.physics.collision.ContactListener;
import jolt.physics.collision.DefaultObjectLayerFilter;
import jolt.physics.collision.ObjectLayerFilter;
import jolt.physics.collision.ObjectLayerPairFilterTable;
import jolt.physics.collision.broadphase.BroadPhaseLayer;
import jolt.physics.collision.broadphase.BroadPhaseLayerInterfaceTable;
import jolt.physics.collision.broadphase.DefaultBroadPhaseLayerFilter;
import jolt.physics.collision.broadphase.ObjectVsBroadPhaseLayerFilterTable;
import jolt.physics.collision.shape.BoxShape;
import jolt.physics.collision.shape.CapsuleShape;
import jolt.physics.collision.shape.ConvexHullShapeSettings;
import jolt.physics.collision.shape.MeshShapeSettings;
import jolt.physics.collision.shape.RotatedTranslatedShapeSettings;
import jolt.physics.collision.shape.Shape;
import jolt.physics.collision.shape.ShapeResult;
import jolt.physics.collision.shape.ShapeSettings;
import jolt.physics.collision.shape.SphereShape;

/**
 * One scene of the physics library behind plain numbers (F3-060). Who frees what, learned in spike S3-02:
 * <ul>
 *   <li>an object made with {@code new} belongs to this class and is disposed in {@link #close};</li>
 *   <li>shapes are counted by the library: kept with AddRef, let go with Release and never disposed;</li>
 *   <li>an object a getter returns is a view the next call overwrites, so its numbers are read at once.</li>
 * </ul>
 * No worker threads: the contact callbacks of {@link HitListener} crash with them, and one thread is fast enough
 * (S3-02).
 */
public final class PhysicsScene {

    /** A body of the library. */
    public static final class Body {
        final BodyID id;
        final boolean moves;
        /** The body's number in the scene, below {@code maxBodies}; taken again after the body is removed. */
        public final int index;
        /** Kilograms; 0 unless dynamic. */
        public final float mass;

        Body(BodyID id, boolean moves, float mass) {
            this.id = id;
            this.moves = moves;
            this.index = id.GetIndex();
            this.mass = mass;
        }
    }

    /** Contacts reserved for each allowed moving body; 1000 boxes pressed into each other needed less (F3-060). */
    private static final int CONTACTS_PER_BODY = 16;
    private static final int MIN_CONTACTS = 1024;
    /** Bytes of working memory for one contact, measured on 2026-12-16. */
    private static final int CONTACT_BYTES = 864;
    private static final int BODY_BYTES = 1024;
    private static final int SPARE_BYTES = 2 * 1024 * 1024;
    /** Below this speed for {@link #SLEEP_SECONDS} a body falls asleep (F3-060, "Bodies at rest"). */
    private static final float SLEEP_SPEED = 0.1f;
    private static final float SLEEP_SECONDS = 0.5f;
    /** How deep resting bodies sink into each other, in metres; the library's own value is 2 cm. */
    private static final float SINK = 0.01f;
    private static final String TOO_MANY_LAYERS =
            "more than " + Layers.MOST + " different pairs of layer and mask are in use";
    /** X, Y and Z translation, the library's bits for the allowed movements. */
    private static final int NO_ROTATION = 1 | 2 | 4;
    /** The round edge the library gives boxes; thin boxes need a smaller one. */
    private static final float EDGE = 0.05f;

    /** The last pose or vector read. */
    public float x;
    public float y;
    public float z;
    public float qx;
    public float qy;
    public float qz;
    public float qw;
    /** Why the last {@link #add} returned null. */
    public String error;
    /** Rays, casts and overlaps. */
    public final SceneQueries queries;

    private final List<IDLBase> owned = new ArrayList<>();
    private final Map<Object, Shape> shared = new HashMap<>();
    private final PhysicsSystem system;
    private final BodyInterface bodies;
    private final TempAllocatorImpl temp;
    private final JobSystemThreadPool jobs;
    private final Layers layers;
    /** Let every moving body through. The plain filters of the library let nothing through (F3-060). */
    private final DefaultBroadPhaseLayerFilter searchBroad;
    private final DefaultObjectLayerFilter searchLayer;
    private final BodyIDVector active;
    private final Map<Integer, ObjectLayerFilter> zoneLayers = new HashMap<>();
    private final HitListener hits;
    /** How many bodies ask for their hits; without any the library is not asked to report contacts. */
    private int asking;
    private final Vec3 v;
    private final Vec3 w;
    private final Quat q;

    public PhysicsScene(int maxBodies, int maxMovingBodies) {
        Natives.load();
        v = own(JoltNew.Vec3());
        w = own(JoltNew.Vec3());
        q = own(JoltNew.Quat(0f, 0f, 0f, 1f));
        ObjectLayerPairFilterTable pairs = own(new ObjectLayerPairFilterTable(Layers.ALL));
        BroadPhaseLayerInterfaceTable broad = own(new BroadPhaseLayerInterfaceTable(Layers.ALL, 2));
        BroadPhaseLayer still = own(new BroadPhaseLayer((short) 0));
        BroadPhaseLayer moving = own(new BroadPhaseLayer((short) 1));
        for (int i = 0; i < Layers.ALL; i++) {
            broad.MapObjectToBroadPhaseLayer(i, i < Layers.HALF ? still : moving);
        }
        // The next table keeps what the pairs say now: static layers meet moving ones, and those meet everything.
        coarse(pairs, true);
        ObjectVsBroadPhaseLayerFilterTable versus =
                own(new ObjectVsBroadPhaseLayerFilterTable(broad, 2, pairs, Layers.ALL));
        coarse(pairs, false);
        layers = new Layers(pairs);
        int contacts = Math.max(MIN_CONTACTS, CONTACTS_PER_BODY * maxMovingBodies);
        temp = own(JoltNew.TempAllocatorImpl(
                Math.addExact(SPARE_BYTES, Math.addExact(Math.multiplyExact(contacts, CONTACT_BYTES),
                        Math.multiplyExact(maxMovingBodies, BODY_BYTES)))));
        jobs = own(JoltNew.JobSystemThreadPool(2048, 8, 0));
        searchBroad = own(new DefaultBroadPhaseLayerFilter(versus, Layers.SEARCH));
        searchLayer = own(new DefaultObjectLayerFilter(pairs, Layers.SEARCH));
        system = JoltNew.PhysicsSystem();
        system.Init(maxBodies, 0, contacts, contacts, broad, versus, pairs);
        PhysicsSettings settings = system.GetPhysicsSettings();
        settings.set_mPointVelocitySleepThreshold(SLEEP_SPEED);
        settings.set_mTimeBeforeSleep(SLEEP_SECONDS);
        settings.set_mPenetrationSlop(SINK);
        system.SetPhysicsSettings(settings);
        bodies = system.GetBodyInterfaceNoLock();   // one thread, so nothing to lock
        active = own(new BodyIDVector());
        hits = new HitListener(maxBodies);
        queries = new SceneQueries(system, bodies, layers, versus, searchBroad);
    }

    private static void coarse(ObjectLayerPairFilterTable pairs, boolean on) {
        for (int i = 0; i < Layers.ALL; i++) {
            int other = i < Layers.HALF ? Layers.HALF : 0;
            if (on) {
                pairs.EnableCollision(i, other);
                pairs.EnableCollision(i, Layers.HALF);
            } else {
                pairs.DisableCollision(i, other);
                pairs.DisableCollision(i, Layers.HALF);
            }
        }
    }

    private <T extends IDLBase> T own(T object) {
        owned.add(object);
        return object;
    }

    // ---- bodies -------------------------------------------------------------------------------------------------

    /** Makes a body; null when that is not possible, with the reason in {@link #error}. */
    public Body add(ShapeData data, BodyData body) {
        boolean moves = body.motion != 0;
        int layer = layers.of(body.layer, body.mask, moves);
        if (layer < 0) {
            error = TOO_MANY_LAYERS;
            return null;
        }
        Shape shape = shape(data);
        if (shape == null) {
            return null;
        }
        float mass = 0f;
        if (data.kind != ShapeData.Kind.MESH) {
            float volume = shape.GetVolume();
            if (!(volume > 1e-9f)) {
                shape.Release();
                error = "its shape has no volume";
                return null;
            }
            if (body.motion == 2) {
                mass = body.mass > 0f ? body.mass : body.density * volume;
            }
        }
        v.Set(body.x, body.y, body.z);
        q.Set(body.qx, body.qy, body.qz, body.qw);
        BodyCreationSettings s = JoltNew.BodyCreationSettings(shape, v, q, motion(body.motion), layer);
        s.set_mFriction(body.friction);
        s.set_mRestitution(body.bounce);
        if (body.motion == 2) {
            MassProperties properties = new MassProperties();
            properties.set_mMass(mass);
            s.set_mOverrideMassProperties(EOverrideMassProperties.CalculateInertia);
            s.set_mMassPropertiesOverride(properties);
            properties.dispose();
            s.set_mLinearDamping(body.linearDamping);
            s.set_mAngularDamping(body.angularDamping);
            s.set_mGravityFactor(body.gravityScale);
            v.Set(body.vx, body.vy, body.vz);
            s.set_mLinearVelocity(v);
            v.Set(body.wx, body.wy, body.wz);
            s.set_mAngularVelocity(v);
            if (body.lockRotation) {
                s.set_mAllowedDOFs(EAllowedDOFs.CUSTOM.setValue(NO_ROTATION));
            }
            if (body.fast) {
                s.set_mMotionQuality(EMotionQuality.LinearCast);
            }
        }
        BodyID made = bodies.CreateAndAddBody(s, moves ? EActivation.Activate : EActivation.DontActivate);
        int number = made.GetIndexAndSequenceNumber();
        s.dispose();
        shape.Release();   // the body, or the table of shared shapes, keeps it
        if (number == -1) {
            error = "there is no room for another body (PhysicsConfig.maxBodies)";
            return null;
        }
        Body result = new Body(new BodyID(number), moves, mass);
        hits.round(result.index, data.kind == ShapeData.Kind.SPHERE);
        return result;
    }

    private static EMotionType motion(int motion) {
        return motion == 0 ? EMotionType.Static : motion == 1 ? EMotionType.Kinematic : EMotionType.Dynamic;
    }

    /** Makes a zone; null when that is not possible, with the reason in {@link #error}. */
    public SceneQueries.Zone addZone(ShapeData data, int layer, int mask) {
        int objectLayer = layers.of(layer, mask, false);   // like a static body, it meets moving ones only
        if (objectLayer < 0) {
            error = TOO_MANY_LAYERS;
            return null;
        }
        Shape shape = shape(data);
        if (shape == null) {
            return null;
        }
        ObjectLayerFilter filter = zoneLayers.get(objectLayer);
        if (filter == null) {
            filter = own(new DefaultObjectLayerFilter(layers.pairs, objectLayer));
            zoneLayers.put(objectLayer, filter);
        }
        return new SceneQueries.Zone(shape, filter);
    }

    public void removeZone(SceneQueries.Zone zone) {
        zone.shape.Release();
        zone.place.dispose();
    }

    /** Removes a body and wakes the ones that touched it. */
    public void remove(Body body) {
        report(body, 0f);
        wakeAround(body);
        bodies.RemoveBody(body.id);
        bodies.DestroyBody(body.id);
        body.id.dispose();
    }

    /** Wakes the sleeping bodies at a body: whatever rests on it must notice when it goes. */
    public void wakeAround(Body body) {
        AABox box = bodies.GetTransformedShape(body.id).GetWorldSpaceBounds();
        v.Set(EDGE, EDGE, EDGE);
        box.ExpandBy(v);
        bodies.ActivateBodiesInAABox(box, searchBroad, searchLayer);
    }

    /** Puts a body somewhere without a velocity for the way, and wakes it. */
    public void place(Body body, float x, float y, float z, float qx, float qy, float qz, float qw) {
        v.Set(x, y, z);
        q.Set(qx, qy, qz, qw);
        bodies.SetPositionAndRotation(body.id, v, q, EActivation.Activate);
    }

    /** Gives a kinematic body the velocity that takes it there in {@code delta} seconds. */
    public void moveTo(Body body, float x, float y, float z, float qx, float qy, float qz, float qw, float delta) {
        v.Set(x, y, z);
        q.Set(qx, qy, qz, qw);
        bodies.MoveKinematic(body.id, v, q, delta);
    }

    /** Reads the pose into {@link #x} to {@link #qw}. */
    public void readPose(Body body) {
        bodies.GetPositionAndRotation(body.id, v, q);
        x = v.GetX();
        y = v.GetY();
        z = v.GetZ();
        qx = q.GetX();
        qy = q.GetY();
        qz = q.GetZ();
        qw = q.GetW();
    }

    /** Reads the velocity in m/s into {@link #x}, {@link #y} and {@link #z}. */
    public void readVelocity(Body body) {
        bodies.GetLinearAndAngularVelocity(body.id, v, w);
        x = v.GetX();
        y = v.GetY();
        z = v.GetZ();
    }

    /** Reads the spin in radians per second into {@link #x}, {@link #y} and {@link #z}. */
    public void readSpin(Body body) {
        bodies.GetLinearAndAngularVelocity(body.id, v, w);
        x = w.GetX();
        y = w.GetY();
        z = w.GetZ();
    }

    public void setVelocity(Body body, float x, float y, float z) {
        v.Set(x, y, z);
        bodies.SetLinearVelocity(body.id, v);
    }

    /** Radians per second. */
    public void setSpin(Body body, float x, float y, float z) {
        v.Set(x, y, z);
        bodies.SetAngularVelocity(body.id, v);
    }

    /** Stops a body where it is and lets it sleep. */
    public void stop(Body body) {
        still(body);
        bodies.DeactivateBody(body.id);
    }

    /** Takes a body's velocity and spin away. */
    public void still(Body body) {
        v.Set(0f, 0f, 0f);
        bodies.SetLinearAndAngularVelocity(body.id, v, v);
    }

    public void addForce(Body body, float x, float y, float z) {
        v.Set(x, y, z);
        bodies.AddForce(body.id, v, EActivation.Activate);
    }

    public void addImpulse(Body body, float x, float y, float z) {
        v.Set(x, y, z);
        bodies.AddImpulse(body.id, v);
    }

    public void addImpulse(Body body, float x, float y, float z, float atX, float atY, float atZ) {
        v.Set(x, y, z);
        w.Set(atX, atY, atZ);
        bodies.AddImpulse(body.id, v, w);
    }

    public boolean awake(Body body) {
        return body.moves && bodies.IsActive(body.id);
    }

    public void wake(Body body) {
        if (body.moves) {
            bodies.ActivateBody(body.id);
        }
    }

    public int awakeCount() {
        return system.GetNumActiveBodies(EBodyType.RigidBody);
    }

    /** Lists the awake bodies for {@link #listed}; returns how many there are. */
    public int listAwake() {
        system.GetActiveBodies(EBodyType.RigidBody, active);
        return active.size();
    }

    /** The {@link Body#index} of a body {@link #listAwake} found. */
    public int listed(int i) {
        return active.at(i).GetIndex();
    }

    public void setGravity(float x, float y, float z) {
        v.Set(x, y, z);
        system.SetGravity(v);
    }

    /** Makes finding pairs fast after many bodies were added at once. */
    public void optimize() {
        system.OptimizeBroadPhase();
    }

    public void step(float delta, int parts) {
        hits.begin();
        system.Update(delta, parts, temp, jobs);
        hits.end();
    }

    // ---- hits ---------------------------------------------------------------------------------------------------

    /** Notes the body's hits from this speed on, in m/s; 0 for none. */
    public void report(Body body, float speed) {
        float before = hits.asked(body.index);
        hits.ask(body.index, speed);
        asking += (speed > 0f ? 1 : 0) - (before > 0f ? 1 : 0);
        if (speed > 0f != before > 0f) {
            system.SetContactListener(asking > 0 ? HitListener.library() : ContactListener.NULL);
        }
    }

    /** The hits of the last step: for each {@link #hitFirst}, {@link #hitSecond} and {@link #hitNumber}. */
    public int hitCount() {
        return hits.count;
    }

    /** The index of one of the two bodies. */
    public int hitFirst(int hit) {
        return hits.first(hit);
    }

    public int hitSecond(int hit) {
        return hits.second(hit);
    }

    /** 0 to 2 the point, 3 to 5 the normal from the first body to the second, 6 the speed. */
    public float hitNumber(int hit, int number) {
        return hits.numbers[hit * HitListener.NUMBERS + number];
    }

    /** The speed from which the body with this index asked for its hits; 0 if it did not. */
    public float asked(int index) {
        return hits.asked(index);
    }

    /** Frees the scene. Every body must have been given to {@link #forget}, every zone to {@link #removeZone}. */
    public void close() {
        system.SetContactListener(ContactListener.NULL);
        queries.close();
        system.dispose();
        for (Shape shape : shared.values()) {
            shape.Release();
        }
        shared.clear();
        for (int i = owned.size() - 1; i >= 0; i--) {
            owned.get(i).dispose();
        }
        owned.clear();
    }

    /** Frees a body of a scene that is about to close, without waking others. */
    public void forget(Body body) {
        bodies.RemoveBody(body.id);
        bodies.DestroyBody(body.id);
        body.id.dispose();
    }

    // ---- shapes -------------------------------------------------------------------------------------------------

    /** A shape the caller must release once; null with {@link #error} when it cannot be made. */
    private Shape shape(ShapeData data) {
        Shape shape = data.key == null ? null : shared.get(data.key);
        if (shape != null) {
            shape.AddRef();
            return shape;
        }
        shape = base(data);
        if (shape != null && (data.offsetX != 0f || data.offsetY != 0f || data.offsetZ != 0f)) {
            v.Set(data.offsetX, data.offsetY, data.offsetZ);
            q.Set(0f, 0f, 0f, 1f);
            RotatedTranslatedShapeSettings moved = JoltNew.RotatedTranslatedShapeSettings(v, q, shape);
            Shape inner = shape;
            shape = create(moved);
            inner.Release();
        }
        if (shape != null && data.key != null) {
            shape.AddRef();
            shared.put(data.key, shape);
        }
        return shape;
    }

    private Shape base(ShapeData data) {
        Shape shape;
        switch (data.kind) {
            case BOX -> {
                v.Set(data.a, data.b, data.c);
                shape = new BoxShape(v, Math.min(EDGE, 0.2f * Math.min(data.a, Math.min(data.b, data.c))));
            }
            case SPHERE -> shape = new SphereShape(data.a);
            case CAPSULE -> {
                float straight = data.b / 2f - data.a;
                shape = straight > 1e-4f * data.a ? new CapsuleShape(straight, data.a) : new SphereShape(data.a);
            }
            case HULL -> {
                return hull(data.points);
            }
            default -> {
                return mesh(data.points, data.indices);
            }
        }
        shape.AddRef();
        return shape;
    }

    private Shape hull(float[] points) {
        ArrayVec3 list = new ArrayVec3();
        list.reserve(points.length / 3);
        for (int i = 0; i + 2 < points.length; i += 3) {
            v.Set(points[i], points[i + 1], points[i + 2]);
            list.push_back(v);
        }
        ConvexHullShapeSettings settings = new ConvexHullShapeSettings(list);
        list.dispose();
        return create(settings);
    }

    private Shape mesh(float[] points, int[] indices) {
        TriangleList list = new TriangleList();
        list.reserve(indices.length / 3);
        Vec3 a = JoltNew.Vec3();
        Vec3 b = JoltNew.Vec3();
        Vec3 c = JoltNew.Vec3();
        for (int i = 0; i + 2 < indices.length; i += 3) {
            set(a, points, indices[i]);
            set(b, points, indices[i + 1]);
            set(c, points, indices[i + 2]);
            Triangle triangle = new Triangle(a, b, c);
            list.push_back(triangle);
            triangle.dispose();
        }
        a.dispose();
        b.dispose();
        c.dispose();
        // Not JoltNew.MeshShapeSettings: what it returns can never be freed (S3-02).
        MeshShapeSettings settings = new MeshShapeSettings(list);
        list.dispose();
        return create(settings);
    }

    private static void set(Vec3 out, float[] points, int index) {
        out.Set(points[3 * index], points[3 * index + 1], points[3 * index + 2]);
    }

    /** Makes the shape the settings describe, disposes the settings, and returns it with one reference. */
    private Shape create(ShapeSettings settings) {
        ShapeResult result = settings.Create();
        Shape shape = null;
        if (result.IsValid()) {
            shape = Shape.native_new();
            shape.native_copy(result.Get());
            shape.AddRef();
        } else {
            error = "its shape cannot be made: " + (result.HasError() ? result.GetError().c_str() : "unknown reason");
        }
        settings.dispose();
        return shape;
    }
}
