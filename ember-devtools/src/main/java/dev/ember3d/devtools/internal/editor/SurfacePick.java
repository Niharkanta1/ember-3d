package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.Picking;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * Finds the point of a model's surface under the mouse (F3-106), by its triangles; {@link Picking} knows only the boxes
 * around models, in which a dropped object would hang beside a slope and a click through an arch would meet the arch.
 * Keeps the triangles it has read, so make a new one when assets change.
 */
final class SurfacePick {

    /**
     * A model on a ray.
     *
     * @param normal of the triangle, towards where the ray comes from
     */
    record Hit(int entity, float distance, Vector3 point, Vector3 normal) {
    }

    private final World world;
    private final Assets assets;
    private final Picking picking;
    private final Map<String, ModelGeometry> geometry = new HashMap<>();
    private final Map<String, Supplier<TriangleTree>> trees = new HashMap<>();
    private final IntArray entities = new IntArray();
    private final BoundingBox box = new BoundingBox();
    private final Matrix4 pose = new Matrix4();
    private final Matrix4 back = new Matrix4();
    private final Ray local = new Ray();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private final Vector3 c = new Vector3();
    private final Vector3 point = new Vector3();
    private final Vector3 normal = new Vector3();

    SurfacePick(World world, Assets assets, Picking picking) {
        this.world = world;
        this.assets = assets;
        this.picking = picking;
    }

    /** Sets {@code out} to the nearest surface on the ray, of the entities that {@code counts} takes. */
    boolean find(Ray ray, IntPredicate counts, Vector3 out) {
        Hit hit = nearest(ray, counts);
        if (hit != null) {
            out.set(hit.point());
        }
        return hit != null;
    }

    /** The nearest surface on the ray, or null. */
    Hit nearest(Ray ray, IntPredicate counts) {
        Hit nearest = null;
        for (Hit hit : all(ray, counts, false)) {
            nearest = nearest == null || hit.distance() < nearest.distance() ? hit : nearest;
        }
        return nearest;
    }

    /** Every model on the ray, the nearest first. One without triangles to read counts by its box. */
    List<Hit> all(Ray ray, IntPredicate counts) {
        List<Hit> hits = all(ray, counts, true);
        hits.sort(Comparator.comparingDouble(Hit::distance));
        return hits;
    }

    private List<Hit> all(Ray ray, IntPredicate counts, boolean boxes) {
        List<Hit> hits = new ArrayList<>();
        entities.clear();
        world.entities(entities);
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            Model model = world.has(e, Transform.class) && world.has(e, Model.class) ? world.get(e, Model.class) : null;
            if (model == null || !model.visible || !counts.test(e) || !picking.localBounds(world, e, box, pose)
                    || pose.det3x3() == 0f) {
                continue;
            }
            back.set(pose).inv();
            local.set(ray).mul(back);
            box.min.sub(1e-3f);   // a flat floor's box has no height
            box.max.add(1e-3f);
            box.update();
            if (!Intersector.intersectRayBoundsFast(local, box) && !box.contains(local.origin)) {
                continue;
            }
            ModelGeometry triangles = read(model);
            float distance = nearestTriangle(triangles, ray.origin);
            if (distance < Float.MAX_VALUE) {
                Vector3 up = new Vector3(normal);
                hits.add(new Hit(e, distance, new Vector3(point), up.dot(ray.direction) > 0f ? up.scl(-1f) : up));
            } else if (boxes && triangles.indices.length == 0 && Intersector.intersectRayBounds(local, box, point)) {
                point.mul(pose);
                hits.add(new Hit(e, point.dst(ray.origin), new Vector3(point), new Vector3(ray.direction).scl(-1f)));
            }
        }
        return hits;
    }

    /**
     * The corner of a model nearest to a place on the screen, or null when none is within {@code pixels}.
     *
     * @param near takes the models whose boxes come close; the others are not read
     */
    Vector3 corner(IntPredicate counts, BoxSelect near, TransformTool.View view, float x, float y, float pixels) {
        Vector3 found = null;
        float least = pixels;
        entities.clear();
        world.entities(entities);
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            Model model = world.has(e, Transform.class) && world.has(e, Model.class) ? world.get(e, Model.class) : null;
            if (model == null || !model.visible || !counts.test(e) || !picking.localBounds(world, e, box, pose)
                    || near != null && !near.touches(box, pose)) {
                continue;
            }
            float[] v = read(model).vertices;
            for (int k = 0; k + 2 < v.length; k += 3) {
                a.set(v[k], v[k + 1], v[k + 2]).mul(pose);
                float distance = view.onScreen(a).dst(x, y);
                if (distance < least) {
                    least = distance;
                    found = new Vector3(a);
                }
            }
        }
        return found;
    }

    /** The models that {@code counts} takes, for what is moved among them (F3-169). */
    Contacts contacts(IntPredicate counts) {
        List<Contacts.Solid> solids = new ArrayList<>();
        entities.clear();
        world.entities(entities);
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            Model model = world.has(e, Transform.class) && world.has(e, Model.class) ? world.get(e, Model.class) : null;
            BoundingBox around = new BoundingBox();
            Matrix4 at = new Matrix4();
            if (model != null && model.visible && counts.test(e) && picking.localBounds(world, e, around, at)
                    && at.det3x3() != 0f) {
                solids.add(new Contacts.Solid(e, tree(model, around), around, at));
            }
        }
        return new Contacts(solids);
    }

    /** Sorted when it is first asked for: a large terrain has many parts, and few are near. */
    private Supplier<TriangleTree> tree(Model model, BoundingBox around) {
        return trees.computeIfAbsent(model.asset + "|" + model.node, key -> new Supplier<>() {
            private TriangleTree tree;

            @Override
            public TriangleTree get() {
                if (tree == null) {
                    ModelGeometry read = read(model);
                    tree = read.indices.length == 0 ? TriangleTree.of(around)
                            : new TriangleTree(read.vertices, read.indices);
                }
                return tree;
            }
        });
    }

    /** The distance in the world to the nearest triangle on {@code local}, whose place {@code point} gets. */
    private float nearestTriangle(ModelGeometry model, Vector3 from) {
        float nearest = Float.MAX_VALUE;
        Vector3 hit = new Vector3();
        for (int i = 0; model != null && i + 2 < model.indices.length; i += 3) {
            if (Intersector.intersectRayTriangle(local, corner(model, i, a), corner(model, i + 1, b),
                    corner(model, i + 2, c), hit)) {
                hit.mul(pose);
                float distance = hit.dst(from);
                if (distance < nearest) {
                    nearest = distance;
                    point.set(hit);
                    normal.set(b.mul(pose).sub(a.mul(pose))).crs(c.mul(pose).sub(a)).nor();
                }
            }
        }
        return nearest;
    }

    private static Vector3 corner(ModelGeometry model, int i, Vector3 out) {
        int v = model.indices[i] * 3;
        return out.set(model.vertices[v], model.vertices[v + 1], model.vertices[v + 2]);
    }

    private ModelGeometry read(Model model) {
        return geometry.computeIfAbsent(model.asset + "|" + model.node, key -> {
            try {
                return model.node == null ? ModelGeometry.read(assets, model.asset)
                        : ModelGeometry.read(assets, model.asset, model.node);
            } catch (IllegalArgumentException e) {
                return new ModelGeometry(new float[0], new int[0]);   // nothing to stand on
            }
        });
    }
}
