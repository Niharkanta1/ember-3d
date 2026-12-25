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
import com.badlogic.gdx.math.MathUtils;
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
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.render.Occlusion;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderLook;
import dev.ember3d.render.ToneMap;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * Checks darker corners, contact shadows and the pass before the colours (F3-157): how dark a corner and the ground under
 * a table are, that open ground, a lit wall and a wall behind somebody keep their light, that nothing flickers while
 * the camera turns, and that the first pass changes nothing else for any kind of model. {@code gradlew
 * :demos:demo-shaders:desktop:runOcclusionChecks -Pout=folder} writes pictures too; {@code -Psize=2560x1440} only
 * measures the time in the temple of {@link FogChecks}, and {@code -Psize=1280x720} takes pictures of it. Its assets are written by {@code make_occlusion.py}.
 */
public final class OcclusionChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    /**
     * Points of a picture that may differ between the variants of a shader with and without the first pass: where two
     * parts touch, the depths of both are the same but for rounding.
     */
    private static final int FEW = 20;
    private static final Vector3 SUN = new Vector3(-0.5f, -1f, 0.35f).nor();

    private final EmberGame game;
    private final Place place;
    private final String out;
    private final boolean timing;
    private int failed;
    /** The length of a frame: 0 lets the wind in the grass stand still. */
    private float frame = 1f / 60f;

    private OcclusionChecks(EmberGame game, Place place, String out, boolean timing) {
        this.game = game;
        this.place = place;
        this.out = out;
        this.timing = timing;
    }

    public static void main(String[] args) {
        boolean timing = !args[2].isEmpty();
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
        OcclusionChecks checks = new OcclusionChecks(new EmberGame(config), place, args[1], timing);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "OCCLUSION CHECKS PASSED"
                : "OCCLUSION CHECKS FAILED: " + checks.failed);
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
        }

        /** Only the ground is left. */
        private void clear() {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            context.renderer().occlusion().reset();
            context.renderer().views().main().setLook(RenderLook.LIT);
            Lighting l = context.renderer().lighting().reset();
            l.ambientIntensity = 0.8f;
            l.defaultSun = false;
            sun = null;
            box(0f, -0.5f, 0f, 400f, 1f, 400f);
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

        private int box(float x, float y, float z, float w, float h, float d) {
            int e = entity(x, y, z);
            world().get(e, Transform.class).scale.set(w, h, d);
            world().add(e, new Model("model.box"));
            return e;
        }

        private Model model(String asset, float x, float y, float z, String material, boolean together) {
            Model m = new Model(asset);
            m.material = material;
            m.instanced = together;
            world().add(entity(x, y, z), m);
            return m;
        }

        /** One of each kind that has a vertex stage or a way to draw of its own. */
        private void kinds() {
            model("model.column", -2.4f, 0f, 0f, null, false);
            model("model.box", -1.2f, 0.5f, 0f, null, true);
            model("model.leaf", 0f, 0f, 0f, null, false);
            model("model.leaf", 0.5f, 0f, 0.6f, null, true);
            model("model.box", 1.3f, 0.5f, 0f, "material.toon", false);
            model("model.box", 2.6f, 0.5f, 0.5f, "material.terrain", false);
            ModelInstances grass = new ModelInstances();
            grass.model = "model.tuft";
            grass.material = "material.grass";
            ByteBuffer to = grass.records(400);
            for (int i = 0; i < 400; i++) {
                InstanceRecord.put(to, i, (i % 40 - 20) * 0.17f, 0f, -0.8f - i / 40 * 0.17f, 1f, i * 73f % 360f, i % 8,
                        1f);
            }
            grass.changed();
            grass.bounds.set(new Vector3(-5f, 0f, -5f), new Vector3(5f, 1f, 1f));
            world().add(entity(0f, 0f, 0f), grass);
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
                    ? (Object) frame : method.invoke(real, a));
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
        if (timing && Gdx.graphics.getWidth() == WIDTH) {
            temple();
        } else if (timing) {
            time();
        } else {
            open();
            corners();
            somebody();
            turning();
            samePicture();
            sunOnAWall();
            contact();
        }
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    private Occlusion occlusion() {
        return place.context.renderer().occlusion();
    }

    private void look(RenderLook look) {
        place.context.renderer().views().main().setLook(look);
    }

    /** The brightness of green of each point, from below, after two frames. */
    private float[] picture(String name) {
        game.render();
        game.render();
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
            PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/occlusion-" + name + ".png", Files.FileType.Absolute), p,
                    6, true);
            p.dispose();
        }
        return bright;
    }

    /** The occlusion alone, 1 for none. */
    private float[] term(String name) {
        look(RenderLook.OCCLUSION);
        float[] p = picture(name);
        look(RenderLook.LIT);
        for (int i = 0; i < p.length; i++) {
            p[i] = p[i] / 255f;
        }
        return p;
    }

    private float value(float[] picture, float x, float y, float z) {
        Vector3 p = new Vector3(x, y, z).prj(place.context.renderer().camera().combined);
        float px = (p.x * 0.5f + 0.5f) * WIDTH - 0.5f;
        float py = (p.y * 0.5f + 0.5f) * HEIGHT - 0.5f;
        int i = (int) Math.floor(px);
        int j = (int) Math.floor(py);
        if (i < 0 || j < 0 || i >= WIDTH - 1 || j >= HEIGHT - 1) {
            return Float.NaN;
        }
        float below = MathUtils.lerp(picture[j * WIDTH + i], picture[j * WIDTH + i + 1], px - i);
        float above = MathUtils.lerp(picture[(j + 1) * WIDTH + i], picture[(j + 1) * WIDTH + i + 1], px - i);
        return MathUtils.lerp(below, above, py - j);
    }

    private static float least(float[] p) {
        float least = Float.MAX_VALUE;
        for (float v : p) {
            least = Math.min(least, v);
        }
        return least;
    }

    /** Criterion 1, open ground: from near to the horizon, and from straight above. */
    private void open() {
        place.clear();
        place.look(0f, 1.7f, 0f, 0f, 1.2f, 5f, 67f);
        float ahead = least(term("open"));
        place.look(0f, 3f, 0f, 0f, 0f, 0f, 67f);
        float below = least(term(null));
        expect(ahead >= 0.99f && below >= 0.99f, String.format(Locale.ROOT,
                "open ground must have all of its light: %.3f and %.3f at least", ahead, below));
    }

    /** Criterion 1, corners. Where two walls of any height meet, half of the light from around is left. */
    private void corners() {
        place.clear();
        place.box(-1f, 2f, 3f, 2f, 4f, 2f);     // its sides are x = 0 and z = 2
        place.box(1.5f, 2f, 4f, 3f, 4f, 2f);    // z = 3
        place.look(2f, 2.2f, 0f, 0f, 2f, 3f, 50f);
        float[] p = term("corner");
        float in = Math.max(value(p, 0.02f, 2f, 3f), value(p, 0f, 2f, 2.98f));
        float away = value(p, 1.5f, 2f, 3f);
        expect(in > 0.4f && in < 0.62f && away > 0.97f, String.format(Locale.ROOT,
                "a corner of two walls must be half dark, and end: %.2f in it, %.2f at 1.5 m", in, away));

        place.clear();
        place.box(0f, 0.4f, 3f, 1.2f, 0.05f, 1.2f);
        place.look(0f, 1.1f, 0f, 0f, 0.2f, 3f, 60f);
        occlusion().radius = 1.5f;
        p = term("table");
        float under = value(p, 0f, 0f, 2.6f);
        float beside = value(p, 0f, 0f, 1.2f);
        expect(under < 0.75f && beside > 0.97f, String.format(Locale.ROOT,
                "under the edge of a low table it must be dark, and beside it not: %.2f, %.2f", under, beside));
    }

    /** Criterion 2: a wall 4 m behind somebody. */
    private void somebody() {
        place.clear();
        place.box(0f, 3f, 8f, 30f, 6f, 1f);
        place.look(0f, 1.5f, 0f, 0f, 1.3f, 5f, 50f);
        float[] alone = term(null);
        look(RenderLook.UNLIT);
        float[] before = picture(null);
        Model who = place.model("model.column", 0f, 0f, 3.2f, "material.toon", false);
        who.tint.set(0f, 0f, 0f, 1f);
        place.model("model.box", 1.2f, 1.2f, 3.2f, "material.terrain", false);
        float[] mask = picture("somebody-mask");
        look(RenderLook.LIT);
        float[] with = term("somebody");
        float most = 0f;
        int count = 0;
        for (int y = HEIGHT / 2; y < HEIGHT - 2; y++) {   // the wall, not the ground they stand on
            for (int x = 2; x < WIDTH - 2; x++) {
                int i = y * WIDTH + x;
                boolean wall = true;
                for (int j = -1; j <= 1 && wall; j++) {
                    wall = mask[i + j] == before[i + j] && mask[i + j * WIDTH] == before[i + j * WIDTH];
                }
                if (wall) {
                    most = Math.max(most, Math.abs(with[i] - alone[i]));
                    count++;
                }
            }
        }
        expect(count > 200_000 && count < WIDTH * HEIGHT / 2 - 10_000, "somebody must stand before the wall: " + count
                + " points of it are seen");
        expect(most <= 0.02f, String.format(Locale.ROOT, "no shade of somebody on a wall 4 m behind them: %.3f", most));
    }

    /** Criterion 3: places of the ground and of a wall keep their value while the camera turns, and have no pattern. */
    private void turning() {
        place.clear();
        place.box(0f, 1f, 6f, 6f, 2f, 1f);    // its front is z = 5.5
        for (int i = 0; i < 5; i++) {
            place.box(i * 1.1f - 2.2f, 0.25f, 5f, 0.4f, 0.5f, 0.4f);
        }
        float[] low = new float[400];
        float[] high = new float[400];
        Arrays.fill(low, 999f);
        look(RenderLook.OCCLUSION);
        float jump = 0f;
        float jumps = 0f;
        float[] last = new float[400];
        for (int f = 0; f < 60; f++) {
            float turn = f * 0.03f * (float) Math.PI / 180f;
            place.look(0f, 1.6f, 0f, (float) Math.sin(turn) * 5f, 0.6f - f * 0.001f, (float) Math.cos(turn) * 5f, 50f);
            float[] p = picture(f == 0 ? "turning" : null);
            for (int i = 0; i < 400; i++) {
                float v = i < 200 ? value(p, (i % 20 - 9.5f) * 0.2f, 0f, 3f + i / 20 * 0.15f)
                        : value(p, (i % 20 - 9.5f) * 0.2f, 0.7f + (i - 200) / 20 * 0.12f, 5.5f);
                low[i] = Math.min(low[i], v);
                high[i] = Math.max(high[i], v);
                jump = f == 0 ? 0f : Math.max(jump, Math.abs(v - last[i]));
                jumps += f == 0 ? 0f : Math.abs(v - last[i]) / (400 * 59);
                last[i] = v;
            }
        }
        look(RenderLook.LIT);
        float most = 0f;
        for (int i = 0; i < 400; i++) {
            most = Math.max(most, high[i] - low[i]);
        }
        expect(jump <= 8f && most <= 12f, String.format(Locale.ROOT, "nothing may flicker while the camera turns: %.0f "
                + "of 255 from one frame to the next (%.2f on the mean), %.0f in all", jump, jumps, most));
    }

    /** Criterion 4: with the first pass, but nothing darker, each kind of model looks as it does without. */
    private void samePicture() {
        place.clear();
        place.sun();
        place.kinds();
        picture(null);
        frame = 0f;
        place.context.renderer().lighting().contactShadows = 0f;
        float[][] eyes = {{0f, 1.6f, 5f, 0f, 0.4f, 0f}, {-3f, 0.4f, 2.5f, 1f, 0.3f, -0.5f}, {0f, 25f, 30f, 0f, 0f, 0f}};
        for (int i = 0; i < eyes.length; i++) {
            float[] e = eyes[i];
            place.look(e[0], e[1], e[2], e[3], e[4], e[5], 50f);
            occlusion().strength = 0f;
            float[] without = picture("kinds-without-" + i);
            occlusion().strength = 0.0001f;
            float[] with = picture("kinds-with-" + i);
            occlusion().strength = 1f;
            float most = 0f;
            int off = 0;
            for (int p = 0; p < with.length; p++) {
                float d = Math.abs(with[p] - without[p]);
                most = Math.max(most, d);
                off += d > 1f ? 1 : 0;
            }
            expect(off <= FEW, "the first pass alone must change no picture (" + i + "): " + off + " points, " + most
                    + " of 255 at most");
            float[] dark = picture("kinds-" + i);
            int darker = 0;
            for (int p = 0; p < dark.length; p++) {
                darker += without[p] - dark[p] > 3f ? 1 : 0;
            }
            expect(darker > 300, "with occlusion it must be darker somewhere (" + i + "): " + darker + " points");
        }
        frame = 1f / 60f;
    }

    /** Criterion 5, and a material that leaves it out. */
    private void sunOnAWall() {
        place.clear();
        place.sun();
        place.context.renderer().lighting().ambientIntensity = 0f;
        place.context.renderer().lighting().contactShadows = 0f;
        place.context.renderer().skyLight().intensity = 0f;
        place.box(0f, 1.5f, -1f, 6f, 3f, 1f);
        place.box(1f, 0.3f, 0.5f, 0.6f, 0.6f, 0.6f);
        place.look(2.5f, 1.6f, 5f, 0f, 1f, 0f, 50f);
        float[] with = picture("sun");
        occlusion().enabled = false;
        float[] without = picture("sun-without");
        occlusion().enabled = true;
        int off = 0;
        for (int i = 0; i < with.length; i++) {
            off += Math.abs(with[i] - without[i]) > 1f ? 1 : 0;
        }
        expect(off <= FEW && value(with, 0f, 0f, 2f) > 60f, "what only the sun lights must stay as bright: " + off
                + " points are not");
        place.context.renderer().skyLight().intensity = 1f;

        place.clear();
        Model left = place.model("model.box", -1f, 0.5f, 0f, "material.open", false);
        place.box(-1f, 1.5f, 0.15f, 1f, 1f, 1.3f);
        place.look(-1f, 0.6f, 5f, -1f, 0.6f, 0f, 30f);
        float open = value(picture("open-material"), -1f, 0.9f, 0.5f);
        left.material = null;
        float dark = value(picture(null), -1f, 0.9f, 0.5f);
        left.material = "material.open";
        occlusion().enabled = false;
        float none = value(picture(null), -1f, 0.9f, 0.5f);
        occlusion().enabled = true;
        expect(Math.abs(open - none) <= 1f && dark < none - 20f, "a material can leave it out: " + open + ", without "
                + none + ", with " + dark);
    }

    /** Contact shadows: under a thin thing, and none where only the surface itself is near. */
    private void contact() {
        place.clear();
        place.sun();
        occlusion().enabled = false;
        place.box(0f, 0.04f, 0f, 2f, 0.01f, 0.03f);   // a stick 3 cm above the ground
        place.box(0f, 1.5f, -3f, 8f, 3f, 1f);
        place.model("model.column", 1.5f, 0f, -1f, null, false);
        place.look(0f, 1.2f, 2.5f, 0f, 0.1f, 0f, 40f);
        place.context.renderer().lighting().shadows = true;
        place.context.renderer().lighting().shadowMapSize = 256;   // which misses the stick
        place.context.renderer().lighting().cascades = 1;
        float[] with = picture("contact");
        place.context.renderer().lighting().contactShadows = 0f;
        float[] without = picture("contact-without");
        // where the light through the stick's middle meets the ground
        float x = 0.04f * SUN.x / -SUN.y;
        float z = 0.04f * SUN.z / -SUN.y;
        float dark = value(with, x, 0f, z);
        float lit = value(without, x, 0f, z);
        expect(dark < lit - 30f, "a stick must have a shadow that the map misses: " + dark + " with, " + lit
                + " without");
        float wrong = 0f;
        for (float px = -0.8f; px < 0.8f; px += 0.05f) {
            for (float pz = 0.3f; pz < 0.8f; pz += 0.05f) {
                wrong = Math.max(wrong, value(without, px, 0f, pz) - value(with, px, 0f, pz));
            }
            for (float py = 0.5f; py < 0.7f; py += 0.05f) {
                wrong = Math.max(wrong, value(without, px, py, -2.5f) - value(with, px, py, -2.5f));
            }
        }
        expect(wrong <= 1f, "ground and wall must not shade themselves: " + wrong + " of 255");
        occlusion().enabled = true;
    }

    /** Pictures of the temple for the guide, and to look at. */
    private void temple() {
        place.temple();
        place.context.renderer().exposure().stops = 1.5f;
        place.look(2.6f, 0.9f, -9f, -0.6f, 2.6f, -30f, 58f);
        for (int i = 0; i < 60; i++) {
            game.render();
        }
        picture("temple");
        term("temple-term");
        occlusion().enabled = false;
        place.context.renderer().lighting().contactShadows = 0f;
        picture("temple-without");
    }

    /** What each part costs in the temple, by day so that the sun looks for contact shadows. */
    private void time() {
        place.temple();
        place.sun();
        IntBuffer query = BufferUtils.newIntBuffer(1);
        IntBuffer answer = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, query);
        String[] names = {"without", "first pass and contact shadows", "first pass and occlusion", "all"};
        Lighting lighting = place.context.renderer().lighting();
        for (int round = 0; round < 12; round++) {
            int kind = round % 4;
            occlusion().enabled = kind > 1;
            lighting.contactShadows = kind % 2 == 1 ? 0.2f : 0f;
            double[] card = new double[250];
            double[] processor = new double[250];
            for (int f = -30; f < 250; f++) {
                float z = Math.max(0, f) * 0.02f;
                place.look(-1.4f, 1.6f, 17f - z, 0.5f, 3.4f, -10f, 58f);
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
            System.out.printf(Locale.ROOT, "%-31s: graphics card %.2f ms median, %.2f ms 99%%; processor %.2f ms "
                    + "median%n", names[kind], card[125], card[247], processor[125]);
        }
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
