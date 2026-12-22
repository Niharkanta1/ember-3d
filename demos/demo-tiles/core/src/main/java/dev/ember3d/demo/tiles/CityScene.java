package dev.ember3d.demo.tiles;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.physics.Physics;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.tiles.TileMap;
import dev.ember3d.tiles.TileSide;
import java.util.Locale;
import java.util.zip.CRC32;

/**
 * Ten thousand cells of rooms, the scene of spike S3-13, and what they cost (F3-109, criterion 4): the camera goes
 * round for some seconds, then a wall is changed in each frame. L goes back to the house.
 */
final class CityScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final float WARM = 2f;
    private static final float ROUND = 8f;
    private static final float CHANGES = 3f;
    private static final float MIDDLE = 100f;

    private final FloatArray cpu = new FloatArray();
    private final FloatArray share = new FloatArray();
    private final FloatArray changes = new FloatArray();
    private Label caption;
    private Level level;
    private TileMap city;
    private Physics physics;
    private String text = "";
    private float time;
    private int calls;
    private int changed;
    private long begun;
    private double burnt = 1.0;
    private boolean told;

    @Override
    protected void enter(EngineContext context) {
        caption = new Label("", ui().skin());
        caption.setPosition(ui().dp(12f), ui().dp(12f));
        ui().stage().addActor(caption);
        ui().stage().addActor(new Actor() {   // drawn last
            @Override
            public void draw(Batch batch, float alpha) {
                batch.flush();
                drawn();
            }
        });
        context.renderer().environment().show("env.day");
        System.gc();
        long before = TilesDemo.memory.getAsLong();
        long start = System.nanoTime();
        physics = new Physics(world(), context.assets(), context.events());
        level = load(new LevelLoader(context.assets(), context.prefabs()), world());
        long loaded = System.nanoTime();
        physics.makeBodies();
        long solid = System.nanoTime();
        System.gc();
        long memory = TilesDemo.memory.getAsLong() - before;
        long input0 = System.nanoTime();
        NavInput nav = new NavInput();
        new NavLevelInput(context.assets()).add(level, nav);
        long input = System.nanoTime();
        city = level.tiles("tilemap.city");
        text = String.format(Locale.ROOT, "10 000 cells: loaded in %.0f ms, bodies %.0f ms, navmesh input %.0f ms (%d"
                + " triangles), memory %+.0f MB", (loaded - start) / 1e6, (solid - loaded) / 1e6,
                (input - input0) / 1e6, nav.triangleCount(), memory / 1e6);
        tell(text);
        tell(String.format(Locale.ROOT, "pieces %08x", fingerprint(world(), level, context.assets())));
        PerspectiveCamera camera = context.renderer().camera();
        camera.far = 100f;
        camera.fieldOfView = 60f;
        context.renderer().materials().warmUp(world());
    }

    static Level load(LevelLoader loader, World world) {
        return loader.loadData(world, "map.city",
                new JsonReader().parse("{\"version\":4,\"objects\":[],\"tiles\":[{\"map\":\"tilemap.city\"}]}"));
    }

    /** A number of where every corner of every piece is, to the centimetre: the same on every machine. */
    static long fingerprint(World world, Level level, Assets assets) {
        CRC32 sum = new CRC32();
        for (int i = 0; i < level.entities().size; i++) {
            Model model = world.get(level.entities().get(i), Model.class);
            if (model == null) {
                continue;
            }
            for (float each : ModelGeometry.read(assets, model.asset).vertices) {
                int at = Math.round(each * 100f);
                sum.update(at);
                sum.update(at >> 8);
            }
        }
        return sum.getValue();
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
        float turn = 36f + (time - WARM) * 144f / ROUND;
        PerspectiveCamera camera = context().renderer().camera();
        camera.position.set(MIDDLE + MathUtils.cosDeg(turn) * 55f, 8f, MIDDLE + MathUtils.sinDeg(turn) * 55f);
        camera.up.set(Vector3.Y);
        camera.lookAt(MIDDLE, 0f, MIDDLE);
        if (time > WARM && time < WARM + ROUND) {
            calls = Math.max(calls, context().renderer().renderCallsLastFrame());
        }
        if (time > WARM + ROUND && !told) {
            change();
            if (time > WARM + ROUND + CHANGES) {
                told = true;
                summary();
            }
        }
        caption.setText(text);
        begun = TilesDemo.cpuNanos.getAsLong();
    }

    /** A wall in the middle of a chunk goes or comes back. */
    private void change() {
        int chunk = changed / 2 % 36;
        int x = chunk % 6 * 16 + 8;
        int z = chunk / 6 * 16 + 8;
        city.setWall(x, z, TileSide.MINUS_X, 0, changed++ % 2 == 0 ? city.group("wall") : 0);
        long start = System.nanoTime();
        city.update(start);
        changes.add((System.nanoTime() - start) / 1e6f);
    }

    /** After everything was drawn: the frame's CPU time, and that of a fixed sum, as a phone changes its clock. */
    private void drawn() {
        if (begun == 0L || time < WARM || time > WARM + ROUND) {
            return;
        }
        long now = TilesDemo.cpuNanos.getAsLong();
        float took = (now - begun) / 1e6f;
        double x = burnt % 1.0 + 1.0;
        for (int i = 1; i <= 60_000; i++) {
            x = x * 0.999 + 1.0 / (x + i);
        }
        burnt = x;
        cpu.add(took);
        share.add(took / ((TilesDemo.cpuNanos.getAsLong() - now) / 1e6f));
    }

    private void summary() {
        String line = String.format(Locale.ROOT, "%d draw calls at most, CPU %.2f ms a frame (%.2f sums%s), a changed"
                + " chunk %.2f ms (95%%: %.2f)", calls, of(cpu, 0.5f), of(share, 0.5f), burnt > 0.0 ? "" : " wrong",
                of(changes, 0.5f), of(changes, 0.95f));
        tell(line);
        text += "\n" + line;
    }

    private static float of(FloatArray values, float part) {
        if (values.size == 0) {
            return -1f;
        }
        FloatArray sorted = new FloatArray(values);
        sorted.sort();
        return sorted.get(Math.min(sorted.size - 1, (int) (sorted.size * part)));
    }
}
