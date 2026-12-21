package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.input.Input;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.nav.MeshObstacleSystem;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavQuery;

/**
 * All that lives in the scene "Tower" (F3-101), without its window: the player on the mesh, six guards that patrol,
 * follow the player when they see it and give up, four workers to send about, crates and doors. The guards' and
 * workers' ways are the navmesh's, their steps the characters' own.
 */
final class TowerPlay {

    static final int GUARDS = 6;
    static final int WORKERS = 4;
    private static final float REST = 1.5f;

    /** The guards' rounds: the courtyard, the building's two floors, the bridge, the ledge, the tower, the pool. */
    private static final Vector3[][] ROUNDS = {
        {new Vector3(-9f, 0f, -11f), new Vector3(9f, 0f, -11f), new Vector3(9f, 0f, 5f), new Vector3(-9f, 0f, 5f)},
        {TowerLevel.UPPER_FLOOR, new Vector3(-33f, 3.4f, -31f), TowerLevel.HALL},
        {new Vector3(2f, 0f, 30f), TowerLevel.ON_BRIDGE, new Vector3(41f, 0f, 20.5f)},
        {TowerLevel.LOW_LEDGE, new Vector3(29f, 0f, -4f), new Vector3(46f, 0f, -12f)},
        {TowerLevel.TOWER_TOP, new Vector3(14f, 0f, -24f), new Vector3(-4f, 0f, -24f)},
        {new Vector3(-44f, 0f, 6f), new Vector3(-15f, 0f, 20f), new Vector3(-27f, 0f, 29f)},
    };
    private static final Vector3[] CRATES = {new Vector3(-2f, 0f, -4f), new Vector3(1f, 0f, -7f),
        new Vector3(8f, 0f, -1f), new Vector3(0f, 0f, 14f)};

    final TowerLevel tower;
    final Collision collision;
    final NavMeshBackend backend;
    final MeshObstacleSystem obstacles;
    final SurfacePlayer steering;
    final DoorSwitch doors;
    final CratePush push;
    final LadderClimb ladder;
    final int player;
    final IntArray guards = new IntArray();
    final IntArray workers = new IntArray();
    final IntArray crates = new IntArray();

    /**
     * @param input null for a player that only walks by itself
     * @param meter null, or measures the walkers' and the crowd's step
     */
    TowerPlay(World world, EventBus events, PrefabLibrary prefabs, TowerLevel tower, Input input, Camera camera,
            NavBudgetMeter meter) {
        this.tower = tower;
        collision = new Collision(world, events);
        backend = new NavMeshBackend(tower.mesh, NavQuery.DEFAULT_NODES, new NavCrowd(tower.mesh));
        TowerLevel.prices(backend.filter(0));
        BrainSystem brains = new BrainSystem(world);
        steering = new SurfacePlayer(world, input, camera, tower);
        obstacles = new MeshObstacleSystem(world, tower.mesh, tower.source, tower.builds, events);
        ladder = new LadderClimb(world, events);
        world.addSystem(steering);
        world.addSystem(new PerceptionSystem(world, collision));
        world.addSystem(brains);
        world.addSystem(obstacles);
        if (meter != null) {
            world.addSystem(meter.beforeCrowd(world));
        }
        NavKitBridge.addSystems(world, events, backend);
        if (meter != null) {
            world.addSystem(meter.afterCrowd(world));
        }
        world.addSystem(new CharacterControllerSystem(world, events,
                new FloorCharacters(world, collision, tower.floors)));
        world.addSystem(ladder);
        world.addSystem(new CollisionSystem(world, collision));

        doors = new DoorSwitch(world, tower);
        player = player(world, prefabs);
        for (int i = 0; i < GUARDS; i++) {
            Vector3 at = ROUNDS[i][ROUNDS[i].length - 1];
            int guard = prefabs.spawn(world, "prefab.guard", at.x, at.y, at.z);
            world.setName(guard, "guard " + i);
            brains.state("patrol " + i, Brains.patrol(REST, "hunt " + i, ROUNDS[i]));
            brains.state("hunt " + i, Brains.hunt("patrol " + i));
            world.get(guard, Brain.class).state = "patrol " + i;
            guards.add(guard);
        }
        for (int i = 0; i < WORKERS; i++) {
            workers.add(prefabs.spawn(world, "prefab.worker", 4f + 1.3f * (i % 2), 0f, 12f + 1.4f * (i / 2)));
            world.setName(workers.peek(), "worker " + i);
        }
        for (Vector3 at : CRATES) {
            crates.add(prefabs.spawn(world, "prefab.crate", at.x, at.y, at.z));
        }
        push = new CratePush(world, collision, tower.floors, crates);
        collision.step();
    }

    /** The player of the hand-made level. */
    static int player(World world, PrefabLibrary prefabs) {
        Vector3 at = TowerLevel.START;
        int player = prefabs.spawn(world, "prefab.player", at.x, at.y, at.z);
        world.setName(player, "player");
        world.add(player, new SurfacePlayer.Steered());
        return player;
    }

    /** Each frame. */
    void update(World world, float delta) {
        doors.update(delta);
        push.update(world.get(player, Transform.class).position, steering.wishX, steering.wishZ, delta);
    }

    /** Guards that follow the player now. */
    int hunting(World world) {
        int n = 0;
        for (int i = 0; i < guards.size; i++) {
            n += world.get(guards.get(i), Brain.class).state.startsWith("hunt") ? 1 : 0;
        }
        return n;
    }
}
