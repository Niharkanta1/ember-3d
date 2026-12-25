package dev.ember3d.spike.s314;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Consumer;

/**
 * A level seen from above by night, drawn off the screen a few times a frame, so that the display's rate does not
 * matter: 12 lamps (32 with lists), 40 figures, 200 walls and boxes, sun or moon with a shadow, bloom. Each part is
 * switched on by itself and held against the plain picture just before and after it, as a phone's clock changes; three
 * rounds, every second one backwards. The level is one mesh, so that the processor has next to nothing to do and the
 * time is that of the graphics chip.
 */
public final class Mood extends ApplicationAdapter {

    private static final int EACH_FRAME = 4;
    private static final int ROUNDS = 3;
    private static final float WARM_SECONDS = 1f;
    /** Before the first part, so that the clock has settled. */
    private static final float FIRST_SECONDS = 10f;
    /** Of the screen's pixels, as {@code GraphicsLevel.MEDIUM} has. */
    private static final float SCALE = 0.75f;
    private static final int SUN_MAP = 2048;
    private static final int LAMP_MAP = 512;

    private record Thing(Mesh mesh, Matrix4 place, Color color, float[] near) {
    }

    private record Target(int buffer, int color, int depth, int width, int height) {
    }

    private final Consumer<String> out;
    private final float seconds;
    private final String shots;
    private final List<Thing> things = new ArrayList<>();
    private final Vector3[] lamps = new Vector3[Shaders.LAMPS];
    private final float[] places = new float[Shaders.LAMPS * 4];
    private final float[] lights = new float[Shaders.LAMPS * 4];
    private PerspectiveCamera camera;   // needs the native library, which create() may use
    private final Matrix4 sunProj = new Matrix4();
    private final Matrix4 lampProj = new Matrix4();
    private final Vector3 sunWay = new Vector3(0.45f, -0.8f, 0.4f).nor();
    private final ByteBuffer pixel = BufferUtils.newByteBuffer(4);
    private final List<Part> order = new ArrayList<>();
    private float[] medians;
    private float[] sent;
    private float[] sending = new float[1 << 14];
    private Mesh level;
    private final ShaderProgram[] surface = new ShaderProgram[Part.values().length];
    private final ShaderProgram[] last = new ShaderProgram[Part.values().length];
    private final ShaderProgram[] fog = new ShaderProgram[2];
    private float[] millis = new float[1 << 14];
    private ShaderProgram depth;
    private ShaderProgram bright;
    private ShaderProgram blur;
    private Mesh screen;
    private Target plain;
    private Target high;
    private Target finished;
    private Target sunMap;
    private Target lampMap;
    private Target fogAt;
    private final Target[] small = new Target[2];
    private int lists;
    private int table;
    private int sky;
    private int step;
    private int count;
    private float time;
    private boolean told;

    /** @param shots an absolute folder for a picture of each part, or empty */
    public Mood(Consumer<String> out, float seconds, String shots) {
        this.out = out;
        this.seconds = seconds;
        this.shots = shots;
    }

    @Override
    public void create() {
        for (int r = 0; r < ROUNDS; r++) {
            for (int i = 1; i < Part.values().length; i++) {
                order.add(Part.BASE);
                order.add(Part.values()[r % 2 == 0 ? i : Part.values().length - i]);
            }
        }
        order.add(Part.BASE);
        medians = new float[order.size()];
        sent = new float[order.size()];
        camera = new PerspectiveCamera(45f, 16f, 9f);
        level();
        level = joined();
        depth = Shaders.make(Shaders.DEPTH_VERT, Shaders.DEPTH_FRAG, null);
        bright = Shaders.make(Shaders.SCREEN_VERT, Shaders.BRIGHT_FRAG, null);
        blur = Shaders.make(Shaders.SCREEN_VERT, Shaders.BLUR_FRAG, null);
        fog[0] = Shaders.make(Shaders.SCREEN_VERT, Shaders.FOG_FRAG, Part.FOG);
        fog[1] = Shaders.make(Shaders.SCREEN_VERT, Shaders.FOG_FRAG, Part.FOG_STEPS);
        for (Part p : Part.values()) {
            surface[p.ordinal()] = Shaders.make(Shaders.SURFACE_VERT, Shaders.SURFACE_FRAG, p);
            last[p.ordinal()] = Shaders.make(Shaders.SCREEN_VERT, Shaders.LAST_FRAG, p);
        }
        screen = new Mesh(true, 3, 0, new VertexAttribute(1, 2, "a_position"));
        screen.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
        int width = Math.round(Gdx.graphics.getBackBufferWidth() * SCALE);
        int height = Math.round(Gdx.graphics.getBackBufferHeight() * SCALE);
        plain = target(width, height, GL30.GL_RGBA8, true);
        high = target(width, height, GL30.GL_R11F_G11F_B10F, true);
        finished = target(width, height, GL30.GL_RGBA8, false);
        fogAt = target(width / 4, height / 4, GL30.GL_RGBA8, false);
        small[0] = target(width / 4, height / 4, GL30.GL_RGBA8, false);
        small[1] = target(width / 4, height / 4, GL30.GL_RGBA8, false);
        sunMap = shadowMap(SUN_MAP);
        lampMap = shadowMap(LAMP_MAP);
        lists = lists();
        table = table();
        sky = sky();
        camera.viewportWidth = width;
        camera.viewportHeight = height;
        camera.near = 1f;
        camera.far = 80f;
        out.accept(String.format(Locale.ROOT, "device %s, OpenGL %s", Gdx.gl.glGetString(GL20.GL_RENDERER),
                Gdx.gl.glGetString(GL20.GL_VERSION)));
        out.accept(String.format(Locale.ROOT, "%d x %d points, %d pictures a frame, %.0f s for each part, %d rounds",
                width, height, EACH_FRAME, seconds, ROUNDS));
        if (high == null) {
            out.accept("BRIGHT: this device cannot draw into R11F_G11F_B10F; measured with a plain target");
        }
    }

    // ---- what is drawn ----

    private void level() {
        Random random = new Random(7L);
        Mesh box = box();
        Mesh ball = ball(16, 12);
        for (int i = 0; i < lamps.length; i++) {   // the first eight stand in the middle
            float round = i * 2.4f;
            float out = 4f + i * 0.75f;
            lamps[i] = new Vector3(MathUtils.cos(round) * out, 2.4f, MathUtils.sin(round) * out * 0.7f);
            put(places, i, lamps[i].x, lamps[i].y, lamps[i].z, 7f);
            Color c = i % 3 == 0 ? new Color(3.2f, 1.6f, 0.6f, 1f) : i % 3 == 1 ? new Color(2.8f, 1.9f, 1f, 1f) : null;
            put(lights, i, 0.45f * (c == null ? 0.35f : c.r / 3f), 0.45f * (c == null ? 0.7f : c.g / 3f),
                    0.45f * (c == null ? 1.1f : c.b / 3f), 1f);
        }
        for (int x = -8; x < 8; x++) {
            for (int z = -8; z < 8; z++) {
                float grey = 0.3f + 0.08f * random.nextFloat();
                add(box, x * 4f + 2f, -0.1f, z * 4f + 2f, 3.94f, 0.2f, 3.94f, 0f, new Color(grey, grey, grey * 1.1f, 0f));
            }
        }
        for (int i = 0; i < 200; i++) {
            float high = 0.6f + random.nextFloat() * 2f;
            add(box, random.nextFloat() * 56f - 28f, high / 2f, random.nextFloat() * 44f - 22f, 0.8f + random.nextFloat() * 2f,
                    high, 0.8f + random.nextFloat(), random.nextFloat() * 360f, new Color(0.45f, 0.36f, 0.3f, 0f));
        }
        for (int i = 0; i < 40; i++) {
            float x = random.nextFloat() * 26f - 13f;
            float z = random.nextFloat() * 16f - 8f;
            Color cloth = new Color(0.3f + 0.5f * random.nextFloat(), 0.3f, 0.35f + 0.3f * random.nextFloat(), 0f);
            add(ball, x, 0.85f, z, 0.6f, 1.1f, 0.5f, 0f, cloth);
            add(ball, x, 1.6f, z, 0.42f, 0.45f, 0.42f, 0f, new Color(0.8f, 0.6f, 0.5f, 0f));
            add(ball, x - 0.15f, 0.25f, z, 0.24f, 0.6f, 0.28f, 0f, cloth);
            add(ball, x + 0.15f, 0.25f, z, 0.24f, 0.6f, 0.28f, 0f, cloth);
        }
        for (int i = 0; i < 12; i++) {
            add(ball, lamps[i].x, lamps[i].y + 0.15f, lamps[i].z, 0.25f, 0.25f, 0.25f, 0f, new Color(1f, 0.8f, 0.5f, 3f));
        }
    }

    private void add(Mesh mesh, float x, float y, float z, float wide, float high, float deep, float turn, Color color) {
        Matrix4 m = new Matrix4().setToTranslation(x, y, z).rotate(Vector3.Y, turn).scale(wide, high, deep);
        Integer[] near = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};   // of today's twelve
        Arrays.sort(near, (a, b) -> Float.compare(lamps[a].dst2(x, y, z), lamps[b].dst2(x, y, z)));
        things.add(new Thing(mesh, m, color, new float[] {near[0], near[1], near[2], near[3]}));
    }

    private static void put(float[] to, int index, float x, float y, float z, float w) {
        to[index * 4] = x;
        to[index * 4 + 1] = y;
        to[index * 4 + 2] = z;
        to[index * 4 + 3] = w;
    }

    private static Mesh box() {
        float[] v = new float[24 * 6];
        short[] index = new short[36];
        int at = 0;
        for (int side = 0; side < 6; side++) {
            Vector3 n = new Vector3(side / 2 == 0 ? 1f : 0f, side / 2 == 1 ? 1f : 0f, side / 2 == 2 ? 1f : 0f)
                    .scl(side % 2 == 0 ? 1f : -1f);
            Vector3 u = new Vector3(n.y, n.z, n.x);
            Vector3 w = new Vector3(n).crs(u);
            for (int c = 0; c < 4; c++) {
                float a = c == 1 || c == 2 ? 0.5f : -0.5f;
                float b = c >= 2 ? 0.5f : -0.5f;
                v[at++] = n.x * 0.5f + u.x * a + w.x * b;
                v[at++] = n.y * 0.5f + u.y * a + w.y * b;
                v[at++] = n.z * 0.5f + u.z * a + w.z * b;
                v[at++] = n.x;
                v[at++] = n.y;
                v[at++] = n.z;
            }
            int[] corners = {0, 1, 2, 0, 2, 3};
            for (int c = 0; c < 6; c++) {
                index[side * 6 + c] = (short) (side * 4 + corners[c]);
            }
        }
        return mesh(v, index);
    }

    private static Mesh ball(int round, int up) {
        float[] v = new float[(round + 1) * (up + 1) * 6];
        short[] index = new short[round * up * 6];
        int at = 0;
        for (int j = 0; j <= up; j++) {
            for (int i = 0; i <= round; i++) {
                float a = MathUtils.PI2 * i / round;
                float b = MathUtils.PI * j / up;
                float x = (float) (Math.sin(b) * Math.cos(a));
                float y = (float) Math.cos(b);
                float z = (float) (Math.sin(b) * Math.sin(a));
                for (float f : new float[] {x * 0.5f, y * 0.5f, z * 0.5f, x, y, z}) {
                    v[at++] = f;
                }
            }
        }
        at = 0;
        for (int j = 0; j < up; j++) {
            for (int i = 0; i < round; i++) {
                int p = j * (round + 1) + i;
                for (int c : new int[] {p, p + 1, p + round + 1, p + 1, p + round + 2, p + round + 1}) {
                    index[at++] = (short) c;
                }
            }
        }
        return mesh(v, index);
    }

    private static Mesh mesh(float[] v, short[] index) {
        Mesh out = new Mesh(true, v.length / 6, index.length, new VertexAttribute(1, 3, "a_position"),
                new VertexAttribute(8, 3, "a_normal"));
        out.setVertices(v);
        out.setIndices(index);
        return out;
    }

    /** The whole level as one mesh in world space, with colour and nearest lamps at each corner. */
    private Mesh joined() {
        int corners = 0;
        int indices = 0;
        for (Thing t : things) {
            corners += t.mesh.getNumVertices();
            indices += t.mesh.getNumIndices();
        }
        if (corners > 65535) {
            throw new IllegalStateException("too many corners for one mesh: " + corners);
        }
        float[] v = new float[corners * 14];
        short[] index = new short[indices];
        int at = 0;
        int first = 0;
        int next = 0;
        Vector3 p = new Vector3();
        for (Thing t : things) {
            float[] own = new float[t.mesh.getNumVertices() * 6];
            short[] ownIndex = new short[t.mesh.getNumIndices()];
            t.mesh.getVertices(own);
            t.mesh.getIndices(ownIndex);
            for (int i = 0; i < own.length; i += 6) {
                p.set(own[i], own[i + 1], own[i + 2]).mul(t.place);
                at = put(v, at, p.x, p.y, p.z);
                p.set(own[i + 3], own[i + 4], own[i + 5]).rot(t.place);
                at = put(v, at, p.x, p.y, p.z);
                at = put(v, at, t.color.r, t.color.g, t.color.b);
                v[at++] = t.color.a;
                for (float lamp : t.near) {
                    v[at++] = lamp;
                }
            }
            for (short i : ownIndex) {
                index[next++] = (short) (first + i);
            }
            first += own.length / 6;
        }
        Mesh out = new Mesh(true, corners, indices, new VertexAttribute(1, 3, "a_position"),
                new VertexAttribute(8, 3, "a_normal"), new VertexAttribute(2, 4, "a_color"),
                new VertexAttribute(32, 4, "a_near"));
        out.setVertices(v);
        out.setIndices(index);
        return out;
    }

    private static int put(float[] to, int at, float x, float y, float z) {
        to[at] = x;
        to[at + 1] = y;
        to[at + 2] = z;
        return at + 3;
    }

    // ---- textures and targets ----

    /** For each of 32 x 32 tiles of the floor, 2 m wide, up to eight lamps that reach it; 255 is none. */
    private int lists() {
        ByteBuffer b = BufferUtils.newByteBuffer(64 * 32 * 4);
        for (int z = 0; z < 32; z++) {
            for (int x = 0; x < 32; x++) {
                int found = 0;
                float cx = x * 2f - 31f;
                float cz = z * 2f - 31f;
                for (int i = 0; i < lamps.length && found < 8; i++) {
                    if (Vector3.dst(lamps[i].x, 0f, lamps[i].z, cx, 0f, cz) < 7f + 1.42f) {
                        b.put((z * 64 + x * 2) * 4 + found++, (byte) i);
                    }
                }
                while (found < 8) {
                    b.put((z * 64 + x * 2) * 4 + found++, (byte) 255);
                }
            }
        }
        return texture(64, 32, GL30.GL_RGBA8, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, b, GL20.GL_NEAREST);
    }

    /** Colder shadows and warmer lights. */
    private int table() {
        ByteBuffer b = BufferUtils.newByteBuffer(1024 * 32 * 4);
        for (int g = 0; g < 32; g++) {
            for (int x = 0; x < 1024; x++) {
                float red = x % 32 / 31f;
                float green = g / 31f;
                float blue = x / 32 / 31f;
                float light = red * 0.3f + green * 0.6f + blue * 0.1f;
                b.put(level(red * (0.85f + 0.3f * light))).put(level(green * (0.95f + 0.08f * light)))
                        .put(level(blue * (1.2f - 0.4f * light) + 0.01f)).put((byte) 255);
            }
        }
        b.flip();
        return texture(1024, 32, GL30.GL_RGBA8, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, b, GL20.GL_LINEAR);
    }

    private static byte level(float value) {
        return (byte) Math.round(MathUtils.clamp(value, 0f, 1f) * 255f);
    }

    /** A night sky, 64 points a side, with its smaller copies. */
    private static int sky() {
        int id = Gdx.gl.glGenTexture();
        Gdx.gl.glBindTexture(GL20.GL_TEXTURE_CUBE_MAP, id);
        for (int side = 0; side < 6; side++) {
            ByteBuffer b = BufferUtils.newByteBuffer(64 * 64 * 4);
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    float up = side == 2 ? 1f : side == 3 ? -1f : 1f - y / 31.5f;
                    float glow = (float) Math.exp(-up * up * 8f);
                    b.put(level(0.05f + 0.16f * glow)).put(level(0.07f + 0.1f * glow))
                            .put(level(0.13f + 0.08f * Math.max(0f, up))).put((byte) 255);
                }
            }
            b.flip();
            Gdx.gl.glTexImage2D(GL20.GL_TEXTURE_CUBE_MAP_POSITIVE_X + side, 0, GL30.GL_RGBA8, 64, 64, 0, GL20.GL_RGBA,
                    GL20.GL_UNSIGNED_BYTE, b);
        }
        Gdx.gl.glGenerateMipmap(GL20.GL_TEXTURE_CUBE_MAP);
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_CUBE_MAP, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_LINEAR_MIPMAP_LINEAR);
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_CUBE_MAP, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_LINEAR);
        return id;
    }

    private static int texture(int width, int height, int inside, int format, int type, ByteBuffer data, int filter) {
        int id = Gdx.gl.glGenTexture();
        Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, id);
        Gdx.gl.glTexImage2D(GL20.GL_TEXTURE_2D, 0, inside, width, height, 0, format, type, data);
        for (int wrap : new int[] {GL20.GL_TEXTURE_WRAP_S, GL20.GL_TEXTURE_WRAP_T}) {
            Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, wrap, GL20.GL_CLAMP_TO_EDGE);
        }
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MIN_FILTER, filter);
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MAG_FILTER, filter);
        return id;
    }

    /** Null when the device cannot draw into it. */
    private static Target target(int width, int height, int inside, boolean withDepth) {
        boolean floats = inside == GL30.GL_R11F_G11F_B10F;
        int color = texture(width, height, inside, floats ? GL20.GL_RGB : GL20.GL_RGBA,
                floats ? GL20.GL_FLOAT : GL20.GL_UNSIGNED_BYTE, null, GL20.GL_LINEAR);
        int depth = !withDepth ? 0 : texture(width, height, GL30.GL_DEPTH_COMPONENT24, GL20.GL_DEPTH_COMPONENT,
                GL20.GL_UNSIGNED_INT, null, GL20.GL_NEAREST);
        int buffer = Gdx.gl.glGenFramebuffer();
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
        Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_COLOR_ATTACHMENT0, GL20.GL_TEXTURE_2D, color, 0);
        if (withDepth) {
            Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_DEPTH_ATTACHMENT, GL20.GL_TEXTURE_2D, depth, 0);
        }
        return Gdx.gl.glCheckFramebufferStatus(GL20.GL_FRAMEBUFFER) == GL20.GL_FRAMEBUFFER_COMPLETE
                ? new Target(buffer, color, depth, width, height) : null;
    }

    private static Target shadowMap(int size) {
        int depth = texture(size, size, GL20.GL_DEPTH_COMPONENT16, GL20.GL_DEPTH_COMPONENT, GL20.GL_UNSIGNED_INT, null,
                GL20.GL_LINEAR);
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL30.GL_TEXTURE_COMPARE_MODE, GL30.GL_COMPARE_REF_TO_TEXTURE);
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL30.GL_TEXTURE_COMPARE_FUNC, GL20.GL_LEQUAL);
        int buffer = Gdx.gl.glGenFramebuffer();
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
        Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_DEPTH_ATTACHMENT, GL20.GL_TEXTURE_2D, depth, 0);

        java.nio.IntBuffer none = BufferUtils.newIntBuffer(1);
        none.put(0, GL20.GL_NONE);
        Gdx.gl30.glDrawBuffers(1, none);
        Gdx.gl30.glReadBuffer(GL20.GL_NONE);
        return new Target(buffer, 0, depth, size, size);
    }

    // ---- a picture ----

    private void bind(int unit, int type, int id, ShaderProgram p, String name) {
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0 + unit);
        Gdx.gl.glBindTexture(type, id);
        p.setUniformi(name, unit);
    }

    private static void into(Target t, int clear) {
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, t.buffer);
        Gdx.gl.glViewport(0, 0, t.width, t.height);
        if (clear != 0) {
            Gdx.gl.glClear(clear);
        }
    }

    private void depths(Target map, Matrix4 proj) {
        into(map, GL20.GL_DEPTH_BUFFER_BIT);
        depth.bind();
        depth.setUniformMatrix("u_viewProj", proj);
        level.render(depth, GL20.GL_TRIANGLES);
    }

    private void picture(Part part) {
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDepthFunc(GL20.GL_LEQUAL);
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glDisable(GL20.GL_CULL_FACE);   // the ball's winding does not matter here
        Gdx.gl.glClearColor(0.01f, 0.012f, 0.02f, 1f);
        depths(sunMap, sunProj);
        if (part.has(Part.LAMP_SHADOW)) {
            depths(lampMap, lampProj);
        }
        Target scene = part.has(Part.BRIGHT) && high != null ? high : plain;
        into(scene, GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        ShaderProgram p = surface[part.ordinal()];
        p.bind();
        p.setUniformMatrix("u_viewProj", camera.combined);
        p.setUniformMatrix("u_sunProj", sunProj);
        p.setUniformf("u_sunWay", sunWay);
        p.setUniform4fv("u_lamps", places, 0, places.length);
        p.setUniform4fv("u_lights", lights, 0, lights.length);
        bind(0, GL20.GL_TEXTURE_2D, sunMap.depth, p, "u_sunMap");
        if (part.has(Part.LAMP_SHADOW)) {
            p.setUniformMatrix("u_lampProj", lampProj);
            bind(1, GL20.GL_TEXTURE_2D, lampMap.depth, p, "u_lampMap");
        }
        if (part.has(Part.LISTS)) {
            bind(2, GL20.GL_TEXTURE_2D, lists, p, "u_lists");
        }
        if (part.has(Part.SKY)) {
            p.setUniformf("u_eye", camera.position);
            bind(3, GL20.GL_TEXTURE_CUBE_MAP, sky, p, "u_sky");
        }
        level.render(p, GL20.GL_TRIANGLES);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDepthMask(false);
        lens(part, scene);
    }

    private void lens(Part part, Target scene) {
        boolean steps = part.has(Part.FOG_STEPS);
        boolean foggy = steps || part.has(Part.FOG);
        if (foggy) {
            ShaderProgram p = fog[steps ? 1 : 0];
            into(fogAt, 0);
            p.bind();
            bind(0, GL20.GL_TEXTURE_2D, scene.depth, p, "u_depth");
            p.setUniformMatrix("u_back", camera.invProjectionView);
            p.setUniformf("u_eye", camera.position);
            p.setUniform4fv("u_lamps", places, 0, places.length);
            p.setUniform4fv("u_lights", lights, 0, lights.length);
            if (steps) {
                p.setUniformMatrix("u_sunProj", sunProj);
                bind(1, GL20.GL_TEXTURE_2D, sunMap.depth, p, "u_sunMap");
            }
            screen.render(p, GL20.GL_TRIANGLES);
        }
        into(small[0], 0);
        bright.bind();
        bind(0, GL20.GL_TEXTURE_2D, scene.color, bright, "u_picture");
        screen.render(bright, GL20.GL_TRIANGLES);
        for (int i = 0; i < 4; i++) {
            into(small[1 - i % 2], 0);
            blur.bind();
            bind(0, GL20.GL_TEXTURE_2D, small[i % 2].color, blur, "u_picture");
            float far = 1f + i / 2;
            blur.setUniformf("u_step", i % 2 == 0 ? far / small[0].width : 0f, i % 2 == 0 ? 0f : far / small[0].height);
            screen.render(blur, GL20.GL_TRIANGLES);
        }
        into(finished, 0);
        ShaderProgram p = last[part.ordinal()];
        p.bind();
        bind(0, GL20.GL_TEXTURE_2D, scene.color, p, "u_picture");
        bind(1, GL20.GL_TEXTURE_2D, small[0].color, p, "u_bloom");
        if (foggy) {
            bind(2, GL20.GL_TEXTURE_2D, fogAt.color, p, "u_fog");
        }
        if (part.has(Part.TABLE)) {
            bind(3, GL20.GL_TEXTURE_2D, table, p, "u_table");
        }
        screen.render(p, GL20.GL_TRIANGLES);
    }

    @Override
    public void render() {
        if (step == order.size()) {
            if (!told) {
                told = true;
                tell();
                Gdx.app.exit();
            }
            return;
        }
        Part part = order.get(step);
        float turn = 12f * MathUtils.sin(step + time * 0.3f);
        camera.position.set(turn * 0.3f, 21f, 13f);
        camera.up.set(Vector3.Y);
        camera.lookAt(turn * 0.3f, 0f, 0f);
        camera.update();
        Matrix4 view = new Matrix4().setToLookAt(new Vector3(sunWay).scl(-40f), new Vector3(), Vector3.Z);
        sunProj.setToOrtho(-30f, 30f, -24f, 24f, 1f, 80f).mul(view);
        PerspectiveCamera from = new PerspectiveCamera(120f, 1f, 1f);
        from.position.set(lamps[0]).add(0f, 0.6f, 0f);
        from.direction.set(0f, -1f, 0f);
        from.up.set(Vector3.Z);
        from.near = 0.3f;
        from.far = 10f;
        from.update();
        lampProj.set(from.combined);
        long before = System.nanoTime();
        for (int i = 0; i < EACH_FRAME; i++) {
            picture(part);
        }
        float handed = (System.nanoTime() - before) / 1e6f / EACH_FRAME;
        Gdx.gl.glReadPixels(0, 0, 1, 1, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, pixel);   // waits until all is drawn
        float took = (System.nanoTime() - before) / 1e6f / EACH_FRAME;
        show();
        time += Gdx.graphics.getDeltaTime();
        float warm = step == 0 ? FIRST_SECONDS : WARM_SECONDS;
        if (time > warm && count < millis.length) {
            sending[count] = handed;
            millis[count++] = took;
        }
        if (time > warm + seconds && count > 0) {
            next(part);
        }
    }

    private void next(Part part) {
        Arrays.sort(millis, 0, count);
        Arrays.sort(sending, 0, count);
        medians[step] = millis[count / 2];
        sent[step] = sending[count / 2];
        if (!shots.isEmpty() && step <= 2 * (Part.values().length - 1)) {
            Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, finished.buffer);
            Pixmap p = Pixmap.createFromFrameBuffer(0, 0, finished.width, finished.height);
            PixmapIO.writePNG(Gdx.files.getFileHandle(shots + "/mood-" + part + ".png", Files.FileType.Absolute), p, 6, true);
            p.dispose();
        }
        out.accept(String.format(Locale.ROOT, "step %d, %s: %.2f ms a picture, %.2f of it sending (%d frames)",
                step, part, millis[count / 2], sending[count / 2], count));
        count = 0;
        time = 0f;
        step++;
    }

    /** The last picture onto the screen, to look at. */
    private void show() {
        Gdx.gl30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, finished.buffer);
        Gdx.gl30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
        Gdx.gl30.glBlitFramebuffer(0, 0, finished.width, finished.height, 0, 0, Gdx.graphics.getBackBufferWidth(),
                Gdx.graphics.getBackBufferHeight(), GL20.GL_COLOR_BUFFER_BIT, GL20.GL_LINEAR);
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
    }

    private void tell() {
        for (Part p : Part.values()) {
            float[] all = new float[order.size()];
            float[] more = new float[ROUNDS];
            int n = 0;
            int m = 0;
            for (int i = 0; i < order.size(); i++) {
                if (order.get(i) == p) {
                    all[n++] = medians[i];
                    if (p != Part.BASE) {
                        more[m++] = medians[i] - (medians[i - 1] + medians[i + 1]) / 2f;
                    }
                }
            }
            Arrays.sort(all, 0, n);
            Arrays.sort(more);
            out.accept(p == Part.BASE ? String.format(Locale.ROOT, "result BASE: %.2f ms a picture (%.2f to %.2f)",
                    all[n / 2], all[0], all[n - 1])
                    : String.format(Locale.ROOT, "result %s: %.2f ms more (%.2f to %.2f), may cost %.1f ms: %s; %s", p,
                    more[ROUNDS / 2], more[0], more[ROUNDS - 1], p.budget, more[ROUNDS / 2] <= p.budget ? "fits"
                    : "TOO MUCH", p.told));
        }
        float share = 0f;
        for (int i = 0; i < sent.length; i++) {
            share = Math.max(share, sent[i] / medians[i]);
        }
        out.accept(String.format(Locale.ROOT, "sending took at most %.0f%% of a picture's time%s", share * 100f,
                share > 0.5f ? ": THE PROCESSOR MAY BE THE LIMIT, do not trust the numbers" : ""));
        out.accept("done");
    }
}
