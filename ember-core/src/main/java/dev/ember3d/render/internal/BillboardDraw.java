package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DepthTestAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.IntAttribute;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.Pool;
import net.mgsx.gltf.scene3d.attributes.PBRTextureAttribute;

/**
 * Draws a {@link BillboardSource} (F3-031): every live quad written into one dynamic mesh each frame, one renderable
 * per group with the built-in {@code ember.unlit} shader, additive or alpha blended, depth test on and depth write
 * off, both faces, in material queue {@link #QUEUE} (after the other transparent materials). Groups without a texture
 * use a built-in soft round dot made from a pixmap (managed, so it survives a context loss).
 */
final class BillboardDraw implements RenderableProvider, Disposable {

    /** The billboards' material queue: after the other transparent materials. */
    static final int QUEUE = 1000;
    /** Side of the built-in dot texture, pixels. */
    static final int DOT_SIZE = 64;

    private final MaterialLibrary library;
    private final BillboardSource source;
    /** Most quads of one mesh: its indices are 16 bits. */
    private static final int MESH_QUADS = 16_384;
    private final Array<Mesh> meshes = new Array<>(true, 1);
    private int meshCapacity;
    private boolean soft;
    private float[] vertices = new float[0];
    private final Array<Material> materials = new Array<>(true, 4);
    private int materialStamp = Integer.MIN_VALUE;
    private int materialGeneration = Integer.MIN_VALUE;
    private Pixmap dotPixmap;
    private Texture dot;
    private Pixmap leafPixmap;
    private Texture leaf;
    private int draws;

    BillboardDraw(MaterialLibrary library, BillboardSource source) {
        this.library = library;
        this.source = source;
    }

    BillboardSource source() {
        return source;
    }

    /**
     * Advances the quads and writes this frame's vertices facing {@code camera}; false when there is nothing to draw.
     * Needs GL when there are quads.
     */
    boolean prepare(float delta, Camera camera, int libraryStamp, int generation, boolean soft) {
        source.look(camera);
        source.update(delta);
        draws = 0;
        if (source.count() == 0) {
            return false;
        }
        int capacity = source.capacity();
        if (vertices.length < capacity * 4 * BillboardSource.VERTEX_FLOATS) {
            vertices = new float[capacity * 4 * BillboardSource.VERTEX_FLOATS];
        }
        int written = source.write(vertices, camera);
        if (meshCapacity < capacity && meshCapacity < MESH_QUADS) {
            disposeMeshes();
            meshCapacity = Math.min(capacity, MESH_QUADS);
        }
        for (int from = 0, m = 0; from < written; from += meshCapacity, m++) {
            if (m == meshes.size) {
                meshes.add(createMesh(meshCapacity));
            }
            meshes.get(m).setVertices(vertices, from * 4 * BillboardSource.VERTEX_FLOATS,
                    Math.min(written - from, meshCapacity) * 4 * BillboardSource.VERTEX_FLOATS);
        }
        if (materialStamp != libraryStamp || materialGeneration != generation || this.soft != soft) {
            this.soft = soft;
            for (Material m : materials) {
                if (m != null) {
                    m.clear();
                }
            }
            materials.clear();
            materialStamp = libraryStamp;
            materialGeneration = generation;
        }
        return written > 0;
    }

    /** Whether any quad of the last {@link #prepare} wants a soft edge. */
    boolean wantsDepth() {
        for (int g = 0; g < source.groups(); g++) {
            if (source.groupSoft(g) > 0f && source.groupCount(g) > 0) {
                return true;
            }
        }
        return false;
    }

    private void disposeMeshes() {
        for (Mesh mesh : meshes) {
            mesh.dispose();
        }
        meshes.clear();
    }

    private static Mesh createMesh(int capacity) {
        Mesh mesh = new Mesh(false, capacity * 4, capacity * 6, VertexAttribute.Position(),
                VertexAttribute.TexCoords(0), VertexAttribute.ColorUnpacked());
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
        int groups = source.groups();
        for (int g = 0; g < groups; g++) {
            int n = source.groupCount(g);
            if (n == 0) {
                continue;
            }
            Material material = material(g);
            if (material == null) {
                continue;
            }
            int start = source.groupStart(g);
            while (n > 0) {   // one draw call, unless it goes on in the next mesh
                int at = start % meshCapacity;
                int part = Math.min(n, meshCapacity - at);
                add(renderables, renderablePool, material, meshes.get(start / meshCapacity), at, part);
                start += part;
                n -= part;
            }
        }
    }

    private void add(Array<Renderable> renderables, Pool<Renderable> pool, Material material, Mesh mesh, int start,
            int n) {
        Renderable r = pool.obtain();
        r.meshPart.set("billboards", mesh, start * 6, n * 6, GL20.GL_TRIANGLES);
        r.material = material;
        r.worldTransform.idt();
        r.environment = null;
        r.bones = null;
        r.userData = null;
        r.shader = null;
        renderables.add(r);
        draws++;
    }

    /** Group {@code g}'s material, made on first use; null when its texture cannot be had (logged). */
    private Material material(int g) {
        while (materials.size <= g) {
            materials.add(null);
        }
        Material m = materials.get(g);
        if (m != null) {
            return m.size() == 0 ? null : m;
        }
        String textureId = source.groupTexture(g);
        m = new Material("billboards:" + (textureId == null ? "dot" : textureId));
        materials.set(g, m);
        Texture texture = textureId == null ? dot()
                : textureId.equals(BillboardSource.LEAF) ? leaf() : library.texture(textureId);   // dev runs throw, naming it
        ShaderEntry entry = texture == null ? null : library.entry(soft && source.groupSoft(g) > 0f
                ? MaterialLibrary.PARTICLE_SHADER : DecalDraw.SHADER);
        if (texture == null || entry == null) {
            return null;   // an empty material marks the group as skipped until the next reload
        }
        EmberMaterialAttribute a = new EmberMaterialAttribute();
        a.entity = -1;
        a.entry = entry;
        a.queue = QUEUE;
        if (soft && source.groupSoft(g) > 0f) {
            a.material = RenderAccess.hooks().newMaterial(null, entry.file);
            RenderAccess.hooks().table(a.material).set("softness", 1, false, source.groupSoft(g), 0f, 0f, 0f);
        }
        BlendingAttribute blending = source.groupAdditive(g)
                ? new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE, 1f)
                : new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, 1f);
        PBRTextureAttribute picture = PBRTextureAttribute.createBaseColorTexture(texture);
        if (source.groupRepeats(g)) {
            picture.textureDescription.uWrap = Texture.TextureWrap.Repeat;
        }
        m.set(a, picture, blending,
                new DepthTestAttribute(GL20.GL_LEQUAL, false), IntAttribute.createCullFace(0));
        return m;
    }

    /** The built-in soft round dot: white, alpha falling smoothly from the centre to the edge. */
    private Texture dot() {
        if (dot == null) {
            dotPixmap = dotPixmap(DOT_SIZE);
            dot = new Texture(new PixmapTextureData(dotPixmap, null, false, false, true));
            dot.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        }
        return dot;
    }

    /** The built-in leaf: pointed at both ends, white with a darker rib, so that effects can colour it. */
    private Texture leaf() {
        if (leaf == null) {
            leafPixmap = leafPixmap(DOT_SIZE);
            leaf = new Texture(new PixmapTextureData(leafPixmap, null, false, false, true));
            leaf.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        }
        return leaf;
    }

    static Pixmap leafPixmap(int size) {
        Pixmap p = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        p.setBlending(Pixmap.Blending.None);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float along = (x + 0.5f) / size * 2f - 1f;
                float across = Math.abs((y + 0.5f) / size * 2f - 1f);
                float edge = 0.42f * (1f - along * along) * (1f - 0.35f * along);   // wider towards its stem
                float alpha = Math.max(0f, Math.min(1f, (edge - across) * size * 0.4f + 0.5f));
                float stem = along < -0.75f && across < 0.04f ? 1f : 0f;
                int light = across < 0.045f ? 175 : 255 - Math.round(30f * across / 0.42f);
                p.drawPixel(x, y, light << 24 | light << 16 | light << 8
                        | Math.round(255f * Math.max(alpha, stem)));
            }
        }
        return p;
    }

    /** A white square pixmap whose alpha is a smooth round falloff (1 at the centre, 0 at the edge). */
    static Pixmap dotPixmap(int size) {
        Pixmap p = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        p.setBlending(Pixmap.Blending.None);
        float half = size * 0.5f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5f - half) / half;
                float dy = (y + 0.5f - half) / half;
                float t = Math.max(0f, 1f - (float) Math.sqrt(dx * dx + dy * dy));
                float alpha = t * t * (3f - 2f * t);   // smoothstep
                p.drawPixel(x, y, 0xffffff00 | Math.round(alpha * 255f));
            }
        }
        return p;
    }

    /** Draw calls of the last frame. */
    int draws() {
        return draws;
    }

    @Override
    public void dispose() {
        disposeMeshes();
        if (dot != null) {
            dot.dispose();
            dot = null;
        }
        if (dotPixmap != null) {
            dotPixmap.dispose();
            dotPixmap = null;
        }
        if (leaf != null) {
            leaf.dispose();
            leaf = null;
            leafPixmap.dispose();
            leafPixmap = null;
        }
        materials.clear();
        meshCapacity = 0;
    }
}
