package dev.ember3d.spike.s309;

import com.github.xpenatan.jParser.idl.IDLBase;
import java.util.ArrayList;
import java.util.List;
import jolt.Jolt;
import jolt.JoltLoader;
import jolt.JoltNew;
import jolt.core.Factory;
import jolt.core.JobSystemThreadPool;
import jolt.core.TempAllocatorImpl;
import jolt.enums.EActivation;
import jolt.enums.EMotionType;
import jolt.geometry.Triangle;
import jolt.geometry.TriangleList;
import jolt.math.Quat;
import jolt.math.Vec3;
import jolt.physics.PhysicsSystem;
import jolt.physics.body.BodyCreationSettings;
import jolt.physics.body.BodyID;
import jolt.physics.body.BodyInterface;
import jolt.physics.body.IgnoreMultipleBodiesFilter;
import jolt.physics.collision.DefaultObjectLayerFilter;
import jolt.physics.collision.ObjectLayerPairFilterTable;
import jolt.physics.collision.ShapeFilter;
import jolt.physics.collision.broadphase.BroadPhaseLayer;
import jolt.physics.collision.broadphase.BroadPhaseLayerInterfaceTable;
import jolt.physics.collision.broadphase.DefaultBroadPhaseLayerFilter;
import jolt.physics.collision.broadphase.ObjectVsBroadPhaseLayerFilterTable;
import jolt.physics.collision.shape.Shape;

/**
 * One physics scene of xJolt, copied from spike S3-02. Who frees what: an object made with {@code new} belongs to this class and is disposed in
 * {@link #close}, except shapes, which Jolt counts references of: they are kept with AddRef and let go with Release.
 * Objects returned by getters are views that the next call overwrites, so their numbers are copied out at once.
 */
final class JoltWorld implements AutoCloseable {

    static final float STEP = 1f / 60f;
    static final int STILL = 0;
    static final int MOVING = 1;
    private static boolean loaded;

    final PhysicsSystem system;
    final BodyInterface bodies;
    final TempAllocatorImpl temp;
    final JobSystemThreadPool jobs;
    final DefaultBroadPhaseLayerFilter broadFilter;
    final DefaultObjectLayerFilter layerFilter;
    final IgnoreMultipleBodiesFilter bodyFilter;
    final ShapeFilter shapeFilter;
    /** Reused for every read and write. */
    final Vec3 v = JoltNew.Vec3();
    final Vec3 w = JoltNew.Vec3();
    final Quat q = JoltNew.Quat(0f, 0f, 0f, 1f);
    final List<BodyID> ids = new ArrayList<>();

    private final List<IDLBase> owned = new ArrayList<>();
    private final List<Shape> shapes = new ArrayList<>();

    /** Loads the natives once for the process; returns the time it took in nanoseconds. */
    static long load() {
        if (loaded) {
            return 0L;
        }
        long t0 = System.nanoTime();
        Throwable[] failure = new Throwable[1];
        boolean[] ok = new boolean[1];
        JoltLoader.init((success, error) -> {
            ok[0] = success;
            failure[0] = error;
        });
        if (!ok[0]) {
            throw new IllegalStateException("xJolt's natives did not load", failure[0]);
        }
        Jolt.Init();
        Factory factory = JoltNew.Factory();
        Factory.set_sInstance(factory);
        Jolt.RegisterTypes();
        loaded = true;
        return System.nanoTime() - t0;
    }

    /** @param threads worker threads; 0 runs everything on the calling thread, -1 uses all cores */
    JoltWorld(int threads) {
        load();
        ObjectLayerPairFilterTable pairs = own(new ObjectLayerPairFilterTable(2));
        pairs.EnableCollision(STILL, MOVING);
        pairs.EnableCollision(MOVING, MOVING);
        BroadPhaseLayerInterfaceTable layers = own(new BroadPhaseLayerInterfaceTable(2, 2));
        layers.MapObjectToBroadPhaseLayer(STILL, own(new BroadPhaseLayer((short) 0)));
        layers.MapObjectToBroadPhaseLayer(MOVING, own(new BroadPhaseLayer((short) 1)));
        ObjectVsBroadPhaseLayerFilterTable versus = own(new ObjectVsBroadPhaseLayerFilterTable(layers, 2, pairs, 2));
        temp = own(JoltNew.TempAllocatorImpl(10 * 1024 * 1024));
        jobs = own(JoltNew.JobSystemThreadPool(2048, 8, threads));
        system = JoltNew.PhysicsSystem();
        system.Init(1024, 0, 4096, 2048, layers, versus, pairs);
        bodies = system.GetBodyInterface();
        broadFilter = own(new DefaultBroadPhaseLayerFilter(versus, MOVING));
        layerFilter = own(new DefaultObjectLayerFilter(pairs, MOVING));
        bodyFilter = own(new IgnoreMultipleBodiesFilter());
        shapeFilter = own(new ShapeFilter());
    }

    <T extends IDLBase> T own(T object) {
        owned.add(object);
        return object;
    }

    /** Keeps the shape until {@link #close}. */
    <T extends Shape> T shape(T shape) {
        shape.AddRef();
        shapes.add(shape);
        return shape;
    }

    /** Adds a body; returns its index in {@link #ids}. The rotation is taken from {@link #q}. */
    int body(Shape shape, float x, float y, float z, EMotionType motion, boolean sensor) {
        v.Set(x, y, z);
        BodyCreationSettings s = JoltNew.BodyCreationSettings(shape, v, q, motion,
                motion == EMotionType.Static ? STILL : MOVING);
        s.set_mIsSensor(sensor);
        s.set_mFriction(0.6f);
        BodyID made = bodies.CreateAndAddBody(s, EActivation.Activate);
        ids.add(new BodyID(made.GetIndexAndSequenceNumber()));
        s.dispose();
        return ids.size() - 1;
    }

    void noRotation() {
        q.Set(0f, 0f, 0f, 1f);
    }

    /** A triangle list from x, y, z of three corners per triangle; dispose it after making the shape. */
    static TriangleList triangles(float[] xyz) {
        TriangleList list = new TriangleList();
        list.reserve(xyz.length / 9);
        Vec3 a = JoltNew.Vec3();
        Vec3 b = JoltNew.Vec3();
        Vec3 c = JoltNew.Vec3();
        for (int i = 0; i < xyz.length; i += 9) {
            a.Set(xyz[i], xyz[i + 1], xyz[i + 2]);
            b.Set(xyz[i + 3], xyz[i + 4], xyz[i + 5]);
            c.Set(xyz[i + 6], xyz[i + 7], xyz[i + 8]);
            Triangle t = new Triangle(a, b, c);
            list.push_back(t);
            t.dispose();
        }
        a.dispose();
        b.dispose();
        c.dispose();
        return list;
    }

    void step() {
        system.Update(STEP, 1, temp, jobs);
    }

    /** Position and rotation of every body, seven numbers each. */
    void poses(float[] out) {
        for (int i = 0; i < ids.size() && i * 7 < out.length; i++) {
            bodies.GetPositionAndRotation(ids.get(i), v, q);
            int o = i * 7;
            out[o] = v.GetX();
            out[o + 1] = v.GetY();
            out[o + 2] = v.GetZ();
            out[o + 3] = q.GetX();
            out[o + 4] = q.GetY();
            out[o + 5] = q.GetZ();
            out[o + 6] = q.GetW();
        }
        noRotation();
    }

    @Override
    public void close() {
        for (BodyID b : ids) {
            bodies.RemoveBody(b);
            bodies.DestroyBody(b);
            b.dispose();
        }
        ids.clear();
        system.dispose();
        for (Shape s : shapes) {
            s.Release();
        }
        shapes.clear();
        for (int i = owned.size() - 1; i >= 0; i--) {
            owned.get(i).dispose();
        }
        owned.clear();
        v.dispose();
        w.dispose();
        q.dispose();
    }
}
