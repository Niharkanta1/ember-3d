package dev.ember3d.render.internal;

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
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GroundShadow;
import dev.ember3d.render.Model;
import net.mgsx.gltf.scene3d.attributes.PBRTextureAttribute;

/** Draws every {@link GroundShadow} (F3-073) as a flat quad on the ground, all in one draw call, just below decals. */
final class GroundShadowDraw implements RenderableProvider, Disposable {

    private static final int FLOATS = 4 * DecalPool.VERTEX_FLOATS;
    private static final int PICTURE = 64;
    /** Below this height above the ground, in metres, the sun's shadow of the entity makes it fade out. */
    static final float FADE_IN = 0.8f;
    /** How much wider it is at its greatest height. */
    private static final float WIDER = 0.5f;

    private final MaterialLibrary library;
    private final Vector3 point = new Vector3();
    private final Vector3 feet = new Vector3();
    private World familyOf;
    private Family family;
    private float[] vertices = new float[0];
    private int count;
    private Mesh mesh;
    private int capacity;
    private Pixmap pixels;
    private Texture picture;
    private Material material;
    private int materialStamp = Integer.MIN_VALUE;

    GroundShadowDraw(MaterialLibrary library) {
        this.library = library;
    }

    /** Writes this frame's quads; false when there are none. {@code sun}: models cast a shadow of the sun. */
    boolean prepare(World world, float alpha, boolean sun, int stamp) {
        if (write(world, alpha, sun) == 0) {
            return false;
        }
        if (mesh == null || capacity < vertices.length / FLOATS) {
            createMesh(vertices.length / FLOATS);
        }
        mesh.setVertices(vertices, 0, count * FLOATS);
        if (material == null || materialStamp != stamp) {
            materialStamp = stamp;
            material = material();
        }
        return material != null;
    }

    /** Fills {@link #vertices}; returns the number of shadows. Needs no OpenGL. */
    int write(World world, float alpha, boolean sun) {
        if (world != familyOf) {
            familyOf = world;
            family = world.family(GroundShadow.class, Transform.class);
        }
        count = 0;
        IntArray entities = family.entities();
        if (vertices.length < entities.size * FLOATS) {
            vertices = new float[Math.max(8, entities.size * 2) * FLOATS];
        }
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            GroundShadow s = world.get(entity, GroundShadow.class);
            if (!s.onGround) {
                continue;
            }
            s.getInterpolatedPoint(alpha, point);
            world.transforms().getInterpolatedWorldPosition(entity, alpha, feet);
            float height = Math.max(0f, feet.y - point.y);
            float dark = darkness(s, height, sun && world.has(entity, Model.class));
            float size = s.radius * Math.max(0f, Math.min(1f, s.fit)) * (1f + WIDER * height / s.maxHeight);
            if (dark > 0.002f && size > 0.001f) {
                quad(count++ * FLOATS, s.normal, size, dark);
            }
        }
        return count;
    }

    static float darkness(GroundShadow s, float height, boolean sun) {
        float up = 1f - height / s.maxHeight;
        if (!(up > 0f) || !(s.strength > 0f)) {
            return 0f;
        }
        float dark = Math.min(1f, s.strength) * up;
        if (sun && height < FADE_IN) {
            float t = height / FADE_IN;
            dark *= t * t * (3f - 2f * t);
        }
        return dark;
    }

    /** One quad around {@link #point}. */
    private void quad(int at, Vector3 n, float size, float dark) {
        // two axes in the ground: the world's X laid onto it, and what is square to both
        float ux = 1f - n.x * n.x;
        float uy = -n.x * n.y;
        float uz = -n.x * n.z;
        float length = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (length < 1e-3f) {
            ux = 0f;
            uy = 0f;
            uz = 1f;
            length = 1f;
        }
        ux *= size / length;
        uy *= size / length;
        uz *= size / length;
        float vx = uy * n.z - uz * n.y;
        float vy = uz * n.x - ux * n.z;
        float vz = ux * n.y - uy * n.x;
        float lift = DecalPool.LIFT;
        for (int corner = 0; corner < 4; corner++) {
            float a = corner == 1 || corner == 2 ? 1f : -1f;
            float b = corner >= 2 ? 1f : -1f;
            vertices[at++] = point.x + n.x * lift + ux * a + vx * b;
            vertices[at++] = point.y + n.y * lift + uy * a + vy * b;
            vertices[at++] = point.z + n.z * lift + uz * a + vz * b;
            vertices[at++] = (a + 1f) * 0.5f;
            vertices[at++] = (b + 1f) * 0.5f;
            vertices[at++] = 0f;
            vertices[at++] = 0f;
            vertices[at++] = 0f;
            vertices[at++] = dark;
        }
    }

    float[] vertices() {
        return vertices;
    }

    private void createMesh(int quads) {
        if (mesh != null) {
            mesh.dispose();
        }
        capacity = quads;
        mesh = new Mesh(false, quads * 4, quads * 6, VertexAttribute.Position(), VertexAttribute.TexCoords(0),
                VertexAttribute.ColorUnpacked());
        short[] indices = new short[quads * 6];
        for (int i = 0, v = 0; i < indices.length; i += 6, v += 4) {
            indices[i] = (short) v;
            indices[i + 1] = (short) (v + 1);
            indices[i + 2] = (short) (v + 2);
            indices[i + 3] = (short) (v + 2);
            indices[i + 4] = (short) (v + 3);
            indices[i + 5] = (short) v;
        }
        mesh.setIndices(indices);
    }

    private Material material() {
        ShaderEntry entry = library.entry(DecalDraw.SHADER);
        if (entry == null) {
            return null;
        }
        if (picture == null) {
            pixels = new Pixmap(PICTURE, PICTURE, Pixmap.Format.RGBA8888);
            pixels.setBlending(Pixmap.Blending.None);
            for (int y = 0; y < PICTURE; y++) {
                for (int x = 0; x < PICTURE; x++) {
                    float dx = (x + 0.5f) / PICTURE * 2f - 1f;
                    float dy = (y + 0.5f) / PICTURE * 2f - 1f;
                    float t = Math.max(0f, Math.min(1f, (1f - (float) Math.sqrt(dx * dx + dy * dy)) / 0.6f));
                    pixels.drawPixel(x, y, Math.round(255f * t * t * (3f - 2f * t)));
                }
            }
            // managed, with its pixels kept: it comes back by itself when Android drops the textures
            picture = new Texture(new PixmapTextureData(pixels, null, false, false, true));
            picture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        }
        EmberMaterialAttribute a = new EmberMaterialAttribute();
        a.entity = -1;
        a.entry = entry;
        a.queue = DecalDraw.QUEUE - 1;
        Material m = new Material("groundShadow");
        m.set(a, PBRTextureAttribute.createBaseColorTexture(picture),
                new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, 1f),
                new DepthTestAttribute(GL20.GL_LEQUAL, false), IntAttribute.createCullFace(0));
        return m;
    }

    @Override
    public void getRenderables(Array<Renderable> renderables, Pool<Renderable> pool) {
        Renderable r = pool.obtain();
        r.meshPart.set("groundShadows", mesh, 0, count * 6, GL20.GL_TRIANGLES);
        r.material = material;
        r.worldTransform.idt();
        r.environment = null;
        r.bones = null;
        r.userData = null;
        r.shader = null;
        renderables.add(r);
    }

    @Override
    public void dispose() {
        if (mesh != null) {
            mesh.dispose();
            mesh = null;
        }
        if (picture != null) {
            picture.dispose();
            pixels.dispose();
            picture = null;
            pixels = null;
        }
        material = null;
    }
}
