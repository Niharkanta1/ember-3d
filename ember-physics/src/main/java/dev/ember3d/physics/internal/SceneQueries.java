package dev.ember3d.physics.internal;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.github.xpenatan.jParser.idl.IDLBase;
import java.util.ArrayList;
import java.util.List;
import jolt.JoltNew;
import jolt.RRayCast;
import jolt.enums.EBackFaceMode;
import jolt.math.Mat44;
import jolt.math.Quat;
import jolt.math.Vec3;
import jolt.physics.PhysicsSystem;
import jolt.physics.body.BodyID;
import jolt.physics.body.BodyInterface;
import jolt.physics.body.IgnoreMultipleBodiesFilter;
import jolt.physics.collision.ArrayCollideShapeResult;
import jolt.physics.collision.CastShapeClosestHitCollisionCollector;
import jolt.physics.collision.CollideShapeAllHitCollisionCollector;
import jolt.physics.collision.CollideShapeSettings;
import jolt.physics.collision.DefaultObjectLayerFilter;
import jolt.physics.collision.NarrowPhaseQuery;
import jolt.physics.collision.ObjectLayerFilter;
import jolt.physics.collision.RShapeCast;
import jolt.physics.collision.RayCastResult;
import jolt.physics.collision.ShapeFilter;
import jolt.physics.collision.broadphase.BroadPhaseLayerFilter;
import jolt.physics.collision.broadphase.DefaultBroadPhaseLayerFilter;
import jolt.physics.collision.broadphase.ObjectVsBroadPhaseLayerFilterTable;
import jolt.physics.collision.shape.BoxShape;
import jolt.physics.collision.shape.CapsuleShape;
import jolt.physics.collision.shape.Shape;
import jolt.physics.collision.shape.ShapeCastResult;
import jolt.physics.collision.shape.ShapeCastSettings;
import jolt.physics.collision.shape.SphereShape;

/**
 * Rays, casts of shapes and overlaps of a {@link PhysicsScene} (F3-061). Results are read from the public fields after
 * a call. A body is named by its {@link PhysicsScene.Body#index}.
 */
public final class SceneQueries {

    /** A shape in space that finds the moving bodies in it, and is no body itself. */
    public static final class Zone {
        final Shape shape;
        final ObjectLayerFilter layers;
        /** The shape's centre of mass, which the library places shapes by, from the entity's origin. */
        final Vector3 centre;
        /** Where the centre of mass is and how it is turned. */
        final Mat44 place = JoltNew.Mat44();

        Zone(Shape shape, ObjectLayerFilter layers) {
            this.shape = shape;
            this.layers = layers;
            Vec3 c = shape.GetCenterOfMass();
            centre = new Vector3(c.GetX(), c.GetY(), c.GetZ());
        }
    }

    private record Capsule(float radius, float height, Shape shape) {
    }

    private static final int CAPSULES_KEPT = 8;
    private static final Quaternion UPRIGHT = new Quaternion();

    /** 0 to 1 along the cast. */
    public float fraction;
    /** The point on the surface hit. */
    public final Vector3 point = new Vector3();
    /** Out of the surface hit, against the cast; length 1. */
    public final Vector3 normal = new Vector3();

    private final List<IDLBase> owned = new ArrayList<>();
    private final Layers layers;
    private final NarrowPhaseQuery query;
    private final BodyInterface bodies;
    private final BroadPhaseLayerFilter allBroad;
    private final ObjectLayerFilter allLayers;
    private final BroadPhaseLayerFilter movingBroad;
    private final IgnoreMultipleBodiesFilter ignore;
    private final ShapeFilter parts;
    private final RRayCast ray;
    /** The ray's own start and way, written in place: a shooter casts hundreds of rays a step. */
    private final Vec3 rayFrom;
    private final Vec3 rayWay;
    private final RayCastResult rayHit;
    private boolean rayHasHit;
    private final ShapeCastSettings castSettings;
    private final CollideShapeSettings overlapSettings;
    private final CollideShapeAllHitCollisionCollector overlapping;
    /** A ball and a box of half size 1, scaled for each call. */
    private final Shape ball;
    private final Shape box;
    private final List<Capsule> capsules = new ArrayList<>();
    private final Vec3 from;
    private final Vec3 way;
    private final Vec3 scale;
    private final Vec3 zero;
    private final Vec3 one;
    private final Quat turn;
    private final Vector3 offset = new Vector3();
    /** The body {@link #ignore} has, or the first of several; null for none. */
    private PhysicsScene.Body ignored;
    private boolean ignoringMore;
    private final ArrayCollideShapeResult found;

    SceneQueries(PhysicsSystem system, BodyInterface bodies, Layers layers,
            ObjectVsBroadPhaseLayerFilterTable versus, BroadPhaseLayerFilter movingBroad) {
        this.bodies = bodies;
        this.layers = layers;
        this.movingBroad = movingBroad;
        query = system.GetNarrowPhaseQueryNoLock();   // one thread, so nothing to lock
        allBroad = own(new DefaultBroadPhaseLayerFilter(versus, Layers.QUERY));
        allLayers = own(new DefaultObjectLayerFilter(layers.pairs, Layers.QUERY));
        ignore = own(new IgnoreMultipleBodiesFilter());
        parts = own(new ShapeFilter());
        from = own(JoltNew.Vec3());
        way = own(JoltNew.Vec3());
        scale = own(JoltNew.Vec3());
        zero = own(JoltNew.Vec3());
        zero.Set(0f, 0f, 0f);
        one = own(JoltNew.Vec3());
        one.Set(1f, 1f, 1f);
        turn = own(JoltNew.Quat(0f, 0f, 0f, 1f));
        ray = own(new RRayCast());
        rayFrom = ray.get_mOrigin();
        rayWay = ray.get_mDirection();
        rayHit = own(new RayCastResult());
        castSettings = own(new ShapeCastSettings());
        castSettings.set_mBackFaceModeTriangles(EBackFaceMode.CollideWithBackFaces);   // as rays do
        castSettings.set_mReturnDeepestPoint(true);
        overlapSettings = own(new CollideShapeSettings());
        overlapSettings.set_mBackFaceMode(EBackFaceMode.CollideWithBackFaces);
        overlapping = own(new CollideShapeAllHitCollisionCollector());
        found = overlapping.get_mHits();   // always the same list
        ball = new SphereShape(1f);
        ball.AddRef();
        box = new BoxShape(one, 0f);
        box.AddRef();
    }

    private <T extends IDLBase> T own(T object) {
        owned.add(object);
        return object;
    }

    /** The next casts leave out this body; null for none. */
    public void ignore(PhysicsScene.Body body) {
        if (body == ignored && !ignoringMore) {
            return;   // as the shots of one shooter ask, one after the other
        }
        if (ignored != null) {
            ignore.Clear();
        }
        ignored = body;
        ignoringMore = false;
        if (body != null) {
            ignore.IgnoreBody(body.id);
        }
    }

    /** The next casts leave out this body as well as the one given to {@link #ignore}. */
    public void ignoreToo(PhysicsScene.Body body) {
        ignoringMore = true;
        ignore.IgnoreBody(body.id);
    }

    // ---- casts --------------------------------------------------------------------------------------------------

    /** The first body between {@code start} and {@code start + path}; its index, or -1. */
    public int ray(Vector3 start, Vector3 path, int mask) {
        layers.query(mask);
        rayFrom.Set(start.x, start.y, start.z);
        rayWay.Set(path.x, path.y, path.z);
        if (rayHasHit) {
            rayHit.Reset();   // a miss leaves it as it was
        }
        rayHasHit = query.CastRay(ray, rayHit, allBroad, allLayers, ignore);
        if (!rayHasHit) {
            return -1;
        }
        fraction = rayHit.get_mFraction();
        point.set(path).scl(fraction).add(start);
        from.Set(point.x, point.y, point.z);
        BodyID id = rayHit.get_mBodyID();
        int index = id.GetIndex();
        Vec3 n = bodies.GetTransformedShape(id).GetWorldSpaceSurfaceNormal(rayHit.get_mSubShapeID2(), from);
        normal.set(n.GetX(), n.GetY(), n.GetZ());
        if (normal.dot(path) > 0f) {
            normal.scl(-1f);   // the back of a triangle, or from inside
        }
        return index;
    }

    /** The first body a ball touches on its way; its index, or -1. */
    public int castBall(Vector3 start, float radius, Vector3 path, int mask) {
        scale.Set(radius, radius, radius);
        return cast(ball, start, UPRIGHT, path, mask);
    }

    public int castBox(Vector3 start, Vector3 halfExtents, Quaternion rotation, Vector3 path, int mask) {
        scale.Set(halfExtents.x, halfExtents.y, halfExtents.z);
        return cast(box, start, rotation, path, mask);
    }

    public int castCapsule(Vector3 start, float radius, float height, Quaternion rotation, Vector3 path, int mask) {
        Shape shape = capsule(radius, height);
        return cast(shape, start, rotation, path, mask);
    }

    /** Casts a shape of size {@link #scale}. */
    private int cast(Shape shape, Vector3 start, Quaternion rotation, Vector3 path, int mask) {
        layers.query(mask);
        from.Set(start.x, start.y, start.z);
        turn.Set(rotation.x, rotation.y, rotation.z, rotation.w);
        way.Set(path.x, path.y, path.z);
        // Neither of the two can be used again: one has no setters, and the other's Reset keeps the old hit.
        RShapeCast cast = new RShapeCast(shape, scale, Mat44.sRotationTranslation(turn, from), way);
        CastShapeClosestHitCollisionCollector closest = new CastShapeClosestHitCollisionCollector();
        query.CastShape(cast, castSettings, zero, closest, allBroad, allLayers, ignore, parts);
        int index = -1;
        if (closest.HadHit()) {
            ShapeCastResult hit = closest.get_mHit();
            index = hit.get_mBodyID2().GetIndex();
            fraction = hit.get_mFraction();
            Vec3 p = hit.get_mContactPointOn2();
            point.set(p.GetX(), p.GetY(), p.GetZ());
            Vec3 into = hit.get_mPenetrationAxis();
            normal.set(-into.GetX(), -into.GetY(), -into.GetZ());
            if (normal.len2() < 1e-12f) {
                normal.set(path).scl(-1f);
            }
            normal.nor();
        }
        closest.dispose();
        cast.dispose();
        return index;
    }

    // ---- overlaps -----------------------------------------------------------------------------------------------

    /** Finds what overlaps a ball; returns how many results {@link #found} has. A body may be there several times. */
    public int overlapBall(Vector3 centre, float radius, int mask) {
        scale.Set(radius, radius, radius);
        return overlap(ball, centre, UPRIGHT, mask);
    }

    public int overlapBox(Vector3 centre, Vector3 halfExtents, Quaternion rotation, int mask) {
        scale.Set(halfExtents.x, halfExtents.y, halfExtents.z);
        return overlap(box, centre, rotation, mask);
    }

    public int overlapCapsule(Vector3 centre, float radius, float height, Quaternion rotation, int mask) {
        Shape shape = capsule(radius, height);
        return overlap(shape, centre, rotation, mask);
    }

    private int overlap(Shape shape, Vector3 centre, Quaternion rotation, int mask) {
        layers.query(mask);
        from.Set(centre.x, centre.y, centre.z);
        turn.Set(rotation.x, rotation.y, rotation.z, rotation.w);
        return overlap(shape, scale, Mat44.sRotationTranslation(turn, from), allBroad, allLayers);
    }

    /** Puts a zone where its entity is. */
    public void place(Zone zone, Vector3 position, Quaternion rotation) {
        offset.set(zone.centre);
        rotation.transform(offset).add(position);
        from.Set(offset.x, offset.y, offset.z);
        turn.Set(rotation.x, rotation.y, rotation.z, rotation.w);
        zone.place.Set(Mat44.sRotationTranslation(turn, from));
    }

    /** Finds the moving bodies in a zone. */
    public int overlapZone(Zone zone) {
        return overlap(zone.shape, one, zone.place, movingBroad, zone.layers);
    }

    private int overlap(Shape shape, Vec3 size, Mat44 place, BroadPhaseLayerFilter broad, ObjectLayerFilter filter) {
        ignore(null);
        found.clear();
        query.CollideShape(shape, size, place, overlapSettings, zero, overlapping, broad, filter, ignore, parts);
        return found.size();
    }

    /** The index of a body the last overlap found. */
    public int found(int i) {
        return found.at(i).get_mBodyID2().GetIndex();
    }

    // ---- shapes -------------------------------------------------------------------------------------------------

    /** A capsule, kept for the next calls; sets {@link #scale} to fit. */
    private Shape capsule(float radius, float height) {
        float straight = height / 2f - radius;
        if (!(straight > 1e-4f * radius)) {
            scale.Set(radius, radius, radius);
            return ball;
        }
        scale.Set(1f, 1f, 1f);
        for (int i = 0; i < capsules.size(); i++) {
            Capsule c = capsules.get(i);
            if (c.radius == radius && c.height == height) {
                return c.shape;
            }
        }
        if (capsules.size() == CAPSULES_KEPT) {
            capsules.remove(0).shape.Release();
        }
        Shape shape = new CapsuleShape(straight, radius);
        shape.AddRef();
        capsules.add(new Capsule(radius, height, shape));
        return shape;
    }

    void close() {
        for (Capsule c : capsules) {
            c.shape.Release();
        }
        capsules.clear();
        ball.Release();
        box.Release();
        for (int i = owned.size() - 1; i >= 0; i--) {
            owned.get(i).dispose();
        }
        owned.clear();
    }
}
