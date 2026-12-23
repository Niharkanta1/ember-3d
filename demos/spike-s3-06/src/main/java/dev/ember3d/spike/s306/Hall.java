package dev.ember3d.spike.s306;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.system.MemoryUtil;

/** The scene: a hall full of things and lamps beside a yard in the evening sun. */
final class Hall {

    static final class Thing {
        final Shape shape;
        final Matrix4 at = new Matrix4();
        final Vector3 middle = new Vector3();
        final float radius;
        final int material;
        final float[] tint;
        float[] bones;

        Thing(Shape shape, int material, float x, float y, float z, float turn, float... tint) {
            this.shape = shape;
            this.material = material;
            this.tint = tint;
            at.setToTranslation(x, y, z).rotate(Vector3.Y, turn);
            middle.set(x, y, z);
            radius = shape.radius * 1.05f;
        }
    }

    final List<Thing> things = new ArrayList<>();
    final List<Thing> glass = new ArrayList<>();
    final int[][] materials = new int[4][];
    /** Three times four numbers a lamp, as the shaders read them. */
    final float[] lamps = new float[256 * 12];
    private final float[] home = new float[256 * 3];
    int lampCount;
    long triangles;

    Hall() {
        Random r = new Random(7);
        for (int i = 0; i < 4; i++) {
            materials[i] = material(i);
        }
        float[] white = {1f, 1f, 1f, 1f};
        add(new Thing(Shape.box(40f, 0.4f, 24f), 0, 0f, -0.2f, 0f, 0f, white));      // one mesh under all lamps
        add(new Thing(Shape.box(90f, 0.4f, 60f), 3, 0f, -0.21f, 42f, 0f, 0.7f, 0.65f, 0.6f, 1f));
        add(new Thing(Shape.box(40f, 8f, 0.4f), 1, 0f, 4f, -12.2f, 0f, white));
        add(new Thing(Shape.box(0.4f, 8f, 24f), 1, -20.2f, 4f, 0f, 0f, white));
        add(new Thing(Shape.box(0.4f, 8f, 24f), 1, 20.2f, 4f, 0f, 0f, white));
        for (int i = 0; i < 5; i++) {
            add(new Thing(Shape.box(40f, 0.3f, 3.8f), 3, 0f, 8.1f, -10f + i * 5f, 0f, white));   // light falls between
        }
        for (int i = 0; i < 9; i++) {
            add(new Thing(Shape.box(0.8f, 8f, 0.8f), 1, -20f + i * 5f, 4f, 12f, 0f, white));
        }
        Shape[] shapes = {Shape.ellipsoid(0.5f, 0.5f, 0.5f, 0.15f, 0.15f, 72, 34),
                Shape.ellipsoid(0.35f, 0.5f, 0.35f, 0.15f, 1f, 72, 34),
                Shape.ellipsoid(0.45f, 0.45f, 0.45f, 1f, 1f, 72, 34), Shape.ring(0.45f, 0.14f, 72, 32)};
        float[] foot = {0.5f, 0.5f, 0.45f, 0.14f};
        for (int i = 0; i < 280; i++) {
            boolean in = i < 170;
            int s = r.nextInt(4);
            float x = (r.nextFloat() - 0.5f) * (in ? 37f : 60f);
            float z = in ? (r.nextFloat() - 0.5f) * 21f : 15f + r.nextFloat() * 45f;
            float lift = s < 2 && r.nextInt(4) == 0 ? 1f : 0f;
            add(new Thing(shapes[s], 1 + r.nextInt(3), x, foot[s] + lift, z, r.nextFloat() * 360f,
                    0.5f + r.nextFloat() / 2, 0.5f + r.nextFloat() / 2, 0.5f + r.nextFloat() / 2, 1f));
            if (lift > 0f) {
                add(new Thing(shapes[0], 1, x, 0.5f, z, r.nextFloat() * 360f, white));
            }
        }
        Shape figure = Shape.figure(28, 60);
        for (int i = 0; i < 10; i++) {
            Thing t = new Thing(figure, 2, -12f + (i % 5) * 6f, 0f, i < 5 ? 3f : 16f, i * 40f, 0.8f, 0.5f, 0.4f, 1f);
            t.bones = new float[24 * 16];
            add(t);
        }
        for (int i = 0; i < 6; i++) {
            glass.add(new Thing(Shape.box(4f, 2.5f, 0.05f), 2, -15f + i * 6f, 1.3f, 12f, 0f, 0.5f, 0.8f, 0.9f, 0.35f));
        }
        for (int i = 0; i < 256; i++) {
            boolean spot = i >= 60 && i < 68;                         // then more points, for the run with 256
            int n = i < 60 ? i : i - 68;
            home[i * 3] = spot ? -17.5f + (i - 60) * 5f : -18f + (n % 10) * 4f;
            home[i * 3 + 1] = spot ? 7f : 1.6f + (n * 7 % 5) * 0.8f;
            home[i * 3 + 2] = spot ? 9f : -10f + (n / 10 % 6) * 4f;
            int k = i * 12;
            float hue = r.nextFloat();
            float power = spot ? 90f : 9f;
            lamps[k + 3] = spot ? 14f : 4f + r.nextFloat() * 2.5f;
            lamps[k + 4] = power * (0.6f + 0.4f * MathUtils.sin(hue * 6.28f));
            lamps[k + 5] = power * (0.6f + 0.4f * MathUtils.sin(hue * 6.28f + 2.1f));
            lamps[k + 6] = power * (0.6f + 0.4f * MathUtils.sin(hue * 6.28f + 4.2f));
            lamps[k + 7] = spot ? MathUtils.cosDeg(24f) : -2f;
            lamps[k + 11] = spot ? MathUtils.cosDeg(17f) : 0f;
        }
    }

    private void add(Thing t) {
        things.add(t);
        triangles += t.shape.indices / 3;
    }

    private final Matrix4 m = new Matrix4();
    private final Matrix4 step = new Matrix4();
    private final Vector3 dir = new Vector3();

    void move(float time) {
        for (int i = 0; i < lampCount; i++) {
            int k = i * 12;
            lamps[k] = home[i * 3] + MathUtils.sin(time * 0.7f + i);
            lamps[k + 1] = home[i * 3 + 1] + 0.3f * MathUtils.sin(time * 1.1f + i * 2f);
            lamps[k + 2] = home[i * 3 + 2] + MathUtils.cos(time * 0.7f + i);
            if (lamps[k + 7] > -1f) {
                dir.set(0.5f * MathUtils.sin(time + i), -1f, -0.6f).nor();
                lamps[k + 8] = dir.x;
                lamps[k + 9] = dir.y;
                lamps[k + 10] = dir.z;
            }
        }
        int n = 0;
        for (Thing t : things) {
            if (t.bones == null) {
                continue;
            }
            float phase = time * 5f + n++;
            for (int limb = 0; limb < 6; limb++) {
                float[] l = Shape.LIMBS[limb];
                m.idt();
                for (int b = 0; b < 4; b++) {
                    float side = limb == 0 || limb == 3 ? 1f : -1f;
                    float turn = limb > 3 ? 4f * MathUtils.sin(phase) : b == 0 ? side * 30f * MathUtils.sin(phase)
                            : (limb < 2 ? 14f : -14f) * (1f + MathUtils.sin(phase + side));
                    float y = l[1] + l[2] * l[4] * b / 4f;
                    m.translate(l[0], y, 0f).rotate(Vector3.X, turn).translate(-l[0], -y, 0f);
                    System.arraycopy(m.val, 0, t.bones, (limb * 4 + b) * 16, 16);
                }
            }
        }
    }

    // ---- materials: colour, normal, and occlusion-roughness-metal, from a height ----

    private static int[] material(int kind) {
        int size = 1024;
        float[] height = new float[size * size];
        float[] noise = noise(size);
        ByteBuffer color = MemoryUtil.memAlloc(size * size * 4);
        ByteBuffer normal = MemoryUtil.memAlloc(size * size * 4);
        ByteBuffer orm = MemoryUtil.memAlloc(size * size * 4);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float n = noise[y * size + x];
                float gap = 1f;
                if (kind < 2) {
                    int w = kind == 0 ? 256 : 256;
                    int h = kind == 0 ? 256 : 128;
                    int row = y / h;
                    int px = (x + (kind == 1 ? row % 2 * w / 2 : 0)) % w;
                    int edge = Math.min(Math.min(px, w - px), Math.min(y % h, h - y % h));
                    gap = Math.min(1f, edge / 7f);
                }
                height[y * size + x] = gap * (kind == 0 ? 3f : 5f) + n * (kind == 0 ? 1f : kind == 2 ? 1.5f : 8f);
                float[] c = switch (kind) {
                    case 0 -> new float[] {0.62f, 0.6f, 0.57f};
                    case 1 -> new float[] {0.68f, 0.42f, 0.33f};
                    case 2 -> new float[] {0.86f, 0.84f, 0.8f};
                    default -> new float[] {0.6f, 0.57f, 0.52f};
                };
                float shade = (0.75f + 0.35f * n) * (0.45f + 0.55f * gap);
                rgba(color, c[0] * shade, c[1] * shade, c[2] * shade);
                float rough = kind == 0 ? 0.25f + 0.35f * n : kind == 2 ? 0.2f + 0.4f * n : 0.75f + 0.2f * n;
                rgba(orm, 0.6f + 0.4f * gap, gap < 1f ? 0.9f : rough, kind == 2 ? 1f : 0f);
            }
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = height[y * size + (x + 1) % size] - height[y * size + (x + size - 1) % size];
                float dy = height[(y + 1) % size * size + x] - height[(y + size - 1) % size * size + x];
                dir(normal, -dx * 0.35f, -dy * 0.35f);
            }
        }
        return new int[] {texture(size, color), texture(size, normal), texture(size, orm)};
    }

    private static void dir(ByteBuffer to, float x, float y) {
        float l = 1f / (float) Math.sqrt(x * x + y * y + 1f);
        rgba(to, x * l * 0.5f + 0.5f, y * l * 0.5f + 0.5f, l * 0.5f + 0.5f);
    }

    private static void rgba(ByteBuffer to, float r, float g, float b) {
        to.put((byte) (MathUtils.clamp(r, 0f, 1f) * 255f)).put((byte) (MathUtils.clamp(g, 0f, 1f) * 255f))
                .put((byte) (MathUtils.clamp(b, 0f, 1f) * 255f)).put((byte) 255);
    }

    private static float[] noise(int size) {
        float[] out = new float[size * size];
        Random r = new Random(3);
        float all = 0f;
        for (int cells = 8; cells <= 256; cells *= 2) {
            float share = 4f / (4f + cells / 16f);
            all += share;
            float[] g = new float[cells * cells];
            for (int i = 0; i < g.length; i++) {
                g[i] = r.nextFloat();
            }
            for (int y = 0; y < size; y++) {
                float fy = (float) y * cells / size;
                int y0 = (int) fy;
                for (int x = 0; x < size; x++) {
                    float fx = (float) x * cells / size;
                    int x0 = (int) fx;
                    float a = MathUtils.lerp(g[y0 * cells + x0], g[y0 * cells + (x0 + 1) % cells], fx - x0);
                    int y1 = (y0 + 1) % cells;
                    float b = MathUtils.lerp(g[y1 * cells + x0], g[y1 * cells + (x0 + 1) % cells], fx - x0);
                    out[y * size + x] += share * MathUtils.lerp(a, b, fy - y0);
                }
            }
        }
        for (int i = 0; i < out.length; i++) {
            out[i] /= all;
        }
        return out;
    }

    private static int texture(int size, ByteBuffer data) {
        int t = GL33C.glGenTextures();
        GL33C.glBindTexture(GL33C.GL_TEXTURE_2D, t);
        GL33C.glTexImage2D(GL33C.GL_TEXTURE_2D, 0, GL33C.GL_RGBA8, size, size, 0, GL33C.GL_RGBA,
                GL33C.GL_UNSIGNED_BYTE, data.flip());
        GL33C.glGenerateMipmap(GL33C.GL_TEXTURE_2D);
        GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_MIN_FILTER, GL33C.GL_LINEAR_MIPMAP_LINEAR);
        GL33C.glTexParameterf(GL33C.GL_TEXTURE_2D, 0x84FE, 8f);       // anisotropic filtering
        MemoryUtil.memFree(data);
        return t;
    }
}
