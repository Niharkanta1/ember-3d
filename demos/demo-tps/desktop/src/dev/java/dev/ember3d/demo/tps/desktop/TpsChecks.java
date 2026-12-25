package dev.ember3d.demo.tps.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.tps.TpsDemo;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.render.GraphicsLevel;
import java.lang.reflect.Proxy;
import java.util.Locale;

/**
 * Plays the demo's first metres with a person's keys and mouse buttons and changes every graphics setting in the menu
 * (F3-164): {@code gradlew :demos:demo-tps:desktop:runTpsChecks -Pout=folder}. The keys go to the game only, from inside;
 * nothing is saved.
 */
public final class TpsChecks extends ApplicationAdapter {

    private static final String[] NAMES = {"samples", "shadows", "occlusion", "motion blur", "exposure", "field of view"};

    private final EmberGame game;
    private final String out;
    private int failed;

    private TpsChecks(EmberGame game, String out) {
        this.game = game;
        this.out = out;
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(1280, 720);
        window.setDecorated(false);
        window.setInitialVisible(false);
        window.useVsync(false);
        window.setForegroundFPS(0);
        EngineConfig config = TpsDemo.config(true);
        config.assetsDir = args[0];
        config.saveFolder = null;   // in memory only
        config.graphicsLevel = GraphicsLevel.HIGH;
        DesktopGraphics.configure(window, config);
        TpsChecks checks = new TpsChecks(new EmberGame(config), args[1]);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "TPS CHECKS PASSED" : "TPS CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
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
        try {
            frames(900);   // loaded and settled
            moves();
            settings();
        } catch (RuntimeException e) {
            e.printStackTrace();
            expect(false, "ran to its end: " + e);
        }
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    private void moves() {
        PerspectiveCamera camera = game.context().renderer().camera();
        Vector3 before = new Vector3(camera.position);
        picture("tps-start");
        hold(Keys.W, 60);
        expect(camera.position.dst(before) > 1.5f, String.format(Locale.ROOT, "W walks: %.2f m", camera.position.dst(before)));
        float wide = camera.fieldOfView;
        mouse(Buttons.RIGHT, true);
        frames(30);
        picture("tps-aimed");
        expect(camera.fieldOfView < wide - 5f, "the right button aims: view " + wide + " to " + camera.fieldOfView);
        int marks = game.context().renderer().decals().count();
        mouse(Buttons.LEFT, true);
        frames(30);
        picture("tps-fires");
        mouse(Buttons.LEFT, false);
        mouse(Buttons.RIGHT, false);
        expect(game.context().renderer().decals().count() > marks, "the left button shoots: "
                + (game.context().renderer().decals().count() - marks) + " bullet holes");
        for (int k : new int[] {Keys.R, Keys.NUM_2, Keys.NUM_3, Keys.E}) {
            tap(k);
            frames(50);
            picture("tps-key-" + Keys.toString(k));
        }
        Gdx.input.getInputProcessor().keyDown(Keys.C);   // held
        frames(40);
        picture("tps-crouched");
        Gdx.input.getInputProcessor().keyUp(Keys.C);
        frames(30);
        tap(Keys.NUM_1);
        tap(Keys.G);
        frames(12);
        picture("tps-throw");
        frames(200);
        tap(Keys.SPACE);
        frames(90);
        picture("tps-cover");
        tap(Keys.SPACE);
        frames(40);
    }

    /** Every setting is changed with the arrow keys and Enter, as a player does; the world waits meanwhile. */
    private void settings() {
        tap(Keys.ESCAPE);
        frames(10);
        picture("tps-menu");
        openGraphics();
        byte[] last = picture("tps-graphics");
        frames(1);
        float still = off(last, picture("tps-graphics"));
        for (int i = 0; i < NAMES.length; i++) {
            tap(Keys.DOWN);
            frames(20);
            last = picture("tps-graphics");
            tap(i < 4 ? Keys.ENTER : Keys.RIGHT);
            frames(60);
            byte[] now = picture("tps-setting-" + (i + 1));
            float changed = off(last, now);
            if (i == 3) {
                System.out.println("      motion blur, seen only while something moves: " + changed);
            } else {
                expect(changed > still + 0.005f, NAMES[i] + " changes the picture: " + changed + " (still " + still + ")");
            }
        }
        tap(Keys.ESCAPE);
        tap(Keys.ESCAPE);
        frames(10);
    }

    private void openGraphics() {
        tap(Keys.DOWN);
        tap(Keys.DOWN);
        tap(Keys.ENTER);
        frames(10);
    }

    private void tap(int key) {
        Gdx.input.getInputProcessor().keyDown(key);
        frames(2);
        Gdx.input.getInputProcessor().keyUp(key);
        frames(2);
    }

    private void hold(int key, int count) {
        Gdx.input.getInputProcessor().keyDown(key);
        frames(count);
        Gdx.input.getInputProcessor().keyUp(key);
        frames(2);
    }

    private void mouse(int button, boolean down) {
        if (down) {
            Gdx.input.getInputProcessor().touchDown(640, 360, 0, button);
        } else {
            Gdx.input.getInputProcessor().touchUp(640, 360, 0, button);
        }
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            game.render();
        }
    }

    private byte[] picture(String name) {
        int width = Gdx.graphics.getWidth();
        int height = Gdx.graphics.getHeight();
        byte[] kept = ScreenUtils.getFrameBufferPixels(0, 0, width, height, false);
        byte[] turned = new byte[kept.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width * 4; x++) {
                turned[y * width * 4 + x] = x % 4 == 3 ? -1 : kept[(height - 1 - y) * width * 4 + x];
            }
        }
        Pixmap p = new Pixmap(width, height, Pixmap.Format.RGBA8888);
        p.getPixels().put(turned).rewind();
        PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/" + name + ".png", Files.FileType.Absolute), p, 6, false);
        p.dispose();
        return kept;
    }

    /** How far apart two pictures are beside the menu, 0 to 255. */
    private static float off(byte[] a, byte[] b) {
        int width = Gdx.graphics.getWidth();
        long sum = 0;
        int count = 0;
        for (int i = 0; i < a.length; i++) {
            int x = i / 4 % width;
            if (i % 4 != 3 && (x < width / 4 || x > width * 3 / 4)) {
                sum += Math.abs((a[i] & 255) - (b[i] & 255));
                count++;
            }
        }
        return sum / (float) count;
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
