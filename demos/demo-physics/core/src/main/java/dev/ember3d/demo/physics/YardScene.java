package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.Locale;

/**
 * A level whose bodies come from the word {@code body} on its nodes and objects (F3-062): hills, walls, a ramp and a
 * gate with a hidden zone from glTF, and a map over it with crates, barrels and tables that have room under them.
 * There is no code for any of them. Open {@code map.yard} in the editor (F2) to move things, and play it there (F5).
 */
class YardScene extends ThrowScene {

    static final String GROUND = "level.yard";
    static final String[] PREFABS = {"prefab.crate", "prefab.ball", "prefab.barrel"};
    private static final float STEP = 1f / 60f;

    private final String map;
    private final CastHit hit = new CastHit();
    Level level;
    private float loading;
    private float bodies;

    /** {@code map} is a map's or a level's asset ID. */
    YardScene(String map) {
        this.map = map;
    }

    @Override
    void build(EngineContext context) {
        // Everything is in the map.
    }

    @Override
    final void restart() {
        if (level != null) {
            level.unload();
        }
        long start = System.nanoTime();
        level = new LevelLoader(context().assets(), context().prefabs()).load(world(), map);
        long loaded = System.nanoTime();
        context().renderer().environment().show(level.environment());
        if (level.environment() != null && world().has(sun, DirectionalLight.class)) {
            world().remove(sun, DirectionalLight.class);   // the file has its own
        }
        physics.makeBodies();
        loading = (loaded - start) / 1e6f;
        bodies = (System.nanoTime() - loaded) / 1e6f;
    }

    /** The gate's zone; a map played from the editor may have none. */
    @Override
    int zone() {
        return level.find("gate");
    }

    @Override
    String status(int second) {
        return String.format(Locale.ROOT, "loading the level %.1f ms, its bodies %.1f ms", loading, bodies);
    }

    @Override
    Scene other() {
        return new WorksScene(PhysicsDemo.WORKS);
    }

    @Override
    String otherName() {
        return "Works";
    }

    /** What loading costs: the yard with 200 props, rooms of 40 bodies in a running game, and a large mesh. */
    @Override
    String measure() {
        float first = yardWithProps();
        float second = yardWithProps();
        World lab = new World(false);
        Physics physics = new Physics(lab, context().assets(), context().events());
        long[] time = new long[50];
        for (int room = 0; room < time.length; room++) {
            for (int i = 0; i < 40; i++) {
                int prop = context().prefabs().spawn(lab, PREFABS[i % PREFABS.length], i * 2f, 0f, room * 2f);
                lab.get(prop, RigidBody.class).type = RigidBody.Type.STATIC;
            }
            long start = System.nanoTime();
            physics.step(STEP);
            time[room] = System.nanoTime() - start;
        }
        String text = String.format(Locale.ROOT,
                "Measured: bodies of the yard and 200 props %.1f ms, again %.1f ms\n"
                        + "40 bodies in a step %.2f ms, longest %.2f\n"
                        + "100 rays over 2000 bodies %.2f ms   |   ", first, second,
                percentile(time, 1, time.length, 50), percentile(time, 1, time.length, 100), rays(physics));
        physics.dispose();
        return text + String.format(Locale.ROOT, "a mesh of 100 352 triangles %.0f ms", largeMesh());
    }

    /** The time makeBodies() takes for the level with 200 props, in milliseconds. */
    private float yardWithProps() {
        World lab = new World(false);
        Physics physics = new Physics(lab, context().assets(), context().events());
        new LevelLoader(context().assets(), context().prefabs()).load(lab, GROUND);
        for (int i = 0; i < 200; i++) {
            context().prefabs().spawn(lab, PREFABS[i % PREFABS.length], i % 20 - 10f, 3f, i / 20 - 5f);
        }
        long start = System.nanoTime();
        physics.makeBodies();
        float time = (System.nanoTime() - start) / 1e6f;
        physics.dispose();
        return time;
    }

    private float rays(Physics physics) {
        long[] time = new long[40];
        RandomXS128 random = new RandomXS128(7L);
        Vector3 from = new Vector3();
        Vector3 down = new Vector3(0f, -1f, 0f);
        for (int round = 0; round < time.length; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < 100; i++) {
                from.set(random.nextFloat() * 78f, 6f, random.nextFloat() * 98f);
                physics.raycast(from, down, 10f, ALL, hit);
            }
            time[round] = System.nanoTime() - start;
        }
        return percentile(time, 0, time.length, 50);
    }

    private float largeMesh() {
        World lab = new World(false);
        Physics physics = new Physics(lab, context().assets(), context().events());
        int ground = lab.create();
        lab.add(ground, new Transform());
        lab.add(ground, ground(224));
        long start = System.nanoTime();
        physics.makeBodies();
        float time = (System.nanoTime() - start) / 1e6f;
        physics.dispose();
        return time;
    }
}
