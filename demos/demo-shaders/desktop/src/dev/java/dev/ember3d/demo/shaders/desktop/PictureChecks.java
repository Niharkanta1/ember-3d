package dev.ember3d.demo.shaders.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.shaders.ShadersDemo;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.render.Environments;
import dev.ember3d.render.QualityTier;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pictures of the demo that come out the same in every run (F3-123): the clock moves 1/60 s a frame, and what flies at
 * random is off. {@code gradlew :demos:demo-shaders:desktop:runPictures -Pout=folder} writes them,
 * with {@code -Ptier=SEMIREALISTIC} those of the other tier; two folders can then be compared.
 */
public final class PictureChecks extends ApplicationAdapter {

    private static final Map<Integer, String> PICTURES = new TreeMap<>(Map.of(60, "glow", 100, "pixelated",
            140, "plain", 180, "edges", 220, "top-down", 260, "split", 300, "monitor", 340, "environment",
            350, "environment-half"));
    private static final Map<Integer, Integer> KEYS = Map.of(2, Keys.NUM_9, 61, Keys.SPACE, 101, Keys.SPACE,
            141, Keys.SPACE, 142, Keys.SPACE, 181, Keys.C, 221, Keys.B, 261, Keys.B);

    private static final int FIRST_TIMED = 400;
    private static final int TIMED_FRAMES = 700;
    private static final int WARM_FRAMES = 100;
    private static final String[] TIMED = {"monitor", "whole window", "split screen", "monitor", "whole window",
        "split screen"};

    private final EmberGame game;
    private final String out;
    private int frame;
    private int timed;
    private long started;
    private long allocated;

    private PictureChecks(EmberGame game, String out) {
        this.game = game;
        this.out = out;
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(1280, 720);
        window.setInitialVisible(false);
        window.useVsync(false);
        EngineConfig config = ShadersDemo.config(false);
        config.devMode = true;
        config.qualityTier = QualityTier.valueOf(args[1]);
        DesktopGraphics.configure(window, config);
        new Lwjgl3Application(new PictureChecks(new EmberGame(config), args[0]), window);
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
        Integer key = KEYS.get(frame);
        if (key != null) {
            Gdx.input.getInputProcessor().keyDown(key);
        }
        environments();
        game.render();
        if (key != null) {
            Gdx.input.getInputProcessor().keyUp(key);
        }
        String name = PICTURES.remove(frame);
        if (name != null) {
            Pixmap p = ScreenUtils.getFrameBufferPixmap(0, 0, 1280, 720);
            PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/" + name + ".png", Files.FileType.Absolute), p, 6, true);
            p.dispose();
            System.out.println("PICTURE " + name + " calls " + game.context().renderer().renderCallsLastFrame()
                    + " error " + Gdx.gl.glGetError());
        }
        if (PICTURES.isEmpty()) {
            time();
        }
    }

    /** An environment's own list of effects (F3-124), in full and half over the game's light. */
    private void environments() {
        if (frame < 330 || frame > 351) {
            return;
        }
        Environments environments = game.context().renderer().environment();
        switch (frame) {
            case 330 -> environments.show("env.monitor");
            case 341 -> {
                environments.show(null);
                environments.over("env.monitor", 0.5f);
            }
            case 351 -> environments.clearOver();
            default -> { }
        }
    }

    /** Frame times of the whole window, split screen and the monitor, after the pictures; the GPU's work included. */
    private void time() {
        int step = (frame - FIRST_TIMED) % TIMED_FRAMES;
        if (frame < FIRST_TIMED) {
            return;
        }
        Gdx.gl.glFinish();
        if (step == WARM_FRAMES) {
            allocated = allocated();
            started = System.nanoTime();
        } else if (step == TIMED_FRAMES - 1) {
            float frames = TIMED_FRAMES - 1 - WARM_FRAMES;
            System.out.printf("TIME %s %.3f ms, %.0f bytes a frame%n", TIMED[timed++],
                    (System.nanoTime() - started) / 1e6 / frames, (allocated() - allocated) / frames);
            if (timed == TIMED.length) {
                Gdx.app.exit();
                return;
            }
            Gdx.input.getInputProcessor().keyDown(Keys.B);
            Gdx.input.getInputProcessor().keyUp(Keys.B);
        }
    }

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getCurrentThreadAllocatedBytes();
    }

    @Override
    public void dispose() {
        game.dispose();
    }
}
