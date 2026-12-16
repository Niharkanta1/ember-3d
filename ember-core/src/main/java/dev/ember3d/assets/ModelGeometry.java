package dev.ember3d.assets;

import dev.ember3d.assets.internal.ModelTriangles;
import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * The triangles of a loaded {@code "model"} asset as plain numbers, for code that needs a model's form and not its
 * look, such as a physics shape (F3-060). Reading copies the vertices, so do it while loading and not every frame.
 */
@PublicApi
public final class ModelGeometry {

    /** x, y, z of each vertex, in metres in the model's own space, with its nodes' transforms applied. */
    public final float[] vertices;
    /** Three vertex numbers per triangle, counter-clockwise seen from outside. */
    public final int[] indices;
    /** The node the triangles are from, or null for a whole model (F3-062). */
    public final String node;

    public ModelGeometry(float[] vertices, int[] indices) {
        this(vertices, indices, null);
    }

    public ModelGeometry(float[] vertices, int[] indices, String node) {
        this.vertices = vertices;
        this.indices = indices;
        this.node = node;
    }

    /**
     * Reads every mesh of a model. A model with a skin is read in its bind pose.
     *
     * @throws IllegalArgumentException if the asset is not a loaded model or its meshes cannot be read
     */
    public static ModelGeometry read(Assets assets, String modelId) {
        return ModelTriangles.read(assets, modelId);
    }

    /**
     * Reads the meshes of one node of a model, without its children, in the node's own space: what an entity with
     * {@code Model.node} draws (F3-062).
     *
     * @throws IllegalArgumentException as {@link #read(Assets, String)}, or if the model has no such node or the
     *     node has no triangles
     */
    public static ModelGeometry read(Assets assets, String modelId, String node) {
        return ModelTriangles.read(assets, modelId, node);
    }

    /**
     * Reads each node that has triangles as a geometry of its own, in the model's space (F3-062), in file order.
     *
     * @throws IllegalArgumentException as {@link #read(Assets, String)}
     */
    public static List<ModelGeometry> readNodes(Assets assets, String modelId) {
        return ModelTriangles.readNodes(assets, modelId);
    }
}
