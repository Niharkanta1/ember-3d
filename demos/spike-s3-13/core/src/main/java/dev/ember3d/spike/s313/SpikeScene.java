package dev.ember3d.spike.s313;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import jolt.JoltNew;
import jolt.math.Quat;
import jolt.math.Vec3;
import jolt.physics.collision.shape.BoxShape;
import jolt.physics.collision.shape.ShapeResult;
import jolt.physics.collision.shape.StaticCompoundShapeSettings;

/** Spike S3-13 (throwaway): ways to draw tiles, terrain and trees, one after the other, with their times. */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");
    private static final int CELLS = 100;
    private static final float CELL = 2f;
    private static final float WARM = 2f;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int QUERIES = 8;
    private static final float[] GREY = {0.42f, 0.42f, 0.46f};
    private static final float[] DARK = {0.3f, 0.3f, 0.34f};
    private static final float[] BRICK = {0.5f, 0.32f, 0.22f};
    private static final float[] BARK = {0.3f, 0.19f, 0.1f};
    private static final float[] LEAF = {0.15f, 0.36f, 0.1f};

    private final Map<String, Runnable> cases = new LinkedHashMap<>();
    private final List<String> names = new ArrayList<>();
    private final IntArray entities = new IntArray();
    private final List<String> models = new ArrayList<>();
    private final MeshMaker maker = new MeshMaker();
    private final MeshMaker[] piece = {new MeshMaker(), new MeshMaker(), new MeshMaker(), new MeshMaker()};
    private final MeshMaker tree = new MeshMaker();
    private final FloatArray frames = new FloatArray();
    private final FloatArray laps = new FloatArray();
    private final FloatArray cpu = new FloatArray();
    private final FloatArray gpu = new FloatArray();
    private final IntBuffer queries = BufferUtils.newIntBuffer(QUERIES);
    private final IntBuffer answer = BufferUtils.newIntBuffer(1);
    private boolean timer;
    private int asked;
    private int answered;
    private boolean asking;
    private int at = -1;
    private float time;
    private float left;
    private long last;
    private long begun;
    private long begunCpu;
    private int calls;
    private int culled;
    private long meshBytes;
    private float slowest;     // one chunk
    private float made;
    private boolean land;
    private int texturesOf;
    private int lodCells;      // 0: no levels
    private IntArray lods = new IntArray();   // three entities a chunk
    private Label caption;

    @Override
    protected void enter(EngineContext context) {
        caption = new Label("", ui().skin());
        caption.setPosition(20f, 20f);
        ui().stage().addActor(caption);
        ui().stage().addActor(new Actor() {
            @Override
            public void draw(Batch batch, float alpha) {
                batch.flush();
                drawn();
            }
        });
        String extensions = Gdx.gl.glGetString(0x1F02) + " " + Gdx.graphics.supportsExtension(
                "GL_EXT_disjoint_timer_query");
        timer = Gdx.app.getType() != com.badlogic.gdx.Application.ApplicationType.Android
                || Gdx.graphics.supportsExtension("GL_EXT_disjoint_timer_query");
        Gdx.gl30.glGenQueries(QUERIES, queries);
        report("GL " + extensions + ", GPU times " + timer + ", level " + context.renderer().graphicsLevel()
                + ", scale " + context.renderer().renderScale());
        piece[0].box(0, -0.1f, 0, 1.98f, 0.1f, 1.98f, 0.04f, GREY);
        piece[1].box(0, -0.1f, 0, 1.98f, 0.08f, 1.98f, 0.04f, DARK);
        piece[1].box(-0.45f, -0.05f, 0.3f, 1f, 0.05f, 1.2f, 0.05f, GREY);
        piece[1].box(0.55f, -0.05f, -0.4f, 0.8f, 0.05f, 1f, 0.05f, GREY);
        piece[2].box(0, 0, 0, 2f, 0.3f, 0.4f, 0f, DARK);
        piece[2].box(0, 0.3f, 0, 2f, 2.4f, 0.28f, 0f, BRICK);
        piece[2].box(0, 2.7f, 0, 2f, 0.3f, 0.4f, 0.05f, DARK);
        piece[3].box(0, 0, 0, 2f, 3f, 2f, 0.06f, DARK);
        tree.ball(0, 1.6f, 0, 0.22f, 1.9f, 6, 4, BARK);
        tree.ball(0, 3.9f, 0, 1.5f, 1.2f, 9, 6, LEAF);
        tree.ball(0.9f, 3.2f, 0.4f, 1f, 0.8f, 8, 5, LEAF);
        tree.ball(-0.8f, 3.4f, -0.5f, 1f, 0.8f, 8, 5, LEAF);

        cases.put("empty", () -> { });
        cases.put("tiles merged 8", () -> tilesMerged(8));
        cases.put("tiles merged 16", () -> tilesMerged(16));
        cases.put("tiles merged 32", () -> tilesMerged(32));
        cases.put("tiles instanced", () -> tilesEach(true));
        cases.put("tiles records 16", () -> tilesRecords(16));
        cases.put("tiles entities", () -> tilesEach(false));
        cases.put("land 32 lod1", () -> terrain(32, 1, "ground", false));
        cases.put("land 32 lod2", () -> terrain(32, 2, "ground", false));
        cases.put("land 32 lod3", () -> terrain(32, 3, "ground", false));
        cases.put("land 64 lod1", () -> terrain(64, 1, "ground", false));
        cases.put("land 64 lod2", () -> terrain(64, 2, "ground", false));
        cases.put("land 64 lod3", () -> terrain(64, 3, "ground", false));
        for (String s : new String[] {"splat1", "splat2", "splat4", "splat4v"}) {
            cases.put("land 32 " + s + " 512", () -> {
                textures(512);
                terrain(32, 3, s, s.equals("splat4v"));
            });
        }
        cases.put("land 32 splat4 1024", () -> {
            textures(1024);
            terrain(32, 3, "splat4", false);
        });
        cases.put("land 64 splat4 512", () -> {
            textures(512);
            terrain(64, 1, "splat4", false);
        });
        cases.put("trees entities", () -> trees(0));
        cases.put("trees instanced", () -> trees(1));
        cases.put("trees instanced shadows", () -> trees(2));
        cases.put("trees merged 32", () -> trees(3));
        for (int k = 0; k < 4; k++) {
            int parts = k;
            cases.put("probe " + k, () -> probe(parts));
        }
        cases.put("everything", () -> everything(2));
        cases.put("everything trees merged", () -> everything(3));
        for (String n : cases.keySet()) {
            if (SpikeDemo.only.isEmpty() ? !n.startsWith("probe")
                    : ("," + SpikeDemo.only + ",").contains("," + n + ",") || n.contains(SpikeDemo.only)) {
                names.add(n);
            }
        }
        if (SpikeDemo.backwards) {
            java.util.Collections.reverse(names);
        }
        if (SpikeDemo.only.isEmpty() || SpikeDemo.only.equals("physics")) {
            physics();
        }
        next();
    }

    private void report(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
    }

    // ---- Tiles ----

    private interface Placed {
        void put(int kind, float x, float z, int quarters);
    }

    /** The pieces of some cells: rooms of ten cells with doors, a twentieth of the cells solid. */
    private static int tiles(int x0, int z0, int size, Placed out) {
        int count = 0;
        for (int z = z0; z < Math.min(CELLS, z0 + size); z++) {
            for (int x = x0; x < Math.min(CELLS, x0 + size); x++) {
                int hash = (x * 73_856_093 ^ z * 19_349_663) >>> 7;
                float cx = x * CELL + 1f;
                float cz = z * CELL + 1f;
                boolean solid = hash % 20 == 0 && x % 10 != 0 && z % 10 != 0;
                out.put(solid ? 3 : hash % 5 == 1 ? 1 : 0, cx, cz, 0);
                count++;
                if (x % 10 == 0 && z % 10 / 2 != 2) {
                    out.put(2, cx - 1f, cz, 1);
                    count++;
                }
                if (z % 10 == 0 && x % 10 / 2 != 2) {
                    out.put(2, cx, cz - 1f, 0);
                    count++;
                }
            }
        }
        return count;
    }

    private void tilesMerged(int size) {
        for (int z = 0; z < CELLS; z += size) {
            for (int x = 0; x < CELLS; x += size) {
                long t = System.nanoTime();
                for (int m = 0; m < 2; m++) {
                    boolean walls = m == 1;
                    maker.clear();
                    float ox = x * CELL;
                    float oz = z * CELL;
                    tiles(x, z, size, (kind, px, pz, q) -> {
                        if (kind >= 2 == walls) {
                            maker.add(piece[kind], px - ox, 0, pz - oz, q, 1f);
                        }
                    });
                    if (maker.indices > 0) {
                        spawn(model(maker), walls ? "material.wall" : "material.floor", ox, 0, oz, 0, 1f);
                    }
                }
                slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6f);
            }
        }
    }

    private String[] pieces() {
        String[] ids = new String[4];
        for (int i = 0; i < 4; i++) {
            ids[i] = model(piece[i]);
        }
        return ids;
    }

    private void tilesEach(boolean instanced) {
        String[] ids = pieces();
        int n = tiles(0, 0, CELLS, (kind, x, z, q) -> spawn(ids[kind], kind >= 2 ? "material.wall" : "material.floor",
                x, 0, z, q, 1f).instanced = instanced);
        report("  " + n + " pieces");
    }

    private void tilesRecords(int size) {
        String[] ids = pieces();
        for (int z = 0; z < CELLS; z += size) {
            for (int x = 0; x < CELLS; x += size) {
                long t = System.nanoTime();
                float ox = x * CELL;
                float oz = z * CELL;
                for (int k = 0; k < 4; k++) {
                    int kind = k;
                    int[] n = {0};
                    tiles(x, z, size, (i, px, pz, q) -> n[0] += i == kind ? 1 : 0);
                    if (n[0] == 0) {
                        continue;
                    }
                    ModelInstances copies = new ModelInstances();
                    copies.model = ids[k];
                    copies.material = "material.records";
                    ByteBuffer records = copies.records(n[0]);
                    n[0] = 0;
                    tiles(x, z, size, (i, px, pz, q) -> {
                        if (i == kind) {
                            InstanceRecord.put(records, n[0]++, px - ox, 0, pz - oz, 1f, q * 90f, 0, 0f);
                        }
                    });
                    copies.bounds.set(new Vector3(-1f, 0, -1f), new Vector3(size * CELL + 1f, 3f, size * CELL + 1f));
                    copies.changed();
                    meshBytes += n[0] * 16L;
                    int e = world().create();
                    world().add(e, new Transform()).position.set(ox, 0, oz);
                    world().add(e, copies);
                    entities.add(e);
                }
                slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6f);
            }
        }
    }

    // ---- Terrain ----

    private void terrain(int cells, int levels, String material, boolean weights) {
        land = true;
        lodCells = levels > 1 ? cells : 0;
        for (int z = 0; z < Land.SIZE; z += cells) {
            for (int x = 0; x < Land.SIZE; x += cells) {
                long t = System.nanoTime();
                for (int l = 0; l < 3; l++) {
                    if (l >= levels) {
                        if (lodCells > 0) {
                            lods.add(World.NONE);
                        }
                        continue;
                    }
                    Land.chunk(maker, x, z, cells, 1 << l, weights);
                    spawn(model(maker), "material." + material, x, 0, z, 0, 1f);
                    if (lodCells > 0) {
                        lods.add(entities.peek());
                    }
                }
                slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6f);
            }
        }
    }

    /** The levels of detail by distance: 1 m to 48 m, 2 m to 96 m, 4 m beyond. */
    private void levels(Vector3 eye) {
        for (int i = 0; i < lods.size; i += 3) {
            Vector3 p = world().get(lods.get(i), Transform.class).position;
            float half = lodCells / 2f;
            float dx = Math.max(0f, Math.abs(eye.x - p.x - half) - half);
            float dz = Math.max(0f, Math.abs(eye.z - p.z - half) - half);
            float far = (float) Math.sqrt(dx * dx + dz * dz);
            int want = far < 32f ? 0 : far < 80f || lods.get(i + 2) == World.NONE ? 1 : 2;
            for (int l = 0; l < 3; l++) {
                if (lods.get(i + l) != World.NONE) {
                    world().get(lods.get(i + l), Model.class).visible = l == want;
                }
            }
        }
    }

    /** Fills the layers' textures, with mipmaps, and the weights. */
    private void textures(int size) {
        if (texturesOf == size) {
            return;
        }
        texturesOf = size;
        int[] colours = {0x5f8a3cff, 0x8a6b45ff, 0x7c7c80ff, 0xc9b27aff};
        for (int i = 0; i < 4; i++) {
            Random random = new Random(i);
            Pixmap p = new Pixmap(size, size, Pixmap.Format.RGB888);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int light = 215 + random.nextInt(40);
                    int c = colours[i];
                    p.drawPixel(x, y, (c >>> 24) * light / 255 << 24 | (c >>> 16 & 255) * light / 255 << 16
                            | (c >>> 8 & 255) * light / 255 << 8 | 255);
                }
            }
            fill("texture.layer" + i, p, true);
        }
        Pixmap w = new Pixmap(256, 256, Pixmap.Format.RGB888);
        float[] v = new float[4];
        for (int z = 0; z < 256; z++) {
            for (int x = 0; x < 256; x++) {
                Land.weights(x, z, v);
                w.drawPixel(x, z, (int) (v[0] * 255) << 24 | (int) (v[1] * 255) << 16 | (int) (v[2] * 255) << 8 | 255);
            }
        }
        fill("texture.weights", w, false);
    }

    private void fill(String id, Pixmap p, boolean mipmaps) {
        Texture t = context().assets().get(id, Texture.class);
        t.load(new PixmapTextureData(p, null, mipmaps, false, t.isManaged()));
        t.setFilter(mipmaps ? Texture.TextureFilter.MipMapLinearLinear : Texture.TextureFilter.Linear,
                Texture.TextureFilter.Linear);
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
    }

    // ---- Trees and the rest ----

    /** 150 of them within 70 m of the middle. */
    private void trees(int way) {
        terrain(32, 3, "ground", false);
        plant(way);
    }

    /** Three instanced things: 0 all of the tree, 1 the tree turned round, 2 boxes, 3 one ball. */
    private void probe(int parts) {
        terrain(32, 3, "ground", false);
        context().renderer().graphics().instancedShadows = true;
        context().renderer().setGraphicsLevel(context().renderer().graphicsLevel());
        MeshMaker m = new MeshMaker();
        if (parts == 0) {
            m = tree;
        } else if (parts == 1) {
            m.ball(-0.8f, 3.4f, -0.5f, 1f, 0.8f, 8, 5, LEAF);
            m.ball(0.9f, 3.2f, 0.4f, 1f, 0.8f, 8, 5, LEAF);
            m.ball(0, 3.9f, 0, 1.5f, 1.2f, 9, 6, LEAF);
            m.ball(0, 1.6f, 0, 0.22f, 1.9f, 6, 4, BARK);
        } else if (parts == 2) {
            m.box(0, 0, 0, 0.5f, 3f, 0.5f, 0f, BARK);
            m.box(0, 3f, 0, 2f, 1f, 2f, 0f, LEAF);
            m.box(0, 4f, 0, 1f, 1f, 1f, 0f, LEAF);
        } else {
            m.ball(0, 3.9f, 0, 1.5f, 1.2f, 9, 6, LEAF);
        }
        String id = model(m);
        for (int i = 0; i < 40; i++) {
            float x = 158f + i % 8 * 5f;
            float z = 120f + i / 8 * 6f + 20f;
            spawn(id, "material.tree", x, Land.height(x, z), z, 0, 1f).instanced = i % 2 == 0;
        }
    }

    private void plant(int way) {
        long t = System.nanoTime();
        context().renderer().graphics().instancedShadows = way == 2;
        context().renderer().setGraphicsLevel(context().renderer().graphicsLevel());
        Random random = new Random(7);
        String id = way == 3 ? null : model(tree);
        Map<Integer, MeshMaker> chunks = new LinkedHashMap<>();
        for (int i = 0; i < 150; i++) {
            double turn = random.nextDouble() * Math.PI * 2;
            double far = Math.sqrt(random.nextDouble()) * 70;
            float x = 128f + (float) (Math.cos(turn) * far);
            float z = 128f + (float) (Math.sin(turn) * far);
            float size = 0.8f + random.nextFloat() * 0.6f;
            int quarters = random.nextInt(4);
            if (way < 3) {
                spawn(id, "material.tree", x, Land.height(x, z), z, quarters, size).instanced = way > 0;
            } else {
                int cx = (int) x / 32;
                int cz = (int) z / 32;
                chunks.computeIfAbsent(cz * 8 + cx, k -> new MeshMaker()).add(tree, x - cx * 32, Land.height(x, z),
                        z - cz * 32, quarters, size);
            }
        }
        chunks.forEach((k, m) -> spawn(model(m), "material.tree", k % 8 * 32, 0, k / 8 * 32, 0, 1f));
        report(String.format(Locale.ROOT, "  150 trees of %d triangles made in %.1f ms", tree.indices / 3,
                (System.nanoTime() - t) / 1e6));
    }

    private void everything(int way) {
        textures(512);
        terrain(32, 3, "splat4", false);
        plant(way);
        MeshMaker m = new MeshMaker();
        for (int b = 0; b < 3; b++) {
            float x = 0.12f * (b - 1);
            int a = m.vertex(x - 0.04f, 0, 0.05f * b, 0, 1, 0, 0, 0, 0, 1);
            int c = m.vertex(x + 0.04f, 0, 0.05f * b, 0, 1, 0, 0, 0, 0, 1);
            int d = m.vertex(x, 0.45f, 0.05f * b, 0, 1, 0, 1, 0, 0, 1);
            m.triangle(a, c, d);
            m.triangle(c, a, d);
        }
        String tuft = model(m);
        Random random = new Random(3);
        for (int cz = 2; cz < 6; cz++) {
            for (int cx = 2; cx < 6; cx++) {   // 16 chunks of 1 500 tufts; the shader fades them out at 40 m
                ModelInstances grass = new ModelInstances();
                grass.model = tuft;
                grass.material = "material.grass";
                ByteBuffer records = grass.records(1500);
                for (int i = 0; i < 1500; i++) {
                    float x = random.nextFloat() * 32f;
                    float z = random.nextFloat() * 32f;
                    InstanceRecord.put(records, i, x, Land.height(cx * 32 + x, cz * 32 + z), z,
                            0.8f + random.nextFloat() * 0.6f, random.nextInt(360), random.nextInt(8), 1f);
                }
                grass.bounds.set(new Vector3(0, -8f, 0), new Vector3(32f, 8f, 32f));
                grass.changed();
                int e = world().create();
                world().add(e, new Transform()).position.set(cx * 32, 0, cz * 32);
                world().add(e, grass);
                entities.add(e);
            }
        }
        MeshMaker water = new MeshMaker();
        int side = 65;
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                water.vertex(i * 4, 0, j * 4, 0, 1, 0, 1, 1, 1, 1);
                if (i > 0 && j > 0) {
                    int v = j * side + i;
                    water.triangle(v - side - 1, v - 1, v - side);
                    water.triangle(v - side, v - 1, v);
                }
            }
        }
        spawn(model(water), "material.water", 0, -4f, 0, 0, 1f);
    }

    // ---- What the cases are made of ----

    private String model(MeshMaker m) {
        String id = "model.made-" + madeModels++;
        context().assets().createModel(id, m.data());
        models.add(id);
        meshBytes += m.vertices * 40L + m.indices * 2L;
        return id;
    }

    private Model spawn(String model, String material, float x, float y, float z, int quarters, float size) {
        int e = world().create();
        Transform t = world().add(e, new Transform());
        t.scale.set(size, size, size);
        t.rotation.set(Vector3.Y, quarters * 90f);
        t.teleport(x, y, z);
        Model m = world().add(e, new Model(model));
        m.material = material;
        entities.add(e);
        return m;
    }

    private void next() {
        for (int i = 0; i < entities.size; i++) {
            world().destroy(entities.get(i));
        }
        entities.clear();
        lods.clear();
        lodCells = 0;
        if (at >= 0) {
            left = -1f;   // one frame without them, so that the renderer lets go
        }
        at++;
        if (at < names.size()) {
            pending = true;
        } else {
            report("Sum " + burnt + ", " + idle);
            report("DONE");
            if (!SpikeDemo.only.isEmpty() || Gdx.app.getType()
                    == com.badlogic.gdx.Application.ApplicationType.Desktop) {
                Gdx.app.exit();
            }
        }
    }

    private boolean pending;
    private int shot = -1;
    private final FloatArray clock = new FloatArray();
    private final FloatArray share = new FloatArray();
    private int madeModels;
    private double burnt;
    private long idle;
    private int wait;

    private void begin() {
        models.forEach(context().assets()::unload);
        models.clear();
        System.gc();
        long resident = SpikeDemo.nativeBytes.getAsLong();
        meshBytes = 0;
        slowest = 0f;
        land = false;
        String name = names.get(at);
        long t = System.nanoTime();
        cases.get(name).run();
        made = (System.nanoTime() - t) / 1e6f;
        context().renderer().environment().show(land ? "env.land" : "env.tiles");
        context().renderer().camera().far = land ? 300f : 100f;
        caption.setText(name);
        report(String.format(Locale.ROOT, "CASE %s | made %.0f ms, slowest chunk %.1f ms, meshes %.1f MB, resident %+.0f"
                + " MB", name, made, slowest, meshBytes / 1e6, (SpikeDemo.nativeBytes.getAsLong() - resident) / 1e6));
        time = 0f;
        left = WARM + SpikeDemo.seconds;
        frames.clear();
        laps.clear();
        cpu.clear();
        clock.clear();
        share.clear();
        gpu.clear();
        calls = 0;
        culled = 0;
    }

    @Override
    protected void update(float delta) {
        long now = System.nanoTime();
        float interval = (now - last) / 1e6f;
        last = now;
        if (pending) {
            if (++wait > 3) {
                wait = 0;
                pending = false;
                begin();
            }
            return;
        }
        if (at >= names.size()) {
            return;
        }
        left -= delta;
        time += delta;
        if (left < SpikeDemo.seconds) {
            frames.add(interval);
            calls = Math.max(calls, context().renderer().renderCallsLastFrame());
            culled = Math.max(culled, context().renderer().culledLastFrame());
        }
        PerspectiveCamera c = context().renderer().camera();
        float middle = land ? 128f : CELLS * CELL / 2f;
        float turn = 36f + (time - WARM) * 144f / SpikeDemo.seconds;   // the same way for any time
        float x = middle + MathUtils.cosDeg(turn) * 55f;
        float z = middle + MathUtils.sinDeg(turn) * 55f;
        c.position.set(x, (land ? Land.height(x, z) : 0f) + 8f, z);
        c.up.set(Vector3.Y);
        c.lookAt(middle, 0f, middle);
        if (lodCells > 0) {
            levels(c.position);
        }
        if (left <= 0f) {
            summary();
            next();
            return;
        }
        begun = System.nanoTime();
        begunCpu = SpikeDemo.cpuNanos.getAsLong();
        if (timer) {
            while (answered < asked) {
                Gdx.gl30.glGetQueryObjectuiv(queries.get(answered % QUERIES), 0x8867, answer);
                if (answer.get(0) == 0) {
                    break;
                }
                Gdx.gl30.glGetQueryObjectuiv(queries.get(answered % QUERIES), 0x8866, answer);
                answered++;
                if (left < SpikeDemo.seconds) {
                    gpu.add((answer.get(0) & 0xffffffffL) / 1e6f);
                }
            }
            if (asked - answered < QUERIES) {
                Gdx.gl30.glBeginQuery(TIME_ELAPSED, queries.get(asked % QUERIES));
                asking = true;
            }
        }
    }

    /** After everything was drawn. */
    private void drawn() {
        if (asking) {
            Gdx.gl30.glEndQuery(TIME_ELAPSED);
            asking = false;
            asked++;
        }
        if (begun != 0 && left < SpikeDemo.seconds) {
            laps.add((System.nanoTime() - begun) / 1e6f);
            long now = SpikeDemo.cpuNanos.getAsLong();
            float took = (now - begunCpu) / 1e6f;
            cpu.add(took);
            double x = burnt % 1.0 + 1.0;
            for (int i = 1; i <= 60_000; i++) {   // always the same sum: how fast is the processor just now?
                x = x * 0.999 + 1.0 / (x + i);   // each step needs the one before
            }
            burnt = x;   // told at the end, so that no optimizer leaves it out
            float sum = (SpikeDemo.cpuNanos.getAsLong() - now) / 1e6f;
            clock.add(sum);
            share.add(took / sum);
        }
        long until = System.nanoTime() + (long) (SpikeDemo.burn * 1e6f);   // keeps the phone's clock up
        while (System.nanoTime() < until) {
            idle++;
        }
        begun = 0;
        if (!SpikeDemo.shots.isEmpty() && !pending && at < names.size() && shot != at && time > WARM + 0.5f) {
            shot = at;
            Pixmap p = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.getBackBufferWidth(),
                    Gdx.graphics.getBackBufferHeight());
            com.badlogic.gdx.graphics.PixmapIO.writePNG(Gdx.files.absolute(SpikeDemo.shots + "/"
                    + names.get(at).replace(' ', '-') + ".png"), p, 6, true);
            p.dispose();
        }
    }

    private void summary() {
        report(String.format(Locale.ROOT, "RESULT %s | frame %.2f (95%%: %.2f) ms | cpu %.2f (95%%: %.2f) | lap %.2f |"
                + " gpu %.2f (95%%: %.2f) | calls %d | culled %d"
                + " | sum %.3f (5%%: %.3f) | cpu in sums %.2f", names.get(at), of(frames, 0.5f), of(frames, 0.95f),
                of(cpu, 0.5f), of(cpu, 0.95f), of(laps, 0.5f), of(gpu, 0.5f), of(gpu, 0.95f), calls, culled, of(clock, 0.5f),
                of(clock, 0.05f), of(share, 0.5f)));
    }

    private static float of(FloatArray values, float share) {
        if (values.size == 0) {
            return -1f;
        }
        float[] v = values.toArray();
        Arrays.sort(v);
        return v[Math.min(v.length - 1, (int) (v.length * share))];
    }

    // ---- Physics ----

    private void physics() {
        Physics physics = new Physics(world(), context().assets(), context().events());
        for (int cells : new int[] {32, 64}) {
            int n = cells + 1;
            float[] h = new float[n * n];
            FloatArray took = new FloatArray();
            for (int r = 0; r < 16; r++) {
                for (int i = 0; i < h.length; i++) {
                    h[i] = Land.height(i % n + r * 7, i / n);
                }
                int e = world().create();
                world().add(e, new Transform()).position.set(0, r * 100f, 0);
                world().add(e, new RigidBody()).heightField(h, n, 1f);
                entities.add(e);
                long t = System.nanoTime();
                physics.makeBodies();
                took.add((System.nanoTime() - t) / 1e6f);
            }
            report(String.format(Locale.ROOT, "PHYSICS height field of %d cells: %.2f ms (worst %.2f)", cells,
                    of(took, 0.5f), of(took, 1f)));
        }
        clear(physics);
        holes(physics);
        boxes(physics);
        physics.dispose();
    }

    private void clear(Physics physics) {
        for (int i = 0; i < entities.size; i++) {
            world().destroy(entities.get(i));
        }
        entities.clear();
        physics.makeBodies();
    }

    /** Which cells a ray falls through when samples are missing, and how exact the rest is. */
    private void holes(Physics physics) {
        int n = 33;
        float[] h = new float[n * n];
        for (int i = 0; i < h.length; i++) {
            h[i] = Land.height(i % n, i / n);
        }
        h[8 * n + 8] = Float.MAX_VALUE;                          // one sample
        for (int z = 16; z < 20; z++) {                          // 4 x 4 samples
            for (int x = 16; x < 20; x++) {
                h[z * n + x] = Float.MAX_VALUE;
            }
        }
        int e = world().create();
        world().add(e, new Transform());
        world().add(e, new RigidBody()).heightField(h, n, 1f);
        entities.add(e);
        physics.makeBodies();
        CastHit hit = new CastHit();
        StringBuilder open = new StringBuilder();
        float worst = 0f;
        float otherWay = 0f;
        String where = "";
        for (int z = 0; z < 32; z++) {
            for (int x = 0; x < 32; x++) {
                boolean both = true;
                boolean none = true;
                for (int k = 0; k < 2; k++) {
                    float u = k == 0 ? 0.3f : 0.7f;   // one in each triangle, cut from x, z to x + 1, z + 1
                    float v = k == 0 ? 0.6f : 0.2f;
                    boolean found = physics.raycast(new Vector3(x + u, 50f, z + v), new Vector3(0, -1, 0), 100f, -1,
                            hit);
                    both &= found;
                    none &= !found;
                    if (found) {
                        float same = Math.abs(hit.point.y - drawn(h, n, x + u, z + v, true));
                        if (same > worst) {
                            worst = same;
                            where = (x + u) + ", " + (z + v) + " hit " + hit.point.y + " drawn "
                                    + drawn(h, n, x + u, z + v, true);
                        }
                        float cross = Math.abs(hit.point.y - drawn(h, n, x + u, z + v, false));
                        otherWay = cross < 100f ? Math.max(otherWay, cross) : otherWay;
                    }
                }
                if (!both) {
                    open.append(' ').append(x).append(',').append(z).append(none ? "" : "(half)");
                }
            }
        }
        report("PHYSICS cells a ray falls through, for the samples 8,8 and 16..19:" + open);
        report(String.format(Locale.ROOT, "PHYSICS rays against the heights, off by %.4f m at most (%s);"
                + " cells cut the other way: %.4f m", worst, where, otherWay));
        long t = System.nanoTime();
        for (int i = 0; i < 2000; i++) {
            physics.raycast(new Vector3(0.5f + i % 31, 50f, 0.5f + i / 31 % 31), new Vector3(0, -1, 0), 100f, -1, hit);
        }
        report(String.format(Locale.ROOT, "PHYSICS a ray: %.4f ms", (System.nanoTime() - t) / 2e9));
        clear(physics);
    }

    /** The height at a place in a cell cut from corner to corner, one way or the other. */
    private static float drawn(float[] h, int n, float x, float z, boolean other) {
        int i = (int) x;
        int j = (int) z;
        float u = x - i;
        float v = z - j;
        float a = h[j * n + i];
        float b = h[j * n + i + 1];
        float c = h[(j + 1) * n + i];
        float d = h[(j + 1) * n + i + 1];
        if (other) {
            return u > v ? a + (b - a) * u + (d - b) * v : a + (c - a) * v + (d - c) * u;
        }
        return u + v <= 1f ? a + (b - a) * u + (c - a) * v : d + (c - d) * (1f - u) + (b - d) * (1f - v);
    }

    /** Joined boxes of all chunks of 16 cells: as a body each, and as one compound a chunk. */
    private void boxes(Physics physics) {
        int all = 0;
        long bodies = 0;
        long compounds = 0;
        float worst = 0f;
        for (int z = 0; z < CELLS; z += 16) {
            for (int x = 0; x < CELLS; x += 16) {
                FloatArray b = new FloatArray();   // centre x, z, half x, y, z, turned
                tiles(x, z, 16, (kind, px, pz, q) -> {
                    if (kind < 2) {
                        return;   // one box for all floors
                    }
                    float hx = kind == 3 ? 1f : q == 0 ? 1f : 0.2f;
                    float hz = kind == 3 ? 1f : q == 0 ? 0.2f : 1f;
                    for (int i = 0; i < b.size; i += 4) {   // joins it to a neighbour in its row
                        if (b.get(i + 1) == pz && b.get(i + 3) == hz && Math.abs(b.get(i) + b.get(i + 2) + hx - px)
                                < 0.01f) {
                            b.set(i, b.get(i) + hx);
                            b.set(i + 2, b.get(i + 2) + hx);
                            return;
                        }
                        if (b.get(i) == px && b.get(i + 2) == hx && Math.abs(b.get(i + 1) + b.get(i + 3) + hz - pz)
                                < 0.01f) {
                            b.set(i + 1, b.get(i + 1) + hz);
                            b.set(i + 3, b.get(i + 3) + hz);
                            return;
                        }
                    }
                    b.addAll(px, pz, hx, hz);
                });
                all += b.size / 4;
                long t = System.nanoTime();
                for (int i = 0; i < b.size; i += 4) {
                    int e = world().create();
                    world().add(e, new Transform()).position.set(b.get(i), 1.5f, b.get(i + 1));
                    world().add(e, new RigidBody()).halfExtents.set(b.get(i + 2), 1.5f, b.get(i + 3));
                    entities.add(e);
                }
                physics.makeBodies();
                bodies += System.nanoTime() - t;
                t = System.nanoTime();
                StaticCompoundShapeSettings settings = new StaticCompoundShapeSettings();
                Quat q = JoltNew.Quat(0f, 0f, 0f, 1f);
                Vec3 v = JoltNew.Vec3(0f, 0f, 0f);
                for (int i = 0; i < b.size; i += 4) {
                    v.Set(b.get(i + 2), 1.5f, b.get(i + 3));
                    BoxShape shape = new BoxShape(v, 0.02f);
                    v.Set(b.get(i), 1.5f, b.get(i + 1));
                    settings.AddShape(v, q, shape);
                }
                ShapeResult result = settings.Create();
                if (result.HasError()) {
                    report("PHYSICS compound FAILED");
                }
                float ms = (System.nanoTime() - t) / 1e6f;
                compounds += System.nanoTime() - t;
                worst = Math.max(worst, ms);
            }
        }
        report(String.format(Locale.ROOT, "PHYSICS walls and blocks joined to %d boxes; a body each %.0f ms, a compound a"
                + " chunk %.0f ms (worst chunk %.2f)", all, bodies / 1e6, compounds / 1e6, worst));
        clear(physics);
    }
}
