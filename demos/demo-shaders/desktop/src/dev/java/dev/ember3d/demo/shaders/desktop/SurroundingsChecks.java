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
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.ReflectionProbe;
import dev.ember3d.render.ToneMap;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * Checks the light and the reflections of the surroundings (F3-154): twelve balls against Blender's picture of them, a
 * chrome ball that goes from a red room into a blue one, a day, and a damaged sky. {@code gradlew
 * :demos:demo-shaders:desktop:runSurroundingsChecks -Pout=folder} writes pictures too; {@code -Psize=2560x1440} only
 * measures the graphics card's time.
 */
public final class SurroundingsChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    /** How far a ball may be from Blender's on the mean, of 255. */
    private static final float NEAR = 6f;
    /** The rooms are so high above the balls. */
    private static final float ROOMS = 100f;
    private static final int WALK = 100;
    private static final int WALK_FRAMES = 160;
    private static final int DAY = 300;
    private static final int DAY_FRAMES = 540;
    /** The first frames of these go from 6 to 21 o'clock, the others on at the pace of a day of two minutes. */
    private static final int FAST = 240;

    private final EmberGame game;
    private final Place place;
    private final String assets;
    private final String out;
    private final boolean timing;
    private int frame;
    private int failed;
    private final float[][] walk = new float[WALK_FRAMES][];
    private final float[][] day = new float[DAY_FRAMES][];
    private final double[] times = new double[DAY_FRAMES];
    private final IntBuffer query = BufferUtils.newIntBuffer(1);
    private final IntBuffer answer = BufferUtils.newIntBuffer(1);

    private SurroundingsChecks(EmberGame game, Place place, String assets, String out, boolean timing) {
        this.game = game;
        this.place = place;
        this.assets = assets;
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
        SurroundingsChecks checks = new SurroundingsChecks(new EmberGame(config), place, args[0], args[1], timing);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "SURROUNDINGS CHECKS PASSED"
                : "SURROUNDINGS CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    /** The balls under the sky, and far above them the two rooms. */
    private static final class Place extends Scene {

        private final Transform chrome = new Transform();

        @Override
        protected void enter(EngineContext context) {
            context.renderer().lighting().reset();
            context.renderer().lighting().shadows = false;
            context.renderer().exposure().reset().toneMap = ToneMap.NONE;
            for (int i = 0; i < 6; i++) {
                thing("metal-" + i, (i - 2.5f) * 1.15f, 0.6f, 0f, 1f, 1f, 1f);
                thing("paint-" + i, (i - 2.5f) * 1.15f, -0.6f, 0f, 1f, 1f, 1f);
            }
            room("red", -3f, -1f);
            room("blue", 3f, 1f);
            plates();
            int ball = world().create();
            chrome.scale.set(1f, 1f, 1f);
            world().add(ball, chrome);
            Model m = new Model("model.things");
            m.node = "chrome";
            world().add(ball, m);
            carry(-2f);
            look(false);
            context.renderer().environment().show("env.lamps");
        }

        /** Six metres wide and deep and four high; its side to the other room is open. */
        private void room(String color, float x, float outside) {
            thing(color, x, ROOMS - 2.1f, 0f, 6f, 0.2f, 6f);
            thing(color, x, ROOMS + 2.1f, 0f, 6f, 0.2f, 6f);
            thing(color, x, ROOMS, -3.1f, 6f, 4f, 0.2f);
            thing(color, x, ROOMS, 3.1f, 6f, 4f, 0.2f);
            thing(color, x + outside * 3.1f, ROOMS, 0f, 0.2f, 4f, 6f);
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, ROOMS, 0f);
            world().add(e, t);
            ReflectionProbe probe = new ReflectionProbe();
            probe.size.set(6f, 4f, 6f);
            world().add(e, probe);
            PointLight light = new PointLight();
            light.intensity = 12f;
            light.range = 12f;
            world().add(e, light);
        }

        /** A metal plate at the back wall of each room; they are drawn together, as one model. */
        private void plates() {
            for (float x : new float[] {-4.5f, 4.5f}) {
                int e = world().create();
                Transform t = new Transform();
                t.position.set(x, ROOMS, -2f);
                world().add(e, t);
                Model m = new Model("model.plate");
                m.instanced = true;
                world().add(e, m);
            }
        }

        private void thing(String node, float x, float y, float z, float sx, float sy, float sz) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            t.scale.set(sx, sy, sz);
            world().add(e, t);
            Model m = new Model("model.things");
            m.node = node;
            world().add(e, m);
        }

        void carry(float x) {
            chrome.position.set(x, ROOMS, 0f);
        }

        void look(boolean rooms) {
            PerspectiveCamera camera = context().renderer().camera();
            float x = rooms ? chrome.position.x : 0f;
            camera.fieldOfView = rooms ? 50f : 20f;
            camera.near = 0.1f;
            camera.far = 200f;
            camera.position.set(x, rooms ? ROOMS : 0f, rooms ? 2.5f : 12f);
            camera.up.set(0f, 1f, 0f);
            camera.lookAt(x, rooms ? ROOMS : 0f, 0f);
            camera.update();
        }
    }

    @Override
    public void create() {
        Gdx.gl30.glGenQueries(1, query);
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
        frame++;
        if (timing) {
            time();
            return;
        }
        before();
        game.render();
        after();
    }

    private void before() {
        if (frame == 30) {
            game.context().renderer().environment().show("env.damaged");
        } else if (frame >= WALK && frame < WALK + WALK_FRAMES) {
            place.carry(walked(frame - WALK));
            place.look(true);
        } else if (frame == DAY - 20) {
            place.look(false);
            game.context().renderer().environment().show("env.day");
        } else if (frame >= DAY && frame < DAY + DAY_FRAMES) {
            game.context().renderer().environment().setHour(hour(frame - DAY));
        }
    }

    private static float walked(int step) {
        return -2f + 4f * step / (WALK_FRAMES - 1);
    }

    private static float hour(int step) {
        return step < FAST ? 6f + 15f * step / FAST : 21f + 24f * (step - FAST) / (120 * 60);
    }

    private void after() {
        if (frame == 25) {
            compare(pixels("balls"));
        } else if (frame == 60) {
            int[] sky = at(pixels("damaged"), 640, 700);
            expect(sky[2] > sky[0] + 40 && sky[2] > 150, "a damaged picture must leave a drawn sky: " + text(sky));
        } else if (frame >= WALK && frame < WALK + WALK_FRAMES) {
            int step = frame - WALK;
            int[] shown = read();
            walk[step] = mean(shown, WIDTH / 2, HEIGHT / 2, 60);
            if (step == 0) {
                float[] plate = mean(shown, 211, HEIGHT / 2, 20);
                expect(plate[0] > plate[2] * 1.5f, "the plate in the red room must be red: " + Arrays.toString(plate));
            } else if (step == WALK_FRAMES - 1) {
                float[] plate = mean(shown, 1069, HEIGHT / 2, 20);
                expect(plate[2] > plate[0] * 1.5f, "the plate in the blue room must be blue: "
                        + Arrays.toString(plate));
            }
            if (step % 53 == 0) {
                picture("walk-" + step);
            }
            if (step == WALK_FRAMES - 1) {
                walked();
            }
        } else if (frame >= DAY && frame < DAY + DAY_FRAMES) {
            day[frame - DAY] = mean(read(), 640 + 492, 360 + 103, 40);   // the matt metal ball
            if ((frame - DAY) % 179 == 0) {
                picture("day-" + (frame - DAY));
            }
        } else if (frame == DAY + DAY_FRAMES) {
            day();
            Gdx.app.exit();
        }
    }

    /** 1: each ball is like Blender's. */
    private void compare(int[] ours) {
        Pixmap p = new Pixmap(Gdx.files.absolute(assets + "/blender.png"));
        for (int row = 0; row < 2; row++) {
            for (int i = 0; i < 6; i++) {
                int cx = Math.round(640 + (i - 2.5f) * 195.7f);
                int cy = 360 + (row == 0 ? 102 : -102);
                double sum = 0;
                double[] signed = new double[3];
                int count = 0;
                for (int y = -78; y <= 78; y++) {
                    for (int x = -78; x <= 78; x++) {
                        if (x * x + y * y > 78 * 78) {
                            continue;
                        }
                        int[] a = at(ours, cx + x, cy + y);
                        int b = p.getPixel(cx + x, HEIGHT - 1 - cy - y);
                        for (int c = 0; c < 3; c++) {
                            int d = a[c] - (b >> 24 - 8 * c & 255);
                            sum += Math.abs(d);
                            signed[c] += d;
                        }
                        count++;
                    }
                }
                float off = (float) (sum / count / 3);
                expect(off <= NEAR, String.format(java.util.Locale.ROOT,
                        "%s of roughness %.1f must look like Blender's: %.1f of 255 off (%.1f %.1f %.1f)",
                        row == 0 ? "metal" : "paint", i * 0.2f, off, signed[0] / count, signed[1] / count,
                        signed[2] / count));
            }
        }
        p.dispose();
    }

    /** 2: red to blue over the margin of a metre, in small steps. */
    private void walked() {
        float[] red = walk[0];
        float[] blue = walk[WALK_FRAMES - 1];
        expect(red[0] > red[2] * 1.5f && blue[2] > blue[0] * 1.5f, "the ball must be red, then blue: "
                + Arrays.toString(red) + " to " + Arrays.toString(blue));
        float whole = Math.abs(red[0] - blue[0]) + Math.abs(red[2] - blue[2]);
        float most = 0f;
        float outside = 0f;
        for (int i = 1; i < WALK_FRAMES; i++) {
            float step = Math.abs(walk[i][0] - walk[i - 1][0]) + Math.abs(walk[i][2] - walk[i - 1][2]);
            most = Math.max(most, step);
            if (Math.abs(walked(i)) > 0.55f) {
                outside = Math.max(outside, step);
            }
        }
        // 40 steps lie in the margin; colours of the screen change faster where they are dark
        expect(most < whole * 0.12f, "no step may be a jump: " + most + " of " + whole);
        expect(outside < whole * 0.02f, "outside the margin it must keep its colour: " + outside + " of " + whole);
    }

    /** 3: the light follows the day's sky without a jump. */
    private void day() {
        float most = 0f;
        for (int i = FAST + 20; i < DAY_FRAMES; i++) {
            most = Math.max(most, Math.abs(day[i][0] - day[i - 1][0]) + Math.abs(day[i][2] - day[i - 1][2]));
        }
        float[] morning = day[0];
        float[] noon = day[FAST * 6 / 15];
        float[] night = day[DAY_FRAMES - 1];
        System.out.println("matt metal in the morning " + Arrays.toString(morning) + ", at noon "
                + Arrays.toString(noon) + ", at night " + Arrays.toString(night));
        expect(noon[2] > morning[2] + 10f && night[0] < noon[0] * 0.5f, "the light must go with the day");
        expect(most < 2f, "the light must not jump in a day of two minutes: " + most);
    }

    /**
     * What the graphics card takes: the balls under a sky that stays, and under one that changes in every frame, by
     * turns; and how long the longest frame of the day is.
     */
    private void time() {
        int round = frame / 400;
        boolean moving = round % 2 == 1;
        if (frame > 5 && frame % 400 == 6) {
            game.context().renderer().environment().show(moving ? "env.day" : "env.noon");
        }
        if (moving && frame % 400 > 6) {
            game.context().renderer().environment().setHour(17f + round / 2 + 24f * (frame % 400) / (120 * 60));
        }
        long start = System.nanoTime();
        Gdx.gl30.glBeginQuery(TIME_ELAPSED, query.get(0));
        game.render();
        Gdx.gl30.glEndQuery(TIME_ELAPSED);
        Gdx.gl30.glGetQueryObjectuiv(query.get(0), RESULT, answer);
        double whole = (System.nanoTime() - start) / 1e6;
        int at = frame % 400 - 100;
        if (at < 0) {
            return;
        }
        times[at] = (answer.get(0) & 0xffffffffL) / 1e6;
        wholes[at] = whole;
        if (at == 299) {
            Arrays.sort(times, 0, 300);
            Arrays.sort(wholes);
            // the card's time also has its waiting, when the driver hands it the first half of a frame early
            System.out.printf("%s: %.3f ms median on the graphics card; whole frames %.2f ms median, %.2f ms 90%%, "
                    + "%.2f ms 99%%, %.2f ms at most%n", moving ? "a sky that changes" : "a sky that stays  ",
                    times[150], wholes[150], wholes[270], wholes[297], wholes[299]);
            if (round == 7) {
                probes();
                Gdx.app.exit();
            }
        }
    }

    /** The two rooms' pictures again, with shaders that are there: this is what a map's loading takes. */
    private void probes() {
        double[] all = new double[9];
        for (int i = 0; i < all.length; i++) {
            game.render();
            Gdx.gl.glFinish();
            game.context().renderer().skyLight().refresh();
            long start = System.nanoTime();
            game.render();
            Gdx.gl.glFinish();
            all[i] = (System.nanoTime() - start) / 1e6;
        }
        Arrays.sort(all);
        System.out.printf("a frame that takes the pictures of two probes: %.1f ms median, %.1f ms at most%n", all[4],
                all[8]);
    }

    /** From the start of a frame until the card is done with it, in milliseconds. */
    private final double[] wholes = new double[300];

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }

    private static float[] mean(int[] pixels, int cx, int cy, int radius) {
        float[] sum = new float[3];
        int count = 0;
        for (int y = cy - radius; y <= cy + radius; y += 3) {
            for (int x = cx - radius; x <= cx + radius; x += 3) {
                int[] c = at(pixels, x, y);
                for (int i = 0; i < 3; i++) {
                    sum[i] += c[i];
                }
                count++;
            }
        }
        for (int i = 0; i < 3; i++) {
            sum[i] /= count;
        }
        return sum;
    }

    /** The colour at a place counted from the lower left corner. */
    private static int[] at(int[] pixels, int x, int y) {
        int p = pixels[y * WIDTH + x];
        return new int[] {p >> 16 & 255, p >> 8 & 255, p & 255};
    }

    private static String text(int[] c) {
        return Arrays.toString(c);
    }

    private int[] pixels(String name) {
        picture(name);
        return read();
    }

    private static int[] read() {
        byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, false);
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = (b[i * 4] & 255) << 16 | (b[i * 4 + 1] & 255) << 8 | b[i * 4 + 2] & 255;
        }
        return pixels;
    }

    private void picture(String name) {
        Pixmap p = Pixmap.createFromFrameBuffer(0, 0, WIDTH, HEIGHT);
        PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/surroundings-" + name + ".png", Files.FileType.Absolute), p,
                6, true);
        p.dispose();
    }

    @Override
    public void dispose() {
        game.dispose();
    }
}
