package dev.ember3d.spike.s306;

import com.badlogic.gdx.math.Frustum;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.system.MemoryUtil;

/** Spike S3-06: one scene, drawn by three ways of lighting, into a hidden target; pictures or times. */
public final class PipelineSpike {

    enum Way { SLOTS, ALL, BLOCKS, DEFERRED }

    record Set(String name, Way way, int samples, int lamps, boolean ao, boolean shadows, boolean post) {
        Set(String name, Way way, int samples, int lamps) {
            this(name, way, samples, lamps, true, true, true);
        }
    }

    private static final float NEAR = 0.1f;
    private static final float FAR = 200f;
    private static final int MAP = 2048;
    private static final int STAMPS = 6;
    private static final int RING = 4;
    private static final String[] PASSES = {"shadow", "first", "ao", "light", "post"};

    private static final class Program {
        final int id;
        final Map<String, Integer> places = new HashMap<>();

        Program(String vertex, String fragment, String... defines) {
            StringBuilder head = new StringBuilder("#version 330 core\n");
            for (String d : defines) {
                head.append("#define ").append(d).append('\n');
            }
            id = GL33C.glCreateProgram();
            for (int i = 0; i < 2; i++) {
                int s = GL33C.glCreateShader(i == 0 ? GL33C.GL_VERTEX_SHADER : GL33C.GL_FRAGMENT_SHADER);
                GL33C.glShaderSource(s, head + (i == 0 ? vertex : fragment));
                GL33C.glCompileShader(s);
                if (GL33C.glGetShaderi(s, GL33C.GL_COMPILE_STATUS) == 0) {
                    throw new IllegalStateException(Arrays.toString(defines) + GL33C.glGetShaderInfoLog(s));
                }
                GL33C.glAttachShader(id, s);
            }
            String[] in = {"a_position", "a_normal", "a_texCoord0", "a_tangent", "a_bones", "a_weights"};
            for (int i = 0; i < in.length; i++) {
                GL33C.glBindAttribLocation(id, i, in[i]);
            }
            GL33C.glLinkProgram(id);
            if (GL33C.glGetProgrami(id, GL33C.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(GL33C.glGetProgramInfoLog(id));
            }
        }

        int at(String name) {
            return places.computeIfAbsent(name, n -> GL33C.glGetUniformLocation(id, n));
        }

        Program use() {
            GL33C.glUseProgram(id);
            return this;
        }

        Program set(String name, Matrix4 m) {
            GL33C.glUniformMatrix4fv(at(name), false, m.val);
            return this;
        }

        Program set(String name, Vector3 v) {
            GL33C.glUniform3f(at(name), v.x, v.y, v.z);
            return this;
        }

        Program set(String name, float x, float y) {
            GL33C.glUniform2f(at(name), x, y);
            return this;
        }

        Program set(String name, float x) {
            GL33C.glUniform1f(at(name), x);
            return this;
        }

        Program unit(String name, int unit) {
            GL33C.glUniform1i(at(name), unit);
            return this;
        }
    }

    private final int width;
    private final int height;
    private static final String WHAT = System.getProperty("spike.do", "");
    private static final boolean NIGHT = WHAT.startsWith("night");
    private final Hall hall = NIGHT ? Hall.night() : new Hall();
    private final Map<String, Program> programs = new HashMap<>();
    private final Matrix4 projection = new Matrix4();
    private final Matrix4 view = new Matrix4();
    private final Matrix4 projView = new Matrix4();
    private final Matrix4 inverse = new Matrix4();
    private final Vector3 eye = new Vector3();
    private final Vector3 forward = new Vector3();
    private final Vector3 sun = NIGHT ? new Vector3(0.1f, 0.3f, -0.95f).nor() : new Vector3(0.35f, 0.62f, 0.7f).nor();
    private final Vector3 sunColor = NIGHT ? new Vector3(0.75f, 1.05f, 1.5f) : new Vector3(11f, 8f, 5f);
    private float[] fixed;
    private boolean fog = NIGHT;
    private int around;
    private boolean boxed;
    private float time;
    private final Frustum frustum = new Frustum();
    private final Matrix4[] cascades = {new Matrix4(), new Matrix4(), new Matrix4(), new Matrix4()};
    private final float[] cascadeValues = new float[64];
    private final float[] splits = new float[4];
    private final float[] texels = new float[4];
    private final Blocks blocks;
    private final float[] slots = new float[12 * 12];
    private final FloatBuffer lampData = MemoryUtil.memAllocFloat(256 * 12);
    private boolean showAo;
    private boolean showCascades;

    private final int shadowMap;
    private final int shadowTarget;
    private final int sky;
    private final int white;
    private final int lampTexture;
    private final int blockTexture;
    private final int listTexture;
    private final int depth;
    private final int normals;
    private final int hdr;
    private final int[] g = new int[3];
    private final int first;
    private final int color;
    private final int bare;
    private final int gbuffer;
    private final int[] ao = new int[3];
    private final int[] aoTargets = new int[3];
    private final int[] bloom = new int[5];
    private final int[] bloomTargets = new int[5];
    private final int result;
    private final int resultTarget;
    private final int[] fogs = new int[2];
    private final int[] fogTargets = new int[2];
    private final int many;
    private final int manyResolved;
    private final int manyResolvedTarget;
    private final int empty;

    private PipelineSpike(int width, int height) {
        this.width = width;
        this.height = height;
        float tan = (float) Math.tan(Math.toRadians(32.5));
        projection.setToProjection(NEAR, FAR, 65f, (float) width / height);
        blocks = new Blocks(NEAR, FAR, tan * width / height, tan);
        empty = GL33C.glGenVertexArrays();
        GL33C.glEnable(GL33C.GL_TEXTURE_CUBE_MAP_SEAMLESS);

        shadowMap = GL33C.glGenTextures();
        GL33C.glBindTexture(GL33C.GL_TEXTURE_2D_ARRAY, shadowMap);
        GL33C.glTexImage3D(GL33C.GL_TEXTURE_2D_ARRAY, 0, GL33C.GL_DEPTH_COMPONENT32F, MAP, MAP, 4, 0,
                GL33C.GL_DEPTH_COMPONENT, GL33C.GL_FLOAT, 0L);
        filter(GL33C.GL_TEXTURE_2D_ARRAY, GL33C.GL_LINEAR);
        GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D_ARRAY, GL33C.GL_TEXTURE_COMPARE_MODE,
                GL33C.GL_COMPARE_REF_TO_TEXTURE);
        shadowTarget = GL33C.glGenFramebuffers();

        white = texture(GL33C.GL_R8, 1, 1, GL33C.GL_NEAREST);
        int w = GL33C.glGenFramebuffers();
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, w);
        GL33C.glFramebufferTexture2D(GL33C.GL_FRAMEBUFFER, GL33C.GL_COLOR_ATTACHMENT0, GL33C.GL_TEXTURE_2D, white, 0);
        GL33C.glClearColor(1f, 1f, 1f, 1f);
        GL33C.glClear(GL33C.GL_COLOR_BUFFER_BIT);
        GL33C.glClearColor(0f, 0f, 0f, 0f);

        lampTexture = texture(GL33C.GL_RGBA32F, 3, 256, GL33C.GL_NEAREST);
        blockTexture = whole(GL33C.GL_RG32UI, Blocks.X * Blocks.Y, Blocks.Z, GL33C.GL_RG_INTEGER,
                GL33C.GL_UNSIGNED_INT);
        listTexture = whole(GL33C.GL_R16UI, 1024, 128, GL33C.GL_RED_INTEGER, GL33C.GL_UNSIGNED_SHORT);

        depth = texture(GL33C.GL_DEPTH_COMPONENT32F, width, height, GL33C.GL_NEAREST);
        normals = texture(GL33C.GL_RGBA8, width, height, GL33C.GL_NEAREST);
        hdr = texture(GL33C.GL_RGBA16F, width, height, GL33C.GL_LINEAR);
        g[0] = texture(GL33C.GL_RGBA8, width, height, GL33C.GL_NEAREST);
        g[1] = texture(GL33C.GL_RGBA16F, width, height, GL33C.GL_NEAREST);
        g[2] = normals;
        first = target(depth, normals);
        color = target(depth, hdr);
        bare = target(0, hdr);
        gbuffer = target(depth, g);
        int hw = width / 2;
        int hh = height / 2;
        ao[0] = texture(GL33C.GL_R8, hw, hh, GL33C.GL_LINEAR);
        ao[1] = texture(GL33C.GL_R8, hw, hh, GL33C.GL_LINEAR);
        ao[2] = texture(GL33C.GL_R8, width, height, GL33C.GL_NEAREST);
        for (int i = 0; i < 3; i++) {
            aoTargets[i] = target(0, ao[i]);
        }
        for (int i = 0; i < 5; i++) {
            bloom[i] = texture(GL33C.GL_RGBA16F, width >> i + 1, height >> i + 1, GL33C.GL_LINEAR);
            bloomTargets[i] = target(0, bloom[i]);
        }
        result = texture(GL33C.GL_RGBA8, width, height, GL33C.GL_NEAREST);
        resultTarget = target(0, result);

        many = GL33C.glGenFramebuffers();
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, many);
        int[] formats = {GL33C.GL_RGBA16F, GL33C.GL_RGBA8, GL33C.GL_DEPTH_COMPONENT32F};
        int[] places = {GL33C.GL_COLOR_ATTACHMENT0, GL33C.GL_COLOR_ATTACHMENT1, GL33C.GL_DEPTH_ATTACHMENT};
        for (int i = 0; i < 3; i++) {
            int b = GL33C.glGenRenderbuffers();
            GL33C.glBindRenderbuffer(GL33C.GL_RENDERBUFFER, b);
            GL33C.glRenderbufferStorageMultisample(GL33C.GL_RENDERBUFFER, 4, formats[i], width, height);
            GL33C.glFramebufferRenderbuffer(GL33C.GL_FRAMEBUFFER, places[i], GL33C.GL_RENDERBUFFER, b);
        }
        manyResolved = texture(GL33C.GL_RGBA16F, width, height, GL33C.GL_NEAREST);
        manyResolvedTarget = target(0, manyResolved);
        sky = skyCube();
        around = sky;
        fogs[0] = texture(GL33C.GL_RGBA16F, hw, hh, GL33C.GL_LINEAR);
        fogs[1] = texture(GL33C.GL_RGBA16F, hw, hh, GL33C.GL_LINEAR);
        fogTargets[0] = target(0, fogs[0]);
        fogTargets[1] = target(0, fogs[1]);
        check("made");
    }

    private static void check(String where) {
        int e = GL33C.glGetError();
        if (e != 0) {
            throw new IllegalStateException(where + ": GL error " + Integer.toHexString(e));
        }
    }

    private static void filter(int kind, int filter) {
        GL33C.glTexParameteri(kind, GL33C.GL_TEXTURE_MIN_FILTER, filter);
        GL33C.glTexParameteri(kind, GL33C.GL_TEXTURE_MAG_FILTER, filter);
        GL33C.glTexParameteri(kind, GL33C.GL_TEXTURE_WRAP_S, GL33C.GL_CLAMP_TO_EDGE);
        GL33C.glTexParameteri(kind, GL33C.GL_TEXTURE_WRAP_T, GL33C.GL_CLAMP_TO_EDGE);
        GL33C.glTexParameteri(kind, GL33C.GL_TEXTURE_WRAP_R, GL33C.GL_CLAMP_TO_EDGE);
    }

    private static int texture(int format, int w, int h, int filter) {
        boolean d = format == GL33C.GL_DEPTH_COMPONENT32F;
        int t = whole(format, w, h, d ? GL33C.GL_DEPTH_COMPONENT : GL33C.GL_RGBA, GL33C.GL_FLOAT);
        filter(GL33C.GL_TEXTURE_2D, filter);
        return t;
    }

    private static int whole(int format, int w, int h, int layout, int type) {
        int t = GL33C.glGenTextures();
        GL33C.glBindTexture(GL33C.GL_TEXTURE_2D, t);
        GL33C.glTexImage2D(GL33C.GL_TEXTURE_2D, 0, format, w, h, 0, layout, type, 0L);
        filter(GL33C.GL_TEXTURE_2D, GL33C.GL_NEAREST);
        return t;
    }

    private static int target(int depth, int... colors) {
        int f = GL33C.glGenFramebuffers();
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, f);
        int[] list = new int[colors.length];
        for (int i = 0; i < colors.length; i++) {
            list[i] = GL33C.GL_COLOR_ATTACHMENT0 + i;
            GL33C.glFramebufferTexture2D(GL33C.GL_FRAMEBUFFER, list[i], GL33C.GL_TEXTURE_2D, colors[i], 0);
        }
        GL33C.glDrawBuffers(list);
        if (depth != 0) {
            GL33C.glFramebufferTexture2D(GL33C.GL_FRAMEBUFFER, GL33C.GL_DEPTH_ATTACHMENT, GL33C.GL_TEXTURE_2D,
                    depth, 0);
        }
        int s = GL33C.glCheckFramebufferStatus(GL33C.GL_FRAMEBUFFER);
        if (s != GL33C.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("target " + Integer.toHexString(s));
        }
        return f;
    }

    private Program program(String key, String vertex, String fragment, String... defines) {
        Program p = programs.get(key);
        if (p == null) {
            p = new Program(vertex, fragment, defines);
            programs.put(key, p);
        }
        return p;
    }

    private Program screen(String key, String fragment, String... defines) {
        return program(key, Glsl.SCREEN, fragment, defines).use();
    }

    private void fullScreen() {
        GL33C.glBindVertexArray(empty);
        GL33C.glDrawArrays(GL33C.GL_TRIANGLES, 0, 3);
    }

    private static void bind(int unit, int kind, int texture) {
        GL33C.glActiveTexture(GL33C.GL_TEXTURE0 + unit);
        GL33C.glBindTexture(kind, texture);
    }

    private int skyCube() {
        int t = GL33C.glGenTextures();
        GL33C.glBindTexture(GL33C.GL_TEXTURE_CUBE_MAP, t);
        for (int i = 0; i < 6; i++) {
            GL33C.glTexImage2D(GL33C.GL_TEXTURE_CUBE_MAP_POSITIVE_X + i, 0, GL33C.GL_RGBA16F, 128, 128, 0,
                    GL33C.GL_RGBA, GL33C.GL_FLOAT, 0L);
        }
        filter(GL33C.GL_TEXTURE_CUBE_MAP, GL33C.GL_LINEAR);
        GL33C.glTexParameteri(GL33C.GL_TEXTURE_CUBE_MAP, GL33C.GL_TEXTURE_MIN_FILTER, GL33C.GL_LINEAR_MIPMAP_LINEAR);
        float[][] axes = {{0, 0, -1, 0, -1, 0, 1, 0, 0}, {0, 0, 1, 0, -1, 0, -1, 0, 0}, {1, 0, 0, 0, 0, 1, 0, 1, 0},
                {1, 0, 0, 0, 0, -1, 0, -1, 0}, {1, 0, 0, 0, -1, 0, 0, 0, 1}, {-1, 0, 0, 0, -1, 0, 0, 0, -1}};
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, GL33C.glGenFramebuffers());
        GL33C.glViewport(0, 0, 128, 128);
        Program p = screen("skyFace", Glsl.SKY_FACE, NIGHT ? "NIGHT" : "DAY").set("u_sunDir", sun);
        for (int i = 0; i < 6; i++) {
            float[] a = axes[i];
            GL33C.glFramebufferTexture2D(GL33C.GL_FRAMEBUFFER, GL33C.GL_COLOR_ATTACHMENT0,
                    GL33C.GL_TEXTURE_CUBE_MAP_POSITIVE_X + i, t, 0);
            p.set("u_x", new Vector3(a[0], a[1], a[2])).set("u_y", new Vector3(a[3], a[4], a[5]))
                    .set("u_z", new Vector3(a[6], a[7], a[8]));
            fullScreen();
        }
        GL33C.glBindTexture(GL33C.GL_TEXTURE_CUBE_MAP, t);
        GL33C.glGenerateMipmap(GL33C.GL_TEXTURE_CUBE_MAP);
        return t;
    }

    // ---- a frame ----

    private void camera(float t) {
        float a = t * 6.2832f;
        eye.set(15f * (float) Math.sin(a), 1.8f + 0.8f * (float) Math.sin(a * 2f), 4f + 15f * (float) Math.cos(a));
        forward.set(-6f * (float) Math.sin(a * 0.5f), 1.6f, -4f + 14f * (float) Math.sin(a)).sub(eye).nor();
        if (fixed != null) {
            eye.set(fixed[0], fixed[1], fixed[2]);
            forward.set(fixed[3], fixed[4], fixed[5]).sub(eye).nor();
        }
        view.setToLookAt(eye, new Vector3(eye).add(forward), Vector3.Y);
        projView.set(projection).mul(view);
        inverse.set(projView).inv();
        frustum.update(inverse);
    }

    /** Four balls round the parts of the view, moved by whole texels only. */
    private void cascades() {
        float from = NEAR;
        float end = 150f;
        float tanY = (float) Math.tan(Math.toRadians(32.5));
        float tanX = tanY * width / height;
        for (int i = 0; i < 4; i++) {
            float f = (i + 1) / 4f;
            float to = 0.7f * (float) (0.5 * Math.pow(end / 0.5, f)) + 0.3f * (end * f);
            splits[i] = to;
            float k = tanX * tanX + tanY * tanY;
            float mid = Math.min(to, 0.5f * (from + to) * (1f + k));
            float r = (float) Math.sqrt((to - mid) * (to - mid) + to * to * k);
            r = (float) Math.ceil(r * 8f) / 8f;
            Vector3 c = new Vector3(eye).mulAdd(forward, mid);
            Matrix4 light = new Matrix4().setToLookAt(new Vector3(sun).scl(-1f), Vector3.Y);
            c.mul(light);
            float texel = 2f * r / MAP;
            texels[i] = texel;
            c.x = (float) Math.floor(c.x / texel) * texel;
            c.y = (float) Math.floor(c.y / texel) * texel;
            cascades[i].setToOrtho(c.x - r, c.x + r, c.y - r, c.y + r, -c.z - r - 60f, -c.z + r).mul(light);
            System.arraycopy(cascades[i].val, 0, cascadeValues, i * 16, 16);
            from = to;
        }
    }

    private final Frustum lightFrustum = new Frustum();
    private int drawn;

    /** Draws the things a view reaches; the material only where the shader wants one. */
    private void things(String key, String fragment, Matrix4 seen, Frustum in, int samplers, Set set, String...
            defines) {
        for (int skinned = 0; skinned < 2; skinned++) {
            String[] d = defines;
            if (skinned == 1) {
                d = Arrays.copyOf(defines, defines.length + 1);
                d[defines.length] = "SKINNED";
            }
            Program p = program(skinned == 1 ? key + "+bones" : key, Glsl.VERTEX, fragment, d).use();
            p.set("u_projView", seen);
            if (samplers > 0) {
                p.unit("u_albedo", 0).unit("u_normalMap", 1).unit("u_orm", 2);
            }
            if (samplers > 1) {
                lightUniforms(p, set);
            }
            draw(p, hall.things, skinned == 1, in, samplers, set);
        }
    }

    private void draw(Program p, List<Hall.Thing> list, boolean skinned, Frustum in, int samplers, Set set) {
        int world = p.at("u_world");
        int tint = p.at("u_tint");
        int material = -1;
        for (int i = 0, n = list.size(); i < n; i++) {
            Hall.Thing t = list.get(i);
            if (t.shape.skinned != skinned || !in.sphereInFrustum(t.middle, t.radius)) {
                continue;
            }
            GL33C.glUniformMatrix4fv(world, false, t.at.val);
            if (skinned) {
                GL33C.glUniformMatrix4fv(p.at("u_bones"), false, t.bones);
            }
            if (samplers > 0) {
                GL33C.glUniform4fv(tint, t.tint);
                if (t.material != material) {
                    material = t.material;
                    for (int k = 0; k < 3; k++) {
                        bind(k, GL33C.GL_TEXTURE_2D, hall.materials[material][k]);
                    }
                }
            }
            if (samplers > 1 && set.way == Way.SLOTS) {
                strongest(t);
                GL33C.glUniform4fv(p.at("u_slots"), slots);
                GL33C.glUniform1i(p.at("u_slotCount"), slotCount);
            }
            GL33C.glBindVertexArray(t.shape.vao);
            GL33C.glDrawElements(GL33C.GL_TRIANGLES, t.shape.indices, GL33C.GL_UNSIGNED_INT, 0L);
            drawn++;
        }
    }

    private int slotCount;
    private final float[] best = new float[12];

    /** As the engine does today: 8 point and 4 spot lights that reach a thing most strongly. */
    private void strongest(Hall.Thing t) {
        int[] room = {8, 4};
        slotCount = 0;
        for (int kind = 0; kind < 2; kind++) {
            int from = slotCount;
            int have = 0;
            for (int i = 0; i < hall.lampCount; i++) {
                int k = i * 12;
                if (hall.lamps[k + 7] > -1f != (kind == 1)) {
                    continue;
                }
                float d = Math.max(0f, Vector3.dst(hall.lamps[k], hall.lamps[k + 1], hall.lamps[k + 2], t.middle.x,
                        t.middle.y, t.middle.z) - t.radius);
                if (d > hall.lamps[k + 3]) {
                    continue;
                }
                float power = Math.max(hall.lamps[k + 4], Math.max(hall.lamps[k + 5], hall.lamps[k + 6])) / (1f + d *
                        d);
                int at = have;
                while (at > 0 && best[from + at - 1] < power) {
                    at--;
                }
                if (at >= room[kind]) {
                    continue;
                }
                int last = Math.min(have, room[kind] - 1);
                for (int m = last; m > at; m--) {
                    best[from + m] = best[from + m - 1];
                    System.arraycopy(slots, (from + m - 1) * 12, slots, (from + m) * 12, 12);
                }
                best[from + at] = power;
                System.arraycopy(hall.lamps, k, slots, (from + at) * 12, 12);
                have = Math.min(have + 1, room[kind]);
            }
            slotCount += have;
        }
    }

    private void lightUniforms(Program p, Set set) {
        p.set("u_eye", eye).set("u_forward", forward).set("u_sunDir", sun).set("u_sunColor", sunColor)
                .set("u_wet", NIGHT ? 1f : 0f).set("u_boxed", boxed ? 1f : 0f);
        GL33C.glUniformMatrix4fv(p.at("u_cascades"), false, cascadeValues);
        GL33C.glUniform4fv(p.at("u_splits"), set.shadows ? splits : new float[4]);
        GL33C.glUniform4fv(p.at("u_texels"), texels);
        p.set("u_size", width, height).set("u_showCascades", showCascades ? 1f : 0f);
        p.unit("u_shadow", 3).unit("u_sky", 4).unit("u_ao", 5).unit("u_lamps", 6).unit("u_blocks", 7).unit("u_lists",
                8);
        p.set("u_slice", blocks.scale, blocks.offset);
        GL33C.glUniform1i(p.at("u_lampCount"), hall.lampCount);
        bind(3, GL33C.GL_TEXTURE_2D_ARRAY, shadowMap);
        bind(4, GL33C.GL_TEXTURE_CUBE_MAP, around);
        bind(5, GL33C.GL_TEXTURE_2D, set.ao ? ao[2] : white);
        bind(6, GL33C.GL_TEXTURE_2D, lampTexture);
        bind(7, GL33C.GL_TEXTURE_2D, blockTexture);
        bind(8, GL33C.GL_TEXTURE_2D, listTexture);
    }

    private void frame(Set set, float t, int query) {
        hall.lampCount = NIGHT ? hall.lampCount : set.lamps;
        time = t * 40f;
        hall.move(t * 40f);
        camera(t);
        cascades();
        drawn = 0;
        listTime = 0L;
        blocks.fullest = 0;
        if (set.way != Way.SLOTS) {
            lampData.clear();
            lampData.put(hall.lamps, 0, hall.lampCount * 12).flip();
            GL33C.glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, 0);
            bind(6, GL33C.GL_TEXTURE_2D, lampTexture);
            GL33C.glTexSubImage2D(GL33C.GL_TEXTURE_2D, 0, 0, 0, 3, hall.lampCount, GL33C.GL_RGBA, GL33C.GL_FLOAT,
                    lampData);
            long before = System.nanoTime();
            blocks.fill(hall.lamps, hall.lampCount, view);
            listTime = System.nanoTime() - before;
            bind(7, GL33C.GL_TEXTURE_2D, blockTexture);
            GL33C.glTexSubImage2D(GL33C.GL_TEXTURE_2D, 0, 0, 0, Blocks.X * Blocks.Y, Blocks.Z, GL33C.GL_RG_INTEGER,
                    GL33C.GL_UNSIGNED_INT, blocks.blocks);
            bind(8, GL33C.GL_TEXTURE_2D, listTexture);
            GL33C.glPixelStorei(GL33C.GL_UNPACK_ALIGNMENT, 2);
            GL33C.glTexSubImage2D(GL33C.GL_TEXTURE_2D, 0, 0, 0, 1024, Math.max(1, (blocks.listed + 1023) / 1024),
                    GL33C.GL_RED_INTEGER, GL33C.GL_UNSIGNED_SHORT, blocks.lists);
        }
        GL33C.glDisable(GL33C.GL_BLEND);
        GL33C.glEnable(GL33C.GL_DEPTH_TEST);
        GL33C.glEnable(GL33C.GL_CULL_FACE);
        GL33C.glDepthFunc(GL33C.GL_LEQUAL);
        GL33C.glDepthMask(true);
        stamp(query, 0);

        if (set.shadows) {
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, shadowTarget);
            GL33C.glDrawBuffer(GL33C.GL_NONE);
            GL33C.glReadBuffer(GL33C.GL_NONE);
            GL33C.glViewport(0, 0, MAP, MAP);
            GL33C.glEnable(GL33C.GL_DEPTH_CLAMP);
            for (int i = 0; i < 4; i++) {
                GL33C.glFramebufferTextureLayer(GL33C.GL_FRAMEBUFFER, GL33C.GL_DEPTH_ATTACHMENT, shadowMap, 0, i);
                GL33C.glClear(GL33C.GL_DEPTH_BUFFER_BIT);
                lightFrustum.update(new Matrix4(cascades[i]).inv());
                things("depth", Glsl.DEPTH, cascades[i], lightFrustum, 0, set);
            }
            GL33C.glDisable(GL33C.GL_DEPTH_CLAMP);
        }
        stamp(query, 1);

        GL33C.glViewport(0, 0, width, height);
        boolean msaa = set.samples > 1;
        boolean deferred = set.way == Way.DEFERRED;
        if (deferred) {
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, gbuffer);
            GL33C.glClear(GL33C.GL_DEPTH_BUFFER_BIT | GL33C.GL_COLOR_BUFFER_BIT);
            things("gbuffer", Glsl.GBUFFER, projView, frustum, 1, set);
        } else {
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, msaa ? many : first);
            if (msaa) {
                GL33C.glDrawBuffers(new int[] {GL33C.GL_COLOR_ATTACHMENT1});
            }
            GL33C.glClear(GL33C.GL_DEPTH_BUFFER_BIT | GL33C.GL_COLOR_BUFFER_BIT);
            if (set.ao) {
                things("normals", Glsl.NORMALS, projView, frustum, 0, set);
            }
            if (msaa) {
                GL33C.glReadBuffer(GL33C.GL_COLOR_ATTACHMENT1);
                GL33C.glBindFramebuffer(GL33C.GL_DRAW_FRAMEBUFFER, first);
                GL33C.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height,
                        GL33C.GL_COLOR_BUFFER_BIT | GL33C.GL_DEPTH_BUFFER_BIT, GL33C.GL_NEAREST);
            }
        }
        stamp(query, 2);

        if (set.ao) {
            occlusion();
        }
        stamp(query, 3);

        GL33C.glEnable(GL33C.GL_DEPTH_TEST);
        String packed = msaa ? "PACKED" : "PLAIN";
        String way = set.way == Way.SLOTS ? "SLOTS" : set.way == Way.ALL ? "ALL" : "BLOCKS";
        if (deferred) {
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, bare);
            GL33C.glDisable(GL33C.GL_DEPTH_TEST);
            Program p = screen("deferred", Glsl.DEFERRED);
            lightUniforms(p, set);
            p.set("u_inverse", inverse).unit("u_g0", 0).unit("u_g1", 1).unit("u_g2", 2).unit("u_depth", 9);
            bind(0, GL33C.GL_TEXTURE_2D, g[0]);
            bind(1, GL33C.GL_TEXTURE_2D, g[1]);
            bind(2, GL33C.GL_TEXTURE_2D, g[2]);
            bind(9, GL33C.GL_TEXTURE_2D, depth);
            fullScreen();
            GL33C.glEnable(GL33C.GL_DEPTH_TEST);
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, color);
        } else {
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, msaa ? many : color);
            if (msaa) {
                GL33C.glDrawBuffers(new int[] {GL33C.GL_COLOR_ATTACHMENT0});
            }
            if (set.ao) {
                GL33C.glDepthFunc(GL33C.GL_EQUAL);
                GL33C.glDepthMask(false);
            }
            things("forward" + way + packed, Glsl.FORWARD, projView, frustum, 2, set, way, packed);
            GL33C.glDepthFunc(GL33C.GL_LEQUAL);
        }
        GL33C.glDepthMask(false);
        screen("sky" + packed, Glsl.SKY, packed, NIGHT ? "NIGHT" : "DAY", "STARS").set("u_inverse", inverse).set("u_eye", eye).set("u_sunDir", sun);
        fullScreen();
        GL33C.glEnable(GL33C.GL_BLEND);
        GL33C.glBlendFunc(GL33C.GL_SRC_ALPHA, GL33C.GL_ONE_MINUS_SRC_ALPHA);
        Program p = program("forward" + way + packed, Glsl.VERTEX, Glsl.FORWARD, way, packed).use();
        p.set("u_projView", projView).unit("u_albedo", 0).unit("u_normalMap", 1).unit("u_orm", 2);
        lightUniforms(p, set);
        hall.glass.sort((a, b) -> Float.compare(b.middle.dst2(eye), a.middle.dst2(eye)));
        draw(p, hall.glass, false, frustum, 2, set);
        GL33C.glDisable(GL33C.GL_BLEND);
        GL33C.glDisable(GL33C.GL_CULL_FACE);
        GL33C.glDisable(GL33C.GL_DEPTH_TEST);
        if (msaa) {
            GL33C.glBindFramebuffer(GL33C.GL_READ_FRAMEBUFFER, many);
            GL33C.glReadBuffer(GL33C.GL_COLOR_ATTACHMENT0);
            GL33C.glBindFramebuffer(GL33C.GL_DRAW_FRAMEBUFFER, manyResolvedTarget);
            GL33C.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL33C.GL_COLOR_BUFFER_BIT,
                    GL33C.GL_NEAREST);
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, bare);
            screen("resolved", Glsl.RESOLVED).unit("u_source", 0);
            bind(0, GL33C.GL_TEXTURE_2D, manyResolved);
            fullScreen();
        }
        if (fog) {
            fog(set);
        }
        stamp(query, 4);
        post(set.post);
        stamp(query, 5);
        GL33C.glFlush();
    }

    private long listTime;

    private void fog(Set set) {
        GL33C.glViewport(0, 0, width / 2, height / 2);
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, fogTargets[0]);
        Program p = screen("fog", Glsl.FOG);
        lightUniforms(p, set);
        p.set("u_inverse", inverse).set("u_time", time).unit("u_depth", 9);
        bind(9, GL33C.GL_TEXTURE_2D, depth);
        fullScreen();
        p = screen("fogBlur", Glsl.FOG_BLUR).unit("u_depth", 0).unit("u_source", 1)
                .set("u_planes", NEAR * FAR / (FAR - NEAR), FAR / (FAR - NEAR));
        bind(0, GL33C.GL_TEXTURE_2D, depth);
        for (int i = 0; i < 2; i++) {
            if (i == 1) {                                             // laid over the picture at full size
                GL33C.glViewport(0, 0, width, height);
                GL33C.glEnable(GL33C.GL_BLEND);
                GL33C.glBlendFunc(GL33C.GL_ONE, GL33C.GL_SRC_ALPHA);
            }
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, i == 0 ? fogTargets[1] : bare);
            p.set("u_step", i == 0 ? 2f / width : 0f, i == 0 ? 0f : 2f / height);
            bind(1, GL33C.GL_TEXTURE_2D, fogs[i]);
            fullScreen();
        }
        GL33C.glDisable(GL33C.GL_BLEND);
    }

    /** What is seen from the middle of the place, for reflections and soft light (F3-154). */
    private void probe() {
        Set set = new Set("probe", Way.ALL, 1, 0, false, false, false);
        int t = GL33C.glGenTextures();
        GL33C.glBindTexture(GL33C.GL_TEXTURE_CUBE_MAP, t);
        for (int i = 0; i < 6; i++) {
            GL33C.glTexImage2D(GL33C.GL_TEXTURE_CUBE_MAP_POSITIVE_X + i, 0, GL33C.GL_RGBA16F, 256, 256, 0,
                    GL33C.GL_RGBA, GL33C.GL_FLOAT, 0L);
        }
        filter(GL33C.GL_TEXTURE_CUBE_MAP, GL33C.GL_LINEAR);
        GL33C.glTexParameteri(GL33C.GL_TEXTURE_CUBE_MAP, GL33C.GL_TEXTURE_MIN_FILTER, GL33C.GL_LINEAR_MIPMAP_LINEAR);
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, GL33C.glGenFramebuffers());
        int b = GL33C.glGenRenderbuffers();
        GL33C.glBindRenderbuffer(GL33C.GL_RENDERBUFFER, b);
        GL33C.glRenderbufferStorage(GL33C.GL_RENDERBUFFER, GL33C.GL_DEPTH_COMPONENT32F, 256, 256);
        GL33C.glFramebufferRenderbuffer(GL33C.GL_FRAMEBUFFER, GL33C.GL_DEPTH_ATTACHMENT, GL33C.GL_RENDERBUFFER, b);
        GL33C.glViewport(0, 0, 256, 256);
        Vector3[] ways = {Vector3.X, new Vector3(-1, 0, 0), Vector3.Y, new Vector3(0, -1, 0), Vector3.Z,
                new Vector3(0, 0, -1)};
        Vector3 moon = new Vector3(sunColor);
        sunColor.setZero();
        for (int i = 0; i < 6; i++) {
            GL33C.glFramebufferTexture2D(GL33C.GL_FRAMEBUFFER, GL33C.GL_COLOR_ATTACHMENT0,
                    GL33C.GL_TEXTURE_CUBE_MAP_POSITIVE_X + i, t, 0);
            eye.set(0f, 2.2f, 0f);
            forward.set(ways[i]);
            Vector3 up = i == 2 ? Vector3.Z : i == 3 ? new Vector3(0, 0, -1) : new Vector3(0, -1, 0);
            view.setToLookAt(eye, new Vector3(eye).add(forward), up);
            projView.setToProjection(NEAR, FAR, 90f, 1f).mul(view);
            inverse.set(projView).inv();
            frustum.update(inverse);
            GL33C.glDepthMask(true);
            GL33C.glEnable(GL33C.GL_DEPTH_TEST);
            GL33C.glEnable(GL33C.GL_CULL_FACE);
            GL33C.glDepthFunc(GL33C.GL_LEQUAL);
            GL33C.glClear(GL33C.GL_DEPTH_BUFFER_BIT | GL33C.GL_COLOR_BUFFER_BIT);
            things("forwardALLPLAIN", Glsl.FORWARD, projView, frustum, 2, set, "ALL", "PLAIN");
            screen("skyPLAIN", Glsl.SKY, "PLAIN", "NIGHT", "STARS").set("u_inverse", inverse).set("u_eye", eye)
                    .set("u_sunDir", sun);
            GL33C.glDisable(GL33C.GL_CULL_FACE);
            fullScreen();
        }
        sunColor.set(moon);
        GL33C.glBindTexture(GL33C.GL_TEXTURE_CUBE_MAP, t);
        GL33C.glGenerateMipmap(GL33C.GL_TEXTURE_CUBE_MAP);
        around = t;
        boxed = true;
        check("probe");
    }

    private void night() throws java.io.IOException {
        float[][] places = {{-1.4f, 1.6f, 17f, 0.5f, 3.4f, -10f}, {-7.5f, 1.1f, 9f, 3f, 2.4f, -12f},
                {2.6f, 0.7f, -9f, -0.6f, 3.6f, -30f}};
        Set set = new Set("night", Way.BLOCKS, 4, 0);
        fixed = places[0];
        frame(set, 0.1f, -1);
        probe();
        for (int i = 0; i < places.length; i++) {
            fixed = places[i];
            save(picture(set, 0.1f), "night-" + i);
        }
        fixed = places[0];
        fog = false;
        save(picture(set, 0.1f), "night-0-without-fog");
        fog = true;
        System.out.println(hall.lampCount + " lamps");
        save(picture(new Set("one sample", Way.BLOCKS, 1, 0), 0.1f), "night-0-one-sample");
        times(Integer.getInteger("spike.frames"));
    }

    private void occlusion() {
        GL33C.glDisable(GL33C.GL_DEPTH_TEST);
        GL33C.glDisable(GL33C.GL_CULL_FACE);
        GL33C.glViewport(0, 0, width / 2, height / 2);
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, aoTargets[0]);
        screen("ao", Glsl.AO).set("u_inverse", new Matrix4(projection).inv()).set("u_view", view)
                .set("u_size", width, height).set("u_scale", projection.val[Matrix4.M11] * 0.5f)
                .unit("u_depth", 0).unit("u_normals", 1);
        bind(0, GL33C.GL_TEXTURE_2D, depth);
        bind(1, GL33C.GL_TEXTURE_2D, normals);
        fullScreen();
        Program p = screen("aoBlur", Glsl.AO_BLUR).unit("u_depth", 0).unit("u_source", 1)
                .set("u_planes", NEAR * FAR / (FAR - NEAR), FAR / (FAR - NEAR));
        for (int i = 0; i < 2; i++) {
            if (i == 1) {
                GL33C.glViewport(0, 0, width, height);
            }
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, aoTargets[i + 1]);
            p.set("u_step", i == 0 ? 2f / width : 0f, i == 0 ? 0f : 2f / height);
            bind(1, GL33C.GL_TEXTURE_2D, ao[i]);
            fullScreen();
        }
        GL33C.glEnable(GL33C.GL_CULL_FACE);
    }

    private void post(boolean blooms) {
        if (blooms) {
            Program down = screen("down", Glsl.DOWN).unit("u_source", 0);
            for (int i = 0; i < 5; i++) {
                GL33C.glViewport(0, 0, width >> i + 1, height >> i + 1);
                GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, bloomTargets[i]);
                bind(0, GL33C.GL_TEXTURE_2D, i == 0 ? hdr : bloom[i - 1]);
                down.set("u_step", (i == 0 ? 0.5f : 1f) / (width >> i), (i == 0 ? 0.5f : 1f) / (height >> i))
                        .set("u_first", i == 0 ? 1f : 0f);
                fullScreen();
            }
            Program up = screen("up", Glsl.UP).unit("u_source", 0);
            GL33C.glEnable(GL33C.GL_BLEND);
            GL33C.glBlendFunc(GL33C.GL_SRC_ALPHA, GL33C.GL_ONE);
            for (int i = 3; i >= 0; i--) {
                GL33C.glViewport(0, 0, width >> i + 1, height >> i + 1);
                GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, bloomTargets[i]);
                bind(0, GL33C.GL_TEXTURE_2D, bloom[i + 1]);
                up.set("u_step", 1f / (width >> i + 2), 1f / (height >> i + 2));
                fullScreen();
            }
            GL33C.glDisable(GL33C.GL_BLEND);
        }
        GL33C.glViewport(0, 0, width, height);
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, resultTarget);
        screen("final", Glsl.FINAL).unit("u_source", 0).unit("u_bloom", 1).unit("u_ao", 2)
                .set("u_showAo", showAo ? 1f : 0f).set("u_film", NIGHT ? 1f : 0f);
        bind(0, GL33C.GL_TEXTURE_2D, hdr);
        bind(1, GL33C.GL_TEXTURE_2D, bloom[0]);
        bind(2, GL33C.GL_TEXTURE_2D, ao[2]);
        fullScreen();
    }

    // ---- times ----

    private final int[] queries = new int[RING * STAMPS];

    private void stamp(int query, int i) {
        if (query >= 0) {
            GL33C.glQueryCounter(queries[query * STAMPS + i], GL33C.GL_TIMESTAMP);
        }
    }

    private void times(int frames) {
        List<Set> sets = NIGHT ? List.of(new Set("night, fog, 4x", Way.BLOCKS, 4, 0),
                new Set("night, clear, 4x", Way.BLOCKS, 4, 0)) : List.of(
                new Set("A slots, 8 lamps", Way.SLOTS, 1, 8),
                new Set("A slots, 68 lamps", Way.SLOTS, 1, 68),
                new Set("B blocks, 8 lamps", Way.BLOCKS, 1, 8),
                new Set("B blocks, 68 lamps", Way.BLOCKS, 1, 68),
                new Set("B blocks, 256 lamps", Way.BLOCKS, 1, 256),
                new Set("B blocks 4x, 8 lamps", Way.BLOCKS, 4, 8),
                new Set("B blocks 4x, 68 lamps", Way.BLOCKS, 4, 68),
                new Set("C deferred, 8 lamps", Way.DEFERRED, 1, 8),
                new Set("C deferred, 68 lamps", Way.DEFERRED, 1, 68),
                new Set("C deferred, 256 lamps", Way.DEFERRED, 1, 256),
                new Set("B 68, no ao or first pass", Way.BLOCKS, 1, 68, false, true, true),
                new Set("B 68, no shadows", Way.BLOCKS, 1, 68, true, false, true),
                new Set("every lamp a pixel, 68", Way.ALL, 1, 68));
        GL33C.glGenQueries(queries);
        int rounds = 3;
        float[][][] all = new float[sets.size()][8][rounds * frames];
        int[] fullest = new int[sets.size()];
        long[] fences = new long[RING];
        for (int round = 0; round < rounds; round++) {
            for (int s = 0; s < sets.size(); s++) {
                Set set = sets.get(s);
                fog = NIGHT && set.name.contains("fog");
                int warm = 30;
                for (int f = 0; f < warm + frames + RING; f++) {
                    int q = f % RING;
                    if (fences[q] != 0L) {
                        GL33C.glClientWaitSync(fences[q], GL33C.GL_SYNC_FLUSH_COMMANDS_BIT, 1_000_000_000L);
                        GL33C.glDeleteSync(fences[q]);
                        fences[q] = 0L;
                        int of = f - RING - warm;
                        if (of >= 0 && of < frames) {
                            long[] at = new long[STAMPS];
                            for (int i = 0; i < STAMPS; i++) {
                                at[i] = GL33C.glGetQueryObjectui64(queries[q * STAMPS + i], GL33C.GL_QUERY_RESULT);
                            }
                            for (int i = 0; i < 5; i++) {
                                all[s][i][round * frames + of] = (at[i + 1] - at[i]) / 1e6f;
                            }
                            all[s][5][round * frames + of] = (at[5] - at[0]) / 1e6f;
                        }
                    }
                    if (f >= warm + frames) {
                        continue;
                    }
                    long before = System.nanoTime();
                    frame(set, Math.max(0, f - warm) / (float) frames, q);
                    long took = System.nanoTime() - before;
                    fences[q] = GL33C.glFenceSync(GL33C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                    if (f >= warm) {
                        all[s][6][round * frames + f - warm] = took / 1e6f;
                        all[s][7][round * frames + f - warm] = listTime / 1e6f;
                        fullest[s] = Math.max(fullest[s], blocks.fullest);
                    }
                }
                check(set.name);
            }
        }
        StringBuilder out = new
                StringBuilder("| way | GPU median | GPU 99% | rounds | shadow | first | ao | light | post |"
                + " CPU median | CPU 99% | lists | fullest |\n");
        for (int s = 0; s < sets.size(); s++) {
            float[][] a = all[s];
            StringBuilder each = new StringBuilder();
            for (int r = 0; r < rounds; r++) {
                each.append(String.format(Locale.ROOT, r == 0 ? "%.2f" : "/%.2f",
                        part(Arrays.copyOfRange(a[5], r * frames, (r + 1) * frames), 0.5f)));
            }
            out.append(String.format(Locale.ROOT, "| %s | %.2f | %.2f | %s |", sets.get(s).name, part(a[5], 0.5f),
                    part(a[5], 0.99f), each));
            for (int i = 0; i < 5; i++) {
                out.append(String.format(Locale.ROOT, " %.2f |", part(a[i], 0.5f)));
            }
            out.append(String.format(Locale.ROOT, " %.2f | %.2f | %.2f | %d |%n", part(a[6], 0.5f), part(a[6], 0.99f),
                    part(a[7], 0.5f), fullest[s]));
        }
        System.out.println(out);
    }

    private static float part(float[] values, float share) {
        float[] v = values.clone();
        Arrays.sort(v);
        return v[Math.min(v.length - 1, (int) (v.length * share))];
    }

    // ---- pictures ----

    private byte[] picture(Set set, float t) {
        frame(set, t, -1);
        ByteBuffer b = MemoryUtil.memAlloc(width * height * 4);
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, resultTarget);
        GL33C.glReadPixels(0, 0, width, height, GL33C.GL_RGBA, GL33C.GL_UNSIGNED_BYTE, b);
        byte[] out = new byte[b.capacity()];
        b.get(out);
        MemoryUtil.memFree(b);
        check(set.name);
        return out;
    }

    private void save(byte[] p, String name) throws java.io.IOException {
        BufferedImage i = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int k = ((height - 1 - y) * width + x) * 4;
                i.setRGB(x, y, (p[k] & 255) << 16 | (p[k + 1] & 255) << 8 | p[k + 2] & 255);
            }
        }
        File f = new File(System.getProperty("spike.out"), name + ".png");
        f.getParentFile().mkdirs();
        ImageIO.write(i, "png", f);
    }

    private void compare(String what, byte[] a, byte[] b) {
        int most = 0;
        long sum = 0;
        int off = 0;
        for (int k = 0; k < a.length; k++) {
            int d = Math.abs((a[k] & 255) - (b[k] & 255));
            most = Math.max(most, d);
            sum += d;
            if (k % 4 == 0 && d > 4) {
                off++;
            }
        }
        System.out.printf(Locale.ROOT, "%-40s mean %.4f  most %d  over 4: %.3f%%%n", what, (double) sum / a.length,
                most,
                100.0 * off / (a.length / 4));
    }

    private void shots() throws java.io.IOException {
        float[] places = {0.02f, 0.2f, 0.45f, 0.7f, 0.86f};
        for (int i = 0; i < places.length; i++) {
            float t = places[i];
            byte[] all = picture(new Set("all", Way.ALL, 1, 68), t);
            byte[] b = picture(new Set("b", Way.BLOCKS, 1, 68), t);
            byte[] c = picture(new Set("c", Way.DEFERRED, 1, 68), t);
            byte[] a = picture(new Set("a", Way.SLOTS, 1, 68), t);
            byte[] b4 = picture(new Set("b4", Way.BLOCKS, 4, 68), t);
            System.out.println("place " + i + ", things drawn in all passes " + drawn + ", fullest block " +
                    blocks.fullest);
            compare("B against every lamp a pixel", b, all);
            compare("C against B", c, b);
            compare("A against B, 68 lamps", a, b);
            compare("B 4x against B", b4, b);
            compare("A against B, 8 lamps", picture(new Set("a8", Way.SLOTS, 1, 8), t),
                    picture(new Set("b8", Way.BLOCKS, 1, 8), t));
            compare("B against every lamp, 256", picture(new Set("b", Way.BLOCKS, 1, 256), t),
                    picture(new Set("all", Way.ALL, 1, 256), t));
            save(a, i + "-a");
            save(b, i + "-b");
            save(c, i + "-c");
            save(b4, i + "-b4");
            showAo = true;
            save(picture(new Set("ao", Way.BLOCKS, 1, 68), t), i + "-ao");
            showAo = false;
            showCascades = true;
            save(picture(new Set("cascades", Way.BLOCKS, 1, 68), t), i + "-cascades");
            showCascades = false;
        }
    }

    public static void main(String[] args) throws java.io.IOException {
        GdxNativesLoader.load();
        if (!GLFW.glfwInit()) {
            throw new IllegalStateException("no GLFW");
        }
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window = GLFW.glfwCreateWindow(64, 64, "S3-06", 0L, 0L);
        if (window == 0L) {
            throw new IllegalStateException("no GL 3.3 window");
        }
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        String[] size = System.getProperty("spike.size").split("x");
        System.out.println(GL33C.glGetString(GL33C.GL_RENDERER) + ", " + GL33C.glGetString(GL33C.GL_VERSION) + ", "
                + size[0] + " x " + size[1]);
        PipelineSpike s = new PipelineSpike(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
        System.out.println(s.hall.things.size() + " things, " + s.hall.triangles + " triangles");
        if (NIGHT) {
            s.night();
        } else if (WHAT.equals("times")) {
            s.times(Integer.getInteger("spike.frames"));
        } else {
            s.shots();
        }
        GLFW.glfwTerminate();
    }
}
