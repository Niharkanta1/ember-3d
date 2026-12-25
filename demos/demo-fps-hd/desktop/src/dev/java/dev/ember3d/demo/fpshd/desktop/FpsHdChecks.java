package dev.ember3d.demo.fpshd.desktop;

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
import dev.ember3d.demo.fpshd.FpsHdDemo;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.render.GraphicsLevel;
import java.lang.reflect.Proxy;
import java.util.Locale;

/** Keys, buttons, sights and the time from a click to the picture, in a window nobody sees (F3-165). */
public final class FpsHdChecks extends ApplicationAdapter {

    private final EmberGame game;
    private final String out;
    private int failed;

    private FpsHdChecks(EmberGame game, String out) {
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
        FpsHdDemo.peace = true;
        EngineConfig config = FpsHdDemo.config(true);
        config.assetsDir = args[0];
        config.saveFolder = null;   // in memory only
        config.graphicsLevel = GraphicsLevel.HIGH;
        DesktopGraphics.configure(window, config);
        FpsHdChecks checks = new FpsHdChecks(new EmberGame(config), args[1]);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "FPS HD CHECKS PASSED" : "FPS HD CHECKS FAILED: " + checks.failed);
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
            sights();
            moves();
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

    /** The menu before the start: each sight is put on, looked at and aimed through. */
    private void sights() {
        picture("hd-menu");
        tap(Keys.DOWN);
        byte[] last = picture("hd-menu");
        for (int i = 1; i <= 3; i++) {
            tap(Keys.ENTER);
            frames(40);
            byte[] now = picture("hd-menu-sight-" + i);
            expect(off(last, now) > 0.3f, "another sight on the rifle: " + off(last, now));
            last = now;
        }
        tap(Keys.UP);
        tap(Keys.ENTER);
        frames(60);
    }

    private void moves() {
        PerspectiveCamera camera = game.context().renderer().camera();
        Vector3 before = new Vector3(camera.position);
        picture("hd-start");
        hold(Keys.W, 60);
        expect(camera.position.dst(before) > 1.5f, String.format(Locale.ROOT, "W walks: %.2f m", camera.position.dst(before)));
        frames(60);
        clicks("from the hip");
        float wide = camera.fieldOfView;
        for (int k : new int[] {Keys.NUM_1, Keys.NUM_3, Keys.NUM_2}) {
            tap(k);
            frames(70);
            picture("hd-weapon-" + Keys.toString(k));
            mouse(Buttons.RIGHT, true);
            frames(40);
            picture("hd-aimed-" + Keys.toString(k));
            expect(camera.fieldOfView < wide - 5f, "aimed: view " + wide + " to " + camera.fieldOfView);
            mouse(Buttons.LEFT, true);
            frames(3);
            picture("hd-fires-" + Keys.toString(k));
            mouse(Buttons.LEFT, false);
            frames(30);
            mouse(Buttons.RIGHT, false);
            frames(30);
        }
        for (int k : new int[] {Keys.R, Keys.T}) {
            tap(k);
            frames(45);
            picture("hd-key-" + Keys.toString(k));
            frames(200);
        }
        tap(Keys.ESCAPE);
        frames(5);
        picture("hd-paused");
    }

    /** How many pictures after the button the shot is seen; the last of them is on the screen one swap later. */
    private void clicks(String how) {
        int worst = 0;
        for (int shot = 0; shot < 5; shot++) {
            frames(60);
            byte[] last = picture("hd-click");
            frames(1);
            byte[] now = picture("hd-click");
            float still = off(last, now);
            mouse(Buttons.LEFT, true);
            int count = 0;
            float change = 0f;
            while (change < still * 2f + 0.3f && count < 10) {
                last = now;
                frames(1);
                now = picture("hd-click");
                change = off(last, now);
                count++;
            }
            mouse(Buttons.LEFT, false);
            worst = Math.max(worst, count);
        }
        expect(worst + 1 <= 3, "from the click to the picture " + how + ": seen in picture " + worst + ", with the swap "
                + (worst + 1) + " frames at most");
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

    /** How far apart two pictures are, 0 to 255. */
    private static float off(byte[] a, byte[] b) {
        long sum = 0;
        int count = 0;
        for (int i = 0; i < a.length; i++) {
            if (i % 4 != 3) {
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
