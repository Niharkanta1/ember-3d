package dev.ember3d.data;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.List;

/**
 * A property of level nodes and map objects that makes a component from the mesh, such as {@code body} of
 * {@code ember-physics} (F3-062). A module outside the core adds one to the {@link ComponentRegistry}, through which
 * every level loader, the editor and the component schema know it. The engine's own {@code collider} works like it.
 */
@PublicApi
public interface LevelWord {

    /** The property's name, for example {@code "body"}. */
    String key();

    /** The values it takes, for example {@code "box"}; the loader reports any other. */
    List<String> values();

    /**
     * Adds the component to a new entity that has its {@code Transform}. {@code Component.field} values of the node
     * or object are set after this and win.
     *
     * @param value one of {@link #values()}
     * @return null, or why it cannot, for the loader's list of problems
     */
    String apply(World world, int entity, MeshRef mesh, String value);

    /**
     * Makes the ground of a tile map solid for this word's module (F3-109): gives the entity, which has its
     * {@code Transform}, a component of these parts, in place of one given before. {@code null} or empty parts take it
     * away. By default nothing happens.
     */
    default void applySolid(World world, int entity, SolidParts parts) {
    }

    /**
     * Makes a chunk of a terrain solid for this word's module (F3-113), in place of what was given before: a square
     * grid of heights from the entity's position towards +X and +Z, row by row along X, NaN where a sample is
     * missing. Cells are cut from (x, z) to (x + 1, z + 1). By default nothing happens.
     *
     * @param side samples along a side
     * @param spacing metres between them
     */
    default void applyHeights(World world, int entity, float[] heights, int side, float spacing) {
    }

    /**
     * Makes a water of a terrain known to this word's module (F3-115): a box round the entity's position, whose top is
     * the surface. By default nothing happens.
     *
     * @param cells where in the box there is water, row by row along X; not copied
     * @param across cells in a row
     * @param deep metres from which on characters do not step in
     */
    default void applyWater(World world, int entity, Vector3 halfExtents, boolean[] cells, int across, float deep) {
    }

    /**
     * Makes the trunk of a terrain's tree solid for this word's module (F3-116): an upright cylinder on the entity's
     * position. The entity's scale counts for both numbers. By default nothing happens.
     */
    default void applyTrunk(World world, int entity, float radius, float height) {
    }
}
