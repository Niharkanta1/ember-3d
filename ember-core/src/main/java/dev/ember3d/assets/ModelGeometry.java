package dev.ember3d.assets;

import dev.ember3d.assets.internal.ModelTriangles;
import dev.ember3d.core.PublicApi;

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

    public ModelGeometry(float[] vertices, int[] indices) {
        this.vertices = vertices;
        this.indices = indices;
    }

    /**
     * Reads every mesh of a model. A model with a skin is read in its bind pose.
     *
     * @throws IllegalArgumentException if the asset is not a loaded model or its meshes cannot be read
     */
    public static ModelGeometry read(Assets assets, String modelId) {
        return ModelTriangles.read(assets, modelId);
    }
}
