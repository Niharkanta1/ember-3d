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
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ScreenUtils;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.Renderer;
import dev.ember3d.render.SpotLight;
import dev.ember3d.render.ToneMap;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Checks the parts of a dark mood on LOW_POLY (F3-167): each is turned on and off by itself while the game runs,
 * changes the picture, and leaves nothing behind. {@code gradlew :demos:demo-shaders:desktop:runMoodChecks -Pout=folder}
 * writes pictures too; {@code -Ptier=SEMIREALISTIC} writes only those of the temple, to be compared.
 */
public final class DarkMoodChecks extends ApplicationAdapter {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final String TABLE = "textures/warm.png";

    private final EmberGame game;
    private final Place place;
    private final String out;
    private final boolean lowPoly;
    private int failed;

    private DarkMoodChecks(EmberGame game, Place place, String out, boolean lowPoly) {
        this.game = game;
        this.place = place;
        this.out = out;
        this.lowPoly = lowPoly;
    }

    public static void main(String[] args) throws IOException {
        boolean lowPoly = !args[2].equals("SEMIREALISTIC");
        writeTable(new File(args[0]));
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setWindowedMode(WIDTH, HEIGHT);
        window.setDecorated(false);
        window.setInitialVisible(false);
        window.useVsync(false);
        EngineConfig config = new EngineConfig();
        config.devMode = true;
        config.debugOverlayVisibleAtStart = false;
        config.qualityTier = lowPoly ? QualityTier.LOW_POLY : QualityTier.SEMIREALISTIC;
        config.features.addAll(EnumSet.allOf(RenderFeature.class));
        config.assetsDir = args[0];
        Place place = new Place();
        config.firstScene = () -> place;
        DesktopGraphics.configure(window, config);
        DarkMoodChecks checks = new DarkMoodChecks(new EmberGame(config), place, args[1], lowPoly);
        new Lwjgl3Application(checks, window);
        System.out.println(checks.failed == 0 ? "MOOD CHECKS PASSED" : "MOOD CHECKS FAILED: " + checks.failed);
        if (checks.failed > 0) {
            System.exit(1);
        }
    }

    /** A table of colours that takes the blue away; the folder is a copy. */
    private static void writeTable(File assets) throws IOException {
        BufferedImage image = new BufferedImage(1024, 32, BufferedImage.TYPE_INT_RGB);
        for (int b = 0; b < 32; b++) {
            for (int g = 0; g < 32; g++) {
                for (int r = 0; r < 32; r++) {
                    image.setRGB(b * 32 + r, g, r * 255 / 31 << 16 | g * 255 / 31 << 8 | b * 120 / 31);
                }
            }
        }
        File file = new File(assets, TABLE);
        file.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(image, "png", file);
        Path manifest = assets.toPath().resolve("manifest.json");
        String text = java.nio.file.Files.readString(manifest);
        if (!text.contains(TABLE)) {
            java.nio.file.Files.writeString(manifest, text.replaceFirst("\"assets\": \\[", "\"assets\": [ { \"id\": "
                    + "\"texture.warm\", \"path\": \"" + TABLE + "\", \"type\": \"texture\", \"group\": \"global\" },"));
        }
    }

    /** What the pictures show. */
    private static final class Place extends Scene {

        private EngineContext context;
        private final IntArray made = new IntArray();

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
        }

        private Renderer renderer() {
            return context.renderer();
        }

        private int entity(float x, float y, float z) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            world().add(e, t);
            made.add(e);
            return e;
        }

        private void clear() {
            for (int i = 0; i < made.size; i++) {
                world().destroy(made.get(i));
            }
            made.clear();
        }

        private void load(String map) {
            Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), map);
            renderer().environment().show(level.environment());
        }

        private void thing(String asset, String material, float x, float y, float z, float w, float h, float d) {
            int e = entity(x, y, z);
            world().get(e, Transform.class).scale.set(w, h, d);
            Model m = new Model(asset);
            m.material = material;
            world().add(e, m);
        }

        /** A yard with more lamps than a model has slots for, one of them a spot light over a box. */
        private void yard() {
            Lighting l = renderer().lighting().reset();
            l.ambientIntensity = 0.5f;
            renderer().environment().show(null);
            renderer().environment().show("env.plain");
            thing("model.box", null, 0f, -0.5f, 0f, 40f, 1f, 40f);
            thing("model.box", "material.toon", 0f, 2f, -8f, 24f, 5f, 0.4f);
            thing("model.box", null, 3f, 1.2f, 0f, 1.4f, 0.3f, 1.4f);
            thing("model.ball", null, -3.5f, 1f, 1f, 1.6f, 1.6f, 1.6f);
            thing("model.gate", null, -7f, 0f, -3f, 1f, 1f, 1f);
            thing("model.niche", null, 7f, 0.02f, 3f, 1f, 1f, 1f);
            thing("model.step", null, 0f, 0.3f, -3f, 1f, 1f, 1f);
            for (int i = 0; i < 12; i++) {
                PointLight p = new PointLight();
                p.color.fromHsv(i * 77f % 360f, 0.5f, 1f);
                p.intensity = 4f;
                p.range = 5f;
                world().add(entity((i % 6 - 2.5f) * 3.6f, 1.6f, i < 6 ? -6.5f : 2f), p);
            }
            SpotLight s = new SpotLight();
            s.intensity = 60f;
            s.range = 12f;
            s.castsShadows = true;
            int e = entity(3f, 6f, 0f);
            world().get(e, Transform.class).rotation.setFromAxis(Vector3.X, 90f);
            world().add(e, s);
            renderer().skyLight().intensity = 6f;   // or its night is too dark for corners
            renderer().litFog().reset().enabled = true;
            renderer().litFog().thickness = 0.06f;
            renderer().exposure().reset().toneMap = ToneMap.FILMIC;
            renderer().exposure().table = "texture.warm";
            look(0f, 4f, 11f, 0f, 1f, -2f);
        }

        private void look(float x, float y, float z, float toX, float toY, float toZ) {
            PerspectiveCamera c = renderer().camera();
            c.fieldOfView = 58f;
            c.near = 0.1f;
            c.far = 200f;
            c.position.set(x, y, z);
            c.direction.set(toX, toY, toZ).sub(x, y, z).nor();
            c.up.set(Vector3.Y);
            c.normalizeUp();
            c.update();
        }

        private float[] pixel(float x, float y, float z) {
            Vector3 v = renderer().camera().project(new Vector3(x, y, z), 0f, 0f, WIDTH, HEIGHT);
            return new float[] {v.x, v.y};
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
    public void dispose() {
        game.dispose();
    }

    @Override
    public void render() {
        game.render();
        if (place.context == null) {
            return;
        }
        GraphicsSettings s = place.renderer().graphics();
        s.samples = 1;
        s.fxaa = false;
        place.renderer().setGraphicsLevel(GraphicsLevel.HIGH);
        if (lowPoly) {
            parts();
        }
        temple();
        Gdx.app.exit();
    }

    /** Each part by itself, and all but it. */
    private void parts() {
        place.yard();
        byte[] none = with(Set.of(), "none");
        byte[] all = with(EnumSet.allOf(RenderFeature.class), "all");
        expect(changed(none, all) > 0.3f, "all parts together must change the picture");
        Map<RenderFeature, byte[]> alone = new EnumMap<>(RenderFeature.class);
        for (RenderFeature f : RenderFeature.values()) {
            byte[] on = with(EnumSet.of(f), "only-" + f.name().toLowerCase(Locale.ROOT));
            alone.put(f, on);
            for (RenderFeature other : RenderFeature.values()) {
                expect(place.renderer().has(other) == (other == f), "has(" + other + ") with " + f + " alone");
            }
            float part = changed(none, on);
            expect(f == RenderFeature.BRIGHT_TARGET || part > 0.002f, String.format(Locale.ROOT,
                    "%s alone changes %.1f%% of the picture", f, part * 100f));
            expect(changed(none, with(Set.of(), null)) == 0f, f + " leaves nothing behind when it is turned off");
            EnumSet<RenderFeature> others = EnumSet.complementOf(EnumSet.of(f));
            part = changed(all, with(others, "without-" + f.name().toLowerCase(Locale.ROOT)));
            expect(part > 0.002f, String.format(Locale.ROOT, "%s taken from all changes %.1f%% of the picture", f,
                    part * 100f));
        }
        float[] under = place.pixel(3f, 0.02f, 0.45f);   // the ground below the box, in the spot light's middle
        float lit = bright(none, under);
        float dark = bright(alone.get(RenderFeature.LAMP_SHADOWS), under);
        expect(dark < lit - 100f, String.format(Locale.ROOT, "the lamp's shadow lies under the box: %.0f, without it "
                + "%.0f", dark, lit));
        dark = bright(with(EnumSet.of(RenderFeature.LAMP_SHADOWS, RenderFeature.MANY_LIGHTS), null), under);
        lit = bright(alone.get(RenderFeature.MANY_LIGHTS), under);
        expect(dark < lit - 100f, String.format(Locale.ROOT, "with lists of lamps too: %.0f, without it %.0f", dark, lit));
        GraphicsSettings s = place.renderer().graphics();
        s.litFog = 1;
        byte[] simple = with(EnumSet.of(RenderFeature.LIT_FOG), "only-lit_fog-simple");
        expect(changed(simple, none) > 0.1f, "fog in one go is there");
        s.litFog = 0;
        expect(changed(none, with(EnumSet.of(RenderFeature.LIT_FOG), null)) == 0f
                && !place.renderer().has(RenderFeature.LIT_FOG), "litFog = 0 turns fog off too");
        s.litFog = 2;
        place.renderer().exposure().automatic = true;
        with(EnumSet.of(RenderFeature.BRIGHT_TARGET, RenderFeature.TONE_MAPPING), null);
        for (int i = 0; i < 120; i++) {
            game.render();
        }
        expect(changed(alone.get(RenderFeature.TONE_MAPPING), shot("automatic")) > 0.3f, "exposure follows the light");
        place.renderer().exposure().automatic = false;
    }

    /** One environment file on both tiers. */
    private void temple() {
        place.clear();
        place.renderer().exposure().reset();
        place.renderer().litFog().reset();
        place.renderer().lighting().reset();
        place.renderer().skyLight().intensity = 1f;
        place.load("map.temple");
        float[][] views = {{-1.4f, 1.6f, 17f, 0.5f, 3.4f, -10f}, {2.6f, 0.7f, -9f, -0.6f, 3.6f, -30f}};
        for (int i = 0; i < views.length; i++) {
            float[] v = views[i];
            place.look(v[0], v[1], v[2], v[3], v[4], v[5]);
            byte[] all = with(EnumSet.allOf(RenderFeature.class), "temple-" + (lowPoly ? "phone-" : "desktop-") + i);
            if (lowPoly) {
                place.renderer().graphics().litFog = 1;
                float steps = changed(all, with(EnumSet.allOf(RenderFeature.class), "temple-simple-" + i));
                place.renderer().graphics().litFog = 2;
                expect(steps > 0.05f, String.format(Locale.ROOT, "the moon's shadows in the fog change %.1f%% of the "
                        + "picture", steps * 100f));
                with(Set.of(), "temple-today-" + i);
            }
        }
    }

    private byte[] with(Set<RenderFeature> parts, String name) {
        GraphicsSettings s = place.renderer().graphics();
        s.features.clear();
        s.features.addAll(parts);
        place.renderer().setGraphicsLevel(GraphicsLevel.HIGH);
        for (int i = 0; i < 8; i++) {   // the sky's light needs a few
            game.render();
        }
        int error = Gdx.gl.glGetError();
        expect(error == 0, "OpenGL error " + error + " with " + parts);
        return shot(name);
    }

    private byte[] shot(String name) {
        byte[] b = ScreenUtils.getFrameBufferPixels(0, 0, WIDTH, HEIGHT, true);
        if (name != null) {
            for (int i = 3; i < b.length; i += 4) {
                b[i] = (byte) 255;
            }
            Pixmap p = new Pixmap(WIDTH, HEIGHT, Pixmap.Format.RGBA8888);
            p.getPixels().put(b).rewind();
            PixmapIO.writePNG(Gdx.files.getFileHandle(out + "/mood-" + name + ".png", Files.FileType.Absolute), p);
            p.dispose();
        }
        return b;
    }

    /** The share of points that differ by more than 2 of 255 in any colour. */
    private static float changed(byte[] a, byte[] b) {
        int count = 0;
        for (int i = 0; i < a.length; i += 4) {
            count += Math.abs((a[i] & 255) - (b[i] & 255)) > 2 || Math.abs((a[i + 1] & 255) - (b[i + 1] & 255)) > 2
                    || Math.abs((a[i + 2] & 255) - (b[i + 2] & 255)) > 2 ? 1 : 0;
        }
        return count / (a.length / 4f);
    }

    private static float bright(byte[] b, float[] at) {
        int i = ((HEIGHT - 1 - Math.round(at[1])) * WIDTH + Math.round(at[0])) * 4;
        return (b[i] & 255) + (b[i + 1] & 255) + (b[i + 2] & 255);
    }

    private void expect(boolean ok, String what) {
        if (!ok || !what.startsWith("has(") && !what.startsWith("OpenGL")) {
            System.out.println((ok ? "ok    " : "FAIL  ") + what);
        }
        failed += ok ? 0 : 1;
    }
}
