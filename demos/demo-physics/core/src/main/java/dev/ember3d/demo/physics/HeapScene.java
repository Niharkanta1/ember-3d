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
import dev.ember3d.render.Model;
import java.util.Locale;

/**
 * 200 crates, balls and barrels fall on uneven ground and come to rest (F3-060), with a blue zone beside them.
 * "Measure" times the same heap without drawing.
 */
final class HeapScene extends ThrowScene {

    private static final int BODIES = 200;
    /** The first steps of the heap, in which most of it falls and lands. */
    private static final int FALLING = 120;
    /** Cells of one metre along each side of the ground; the model has the same. */
    private static final int CELLS = 24;
    private static final String[] PREFABS = {"prefab.crate", "prefab.ball", "prefab.barrel"};

    private final IntArray heap = new IntArray();
    private final CastHit hit = new CastHit();
    private int zone;
    private float falling;

    @Override
    void build(EngineContext context) {
        addGround();
        addZone();
    }

    @Override
    void restart() {
        clear(heap);
        spawnHeap(world(), heap);
        falling = 0f;
    }

    @Override
    int zone() {
        return zone;
    }

    @Override
    String status(int second) {
        if (second == 2) {
            falling = timer.average();   // the second in which most bodies fall and land
        }
        return String.format(Locale.ROOT, "step while falling: %.2f ms", falling);
    }

    @Override
    Scene other() {
        return PhysicsDemo.mapScene(PhysicsDemo.YARD);
    }

    @Override
    String otherName() {
        return "Yard";
    }

    /** The ground's collision mesh from a function, as a game with generated land makes it. */
    private void addGround() {
        int entity = world().create();
        world().add(entity, new Transform());
        world().add(entity, new Model()).asset = "model.ground";
        world().add(entity, ground(CELLS));
    }

    /** A zone beside the heap; its model is a see-through box of the same size. */
    private void addZone() {
        zone = world().create();
        Transform t = world().add(zone, new Transform());
        t.position.set(4f, 0.6f, 0f);
        t.scale.set(3f, 1.6f, 5f);
        world().add(zone, new Model()).asset = "model.zone";
        world().add(zone, zoneBody());
    }

    /** One metre wide; the Transform's scale makes it larger. */
    private static RigidBody zoneBody() {
        RigidBody body = new RigidBody();
        body.trigger = true;
        return body;
    }

    private void spawnHeap(World target, IntArray out) {
        RandomXS128 random = new RandomXS128(302L);
        for (int i = 0; i < BODIES; i++) {
            float x = (i % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            float z = (i / 5 % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            out.add(context().prefabs().spawn(target, PREFABS[i % PREFABS.length], x, 2f + (i / 25) * 1.1f, z));
        }
    }

    /**
     * The same heap in a world of its own, stepped for 25 s of its time without drawing in between, so the processor
     * runs at full speed: a game with time to spare gets a slower one, and its times say little. After a first run that
     * does not count: the heap alone, with hits reported, and with 50 zones, 10 of them in the heap.
     */
    @Override
    String measure() {
        long[] time = new long[FALLING];
        run(time, false, false);
        long[] plain = new long[1500];
        String queries = run(plain, false, false);
        run(time, true, false);
        float hits = percentile(time, 0, FALLING, 50);
        long[] zones = new long[1500];
        run(zones, false, true);
        return String.format(Locale.ROOT,
                "Measured: falling %.2f ms median, %.2f p95   |   after 25 s %.3f ms\n"
                        + "with hits %.2f   |   with 50 zones %.2f, after 25 s %.3f\n%s",
                percentile(plain, 0, FALLING, 50), percentile(plain, 0, FALLING, 95), percentile(plain, 1440, 1500, 50),
                hits, percentile(zones, 0, FALLING, 50), percentile(zones, 1440, 1500, 50), queries);
    }

    /** Steps the heap once for each place of {@code time}; gives the times of rays and casts into it afterwards. */
    private String run(long[] time, boolean hits, boolean zones) {
        World lab = new World(false);
        Physics bodies = new Physics(lab, context().assets(), context().events());
        int ground = lab.create();
        lab.add(ground, new Transform());
        lab.add(ground, ground(CELLS));
        IntArray spawned = new IntArray();
        spawnHeap(lab, spawned);
        if (hits) {
            // Never reached, but from now on the library reports every contact.
            lab.get(spawned.get(0), RigidBody.class).hitSpeed = 1000f;
        }
        for (int i = 0; zones && i < 50; i++) {
            int entity = lab.create();
            lab.add(entity, new Transform()).position.set(i < 10 ? i % 5 - 2f : 20f + 2f * i, 0.8f, i % 2 - 0.5f);
            lab.add(entity, zoneBody());
        }
        bodies.step(0f);
        for (int i = 0; i < time.length; i++) {
            long start = System.nanoTime();
            bodies.step(1f / 60f);
            time[i] = System.nanoTime() - start;
        }
        String queries = String.format(Locale.ROOT, "100 rays %.2f ms   |   20 capsule casts %.2f ms",
                queries(bodies, 100, false), queries(bodies, 20, true));
        bodies.dispose();
        return queries;
    }

    /** The median time of so many rays or capsule casts down into the heap, in milliseconds. */
    private float queries(Physics bodies, int count, boolean capsules) {
        long[] time = new long[40];
        RandomXS128 random = new RandomXS128(7L);
        Vector3 from = new Vector3();
        Vector3 down = new Vector3(0f, -1f, 0f);
        for (int round = 0; round < time.length; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < count; i++) {
                from.set(random.nextFloat() * 6f - 3f, 6f, random.nextFloat() * 6f - 3f);
                if (capsules) {
                    bodies.capsuleCast(from, 0.3f, 1.8f, null, down, 10f, ALL, World.NONE, hit);
                } else {
                    bodies.raycast(from, down, 10f, ALL, hit);
                }
            }
            time[round] = System.nanoTime() - start;
        }
        return percentile(time, 0, time.length, 50);
    }

}
