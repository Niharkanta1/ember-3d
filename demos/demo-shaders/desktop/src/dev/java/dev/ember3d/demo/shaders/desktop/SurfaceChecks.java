package dev.ember3d.demo.shaders.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Model;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.ToneMap;
import java.util.Locale;

/**
 * Checks surfaces made of pictures (F3-160): four balls against Blender's picture of them, packed pictures against their
 * sources, laying by place against texture coordinates on all six sides, wear, small normals, and decals with a surface of
 * their own. {@code gradlew :demos:demo-shaders:desktop:runSurfaceChecks -Pout=folder} writes pictures too; {@code
 * -Ptier=LOW_POLY} draws them on that tier, and {@code -Ptier=load -Pfrom=folder} only says how long the assets there take.
 */
public final class SurfaceChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    /** How far a ball may be from Blender's on the mean, of 255. */
    private static final float NEAR = 7f;
    private static final String[] BALLS = {"brick", "tread", "tiles", "rust"};
    /** Each side of a box: where the camera stands. */
    private static final Object[][] SIDES = {{"front", 0f, 0f, 1f}, {"back", 0f, 0f, -1f}, {"right", 1f, 0f, 0f},
            {"left", -1f, 0f, 0f}, {"top", 0f, 1f, 0f}, {"bottom", 0f, -1f, 0f}};

    private final EmberGame game;
    private final Place place;
    private final String assets;
    private final String out;
    private final boolean lowPoly;
    private final boolean loading;
    private long began;
    private int failed;

    private SurfaceChecks(EmberGame game, Place place, String assets, String out, boolean lowPoly,
            boolean loading) {
        this.game = game;
        this.place = place;
        this.assets = assets;
        this.out = out;
        this.lowPoly = lowPoly;
        this.loading = loading;
    }

    public static void main(String[] args) {
        boolean lowPoly = args[2].equals("LOW_POLY");
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(WIDTH, HEIGHT);
        window.setDecorated(false);
        window.setInitialVisible(false);
        window.useVsync(false);
        EngineConfig config = new EngineConfig();
        config.devMode = true;
        config.debugOverlayVisibleAtStart = false;
        config.qualityTier = lowPoly ? QualityTier.LOW_POLY : QualityTier.SEMIREALISTIC;
        config.assetsDir = args[0];
        Place place = new Place();
        config.firstScene = () -> place;
        DesktopGraphics.configure(window, config);
        SurfaceChecks checks = new SurfaceChecks(new EmberGame(config), place, args[0], args[1], lowPoly,
                args[2].equals("load"));
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "SURFACE CHECKS PASSED" : "SURFACE CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    private static final class Place extends Scene {

        private EngineContext context;
        private final IntArray made = new IntArray();

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
        }

        private void clear(String sky) {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
            context.renderer().decals().clear();
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            context.renderer().lighting().reset().shadows = false;
            context.renderer().graphics().occlusion = 0;
            context.renderer().graphics().samples = 1;
            context.renderer().environment().show(sky);
        }

        private Transform thing(String node, String material, float x, float y, float z) {
            int e = world().create();
            Transform t = new Transform();
            t.teleport(x, y, z);
            world().add(e, t);
            Model m = new Model("model.things");
            m.node = node;
            m.material = "material." + material;
            world().add(e, m);
            made.add(e);
            return t;
        }

        private void look(float fov, float x, float y, float z, float tx, float ty, float tz) {
            PerspectiveCamera camera = context.renderer().camera();
            camera.fieldOfView = fov;
            camera.near = 0.1f;
            camera.far = 200f;
            camera.position.set(x, y, z);
            camera.up.set(0f, Math.abs(y - ty) > 3f && x == tx ? 0f : 1f, Math.abs(y - ty) > 3f && x == tx
                    ? -Math.signum(y - ty) : 0f);
            camera.direction.set(tx - x, ty - y, tz - z).nor();
            camera.update();
        }
    }

    @Override
    public void create() {
        began = System.nanoTime();
        game.create();
        System.out.printf(Locale.ROOT, "      started in %.0f ms%n", (System.nanoTime() - began) / 1e6);
    }

    @Override
    public void resize(int width, int height) {
        game.resize(width, height);
    }

    @Override
    public void render() {
        game.render();
        if (loading) {
            Gdx.gl.glFinish();
            System.out.printf(Locale.ROOT, "      on the graphics card after %.0f ms%n",
                    (System.nanoTime() - began) / 1e6);
            Gdx.app.exit();
            return;
        }
        balls();
        packed();
        sides();
        wear();
        small();
        decals();
        Gdx.app.exit();
    }

    /** Criterion 1: as in Blender under the same sky. */
    private void balls() {
        place.clear("env.day");
        for (int i = 0; i < 4; i++) {
            place.thing("ball", BALLS[i], (i - 1.5f) * 1.15f, 0f, 0f);
        }
        place.look(14f, 0f, 0f, 12f, 0f, 0f, 0f);
        byte[] ours = picture("surface-balls");
        Pixmap p = new Pixmap(Gdx.files.absolute(assets + "/blender.png"));
        float points = HEIGHT / 2f / (float) Math.tan(Math.toRadians(7)) / 12f;
        for (int i = 0; i < 4; i++) {
            int cx = Math.round(WIDTH / 2f + (i - 1.5f) * 1.15f * points);
            int radius = (int) (points * 0.47f);
            double sum = 0;
            double[] signed = new double[3];
            int count = 0;
            for (int y = -radius; y <= radius; y++) {
                for (int x = -radius; x <= radius; x++) {
                    if (x * x + y * y <= radius * radius) {
                        int b = p.getPixel(cx + x, HEIGHT / 2 - 1 - y);
                        for (int c = 0; c < 3; c++) {
                            int d = at(ours, cx + x, HEIGHT / 2 + y, c) - (b >> 24 - 8 * c & 255);
                            sum += Math.abs(d);
                            signed[c] += d;
                        }
                        count++;
                    }
                }
            }
            float off = (float) (sum / count / 3);
            expect(lowPoly || off <= NEAR, String.format(Locale.ROOT, "%s as in Blender: %.1f of 255 off (%.1f %.1f"
                    + " %.1f)", BALLS[i], off, signed[0] / count, signed[1] / count, signed[2] / count));
        }
        p.dispose();
    }

    /** Criterion 3: a packed picture is like its source. */
    private void packed() {
        byte[][] p = new byte[2][];
        for (int kind = 0; kind < 2; kind++) {
            place.clear("env.sunny");
            place.thing("ball", kind == 0 ? "brick" : "plain_brick", -0.6f, 0f, 0f);
            place.thing("ball", kind == 0 ? "tread" : "plain_tread", 0.6f, 0f, 0f);
            place.look(14f, 0f, 0f, 9f, 0f, 0f, 0f);
            p[kind] = picture("surface-" + (kind == 0 ? "packed" : "plain"));
        }
        float off = off(p[0], p[1]);
        expect(off > 0.02f && off < 1.5f, String.format(Locale.ROOT, "packed pictures differ, but little: %.2f of 255",
                off));
    }

    /** Laid by place, a surface looks as with texture coordinates that say the same, on all six sides. */
    private void sides() {
        for (Object[] side : SIDES) {
            byte[][] p = new byte[2][];
            for (int kind = 0; kind < 2; kind++) {
                place.clear("env.sunny");
                place.thing((String) side[0], kind == 0 ? "by_uv" : "by_place", 0f, 0f, 0f);
                place.look(30f, (float) side[1] * 4f, (float) side[2] * 4f, (float) side[3] * 4f, 0f, 0f, 0f);
                p[kind] = picture("surface-" + side[0] + "-" + kind);
            }
            float off = off(p[0], p[1]);
            expect(off < 0.6f, String.format(Locale.ROOT, "laid by place on the %s: %.2f of 255 from by coordinates",
                    side[0], off));
        }
    }

    /** The second set comes through where the mask says so. */
    private void wear() {
        byte[][] p = new byte[5][];
        String[] names = {"paint", "worn_none", "worn_half", "worn_all", "rusty"};
        for (int i = 0; i < names.length; i++) {
            place.clear("env.sunny");
            place.thing("box", names[i], 0f, 0f, 0f);
            place.look(20f, 2.4f, 1.6f, 3f, 0f, 0f, 0f);
            p[i] = picture("surface-" + names[i]);
        }
        if (!lowPoly) {
            expect(off(p[0], p[1]) < 0.001f && off(p[3], p[4]) < 0.001f, "without wear it is the first set, all worn the"
                    + " second: " + off(p[0], p[1]) + ", " + off(p[3], p[4]));
            expect(off(p[2], p[0]) > 2f && off(p[2], p[4]) > 2f, "half worn it has both");
        } else {
            expect(off(p[0], p[2]) == 0f, "LOW_POLY draws the first set");
        }
    }

    private void small() {
        byte[][] p = new byte[2][];
        for (int i = 0; i < 2; i++) {
            place.clear("env.sunny");
            place.thing("ball", i == 0 ? "detailed" : "empty", 0f, 0f, 0f);
            place.look(14f, 0f, 0f, 5f, 0f, 0f, 0f);
            p[i] = picture("surface-" + (i == 0 ? "detailed" : "empty"));
        }
        expect(at(p[1], WIDTH / 2, HEIGHT / 2, 0) > 60, "without pictures it is plain and lit");
        double[] rough = new double[2];
        for (int i = 0; i < 2; i++) {
            for (int x = 500; x < 780; x++) {
                rough[i] += Math.abs(at(p[i], x, HEIGHT / 2, 1) - at(p[i], x + 1, HEIGHT / 2, 1));
            }
        }
        expect(lowPoly || rough[0] > rough[1] * 3, "small normals are seen from near: " + rough[0] + " to " + rough[1]);
    }

    /** Marks with a surface of their own are lit: a puddle mirrors the sky, a hole is dark. */
    private void decals() {
        byte[][] p = new byte[2][];
        for (int i = 0; i < 2; i++) {
            place.clear("env.sunny");
            place.thing("top", "by_place", 0f, 0f, 0f);
            if (i == 1) {
                var decals = game.context().renderer().decals();
                decals.spawn(DecalStyle.ofMaterial("material.puddle").setSize(1.6f), 0f, 0f, 0.1f, 0f, 1f, 0f, 0f);
                decals.spawn(DecalStyle.ofMaterial("material.bullet_hole").setSize(0.25f), -0.8f, 0f, 0.9f, 0f, 1f, 0f,
                        30f);
            }
            place.look(30f, 0f, 0.7f, 3.6f, 0f, 0f, 0f);
            p[i] = picture("surface-decals-" + i);
        }
        float changed = off(p[0], p[1]);
        expect(changed > 1f, "decals with a surface of their own are drawn: " + changed);
        expect(game.context().renderer().decals().count() == 2, "two of them");
        int[] water = mean(p[1]);
        int[] stone = mean(p[0]);
        expect(lowPoly || water[2] - water[0] > stone[2] - stone[0] + 25, "the puddle mirrors the blue sky: "
                + water[0] + " " + water[1] + " " + water[2] + ", the stones " + stone[0] + " " + stone[1] + " "
                + stone[2]);
    }

    private static int[] mean(byte[] p) {
        int[] out = new int[3];
        for (int c = 0; c < 3; c++) {
            for (int y = 340; y < 360; y++) {
                for (int x = 600; x < 680; x++) {
                    out[c] += at(p, x, y, c);
                }
            }
            out[c] /= 1600;
        }
        return out;
    }

    private byte[] picture(String name) {
        for (int i = 0; i < 4; i++) {
            game.render();
        }
        byte[] pixels = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, false);
        Pixmap p = new Pixmap(WIDTH, HEIGHT, Pixmap.Format.RGBA8888);
        for (int i = 3; i < pixels.length; i += 4) {
            pixels[i] = -1;
        }
        p.getPixels().put(pixels).rewind();
        PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/" + name + ".png", Files.FileType.Absolute), p, 6, true);
        p.dispose();
        return pixels;
    }

    private static int at(byte[] pixels, int x, int y, int channel) {
        return pixels[(y * WIDTH + x) * 4 + channel] & 255;
    }

    /** The mean difference of all numbers. */
    private static float off(byte[] a, byte[] b) {
        long sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += Math.abs((a[i] & 255) - (b[i] & 255));
        }
        return sum / (WIDTH * HEIGHT * 3f);
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
