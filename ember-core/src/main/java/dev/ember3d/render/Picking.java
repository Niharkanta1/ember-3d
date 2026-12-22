package dev.ember3d.render;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.function.IntPredicate;

/**
 * Picking with rays (F3-020), available as {@code renderer.picking()}: which entity with a {@link Model} a ray hits,
 * for selecting with the mouse or a finger together with {@code input.pointerRay(ray)}.
 *
 * <p>Each model is tested as a box: the model asset's own box (all its nodes, bind pose), placed by the entity's world
 * matrix, so rotation and scale make it an oriented box. Picking uses the latest world matrices (the simulation's,
 * not the interpolated pose drawn on screen), so it agrees with game logic in {@code UPDATE}. Hidden models, entities
 * without a {@code Transform} and models whose asset is not loaded are skipped. Nothing is allocated per call.
 *
 * <pre>{@code
 * if (renderer.picking().pick(world, input.pointerRay(ray), hit)) {
 *     selected = hit.entity;
 * }
 * }</pre>
 */
@PublicApi
public interface Picking {

    /**
     * The nearest entity whose model box the ray hits in front of its origin (a ray starting inside a box hits it at
     * distance 0). True and {@code hit} set on a hit; false and {@code hit} cleared otherwise.
     */
    boolean pick(World world, Ray ray, PickHit hit);

    /** As {@link #pick(World, Ray, PickHit)}, considering only the entities {@code filter} accepts. */
    boolean pick(World world, Ray ray, IntPredicate filter, PickHit hit);

    /**
     * The entity's model box in world space, as the axis-aligned box around its oriented box. False, and {@code out}
     * unchanged, when the entity has no model or transform, or its asset is not loaded.
     */
    boolean bounds(World world, int entity, BoundingBox out);

    /**
     * The model's box in its own space and the entity's world matrix: together an oriented box, as
     * {@code debug().box(local, transform, color)} draws it. False, and both unchanged, as for {@link #bounds}.
     */
    boolean localBounds(World world, int entity, BoundingBox outLocal, Matrix4 outTransform);

    /**
     * The ray through a point of a view (F3-123), for picking with several cameras; {@code input.pointerRay} is the
     * main view's. Returns {@code out}.
     *
     * <pre>{@code
     * RenderView view = renderer.views().at(pointer.x, pointer.y);
     * if (view != null && picking.pick(world, picking.ray(view, pointer.x, pointer.y, ray), hit)) { ... }
     * }</pre>
     *
     * @param x window pixels, y down, as {@code input.pointerScreen} gives them; pixels of its texture for a view that
     *     has one
     */
    Ray ray(RenderView view, float x, float y, Ray out);
}
