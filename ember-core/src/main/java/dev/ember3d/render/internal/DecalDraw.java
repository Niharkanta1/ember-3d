package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DepthTestAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.IntAttribute;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.Pool;
import net.mgsx.gltf.scene3d.attributes.PBRTextureAttribute;

/**
 * Draws the decals of a {@link DecalPool} (F3-018): every live decal written into one dynamic mesh each frame, one
 * renderable per texture, with the built-in {@code ember.unlit} shader or a material of their own (F3-160), alpha blended, depth test on and depth write
 * off, both faces, in material queue {@link #QUEUE} (after the opaque models, before other transparent ones).
 */
final class DecalDraw implements RenderableProvider, Disposable {

    /** The decals' material queue: before other transparent materials. */
    static final int QUEUE = -1000;
    /** The shader decals are drawn with (ADR3-010: unlit). */
    static final String SHADER = "ember.unlit";

    private static final int LIT_FLOATS = DecalPool.VERTEX_FLOATS + 3;

    private final MaterialLibrary library;
    private final DecalPool pool;
    private Mesh mesh;
    private int meshCapacity;
    /** The decals with materials of their own, with normals (F3-160); null until there are some. */
    private Mesh litMesh;
    private int litCapacity;
    private float[] litVertices = new float[0];
    private float[] vertices = new float[0];
    private final Array<Material> materials = new Array<>(true, 4);
    private int materialStamp = Integer.MIN_VALUE;
    private int materialGeneration = Integer.MIN_VALUE;
    private int written;
    private int draws;

    DecalDraw(MaterialLibrary library, DecalPool pool) {
        this.library = library;
        this.pool = pool;
    }

    /**
     * Ages the decals and writes this frame's vertices; false when there is nothing to draw. Needs GL when there are
     * decals.
     */
    boolean prepare(float delta, int libraryStamp, int generation) {
        pool.update(delta);
        draws = 0;
        if (pool.count() == 0) {
            written = 0;
            return false;
        }
        int capacity = pool.capacity();
        if (vertices.length < capacity * 4 * DecalPool.VERTEX_FLOATS) {
            vertices = new float[capacity * 4 * DecalPool.VERTEX_FLOATS];
        }
        written = pool.write(vertices);
        if (mesh == null || meshCapacity < capacity) {
            createMesh(capacity);
        }
        mesh.setVertices(vertices, 0, written * 4 * DecalPool.VERTEX_FLOATS);
        writeLit(capacity);
        if (materialStamp != libraryStamp || materialGeneration != generation) {
            for (Material m : materials) {
                m.clear();
            }
            materials.clear();
            materialStamp = libraryStamp;
            materialGeneration = generation;
        }
        return written > 0;
    }

    private void createMesh(int capacity) {
        if (mesh != null) {
            mesh.dispose();
        }
        mesh = quads(new Mesh(false, capacity * 4, capacity * 6, VertexAttribute.Position(),
                VertexAttribute.TexCoords(0), VertexAttribute.ColorUnpacked()), capacity);
        meshCapacity = capacity;
    }

    /** Writes the groups with materials once more, each vertex with the normal of its decal. */
    private void writeLit(int capacity) {
        Array<String> groups = pool.textures();
        int decals = 0;
        for (int g = 0; g < groups.size; g++) {
            if (pool.groupCount(g) > 0 && groups.get(g).startsWith(DecalPool.MATERIAL)) {
                decals = Math.max(decals, pool.groupStart(g) + pool.groupCount(g));
            }
        }
        if (decals == 0) {
            return;
        }
        if (litMesh == null || litCapacity < capacity) {
            if (litMesh != null) {
                litMesh.dispose();
            }
            litMesh = quads(new Mesh(false, capacity * 4, capacity * 6, VertexAttribute.Position(),
                    VertexAttribute.TexCoords(0), VertexAttribute.ColorUnpacked(), VertexAttribute.Normal()), capacity);
            litCapacity = capacity;
            litVertices = new float[capacity * 4 * LIT_FLOATS];
        }
        int from = DecalPool.VERTEX_FLOATS;
        for (int d = 0; d < decals; d++) {
            int a = d * 4 * from;
            int b = a + from;
            int c = a + 3 * from;
            float ux = vertices[b] - vertices[a];
            float uy = vertices[b + 1] - vertices[a + 1];
            float uz = vertices[b + 2] - vertices[a + 2];
            float vx = vertices[c] - vertices[a];
            float vy = vertices[c + 1] - vertices[a + 1];
            float vz = vertices[c + 2] - vertices[a + 2];
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float scale = 1f / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            for (int v = 0; v < 4; v++) {
                int o = (d * 4 + v) * LIT_FLOATS;
                System.arraycopy(vertices, a + v * from, litVertices, o, from);
                litVertices[o + from] = nx * scale;
                litVertices[o + from + 1] = ny * scale;
                litVertices[o + from + 2] = nz * scale;
            }
        }
        litMesh.setVertices(litVertices, 0, decals * 4 * LIT_FLOATS);
    }

    private static Mesh quads(Mesh mesh, int capacity) {
        short[] indices = new short[capacity * 6];
        for (int i = 0, v = 0; i < indices.length; i += 6, v += 4) {
            indices[i] = (short) v;
            indices[i + 1] = (short) (v + 1);
            indices[i + 2] = (short) (v + 2);
            indices[i + 3] = (short) (v + 2);
            indices[i + 4] = (short) (v + 3);
            indices[i + 5] = (short) v;
        }
        mesh.setIndices(indices);
        return mesh;
    }

    @Override
    public void getRenderables(Array<Renderable> renderables, Pool<Renderable> renderablePool) {
        Array<String> textures = pool.textures();
        for (int g = 0; g < textures.size; g++) {
            int n = pool.groupCount(g);
            if (n == 0) {
                continue;
            }
            Material material = material(g, textures.get(g));
            if (material == null) {
                continue;
            }
            Renderable r = renderablePool.obtain();
            r.meshPart.set("decals", textures.get(g).startsWith(DecalPool.MATERIAL) ? litMesh : mesh, pool.groupStart(g) * 6, n * 6, GL20.GL_TRIANGLES);
            r.material = material;
            r.worldTransform.idt();
            r.environment = null;
            r.bones = null;
            r.userData = null;
            r.shader = null;
            renderables.add(r);
            draws++;
        }
    }

    /** The material of texture group {@code g}, made on first use; null when its texture cannot be had (logged). */
    private Material material(int g, String textureId) {
        while (materials.size <= g) {
            materials.add(null);
        }
        Material m = materials.get(g);
        if (m != null) {
            return m.size() == 0 ? null : m;
        }
        m = new Material("decal:" + textureId);
        materials.set(g, m);
        if (textureId.startsWith(DecalPool.MATERIAL)) {
            withMaterial(m, textureId.substring(DecalPool.MATERIAL.length()));
            return m.size() == 0 ? null : m;
        }
        Texture texture = library.texture(textureId);   // dev runs throw, naming the texture
        ShaderEntry entry = texture == null ? null : library.entry(SHADER);
        if (texture == null || entry == null) {
            return null;   // an empty material marks the group as skipped until the next reload
        }
        EmberMaterialAttribute a = new EmberMaterialAttribute();
        a.entity = -1;
        a.entry = entry;
        a.queue = QUEUE;
        m.set(a, PBRTextureAttribute.createBaseColorTexture(texture),
                new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, 1f),
                new DepthTestAttribute(GL20.GL_LEQUAL, false), IntAttribute.createCullFace(0));
        return m;
    }

    private void withMaterial(Material m, String id) {
        dev.ember3d.render.Material asset;
        try {
            asset = library.get(id);
        } catch (IllegalArgumentException e) {
            if (library.devMode()) {
                throw e;
            }
            library.report("decal:" + id, "Decals with material '" + id + "' are not drawn: " + e.getMessage());
            return;
        }
        EmberMaterialAttribute a = new EmberMaterialAttribute();
        a.entity = -1;
        a.entry = library.entry(asset.shader());
        a.material = asset;
        m.set(a, new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, 1f),
                new DepthTestAttribute(GL20.GL_LEQUAL, false), IntAttribute.createCullFace(0));
        a.queue = QUEUE + asset.queue();
        a.stateVersion = RenderAccess.hooks().stateVersion(asset);
    }

    /** Draw calls of the last frame. */
    int draws() {
        return draws;
    }

    @Override
    public void dispose() {
        if (mesh != null) {
            mesh.dispose();
            mesh = null;
        }
        if (litMesh != null) {
            litMesh.dispose();
            litMesh = null;
        }
        materials.clear();
        meshCapacity = 0;
        litCapacity = 0;
    }
}
