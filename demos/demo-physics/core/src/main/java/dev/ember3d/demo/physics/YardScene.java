package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.animation.RootMotionSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.camera.SideCameraSystem;
import dev.ember3d.core.Log;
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
import dev.ember3d.kit.common.TriggerZoneSystem;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.travel.ExitTaken;
import dev.ember3d.kit.travel.MapExitSystem;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.EnvironmentAreaSystem;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.Locale;

/**
 * A level whose bodies come from the word {@code body} on its nodes and objects (F3-062): hills, walls, a ramp and a
 * gate with a hidden zone from glTF, and a map over it with crates, barrels and tables that have room under them.
 * There is no code for any of them. Open {@code map.yard} in the editor to move things, and play it there (F5).
 *
 * <p>A character walks in it (WASD or the stick, F3-064). The camera follows from behind, is turned with the arrows,
 * the right stick, a drag on the right half of the screen or the mouse (M catches it), and changes to a side view with V
 * (F3-066). It is the dummy of KayKit, which throws with F and dodges with Q (F3-068, see {@link WalkerMotions}). The
 * gate is an exit to {@code map.works} (F3-126); the view and the caught mouse are carried over.
 */
class YardScene extends ThrowScene {

    static final String GROUND = "level.yard";
    static final String[] PREFABS = {"prefab.crate", "prefab.ball", "prefab.barrel"};
    private static final float STEP = 1f / 60f;
    private static final String WALKER = "walker";
    private static final Log LOG = Log.get("demo");
    /** Below this the character is put back, in metres. */
    static final float LOST = -15f;

    /** What goes with the character from map to map. */
    private record Carried(boolean sideView, boolean mouseCaught) {
    }

    private final String map;
    private final String arrival;   // a spawn point's tag, or null: where the map has the character
    private final CastHit hit = new CastHit();
    Level level;
    private float loading;
    private float bodies;
    int walker = World.NONE;
    private FollowCamera follow;
    private SideCamera side;
    private EnvironmentAreaSystem areas;
    private boolean caught;
    private final Vector3 start = new Vector3();
    private float landed;
    private String jumped = "";
    private int crushed;
    private Carried carried;     // from the scene before, or null
    private Carried leaving;
    private WalkerMotions motions;

    /** {@code map} is a map's or a level's asset ID. */
    YardScene(String map, String arrival) {
        this.map = map;
        this.arrival = arrival;
    }

    @Override
    void build(EngineContext context) {
        context.events().on(Landed.class, l -> landed = l.speed());
        context.events().on(Crushed.class, c -> crushed++);
        context.events().on(Jumped.class, j -> jumped = ", last jump " + j.kind());
        motions = new WalkerMotions(context, world());
        follow = world().add(world().create(), new FollowCamera());
        side = world().add(world().create(), new SideCamera());
        side.enabled = false;
        side.distance = 14f;
        world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(), context.input(),
                new PhysicsCameraProbe(physics)));
        world().addSystem(new SideCameraSystem(world(), context.renderer().camera(), context.time()));
        areas = new EnvironmentAreaSystem(world(), context.renderer().environment(), context.renderer().camera());
        world().addSystem(areas);   // the cave (F3-124), by where the walker is
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        if (carried != null) {
            side.enabled = carried.sideView();
            caught = carried.mouseCaught();
        }
        world().addSystem(new TriggerZoneSystem(world(), context.events()));
        world().addSystem(new MapExitSystem(world(), context, this::next));
        context.events().on(ExitTaken.class, e -> leaving = new Carried(side.enabled, caught));
    }

    /** The scene behind an exit; {@link ExitTaken} has been heard. */
    private Scene next(String map, String arrival) {
        YardScene next = PhysicsDemo.walkScene(map, arrival);
        next.carried = leaving;
        return next;
    }

    /** Puts the character at the arrival, facing as the spawn point does. */
    private void arrive() {
        int hero = level.find(WALKER);
        if (hero == World.NONE) {
            return;
        }
        world().tag(hero, "player");   // the exits' zones let only this one through
        if (arrival == null) {
            return;
        }
        IntArray places = level.spawnPoints(arrival, new IntArray());
        if (places.isEmpty()) {
            LOG.warn(map + " has no spawn point \"" + arrival + "\"; the character starts where the map has it");
            return;
        }
        Transform place = world().get(places.first(), Transform.class);
        Transform t = world().get(hero, Transform.class);
        t.rotation.set(place.rotation);
        t.teleport(place.position);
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
        row.add(button("View", () -> setSideView(!side.enabled))).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
    }

    @Override
    void control() {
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
            orbit.enabled = now == World.NONE;
            if (now != World.NONE) {
                setSideView(side.enabled);
                Transform t = world().get(now, Transform.class);
                follow.yaw = arrival == null && PhysicsDemo.WORKS.equals(map) ? 100f   // behind it is the bridge
                        : t.rotation.getYaw();
                start.set(t.position);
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
        arrive();
        areas.follow(world().findByName("walker"));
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
        return String.format(Locale.ROOT, "loading the level %.1f ms, its bodies %.1f ms", loading, bodies)
                + walking();
    }

    /** What the character does, on lines of its own; empty without one. */
    final String walking() {
        CharacterController c = walker == World.NONE ? null : world().get(walker, CharacterController.class);
        if (c == null) {
            return "";
        }
        String on = c.ground == World.NONE ? null : world().name(c.ground);
        return String.format(Locale.ROOT,
                "\nSPACE: jump, C: drop, F: throw, Q: dodge, V: view   |   %s, %.1f m/s\nlast landing %.1f m/s%s%s",
                c.grounded ? "on " + (on == null ? "the ground" : on) : inTheAir(),
                Math.hypot(c.velocity.x, c.velocity.z), landed, jumped,
                crushed == 0 ? "" : "   |   crushed " + crushed);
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
        return PhysicsDemo.mapScene(PhysicsDemo.WORKS);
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
