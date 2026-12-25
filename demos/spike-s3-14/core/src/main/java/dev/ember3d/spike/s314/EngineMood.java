package dev.ember3d.spike.s314;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.Renderer;
import dev.ember3d.render.SpotLight;
import dev.ember3d.render.ToneMap;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * The finished parts of F3-167 as a game has them, on a phone: a level by night from above, drawn with each part alone
 * and with all of them; or with all of them for some minutes. The assets are those of {@code runMoodChecks}, copied by
 * {@code tools/dev-scripts/phone-mood-engine.sh}.
 */
public final class EngineMood extends ApplicationAdapter {

    private static final int WARM = 20;
    /** So many are measured for each that is shown, so that the display's rate does not hide the cost. */
    private static final int PICTURES = 4;

    /** What is drawn in one stretch. */
    private record Stretch(String name, Set<RenderFeature> parts, int fog) {
    }

    private final Consumer<String> tell;
    private final LongSupplier cpu;
    private final String shots;
    private final int minutes;
    private final float seconds;
    private final Place place = new Place();
    private final EmberGame game;
    private final java.util.List<Stretch> order = new java.util.ArrayList<>();
    private final float[] times = new float[1 << 17];
    private final float[] busy = new float[times.length];
    private int stretch = -1;
    private int frame;
    private int count;
    private long started;
    private long last;

    /**
     * @param minutes 0 to compare what the parts cost, -1 to do it at the display's own pace, else how long all of them
     *         are drawn at that pace
     * @param shots a folder for pictures, or empty
     * @param assets their folder on a desktop, or null
     * @param only the stretches to run, with commas between them, or empty for all
     * @param cpu nanoseconds that this thread has worked
     */
    public EngineMood(Consumer<String> tell, float seconds, int minutes, String shots, String assets, String only,
            LongSupplier cpu) {
        this.cpu = cpu;
        this.tell = tell;
        this.seconds = seconds;
        this.minutes = minutes;
        this.shots = shots;
        EngineConfig config = new EngineConfig();
        config.features.addAll(EnumSet.allOf(RenderFeature.class));
        config.assetsDir = assets;
        config.devMode = assets != null;
        config.debugOverlayVisibleAtStart = false;
        config.firstScene = () -> place;
        game = new EmberGame(config);
        Set<RenderFeature> all = EnumSet.allOf(RenderFeature.class);
        for (int round = 0; round < (minutes > 0 ? 0 : minutes < 0 ? 1 : 2); round++) {
            order.add(new Stretch("NONE", Set.of(), 1));
            for (RenderFeature f : RenderFeature.values()) {
                order.add(new Stretch(f.name(), EnumSet.of(f), 1));
            }
            order.add(new Stretch("LIT_FOG in steps", EnumSet.of(RenderFeature.LIT_FOG), 2));
            order.add(new Stretch("ALL", all, 1));
            order.add(new Stretch("ALL with fog in steps", all, 2));
            for (RenderFeature f : RenderFeature.values()) {
                order.add(new Stretch("ALL but " + f.name(), EnumSet.complementOf(EnumSet.of(f)), 1));
            }
            order.add(new Stretch("ALL but lamps", EnumSet.complementOf(EnumSet.of(RenderFeature.MANY_LIGHTS,
                    RenderFeature.LAMP_SHADOWS)), 1));
            order.add(new Stretch("NONE again", Set.of(), 1));
        }
        if (!only.isEmpty()) {
            order.removeIf(s -> !java.util.List.of(only.split(",")).contains(s.name));
        }
        for (int i = 0; i < minutes; i++) {
            order.add(new Stretch("minute-" + (i + 1), all, 1));
        }
    }

    /** The level: a floor, walls, thirty people of three parts, 24 lamps, one spot light with a shadow. */
    private static final class Place extends Scene {

        private EngineContext context;

        @Override
        protected void enter(EngineContext context) {
            this.context = context;
            Lighting l = context.renderer().lighting();
            l.ambientIntensity = 0.15f;
            l.shadowDistance = 40f;
            Renderer r = context.renderer();
            r.environment().show("env.night");
            r.exposure().toneMap = ToneMap.FILMIC;
            r.exposure().table = "texture.warm";
            r.litFog().enabled = true;
            r.litFog().thickness = 0.03f;
            r.litFog().height = 1.5f;
            box(0f, -0.1f, 0f, 52f, 0.2f, 52f);
            for (int i = 0; i < 40; i++) {
                box((i * 37 % 41) * 1.2f - 24f, 1f, (i * 23 % 37) * 1.2f - 21f, i % 2 == 0 ? 3f : 0.7f, 2f,
                        i % 2 == 0 ? 0.7f : 3f);
            }
            for (int i = 0; i < 30; i++) {
                Model m = new Model("model.pawn");
                m.material = "material.toon";
                world().add(entity((i % 6 - 2.5f) * 4f, 0f, (i / 6 - 2f) * 4f + i % 2, 1f), m);
            }
            for (int i = 0; i < 6; i++) {
                world().add(entity(i * 4f - 10f, 0f, -9f, 1f), new Model("model.niche"));
            }
            for (int i = 0; i < 24; i++) {
                PointLight p = new PointLight();
                p.color.set(1f, i % 3 == 0 ? 0.55f : 0.75f, i % 3 == 0 ? 0.25f : 0.45f, 1f);
                p.intensity = 8f;
                p.range = 7f;
                world().add(entity((i % 6 - 2.5f) * 5f, 2.2f, (i / 6 - 1.5f) * 5.5f, 1f), p);
            }
            SpotLight s = new SpotLight();
            s.intensity = 90f;
            s.range = 14f;
            s.outerAngle = 40f;
            s.castsShadows = true;
            int e = entity(0f, 8f, 1f, 1f);
            world().get(e, Transform.class).rotation.setFromAxis(Vector3.X, 90f);
            world().add(e, s);
        }

        private void box(float x, float y, float z, float w, float h, float d) {
            Model m = new Model("model.box");
            m.material = "material.toon";
            int e = entity(x, y, z, 1f);
            world().get(e, Transform.class).scale.set(w, h, d);
            world().add(e, m);
        }

        private int entity(float x, float y, float z, float scale) {
            int e = world().create();
            Transform t = new Transform();
            t.position.set(x, y, z);
            t.scale.set(scale, scale, scale);
            world().add(e, t);
            return e;
        }

        private void look(float turn) {
            PerspectiveCamera c = context.renderer().camera();
            c.fieldOfView = 45f;
            c.near = 0.5f;
            c.far = 120f;
            c.position.set((float) Math.sin(turn) * 14f, 19f, (float) Math.cos(turn) * 14f);
            c.direction.set(0f, 0f, 0f).sub(c.position).nor();
            c.up.set(Vector3.Y);
            c.normalizeUp();
            c.update();
        }
    }

    /** At the display's own pace, as a player has it. */
    private boolean paced() {
        return minutes != 0;
    }

    @Override
    public void create() {
        game.create();
    }

    @Override
    public void resize(int width, int height) {
        game.resize(width, height);
    }

    @Override
    public void pause() {
        game.pause();
    }

    @Override
    public void resume() {
        game.resume();
    }

    @Override
    public void dispose() {
        game.dispose();
    }

    @Override
    public void render() {
        long begin = System.nanoTime();
        long worked = cpu.getAsLong();
        if (place.context != null) {
            place.look(minutes > 0 ? (System.nanoTime() - started) / 1e9f * 0.05f : 0.3f);
        }
        game.render();
        float processor = 0f;
        if (!paced() && stretch >= 0) {   // the first may wait for the display; the next ones are measured
            Gdx.gl.glFinish();
            begin = System.nanoTime();
            for (int i = 0; i < PICTURES; i++) {
                long from = System.nanoTime();
                game.render();
                processor += (System.nanoTime() - from) / 1e6f / PICTURES;
                Gdx.gl.glFinish();   // the graphics card's work too
            }
        }
        if (place.context == null || stretch >= order.size()) {
            return;
        }
        if (stretch < 0) {
            next();
            return;
        }
        long now = System.nanoTime();
        if (++frame > WARM && count < times.length) {
            busy[count] = paced() ? (cpu.getAsLong() - worked) / 1e6f : processor;
            times[count++] = (paced() ? now - last : (now - begin) / PICTURES) / 1e6f;
        }
        if (frame == WARM) {
            started = minutes > 0 && stretch > 0 ? started : now;
            from = now;
        }
        last = now;
        if (frame > WARM && now - from > (minutes > 0 ? 60f : seconds) * 1e9) {
            say(now);
            next();
        }
    }

    private long from;

    private void say(long now) {
        Stretch s = order.get(stretch);
        Arrays.sort(times, 0, count);
        Arrays.sort(busy, 0, count);
        int late = 0;
        for (int i = 0; i < count; i++) {
            late += times[i] > 20f ? 1 : 0;
        }
        if (paced()) {
            tell.accept("window " + s.name.replaceAll("[ ,]+", "_") + " " + from + " " + now);
        }
        tell.accept(String.format(Locale.ROOT, "%s: median %.2f ms, processor %.2f ms, 99%% %.2f ms, %d of %d over 20 ms, has %s",
                paced() ? s.name.replaceAll("[ ,]+", "_") : s.name, times[count / 2], busy[count / 2], times[count * 99 / 100], late, count, has()));
        if (!shots.isEmpty()) {
            Pixmap p = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.getBackBufferWidth(),
                    Gdx.graphics.getBackBufferHeight());
            PixmapIO.writePNG(Gdx.files.getFileHandle(shots + "/engine-" + s.name.replaceAll("[ ,]+", "_") + ".png",
                    Files.FileType.Absolute), p, 1, true);
            p.dispose();
        }
    }

    private int has() {
        int n = 0;
        for (RenderFeature f : RenderFeature.values()) {
            n += place.context.renderer().has(f) ? 1 : 0;
        }
        return n;
    }

    private void next() {
        frame = 0;
        count = 0;
        if (++stretch >= order.size()) {
            tell.accept("done");
            return;
        }
        Stretch s = order.get(stretch);
        if (minutes > 0 && stretch > 0) {
            frame = WARM - 1;   // it goes on as it is
            return;
        }
        Renderer r = place.context.renderer();
        r.setGraphicsLevel(GraphicsLevel.MEDIUM);
        GraphicsSettings g = r.graphics();
        g.features.clear();
        g.features.addAll(s.parts);
        g.litFog = s.fog;
        r.setGraphicsLevel(GraphicsLevel.MEDIUM);
    }
}
