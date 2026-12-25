package dev.ember3d.demo.shaders.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.PostEffects;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.render.ToneMap;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * Checks smooth edges, sparkle, depth of field and motion blur (F3-158): a fence before a bright sky, polished rods 30 m
 * away while walking, changing the samples while playing, a thing in the hand, and what reads the depth of the scene.
 * {@code gradlew :demos:demo-shaders:desktop:runLensChecks -Pout=folder} writes pictures too; {@code -Psize=2560x1440}
 * only measures the time, in the temple of {@link FogChecks}. Its assets are written by {@code make_lens.py}.
 */
public final class LensChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    private static final Vector3 SUN = new Vector3(-0.5f, -1f, 0.35f).nor();

    private final EmberGame game;
    private final Place place;
    private final String out;
    private final boolean timing;
    private int failed;

    private LensChecks(EmberGame game, Place place, String out, boolean timing) {
        this.game = game;
        this.place = place;
        this.out = out;
        this.timing = timing;
    }

    public static void main(String[] args) {
        boolean lowPoly = args[2].equals("LOW_POLY");
        boolean timing = !lowPoly && !args[2].isEmpty();
        String[] size = (timing ? args[2] : WIDTH + "x" + HEIGHT).split("x");
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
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
        LensChecks checks = new LensChecks(new EmberGame(config), place, args[1], timing);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "LENS CHECKS PASSED"
                : "LENS CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    /** What stands there changes from one check to the next. */
    private static final class Place extends Scene {

        private EngineContext context;
        private final IntArray made = new IntArray();
        private DirectionalLight sun;

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
        }

        /** Nothing is left, not even the ground. */
        private void clear() {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            context.renderer().postEffects().clear();
            context.renderer().setNearLayer(-1, 55f);
            Lighting l = context.renderer().lighting().reset();
            l.ambientIntensity = 0.8f;
            l.defaultSun = false;
            sun = null;
        }

        private void temple() {
            Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), "map.temple");
            context.renderer().environment().show(level.environment());
        }

        private void sun() {
            int e = entity(0f, 0f, 0f);
            world().get(e, Transform.class).rotation.setFromCross(Vector3.Z, SUN);
            sun = new DirectionalLight();
            sun.intensity = 2f;
            world().add(e, sun);
        }

        private int entity(float x, float y, float z) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            world().add(e, t);
            made.add(e);
            return e;
        }

        private Model model(String asset, float x, float y, float z, float w, float h, float d, String material) {
            int e = entity(x, y, z);
            world().get(e, Transform.class).scale.set(w, h, d);
            Model m = new Model(asset);
            m.material = material;
            world().add(e, m);
            return m;
        }

        /** Turns the sun, which was made last. */
        private void aim(Vector3 way) {
            world().get(made.peek(), Transform.class).rotation.setFromCross(Vector3.Z, way);
        }

        /** Turns what was made last. */
        private void turn(Vector3 axis, float degrees) {
            world().get(made.peek(), Transform.class).rotation.set(axis, degrees);
        }

        private Model box(float x, float y, float z, float w, float h, float d) {
            return model("model.box", x, y, z, w, h, d, null);
        }

        private void look(float x, float y, float z, float toX, float toY, float toZ, float fieldOfView) {
            PerspectiveCamera c = context.renderer().camera();
            c.fieldOfView = fieldOfView;
            c.near = 0.05f;
            c.far = 400f;
            c.position.set(x, y, z);
            c.direction.set(toX - x, toY - y, toZ - z).nor();
            c.up.set(Math.abs(c.direction.y) > 0.99f ? Vector3.Z : Vector3.Y);
            c.normalizeUp();
            c.update();
        }
    }

    @Override
    public void create() {
        Graphics real = Gdx.graphics;   // each frame is a sixtieth of a second, however long it takes
        Gdx.graphics = (Graphics) Proxy.newProxyInstance(Graphics.class.getClassLoader(), new Class<?>[] {
            Graphics.class}, (proxy, method, a) -> method.getName().equals("getDeltaTime")
                    ? (Object) (1f / 60f) : method.invoke(real, a));
        game.create();
    }

    @Override
    public void resize(int width, int height) {
        game.resize(width, height);
    }

    @Override
    public void render() {
        game.render();
        if (place.context == null) {
            return;
        }
        if (timing) {
            time();
        } else {
            fence();
            changing();
            if (place.context.renderer().qualityTier() == QualityTier.LOW_POLY) {
                Gdx.app.exit();   // it has no part in the rest
                return;
            }
            sparkle();
            hand();
            focus();
            depthReaders();
        }
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    private PostEffects effects() {
        return place.context.renderer().postEffects();
    }

    /** Samples, and smoothing of the finished picture. */
    private void edges(int samples, boolean fxaa) {
        GraphicsSettings g = place.context.renderer().graphics();
        g.samples = samples;
        g.fxaa = fxaa;
        g.motionBlur = true;
        place.context.renderer().setGraphicsLevel(place.context.renderer().graphicsLevel());
    }

    /** The brightness of green of each point, from below. */
    private float[] shot(String name) {
        byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, false);
        float[] bright = new float[WIDTH * HEIGHT];
        for (int i = 0; i < bright.length; i++) {
            bright[i] = b[i * 4 + 1] & 255;
        }
        if (name != null) {
            Pixmap p = new Pixmap(WIDTH, HEIGHT, Pixmap.Format.RGBA8888);
            p.getPixels().put(b).rewind();
            for (int i = 3; i < b.length; i += 4) {
                p.getPixels().put(i, (byte) 255);
            }
            PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/lens-" + name + ".png", Files.FileType.Absolute), p, 6,
                    true);
            p.dispose();
        }
        return bright;
    }

    private float[] picture(String name) {
        game.render();
        game.render();
        return shot(name);
    }

    /**
     * Criterion 1. Black bars that lean a little stand before a sky six times as bright as white. In each row the
     * brightness left over a bar says where the bar is; a smooth edge moves evenly from row to row, stairs do not.
     */
    private void fence() {
        place.clear();
        place.model("model.box", 0f, 0f, 20f, 60f, 40f, 1f, "material.bright");
        for (int i = 0; i < 9; i++) {
            Model bar = place.model("model.box", i * 0.5f - 2f, 0f, 5f, 0.05f, 6f, 0.05f, "material.black");
            bar.tint.set(0f, 0f, 0f, 1f);
            place.turn(Vector3.Z, 4f);
        }
        place.look(0f, 0f, 0f, 0f, 0f, 5f, 50f);
        float plain = stairs("fence-1", 1, false);
        float fxaa = stairs("fence-fxaa", 1, true);
        float two = stairs("fence-2", 2, false);
        float four = stairs("fence-4", 4, false);
        float both = stairs("fence-4-fxaa", 4, true);
        System.out.printf(Locale.ROOT, "      stairs in pixels: 1 sample %.3f, only fxaa %.3f, 2 samples %.3f, 4 samples "
                + "%.3f, with fxaa %.3f%n", plain, fxaa, two, four, both);
        expect(plain > 0.2f && four < 0.15f && four < plain * 0.5f, "four samples must smooth the bars of a fence");
        expect(fxaa < plain * 0.7f && both < plain * 0.5f, "and ember.fxaa must without them, and not undo them");
        expect(expectNoRim, "no bar may have a rim, neither darker than the bar nor brighter than the sky");
    }

    private float stairs(String name, int samples, boolean fxaa) {
        edges(samples, fxaa);
        float[] p = picture(name);
        float bar = p[HEIGHT / 2 * WIDTH + WIDTH / 2];
        float sky = p[HEIGHT / 2 * WIDTH + (int) (WIDTH * 0.5f + 40f)];
        double error = 0;
        int count = 0;
        // the middle bar, within 40 points of the middle of the picture in 300 rows
        double sx = 0;
        double sy = 0;
        double sxx = 0;
        double sxy = 0;
        int rows = 300;
        double[] at = new double[rows];
        for (int r = 0; r < rows; r++) {
            int y = HEIGHT / 2 - rows / 2 + r;
            double dark = 0;
            double sum = 0;
            for (int x = WIDTH / 2 - 40; x < WIDTH / 2 + 40; x++) {
                double d = sky - p[y * WIDTH + x];
                expectNoRim &= d >= -3 && p[y * WIDTH + x] >= bar - 3;
                dark += d;
                sum += d * x;
            }
            at[r] = sum / dark;
            sx += r;
            sy += at[r];
            sxx += (double) r * r;
            sxy += r * at[r];
        }
        double slope = (rows * sxy - sx * sy) / (rows * sxx - sx * sx);
        double start = (sy - slope * sx) / rows;
        for (int r = 0; r < rows; r++) {
            error += Math.pow(at[r] - start - slope * r, 2);
            count++;
        }
        return (float) Math.sqrt(error / count);
    }

    private boolean expectNoRim = true;

    /**
     * Criterion 2: the light of a polished rod 30 m away, three pixels thick, must stay the same while the camera walks
     * past. A highlight narrower than a pixel is met by some pictures and missed by others, which is what sparkles.
     */
    private void sparkle() {
        place.clear();
        place.sun();
        place.aim(new Vector3(-0.6f, 0f, 0.8f));   // from the side at eye height: upright rods show it
        for (int i = 0; i < 61; i++) {
            place.model("model.rod", (i - 30) * 0.25f, -1f, 30f, 0.06f, 3f, 0.06f, null);
        }
        place.context.renderer().lighting().ambientIntensity = 0.02f;   // only the sun shines in them
        place.sun.intensity = 0.5f;
        int frames = 90;
        int rods = 21;
        float[] flicker = new float[2];
        for (int kind = 0; kind < 2; kind++) {
            edges(kind == 0 ? 1 : 4, false);
            float[][] light = new float[rods][frames];
            for (int f = 0; f < frames; f++) {
                float x = f * 0.004f;   // a fifth of a pixel
                place.look(x, 0.4f, 0f, x, 0.4f, 30f, 25f);
                game.render();
                float[] now = shot(f == 30 ? "rods-" + (kind == 0 ? 1 : 4) : null);
                float scale = HEIGHT / 2f / (float) Math.tan(Math.toRadians(12.5)) / 30f;
                for (int r = 0; r < rods; r++) {
                    int middle = Math.round(WIDTH / 2f - ((r - rods / 2) * 0.25f - x) * scale);
                    for (int i = middle - 6; i <= middle + 6; i++) {
                        light[r][f] += (float) Math.pow(now[HEIGHT / 2 * WIDTH + i] / 255f, 2.2);
                    }
                }
            }
            for (float[] one : light) {
                double mean = Arrays.stream(toDoubles(one)).average().orElse(0);
                double spread = Arrays.stream(toDoubles(one)).map(v -> (v - mean) * (v - mean)).average().orElse(0);
                flicker[kind] += (float) (Math.sqrt(spread) / mean) / rods;
            }
        }
        expect(flicker[1] < 0.1f, String.format(Locale.ROOT, "metal far away must not sparkle: a rod's light is %.3f off "
                + "its mean, %.3f with one sample", flicker[1], flicker[0]));
    }

    private static double[] toDoubles(float[] values) {
        double[] d = new double[values.length];
        for (int i = 0; i < d.length; i++) {
            d[i] = values[i];
        }
        return d;
    }

    /** Criterion 3: no restart, no errors, and as many frame buffers after as before. */
    private void changing() {
        place.clear();
        place.sun();
        place.box(0f, 0f, 5f, 2f, 2f, 2f);
        place.look(0f, 1f, 0f, 0f, 0f, 5f, 50f);
        while (Gdx.gl.glGetError() != 0) {
            continue;
        }
        edges(4, true);
        float[] first = picture(null);
        int before = buffers();
        int errors = 0;
        for (int i = 0; i < 24; i++) {
            edges(1 << i % 3, i % 2 == 0);
            game.render();
            errors += Gdx.gl.glGetError() != 0 ? 1 : 0;
            game.render();
        }
        edges(4, true);
        for (int i = 0; i < 130; i++) {   // until what is idle has gone
            game.render();
        }
        float[] last = picture(null);
        float most = 0f;
        for (int i = 0; i < last.length; i++) {
            most = Math.max(most, Math.abs(last[i] - first[i]));
        }
        int after = buffers();
        expect(errors == 0 && most <= 1f && after <= before, "the samples can change while playing: " + errors
                + " errors, " + most + " of 255 off after, frame buffers " + before + " before and " + after + " after");
    }

    private static int buffers() {
        int n = 0;
        for (int i = 1; i < 5000; i++) {
            n += Gdx.gl.glIsFramebuffer(i) ? 1 : 0;
        }
        return n;
    }

    /** Stripes on a wall, so that blur shows. */
    private void stripes(float z) {
        for (int i = 0; i < 40; i++) {
            Model m = place.box((i - 20) * 0.02f * z, 0f, z, 0.01f * z, 3f, 0.1f);
            m.tint.set(0.2f, 0.2f, 0.2f, 1f);
        }
        place.box(0f, 0f, z + 0.2f, z, 3f, 0.1f);
    }

    /** How strongly the picture changes from point to point in a part of a row; blur makes it less. */
    private static float detail(float[] p, int fromX, int toX, int y) {
        float sum = 0f;
        for (int x = fromX; x < toX; x++) {
            sum += Math.abs(p[y * WIDTH + x + 1] - p[y * WIDTH + x]);
        }
        return sum / (toX - fromX);
    }

    /** Criterion 4: what is in the hand stays sharp while the camera turns; the world does not. */
    private void hand() {
        place.clear();
        place.sun();
        edges(4, false);
        stripes(6f);
        float[][] p = new float[2][];
        for (int kind = 0; kind < 2; kind++) {
            effects().clear();
            if (kind == 1) {
                effects().add("ember.motion").set("strength", 1f);
            }
            float turn = 0f;
            for (int f = 0; f < 5; f++) {
                turn = f * 0.03f;
                place.look(0f, 0f, 0f, (float) Math.sin(turn), 0f, (float) Math.cos(turn), 50f);
                if (kind == 0 && f == 0) {
                    place.context.renderer().setNearLayer(3, 50f);
                    for (int i = 0; i < 6; i++) {
                        Model m = place.box(0.1f - i * 0.03f, -0.1f, 0.6f, 0.015f, 0.1f, 0.1f);
                        m.layer = 3;
                    }
                }
                game.render();
            }
            p[kind] = shot(kind == 0 ? "hand-still" : "hand-motion");
        }
        float most = 0f;
        int points = 0;
        for (int y = 130; y < HEIGHT / 2; y++) {
            for (int x = 1; x < WIDTH - 1; x++) {
                boolean near = nearLayer(x, y);
                if (near) {
                    points++;
                    most = Math.max(most, Math.abs(p[0][y * WIDTH + x] - p[1][y * WIDTH + x]));
                }
            }
        }
        float still = detail(p[0], 200, 1000, HEIGHT * 3 / 4);
        float moved = detail(p[1], 200, 1000, HEIGHT * 3 / 4);
        expect(points > 2000 && most <= 1f, "what is in the hand must stay sharp: " + most + " of 255 off in " + points
                + " points");
        expect(moved < still * 0.7f, String.format(Locale.ROOT, "and the world must blur when the camera turns: %.2f, "
                + "still %.2f", moved, still));
        place.look(0f, 0f, 0f, 0f, 0f, 1f, 50f);
        float[] a = picture(null);
        effects().clear();
        float[] b = picture(null);
        float off = 0f;
        for (int i = 0; i < a.length; i++) {
            off = Math.max(off, Math.abs(a[i] - b[i]));
        }
        expect(off <= 1f, "a camera that stands still must blur nothing: " + off + " of 255 off");
    }

    /** Whether a point is well inside one of the bars in the hand, seen from the last place of the camera. */
    private boolean nearLayer(int x, int y) {
        PerspectiveCamera c = place.context.renderer().camera();
        com.badlogic.gdx.math.collision.Ray ray = c.getPickRay(x + 0.5f, HEIGHT - 1 - y + 0.5f, 0f, 0f, WIDTH, HEIGHT);
        float t = (0.55f - ray.origin.z) / ray.direction.z;
        float wx = ray.origin.x + ray.direction.x * t;
        float wy = ray.origin.y + ray.direction.y * t;
        for (int i = 0; i < 6; i++) {
            if (Math.abs(wx - 0.1f + i * 0.03f) < 0.006f && Math.abs(wy + 0.1f) < 0.045f) {
                return true;
            }
        }
        return false;
    }

    /** Sharp where the lens is set to, blurred before and behind. */
    private void focus() {
        float[] sharp = new float[3];
        float[] blurred = new float[3];
        float[] distances = {1.5f, 6f, 40f};
        for (int i = 0; i < 3; i++) {
            place.clear();
            place.sun();
            edges(4, false);
            stripes(distances[i]);
            place.look(0f, 0f, 0f, 0f, 0f, 1f, 50f);
            sharp[i] = detail(picture(null), 340, 940, HEIGHT / 2);
            PostEffect e = effects().add("ember.focus");
            e.set("distance", 6f).set("range", 2f).set("blur", 1f);
            blurred[i] = detail(picture("focus-" + i), 340, 940, HEIGHT / 2);
        }
        expect(blurred[0] < sharp[0] * 0.8f && Math.abs(blurred[1] - sharp[1]) < 0.05f && blurred[2] < sharp[2] * 0.8f,
                String.format(Locale.ROOT, "sharp at 6 m, blurred at 1.5 and 40: %.2f of %.2f, %.2f of %.2f, %.2f of %.2f",
                        blurred[1], sharp[1], blurred[0], sharp[0], blurred[2], sharp[2]));

        place.clear();
        place.sun();
        stripes(40f);
        for (int i = 0; i < 4; i++) {
            place.box(i * 1.2f - 1.8f, -0.8f, i * i * 1.5f + 1.5f, 0.5f, 1f, 0.5f);
        }
        place.box(0f, -2f, 20f, 60f, 1f, 60f);
        place.look(0f, 0.4f, -1f, 0f, -0.1f, 6f, 50f);
        effects().add("ember.focus").set("distance", 5f).set("range", 1f).set("blur", 1.5f);
        picture("focus");
    }

    /** Criterion 5: water, a see-through window and soft particles look the same but for edges. */
    private void depthReaders() {
        place.clear();
        place.sun();
        place.box(0f, -1.5f, 8f, 30f, 1f, 30f);
        for (int i = 0; i < 6; i++) {
            place.box(i * 1.5f - 4f, -0.6f, 7f + i % 2, 0.6f, 1.2f, 0.6f);
        }
        place.model("model.box", 0f, -0.75f, 8f, 20f, 0.5f, 10f, "material.water");
        place.model("model.box", 1.5f, 1f, 3.5f, 2f, 2f, 0.1f, "material.wall");
        place.look(0f, 1.4f, 0f, 0f, 0f, 8f, 55f);
        SeeThroughWindow window = place.context.renderer().seeThrough();
        window.setEnabled(true);
        window.setFocus(3f, 0.6f, 8f);
        ParticleEffect fog = new ParticleEffect();
        fog.additive = false;
        fog.count = 1;
        fog.minLifetime = fog.maxLifetime = 1000f;
        fog.minSpeed = fog.maxSpeed = 0f;
        fog.startSize = fog.endSize = 2f;
        fog.endColor.set(1f, 1f, 1f, 1f);
        fog.randomRotation = false;
        place.context.particles().burst(fog, -3f, -0.7f, 6f, 0f, 1f, 0f);
        float[][] p = new float[2][];
        for (int kind = 0; kind < 2; kind++) {
            edges(kind == 0 ? 1 : 4, false);
            for (int i = 0; i < 4; i++) {
                game.render();
            }
            p[kind] = shot("depth-" + (kind == 0 ? 1 : 4));
        }
        int off = 0;
        float mean = 0f;
        for (int i = 0; i < p[0].length; i++) {
            float d = Math.abs(p[0][i] - p[1][i]);
            mean += d / p[0].length;
            off += d > 12f ? 1 : 0;
        }
        place.context.particles().clear();
        window.setEnabled(false);
        expect(off < 12_000 && mean < 1f, String.format(Locale.ROOT, "water, window and particles must look alike with 1 "
                + "and 4 samples: %.2f of 255 on the mean, %d points more than 12", mean, off));
    }

    /** What each part costs in the temple. */
    private void time() {
        place.temple();
        IntBuffer query = BufferUtils.newIntBuffer(1);
        IntBuffer answer = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, query);
        String[] names = {"1 sample", "2 samples", "4 samples", "1 sample, fxaa", "1 sample, focus", "1 sample, motion"};
        for (int round = 0; round < names.length * 3; round++) {
            int kind = round % names.length;
            effects().clear();
            edges(kind == 1 ? 2 : kind == 2 ? 4 : 1, kind == 3);
            if (kind == 4) {
                effects().add("ember.focus").set("distance", 6f);
            } else if (kind == 5) {
                effects().add("ember.motion").set("strength", 1f);
            }
            double[] card = new double[200];
            for (int f = -30; f < 200; f++) {
                float z = Math.max(0, f) * 0.05f;
                place.look(-1.4f, 1.6f, 17f - z, 0.5f, 3.4f, -10f, 58f);
                Gdx.gl30.glBeginQuery(TIME_ELAPSED, query.get(0));
                game.render();
                Gdx.gl30.glEndQuery(TIME_ELAPSED);
                Gdx.gl30.glGetQueryObjectuiv(query.get(0), RESULT, answer);
                if (f >= 0) {
                    card[f] = (answer.get(0) & 0xffffffffL) / 1e6;
                }
            }
            Arrays.sort(card);
            System.out.printf(Locale.ROOT, "%-17s: graphics card %.2f ms median, %.2f ms 99%%%n", names[kind], card[100],
                    card[197]);
        }
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
