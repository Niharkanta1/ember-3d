package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.PickHit;
import dev.ember3d.render.Picking;
import java.util.Objects;
import java.util.function.IntPredicate;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/**
 * Picking against model boxes (F3-020). Each asset's local box is computed once and kept until the asset generation
 * changes (hot reload). A ray is tested against an entity's oriented box by moving the ray into the model's own
 * space with the inverse world matrix; the parameter along the ray is the same in both spaces.
 */
public final class ModelPicker implements Picking {

    private static final IntPredicate ALL = entity -> true;
    /** An empty box: an asset whose box could not be had. */
    private static final BoundingBox NO_BOX = new BoundingBox();

    private Assets assets;
    private final ObjectMap<String, BoundingBox> boxes = new ObjectMap<>();
    /** Boxes of single nodes ({@code Model.node}, F3-021), by asset, then node. */
    private final ObjectMap<String, ObjectMap<String, BoundingBox>> nodeBoxes = new ObjectMap<>();
    private int generation = Integer.MIN_VALUE;
    private World familyWorld;
    private Family family;
    private final Matrix4 matrix = new Matrix4();
    private final Matrix4 inverse = new Matrix4();
    private final Vector3 origin = new Vector3();
    private final Vector3 direction = new Vector3();
    private final Vector3 corner = new Vector3();

    /** The assets models come from; the engine sets it at boot. */
    public void bind(Assets assets) {
        this.assets = assets;
        boxes.clear();
        nodeBoxes.clear();
    }

    @Override
    public boolean pick(World world, Ray ray, PickHit hit) {
        return pick(world, ray, ALL, hit);
    }

    @Override
    public boolean pick(World world, Ray ray, IntPredicate filter, PickHit hit) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(ray, "ray");
        Objects.requireNonNull(filter, "filter");
        Objects.requireNonNull(hit, "hit");
        hit.clear();
        if (assets == null) {
            return false;
        }
        sync();
        IntArray entities = family(world).entities();
        float best = Float.POSITIVE_INFINITY;
        int bestEntity = World.NONE;
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            Model model = world.get(entity, Model.class);
            if (!model.visible || !filter.test(entity)) {
                continue;
            }
            BoundingBox box = box(model.asset, model.node);
            if (box == null) {
                continue;
            }
            world.transforms().getWorldMatrix(entity, matrix);
            float t = intersect(box, matrix, ray);
            if (t >= 0f && t < best) {
                best = t;
                bestEntity = entity;
            }
        }
        if (bestEntity == World.NONE) {
            return false;
        }
        hit.entity = bestEntity;
        hit.distance = best;
        hit.point.set(ray.direction).scl(best).add(ray.origin);
        return true;
    }

    @Override
    public boolean bounds(World world, int entity, BoundingBox out) {
        BoundingBox box = localBox(world, entity);
        if (box == null) {
            return false;
        }
        world.transforms().getWorldMatrix(entity, matrix);
        out.inf();
        for (int i = 0; i < 8; i++) {
            out.ext(cornerOf(box, i, corner).mul(matrix));
        }
        return true;
    }

    @Override
    public boolean localBounds(World world, int entity, BoundingBox outLocal, Matrix4 outTransform) {
        BoundingBox box = localBox(world, entity);
        if (box == null) {
            return false;
        }
        outLocal.set(box);
        world.transforms().getWorldMatrix(entity, outTransform);
        return true;
    }

    /** The local box of the entity's model, or null when it has none. */
    private BoundingBox localBox(World world, int entity) {
        Objects.requireNonNull(world, "world");
        if (assets == null || !world.isAlive(entity) || world.get(entity, Transform.class) == null) {
            return null;
        }
        Model model = world.get(entity, Model.class);
        if (model == null) {
            return null;
        }
        sync();
        return box(model.asset, model.node);
    }

    /**
     * Where the ray enters the box placed by {@code m}: the distance along the ray, 0 when it starts inside, or -1
     * when it misses or the box is behind it.
     */
    float intersect(BoundingBox box, Matrix4 m, Ray ray) {
        if (m.det() == 0f) {
            return -1f;   // scaled to nothing
        }
        inverse.set(m).inv();
        origin.set(ray.origin).mul(inverse);
        direction.set(ray.origin).add(ray.direction).mul(inverse).sub(origin);
        float enter = Float.NEGATIVE_INFINITY;
        float exit = Float.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            float o = axis == 0 ? origin.x : axis == 1 ? origin.y : origin.z;
            float d = axis == 0 ? direction.x : axis == 1 ? direction.y : direction.z;
            float min = axis == 0 ? box.min.x : axis == 1 ? box.min.y : box.min.z;
            float max = axis == 0 ? box.max.x : axis == 1 ? box.max.y : box.max.z;
            if (Math.abs(d) < 1e-12f) {
                if (o < min || o > max) {
                    return -1f;   // parallel to this slab and outside it
                }
                continue;
            }
            float t1 = (min - o) / d;
            float t2 = (max - o) / d;
            if (t1 > t2) {
                float swap = t1;
                t1 = t2;
                t2 = swap;
            }
            enter = Math.max(enter, t1);
            exit = Math.min(exit, t2);
            if (enter > exit) {
                return -1f;
            }
        }
        if (exit < 0f) {
            return -1f;   // behind the origin
        }
        return Math.max(enter, 0f);
    }

    private Family family(World world) {
        if (world != familyWorld) {
            familyWorld = world;
            family = world.family(Transform.class, Model.class);
        }
        return family;
    }

    private void sync() {
        int g = assets.generation();
        if (g != generation) {
            generation = g;
            boxes.clear();
            nodeBoxes.clear();
        }
    }

    /** The local box of a model asset (or of one node of it), or null when it is not loaded or has no geometry. */
    private BoundingBox box(String assetId, String node) {
        if (assetId == null) {
            return null;
        }
        ObjectMap<String, BoundingBox> cache = boxes;
        String key = assetId;
        if (node != null) {
            cache = nodeBoxes.get(assetId);
            if (cache == null) {
                cache = new ObjectMap<>();
                nodeBoxes.put(assetId, cache);
            }
            key = node;
        }
        BoundingBox box = cache.get(key);
        if (box == null) {
            box = NO_BOX;
            if (assets.contains(assetId) && assets.isLoaded(assetId)) {
                try {
                    SceneAsset asset = assets.get(assetId, SceneAsset.class);
                    ModelInstance instance = node == null ? new ModelInstance(asset.scene.model)
                            : NodeModels.instance(asset.scene.model, node);
                    BoundingBox computed = instance == null ? new BoundingBox()
                            : instance.calculateBoundingBox(new BoundingBox());
                    if (computed.isValid()) {
                        box = computed;
                    }
                } catch (RuntimeException e) {
                    box = NO_BOX;   // the world pass reports broken models
                }
                cache.put(key, box);
            } else {
                return null;   // not loaded yet: try again later
            }
        }
        return box == NO_BOX ? null : box;
    }

    private static Vector3 cornerOf(BoundingBox box, int i, Vector3 out) {
        return out.set((i & 1) == 0 ? box.min.x : box.max.x, (i & 2) == 0 ? box.min.y : box.max.y,
                (i & 4) == 0 ? box.min.z : box.max.z);
    }

    @Override
    public Ray ray(dev.ember3d.render.RenderView view, float x, float y, Ray out) {
        return view.ray(x, y, out);
    }
}
