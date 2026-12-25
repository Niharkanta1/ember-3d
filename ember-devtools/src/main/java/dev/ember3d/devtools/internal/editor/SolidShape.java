package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.PrefabJson;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.Picking;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The boxes that a moving thing is made of (F3-169), seen from its place: moving it moves none of these numbers. A body
 * or collider says how large a thing is, else the box round its model.
 */
record SolidShape(List<Box> boxes) {

    static final SolidShape NONE = new SolidShape(List.of());
    /** More than these count as one box round all of them. */
    static final int MOST = 200;
    private static final String BODY = "RigidBody";   // ember-physics, which this module does not know

    /** A turned box. @param half along its own axes, which have the length 1 */
    record Box(Vector3 middle, Vector3 x, Vector3 y, Vector3 z, Vector3 half) {

        Vector3 axis(int i) {
            return i == 0 ? x : i == 1 ? y : z;
        }

        /** Half of how far it reaches along a direction. */
        float reach(Vector3 way) {
            return Math.abs(x.dot(way)) * half.x + Math.abs(y.dot(way)) * half.y + Math.abs(z.dot(way)) * half.z;
        }

        /** A box in the space of {@code pose}, which may scale it. */
        static Box of(BoundingBox local, Matrix4 pose, Vector3 from) {
            float[] m = pose.val;
            Vector3 x = new Vector3(m[Matrix4.M00], m[Matrix4.M10], m[Matrix4.M20]);
            Vector3 y = new Vector3(m[Matrix4.M01], m[Matrix4.M11], m[Matrix4.M21]);
            Vector3 z = new Vector3(m[Matrix4.M02], m[Matrix4.M12], m[Matrix4.M22]);
            Vector3 half = local.getDimensions(new Vector3()).scl(0.5f).scl(x.len(), y.len(), z.len());
            return new Box(local.getCenter(new Vector3()).mul(pose).sub(from), x.nor(), y.nor(), z.nor(), half);
        }
    }

    /** @param from the place the boxes are seen from */
    static SolidShape of(World world, IntArray entities, Vector3 from, Picking picking, ComponentRegistry registry) {
        List<Box> boxes = new ArrayList<>();
        Set<Integer> bodies = new HashSet<>();
        BoundingBox box = new BoundingBox();
        Matrix4 pose = new Matrix4();
        Class<?> physics = null;
        for (Class<?> type : registry == null ? List.<Class<?>>of() : registry.types()) {
            physics = type.getSimpleName().equals(BODY) ? type : physics;
        }
        for (int i = 0; i < entities.size; i++) {   // parents come before what is below them
            int e = entities.get(i);
            if (bodies.contains(world.has(e, Transform.class) ? world.transforms().getParent(e) : World.NONE)) {
                bodies.add(e);   // its body stands for all of it
                continue;
            }
            boolean model = world.has(e, Model.class) && world.get(e, Model.class).visible
                    && picking.localBounds(world, e, box, pose) && pose.det3x3() != 0f;
            Box body = body(world, e, physics, registry);
            if (body == null) {
                body = collider(world, e, model ? Box.of(box, pose, Vector3.Zero) : null);
            }
            if (body != null) {
                bodies.add(e);
                body.middle().sub(from);
                boxes.add(body);
            } else if (model) {
                boxes.add(Box.of(box, pose, from));
            }
        }
        SolidShape all = new SolidShape(List.copyOf(boxes));
        return boxes.size() <= MOST ? all : all.around();
    }

    /** A planar collider: as wide as it says and as high as the model, as most colliders keep their first height. */
    private static Box collider(World world, int e, Box model) {
        Collider c = world.get(e, Collider.class);
        if (c == null || c.trigger || c.shape == Collider.Shape.POLYGON) {
            return null;
        }
        Quaternion turn = world.transforms().getWorldRotation(e, new Quaternion());
        Vector3 at = world.transforms().getWorldPosition(e, new Vector3());
        Vector3 scale = world.transforms().getWorldMatrix(e, new Matrix4()).getScale(new Vector3());
        Vector3 z = turn.transform(new Vector3(0f, 0f, 1f));
        z.y = 0f;
        if (z.isZero(1e-4f)) {
            return null;
        }
        z.nor();
        Vector3 x = new Vector3(z.z, 0f, -z.x);
        float low = model == null ? at.y + c.minY : model.middle().y - model.reach(Vector3.Y);
        float high = model == null ? at.y + c.maxY : model.middle().y + model.reach(Vector3.Y);
        boolean circle = c.shape == Collider.Shape.CIRCLE;
        float radius = c.radius * Math.max(scale.x, scale.z);
        Vector3 middle = new Vector3(at).mulAdd(x, c.offsetX * scale.x).mulAdd(z, c.offsetZ * scale.z);
        middle.y = (low + high) / 2f;
        return new Box(middle, x, new Vector3(0f, 1f, 0f), z, new Vector3(circle ? radius : c.halfX * scale.x,
                (high - low) / 2f, circle ? radius : c.halfZ * scale.z));
    }

    /** A body of a simple shape; those made of a model's parts are as large as the model. */
    private static Box body(World world, int e, Class<?> type, ComponentRegistry registry) {
        Object body = type == null ? null : world.get(e, type);
        if (body == null) {
            return null;
        }
        Map<String, JsonValue> fields = PrefabJson.fields(body, BODY, registry);
        if (fields.get("trigger") != null && fields.get("trigger").asBoolean() || fields.get("shape") == null) {
            return null;
        }
        Vector3 scale = world.transforms().getWorldMatrix(e, new Matrix4()).getScale(new Vector3());
        float across = fields.get("radius").asFloat() * Math.max(scale.x, scale.z);
        float ball = Math.max(across, fields.get("radius").asFloat() * scale.y);
        Vector3 half = switch (fields.get("shape").asString()) {
            case "BOX" -> vector(fields.get("halfExtents")).scl(scale);
            case "SPHERE" -> new Vector3(ball, ball, ball);
            case "CAPSULE", "CYLINDER" ->
                    new Vector3(across, fields.get("height").asFloat() / 2f * scale.y, across);
            default -> null;
        };
        if (half == null) {
            return null;
        }
        Quaternion turn = world.transforms().getWorldRotation(e, new Quaternion());
        Vector3 middle = turn.transform(vector(fields.get("offset")).scl(scale)).add(world.transforms().getWorldPosition(e,
                new Vector3()));
        return new Box(middle, turn.transform(new Vector3(1f, 0f, 0f)), turn.transform(new Vector3(0f, 1f, 0f)),
                turn.transform(new Vector3(0f, 0f, 1f)), half);
    }

    private static Vector3 vector(JsonValue v) {
        return v == null ? new Vector3() : new Vector3(v.getFloat(0), v.getFloat(1), v.getFloat(2));
    }

    boolean isEmpty() {
        return boxes.isEmpty();
    }

    /** From its place to its side that way: how far off a surface it has to be. */
    float reach(Vector3 way) {
        float most = -Float.MAX_VALUE;
        for (Box box : boxes) {
            most = Math.max(most, box.middle().dot(way) + box.reach(way));
        }
        return most;
    }

    /** The longest side of its largest box: no thing is pushed further out of another. */
    float largest() {
        float most = 0f;
        for (Box box : boxes) {
            most = Math.max(most, 2f * Math.max(box.half().x, Math.max(box.half().y, box.half().z)));
        }
        return most;
    }

    /** The box round it along the world's axes, seen from its place. */
    BoundingBox bounds() {
        return new BoundingBox(new Vector3(-reach(new Vector3(-1f, 0f, 0f)), -reach(new Vector3(0f, -1f, 0f)),
                -reach(new Vector3(0f, 0f, -1f))), new Vector3(reach(Vector3.X), reach(Vector3.Y), reach(Vector3.Z)));
    }

    private SolidShape around() {
        return new SolidShape(List.of(Box.of(bounds(), new Matrix4(), Vector3.Zero)));
    }

    /** The boxes as lines, for a thing whose place is {@code at}. */
    void draw(DebugOverlay debug, Vector3 at, Color color) {
        for (Box b : boxes) {
            float[] pose = {b.x().x, b.x().y, b.x().z, 0f, b.y().x, b.y().y, b.y().z, 0f, b.z().x, b.z().y, b.z().z, 0f,
                b.middle().x + at.x, b.middle().y + at.y, b.middle().z + at.z, 1f};
            debug.box(new BoundingBox(new Vector3(b.half()).scl(-1f), b.half()), new Matrix4(pose), color);
        }
    }

    /** The same turned round its place. */
    SolidShape turned(Quaternion by) {
        return by.isIdentity() ? this : new SolidShape(boxes.stream().map(b -> new Box(
                by.transform(new Vector3(b.middle())), by.transform(new Vector3(b.x())),
                by.transform(new Vector3(b.y())), by.transform(new Vector3(b.z())), b.half())).toList());
    }
}
