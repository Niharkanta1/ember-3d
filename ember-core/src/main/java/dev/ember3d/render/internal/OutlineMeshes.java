package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Outline copies of meshes (F3-015): the same vertices and indices with averaged outline normals
 * ({@link OutlineNormals}), built at a mesh's first outline and kept until the assets change. A mesh the copy cannot
 * handle (no normals, 32-bit indices) is drawn with its own normals, logged once. Render thread only.
 */
final class OutlineMeshes implements Disposable {

    private static final Log LOG = Log.get("render");

    /** Source mesh to its outline copy; the source itself when no copy could be made. */
    private final Map<Mesh, Mesh> copies = new IdentityHashMap<>();
    private int generation = Integer.MIN_VALUE;

    /** The outline mesh of {@code source}; {@code generation} is the assets' (a change drops every copy). */
    Mesh get(Mesh source, int generation) {
        if (generation != this.generation) {
            dispose();
            this.generation = generation;
        }
        Mesh copy = copies.get(source);
        if (copy == null) {
            copy = build(source);
            copies.put(source, copy);
        }
        return copy;
    }

    /** Copies made (tests, debug). */
    int count() {
        int n = 0;
        for (Map.Entry<Mesh, Mesh> e : copies.entrySet()) {
            n += e.getKey() != e.getValue() ? 1 : 0;
        }
        return n;
    }

    @Override
    public void dispose() {
        for (Map.Entry<Mesh, Mesh> e : copies.entrySet()) {
            if (e.getValue() != e.getKey()) {
                e.getValue().dispose();
            }
        }
        copies.clear();
    }

    private static Mesh build(Mesh source) {
        VertexAttributes attributes = source.getVertexAttributes();
        VertexAttribute position = attributes.findByUsage(VertexAttributes.Usage.Position);
        VertexAttribute normal = attributes.findByUsage(VertexAttributes.Usage.Normal);
        if (position == null || normal == null) {
            LOG.warn("A mesh without normals is outlined with its own shape (no averaged normals)");
            return source;
        }
        try {
            int count = source.getNumVertices();
            int stride = attributes.vertexSize / 4;
            float[] vertices = new float[count * stride];
            source.getVertices(vertices);
            OutlineNormals.average(vertices, count, stride, position.offset / 4, normal.offset / 4);
            int indexCount = source.getNumIndices();
            Mesh copy = new Mesh(true, count, indexCount, attributes);
            copy.setVertices(vertices);
            if (indexCount > 0) {
                short[] indices = new short[indexCount];
                source.getIndices(indices);
                copy.setIndices(indices);
            }
            return copy;
        } catch (RuntimeException e) {
            LOG.warn("A mesh could not be copied for its outline (" + e.getMessage() + "); using its own normals");
            return source;
        }
    }
}
