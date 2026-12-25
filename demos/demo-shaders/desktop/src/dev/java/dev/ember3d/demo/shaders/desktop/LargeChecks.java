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
import dev.ember3d.animation.Animator;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DetailLevels;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.Renderer;
import dev.ember3d.render.ToneMap;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * Checks large scenes (F3-159) in 100 rooms with 3000 things and 5 million triangles: that walls hide things without a
 * change in the picture, that joined models look as single ones, and the passing between two levels of detail. {@code
 * gradlew :demos:demo-shaders:desktop:runLargeChecks -Pout=folder} writes pictures too; {@code -Psize=2560x1440} only
 * measures the time. Its assets are written by {@code make_large.py}.
 */
public final class LargeChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    /** Rooms along each side, and metres of one. */
    private static final int ROOMS = 10;
    private static final float ROOM = 8f;
    private static final int RUN = 150;

    private final EmberGame game;
    private final Place place;
    private final String out;
    private final boolean timing;
    private final boolean film;
    private int failed;
    /** False: what is hidden is drawn all the same, but as late as if it were not. */
    private static boolean leaveOut = true;

    private LargeChecks(EmberGame game, Place place, String out, boolean timing, boolean film) {
        this.game = game;
        this.place = place;
        this.out = out;
        this.timing = timing;
        this.film = film;
    }

    public static void main(String[] args) {
        boolean lowPoly = args[2].equals("LOW_POLY");
        boolean film = args[2].equals("film");
        boolean timing = !lowPoly && !film && !args[2].isEmpty();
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
        config.drawIfSeen = query -> {
            if (leaveOut) {
                DesktopGraphics.drawIfSeen(query);
            }
        };
        DesktopGraphics.configure(window, config);
        LargeChecks checks = new LargeChecks(new EmberGame(config), place, args[1], timing, film);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "LARGE CHECKS PASSED" : "LARGE CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    private static final class Place extends Scene {

        private EngineContext context;
        private final IntArray made = new IntArray();
        private boolean levels = true;
        /** Five of six urns are instanced, as a map should have them. */
        private boolean instanced;

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
        }

        private World things() {
            return world();
        }

        private void clear() {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            Lighting l = context.renderer().lighting().reset();
            l.ambientIntensity = 0.8f;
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

        private int model(String asset, float x, float y, float z, float w, float h, float d) {
            int e = entity(x, y, z);
            world().get(e, Transform.class).scale.set(w, h, d);
            world().add(e, new Model(asset));
            return e;
        }

        private int fixed(String asset, float x, float y, float z, float w, float h, float d) {
            int e = model(asset, x, y, z, w, h, d);
            world().get(e, Model.class).fixed = true;
            return e;
        }

        private void sun() {
            int e = entity(0f, 0f, 0f);
            world().get(e, Transform.class).rotation.setFromCross(Vector3.Z, new Vector3(-0.5f, -1f, 0.35f).nor());
            DirectionalLight sun = new DirectionalLight();
            sun.intensity = 2f;
            world().add(e, sun);
        }

        /**
         * Rooms with a doorway in every wall: 3000 things, 600 of them urns. No two surfaces lie in one plane: there the
         * one that is drawn first would win, and what is hidden is drawn later.
         */
        private void rooms() {
            clear();
            sun();
            MathUtils.random.setSeed(7);
            for (int i = 0; i < ROOMS * ROOMS; i++) {
                float x = i % ROOMS * ROOM;
                float z = i / ROOMS * ROOM;
                fixed("model.stone", x, -0.1f - (i % ROOMS + i / ROOMS) % 2 * 0.01f, z, ROOM, 0.2f, ROOM);
                for (int side = 0; side < 2; side++) {   // two walls each; the neighbours have the others
                    for (int part = 0; part < 3; part++) {
                        float along = part == 0 ? -2.4f : part == 1 ? 2.4f : 0f;
                        float w = part == 2 ? 1.7f : 3.2f;
                        float y = part == 2 ? 2.75f : 1.6f;
                        float h = (part == 2 ? 0.87f : 3.2f) - side * 0.05f;
                        float thick = part == 2 ? 0.17f : 0.2f;
                        if (side == 0) {
                            fixed("model.plaster", x + along, y, z - ROOM / 2, w, h, thick);
                        } else {
                            fixed("model.plaster", x - ROOM / 2, y, z + along, thick, h, w);
                        }
                    }
                }
                for (int j = 0; j < 17; j++) {
                    float s = MathUtils.random(0.2f, 0.6f);
                    int e = fixed(j % 2 == 0 ? "model.wood" : "model.stone", x + MathUtils.random(-3.4f, 3.4f), s / 2,
                            z + MathUtils.random(-3.4f, 3.4f), s, s, s);
                    world().get(e, Transform.class).rotation.set(Vector3.Y, MathUtils.random(360f));
                }
                for (int j = 0; j < 6; j++) {
                    int e = model("model.urn", x + (j % 3 - 1) * 2.8f, 0f, z + (j < 3 ? -3f : 3f), 1f, 1.1f, 1f);
                    things().get(e, Model.class).instanced = instanced && j > 0;
                    if (levels) {
                        world().add(e, new DetailLevels("model.urn.middle", "model.urn.far"));
                    }
                }
            }
        }

        private void look(float x, float y, float z, float yaw, float pitch, float fieldOfView) {
            PerspectiveCamera c = context.renderer().camera();
            c.fieldOfView = fieldOfView;
            c.near = 0.05f;
            c.far = 200f;
            c.position.set(x, y, z);
            c.direction.set(MathUtils.sinDeg(yaw) * MathUtils.cosDeg(pitch), MathUtils.sinDeg(pitch),
                    MathUtils.cosDeg(yaw) * MathUtils.cosDeg(pitch));
            c.up.set(Vector3.Y);
            c.normalizeUp();
            c.update();
        }

        /** A walk through doorways and round the edges of walls, with quick turns, and a leap into another room. */
        private void walk(int f) {
            float t = f / 60f;
            if (f < 50) {          // close by the edge of a doorway, 6 m/s
                look(33.2f, 1.6f, 24f + t * 6f, 70f, 0f, 65f);
            } else if (f < 80) {   // half a turn in half a second
                look(33.2f, 1.6f, 29f, 70f + (f - 50) * 6f, 0f, 65f);
            } else if (f < 110) {  // sideways out from behind a wall
                look(30f + (f - 80) * 0.12f, 1.6f, 27.6f, 0f, -5f, 65f);
            } else if (f < 130) {
                look(56f, 1.6f, 56f, 200f + f * 3f, 0f, 65f);
            } else {               // up over the walls
                look(56f, 1.6f + (f - 130) * 0.2f, 56f, 220f, -20f, 65f);
            }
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
        if (film) {
            film();
        } else if (timing) {
            time();
        } else {
            settings(false, 1);
            walls();
            joined();
            leaves();
            passing();
            pose();
        }
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    private Renderer renderer() {
        return place.context.renderer();
    }

    private void settings(boolean queries, int samples) {
        GraphicsSettings g = renderer().graphics();
        g.occlusionQueries = queries;
        g.samples = samples;
        g.fxaa = false;
        renderer().setGraphicsLevel(renderer().graphicsLevel());
    }

    private byte[] shot(String name) {
        byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, false);
        for (int i = 3; i < b.length; i += 4) {
            b[i] = (byte) 255;
        }
        if (name != null) {
            Pixmap p = new Pixmap(WIDTH, HEIGHT, Pixmap.Format.RGBA8888);
            p.getPixels().put(b).rewind();
            PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/large-" + name + ".png", Files.FileType.Absolute), p, 6,
                    true);
            p.dispose();
        }
        return b;
    }

    /** Points that differ by more than {@code by} of 255 in a colour. */
    private static int differ(byte[] a, byte[] b, int by) {
        int n = 0;
        for (int i = 0; i < a.length; i += 4) {
            boolean other = false;
            for (int c = 0; c < 3; c++) {
                other |= Math.abs((a[i + c] & 255) - (b[i + c] & 255)) > by;
            }
            n += other ? 1 : 0;
        }
        return n;
    }

    /** How many points differ, and the first of them. */
    private static String where(byte[] a, byte[] b) {
        String first = null;
        for (int i = 0; i < a.length && first == null; i += 4) {
            if (a[i] != b[i] || a[i + 1] != b[i + 1] || a[i + 2] != b[i + 2]) {
                first = " points, the first at " + i / 4 % WIDTH + ", " + i / 4 / WIDTH + " from below: " + (a[i] & 255)
                        + " " + (a[i + 1] & 255) + " " + (a[i + 2] & 255) + " became " + (b[i] & 255) + " "
                        + (b[i + 1] & 255) + " " + (b[i + 2] & 255);
            }
        }
        return differ(a, b, 0) + first;
    }

    /**
     * Criteria 1 and 2. Every picture of the walk must be the same whether the GPU leaves out what is hidden or draws it
     * at the same point of the frame. Against pictures in which it is not even asked, single points may differ: where the
     * edges of two walls meet, the one that is drawn first wins.
     */
    private void walls() {
        place.rooms();   // once: what is made anew is drawn in another order
        for (int samples = 1; samples <= 4; samples += 3) {
            byte[][] all = new byte[RUN][];   // the pictures of the walk in which all is drawn
            byte[][] plain = new byte[RUN][];
            int late = 0;
            int other = 0;
            int most = 0;
            int hidden = 0;
            for (int kind = 0; kind < 3; kind++) {
                settings(kind > 0, samples);
                leaveOut = kind == 2;
                // the first frames find out what is hidden; the same number of frames after each other in every run
                for (int f = RUN - 192; f < RUN; f++) {
                    place.walk(Math.max(0, f));
                    Gdx.gl.glFinish();   // the answers come after the same number of frames in every run
                    game.render();
                    if (f < 0) {
                        continue;
                    }
                    byte[] now = shot(samples == 1 && kind == 2 && f % 40 == 20 ? "walk-" + f : null);
                    if (kind == 0) {
                        plain[f] = now;
                    } else if (kind == 1) {
                        all[f] = now;
                        late = Math.max(late, differ(plain[f], now, 0));
                    } else if (!Arrays.equals(all[f], now)) {
                        other++;
                        System.out.println("      picture " + f + ": " + where(all[f], now));
                    }
                    most = Math.max(most, renderer().hiddenLastFrame());
                    hidden += renderer().hiddenLastFrame() > 0 ? 1 : 0;
                }
            }
            System.out.println("      " + samples + " samples: at most " + most + " things hidden, in " + hidden + " of "
                    + RUN * 2 + " frames; " + other + " pictures differ; " + late + " points at most from the order alone");
            expect(other == 0 && late < 30, "walls may hide things without a change in any picture");
            leaveOut = true;
            expect(most > 20 && hidden > RUN, "and they must hide some");
        }
        settings(false, 1);
    }

    /** Criterion 4: joined models look as they do one by one. */
    private void joined() {
        byte[][] p = new byte[2][];
        int[] calls = new int[2];
        for (int kind = 0; kind < 2; kind++) {
            renderer().setJoinFixed(kind == 1);
            place.rooms();
            place.look(28f, 14f, 18f, 20f, -35f, 65f);
            game.render();
            game.render();
            p[kind] = shot(kind == 0 ? "single" : "joined");
            calls[kind] = renderer().renderCallsLastFrame();
        }
        int differ = differ(p[0], p[1], 3);
        System.out.println("      " + calls[0] + " draw calls one by one, " + calls[1] + " joined ("
                + renderer().joinedLastFrame() + " things); " + differ + " points differ");
        expect(renderer().joinedLastFrame() > 2390 && calls[1] < calls[0] / 2, "fixed models must be joined");
        expect(differ < WIDTH * HEIGHT / 2000, "and look the same");
    }

    /** Criterion 5: one that moves is drawn where it is, at once. */
    private void leaves() {
        byte[][] p = new byte[2][];
        for (int kind = 0; kind < 2; kind++) {
            renderer().setJoinFixed(kind == 1);
            place.rooms();
            place.look(28f, 14f, 18f, 20f, -35f, 65f);
            game.render();
            for (int i = 0; i < place.made.size; i += 7) {
                Model m = place.things().get(place.made.get(i), Model.class);
                if (m != null && m.fixed) {
                    place.things().get(place.made.get(i), Transform.class).position.y += 0.7f;
                }
            }
            for (int f = 0; f < 40; f++) {   // the camera stands still, and so must they in the end
                game.render();
            }
            p[kind] = shot(kind == 0 ? null : "moved");
        }
        int differ = differ(p[0], p[1], 3);
        System.out.println("      after moving some, " + renderer().joinedLastFrame() + " are joined; " + differ
                + " points differ");
        expect(renderer().joinedLastFrame() < 2400 && renderer().joinedLastFrame() > 1500
                && differ < WIDTH * HEIGHT / 2000, "a fixed model that moves must be seen where it is");
    }

    /** Half way from one level to the next there is no hole in the model, instanced or not. */
    private void passing() {
        for (int kind = 0; kind < 2; kind++) {
            place.clear();
            int sky = place.model("model.stone", 0f, 0f, 20f, 60f, 40f, 1f);
            boolean lowPoly = renderer().qualityTier() == QualityTier.LOW_POLY;
            place.things().get(sky, Model.class).material = "material.bright";
            int urn = place.model("model.urn", 0f, 0f, 5f, 1f, 1f, 1f);
            place.things().get(urn, Model.class).instanced = kind == 1;
            DetailLevels d = new DetailLevels("model.urn.middle", "model.urn.far");
            d.middleBelow = 0.01f;
            place.things().add(urn, d);
            place.look(0f, 0.5f, 0f, 0f, 0f, 30f);
            game.render();
            game.render();
            byte[] before = shot(null);
            d.middleBelow = 1f;
            d.farBelow = 0f;
            int holes = 0;
            int changed = 0;
            for (int f = 0; f < 14; f++) {
                game.render();
                byte[] now = shot(f == 6 ? "passing-" + (kind == 0 ? "single" : "instanced") : null);
                holes += brighter(before, now);
                changed += f == 6 ? differ(before, now, 0) : 0;
            }
            byte[] after = shot(null);
            System.out.println("      " + (kind == 0 ? "a single model" : "an instanced model") + ": " + holes
                    + " holes in 14 frames, " + changed + " points another half way, " + differ(before, after, 0)
                    + " in the end" + (lowPoly ? " (LOW_POLY)" : ""));
            expect(d.level == 1 && holes == 0 && changed > 0 && changed < differ(before, after, 0),
                    "one level must pass into the next without holes");
        }
    }

    /** Points well inside the urn, 60 around its middle, through which the bright wall behind it is seen. */
    private static int brighter(byte[] before, byte[] now) {
        int n = 0;
        for (int y = HEIGHT / 2 - 60; y < HEIGHT / 2 + 60; y++) {
            for (int x = WIDTH / 2 - 60; x < WIDTH / 2 + 60; x++) {
                int i = (y * WIDTH + x) * 4 + 2;   // blue, of which clay has little
                n += (now[i] & 255) > (before[i] & 255) + 60 ? 1 : 0;
            }
        }
        return n;
    }

    /** Criterion 3, to be looked at: 8 s of walking up to a row of urns and back, which change at 10 m. */
    private void film() {
        settings(true, 4);
        place.clear();
        place.sun();
        place.model("model.stone", 0f, -0.1f, 0f, 40f, 0.1f, 40f);
        for (int i = 0; i < 5; i++) {
            int urn = place.model("model.urn", (i - 2) * 1.6f, 0f, 0f, 1f, 1f, 1f);
            place.things().get(urn, Transform.class).rotation.set(Vector3.Y, i * 70f);
            DetailLevels d = new DetailLevels("model.urn.middle", "model.urn.far");
            d.middleBelow = 0.2f;   // about 10 m away
            d.farBelow = 0f;
            place.things().add(urn, d);
        }
        int was = 0;
        for (int f = -10; f < 480; f++) {
            place.look(0f, 1.6f, -10f + 2.5f * MathUtils.sin(Math.max(0, f) * MathUtils.PI2 / 480f), 0f, -5f, 40f);
            game.render();
            if (f >= 0) {
                shot(String.format(java.util.Locale.ROOT, "film-%03d", f));
            }
            int simpler = 0;
            for (int i = 0; i < place.made.size; i++) {
                DetailLevels d = place.things().get(place.made.get(i), DetailLevels.class);
                simpler += d == null ? 0 : d.level;
            }
            if (simpler != was) {
                System.out.println("      film: " + simpler + " of 5 urns are simpler ones from picture " + f + ", "
                        + -renderer().camera().position.z + " m away");
                was = simpler;
            }
        }
    }

    /** An animated model and its simpler one, here the same, must be in the same pose. */
    private void pose() {
        byte[][] p = new byte[3][];
        for (int kind = 0; kind < 3; kind++) {
            place.clear();
            place.sun();
            int e = place.model("model.column", 0f, 0f, 5f, 1f, 1f, 1f);
            Animator a = new Animator("bend");
            a.paused = kind == 2;
            place.things().add(e, a);
            if (kind == 1) {
                DetailLevels d = new DetailLevels("model.column.middle", null);
                d.middleBelow = 1f;
                place.things().add(e, d);
            }
            place.look(0f, 1f, 0f, 0f, 0f, 35f);
            for (int f = 0; f < 32; f++) {
                game.render();
            }
            p[kind] = shot(kind == 1 ? "pose" : null);
        }
        int differ = differ(p[0], p[1], 1);
        System.out.println("      " + differ + " points differ from its own model, " + differ(p[0], p[2], 1)
                + " from one at rest");
        expect(differ == 0 && differ(p[0], p[2], 1) > 1000, "the simpler model must take the pose of its own");
    }

    /** What each part of it saves, in the walk. */
    private void time() {
        IntBuffer query = BufferUtils.newIntBuffer(1);
        IntBuffer answer = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, query);
        String[] names = {"nothing", "walls", "joined", "joined, walls", "joined, levels", "joined, levels, walls",
            "all, urns instanced"};
        for (int kind = 0; kind < names.length; kind++) {
            boolean all = names[kind].startsWith("all");
            settings(all || names[kind].contains("walls"), 4);
            renderer().setJoinFixed(all || names[kind].contains("joined"));
            place.levels = all || names[kind].contains("levels");
            place.instanced = all;
            place.rooms();
            place.walk(0);
            long start = System.nanoTime();
            game.render();
            double first = (System.nanoTime() - start) / 1e6;
            double[] processor = new double[RUN * 2];
            double[] card = new double[RUN * 2];
            int calls = 0;
            for (int f = -60; f < RUN * 2; f++) {
                place.walk(Math.max(0, f) % 130);
                Gdx.gl30.glBeginQuery(TIME_ELAPSED, query.get(0));
                start = System.nanoTime();
                game.render();
                double took = (System.nanoTime() - start) / 1e6;
                Gdx.gl30.glEndQuery(TIME_ELAPSED);
                Gdx.gl30.glGetQueryObjectuiv(query.get(0), RESULT, answer);
                if (f >= 0) {
                    processor[f] = took;
                    card[f] = (answer.get(0) & 0xffffffffL) / 1e6;
                    calls = Math.max(calls, renderer().renderCallsLastFrame());
                }
            }
            Arrays.sort(processor);
            Arrays.sort(card);
            System.out.printf(Locale.ROOT, "%-22s: processor %.2f ms median, %.2f ms 99%%; graphics card %.2f ms, %.2f; "
                    + "at most %d draw calls, %d hidden; first frame %.0f ms%n", names[kind], processor[RUN],
                    processor[RUN * 2 - 4], card[RUN], card[RUN * 2 - 4], calls, renderer().hiddenLastFrame(), first);
        }
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
