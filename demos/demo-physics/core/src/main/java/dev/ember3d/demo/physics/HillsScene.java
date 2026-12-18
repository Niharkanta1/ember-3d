package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;
import java.util.Arrays;
import java.util.Locale;

/**
 * Ground as a height field of 65 x 65 samples (F3-076), with three capsules walking round over its bumps and up its
 * slope, and barrels as cylinders that roll down it. The caption shows what making the ground took; "Measure" makes it
 * 3 x 10 times and compares capsules walking on it with the same ground as a mesh.
 */
final class HillsScene extends ThrowScene {

    private static final String BARREL = "prefab.rolling-barrel";
    private static final int BARRELS = 6;
    private static final int WALKERS = 3;
    /** Where the walkers go round, and how far from it they start. */
    private static final Vector3 CENTRE = new Vector3(1f, 0f, 0f);
    private static final float[] WALK_RADII = {4f, 7f, 10f};
    /** Rounds of {@link #MAKES} makes each, as the spec measures them. */
    private static final int ROUNDS = 3;
    private static final int MAKES = 10;
    private static final int LAB_WALKERS = 20;
    private static final int LAB_STEPS = 300;

    private final IntArray barrels = new IntArray();
    private final IntArray walkers = new IntArray();
    private CircleWalkerSystem walking;
    private int ground;
    private float made;

    @Override
    void addSystems(EngineContext context) {
        walking = new CircleWalkerSystem(world(), physics, CENTRE);
        world().addSystem(walking);
    }

    @Override
    void build(EngineContext context) {
        ground = world().create();
        world().add(ground, new Transform()).teleport(HillGround.CORNER, 0f, HillGround.CORNER);
        world().add(ground, HillGround.body());
        long start = System.nanoTime();
        physics.makeBodies();
        made = (System.nanoTime() - start) / 1e6f;
        int drawn = world().create();
        world().add(drawn, new Transform());   // the model is drawn about the middle
        world().add(drawn, new Model()).asset = "model.hills";
        orbit.distance = 26f;
        orbit.focus.set(3f, 1f, 0f);
    }

    @Override
    void restart() {
        clear(barrels);
        clear(walkers);
        for (int i = 0; i < BARRELS; i++) {
            int barrel = context().prefabs().spawn(world(), BARREL, 8f, HillGround.RISE + 0.5f, -7.5f + i * 3f);
            world().get(barrel, Transform.class).rotation.setEulerAngles(0f, 90f, 0f);   // lying, across the slope
            barrels.add(barrel);
        }
        for (int i = 0; i < WALKERS; i++) {
            float x = CENTRE.x + WALK_RADII[i];
            int walker = world().create();
            world().add(walker, new Transform()).teleport(x, HillGround.height(x, 0f) + 0.05f, 0f);
            world().add(walker, new Model()).asset = "model.walker";
            world().add(walker, new CapsuleBody());
            walkers.add(walker);
        }
    }

    @Override
    int zone() {
        return World.NONE;
    }

    @Override
    String status(int second) {
        float lowest = Float.MAX_VALUE;
        for (int i = 0; i < barrels.size; i++) {
            lowest = Math.min(lowest, world().get(barrels.get(i), Transform.class).position.x);
        }
        return String.format(Locale.ROOT, "ground 65 x 65 made in %.2f ms   |   sliding %d   |   barrels at x %.1f",
                made, walking.sliding(), lowest);
    }

    @Override
    Scene other() {
        return new HeapScene();
    }

    @Override
    String otherName() {
        return "Heap";
    }

    /**
     * Making the ground 3 x 10 times, after the scene's own first make, which also loads the code (shown by itself);
     * and 20 capsules walking 5 s on it and on the same ground as a mesh.
     */
    @Override
    String measure() {
        StringBuilder rounds = new StringBuilder();
        float worst = 0f;
        for (int round = 0; round < ROUNDS; round++) {
            long[] time = makes(MAKES);
            float median = percentile(time, 0, MAKES, 50);
            float most = percentile(time, 0, MAKES, 100);
            worst = Math.max(worst, most);
            rounds.append(String.format(Locale.ROOT, "%s%.2f/%.2f", round == 0 ? "" : ", ", median, most));
        }
        return String.format(Locale.ROOT,
                "Made 65 x 65, median/worst of 10: %s ms, worst %.2f (first %.2f)\n"
                        + "20 walkers a step: height field %.3f ms, mesh %.3f",
                rounds, worst, made, walk(true), walk(false));
    }

    /** The times of making the ground {@code count} times, each in a world of its own. */
    private long[] makes(int count) {
        long[] time = new long[count];
        float[] heights = HillGround.heights();
        for (int i = 0; i < count; i++) {
            World lab = new World(false);
            Physics bodies = new Physics(lab, context().assets(), context().events());
            int entity = lab.create();
            lab.add(entity, new Transform());
            lab.add(entity, new RigidBody().heightField(heights, HillGround.SAMPLES, HillGround.CELL));
            long start = System.nanoTime();
            bodies.makeBodies();
            time[i] = System.nanoTime() - start;
            bodies.dispose();
        }
        return time;
    }

    /** The median time of a step with {@link #LAB_WALKERS} capsules walking round, in milliseconds. */
    private float walk(boolean heightField) {
        World lab = new World(false);
        Physics bodies = new Physics(lab, context().assets(), context().events());
        lab.addSystem(new CircleWalkerSystem(lab, bodies, CENTRE));
        lab.addSystem(new PhysicsSystem(lab, bodies));
        int entity = lab.create();
        lab.add(entity, new Transform()).teleport(HillGround.CORNER, 0f, HillGround.CORNER);
        lab.add(entity, heightField ? HillGround.body() : HillGround.mesh());
        for (int i = 0; i < LAB_WALKERS; i++) {
            float x = CENTRE.x + 2f + i * 0.6f;
            int walker = lab.create();
            lab.add(walker, new Transform()).teleport(x, HillGround.height(x, 0f) + 0.05f, 0f);
            lab.add(walker, new CapsuleBody());
        }
        bodies.step(0f);
        long[] time = new long[LAB_STEPS];
        for (int i = 0; i < LAB_STEPS; i++) {
            long start = System.nanoTime();
            lab.runPhase(Phase.FIXED, context().time());
            time[i] = System.nanoTime() - start;
        }
        bodies.dispose();
        Arrays.sort(time);
        return time[LAB_STEPS / 2] / 1e6f;
    }
}
