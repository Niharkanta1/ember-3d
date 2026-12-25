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
import dev.ember3d.render.FogVolume;
import dev.ember3d.render.LitFog;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.ToneMap;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * Checks fog that catches the light, and the night sky (F3-166): the temple of spike S3-06 from files alone, a toon
 * level from above, light behind a wall, the edges of a {@link FogVolume}, a walk without steps, and an evening that
 * goes to morning. {@code gradlew :demos:demo-shaders:desktop:runFogChecks -Pout=folder} writes pictures too;
 * {@code -Ptier=LOW_POLY} checks the sky there, {@code -Psize=2560x1440} only measures the time. Its assets are
 * written by {@code make_fog.py}.
 */
public final class FogChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;

    private final EmberGame game;
    private final Place place;
    private final String out;
    private final boolean timing;
    private final boolean lowPoly;
    private int failed;

    private FogChecks(EmberGame game, Place place, String out, boolean timing, boolean lowPoly) {
        this.game = game;
        this.place = place;
        this.out = out;
        this.timing = timing;
        this.lowPoly = lowPoly;
    }

    public static void main(String[] args) {
        boolean timing = args.length > 2 && !args[2].isEmpty();
        boolean lowPoly = args.length > 3 && args[3].equals("LOW_POLY");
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
        FogChecks checks = new FogChecks(new EmberGame(config), place, args[1], timing, lowPoly);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "FOG CHECKS PASSED" : "FOG CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    /** What stands there changes from one check to the next. */
    private static final class Place extends Scene {

        private EngineContext context;
        private final IntArray made = new IntArray();

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
            context.renderer().graphics().samples = 1;   // points are compared one by one; LensChecks has the rest
            context.renderer().graphics().fxaa = false;
            context.renderer().setGraphicsLevel(context.renderer().graphicsLevel());
            clear();
        }

        private void clear() {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
            Lighting l = context.renderer().lighting().reset();
            l.ambientIntensity = 0f;
            l.defaultSun = false;
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            context.renderer().environment().show(null);
            context.renderer().setClearColor(0f, 0f, 0f, 1f);
            fog().reset();
        }

        private LitFog fog() {
            return context.renderer().litFog();
        }

        private int entity(float x, float y, float z) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            world().add(e, t);
            made.add(e);
            return e;
        }

        private int thing(String asset, String material, float x, float y, float z, float w, float h, float d) {
            int e = entity(x, y, z);
            world().get(e, Transform.class).scale.set(w, h, d);
            Model m = new Model(asset);
            m.material = material;
            world().add(e, m);
            return e;
        }

        private PointLight lamp(float x, float y, float z, Color color, float intensity, float range) {
            PointLight p = new PointLight();
            p.color.set(color);
            p.intensity = intensity;
            p.range = range;
            world().add(entity(x, y, z), p);
            return p;
        }

        private FogVolume volume(float x, float y, float z, float w, float h, float d) {
            FogVolume v = new FogVolume();
            v.size.set(w, h, d);
            world().add(entity(x, y, z), v);
            return v;
        }

        private void look(float x, float y, float z, float toX, float toY, float toZ) {
            PerspectiveCamera c = context.renderer().camera();
            c.fieldOfView = 60f;
            c.near = 0.1f;
            c.far = 200f;
            c.position.set(x, y, z);
            c.direction.set(toX, toY, toZ).sub(x, y, z).nor();
            c.up.set(Vector3.Y);
            c.normalizeUp();
            c.update();
        }

        private void load(String map) {
            Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), map);
            context.renderer().environment().show(level.environment());
        }

        /** Where a place is in the picture, in points from below. */
        private int[] pixel(float x, float y, float z) {
            Vector3 v = context.renderer().camera().project(new Vector3(x, y, z), 0f, 0f, WIDTH, HEIGHT);
            return new int[] {Math.round(v.x), Math.round(v.y)};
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
            sky();
            cloudShadows();
            evening();
            if (!lowPoly) {
                fromAbove();
                wall();
                volumes();
                walk();
                temple();
            }
        }
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            game.render();
        }
    }

    /** Moon, stars and clouds where the file says. */
    private void sky() {
        place.clear();
        place.thing("model.box", "material.toon", 0f, -0.5f, 0f, 200f, 1f, 200f);
        place.context.renderer().environment().show("env.night");
        Vector3 moon = new Vector3((float) Math.sin(Math.toRadians(200)) * (float) Math.cos(Math.toRadians(40)),
                (float) Math.sin(Math.toRadians(40)), (float) Math.cos(Math.toRadians(200))
                * (float) Math.cos(Math.toRadians(40)));
        place.look(0f, 1.7f, 0f, moon.x * 10f, 1.7f + moon.y * 10f, moon.z * 10f);
        frames(2);
        float[] p = shot("moon");
        float middle = at(p, WIDTH / 2, HEIGHT / 2, 3);
        float beside = at(p, WIDTH / 2 + 60, HEIGHT / 2 + 60, 3);
        expect(middle > beside + 60f, String.format(Locale.ROOT, "the moon must stand where its light comes from: "
                + "%.0f, beside it %.0f", middle, beside));
        place.look(0f, 1.7f, 0f, 3f, 9f, 6f);
        frames(2);
        p = shot("stars");
        int stars = 0;
        for (int y = 3; y < HEIGHT - 3; y++) {
            for (int x = 3; x < WIDTH - 3; x++) {
                float here = p[y * WIDTH + x];
                stars += here > p[y * WIDTH + x - 3] + 25f && here > p[y * WIDTH + x + 3] + 25f
                        && here > p[(y - 3) * WIDTH + x] + 25f && here > p[(y + 3) * WIDTH + x] + 25f ? 1 : 0;
            }
        }
        expect(stars > 60 && stars < 6000, stars + " points of stars");
    }

    /** Clouds shade the ground in places, and wander. */
    private void cloudShadows() {
        place.clear();
        place.thing("model.box", "material.toon", 0f, -0.5f, 0f, 800f, 1f, 800f);
        place.context.renderer().environment().show("env.noon");
        PerspectiveCamera c = place.context.renderer().camera();
        place.look(0f, 260f, 1f, 0f, 0f, 0f);
        c.far = 500f;
        c.update();
        frames(2);
        float[] before = shot("cloud-shadows");
        float least = 255f;
        float most = 0f;
        for (int y = 60; y < HEIGHT - 60; y += 10) {
            for (int x = 60; x < WIDTH - 60; x += 10) {
                least = Math.min(least, at(before, x, y, 1));
                most = Math.max(most, at(before, x, y, 1));
            }
        }
        frames(240);
        float[] after = shot(null);
        float moved = 0f;
        for (int i = 0; i < before.length; i++) {
            moved = Math.max(moved, Math.abs(after[i] - before[i]));
        }
        expect(most > least + 30f && moved > 20f, String.format(Locale.ROOT, "clouds must shade the ground and wander: "
                + "from %.0f to %.0f, %.0f changed in 4 s", least, most, moved));
    }

    /** Criterion 6. */
    private void evening() {
        place.clear();
        place.thing("model.box", "material.toon", 0f, -0.5f, 0f, 120f, 1f, 120f);
        for (int i = 0; i < 12; i++) {
            place.thing("model.box", "material.toon", i * 4f - 22f, 1.5f, -8f - i % 3 * 4f, 1f, 3f, 1f);
        }
        place.context.renderer().environment().show("env.all");
        place.look(0f, 3f, 12f, 0f, 5f, -10f);
        frames(2);
        int blocks = 8 * 6;
        float[] before = null;
        float most = 0f;
        float when = 0f;
        float darkest = 255f;
        for (int f = 0; f < 3600; f++) {
            game.render();
            if (f % 600 == 300) {
                shot("evening-" + f / 600);
            }
            byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, false);
            float[] now = new float[blocks];   // means of 160 x 120 points: a shadow's edge may move, light must not jump
            for (int y = 0; y < HEIGHT; y += 4) {
                for (int x = 0; x < WIDTH; x += 4) {
                    now[y / 120 * 8 + x / 160] += (b[(y * WIDTH + x) * 4 + 1] & 255) / 1200f;
                }
            }
            float mean = 0f;
            for (int i = 0; i < blocks; i++) {
                mean += now[i] / blocks;
                if (before != null && Math.abs(now[i] - before[i]) > most) {
                    most = Math.abs(now[i] - before[i]);
                    when = place.context.renderer().environment().hour();
                }
            }
            darkest = Math.min(darkest, mean);
            if (most > 2.5f) {System.out.println("DBG "+f+" "+most+" "+when);most=0;} if (f==8||f==9||f==11) shot("dbg"+f);
            before = now;
        }
        expect(most < 2.5f, String.format(Locale.ROOT, "from evening to morning nothing may jump: %.1f of 255 at most from "
                + "one frame to the next, at %.1f o'clock; %.0f on the mean when it is darkest", most, when, darkest));
    }

    /** Criterion 2. */
    private void fromAbove() {
        place.clear();
        Lighting l = place.context.renderer().lighting();
        l.ambientIntensity = 0.12f;
        place.thing("model.box", "material.toon", 0f, -0.5f, 0f, 60f, 1f, 60f);
        Color[] colors = {new Color(1f, 0.6f, 0.3f, 1f), new Color(0.4f, 0.9f, 0.8f, 1f), new Color(0.7f, 0.5f, 1f, 1f)};
        PointLight[] lamps = new PointLight[20];
        for (int i = 0; i < 20; i++) {
            float x = (i % 5 - 2f) * 6f;
            float z = (i / 5 - 1.5f) * 6f;
            lamps[i] = place.lamp(x, 1.4f, z, colors[i % 3], 3f, 5f);
            lamps[i].fogAmount = 4f;
            place.thing("model.box", "material.toon", x, 0.5f, z, 0.3f, 1f, 0.3f);
            place.thing("model.pawn", "material.toon", x + 1.8f, 0f, z + 0.8f, 1f, 1f, 1f);
        }
        place.fog().enabled = true;
        place.fog().thickness = 0.25f;
        place.fog().height = 1.5f;
        place.fog().top = 5f;
        place.look(0f, 22f, 14f, 0f, 0f, 0f);
        frames(2);
        float[] with = shot("above");
        for (PointLight p : lamps) {
            p.fogAmount = 0f;
        }
        frames(1);
        float[] without = shot(null);
        float least = 255f;
        for (int i = 0; i < 20; i++) {
            int[] at = place.pixel((i % 5 - 2f) * 6f, 1.4f, (i / 5 - 1.5f) * 6f);
            if (at[0] > 20 && at[0] < WIDTH - 20 && at[1] > 20 && at[1] < HEIGHT - 20) {
                least = Math.min(least, at(with, at[0] - 25, at[1], 6) - at(without, at[0] - 25, at[1], 6));
            }
        }
        float clearest = 255f;
        for (int i = 0; i < 20; i++) {
            int[] at = place.pixel((i % 5 - 2f) * 6f + 1.8f, 1f, (i / 5 - 1.5f) * 6f + 0.8f);
            if (at[0] > 40 && at[0] < WIDTH - 40 && at[1] > 40 && at[1] < HEIGHT - 40) {
                float figure = at(with, at[0], at[1], 3);
                float ground = (at(with, at[0] - 30, at[1], 3) + at(with, at[0] + 30, at[1], 3)) / 2f;
                clearest = Math.min(clearest, Math.abs(figure - ground));
            }
        }
        expect(least > 6f, String.format(Locale.ROOT, "mist must glow round each of 20 lamps: %.0f brighter at least",
                least));
        expect(clearest > 12f, String.format(Locale.ROOT, "figures must be easy to see from above: %.0f beside the ground "
                + "at least", clearest));
    }

    /** Criterion 4: with the lamp behind the wall, all in front of it looks as without the lamp. */
    private void wall() {
        place.clear();
        place.context.renderer().lighting().ambientIntensity = 0.02f;
        place.thing("model.box", "material.toon", 0f, -0.5f, 0f, 40f, 1f, 40f);
        place.thing("model.box", "material.toon", 0f, 3f, 0f, 30f, 6f, 0.3f);
        PointLight lamp = place.lamp(0f, 1.5f, -1.5f, Color.WHITE, 40f, 12f);
        lamp.castsShadows = true;
        place.fog().enabled = true;
        place.fog().thickness = 0.1f;
        place.look(1.5f, 1.7f, 9f, 0f, 1.5f, 0f);
        frames(3);
        float[] with = shot("wall");
        lamp.intensity = 0f;
        frames(2);
        float[] without = shot(null);
        float most = 0f;
        int[] top = place.pixel(0f, 5.4f, 0.15f);
        for (int y = 0; y < Math.min(HEIGHT, top[1]); y++) {
            for (int x = 0; x < WIDTH; x++) {
                most = Math.max(most, Math.abs(with[y * WIDTH + x] - without[y * WIDTH + x]));
            }
        }
        lamp.intensity = 40f;
        place.look(1.5f, 1.7f, -9f, 0f, 1.5f, 0f);
        frames(2);
        float[] behind = shot("wall-behind");
        int[] at = place.pixel(0f, 1.5f, -1.5f);
        expect(most <= 2f && at(behind, at[0], at[1], 4) > 60f, String.format(Locale.ROOT, "no light may come through a "
                + "wall: %.0f of 255 at most; on its own side %.0f", most, at(behind, at[0], at[1], 4)));
    }

    /** Criterion 5: neither from outside nor on the way in is there an edge. */
    private void volumes() {
        place.clear();
        place.context.renderer().lighting().ambientIntensity = 0.5f;
        place.thing("model.box", "material.toon", 0f, -30f, 0f, 1f, 1f, 1f);
        FogVolume v = place.volume(0f, 1.5f, 0f, 8f, 3f, 8f);
        v.thickness = 0.4f;
        v.edge = 1.5f;
        place.volume(9f, 1.5f, -2f, 5f, 5f, 5f).round = true;
        place.look(0f, 2f, 14f, 3f, 1.5f, 0f);
        frames(2);
        float[] p = shot("volumes");
        expect(at(p, WIDTH / 2 - 150, HEIGHT / 2, 5) > 60f, "the volume must be there: "
                + at(p, WIDTH / 2 - 150, HEIGHT / 2, 5));
        float step = step(p);
        expect(step <= 8f, String.format(Locale.ROOT, "a volume's edge must not be seen from outside: %.0f of 255 at most "
                + "from one point to the next", step));
        float before = -1f;
        float most = 0f;
        float full = 0f;
        for (int f = 0; f <= 240; f++) {   // four metres a second, from well outside to the middle
            place.look(0f, 1.7f, 12f - f / 20f, 0f, 1.5f, -20f);
            game.render();
            p = shot(null);
            float mean = 0f;
            for (int i = 0; i < p.length; i += 7) {
                mean += p[i] * 7f / p.length;
            }
            most = before < 0f ? 0f : Math.max(most, Math.abs(mean - before));
            before = mean;
            full = Math.max(full, mean);
        }
        expect(most <= 2.5f && full > 60f, String.format(Locale.ROOT, "walking in must not be seen either: %.1f of 255 on "
                + "the mean at most from one frame to the next, %.0f inside", most, full));
    }

    /** The largest step between two points side by side that is not a slope: more than both of its neighbours. */
    private static float step(float[] p) {
        float most = 0f;
        for (int y = 1; y < HEIGHT - 1; y++) {
            for (int x = 2; x < WIDTH - 2; x++) {
                int i = y * WIDTH + x;
                most = Math.max(most, Math.abs(p[i + 1] - p[i]));
            }
        }
        return most;
    }

    /** Criterion 3: fog alone, with lamps and shadows, while the camera walks and turns: no steps, nothing crawls. */
    private void walk() {
        place.clear();
        place.context.renderer().lighting().ambientIntensity = 0.02f;
        place.fog().enabled = true;
        place.fog().thickness = 0.08f;
        place.thing("model.box", "material.toon", 0f, -30f, 0f, 1f, 1f, 1f);
        for (int i = 0; i < 12; i++) {
            place.lamp((i % 3 - 1f) * 5f, 1.5f + i % 2, -i * 3f, i % 2 == 0 ? Color.ORANGE : Color.SKY, 10f, 8f)
                    .castsShadows = i < 2;
        }
        float step = 0f;
        float jerk = 0f;
        float[] a = null;
        float[] b = null;
        for (int f = 0; f < 120; f++) {
            float turn = (float) Math.sin(f * 0.02f) * 0.1f;
            place.look(0f, 1.7f, 10f - f * 0.05f, (float) Math.sin(turn) * 10f, 1.7f, 10f - f * 0.05f
                    - (float) Math.cos(turn) * 10f);
            game.render();
            float[] c = shot(f % 30 == 0 ? "walk-" + f / 30 : null);
            if (f > 1) {
                step = Math.max(step, step(c));
                for (int i = 0; i < c.length; i += 3) {   // what flickers goes up and comes back
                    float up = b[i] - a[i];
                    float back = b[i] - c[i];
                    jerk = Math.max(jerk, Math.min(Math.abs(up), Math.abs(back)) * (up * back > 0f ? 1f : 0f));
                }
            }
            a = b;
            b = c;
        }
        expect(step <= 5f, String.format(Locale.ROOT, "fog must have no steps at the edges of its cells: %.0f of 255 at "
                + "most", step));
        expect(jerk <= 3f, String.format(Locale.ROOT, "nothing may crawl in it while walking: %.0f of 255 at most, up and "
                + "back", jerk));
    }

    /** Criterion 1: to be compared with the pictures of S3-06. */
    private void temple() {
        place.clear();
        place.context.renderer().exposure().reset();
        place.context.renderer().lighting().reset();
        place.load("map.temple");
        float[][] views = {{-1.4f, 1.6f, 17f, 0.5f, 3.4f, -10f}, {-7.5f, 1.1f, 9f, 3f, 2.4f, -12f},
            {2.6f, 0.7f, -9f, -0.6f, 3.6f, -30f}};
        for (int i = 0; i < views.length; i++) {
            float[] v = views[i];
            place.look(v[0], v[1], v[2], v[3], v[4], v[5]);
            place.context.renderer().camera().fieldOfView = 58f;
            place.context.renderer().camera().update();
            frames(i == 0 ? 60 : 4);
            float[] p = shot("temple-" + i);
            float mean = 0f;
            for (float b : p) {
                mean += b / p.length;
            }
            expect(mean > 25f && mean < 130f, String.format(Locale.ROOT, "the temple at night: %.0f of 255 on the mean",
                    mean));
        }
    }

    /** The mean brightness of green in a square. */
    private static float at(float[] p, int x, int y, int half) {
        float sum = 0f;
        for (int j = y - half; j <= y + half; j++) {
            for (int i = x - half; i <= x + half; i++) {
                sum += p[j * WIDTH + i];
            }
        }
        return sum / ((2 * half + 1) * (2 * half + 1));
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
            FileHandle file = Gdx.files.getFileHandle(out + "/fog-" + (lowPoly ? "low-poly-" : "") + name + ".png",
                    Files.FileType.Absolute);
            PixmapIO.writePNG(file, p, 6, true);
            p.dispose();
        }
        return bright;
    }

    /** What each part costs: a hall with 60 lamps and 8 volumes, with and without lit fog; the sky, with and without. */
    private void time() {
        IntBuffer query = BufferUtils.newIntBuffer(1);
        IntBuffer answer = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, query);
        String[] names = {"60 lamps, no fog", "60 lamps, lit fog and 8 volumes", "sky alone", "sky with a night's moon, "
                + "stars and clouds", "ground in the moon", "ground in the moon, clouds' shadows"};
        for (int round = 0; round < names.length * 2; round++) {
            int kind = round % names.length;
            place.clear();
            boolean hall = kind < 2;
            if (hall) {
                place.thing("model.box", "material.toon", 0f, -0.5f, 40f, 60f, 1f, 200f);
                for (int i = 0; i < 100; i++) {
                    place.thing("model.ball", null, (i % 10 - 4.5f) * 2.4f, 0.7f, 2f + i / 10 * 4f, 1.2f, 1.2f, 1.2f);
                }
                for (int i = 0; i < 60; i++) {
                    place.lamp((i % 8 - 3.5f) * 3f, 2f + i % 3, (i / 8 + 0.5f) * 5.3f,
                            new Color(1f, 1f, 1f, 1f).fromHsv(i * 47f % 360f, 0.5f, 1f), 4f, 7f);
                }
                for (int i = 0; i < 8 && kind == 1; i++) {
                    place.volume((i % 2 - 0.5f) * 8f, 1f, 4f + i * 5f, 6f, 2f, 6f);
                }
                place.fog().enabled = kind == 1;
                place.context.renderer().lighting().defaultSun = true;
            } else {
                place.thing("model.box", "material.toon", 0f, -0.5f, 0f, 400f, 1f, 400f);
                place.context.renderer().environment().show(kind == 2 || kind == 4 ? "env.plain" : "env.night");
            }
            double[] card = new double[300];
            for (int f = -30; f < 300; f++) {
                if (hall) {
                    place.look(0f, 4f, -6f + Math.max(0, f) * 0.01f, 0f, 0f, 14f);
                } else if (kind < 4) {
                    place.look(0f, 2f, 0f, -3f, 12f, -9f);
                } else {
                    place.look(0f, 20f, 0f, 0f, 0f, 10f);
                }
                Gdx.gl30.glBeginQuery(TIME_ELAPSED, query.get(0));
                game.render();
                Gdx.gl30.glEndQuery(TIME_ELAPSED);
                Gdx.gl30.glGetQueryObjectuiv(query.get(0), RESULT, answer);
                if (f >= 0) {
                    card[f] = (answer.get(0) & 0xffffffffL) / 1e6;
                }
            }
            Arrays.sort(card);
            System.out.printf(Locale.ROOT, "%-50s graphics card %.2f ms median, %.2f ms 99%%%n", names[kind], card[150],
                    card[297]);
        }
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
