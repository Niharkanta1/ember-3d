package dev.ember3d.spike.s310;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;

/**
 * One area of 32 × 32 m in one of four slots (throwaway): heights, then the slot's mesh, then its collision, then its
 * props, each in a frame of its own.
 */
final class Area {

    static final int N = 65;
    static final int SIZE_MM = 32_000;
    static final int STEP_MM = SIZE_MM / (N - 1);
    static final int PROPS = 100;
    private static final int PROPS_PER_FRAME = 25;
    private static final float STEP = STEP_MM / 1000f;

    final int slot;
    final Mesh mesh;
    final int ground;
    /** The collision in four quarters of 16 × 16 m, one made a frame. */
    final int[] quarters = new int[4];
    final int[] heights = new int[N * N];
    final IntArray props = new IntArray();
    final float[] placed = new float[PROPS * 3];
    private final float[] vertices;
    private final int stride;
    private final int position;
    private final int normal;
    private final int uv;
    private final GroundHeights source;
    private int[] indices;
    int index = -1;
    /** 0 heights, 1 mesh, 2 to 5 collision by quarters, 6.. props, then done. */
    int stage = -1;
    float age;
    int slopeGentle;
    int slopeSteep;
    int slopeBetween;
    int slopeCliff;

    Area(World world, int slot, Mesh mesh, GroundHeights source) {
        this.slot = slot;
        this.mesh = mesh;
        this.source = source;
        VertexAttributes attributes = mesh.getVertexAttributes();
        stride = attributes.vertexSize / 4;
        position = attributes.findByUsage(VertexAttributes.Usage.Position).offset / 4;
        normal = attributes.findByUsage(VertexAttributes.Usage.Normal).offset / 4;
        VertexAttribute texture = attributes.findByUsage(VertexAttributes.Usage.TextureCoordinates);
        uv = texture.offset / 4;
        vertices = new float[mesh.getNumVertices() * stride];
        mesh.getVertices(vertices);
        ground = world.create();
        world.add(ground, new Transform());
        Model model = new Model("model.area-" + slot);
        model.visible = false;
        world.add(ground, model);
        for (int q = 0; q < quarters.length; q++) {
            quarters[q] = world.create();
            world.add(quarters[q], new Transform());
        }
    }

    /** Starts building area {@code index} here; the old one's props and body are removed. */
    void start(World world, int index) {
        clear(world);
        this.index = index;
        stage = 0;
        age = 0f;
    }

    void clear(World world) {
        for (int i = 0; i < props.size; i++) {
            world.destroy(props.get(i));
        }
        props.clear();
        for (int quarter : quarters) {
            world.remove(quarter, RigidBody.class);
        }
        world.get(ground, Model.class).visible = false;
    }

    boolean building() {
        return stage >= 0 && stage < 6 + PROPS / PROPS_PER_FRAME;
    }

    /** Does the next stage; returns its name. */
    String next(World world, Runnable makeBodies) {
        int s = stage++;
        if (s == 0) {
            heights();
            return "heights";
        }
        if (s == 1) {
            mesh();
            world.get(ground, Transform.class).teleport(index * SIZE_MM / 1000f, 0f, 0f);
            world.get(ground, Model.class).visible = true;
            return "mesh";
        }
        if (s < 6) {
            collision(world, s - 2);
            makeBodies.run();
            return "collision";
        }
        props(world, (s - 6) * PROPS_PER_FRAME, PROPS_PER_FRAME);
        makeBodies.run();
        return "props";
    }

    void heights() {
        int x0 = index * SIZE_MM;
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                heights[j * N + i] = source.height(x0 + i * STEP_MM, j * STEP_MM);
            }
        }
    }

    private float h(int i, int j) {
        i = MathUtils.clamp(i, 0, N - 1);
        j = MathUtils.clamp(j, 0, N - 1);
        return heights[j * N + i] / 1000f;
    }

    private void mesh() {
        slopeGentle = slopeSteep = slopeBetween = slopeCliff = 0;
        Vector3 n = new Vector3();
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                int o = (j * N + i) * stride;
                vertices[o + position + 1] = h(i, j);
                n.set(h(i - 1, j) - h(i + 1, j), 2f * STEP, h(i, j - 1) - h(i, j + 1)).nor();
                vertices[o + normal] = n.x;
                vertices[o + normal + 1] = n.y;
                vertices[o + normal + 2] = n.z;
                float slope = MathUtils.acos(n.y) * MathUtils.radDeg;
                int color;
                if (Math.abs(j * STEP_MM - GroundHeights.PATH_Z) <= 2_000) {
                    color = 5;
                } else if (slope > 50f) {
                    color = 4;
                } else if (slope > 30f) {
                    color = 3;
                } else if (h(i, j) > 11f) {
                    color = 6;
                } else {
                    color = ((i / 6 + j / 5) & 1) == 0 ? 0 : 1;
                }
                vertices[o + uv] = (color + 0.5f) / 8f;
                vertices[o + uv + 1] = 0.5f;
                if (i < N - 1 && j < N - 1) {
                    float dx = (h(i + 1, j) - h(i, j)) / STEP;
                    float dz = (h(i, j + 1) - h(i, j)) / STEP;
                    float cell = MathUtils.atan2((float) Math.sqrt(dx * dx + dz * dz), 1f) * MathUtils.radDeg;
                    if (cell <= 30f) {
                        slopeGentle++;
                    } else if (cell <= 45f) {
                        slopeSteep++;
                    } else if (cell <= 60f) {
                        slopeBetween++;
                    } else {
                        slopeCliff++;
                    }
                }
            }
        }
        mesh.updateVertices(0, vertices);
    }

    private static final int Q = (N - 1) / 2 + 1;
    private static final float[] BARREL = new float[8 * 2 * 3];

    static {
        for (int k = 0; k < 8; k++) {
            float a = k * MathUtils.PI2 / 8f;
            for (int e = 0; e < 2; e++) {
                int o = (k * 2 + e) * 3;
                BARREL[o] = 0.5f * MathUtils.cos(a);
                BARREL[o + 1] = e == 0 ? -1f : 1f;
                BARREL[o + 2] = 0.5f * MathUtils.sin(a);
            }
        }
    }

    /** Quarter {@code q} (0 to 3) of the ground as a static triangle mesh. */
    private void collision(World world, int q) {
        if (indices == null) {
            indices = new int[(Q - 1) * (Q - 1) * 6];
            int k = 0;
            for (int j = 0; j < Q - 1; j++) {
                for (int i = 0; i < Q - 1; i++) {
                    int a = j * Q + i;
                    int b = a + 1;
                    int c = a + Q;
                    int d = c + 1;
                    indices[k++] = a;
                    indices[k++] = c;
                    indices[k++] = b;
                    indices[k++] = b;
                    indices[k++] = c;
                    indices[k++] = d;
                }
            }
        }
        int i0 = (q % 2) * (Q - 1);
        int j0 = (q / 2) * (Q - 1);
        RigidBody body = new RigidBody();
        body.type = RigidBody.Type.STATIC;
        body.shape = RigidBody.Shape.MESH;
        body.friction = 0.8f;
        body.vertices = new float[Q * Q * 3];
        for (int j = 0; j < Q; j++) {
            for (int i = 0; i < Q; i++) {
                int o = (j * Q + i) * 3;
                body.vertices[o] = i * STEP;
                body.vertices[o + 1] = h(i0 + i, j0 + j);
                body.vertices[o + 2] = j * STEP;
            }
        }
        body.indices = indices;
        world.get(quarters[q], Transform.class).teleport(index * SIZE_MM / 1000f + i0 * STEP, 0f, j0 * STEP);
        world.add(quarters[q], body);
    }

    /** Scatters props by a rule from the seed: boxes on ground up to 30 degrees, round ones only where nearly flat. */
    private void props(World world, int from, int count) {
        Vector3 n = new Vector3();
        Quaternion q = new Quaternion();
        int tries = 0;
        int x0 = index * SIZE_MM;
        while (props.size < Math.min(PROPS, from + count) && tries++ < 4000) {
            int k = props.size * 7919 + tries * 104729 + index * 15485863;
            int i = 2 + Math.floorMod(hash(k), N - 4);
            int j = 2 + Math.floorMod(hash(k + 1), N - 4);
            if (Math.abs(j * STEP_MM - GroundHeights.PATH_Z) < 3_500) {
                continue;
            }
            n.set(h(i - 1, j) - h(i + 1, j), 2f * STEP, h(i, j - 1) - h(i, j + 1)).nor();
            float slope = MathUtils.acos(n.y) * MathUtils.radDeg;
            int kind = props.size % 3;
            if (slope > 30f || kind == 2 && slope > 5f || kind == 1 && slope > 2f) {   // round ones where nearly flat
                continue;
            }
            float x = x0 / 1000f + i * STEP;
            float z = j * STEP;
            boolean free = true;
            for (int p = 0; p < props.size && free; p++) {
                float dx = placed[p * 3] - x;
                float dz = placed[p * 3 + 2] - z;
                free = dx * dx + dz * dz > 1.44f;
            }
            if (!free) {
                continue;
            }
            float half = kind == 2 ? 0.5f : 0.3f;   // the hull and the drawn capsule are 1 m high at a scale of 0.5
            float y = h(i, j) + half / n.y + 0.02f;
            int e = world.create();
            Transform t = world.add(e, new Transform());
            q.setFromCross(Vector3.Y, n);
            t.teleport(x, y, z);
            t.rotation.set(q);
            RigidBody body = new RigidBody();   // the default sizes times the scale: 0.6 m, r 0.3, r 0.25 and 1 m
            body.type = RigidBody.Type.DYNAMIC;
            body.friction = 0.8f;
            if (kind == 0) {
                body.shape = RigidBody.Shape.BOX;
                t.scale.set(0.6f, 0.6f, 0.6f);
                world.add(e, new Model("model.box"));
            } else if (kind == 1) {
                body.shape = RigidBody.Shape.SPHERE;
                body.angularDamping = 2f;
                t.scale.set(0.6f, 0.6f, 0.6f);
                world.add(e, new Model("model.sphere"));
            } else {
                body.shape = RigidBody.Shape.HULL;   // a barrel with flat ends: an eight-sided prism
                body.vertices = BARREL;
                t.scale.set(0.5f, 0.5f, 0.5f);
                world.add(e, new Model("model.capsule"));
            }
            world.add(e, body);
            placed[props.size * 3] = x;
            placed[props.size * 3 + 1] = y;
            placed[props.size * 3 + 2] = z;
            props.add(e);
        }
    }

    private static int hash(int k) {
        int h = k * 0x9e3779b1;
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        return h & 0x7fffffff;
    }
}
