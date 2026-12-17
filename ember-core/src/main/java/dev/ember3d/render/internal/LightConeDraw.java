package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DepthTestAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.IntAttribute;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectSet;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.LightCone;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SpotLight;

/**
 * Draws every {@link LightCone} (F3-074), one draw call each. The shader works out the light along the line of sight;
 * the mesh only says which pixels. With the scene's depth at hand that is the far side of the cone, drawn in front of
 * everything, which also works from inside; without it the near side, which a wall may cut.
 */
final class LightConeDraw implements RenderableProvider, Disposable {

    static final int QUEUE = BillboardDraw.QUEUE + 1;
    private static final int SIDES = 24;
    private static final float MAX_ANGLE = 80f;
    private static final Log LOG = Log.get("render");

    /** What one cone is drawn with; reused from frame to frame. */
    static final class Cone {
        final Matrix4 place = new Matrix4();
        final Vector3 point = new Vector3();
        final Vector3 axis = new Vector3();
        final Color color = new Color();
        float length;
        float tangent;
        float strength;
        float softness;
        Material material;
        dev.ember3d.render.Material values;
        boolean farSide;
    }

    private final MaterialLibrary library;
    final Array<Cone> cones = new Array<>(true, 4);
    private final ObjectSet<String> reported = new ObjectSet<>();
    private final Matrix4 matrix = new Matrix4();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 middle = new Vector3();
    private World familyOf;
    private Family family;
    private int count;
    private int materialStamp = Integer.MIN_VALUE;
    private Mesh mesh;

    LightConeDraw(MaterialLibrary library) {
        this.library = library;
    }

    /** Works out this frame's cones; false when there are none in view. {@code depth}: the scene's depth is there. */
    boolean prepare(World world, float alpha, SceneLights lights, ViewCulling culling, int stamp, boolean depth) {
        if (gather(world, alpha, lights, culling) == 0) {
            return false;
        }
        ShaderEntry entry = library.entry(MaterialLibrary.LIGHT_CONE_SHADER);
        if (entry == null) {
            return false;
        }
        if (mesh == null) {
            createMesh();
        }
        boolean stale = materialStamp != stamp;
        materialStamp = stamp;
        for (int i = 0; i < cones.size; i++) {
            Cone c = cones.get(i);
            if (stale) {
                c.material = null;
            }
            if (i >= count) {
                continue;
            }
            if (c.material == null || c.farSide != depth) {
                material(c, entry, depth);
            }
            ParamTable table = RenderAccess.hooks().table(c.values);
            table.set("coneColor", 4, true, c.color.r, c.color.g, c.color.b, 1f);
            table.set("conePoint", 3, false, c.point.x, c.point.y, c.point.z, 0f);
            table.set("coneAxis", 3, false, c.axis.x, c.axis.y, c.axis.z, 0f);
            table.set("coneShape", 4, false, c.length, c.tangent, c.strength, c.softness);
        }
        return true;
    }

    /** Fills {@link #cones}; returns how many are to be drawn. Needs no OpenGL. */
    int gather(World world, float alpha, SceneLights lights, ViewCulling culling) {
        if (world != familyOf) {
            familyOf = world;
            family = world.family(LightCone.class, Transform.class);
        }
        count = 0;
        IntArray entities = family.entities();
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            LightCone c = world.get(entity, LightCone.class);
            SpotLight spot = world.get(entity, SpotLight.class);
            PointLight point = spot == null ? world.get(entity, PointLight.class) : null;
            if (!(c.length > 0f)) {
                report(world, entity, "length must be > 0, got " + c.length);
                continue;
            }
            if (c.color.a <= 0f && spot == null && point == null) {
                report(world, entity, "has no colour of its own and no SpotLight or PointLight to take one from");
                continue;
            }
            float strength = Math.max(0f, Math.min(1f, c.strength)) * lights.flicker(world, entity);
            if (!(strength > 0.002f)) {
                continue;
            }
            world.transforms().getInterpolatedWorldMatrix(entity, alpha, matrix);
            if (count == cones.size) {
                cones.add(new Cone());
            }
            Cone cone = cones.get(count);
            matrix.getTranslation(cone.point);
            cone.axis.set(0f, 0f, 1f).rot(matrix).nor();
            float angle = c.angle > 0f ? c.angle : spot != null ? spot.outerAngle : 30f;
            cone.tangent = MathUtils.tanDeg(MathUtils.clamp(angle, 0.5f, MAX_ANGLE));
            cone.length = c.length;
            cone.strength = strength;
            cone.softness = Math.max(0f, Math.min(1f, c.softness));
            cone.color.set(c.color.a > 0f ? c.color : spot != null ? spot.color : point.color);
            float half = cone.length * 0.5f;
            float wide = cone.length * cone.tangent;
            middle.set(cone.axis).scl(half).add(cone.point);
            if (!culling.inView(middle.x, middle.y, middle.z, (float) Math.sqrt(half * half + wide * wide))) {
                continue;
            }
            right.set(Math.abs(cone.axis.y) > 0.99f ? Vector3.X : Vector3.Y).crs(cone.axis).nor();
            up.set(cone.axis).crs(right);
            columns(cone.place, right.scl(wide), up.scl(wide), middle.set(cone.axis).scl(cone.length), cone.point);
            count++;
        }
        return count;
    }

    /** {@code Matrix4.set} with three axes would take them as rows. */
    private static void columns(Matrix4 out, Vector3 x, Vector3 y, Vector3 z, Vector3 point) {
        float[] m = out.idt().val;
        m[Matrix4.M00] = x.x;
        m[Matrix4.M10] = x.y;
        m[Matrix4.M20] = x.z;
        m[Matrix4.M01] = y.x;
        m[Matrix4.M11] = y.y;
        m[Matrix4.M21] = y.z;
        m[Matrix4.M02] = z.x;
        m[Matrix4.M12] = z.y;
        m[Matrix4.M22] = z.z;
        out.setTranslation(point);
    }

    private void report(World world, int entity, String problem) {
        String name = world.name(entity);
        String message = "LightCone on entity " + entity + (name == null ? "" : " ('" + name + "')") + ": " + problem;
        if (reported.add(message)) {
            LOG.error(message + "; it is not drawn");
        }
    }

    private void material(Cone c, ShaderEntry entry, boolean farSide) {
        c.farSide = farSide;
        c.values = RenderAccess.hooks().newMaterial(null, entry.file);
        EmberMaterialAttribute a = new EmberMaterialAttribute();
        a.entity = -1;
        a.entry = entry;
        a.queue = QUEUE;
        a.material = c.values;
        c.material = new Material("lightCone");
        c.material.set(a, new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE, 1f),
                new DepthTestAttribute(farSide ? GL20.GL_ALWAYS : GL20.GL_LEQUAL, false),
                IntAttribute.createCullFace(farSide ? GL20.GL_FRONT : GL20.GL_BACK));
    }

    /** A cone from the origin along +Z to 1, a little wider than 1 there so that its flat sides hold a round one. */
    private void createMesh() {
        float r = 1f / MathUtils.cos(MathUtils.PI / SIDES);
        float[] v = new float[(SIDES + 2) * 3];
        v[5] = 1f;   // 0 is the point, 1 the middle of the far end
        short[] indices = new short[SIDES * 6];
        for (int i = 0; i < SIDES; i++) {
            float around = MathUtils.PI2 * i / SIDES;
            v[(i + 2) * 3] = MathUtils.cos(around) * r;
            v[(i + 2) * 3 + 1] = MathUtils.sin(around) * r;
            v[(i + 2) * 3 + 2] = 1f;
            int a = i + 2;
            int b = (i + 1) % SIDES + 2;
            indices[i * 6] = 0;
            indices[i * 6 + 1] = (short) b;
            indices[i * 6 + 2] = (short) a;
            indices[i * 6 + 3] = 1;
            indices[i * 6 + 4] = (short) a;
            indices[i * 6 + 5] = (short) b;
        }
        mesh = new Mesh(true, SIDES + 2, indices.length, VertexAttribute.Position());
        mesh.setVertices(v);
        mesh.setIndices(indices);
    }

    @Override
    public void getRenderables(Array<Renderable> renderables, Pool<Renderable> pool) {
        for (int i = 0; i < count; i++) {
            Cone c = cones.get(i);
            Renderable r = pool.obtain();
            r.meshPart.set("lightCone", mesh, 0, SIDES * 6, GL20.GL_TRIANGLES);
            r.material = c.material;
            r.worldTransform.set(c.place);
            r.environment = null;
            r.bones = null;
            r.userData = null;
            r.shader = null;
            renderables.add(r);
        }
    }

    @Override
    public void dispose() {
        if (mesh != null) {
            mesh.dispose();
            mesh = null;
        }
        cones.clear();
        count = 0;
    }
}
