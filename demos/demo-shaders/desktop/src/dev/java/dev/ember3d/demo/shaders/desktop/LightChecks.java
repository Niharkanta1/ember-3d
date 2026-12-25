package dev.ember3d.demo.shaders.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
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
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.SpotLight;
import dev.ember3d.render.ToneMap;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Checks many lamps at once on the semirealistic tier (F3-156): a floor of one mesh under sixty lamps against what
 * Java works out for its points while the camera walks, lamps that come and go, and transparent things. {@code gradlew
 * :demos:demo-shaders:desktop:runLightChecks -Pout=folder} writes pictures too, among them {@code lights-shaders.png}
 * for a comparison between two versions of the renderer; {@code -Psize=2560x1440} only measures the time. Its assets
 * are written by {@code make_lights.py}.
 */
public final class LightChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;

    private final EmberGame game;
    private final Hall hall;
    private final String out;
    private final boolean timing;
    private int failed;

    private LightChecks(EmberGame game, Hall hall, String out, boolean timing) {
        this.game = game;
        this.hall = hall;
        this.out = out;
        this.timing = timing;
    }

    public static void main(String[] args) {
        boolean timing = args.length > 2 && !args[2].isEmpty();
        String[] size = (timing ? args[2] : WIDTH + "x" + HEIGHT).split("x");
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
        window.setDecorated(false);
        window.setInitialVisible(false);
        window.useVsync(false);
        EngineConfig config = new EngineConfig();
        config.devMode = true;
        config.debugOverlayVisibleAtStart = false;
        config.qualityTier = QualityTier.SEMIREALISTIC;
        config.assetsDir = args[0];
        Hall hall = new Hall();
        config.firstScene = () -> hall;
        DesktopGraphics.configure(window, config);
        LightChecks checks = new LightChecks(new EmberGame(config), hall, args[1], timing);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "LIGHT CHECKS PASSED" : "LIGHT CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    /** A lamp as Java sees it, for working out its light. */
    private record Lamp(Vector3 at, Vector3 way, Color color, float intensity, float range, float outer, float inner) {
    }

    /** What stands there changes from one check to the next. */
    private static final class Hall extends Scene {

        private EngineContext context;
        private final IntArray made = new IntArray();
        private final List<Lamp> lamps = new ArrayList<>();

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
            context.renderer().graphics().samples = 1;   // points are compared one by one; LensChecks has the rest
            context.renderer().graphics().fxaa = false;
            context.renderer().setGraphicsLevel(context.renderer().graphicsLevel());
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            clear();
        }

        private void clear() {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
            lamps.clear();
            Lighting l = context.renderer().lighting().reset();
            l.ambientIntensity = 0f;
            l.defaultSun = false;
        }

        private int entity(float x, float y, float z) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            world().add(e, t);
            made.add(e);
            return e;
        }

        private int thing(String asset, String material, Vector3 at, float w, float h, float d) {
            int e = entity(at.x, at.y, at.z);
            world().get(e, Transform.class).scale.set(w, h, d);
            Model m = new Model(asset);
            m.material = material;
            world().add(e, m);
            return e;
        }

        private int point(Vector3 at, Color color, float intensity, float range) {
            int e = entity(at.x, at.y, at.z);
            PointLight p = new PointLight();
            p.color.set(color);
            p.intensity = intensity;
            p.range = range;
            world().add(e, p);
            lamps.add(new Lamp(new Vector3(at), null, new Color(color), intensity, range, 0f, 0f));
            return e;
        }

        private int spot(Vector3 at, Vector3 way, Color color, float intensity, float range, float outer, float inner) {
            int e = entity(at.x, at.y, at.z);
            Vector3 w = new Vector3(way).nor();
            world().get(e, Transform.class).rotation.setFromCross(Vector3.Z, w);
            SpotLight s = new SpotLight();
            s.color.set(color);
            s.intensity = intensity;
            s.range = range;
            s.outerAngle = outer;
            s.innerAngle = inner;
            world().add(e, s);
            lamps.add(new Lamp(new Vector3(at), w, new Color(color), intensity, range, outer, inner));
            return e;
        }

        /** Rows of lamps of all colours, every fifth a spot light. */
        private void lamps(int count) {
            Color color = new Color();
            for (int i = 0; i < count; i++) {
                Vector3 at = new Vector3((i % 6 - 2.5f) * 4f, 2f + i % 3 * 0.7f, i / 6 * 4f + 2f);
                color.set(1f, 1f, 1f, 1f).fromHsv(i * 47f % 360f, 0.5f, 1f);
                if (i % 5 == 4) {
                    spot(at, new Vector3(0.4f, -1f, 0.3f), color, 12f, 8f, 40f, 25f);
                } else {
                    point(at, color, 4f, 3.5f + i % 4);
                }
            }
        }

        private void remove(int entity) {
            made.removeValue(entity);
            world().destroy(entity);
        }

        private void look(Vector3 from, Vector3 to) {
            PerspectiveCamera c = context.renderer().camera();
            c.fieldOfView = 67f;
            c.near = 0.05f;
            c.far = 200f;
            c.position.set(from);
            c.direction.set(to).sub(from).nor();
            c.up.set(Vector3.Y);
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
        if (hall.context == null) {
            return;
        }
        if (timing) {
            time();
        } else {
            shaders();
            floor();
            changes();
            glass();
        }
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    /** Criterion 3: every kind of shader under four point and four spot lights that reach everything. */
    private void shaders() {
        hall.clear();
        hall.thing("model.box", "material.pbr", new Vector3(0f, -0.5f, 0f), 14f, 1f, 10f);
        String[] kinds = {"pbr", "toon", "matt", "glass"};
        for (int i = 0; i < kinds.length; i++) {
            float x = (i - 1.5f) * 2f;
            hall.thing("model.ball", "material." + kinds[i], new Vector3(x, 0.8f, 0f), 1.5f, 1.5f, 1.5f);
            hall.thing("model.box", "material." + kinds[i], new Vector3(x, 0.5f, -2.2f), 1f, 1f, 1f);
        }
        Color[] colors = {Color.WHITE, Color.ORANGE, Color.SKY, Color.PINK};
        for (int i = 0; i < 4; i++) {
            hall.point(new Vector3((i - 1.5f) * 2.5f, 2.5f, 2f - i % 2 * 3f), colors[i], 5f, 60f);
            hall.spot(new Vector3((i - 1.5f) * 2.5f, 4f, 3f), new Vector3((1.5f - i) * 0.3f, -1f, -0.8f), colors[3 - i],
                    20f, 60f, 35f, 20f);
        }
        hall.look(new Vector3(0f, 3.5f, 6.5f), new Vector3(0f, 0.4f, 0f));
        game.render();
        game.render();
        float[] p = shot("shaders");
        float most = 0f;
        for (float v : p) {
            most = Math.max(most, v);
        }
        expect(most > 60f, "the things under eight lamps must be lit: " + most + " of 255");
    }

    /** Criteria 1 and 2: every tenth point of a floor of one mesh, while the camera walks and turns under the lamps. */
    private void floor() {
        hall.clear();
        hall.thing("model.box", "material.matt", new Vector3(0f, -0.5f, 20f), 40f, 1f, 50f);
        hall.lamps(60);
        float most = 0f;
        double sum = 0.0;
        long count = 0;
        Vector3 at = new Vector3();
        float[] want = new float[3];
        for (int f = 0; f < 90; f++) {
            Vector3 eye = new Vector3((float) Math.sin(f * 0.05f) * 5f, 1.7f + f % 30 * 0.05f, f * 0.3f - 3f);
            hall.look(eye, new Vector3(eye).add((float) Math.sin(f * 0.07f) * 3f, -1.2f, 4f));
            game.render();
            byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, false);
            for (int y = f % 10; y < HEIGHT; y += 10) {
                for (int x = f * 3 % 10; x < WIDTH; x += 10) {
                    if (!ground(x, y, at) || Math.abs(at.x) > 19.5f || at.z < -4.5f || at.z > 44.5f) {
                        continue;
                    }
                    light(at, want);
                    for (int c = 0; c < 3; c++) {
                        float off = Math.abs((b[(y * WIDTH + x) * 4 + c] & 255) - want[c]);
                        most = Math.max(most, off);
                        sum += off;
                        count++;
                    }
                }
            }
            if (f == 20) {
                shot("floor");
            }
        }
        expect(count > 500_000 && most <= 2.5f, String.format(Locale.ROOT, "a floor of one mesh must have the light of "
                + "all 60 lamps in every point: %.1f of 255 off at most, %.2f on the mean of %d values", most,
                sum / count, count));
    }

    /** What the engine documents: intensity / (1 + d²), gone at the range, and the cone's soft edge. */
    private void light(Vector3 at, float[] want) {
        Arrays.fill(want, 0f);
        for (Lamp l : hall.lamps) {
            float d2 = l.at.dst2(at);
            float d = (float) Math.sqrt(d2);
            float x = d / l.range;
            if (x >= 1f) {
                continue;
            }
            float end = 1f - x * x * x * x * x * x * x * x;
            float part = l.intensity * end * end * (l.at.y - at.y) / d / (1f + d2) / (float) Math.PI;
            if (l.way != null) {
                float cos = ((at.x - l.at.x) * l.way.x + (at.y - l.at.y) * l.way.y + (at.z - l.at.z) * l.way.z) / d;
                double outer = Math.cos(Math.toRadians(l.outer));
                float a = (float) ((cos - outer) / (Math.cos(Math.toRadians(l.inner)) - outer));
                a = Math.max(0f, Math.min(1f, a));
                part *= a * a;
            }
            want[0] += l.color.r * part;
            want[1] += l.color.g * part;
            want[2] += l.color.b * part;
        }
        for (int c = 0; c < 3; c++) {
            want[c] = 255f * (float) Math.pow(Math.min(1f, want[c]), 1.0 / 2.2);
        }
    }

    /** The point of the ground behind a pixel. */
    private boolean ground(int x, int y, Vector3 at) {
        PerspectiveCamera c = hall.context.renderer().camera();
        float tan = (float) Math.tan(Math.toRadians(c.fieldOfView * 0.5f));
        Vector3 right = new Vector3(c.direction).crs(c.up).nor();
        at.set(c.direction).mulAdd(right, tan * WIDTH / HEIGHT * ((x + 0.5f) / WIDTH * 2f - 1f)).mulAdd(c.up,
                tan * ((y + 0.5f) / HEIGHT * 2f - 1f));
        if (at.y > -1e-3f) {
            return false;
        }
        at.scl(-c.position.y / at.y).add(c.position);
        return true;
    }

    /** Criterion 4, and more lamps than there is room for. */
    private void changes() {
        hall.clear();
        hall.thing("model.box", "material.matt", new Vector3(0f, -0.5f, 20f), 40f, 1f, 50f);
        hall.thing("model.ball", "material.pbr", new Vector3(0f, 1f, 6f), 1f, 1f, 1f);
        hall.look(new Vector3(0f, 8f, -6f), new Vector3(0f, 0f, 12f));
        game.render();
        game.render();
        int before = hall.context.renderer().shaderVariants();
        float[] none = shot(null);
        hall.lamps(400);
        int first = hall.made.get(2);
        game.render();
        float[] all = shot("many");
        for (int i = 0; i < 100; i++) {
            hall.remove(hall.made.get(hall.made.size - 1 - i % 3));
            game.render();
        }
        hall.remove(first);
        game.render();
        expect(hall.context.renderer().shaderVariants() == before, "lamps that come and go must compile no shader: "
                + before + " and " + hall.context.renderer().shaderVariants());
        int lit = 0;
        for (int i = 0; i < all.length; i++) {
            lit += all[i] > none[i] + 20f ? 1 : 0;
        }
        expect(lit > all.length / 4, "400 lamps must light the floor: " + lit + " of " + all.length + " points");
    }

    /** Criterion 5: a pane before a black wall has the light of the lamp beside it. */
    private void glass() {
        hall.clear();
        hall.thing("model.box", "material.glass", new Vector3(0f, 1f, 0f), 2f, 2f, 0.1f);
        for (int i = 0; i < 20; i++) {
            hall.point(new Vector3((i - 9.5f) * 0.1f, 1f, 2f), Color.WHITE, 1f, 8f);
        }
        hall.look(new Vector3(0f, 1f, 3f), new Vector3(0f, 1f, 0f));
        game.render();
        game.render();
        float[] p = shot("glass");
        double sum = 0.0;
        for (Lamp l : hall.lamps) {
            float d2 = l.at.dst2(0f, 1f, 0.05f);
            sum += l.intensity * 1.95 / Math.sqrt(d2) / (1f + d2) / Math.PI;
        }
        // the pane is as white as its light, and half of it covers the black behind, by the screen's brightness
        float got = p[HEIGHT / 2 * WIDTH + WIDTH / 2];
        float want = 255f * 0.5f * (float) Math.pow(sum, 1.0 / 2.2);
        expect(Math.abs(got - want) <= 3f, String.format(Locale.ROOT,
                "a pane must have the light of 20 lamps: %.0f, worked out %.0f", got, want));
    }

    /** The brightness of green, from below. */
    private float[] shot(String name) {
        byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, false);
        float[] bright = new float[WIDTH * HEIGHT];
        for (int i = 0; i < bright.length; i++) {
            bright[i] = b[i * 4 + 1] & 255;
        }
        if (name != null) {
            Pixmap p = new Pixmap(WIDTH, HEIGHT, Pixmap.Format.RGBA8888);
            for (int i = 3; i < b.length; i += 4) {
                b[i] = (byte) 255;
            }
            p.getPixels().put(b).rewind();
            FileHandle file = Gdx.files.getFileHandle(out + "/lights-" + name + ".png", Files.FileType.Absolute);
            PixmapIO.writePNG(file, p, 6, true);
            p.dispose();
        }
        return bright;
    }

    /** A hall with 8, 60 and 256 lamps in view, in turn. */
    private void time() {
        IntBuffer query = BufferUtils.newIntBuffer(1);
        IntBuffer answer = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, query);
        int[] counts = {0, 8, 60, 256};
        for (int round = 0; round < 8; round++) {
            int lamps = counts[round % 4];
            hall.clear();
            hall.thing("model.box", "material.pbr", new Vector3(0f, -0.5f, 40f), 60f, 1f, 200f);
            for (int i = 0; i < 100; i++) {
                hall.thing("model.ball", "material.pbr", new Vector3((i % 10 - 4.5f) * 2.4f, 0.7f, 2f + i / 10 * 4f),
                        1.2f, 1.2f, 1.2f);
            }
            for (int i = 0; i < lamps; i++) {   // all of them in the forty metres before the camera
                Vector3 at = new Vector3((i % 8 - 3.5f) * 3f, 2f + i % 3, (i / 8 + 0.5f) * 40f * 8f / lamps);
                Color color = new Color(1f, 1f, 1f, 1f).fromHsv(i * 47f % 360f, 0.5f, 1f);
                if (i % 5 == 4) {
                    hall.spot(at, new Vector3(0.4f, -1f, 0.3f), color, 12f, 8f, 40f, 25f);
                } else {
                    hall.point(at, color, 4f, 7f);
                }
            }
            double[] card = new double[300];
            double[] processor = new double[300];
            for (int f = -30; f < 300; f++) {
                hall.look(new Vector3(0f, 4f, -6f + Math.max(0, f) * 0.01f), new Vector3(0f, 0f, 14f));
                Gdx.gl30.glBeginQuery(TIME_ELAPSED, query.get(0));
                long start = System.nanoTime();
                game.render();
                long end = System.nanoTime();
                Gdx.gl30.glEndQuery(TIME_ELAPSED);
                Gdx.gl30.glGetQueryObjectuiv(query.get(0), RESULT, answer);
                if (f >= 0) {
                    card[f] = (answer.get(0) & 0xffffffffL) / 1e6;
                    processor[f] = (end - start) / 1e6;
                }
            }
            Arrays.sort(card);
            Arrays.sort(processor);
            System.out.printf(Locale.ROOT, "%3d lamps, %3d at most in a block: graphics card %.2f ms median, %.2f ms 99%%; processor %.2f ms "
                    + "median, %.2f ms 99%%%n", lamps,
                    hall.context.renderer().mostLampsLastFrame(), card[150], card[297], processor[150], processor[297]);
        }
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
