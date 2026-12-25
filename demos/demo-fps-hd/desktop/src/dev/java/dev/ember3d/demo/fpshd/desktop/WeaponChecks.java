package dev.ember3d.demo.fpshd.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.ViewModelSystem;
import dev.ember3d.camera.ViewSight;
import dev.ember3d.camera.ViewSightSystem;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.demo.shooter.WeaponInHands;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.combat.ReloadStep;
import dev.ember3d.kit.combat.ReloadSteps;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * Looks at the weapons as their holder does (F3-163): in the sun and in a wall's shadow, aimed through post, dot and
 * scope, and while they are reloaded. {@code gradlew :demos:demo-fps-hd:desktop:runWeaponChecks -Pout=folder} writes the
 * pictures too; {@code -Psize=2560x1440} says what the weapon and the scope's picture cost instead.
 */
public final class WeaponChecks extends ApplicationAdapter {

    // of OpenGL 3.3; GL30 does not name them
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    private static final int NEAR = 1;
    private static final float NEAR_VIEW = 55f;
    private static final float VIEW = 70f;
    private static final String[] HELD = {"rifle-iron", "rifle-dot", "rifle-scope", "pistol-iron", "marksman-scope"};

    private final EmberGame game;
    private final Range range;
    private final String out;
    private final boolean timed;
    private int failed;

    private WeaponChecks(EmberGame game, Range range, String out, boolean timed) {
        this.game = game;
        this.range = range;
        this.out = out;
        this.timed = timed;
    }

    public static void main(String[] args) {
        String[] size = args[2].isEmpty() ? new String[] {"1280", "720"} : args[2].split("x");
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
        window.setDecorated(false);
        window.setInitialVisible(false);
        window.useVsync(false);
        window.setForegroundFPS(0);
        EngineConfig config = new EngineConfig();
        config.devMode = true;
        config.debugOverlayVisibleAtStart = false;
        config.qualityTier = QualityTier.SEMIREALISTIC;
        config.assetsDir = args[0];
        config.components = (ComponentRegistry registry) -> {
            dev.ember3d.kit.common.CommonKit.register(registry);
            CombatKit.register(registry);
        };
        Range range = new Range();
        config.firstScene = () -> range;
        DesktopGraphics.configure(window, config);
        WeaponChecks checks = new WeaponChecks(new EmberGame(config), range, args[1], !args[2].isEmpty());
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "WEAPON CHECKS PASSED" : "WEAPON CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    /** A yard with a wall that shades a part of it, and boxes up to 200 m away. */
    private static final class Range extends Scene {

        private EngineContext context;
        private ViewModelSystem models;
        private ViewSightSystem sights;
        private final WeaponInHands[] weapons = new WeaponInHands[HELD.length];
        private WeaponInHands held;
        private boolean aims;
        private int lamp;

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
            context.renderer().setNearLayer(NEAR, NEAR_VIEW);
            models = new ViewModelSystem(world(), context.renderer());
            world().addSystem(models);
            sights = new ViewSightSystem(world(), context.renderer(), models);
            world().addSystem(sights);
            box("asphalt", 0f, -1f, 100f, 60f, 1f, 260f);
            box("brick", 6f, 0f, 6f, 0.4f, 5f, 30f);
            box("concrete", -9f, 0f, 24f, 6f, 3f, 3f);
            box("rust", 3f, 0f, 30f, 2.4f, 2.6f, 6f);
            box("planks", -2f, 0f, 14f, 1.2f, 1.2f, 1.2f);
            box("paint", 0f, 0f, 50f, 0.6f, 1.8f, 0.2f);
            box("paint", 0f, 0f, 200f, 0.6f, 1.8f, 0.2f);
            box("plaster", 0f, 0f, 230f, 60f, 12f, 1f);
            lamp = world().create();
            Transform t = new Transform();
            t.teleport(3.4f, 2.2f, 1.2f);
            world().add(lamp, t);
            PointLight light = world().add(lamp, new PointLight());
            light.color.set(1f, 0.45f, 0.2f, 1f);
            light.intensity = 0f;
            light.range = 8f;
            for (int i = 0; i < HELD.length; i++) {
                weapons[i] = new WeaponInHands(world(), context.prefabs(), "prefab.held-" + HELD[i], NEAR);
            }
            context.renderer().environment().show("env.range");
            take(0);
        }

        private void box(String material, float x, float y, float z, float wide, float high, float deep) {
            int e = world().create();
            Transform t = new Transform();
            t.scale.set(wide, high, deep);
            t.teleport(x, y, z);
            world().add(e, t);
            Model m = world().add(e, new Model("model.block"));
            m.material = "material." + material;
        }

        private void light(float intensity) {
            world().get(lamp, PointLight.class).intensity = intensity;
        }

        private void take(int index) {
            for (int i = 0; i < weapons.length; i++) {
                weapons[i].show(i == index);
            }
            held = weapons[index];
            aims = false;
        }

        private void look(float x, float z, float yaw, float pitch) {
            PerspectiveCamera camera = context.renderer().camera();
            camera.near = 0.05f;
            camera.far = 400f;
            camera.position.set(x, 1.65f, z);
            camera.up.set(0f, 1f, 0f);
            camera.direction.set(0f, 0f, 1f).rotate(Vector3.X, -pitch).rotate(Vector3.Y, yaw);
        }

        @Override
        protected void update(float delta) {
            if (held != null) {
                held.update(delta, aims, false, true);
                float zoomed = held.sight.kind == ViewSight.Kind.SCOPE ? 50f : 55f;
                context.renderer().camera().fieldOfView = VIEW + (zoomed - VIEW) * held.view.aimed;
                context.renderer().camera().update();
            }
        }
    }

    @Override
    public void create() {
        Graphics real = Gdx.graphics;   // the game's clock goes on by a 60th of a second each time it is drawn
        Gdx.graphics = (Graphics) Proxy.newProxyInstance(WeaponChecks.class.getClassLoader(),
                new Class<?>[] {Graphics.class}, (proxy, method, args) -> method.getName().equals("getDeltaTime")
                        ? (Object) (1f / 60f) : method.invoke(real, args));
        game.create();
    }

    @Override
    public void resize(int width, int height) {
        game.resize(width, height);
    }

    @Override
    public void render() {
        range.look(0f, 0f, 0f, 0f);
        frames(30);
        if (timed) {
            time();
        } else {
            seen();
            shaded();
            lit();
            reloaded();
        }
        Gdx.app.exit();
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            game.render();
        }
    }

    private void seconds(float seconds) {
        frames(Math.round(seconds * 60f));
    }

    private void seen() {
        for (int i = 0; i < HELD.length; i++) {
            range.take(i);
            range.look(0f, 0f, 0f, 0f);
            seconds(0.8f);
            picture("weapon-" + HELD[i] + "-hip");
            range.aims = true;
            seconds(0.6f);
            byte[] p = picture("weapon-" + HELD[i] + "-eye");
            WeaponInHands w = range.held;
            expect(w.view.aimed == 1f && Math.abs(w.sight.x - 0.5f) < 0.01f && Math.abs(w.sight.y - 0.5f) < 0.01f,
                    HELD[i] + " aimed: it hits the middle, " + w.sight.x + " " + w.sight.y);
            if (w.sight.kind == ViewSight.Kind.DOT) {
                int width = Gdx.graphics.getWidth();
                int height = Gdx.graphics.getHeight();
                int at = ((int) (w.sight.y * height) * width + (int) (w.sight.x * width)) * 4;
                expect((p[at] & 255) > 200 && (p[at] & 255) > (p[at + 2] & 255) + 60, "the dot is where the shot goes: "
                        + (p[at] & 255) + " " + (p[at + 1] & 255) + " " + (p[at + 2] & 255));
            }
        }
    }

    /** Criterion 2: the shadow of the wall darkens weapon and wall alike. */
    private void shaded() {
        range.take(1);
        float[] weapon = new float[2];
        float[] ground = new float[2];
        for (int i = 0; i < 2; i++) {
            range.look(i == 0 ? -3f : 4.4f, 0f, i == 0 ? 0f : -4f, -8f);
            seconds(0.8f);
            byte[] p = picture(i == 0 ? "weapon-sun" : "weapon-shadow");
            weapon[i] = mean(p, 0.5f, 0.03f, 0.56f, 0.12f);   // the sleeve: metal shows mostly the sky
            ground[i] = mean(p, 0.05f, 0.05f, 0.25f, 0.2f);
        }
        expect(weapon[1] < weapon[0] * 0.8f && ground[1] < ground[0] * 0.8f, String.format(Locale.ROOT,
                "in the shadow: weapon %.0f to %.0f, ground %.0f to %.0f", weapon[0], weapon[1], ground[0], ground[1]));
    }

    private void lit() {
        range.look(4.4f, 0f, -4f, 0f);
        seconds(0.5f);
        float before = mean(picture("weapon-lamp-off"), 0.55f, 0.02f, 0.75f, 0.25f);
        range.light(30f);
        frames(5);
        float after = mean(picture("weapon-lamp"), 0.55f, 0.02f, 0.75f, 0.25f);
        range.light(0f);
        expect(after > before * 1.1f, "a lamp lights it: " + before + " to " + after);
    }

    private void reloaded() {
        for (int i : new int[] {1, 3, 4}) {
            range.take(i);
            range.look(0f, 0f, 0f, 0f);
            seconds(0.7f);
            WeaponInHands w = range.held;
            for (ReloadSteps.Step step : new ReloadSteps.Step[] {ReloadSteps.Step.OUT, ReloadSteps.Step.IN,
                ReloadSteps.Step.BOLT}) {
                w.steps.step = step;
                w.step(new ReloadStep(w.entity, step, 1f));
                for (int part = 1; part <= 3; part++) {
                    seconds(0.27f);
                    picture("weapon-" + HELD[i] + "-" + step.name().toLowerCase(Locale.ROOT) + part);
                }
            }
            w.steps.step = ReloadSteps.Step.NONE;
            seconds(0.3f);
            w.look();
            seconds(0.9f);
            picture("weapon-" + HELD[i] + "-look1");
            seconds(1f);
            picture("weapon-" + HELD[i] + "-look2");
        }
    }

    /** What the weapon costs, and what the scope's picture does. */
    private void time() {
        String[] names = {"no weapon", "rifle with dot, at the hip", "marksman's rifle, at the hip", "through its scope"};
        double[][] card = new double[names.length][600];
        IntBuffer query = BufferUtils.newIntBuffer(1);
        IntBuffer answer = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, query);
        for (int round = 0; round < 3; round++) {
            for (int kind = 0; kind < names.length; kind++) {
                range.take(kind == 1 ? 1 : 4);
                range.held.show(kind > 0);
                range.aims = kind == 3;
                seconds(0.8f);
                for (int f = 0; f < 200; f++) {
                    Gdx.gl30.glBeginQuery(TIME_ELAPSED, query.get(0));
                    game.render();
                    Gdx.gl30.glEndQuery(TIME_ELAPSED);
                    Gdx.gl30.glGetQueryObjectuiv(query.get(0), RESULT, answer);
                    card[kind][round * 200 + f] = (answer.get(0) & 0xffffffffL) / 1e6;
                }
            }
        }
        for (int kind = 0; kind < names.length; kind++) {
            Arrays.sort(card[kind]);
            System.out.printf(Locale.ROOT, "%-30s: graphics card %.2f ms median, %.2f ms 99%%, %.2f more%n", names[kind],
                    card[kind][300], card[kind][594], card[kind][300] - card[0][300]);
        }
        expect(card[1][300] - card[0][300] < 0.8, "the weapon takes at most 0.8 ms");
        expect(card[3][300] - card[2][300] < 2.5, "the scope's picture at most 2.5 ms");
    }

    private byte[] picture(String name) {
        int width = Gdx.graphics.getWidth();
        int height = Gdx.graphics.getHeight();
        byte[] pixels = ScreenUtils.getFrameBufferPixels(0, 0, width, height, false);
        byte[] kept = pixels.clone();
        Pixmap p = new Pixmap(width, height, Pixmap.Format.RGBA8888);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width * 4; x++) {
                pixels[y * width * 4 + x] = x % 4 == 3 ? -1 : kept[(height - 1 - y) * width * 4 + x];
            }
        }
        p.getPixels().put(pixels).rewind();
        PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/" + name + ".png", Files.FileType.Absolute), p, 6, false);
        p.dispose();
        return kept;
    }

    /** The mean brightness of a part of the screen, given from 0 to 1 from the bottom left. */
    private static float mean(byte[] p, float x0, float y0, float x1, float y1) {
        int width = Gdx.graphics.getWidth();
        int height = Gdx.graphics.getHeight();
        long sum = 0;
        int count = 0;
        for (int y = (int) (y0 * height); y < y1 * height; y++) {
            for (int x = (int) (x0 * width); x < x1 * width; x++) {
                sum += (p[(y * width + x) * 4] & 255) + (p[(y * width + x) * 4 + 1] & 255) + (p[(y * width + x) * 4 + 2] & 255);
                count += 3;
            }
        }
        return sum / (float) count;
    }

    private void expect(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        failed += ok ? 0 : 1;
    }
}
