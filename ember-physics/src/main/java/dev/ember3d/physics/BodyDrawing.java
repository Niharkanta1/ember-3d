package dev.ember3d.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.internal.Outline;
import dev.ember3d.physics.internal.ShapeData;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws the shapes of bodies in the dev tools and the editor (F3-062): static ones grey, kinematic blue, dynamic green
 * and triggers yellow. Reads the component and not the physics, so it works without a {@link Physics}.
 */
final class BodyDrawing implements ComponentDrawing<RigidBody> {

    static final Color STATIC = new Color(0.75f, 0.75f, 0.75f, 1f);
    static final Color KINEMATIC = new Color(0.35f, 0.6f, 1f, 1f);
    static final Color DYNAMIC = new Color(0.4f, 1f, 0.4f, 1f);
    /** As the dev tools draw the triggers of planar collision. */
    static final Color TRIGGER = new Color(1f, 0.8f, 0.2f, 1f);

    /** Everything the lines of a hull or mesh depend on; arrays count as the same one, not by their numbers. */
    private record Key(RigidBody.Shape shape, boolean still, boolean trigger, String model, String node,
            float[] vertices, int[] indices, float sx, float sy, float sz, float ox, float oy, float oz) {
    }

    /** The lines, or why there are none. */
    private record Lines(float[] points, String error, long made) {
    }

    /** A size drawn while it is dragged leaves its lines here; enough for a level. */
    private static final int MOST = 1000;
    /** How long an error counts before the model is looked at again: it may have been loaded since. */
    private static final long RETRY_NANOS = 1_000_000_000L;
    private static final int ROUND = 24;
    /** Lines of a height field's grid along each side, at most. */
    private static final int GRID_LINES = 32;

    private final Map<Key, Lines> known = new HashMap<>();
    private final Outline outline = new Outline();
    private Assets from;
    private int generation;
    private ShapeReader reader;

    private final Vector3 position = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private final Vector3 scale = new Vector3();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private DebugOverlay debug;
    private Color color;

    @Override
    public String draw(World world, int entity, RigidBody body, Assets assets, DebugOverlay debug) {
        Transform transform = world.get(entity, Transform.class);
        if (transform == null) {
            return "RigidBody needs a Transform";
        }
        if (body.shape == null || body.type == null) {
            return "RigidBody." + (body.shape == null ? "shape" : "type") + " is null";
        }
        if (body.trigger && body.type == RigidBody.Type.DYNAMIC) {
            return Physics.NO_DYNAMIC_TRIGGER;
        }
        if (reader == null || from != assets || generation != assets.generation()) {
            from = assets;
            generation = assets.generation();
            reader = new ShapeReader(assets);
            known.clear();
        }
        world.transforms().getWorldPosition(entity, position);
        world.transforms().getWorldRotation(entity, rotation);
        Physics.worldScale(world, transform, scale);
        this.debug = debug;
        color = body.trigger ? TRIGGER : body.type == RigidBody.Type.STATIC ? STATIC
                : body.type == RigidBody.Type.KINEMATIC ? KINEMATIC : DYNAMIC;
        if (body.shape == RigidBody.Shape.HULL || body.shape == RigidBody.Shape.HULLS
                || body.shape == RigidBody.Shape.MESH) {
            Lines lines = lines(body);
            if (lines.error != null) {
                return lines.error;
            }
            float[] p = lines.points;
            for (int i = 0; i < p.length; i += 6) {
                line(p[i], p[i + 1], p[i + 2], p[i + 3], p[i + 4], p[i + 5]);
            }
            return null;
        }
        ShapeData shape = reader.read(body, scale);
        if (shape == null) {
            return reader.error;
        }
        a.set(shape.offsetX, shape.offsetY, shape.offsetZ);
        position.add(rotation.transform(a));
        switch (shape.kind) {
            case BOX -> box(shape.a, shape.b, shape.c);
            case SPHERE -> capsule(shape.a, 0f);
            case CYLINDER -> cylinder(shape.a, shape.b / 2f);
            case HEIGHT_FIELD -> grid(shape);
            case BOXES -> boxes(shape);
            default -> capsule(shape.a, Math.max(0f, shape.b / 2f - shape.a));
        }
        return null;
    }

    private Lines lines(RigidBody c) {
        Key key = new Key(c.shape, c.type == RigidBody.Type.STATIC, c.trigger, c.model, c.node, c.vertices, c.indices,
                scale.x, scale.y, scale.z, c.offset.x, c.offset.y, c.offset.z);
        Lines lines = known.get(key);
        if (lines == null || lines.error != null && System.nanoTime() - lines.made > RETRY_NANOS) {
            ShapeData shape = reader.read(c, scale);
            float[] points = shape == null ? null : outline.of(shape);
            lines = new Lines(points, points != null ? null : shape == null ? reader.error : outline.error,
                    System.nanoTime());
            if (known.size() >= MOST) {
                known.clear();
            }
            known.put(key, lines);
        }
        return lines;
    }

    private void box(float x, float y, float z) {
        for (int i = -1; i <= 1; i += 2) {
            for (int j = -1; j <= 1; j += 2) {
                line(-x, i * y, j * z, x, i * y, j * z);
                line(i * x, -y, j * z, i * x, y, j * z);
                line(i * x, j * y, -z, i * x, j * y, z);
            }
        }
    }

    private void boxes(ShapeData shape) {
        float[] s = shape.boxes;
        Vector3 at = new Vector3(position);
        for (int i = 0; i < s.length; i += 6) {
            position.set(at).add(rotation.transform(a.set(s[i], s[i + 1], s[i + 2])));
            box(s[i + 3], s[i + 4], s[i + 5]);
        }
        position.set(at);
        for (int i = 0; i + 2 < shape.indices.length; i += 3) {
            for (int k = 0; k < 3; k++) {
                int from = shape.indices[i + k] * 3;
                int to = shape.indices[i + (k + 1) % 3] * 3;
                float[] p = shape.points;
                line(p[from], p[from + 1], p[from + 2], p[to], p[to + 1], p[to + 2]);
            }
        }
    }

    /** Rings at both ends of the straight part, and an outline in each upright plane; without one, a ball. */
    private void capsule(float radius, float straight) {
        for (int i = 0; i < ROUND; i++) {
            float c = radius * MathUtils.cosDeg(i * 360f / ROUND);
            float s = radius * MathUtils.sinDeg(i * 360f / ROUND);
            float d = radius * MathUtils.cosDeg((i + 1) * 360f / ROUND);
            float t = radius * MathUtils.sinDeg((i + 1) * 360f / ROUND);
            line(c, straight, s, d, straight, t);
            if (straight > 0f) {
                line(c, -straight, s, d, -straight, t);
            }
            float up = i < ROUND / 2 ? straight : -straight;
            line(c, s + up, 0f, d, t + up, 0f);
            line(0f, s + up, c, 0f, t + up, d);
        }
        if (straight > 0f) {
            for (int side = -1; side <= 1; side += 2) {
                line(side * radius, -straight, 0f, side * radius, straight, 0f);
                line(0f, -straight, side * radius, 0f, straight, side * radius);
            }
        }
    }

    /** Rings at both ends and four upright lines. */
    private void cylinder(float radius, float half) {
        for (int i = 0; i < ROUND; i++) {
            float c = radius * MathUtils.cosDeg(i * 360f / ROUND);
            float s = radius * MathUtils.sinDeg(i * 360f / ROUND);
            float d = radius * MathUtils.cosDeg((i + 1) * 360f / ROUND);
            float t = radius * MathUtils.sinDeg((i + 1) * 360f / ROUND);
            line(c, half, s, d, half, t);
            line(c, -half, s, d, -half, t);
        }
        for (int side = -1; side <= 1; side += 2) {
            line(side * radius, -half, 0f, side * radius, half, 0f);
            line(0f, -half, side * radius, 0f, half, side * radius);
        }
    }

    /**
     * The grid of a height field: every row and column up to {@link #GRID_LINES} a side; past that, every second, third
     * and so on, with the edges always drawn, so a large field stays a few thousand lines.
     */
    private void grid(ShapeData shape) {
        int n = shape.samples;
        int every = Math.max(1, (n - 1 + GRID_LINES - 1) / GRID_LINES);
        float[] h = shape.heights;
        for (int row = 0; row < n; row = next(row, every, n)) {
            for (int x = 0; x < n - 1; ) {
                int to = next(x, every, n);
                line(x * shape.a, h[row * n + x] * shape.b, row * shape.c,
                        to * shape.a, h[row * n + to] * shape.b, row * shape.c);
                line(row * shape.a, h[x * n + row] * shape.b, x * shape.c,
                        row * shape.a, h[to * n + row] * shape.b, to * shape.c);
                x = to;
            }
        }
    }

    /** The next sample drawn after {@code i}: {@code every} on, but the last one is never left out. */
    private static int next(int i, int every, int n) {
        return i == n - 1 ? n : Math.min(i + every, n - 1);
    }

    /** A line in the body's space. */
    private void line(float x1, float y1, float z1, float x2, float y2, float z2) {
        if (Float.isNaN(y1 + y2)) {   // a hole in a height field
            return;
        }
        rotation.transform(a.set(x1, y1, z1)).add(position);
        rotation.transform(b.set(x2, y2, z2)).add(position);
        debug.line(a.x, a.y, a.z, b.x, b.y, b.z, color);
    }
}
