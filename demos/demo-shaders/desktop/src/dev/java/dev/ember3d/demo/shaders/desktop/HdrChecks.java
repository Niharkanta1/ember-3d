package dev.ember3d.demo.shaders.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.shaders.ShadersDemo;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.Exposure;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.ToneMap;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * Checks light that is brighter than white (F3-153) on the SEMIREALISTIC tier: a yard with a white wall in the sun and
 * a lamp, and a dark hall. {@code gradlew :demos:demo-shaders:desktop:runHdrChecks -Pout=folder} writes pictures too;
 * {@code -Psize=2560x1440} only measures the graphics card's time.
 */
public final class HdrChecks extends ApplicationAdapter {

    private static final int WALL_X = -3;
    private static final int LAMP_X = 3;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;

    private final EmberGame game;
    private final String out;
    private final boolean timing;
    private final Yard yard;
    private int frame;
    private int failed;

    private int[] plain;
    private int[] uiBefore;
    private final float[] brightness = new float[240];
    private final IntBuffer query = BufferUtils.newIntBuffer(1);
    private final IntBuffer answer = BufferUtils.newIntBuffer(1);
    private final double[] times = new double[300];

    private HdrChecks(EmberGame game, Yard yard, String out, boolean timing) {
        this.game = game;
        this.yard = yard;
        this.out = out;
        this.timing = timing;
    }

    public static void main(String[] args) {
        String[] size = (args.length > 1 && !args[1].isEmpty() ? args[1] : "1280x720").split("x");
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
        window.setDecorated(false);
        window.setInitialVisible(false);
        window.useVsync(false);
        EngineConfig config = ShadersDemo.config(false);
        config.devMode = true;
        config.debugOverlayVisibleAtStart = false;
        config.qualityTier = QualityTier.SEMIREALISTIC;
        Yard yard = new Yard();
        config.firstScene = () -> yard;
        DesktopGraphics.configure(window, config);
        HdrChecks checks = new HdrChecks(new EmberGame(config), yard, args[0], args.length > 1 && !args[1].isEmpty());
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "HDR CHECKS PASSED" : "HDR CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    /** A white wall and a lamp under the sun; a closed hall far away, with a weak light in it. */
    private static final class Yard extends Scene {

        PostEffect glow;

        @Override
        protected void enter(EngineContext context) {
            Lighting lighting = context.renderer().lighting();
            lighting.reset();
            String white = "material.wall";
            context.renderer().materials().get(white).set("tinted", 1f);
            context.renderer().materials().get("material.glow").set("emission", new Color(1f, 0.35f, 0.1f, 1f))
                    .set("emissionStrength", 20f);
            box(white, 0f, -1f, 0f, 40f, 1f, 40f, 0.25f);
            box(white, WALL_X, 0f, 0f, 3f, 3f, 0.3f, 1f);
            box("material.glow", LAMP_X, 1.2f, 0f, 0.4f, 0.4f, 0.4f, 1f);
            // the hall: six sides that keep the sun out, with nothing but ambient light on dark walls
            for (float[] side : new float[][] {{0f, -1f, 0f, 10f, 1f, 10f}, {0f, 5f, 0f, 10f, 1f, 10f},
                {-5f, 0f, 0f, 1f, 5f, 10f}, {5f, 0f, 0f, 1f, 5f, 10f}, {0f, 0f, -5f, 10f, 5f, 1f},
                {0f, 0f, 5f, 10f, 5f, 1f}}) {
                box(white, 100f + side[0], side[1], side[2], side[3], side[4], side[5], 0.03f);
            }
            glow = context.renderer().postEffects().add("ember.glow");
            Table panel = new Table();
            panel.setBackground(ui().skin().newDrawable("white", 0.2f, 0.6f, 0.9f, 1f));
            ui().root().bottom().left().add(panel).size(120f, 60f);
            look(false);
        }

        private void box(String material, float x, float y, float z, float sx, float sy, float sz, float grey) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            t.scale.set(sx, sy, sz);
            world().add(e, t);
            Model m = new Model("model.crate");
            m.material = material;
            m.tint.r = tint(grey, 0.75f);
            m.tint.g = tint(grey, 0.5f);
            m.tint.b = tint(grey, 0.25f);
            world().add(e, m);
        }

        /** What turns a part of the crate's brown into a grey; below 1 a tint is a colour of the screen. */
        private static float tint(float grey, float brown) {
            float by = grey / brown;
            return by < 1f ? (float) Math.pow(by, 1 / 2.2) : by;
        }

        void look(boolean hall) {
            PerspectiveCamera camera = context().renderer().camera();
            camera.position.set(hall ? 100f : 0f, 1.6f, hall ? 4f : 8f);
            camera.up.set(0f, 1f, 0f);
            camera.lookAt(hall ? 100f : 0f, 1.6f, 0f);
            camera.update();
        }
    }

    @Override
    public void create() {
        Graphics real = Gdx.graphics;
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
        } else {
            before();
            game.render();
            after();
        }
    }

    private Exposure exposure() {
        return game.context().renderer().exposure();
    }

    private void before() {
        if (frame < 5) {
            return;
        }
        switch (frame) {
            case 10 -> yard.glow.enabled = false;
            case 20 -> yard.glow.enabled = true;
            case 30 -> exposure().toneMap = ToneMap.FILMIC;
            case 40 -> exposure().toneMap = ToneMap.NONE;
            case 50 -> {
                exposure().reset();
                exposure().table = "texture.table-cold";
            }
            case 60 -> {
                exposure().reset();
                exposure().stops = -1f;
            }
            case 70 -> {
                exposure().reset().automatic = true;
                yard.glow.enabled = false;
                yard.look(true);
            }
            case 400 -> yard.look(false);
            default -> { }
        }
    }

    private void after() {
        switch (frame) {
            case 9 -> picture("neutral");
            case 19 -> {
                plain = pixels("neutral-no-glow");
                uiBefore = at(plain, 30, 30);
            }
            case 29 -> {
                int[] glowing = pixels("glow");
                // 1: the lamp shines beyond its edge and stays orange; the wall does not shine
                int[] halo = at(glowing, 905, 344);
                int[] was = at(plain, 905, 344);
                expect(halo[0] > was[0] + 40 && halo[0] > halo[2] + 20,
                        "the lamp must shine beyond its edge: " + text(was) + " to " + text(halo));
                int[] lamp = at(glowing, 875, 344);
                expect(lamp[0] > lamp[1] + 10 && lamp[1] > lamp[2], "the lamp must stay orange: " + text(lamp));
                int[] wall = at(glowing, 400, 440);
                expect(wall[0] > 200, "the wall must be bright: " + text(wall));
                int most = 0;
                for (int x = 180; x < 640; x += 5) {
                    for (int y = 560; y < 700; y += 5) {
                        int[] a = at(glowing, x, y);
                        int[] b = at(plain, x, y);
                        most = Math.max(most, a[0] - b[0]);
                    }
                }
                expect(most <= 2, "the white wall must not shine: " + most);
            }
            case 39 -> ui(pixels("filmic"), "FILMIC");
            case 49 -> ui(pixels("none"), "NONE");
            case 59 -> {
                int[] cold = pixels("table");
                ui(cold, "a table");
                yard.glow.enabled = true;
            }
            case 69 -> ui(pixels("darker"), "a stop less");
            case 399 -> picture("hall");
            case 401 -> picture("yard-at-once");
            case 700 -> {
                picture("yard-settled");
                settled();
                Gdx.app.exit();
            }
            default -> { }
        }
        if (frame >= 400 && frame < 400 + brightness.length) {
            brightness[frame - 400] = mean();
        }
    }

    /** 2: settled within two seconds, and never back. */
    private void settled() {
        float end = brightness[brightness.length - 1];
        float start = brightness[0];
        int at = brightness.length - 1;
        while (at > 0 && Math.abs(brightness[at - 1] - end) < 2f) {
            at--;
        }
        System.out.printf("mean brightness of the yard: %.1f at once, %.1f at the end, settled after %.2f s%n", start,
                end, at / 60f);
        expect(start > end + 20f, "it must be too bright at first");
        expect(at <= 120, "it must settle within 2 s");
        float back = 0f;
        for (int i = 1; i < brightness.length; i++) {
            back = Math.max(back, brightness[i] - brightness[i - 1]);
        }
        expect(back < 0.6f, "it must not swing back: " + back);
    }

    private static float mean() {
        byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, 1280, 720, false);
        long sum = 0;
        for (int i = 0; i < b.length; i += 4 * 37) {
            sum += (b[i] & 255) + (b[i + 1] & 255) + (b[i + 2] & 255);
        }
        return sum / 3f / ((b.length + 4 * 37 - 1) / (4 * 37));
    }

    private void ui(int[] pixels, String what) {
        expect(Arrays.equals(uiBefore, at(pixels, 30, 30)), "the UI must look the same with " + what + ": "
                + text(uiBefore) + " to " + text(at(pixels, 30, 30)));
        expect(!Arrays.equals(at(plain, 400, 440), at(pixels, 400, 440)), "the world must not look the same with "
                + what + ": " + text(at(plain, 400, 440)) + " to " + text(at(pixels, 400, 440)));
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }

    /** The colour at a place counted from the lower left corner. */
    private static int[] at(int[] pixels, int x, int y) {
        int p = pixels[y * 1280 + x];
        return new int[] {p >> 16 & 255, p >> 8 & 255, p & 255};
    }

    private static String text(int[] c) {
        return Arrays.toString(c);
    }

    private int[] pixels(String name) {
        picture(name);
        byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, 1280, 720, false);
        int[] pixels = new int[1280 * 720];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = (b[i * 4] & 255) << 16 | (b[i * 4 + 1] & 255) << 8 | b[i * 4 + 2] & 255;
        }
        return pixels;
    }

    private void picture(String name) {
        Pixmap p = Pixmap.createFromFrameBuffer(0, 0, 1280, 720);
        PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/hdr-" + name + ".png", Files.FileType.Absolute), p, 6, true);
        p.dispose();
    }

    /** The whole frame of a yard with next to nothing in it: what comes after the scene is most of it. */
    private void time() {
        if (frame == 1) {
            Gdx.gl30.glGenQueries(1, query);
        }
        int round = frame / 400;
        if (frame > 5 && frame % 400 == 6) {
            exposure().automatic = round % 2 == 0;
            yard.glow.enabled = round % 2 == 0;
        }
        if (frame % 400 < 100) {
            game.render();
            return;
        }
        Gdx.gl30.glBeginQuery(TIME_ELAPSED, query.get(0));
        game.render();
        Gdx.gl30.glEndQuery(TIME_ELAPSED);
        Gdx.gl30.glGetQueryObjectuiv(query.get(0), RESULT, answer);
        times[frame % 400 - 100] = (answer.get(0) & 0xffffffffL) / 1e6;
        if (frame % 400 == 399) {
            Arrays.sort(times);
            System.out.printf("%s: %.3f ms median, %.3f ms 99%%%n", round % 2 == 0
                    ? "exposure, bloom and tone map" : "tone map alone", times[150], times[297]);
            if (round == 5) {
                Gdx.app.exit();
            }
        }
    }

    @Override
    public void dispose() {
        game.dispose();
    }
}
