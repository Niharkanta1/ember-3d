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
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Finds the point of a model's surface under the mouse (F3-106), by its triangles; {@link Picking} knows only the boxes
 * around models, in which a dropped object would hang beside a slope. Keeps the triangles it has read, so make a new
 * one for each drag.
 */
final class SurfacePick {

    private final World world;
    private final Assets assets;
    private final Picking picking;
    private final Map<String, ModelGeometry> geometry = new HashMap<>();
    private final IntArray entities = new IntArray();
    private final BoundingBox box = new BoundingBox();
    private final Matrix4 pose = new Matrix4();
    private final Matrix4 back = new Matrix4();
    private final Ray local = new Ray();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private final Vector3 c = new Vector3();
    private final Vector3 point = new Vector3();

    SurfacePick(World world, Assets assets, Picking picking) {
        this.world = world;
        this.assets = assets;
        this.picking = picking;
    }

    /** Sets {@code out} to the nearest surface on the ray, of the entities that {@code counts} takes. */
    boolean find(Ray ray, IntPredicate counts, Vector3 out) {
        float nearest = Float.MAX_VALUE;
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
            float distance = nearestTriangle(read(model), ray.origin);
            if (distance < nearest) {
                nearest = distance;
                out.set(point);
            }
        }
        return nearest < Float.MAX_VALUE;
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
