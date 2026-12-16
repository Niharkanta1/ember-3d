package dev.ember3d.data;

import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.PublicApi;

/**
 * The mesh of a level node or map object, for a {@link LevelWord} (F3-062).
 *
 * @param model the manifest ID of the {@code "model"} asset the mesh is in, or null without a mesh
 * @param node the one node of the model that is meant, or null for the whole model
 * @param bounds the mesh's box in the entity's own space (its scale not applied), or null without a mesh
 */
@PublicApi
public record MeshRef(String model, String node, BoundingBox bounds) {

    /** No mesh: a marker or an empty node. */
    public static final MeshRef NONE = new MeshRef(null, null, null);
}
