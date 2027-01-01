package dev.ember3d.assets;

import dev.ember3d.core.PublicApi;

/**
 * A mesh made by code for {@link Assets#createModel(String, MeshData)} (F3-078): triangles of positions, normals and
 * colours, with texture coordinates if {@link #uvs} is set. The arrays may be longer than the counts and are reused:
 * fill them, call {@link Assets#updateModel(String, MeshData)}, fill them again. Nothing here is copied or kept by the
 * engine.
 */
@PublicApi
public final class MeshData {

    /** x, y, z per vertex, in metres. */
    public float[] positions;
    /** x, y, z per vertex, of length 1. */
    public float[] normals;
    /** r, g, b, a per vertex, 0 to 1. */
    public float[] colours;
    /** u, v per vertex, or null for none. */
    public float[] uvs;
    /** Three per triangle, counter-clockwise seen from the front; vertex numbers below 65,536. */
    public short[] indices;
    /**
     * For {@link Assets#createModel(String, java.util.List)}: the ID of the material it is drawn with, or null for the
     * game's default shader.
     */
    public String material;
    public int vertexCount;
    public int indexCount;

    /** Empty; set the arrays and counts before use. */
    public MeshData() {
    }

    /** With arrays for {@code vertices} vertices and {@code indices} indices, and texture coordinates if asked. */
    public MeshData(int vertices, int indices, boolean withUvs) {
        positions = new float[vertices * 3];
        normals = new float[vertices * 3];
        colours = new float[vertices * 4];
        uvs = withUvs ? new float[vertices * 2] : null;
        this.indices = new short[indices];
        vertexCount = vertices;
        indexCount = indices;
    }

    /**
     * Checks the counts against the arrays.
     *
     * @throws IllegalArgumentException naming the model and what does not fit
     */
    public void check(String id) {
        String where = "Mesh of model \"" + id + "\": ";
        if (vertexCount < 3 || vertexCount > 65_536) {
            throw new IllegalArgumentException(where + "3 to 65,536 vertices (was " + vertexCount + ")");
        }
        if (indexCount < 3 || indexCount % 3 != 0) {
            throw new IllegalArgumentException(where + "the index count must be a multiple of 3 and at least 3 (was "
                    + indexCount + ")");
        }
        need(where, "positions", positions, vertexCount * 3);
        need(where, "normals", normals, vertexCount * 3);
        need(where, "colours", colours, vertexCount * 4);
        if (uvs != null) {
            need(where, "uvs", uvs, vertexCount * 2);
        }
        if (indices == null || indices.length < indexCount) {
            throw new IllegalArgumentException(where + "indices holds " + (indices == null ? 0 : indices.length)
                    + ", needs " + indexCount);
        }
    }

    private static void need(String where, String name, float[] array, int length) {
        if (array == null || array.length < length) {
            throw new IllegalArgumentException(where + name + " holds " + (array == null ? 0 : array.length)
                    + " values, needs " + length);
        }
    }
}
