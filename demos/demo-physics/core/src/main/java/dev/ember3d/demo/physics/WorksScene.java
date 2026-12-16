package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.Joint;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.PathMoverArrived;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import java.util.Locale;

/**
 * Doors that close, a hanging bridge, a lamp on a rope, a plate on a spring, a lift on call, a ferry and a wheel
 * (F3-063). All of it is in the map {@code map.works}; the code only has the button that calls the lift (E) and the
 * caption. Open the map in the editor (F2) to change it, and play it there (F5).
 */
final class WorksScene extends YardScene {

    private static final int MANY = 100;
    private static final float STEP = 1f / 60f;
    private static final String LIFT = "lift";
    private static final String DOOR = "door-l";

    private int arrived = -1;

    WorksScene(String map) {
        super(map);
    }

    @Override
    void build(EngineContext context) {
        context.events().on(PathMoverArrived.class, a -> {
            if (a.entity() == level.find(LIFT)) {
                arrived = a.point();
            }
        });
    }

    @Override
    void addButtons(Table row) {
        row.add(button("Lift", this::callLift)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
    }

    @Override
    void control() {
        if (context().input().justPressed("lift")) {
            callLift();
        }
    }

    private void callLift() {
        int lift = level.find(LIFT);
        PathMover mover = lift == World.NONE ? null : world().get(lift, PathMover.class);
        if (mover != null) {
            mover.running = true;
        }
    }

    @Override
    String status(int second) {
        int door = level.find(DOOR);
        String open = door == World.NONE || !world().has(door, Joint.class) ? "no door"
                : String.format(Locale.ROOT, "the left door is %.0f degrees open",
                        Math.abs(physics.getJointPosition(door)));
        return open + "   |   the lift " + (arrived < 0 ? "waits" : arrived == 0 ? "is down" : "is up");
    }

    @Override
    Scene other() {
        return new HeapScene();
    }

    @Override
    String otherName() {
        return "Heap";
    }

    /** 100 doors swinging, what making them costs, and what 100 movers cost besides their bodies. */
    @Override
    String measure() {
        doors();
        float[] doors = doors();
        platforms(true);
        float moved = platforms(true);
        float plain = platforms(false);
        return String.format(Locale.ROOT,
                "Measured: %d doors swinging %.2f ms a step, making them with their joints %.2f ms, joints alone %.2f\n"
                        + "%d movers %.3f ms a step, their bodies moved by code %.3f", MANY, doors[0], doors[1],
                doors[1] - doors[2], MANY, moved, plain);
    }

    private static int box(World lab, RigidBody.Type type, float x, float y, float z) {
        int entity = lab.create();
        lab.add(entity, new Transform()).teleport(x, 1f, z);
        RigidBody body = lab.add(entity, new RigidBody());
        body.type = type;
        body.halfExtents.set(0.5f, y, y == 1f ? 0.04f : 0.5f);
        return entity;
    }

    /** A step with the doors swinging, making doors and joints, and making the same doors without joints; in ms. */
    private static float[] doors() {
        float[] out = new float[3];
        for (int joints = 1; joints >= 0; joints--) {
            World lab = new World(false);
            Physics physics = new Physics(lab);
            int[] doors = new int[MANY];
            for (int i = 0; i < MANY; i++) {
                doors[i] = box(lab, RigidBody.Type.DYNAMIC, i % 10 * 3f, 1f, i / 10 * 3f);
                if (joints == 1) {
                    Joint joint = lab.add(doors[i], new Joint());
                    joint.anchor.set(-0.5f, 0f, 0f);
                    joint.min = -100f;
                    joint.max = 100f;
                    joint.spring = 1f;
                    joint.damping = 0f;
                }
            }
            long start = System.nanoTime();
            physics.makeBodies();
            out[2 - joints] = (System.nanoTime() - start) / 1e6f;
            if (joints == 1) {
                for (int door : doors) {
                    physics.setSpin(door, 0f, 200f, 0f);
                }
                long[] time = new long[300];
                for (int i = 0; i < time.length; i++) {
                    start = System.nanoTime();
                    physics.step(STEP);
                    time[i] = System.nanoTime() - start;
                }
                out[0] = percentile(time, 0, time.length, 50);
            }
            physics.dispose();
        }
        return out;
    }

    /** The median step with kinematic bodies on their way, moved by {@link PathMover}s or here; in ms. */
    private static float platforms(boolean movers) {
        World lab = new World(false);
        Physics physics = new Physics(lab);
        int[] decks = new int[MANY];
        for (int i = 0; i < MANY; i++) {
            decks[i] = box(lab, RigidBody.Type.KINEMATIC, i % 10 * 3f, 0.1f, i / 10 * 3f);
            if (movers) {
                PathMover mover = lab.add(decks[i], new PathMover());
                mover.by.set(0f, 4f, 0f);
                mover.spin.set(0f, 20f, 0f);
            }
        }
        long[] time = new long[600];
        for (int i = 0; i < time.length; i++) {
            if (!movers) {
                for (int deck : decks) {
                    Transform t = lab.get(deck, Transform.class);
                    t.position.y = 1f + MathUtils.sin(i * 0.02f);
                    t.setRotation(i / 3f, 0f, 0f);
                }
            }
            long start = System.nanoTime();
            physics.step(STEP);
            time[i] = System.nanoTime() - start;
        }
        physics.dispose();
        return percentile(time, 0, time.length, 50);
    }
}
