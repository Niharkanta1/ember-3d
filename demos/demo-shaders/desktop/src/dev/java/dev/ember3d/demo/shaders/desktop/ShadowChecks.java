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
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderLook;
import dev.ember3d.render.SpotLight;
import dev.ember3d.render.ToneMap;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * Checks the shadows of the semirealistic tier (F3-155): that no line shows between two maps of the sun, that shadows
 * begin where things stand, that edges stand still while the camera walks, that skinned, instanced and cut-out models
 * cast the right shadow from the sun, a spot light and a point light, and that lamps do not flicker. {@code gradlew
 * :demos:demo-shaders:desktop:runShadowChecks -Pout=folder} writes pictures too; {@code -Psize=2560x1440} only measures
 * the time. Its assets are written by {@code make_shadows.py}.
 */
public final class ShadowChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    private static final Vector3 SUN = new Vector3(-0.5f, -1f, -0.35f).nor();
    /** Middles of the three things in {@link Place#lamps}: skinned, drawn together, cut out. */
    private static final float[] THINGS = {-2f, 0f, 2f};

    private final EmberGame game;
    private final Place place;
    private final String out;
    private final boolean timing;
    private int failed;

    private ShadowChecks(EmberGame game, Place place, String out, boolean timing) {
        this.game = game;
        this.place = place;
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
        Place place = new Place();
        config.firstScene = () -> place;
        DesktopGraphics.configure(window, config);
        ShadowChecks checks = new ShadowChecks(new EmberGame(config), place, args[1], timing);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "SHADOW CHECKS PASSED" : "SHADOW CHECKS FAILED: " + checks.failed);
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
            context.renderer().graphics().samples = 1;   // points are compared one by one; LensChecks has the rest
            context.renderer().graphics().fxaa = false;
            context.renderer().setGraphicsLevel(context.renderer().graphicsLevel());
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            clear(true);
        }

        /** Only the ground is left. */
        private void clear(boolean sunny) {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
            Lighting l = context.renderer().lighting().reset();
            l.ambientIntensity = 0.3f;
            l.defaultSun = false;
            box(0f, -0.5f, 0f, 400f, 1f, 400f);
            if (sunny) {
                int e = entity(0f, 0f, 0f);
                world().get(e, Transform.class).rotation.setFromCross(Vector3.Z, SUN);
                sun = new DirectionalLight();
                sun.intensity = 3f;
                world().add(e, sun);
            }
        }

        private int entity(float x, float y, float z) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            world().add(e, t);
            made.add(e);
            return e;
        }

        private int box(float x, float y, float z, float w, float h, float d) {
            int e = entity(x, y, z);
            world().get(e, Transform.class).scale.set(w, h, d);
            world().add(e, new Model("model.box"));
            return e;
        }

        private int model(String asset, float x, float z, boolean together) {
            int e = entity(x, 0f, z);
            Model m = new Model(asset);
            m.instanced = together;
            world().add(e, m);
            return e;
        }

        /** The three kinds of things that need a way of their own to cast a shadow, at {@link #THINGS}. */
        private void things() {
            model("model.column", THINGS[0], 0f, false);
            int b = model("model.box", THINGS[1], 0f, true);
            world().get(b, Transform.class).position.y = 0.5f;
            model("model.leaf", THINGS[2], 0f, false);
        }

        private void point(Vector3 at) {
            int e = entity(at.x, at.y, at.z);
            PointLight p = new PointLight();
            p.intensity = 40f;
            p.range = 20f;
            p.castsShadows = true;
            world().add(e, p);
        }

        private void spot(Vector3 at, Vector3 to, float intensity, float angle) {
            int e = entity(at.x, at.y, at.z);
            world().get(e, Transform.class).rotation.setFromCross(Vector3.Z, new Vector3(to).sub(at).nor());
            SpotLight s = new SpotLight();
            s.intensity = intensity;
            s.range = 20f;
            s.outerAngle = angle;
            s.innerAngle = angle * 0.8f;
            s.castsShadows = true;
            world().add(e, s);
        }

        private void lampsOff() {
            for (int i = 0; i < made.size; i++) {
                SpotLight s = world().get(made.get(i), SpotLight.class);
                PointLight p = world().get(made.get(i), PointLight.class);
                if (s != null) {
                    s.intensity = 0f;
                }
                if (p != null) {
                    p.intensity = 0f;
                }
            }
        }

        private void look(Vector3 from, Vector3 to, float fieldOfView) {
            look(context.renderer().camera(), from, to, fieldOfView);
        }

        private static void look(PerspectiveCamera c, Vector3 from, Vector3 to, float fieldOfView) {
            c.fieldOfView = fieldOfView;
            c.near = 0.05f;
            c.far = 400f;
            c.position.set(from);
            c.direction.set(to).sub(from).nor();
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
            seams();
            gaps();
            kinds();
            walk();
            lamps();
        }
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    private Lighting lighting() {
        return place.context.renderer().lighting();
    }

    private PerspectiveCamera camera() {
        return place.context.renderer().camera();
    }

    /** The picture after the maps have settled, by the brightness of each point, from below. */
    private float[] picture(String name) {
        game.render();
        game.render();
        return shot(name);
    }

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
            PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/shadows-" + name + ".png", Files.FileType.Absolute), p,
                    6, true);
            p.dispose();
        }
        return bright;
    }

    /** With no shadow anywhere, and with nothing but shadow. */
    private float[] without() {
        lighting().shadows = false;
        float[] p = picture(null);
        lighting().shadows = true;
        return p;
    }

    private float[] dark() {
        place.sun.intensity = 0f;
        float[] p = picture(null);
        place.sun.intensity = 3f;
        return p;
    }

    /** Criterion 2: a lit field and wall, and a long shadow that goes through all maps. */
    private void seams() {
        place.box(-6f, 2f, 70f, 0.5f, 4f, 150f);   // its lit side is seen
        place.look(new Vector3(0f, 1.7f, 0f), new Vector3(-1f, 1.2f, 10f), 67f);
        float[] shadows = picture("seams-lit");
        float[] lit = without();
        expect(largest(shadows, lit) <= 2f, "ground and wall in the sun must have no lines or stripes: "
                + largest(shadows, lit) + " of 255 off");
        place.context.renderer().views().main().setLook(RenderLook.CASCADES);
        picture("maps");
        place.context.renderer().views().main().setLook(RenderLook.LIT);

        place.clear(true);
        place.box(6f, 2f, 95f, 0.5f, 4f, 220f);   // its shadow falls towards the camera's side, 2 m wide
        place.look(new Vector3(0f, 1.7f, 0f), new Vector3(2f, 1.2f, 10f), 67f);
        shadows = picture("seams-shadow");
        lit = without();
        float[] dark = dark();
        Ray ray = new Ray();
        Vector3 at = new Vector3();
        float inside = 0f;
        float outside = 0f;
        float edge = 6f - 0.25f - 4f * 0.5f;
        for (int y = 0; y < HEIGHT; y += 1) {
            for (int x = 0; x < WIDTH; x += 1) {
                if (!ground(x, y, ray, at) || at.z > 130f) {
                    continue;
                }
                float room = 0.05f + at.z * 0.004f;
                int i = y * WIDTH + x;
                if (at.x > edge + room && at.x < 5.7f - at.z * 0.003f) {   // the last map has points of 13 cm
                    inside = Math.max(inside, Math.abs(shadows[i] - dark[i]));
                } else if (at.x < edge - room) {
                    outside = Math.max(outside, Math.abs(shadows[i] - lit[i]));
                }
            }
        }
        expect(inside <= 2f && outside <= 2f, "a shadow of 130 m must be as dark and as wide everywhere: " + inside
                + " off inside, " + outside + " outside");
    }

    /** The point of the ground behind a pixel. */
    private boolean ground(int x, int y, Ray ray, Vector3 at) {
        PerspectiveCamera c = camera();
        float up = (float) Math.tan(Math.toRadians(c.fieldOfView * 0.5f)) * ((y + 0.5f) / HEIGHT * 2f - 1f);
        float side = (float) Math.tan(Math.toRadians(c.fieldOfView * 0.5f)) * WIDTH / HEIGHT
                * ((x + 0.5f) / WIDTH * 2f - 1f);
        Vector3 right = new Vector3(c.direction).crs(c.up).nor();
        ray.origin.set(c.position);
        ray.direction.set(c.direction).mulAdd(right, side).mulAdd(c.up, up).nor();
        return ray.direction.y < -1e-4f && Intersector.intersectRayPlane(ray, new com.badlogic.gdx.math.Plane(
                Vector3.Y, 0f), at);
    }

    private float value(float[] picture, float x, float y, float z) {
        Vector3 p = new Vector3(x, y, z).prj(camera().combined);
        int px = (int) ((p.x * 0.5f + 0.5f) * WIDTH);
        int py = (int) ((p.y * 0.5f + 0.5f) * HEIGHT);
        return px < 0 || py < 0 || px >= WIDTH || py >= HEIGHT ? Float.NaN : picture[py * WIDTH + px];
    }

    /** Criterion 3: from the shadow's side, the ground must be dark right from the foot of a thing on. */
    private void gaps() {
        String[] names = {"box", "column", "wall"};
        float[] sides = {-0.3f, -0.2f, -0.05f};
        for (int i = 0; i < 3; i++) {
            place.clear(true);
            if (i == 0) {
                place.box(0f, 0.3f, 0f, 0.6f, 0.6f, 0.6f);
            } else if (i == 1) {
                place.model("model.column", 0f, 0f, false);
            } else {
                place.box(0f, 1.5f, 0f, 0.1f, 3f, 6f);
            }
            place.look(new Vector3(sides[i] - 2.5f, 1.65f, 0f), new Vector3(sides[i], 0f, 0f), 30f);
            float[] shadows = picture("gap-" + names[i]);
            float[] lit = without();
            float[] dark = dark();
            float gap = 0f;
            for (float z = -0.1f; z <= 0.1f; z += 0.02f) {
                for (float away = 0.03f; away > 0.0015f; away -= 0.0005f) {
                    float x = sides[i] - away;
                    float part = (value(shadows, x, 0f, z) - value(dark, x, 0f, z))
                            / Math.max(1f, value(lit, x, 0f, z) - value(dark, x, 0f, z));
                    if (part > 0.5f) {
                        gap = Math.max(gap, away);
                    }
                }
            }
            expect(gap <= 0.01f, String.format(Locale.ROOT, "the shadow of a %s must begin at its foot: %.1f cm away",
                    names[i], gap * 100f));
        }
    }

    /** Criterion 5: from the lamp itself no shadow can be seen; from the side it lies where the light's way ends. */
    private void kinds() {
        Vector3[] from = {new Vector3(0.6f, 4f, 5f), new Vector3(0.6f, 3f, 4f)};
        String[] names = {"spot", "point"};
        for (int i = 0; i < 2; i++) {
            place.clear(false);
            place.things();
            if (i == 0) {
                place.spot(from[i], new Vector3(0f, 0f, -0.5f), 60f, 40f);
            } else {
                place.point(from[i]);
            }
            place.look(from[i], new Vector3(0f, 0f, -0.5f), 60f);
            float[] shadows = picture(names[i] + "-from-the-lamp");
            float[] lit = without();
            int wrong = 0;
            for (int p = 0; p < shadows.length; p++) {
                wrong += lit[p] - shadows[p] > 25f ? 1 : 0;
            }
            expect(wrong < shadows.length * 0.004f, "from the " + names[i] + " light no shadow may be seen: " + wrong
                    + " of " + shadows.length + " points");
            under(names[i], from[i], null);
        }
        place.clear(true);
        place.things();
        under("sun", null, SUN);
    }

    private void under(String name, Vector3 lamp, Vector3 direction) {
        place.look(new Vector3(-3f, 7f, -6f), new Vector3(-0.5f, 0f, -1f), 67f);
        float[] shadows = picture(name);
        float[] lit = without();
        lighting().shadows = false;
        place.lampsOff();
        float[] dark = direction != null ? dark() : picture(null);
        lighting().shadows = true;
        // on the column, in the box, and in the four quarters of the leaf
        float[][] through = {{THINGS[0], 1.2f, 0f, 1f}, {THINGS[1] - 0.4f, 0.8f, -0.4f, 1f}, {THINGS[2] - 0.25f, 0.25f, 0f, 1f},
            {THINGS[2] + 0.25f, 0.75f, 0f, 1f}, {THINGS[2] + 0.25f, 0.25f, 0f, 0f},
            {THINGS[2] - 0.25f, 0.75f, 0f, 0f}};
        String[] what = {"the skinned column", "the instanced box", "a quarter of the leaf", "a quarter of the leaf",
            "a hole of the leaf", "a hole of the leaf"};
        for (int i = 0; i < through.length; i++) {
            Vector3 p = new Vector3(through[i][0], through[i][1], through[i][2]);
            Vector3 way = direction != null ? new Vector3(direction) : new Vector3(p).sub(lamp).nor();
            p.mulAdd(way, -p.y / way.y);
            float night = value(dark, p.x, 0f, p.z);
            float part = (value(shadows, p.x, 0f, p.z) - night) / (value(lit, p.x, 0f, p.z) - night);
            boolean wanted = through[i][3] > 0f;
            expect(wanted ? part < 0.03f : part > 0.97f, String.format(Locale.ROOT,
                    "%s: %s must %s: %.2f of the light", name, what[i], wanted ? "cast a shadow" : "let light through",
                    part));
        }
    }

    /** Criterion 1: another view stands still and looks at what the maps do while the camera walks and turns. */
    private void walk() {
        place.clear(true);
        for (int i = 0; i < 12; i++) {
            place.box((i % 4 - 1.5f) * 1.2f, 0.4f, 7f + i / 4 * 1.5f, 0.3f, 0.8f, 0.3f);
        }
        PerspectiveCamera still = new PerspectiveCamera(50f, WIDTH, HEIGHT);
        place.context.renderer().views().add(still);
        Place.look(still, new Vector3(0f, 5f, 4f), new Vector3(0f, 0f, 8.5f), 50f);
        Vector3 eye = new Vector3(0f, 1.7f, 0f);
        place.look(eye, new Vector3(0f, 1.2f, 10f), 67f);
        float[] first = picture("walk");
        float most = 0f;
        int points = 0;
        for (int f = 0; f < 120; f++) {
            if (f < 60) {
                eye.add(0.004f, 0f, 0.0173f);   // about a point of the nearest map
            }
            float turn = f < 60 ? 0f : (f - 60) * 0.05f;
            place.look(eye, new Vector3(0f, -0.05f, 1f).rotate(Vector3.Y, turn).add(eye), 67f);
            game.render();
            float[] now = shot(null);
            for (int i = 0; i < now.length; i++) {
                float d = Math.abs(now[i] - first[i]);
                most = Math.max(most, d);
                points += d > 3f ? 1 : 0;
            }
        }
        expect(points == 0, "edges must stand still while the camera walks and turns: " + most + " of 255 at most, "
                + points + " points of 120 pictures changed by more than 3");
        place.context.renderer().views().clear();
    }

    /** Criterion 4 in a picture: past 20 lamps that want shadows, nothing changes at once. */
    private void lamps() {
        place.clear(false);
        for (int i = 0; i < 20; i++) {
            float x = (i % 2 - 0.5f) * 5f;
            float z = i / 2 * 3f;
            place.box(x, 0f, z, 4.9f, 0.1f, 2.9f);   // a model is lit by no more than its four strongest lamps
            place.spot(new Vector3(x, 3.5f, z), new Vector3(x, 0f, z + 0.01f), 14f, 38f);
            place.box(x + 0.5f, 0.5f, z + 0.4f, 0.4f, 1f, 0.4f);
        }
        PerspectiveCamera still = new PerspectiveCamera(60f, WIDTH, HEIGHT);
        place.context.renderer().views().add(still);
        Place.look(still, new Vector3(0f, 14f, 4f), new Vector3(0f, 0f, 14f), 60f);
        float[] before = null;
        float most = 0f;
        float all = 0f;
        float[] first = null;
        for (int f = 0; f < 240; f++) {
            float z = -2f + f * 0.05f;
            place.look(new Vector3(0f, 2.5f, z), new Vector3(0f, 1f, z + 6f), 67f);
            game.render();
            if (f < 3) {
                continue;
            }
            float[] now = shot(f == 120 ? "lamps" : null);
            first = first == null ? now : first;
            all = Math.max(all, largest(now, first));
            most = before == null ? 0f : Math.max(most, largest(now, before));
            before = now;
        }
        expect(all > 30f, "on the way lamps must get and lose their shadows: " + all + " of 255");
        expect(most < 25f, "a shadow of a lamp may not come or go at once: " + most + " of 255 in a frame");
        place.context.renderer().views().clear();
    }

    /** 300 things, half of them in motion between maps, and eight lamps; with and without shadows in turn. */
    private void time() {
        place.clear(true);
        for (int i = 0; i < 300; i++) {
            if (i % 30 == 0) {
                place.model("model.column", (i % 20 - 10) * 2.5f, 4f + i / 20 * 5f, false);
            } else {
                place.box((i % 20 - 9.7f) * 2.5f, 0.7f, 4f + i / 20 * 5f, 0.6f, 1.4f, 0.6f);
            }
        }
        for (int i = 0; i < 8; i++) {
            Vector3 at = new Vector3((i % 4 - 1.5f) * 6f, 5f, 8f + i / 4 * 9f);
            place.spot(at, new Vector3(at.x, 0f, at.z + 1f), 20f, 40f);
        }
        IntBuffer query = BufferUtils.newIntBuffer(1);
        IntBuffer answer = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, query);
        String[] names = {"without shadows      ", "the sun's            ", "the sun's and 8 spots"};
        for (int round = 0; round < 9; round++) {
            int kind = round % 3;
            lighting().shadows = kind > 0;
            place.context.renderer().graphics().spotShadows = kind > 1 ? 8 : 0;
            place.context.renderer().setGraphicsLevel(place.context.renderer().graphicsLevel());
            double[] card = new double[300];
            double[] processor = new double[300];
            for (int f = -30; f < 300; f++) {
                float z = Math.max(0, f) * 0.02f;
                place.look(new Vector3(0f, 1.7f, z), new Vector3(0f, 1.2f, z + 10f), 67f);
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
            System.out.printf(Locale.ROOT, "%s: graphics card %.2f ms median, %.2f ms 99%%; processor %.2f ms median, "
                    + "%.2f ms 99%%%n", names[kind], card[150], card[297], processor[150], processor[297]);
        }
    }

    private static float largest(float[] a, float[] b) {
        float most = 0f;
        for (int i = 0; i < a.length; i++) {
            most = Math.max(most, Math.abs(a[i] - b[i]));
        }
        return most;
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
