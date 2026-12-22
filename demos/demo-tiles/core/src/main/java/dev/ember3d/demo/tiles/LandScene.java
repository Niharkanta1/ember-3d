package dev.ember3d.demo.tiles;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;
import dev.ember3d.physics.Physics;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlantSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What a landscape costs (F3-113, criterion 5): loads one and flies round over it for some seconds. {@code large} is
 * one of 512 x 512 m made in code, anything else the ID of a map. L goes back to the house.
 */
final class LandScene extends Scene {

    static final String LARGE = "large";
    private static final Log LOG = Log.get("demo");
    private static final float WARM = 3f;
    private static final float ROUND = 12f;

    private final String map;
    private final FloatArray cpu = new FloatArray();
    private final FloatArray frames = new FloatArray();
    private final Vector3 target = new Vector3();
    private Terrain land;
    private Label caption;
    private String text = "";
    private float time;
    private int calls;
    private int tufts;
    private long begun;
    private boolean told;

    LandScene(String map) {
        this.map = map;
    }

    /** Hills of 512 x 512 m in four layers. */
    static TerrainData large() {
        TerrainData out = new TerrainData(512, 512, 1f, -20f, 60f);
        for (int z = 0; z <= 512; z++) {
            for (int x = 0; x <= 512; x++) {
                double h = 9 * Math.sin(x * 0.03) * Math.cos(z * 0.024) + 2 * Math.sin(x * 0.11 + z * 0.08)
                        + 0.4 * Math.sin(x * 0.43) * Math.sin(z * 0.37);
                out.setHeight(x, z, (float) h);
                float a = 0.5f + 0.5f * MathUtils.sin(x * 0.05f);
                float b = 0.5f + 0.5f * MathUtils.sin(z * 0.06f);
                out.setWeights(x, z, a * b, a * (1f - b), (1f - a) * b, (1f - a) * (1f - b) + 0.001f);
            }
        }
        return out;
    }

    @Override
    protected void enter(EngineContext context) {
        caption = new Label("", ui().skin());
        caption.setPosition(ui().dp(12f), ui().dp(12f));
        ui().stage().addActor(caption);
        ui().stage().addActor(new Actor() {   // drawn last
            @Override
            public void draw(Batch batch, float parentAlpha) {
                if (begun != 0L && time > WARM && time < WARM + ROUND) {
                    cpu.add((TilesDemo.cpuNanos.getAsLong() - begun) / 1e6f);
                }
            }
        });
        TerrainData data = map.equals(LARGE) ? large() : null;
        System.gc();
        long before = TilesDemo.memory.getAsLong();
        Physics physics = new Physics(world(), context.assets(), context.events());
        long start = System.nanoTime();
        if (data == null) {
            land = new LevelLoader(context.assets(), context.prefabs()).load(world(), map).terrain();
        } else {
            List<String> problems = new ArrayList<>();
            land = Terrain.read(context.assets(), "terrain.hills", context.assets().get("terrain.hills",
                    JsonValue.class), data, null, null, problems);
            land.place(world(), context.prefabs().registry(), null);
            land.update(Long.MAX_VALUE);
        }
        long loaded = System.nanoTime();
        physics.makeBodies();
        long solid = System.nanoTime();
        System.gc();
        text = String.format(Locale.ROOT, "%.0f x %.0f m: loaded in %.0f ms, bodies %.0f ms, memory %+.1f MB",
                land.sizeX(), land.sizeZ(), (loaded - start) / 1e6, (solid - loaded) / 1e6,
                (TilesDemo.memory.getAsLong() - before) / 1e6);
        tell(text);
        context.renderer().graphics().instancedShadows = true;   // of the trees
        context.renderer().setGraphicsLevel(context.renderer().graphicsLevel());
        world().addSystem(new TerrainPlantSystem(world(), context.renderer()));
        context.renderer().environment().show("env.hills");
        context.renderer().camera().far = 400f;
        context.renderer().camera().fieldOfView = 60f;
        context.renderer().materials().warmUp(world());
    }

    private void tell(String line) {
        LOG.info(line);
        TilesDemo.out.accept(line);
    }

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("change")) {
            context().scenes().replace(TilesDemo.mapScene(TilesDemo.HOUSE));
            return;
        }
        time += delta;
        float turn = (time - WARM) * 360f / ROUND;
        float reach = land.sizeX() * 0.28f;
        PerspectiveCamera camera = context().renderer().camera();
        camera.position.set(MathUtils.cosDeg(turn) * reach, 0f, MathUtils.sinDeg(turn) * reach);
        float ground = land.heightAt(camera.position.x, camera.position.z);
        camera.position.y = (Float.isNaN(ground) ? 0f : ground) + 9f;
        camera.up.set(Vector3.Y);
        camera.lookAt(target.set(-camera.position.x, 0f, -camera.position.z));
        if (time > WARM && time < WARM + ROUND) {
            tufts = Math.max(tufts, land.plants().tufts());
            calls = Math.max(calls, context().renderer().renderCallsLastFrame());
            frames.add(delta * 1000f);
        } else if (time > WARM + ROUND && !told) {
            told = true;
            String line = String.format(Locale.ROOT,
                    "%d trees, %d tufts, %d draw calls at most, CPU %.2f ms a frame, frames %.1f ms (95%%:"
                    + " %.1f)", land.plants().trees(), tufts, calls, part(cpu, 0.5f), part(frames, 0.5f), part(frames,
                            0.95f));
            tell(line);
            text += "\n" + line;
        }
        caption.setText(text);
        begun = TilesDemo.cpuNanos.getAsLong();
    }

    private static float part(FloatArray values, float part) {
        FloatArray sorted = new FloatArray(values);
        sorted.sort();
        return sorted.size == 0 ? -1f : sorted.get(Math.min(sorted.size - 1, (int) (sorted.size * part)));
    }
}
