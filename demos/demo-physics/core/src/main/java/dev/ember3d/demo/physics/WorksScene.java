package dev.ember3d.demo.physics;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.animation.RootMotionSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.camera.SideCameraSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.Crushed;
import dev.ember3d.kit.character.GroundShadowSystem;
import dev.ember3d.kit.character.Jumped;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.kit.character.WallMoves;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.physics.Joint;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.PathMoverArrived;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.scene3d.LevelLoader;
import java.util.Locale;

/**
 * A character to walk with (WASD or the stick, F3-064), that jumps, climbs a shaft between two walls, hangs on its edge
 * and goes through boards (F3-065), among doors that close, a hanging bridge, a lamp on a rope, a plate on a spring, a
 * lift on call, a ferry and a wheel (F3-063). All of it is in the map {@code map.works}; the code has the character's
 * systems, the button that calls the lift (E), the cameras and the caption. The camera follows from behind, is turned
 * with the arrows, the right stick, a drag on the right half of the screen or the mouse (M catches it), and changes to
 * a side view with V (F3-066). It is the dummy of KayKit, which throws with F and dodges with Q (F3-068, see
 * {@link WalkerMotions}). Open the map in the editor (F2) to change it, and play it there (F5).
 */
final class WorksScene extends YardScene {

    private static final int MANY = 100;
    private static final float STEP = 1f / 60f;
    private static final String LIFT = "lift";
    private static final String DOOR = "door-l";
    private static final String WALKER = "walker";
    private static final int WALKERS = 20;
    private static final int MACHINES = 50;
    private static final int PROPS = 200;
    /** Below this the character is put back, in metres. */
    private static final float LOST = -15f;

    private int arrived = -1;
    private int walker = World.NONE;
    private FollowCamera follow;
    private SideCamera side;
    private boolean caught;
    private final Vector3 start = new Vector3();
    private float landed;
    private String jumped = "";
    private int crushed;
    private WalkerMotions motions;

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
        context.events().on(Landed.class, l -> landed = l.speed());
        context.events().on(Crushed.class, c -> crushed++);
        context.events().on(Jumped.class, j -> jumped = ", last jump " + j.kind());
        motions = new WalkerMotions(context, world());
        orbit.enabled = false;
        follow = world().add(world().create(), new FollowCamera());
        side = world().add(world().create(), new SideCamera());
        side.enabled = false;
        side.distance = 14f;
        world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(), context.input(),
                new PhysicsCameraProbe(physics)));
        world().addSystem(new SideCameraSystem(world(), context.renderer().camera(), context.time()));
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
    }

    @Override
    void addSystems(EngineContext context) {
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        world().addSystem(new RootMotionSystem(world(), context.assets(), context.events()));   // before the next
        PhysicsCharacters characters = new PhysicsCharacters(physics);
        world().addSystem(new CharacterControllerSystem(world(), context.events(), characters));
        world().addSystem(new GroundShadowSystem(world(), characters));
    }

    @Override
    void addButtons(Table row) {
        row.add(button("Lift", this::callLift)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
        row.add(button("View", () -> setSideView(!side.enabled))).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
    }

    @Override
    void control() {
        if (context().input().justPressed("lift")) {
            callLift();
        }
        if (context().input().justPressed("view")) {
            setSideView(!side.enabled);
        }
        if (context().input().justPressed("mouse")) {
            caught = !caught;
            context().input().setMouseCaught(caught);
        }
        int now = level.find(WALKER);
        if (now != walker) {   // also after "Again"
            motions.clear();
            walker = now;
            follow.target = now == World.NONE ? null : world().ref(now);
            side.target = follow.target;
            if (now != World.NONE) {
                setSideView(side.enabled);
                follow.yaw = 100f;   // behind the character is the bridge
                start.set(world().get(now, Transform.class).position);
            }
        }
        motions.update(walker);
        if (walker != World.NONE && world().get(walker, Transform.class).position.y < LOST) {
            world().get(walker, Transform.class).teleport(start.x, start.y, start.z);
        }
    }

    private void setSideView(boolean on) {
        side.enabled = on;
        follow.enabled = !on;
        CharacterControls controls = walker == World.NONE ? null : world().get(walker, CharacterControls.class);
        if (controls != null) {
            controls.sideAxis.set(on ? side.axis : Vector3.Zero);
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
        return open + "   |   the lift " + (arrived < 0 ? "waits" : arrived == 0 ? "is down" : "is up")
                + walking();
    }

    private String walking() {
        CharacterController c = walker == World.NONE ? null : world().get(walker, CharacterController.class);
        if (c == null) {
            return "";
        }
        String on = c.ground == World.NONE ? null : world().name(c.ground);
        return String.format(Locale.ROOT,
                "\nSPACE: jump, C: drop, F: throw, Q: dodge, V: view   |   %s, %.1f m/s\nlast landing %.1f m/s%s%s",
                c.grounded ? "on " + (on == null ? "the ground" : on) : inTheAir(),
                Math.hypot(c.velocity.x, c.velocity.z), landed, jumped, crushed == 0 ? "" : "   |   crushed " + crushed);
    }

    private String inTheAir() {
        LedgeGrab ledge = world().get(walker, LedgeGrab.class);
        WallMoves walls = world().get(walker, WallMoves.class);
        return ledge != null && ledge.hanging ? "hanging" : ledge != null && ledge.climbing ? "climbing"
                : walls != null && walls.sliding ? "sliding down a wall" : "in the air";
    }

    @Override
    Scene other() {
        context().input().setMouseCaught(false);
        return new HillsScene();
    }

    @Override
    String otherName() {
        return "Hills";
    }

    /** 100 doors swinging, what making them costs, and what 100 movers cost besides their bodies; and walkers. */
    @Override
    String measure() {
        doors();
        float[] doors = doors();
        platforms(true);
        float moved = platforms(true);
        float plain = platforms(false);
        return String.format(Locale.ROOT,
                "Measured: %d doors swinging %.2f ms a step, the camera %.3f a frame\n"
                        + "made with joints in %.2f ms, joints alone %.2f\n"
                        + "%d movers %.3f ms a step, by code %.3f, %d animators %.3f\n%s", MANY, doors[0],
                walker == World.NONE ? 0f : camera(), doors[1], doors[1] - doors[2], MANY, moved, plain, MACHINES,
                machines(), walkers());
    }

    /** The median frame of a follow camera that turns around where the character stands, in this scene; in ms. */
    private float camera() {
        World lab = new World(false);
        int stand = lab.create();
        lab.add(stand, new Transform()).teleport(world().get(walker, Transform.class).position);
        FollowCamera rig = lab.add(lab.create(), new FollowCamera());
        rig.target = lab.ref(stand);
        PhysicsCameraProbe probe = new PhysicsCameraProbe(physics);
        lab.addSystem(new FollowCameraSystem(lab, new PerspectiveCamera(60f, 1280f, 720f), context().time(),
                context().input(), (from, way, distance, radius, mask, ignore) ->
                probe.free(from, way, distance, radius, mask, walker)));
        long[] time = new long[2000];
        for (int i = 0; i < time.length; i++) {
            rig.yaw = i;
            long start = System.nanoTime();
            lab.runPhase(Phase.LATE, context().time());
            time[i] = System.nanoTime() - start;
        }
        return percentile(time, 500, time.length, 50);
    }

    /** The median frame of characters' state machines while they walk, run, jump and land; in ms (F3-069). */
    private float machines() {
        World lab = new World(false);
        CharacterController[] all = new CharacterController[MACHINES];
        for (int i = 0; i < MACHINES; i++) {
            all[i] = lab.get(context().prefabs().spawn(lab, "prefab.walker", i, 0f, 0f), CharacterController.class);
        }
        lab.addSystem(new CharacterAnimationSystem(lab, context().events()));
        lab.addSystem(new AnimationStatesSystem(lab, context().assets(), context().events()));
        long[] time = new long[1000];
        for (int frame = 0; frame < time.length; frame++) {
            for (int i = 0; i < MACHINES; i++) {
                int at = (frame + i * 7) % 120;
                all[i].grounded = at < 80;
                all[i].velocity.set(at * 0.05f, at < 80 ? 0f : 100f - at, 0f).scl(1f, 0.2f, 1f);
            }
            long start = System.nanoTime();
            lab.runPhase(Phase.UPDATE, context().time());
            time[frame] = System.nanoTime() - start;
        }
        return percentile(time, 200, time.length, 50);
    }

    /** The time of characters that run and jump about among crates, barrels, balls, walls and boards in the yard. */
    private String walkers() {
        World lab = new World(false);
        Physics physics = new Physics(lab, context().assets(), context().events());
        new LevelLoader(context().assets(), context().prefabs()).load(lab, GROUND);
        for (int i = 0; i < PROPS; i++) {
            context().prefabs().spawn(lab, PREFABS[i % PREFABS.length], i % 20 - 10f, 2f, i / 20 * 1.5f - 7f);
        }
        for (int i = 0; i < 8; i++) {
            box(lab, RigidBody.Type.STATIC, i % 4 * 5f - 8f, 1f, i / 4 * 6f - 3f);
            int board = box(lab, RigidBody.Type.STATIC, i % 4 * 5f - 6f, 0.05f, i / 4 * 6f - 3f);
            lab.get(board, RigidBody.class).oneWay = true;
        }
        Intent[] all = new Intent[WALKERS];
        CharacterController[] controllers = new CharacterController[WALKERS];
        Transform[] places = new Transform[WALKERS];
        for (int i = 0; i < WALKERS; i++) {
            int entity = context().prefabs().spawn(lab, "prefab.walker", i % 5 * 4f - 8.5f, 3f, i / 5 * 4f - 6.5f);
            all[i] = lab.add(entity, new Intent());
            controllers[i] = lab.get(entity, CharacterController.class);
            places[i] = lab.get(entity, Transform.class);
        }
        StepTimer characters = new StepTimer();
        long[] bodies = new long[480];
        int inAir = 0;
        lab.addSystem(new StepTimer.Start(lab, characters));
        lab.addSystem(new CharacterControllerSystem(lab, context().events(), new PhysicsCharacters(physics)));
        lab.addSystem(new StepTimer.Stop(lab, characters));
        for (int step = 0; step < bodies.length; step++) {
            for (int i = 0; i < WALKERS; i++) {
                float way = i * 70f + step / 90 * 130f;
                all[i].moveX = MathUtils.sinDeg(way);
                all[i].moveZ = MathUtils.cosDeg(way);
                all[i].jump |= (step + i * 7) % 150 == 0;
                all[i].jumpHeld = true;
            }
            if (step == 120) {   // the props have come down
                characters.finish();
            }
            lab.runPhase(Phase.FIXED, context().time());
            long start = System.nanoTime();
            physics.step(STEP);
            bodies[step] = System.nanoTime() - start;
            for (CharacterController c : controllers) {
                inAir += step >= 120 && !c.grounded ? 1 : 0;
            }
        }
        characters.finish();
        int there = 0;
        for (Transform place : places) {
            there += place.position.y > LOST ? 1 : 0;
        }
        physics.dispose();
        return String.format(Locale.ROOT, "%d characters (%d %% in the air) among %d bodies %.2f ms, the bodies %.2f",
                there, inAir * 100 / (WALKERS * (bodies.length - 120)), PROPS, characters.average(),
                percentile(bodies, 120, bodies.length, 50));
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
