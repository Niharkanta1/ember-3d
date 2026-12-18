package dev.ember3d.spike.s311;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;

/**
 * One area of 32 × 32 m in one of four slots (throwaway): heights, the ground mesh, its collision in quarters, the
 * water, three kinds of grass, the trees and then the props, each step in a frame of its own. Built on S3-10's area.
 */
final class Area {

    static final int N = 65;
    static final int SIZE_MM = 32_000;
    static final int STEP_MM = SIZE_MM / (N - 1);
    static final int PROPS = 100;
    static final int GRASS_KINDS = 3;
    static final int TUFTS = 3_000;
    static final int BLADES = 5;
    static final String[] TREE_MODELS = {"model.tree-broadleaf", "model.tree-palm", "model.tree-canopy",
            "model.tree-bush"};
    private static final int PROPS_PER_FRAME = 25;
    private static final int TREE_ROWS_PER_FRAME = 5;
    private static final float STEP = STEP_MM / 1000f;
    private static final int STAGE_WATER = 6;
    private static final int STAGE_GRASS = 7;
    private static final int STAGE_TREES = STAGE_GRASS + 2 * GRASS_KINDS;   // fill, then upload, per kind
    private static final int STAGE_PROPS = STAGE_TREES + Scatter.TREE_CELLS / TREE_ROWS_PER_FRAME;
    private static final int STAGES = STAGE_PROPS + PROPS / PROPS_PER_FRAME;
    /** Root and tip colours of short, tall and flowering grass, and the flowers' tips. */
    private static final float[][] GRASS_COLOURS = {
            {0.20f, 0.42f, 0.16f, 0.52f, 0.78f, 0.30f},
            {0.26f, 0.44f, 0.14f, 0.74f, 0.80f, 0.34f},
            {0.20f, 0.44f, 0.18f, 0.46f, 0.74f, 0.30f},
            {0.20f, 0.44f, 0.18f, 0.98f, 0.62f, 0.78f}};

    final int slot;
    final Mesh mesh;
    final int ground;
    final int water;
    final int[] grass = new int[GRASS_KINDS];
    final int[] tufts = new int[GRASS_KINDS];
    /** The collision in four quarters of 16 × 16 m, one made a frame. */
    final int[] quarters = new int[4];
    final int[] heights = new int[N * N];
    final IntArray props = new IntArray();
    final IntArray trees = new IntArray();
    final FloatArray treePlaces = new FloatArray();
    final float[] placed = new float[PROPS * 3];
    final int[] treeKinds = new int[4];
    private final Mesh[] grassMeshes = new Mesh[GRASS_KINDS];
    private final float[][] grassVertices = new float[GRASS_KINDS][];
    private final float[] vertices;
    private final int stride;
    private final int position;
    private final int normal;
    private final int uv;
    private final GroundHeights source;
    private final int[] cell = new int[3];
    private int[] indices;
    int index = -1;
    int stage = -1;
    float age;
    int wetCells;
    int deepCells;
    int slopeGentle;
    int slopeSteep;
    int slopeBetween;
    int slopeCliff;

    Area(World world, int slot, Mesh mesh, Mesh[] grassMeshes, GroundHeights source) {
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
        world.add(ground, hidden("model.area-" + slot));
        water = world.create();
        world.add(water, new Transform());
        world.add(water, hidden("model.water"));
        for (int k = 0; k < GRASS_KINDS; k++) {
            this.grassMeshes[k] = grassMeshes[k];
            grassVertices[k] = new float[grassMeshes[k].getNumVertices() * grassMeshes[k].getVertexSize() / 4];
            grassMeshes[k].getVertices(grassVertices[k]);
            grass[k] = world.create();
            world.add(grass[k], new Transform());
            Model model = hidden("model.grass-" + slot + "-" + k);
            model.cull = false;   // the wind moves blades out of the bounds a little
            world.add(grass[k], model);
        }
        for (int q = 0; q < quarters.length; q++) {
            quarters[q] = world.create();
            world.add(quarters[q], new Transform());
        }
    }

    private static Model hidden(String asset) {
        Model model = new Model(asset);
        model.visible = false;
        return model;
    }

    /** Starts building area {@code index} here; the old one's props, trees and bodies are removed. */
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
        for (int i = 0; i < trees.size; i++) {
            world.destroy(trees.get(i));
        }
        trees.clear();
        treePlaces.clear();
        java.util.Arrays.fill(treeKinds, 0);
        for (int quarter : quarters) {
            world.remove(quarter, RigidBody.class);
        }
        world.get(ground, Model.class).visible = false;
        world.get(water, Model.class).visible = false;
        for (int g : grass) {
            world.get(g, Model.class).visible = false;
        }
    }

    boolean building() {
        return stage >= 0 && stage < STAGES;
    }

    /** Does the next step; returns its name. */
    String next(World world, Runnable makeBodies) {
        int s = stage++;
        float x0 = index * SIZE_MM / 1000f;
        if (s == 0) {
            heights();
            return "heights";
        }
        if (s == 1) {
            mesh();
            world.get(ground, Transform.class).teleport(x0, 0f, 0f);
            world.get(ground, Model.class).visible = true;
            return "mesh";
        }
        if (s < STAGE_WATER) {
            collision(world, s - 2);
            makeBodies.run();
            return "collision";
        }
        if (s == STAGE_WATER) {
            world.get(water, Transform.class).teleport(x0, GroundHeights.WATER_LEVEL / 1000f, 0f);
            world.get(water, Model.class).visible = wetCells > 0;
            return "water";
        }
        if (s < STAGE_TREES) {
            int k = (s - STAGE_GRASS) / 2;
            if ((s - STAGE_GRASS) % 2 == 0) {
                grass(k);
                return "grass fill";
            }
            grassMeshes[k].updateVertices(0, grassVertices[k]);
            world.get(grass[k], Transform.class).teleport(x0, 0f, 0f);
            world.get(grass[k], Model.class).visible = true;
            return "grass upload";
        }
        if (s < STAGE_PROPS) {
            trees(world, (s - STAGE_TREES) * TREE_ROWS_PER_FRAME, TREE_ROWS_PER_FRAME);
            makeBodies.run();
            return "trees";
        }
        props(world, (s - STAGE_PROPS) * PROPS_PER_FRAME, PROPS_PER_FRAME);
        makeBodies.run();
        return "props";
    }

    /** Shows or hides each layer, for the views that measure what each costs. */
    void show(World world, boolean showGround, boolean showProps, int grassKinds, boolean showTrees,
            boolean showWater) {
        world.get(ground, Model.class).visible = showGround;
        for (int i = 0; i < props.size; i++) {
            world.get(props.get(i), Model.class).visible = showProps;
        }
        for (int k = 0; k < GRASS_KINDS; k++) {
            world.get(grass[k], Model.class).visible = k < grassKinds;   // 1: short grass only
        }
        for (int i = 0; i < trees.size; i++) {
            world.get(trees.get(i), Model.class).visible = showTrees;
        }
        world.get(water, Model.class).visible = showWater && wetCells > 0;
    }

    /** Props drawn one at a time (S3-10) or all of a kind in one instanced draw. */
    void instanceProps(World world, boolean instanced) {
        for (int i = 0; i < props.size; i++) {
            world.get(props.get(i), Model.class).instanced = instanced;
        }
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

    /** The ground's height at x, z metres inside the area: the grid's triangles, as the mesh has them. */
    float groundAt(float x, float z) {
        float gx = MathUtils.clamp(x / STEP, 0f, N - 1.001f);
        float gz = MathUtils.clamp(z / STEP, 0f, N - 1.001f);
        int i = (int) gx;
        int j = (int) gz;
        float u = gx - i;
        float v = gz - j;
        float a = h(i, j);
        float b = h(i + 1, j);
        float c = h(i, j + 1);
        float d = h(i + 1, j + 1);
        return u + v <= 1f ? a + (b - a) * u + (c - a) * v : d + (c - d) * (1f - u) + (b - d) * (1f - v);
    }

    private void mesh() {
        slopeGentle = slopeSteep = slopeBetween = slopeCliff = 0;
        wetCells = deepCells = 0;
        float level = GroundHeights.WATER_LEVEL / 1000f;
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
                } else if (h(i, j) < level + 0.15f) {
                    color = 2;   // the shore and the bed under water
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
                    if (h(i, j) < level) {
                        wetCells++;
                        if (h(i, j) < level - GroundHeights.DEEP / 1000f) {
                            deepCells++;
                        }
                    }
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

    /** Writes every tuft of grass kind {@code kind} into its vertices; the blades left over collapse to a point. */
    private void grass(int kind) {
        Mesh target = grassMeshes[kind];
        VertexAttributes attributes = target.getVertexAttributes();
        int gStride = attributes.vertexSize / 4;
        int gPosition = attributes.findByUsage(VertexAttributes.Usage.Position).offset / 4;
        VertexAttribute colourAttribute = attributes.findByUsage(VertexAttributes.Usage.ColorUnpacked);
        int gColour = colourAttribute.offset / 4;
        float[] v = grassVertices[kind];
        float x0 = index * SIZE_MM / 1000f;
        int count = 0;
        for (int j = 0; j < Scatter.GRASS_CELLS && count < TUFTS; j++) {
            for (int i = 0; i < Scatter.GRASS_CELLS && count < TUFTS; i++) {
                if (Scatter.grass(source, index, i, j, cell) != kind) {
                    continue;
                }
                float x = cell[0] / 1000f - x0;
                float z = cell[1] / 1000f;
                float y = groundAt(x, z) - 0.04f;
                int k = cell[2];
                float tall = kind == Scatter.KIND_TALL ? 0.75f : kind == Scatter.KIND_FLOWERING ? 0.5f : 0.32f;
                tall *= 0.8f + (k & 63) / 160f;
                float tint = ((k >>> 6) & 31) / 31f * 0.12f - 0.06f;
                float turn = ((k >>> 11) & 1023) / 1024f * MathUtils.PI2;
                for (int b = 0; b < BLADES; b++) {
                    float a = turn + b * MathUtils.PI2 / BLADES;
                    float dx = MathUtils.cos(a);
                    float dz = MathUtils.sin(a);
                    float width = kind == Scatter.KIND_TALL ? 0.07f : 0.06f;
                    float lean = 0.12f + 0.05f * (b & 1);
                    float height = tall * (0.8f + 0.1f * ((b * 7 + k) % 4));
                    float[] colours = GRASS_COLOURS[kind == Scatter.KIND_FLOWERING && b == 0 ? 3 : kind];
                    int o = ((count * BLADES + b) * 3) * gStride;
                    blade(v, o, gStride, gPosition, gColour, x - dz * width, y, z + dx * width, colours, tint, false);
                    blade(v, o + gStride, gStride, gPosition, gColour, x + dz * width, y, z - dx * width, colours,
                            tint, false);
                    blade(v, o + 2 * gStride, gStride, gPosition, gColour, x + dx * lean, y + height, z + dz * lean,
                            colours, tint, true);
                }
                count++;
            }
        }
        tufts[kind] = count;
        for (int t = count * BLADES * 3; t < TUFTS * BLADES * 3; t++) {
            int o = t * gStride + gPosition;
            v[o] = 0f;
            v[o + 1] = -10f;
            v[o + 2] = 0f;
        }
    }

    private static void blade(float[] v, int o, int stride, int position, int colour, float x, float y, float z,
            float[] colours, float tint, boolean tip) {
        v[o + position] = x;
        v[o + position + 1] = y;
        v[o + position + 2] = z;
        int c = tip ? 3 : 0;
        v[o + colour] = colours[c] + tint;
        v[o + colour + 1] = colours[c + 1] + tint;
        v[o + colour + 2] = colours[c + 2] + tint * 0.5f;
        v[o + colour + 3] = 1f;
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

    /** Rows {@code from} to {@code from + rows} of the tree lattice: instanced models, trunks as static capsules. */
    private void trees(World world, int from, int rows) {
        float x0 = index * SIZE_MM / 1000f;
        for (int j = from; j < from + rows; j++) {
            for (int i = 0; i < Scatter.TREE_CELLS; i++) {
                int kind = Scatter.tree(source, index, i, j, cell);
                if (kind < 0) {
                    continue;
                }
                float x = cell[0] / 1000f;
                float z = cell[1] / 1000f;
                int k = cell[2];
                float size = 0.8f + (k & 127) / 254f;
                int e = world.create();
                Transform t = world.add(e, new Transform());
                t.teleport(x, groundAt(x - x0, z) - 0.1f, z);
                t.setRotation((k >>> 7) % 360, 0f, 0f);
                t.scale.set(size, size, size);
                Model model = new Model(TREE_MODELS[kind]);
                model.instanced = true;
                world.add(e, model);
                if (kind != Scatter.TREE_BUSH) {
                    RigidBody trunk = new RigidBody();   // radius and height times the tree's size
                    trunk.shape = RigidBody.Shape.CAPSULE;
                    trunk.radius = kind == Scatter.TREE_CANOPY ? 0.3f : 0.22f;
                    trunk.height = 3f;
                    trunk.offset.set(0f, 1.5f, 0f);
                    world.add(e, trunk);
                }
                trees.add(e);
                treePlaces.add(x);
                treePlaces.add(z);
                treeKinds[kind]++;
            }
        }
    }

    /** Scatters props by a rule from the seed: on dry ground, off the path and clear of trees (S3-10's rule). */
    private void props(World world, int from, int count) {
        Vector3 n = new Vector3();
        Quaternion q = new Quaternion();
        int tries = 0;
        int x0 = index * SIZE_MM;
        float level = GroundHeights.WATER_LEVEL / 1000f;
        while (props.size < Math.min(PROPS, from + count) && tries++ < 4000) {
            int k = props.size * 7919 + tries * 104729 + index * 15485863;
            int i = 2 + Math.floorMod(Scatter.hash(k), N - 4);
            int j = 2 + Math.floorMod(Scatter.hash(k + 1), N - 4);
            if (Math.abs(j * STEP_MM - GroundHeights.PATH_Z) < 3_500 || h(i, j) < level + 0.2f) {
                continue;
            }
            n.set(h(i - 1, j) - h(i + 1, j), 2f * STEP, h(i, j - 1) - h(i, j + 1)).nor();
            float slope = MathUtils.acos(n.y) * MathUtils.radDeg;
            int kind = props.size % 3;
            if (slope > 30f || kind == 2 && slope > 5f || kind == 1 && slope > 2f) {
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
            for (int p = 0; p < treePlaces.size && free; p += 2) {
                float dx = treePlaces.get(p) - x;
                float dz = treePlaces.get(p + 1) - z;
                free = dx * dx + dz * dz > 2.25f;
            }
            if (!free) {
                continue;
            }
            float half = kind == 2 ? 0.5f : 0.3f;
            float y = h(i, j) + half / n.y + 0.02f;
            int e = world.create();
            Transform t = world.add(e, new Transform());
            q.setFromCross(Vector3.Y, n);
            t.teleport(x, y, z);
            t.rotation.set(q);
            world.add(e, prop(t, kind, world, e));
            placed[props.size * 3] = x;
            placed[props.size * 3 + 1] = y;
            placed[props.size * 3 + 2] = z;
            props.add(e);
        }
    }

    /** A box, ball or barrel at {@code t}: its body; its model is added too. */
    static RigidBody prop(Transform t, int kind, World world, int e) {
        RigidBody body = new RigidBody();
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
        return body;
    }
}
