package dev.ember3d.data;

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
}
