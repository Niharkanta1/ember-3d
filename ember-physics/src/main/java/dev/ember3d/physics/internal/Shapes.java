package dev.ember3d.physics.internal;

import com.github.xpenatan.jparser.idl.helper.IDLUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import jolt.JoltNew;
import jolt.geometry.AABox;
import jolt.geometry.Triangle;
import jolt.geometry.TriangleList;
import jolt.math.ArrayFloat;
import jolt.math.ArrayVec3;
import jolt.math.Quat;
import jolt.math.Vec3;
import jolt.physics.collision.shape.BoxShape;
import jolt.physics.collision.shape.CapsuleShape;
import jolt.physics.collision.shape.ConvexHullShapeSettings;
import jolt.physics.collision.shape.CylinderShape;
import jolt.physics.collision.shape.HeightFieldShapeSettings;
import jolt.physics.collision.shape.MeshShapeSettings;
import jolt.physics.collision.shape.RotatedTranslatedShapeSettings;
import jolt.physics.collision.shape.Shape;
import jolt.physics.collision.shape.ShapeGetTriangles;
import jolt.physics.collision.shape.ShapeResult;
import jolt.physics.collision.shape.ShapeSettings;
import jolt.physics.collision.shape.SphereShape;
import jolt.physics.collision.shape.StaticCompoundShapeSettings;

/**
 * Makes the library's shapes from plain numbers and shares those with equal keys (F3-060). Shapes are counted by the
 * library: kept with AddRef, let go with Release and never disposed.
 */
final class Shapes {

    /** The round edge the library gives boxes; thin boxes need a smaller one. */
    static final float EDGE = 0.05f;
    /** The round edge of cylinders (F3-076). */
    static final float CYLINDER_EDGE = 0.02f;
    /** The library's block size for height fields; the samples per side are padded to a multiple of it. */
    static final int BLOCK = 2;
    /** The library's height for "nothing here" (cNoCollisionValue, the largest float). */
    static final float NO_COLLISION = Float.MAX_VALUE;

    /** Why the last {@link #shape} returned null. */
    String error;
    private final Map<Object, Shape> shared = new HashMap<>();
    private final Vec3 v = JoltNew.Vec3();
    private final Quat q = JoltNew.Quat(0f, 0f, 0f, 1f);

    /** Lets the shared shapes go. */
    void close() {
        for (Shape shape : shared.values()) {
            shape.Release();
        }
        shared.clear();
        v.dispose();
        q.dispose();
    }

    /**
     * The surface of the smallest convex form around some points, as the library makes it: nine numbers per triangle,
     * or null with {@link #error}.
     */
    float[] hullTriangles(float[] points) {
        Shape hull = hull(points);
        if (hull == null) {
            return null;
        }
        Vec3 far = JoltNew.Vec3();
        far.Set(1e6f, 1e6f, 1e6f);
        v.Set(-1e6f, -1e6f, -1e6f);
        AABox everything = new AABox(v, far);
        Vec3 centre = hull.GetCenterOfMass();
        v.Set(centre.GetX(), centre.GetY(), centre.GetZ());
        far.Set(1f, 1f, 1f);
        q.Set(0f, 0f, 0f, 1f);
        ShapeGetTriangles triangles = new ShapeGetTriangles(hull, everything, v, q, far);
        int bytes = triangles.GetVerticesSize();
        float[] out = new float[bytes / 4];
        if (bytes > 0) {
            ByteBuffer buffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
            IDLUtils.copyToByteBuffer(triangles.GetVerticesData(), buffer, 0, bytes);
            buffer.asFloatBuffer().get(out);
        }
        triangles.dispose();
        everything.dispose();
        far.dispose();
        hull.Release();
        return out;
    }

    /** A shape the caller must release once; null with {@link #error} when it cannot be made. */
    Shape shape(ShapeData data) {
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
            case BOX -> shape = box(data.a, data.b, data.c);
            case SPHERE -> shape = new SphereShape(data.a);
            case CAPSULE -> {
                float straight = data.b / 2f - data.a;
                shape = straight > 1e-4f * data.a ? new CapsuleShape(straight, data.a) : new SphereShape(data.a);
            }
            case CYLINDER -> shape = new CylinderShape(data.b / 2f, data.a,
                    Math.min(CYLINDER_EDGE, 0.5f * Math.min(data.a, data.b / 2f)));
            case HEIGHT_FIELD -> {
                return heightField(data);
            }
            case HULL -> {
                return hull(data.points);
            }
            case BOXES -> {
                return boxes(data);
            }
            case HULLS -> {
                return hulls(data);
            }
            default -> {
                return mesh(data.points, data.indices);
            }
        }
        shape.AddRef();
        return shape;
    }

    /**
     * Ground from heights (F3-076). The library needs a multiple of its block size per side; the samples beyond the
     * given ones are "no collision", so the ground ends where its heights end.
     */
    private Shape heightField(ShapeData data) {
        int n = data.samples;
        int padded = (n + BLOCK - 1) / BLOCK * BLOCK;
        HeightFieldShapeSettings settings = new HeightFieldShapeSettings();
        settings.set_mSampleCount(padded);
        settings.set_mBlockSize(BLOCK);
        v.Set(data.a, data.b, data.c);
        settings.set_mScale(v);
        ArrayFloat samples = settings.get_mHeightSamples();
        samples.reserve(padded * padded);
        float[] heights = data.heights;
        for (int z = 0; z < padded; z++) {
            for (int x = 0; x < padded; x++) {
                float h = x < n && z < n ? heights[z * n + x] : Float.NaN;
                samples.push_back(Float.isNaN(h) ? NO_COLLISION : h);
            }
        }
        return create(settings);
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

    private BoxShape box(float x, float y, float z) {
        v.Set(x, y, z);
        return new BoxShape(v, Math.min(EDGE, 0.2f * Math.min(x, Math.min(y, z))));
    }

    /** Boxes, and triangles if there are any, as one shape (F3-109). */
    private Shape boxes(ShapeData data) {
        StaticCompoundShapeSettings settings = new StaticCompoundShapeSettings();
        q.Set(0f, 0f, 0f, 1f);
        float[] b = data.boxes;
        for (int i = 0; i < b.length; i += 6) {
            Shape part = box(b[i + 3], b[i + 4], b[i + 5]);
            part.AddRef();
            v.Set(b[i], b[i + 1], b[i + 2]);
            settings.AddShape(v, q, part);
            part.Release();   // the settings, and then the whole, keep it
        }
        if (data.indices.length > 0) {
            Shape part = mesh(data.points, data.indices);
            if (part == null) {
                settings.dispose();
                return null;
            }
            v.Set(0f, 0f, 0f);
            settings.AddShape(v, q, part);
            part.Release();
        }
        return create(settings);
    }

    /** Hulls that are one shape, each where its points are. */
    private Shape hulls(ShapeData data) {
        if (data.parts.length == 1) {
            return hull(data.parts[0]);
        }
        StaticCompoundShapeSettings settings = new StaticCompoundShapeSettings();
        q.Set(0f, 0f, 0f, 1f);
        Vec3 origin = JoltNew.Vec3();   // hull() uses v
        origin.Set(0f, 0f, 0f);
        boolean good = true;
        for (int i = 0; i < data.parts.length && good; i++) {
            Shape part = hull(data.parts[i]);
            good = part != null && part.GetVolume() > 1e-9f;
            if (good) {
                settings.AddShape(origin, q, part);
            } else {
                error = "node \"" + data.partNames[i] + "\" of its model "
                        + (part == null ? "has no hull: " + error : "is flat and has no volume");
            }
            if (part != null) {
                part.Release();   // the settings, and then the whole, keep it
            }
        }
        origin.dispose();
        if (!good) {
            settings.dispose();
            return null;
        }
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
