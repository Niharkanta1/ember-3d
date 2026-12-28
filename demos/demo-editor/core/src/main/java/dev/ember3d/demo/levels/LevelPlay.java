package dev.ember3d.demo.levels;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.nav.MeshObstacleSystem;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.render.Model;
import dev.ember3d.tiles.TileMap;

/**
 * What is the same in every level (F3-117), without its window: physics, the navmesh, the player, guards that send the
 * player back to the start, locks with what opens them, and a goal. Call {@link #load} each frame until it is true,
 * with the world running,
 * then {@link #update}.
 */
abstract class LevelPlay implements Disposable {

    private static final float REST = 1.5f;
    private static final float CAUGHT = 0.95f;
    private static final float GOAL = 1.8f;
    private static final int PLAYER_LAYER = 1;   // of the prefabs
    private static final int GUARD_LAYER = 2;

    final World world;
    final Assets assets;
    final PrefabLibrary prefabs;
    final EventBus events;
    final Physics physics;
    final Locks locks;
    final IntArray guards = new IntArray();
    final Vector3 start = new Vector3();
    /** Where the goal is, once the level is loaded. */
    final Vector3 goal = new Vector3();
    private boolean peace;
    int player = World.NONE;
    boolean won;
    NavMesh mesh;
    /** The mesh came out of the assets. */
    boolean baked;
    String goalTold = "You are there";
    protected final NavMeshSettings settings;
    protected final NavLevelInput source;
    private final NavBuilds builds;
    private NavStreamer streamer;
    private MeshObstacleSystem obstacles;
    private int waited;
    private boolean ready;

    LevelPlay(World world, Assets assets, PrefabLibrary prefabs, EventBus events, NavMeshSettings settings) {
        this.world = world;
        this.assets = assets;
        this.prefabs = prefabs;
        this.events = events;
        this.settings = settings;
        physics = new Physics(world, assets, events);
        locks = new Locks(world);
        source = new NavLevelInput(assets);
        builds = new NavBuilds(settings);
    }

    /** The settings of all meshes that are not baked with others. */
    static NavMeshSettings walker() {
        NavMeshSettings out = new NavMeshSettings();
        out.cellSize = 0.2f;
        out.agentHeight = 1.7f;
        out.tileSize = 16f;
        out.cellHeight = 0.1f;   // stairs of 0.25 m a step, whichever way they turn: a step must fit in twice
        out.agentClimb = 0.5f;
        return out;
    }

    /** Builds a part of the level; true when all its entities are there and {@link #source} knows them. */
    protected abstract boolean build(long deadline);

    /** Where the guards walk. */
    protected abstract Vector3[] round();

    /** Entities that stand on a storey above the given one, or below it, are shown or not. */
    abstract void showUpTo(int storey);

    /** The tiles that tell the storeys; null for none. */
    abstract TileMap tiles();

    /** Without a baked mesh: builds one, all of it, tile by tile. */
    protected final void stream(BoundingBox bounds, float radius) {
        mesh = new NavMesh(settings, bounds);
        streamer = new NavStreamer(mesh, source, builds, events);
        streamer.keepRadius = radius;
        streamer.dropRadius = radius * 1.5f;
        streamer.tilesPerFrame = 4;
    }

    final boolean load(long deadline) {
        if (ready) {
            return true;
        }
        if (player == World.NONE) {
            if (mesh == null && !build(deadline)) {
                return false;
            }
            begin();
            return false;
        }
        if (streamer != null) {
            streamer.update(start.x, start.z);
            if (!streamer.complete()) {
                return false;
            }
        }
        if (waited++ < 2 || obstacles.dirtyTiles() > 0) {   // the systems run already, and cut them out
            return false;
        }
        obstacles.rebuildsPerSecond = 8;
        ready = true;
        return true;
    }

    /** What {@link #load} still waits for, for messages. */
    final String waiting() {
        return player == World.NONE ? "parts of the level" : streamer != null && !streamer.complete()
                ? "tiles of the navmesh" : obstacles.dirtyTiles() + " tiles with obstacles";
    }

    private void begin() {
        BrainSystem brains = new BrainSystem(world);
        brains.state("patrol", Brains.patrol(REST, "hunt", round()));
        brains.state("hunt", Brains.hunt("patrol"));
        world.addSystem(new PerceptionSystem(world, new PhysicsSenses(physics), events));
        world.addSystem(brains);
        obstacles = new MeshObstacleSystem(world, mesh, source, builds, events);
        obstacles.rebuildsPerSecond = 240;   // while it loads
        world.addSystem(obstacles);
        NavKitBridge.addSystems(world, events, new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES));
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        for (int i = 0; i < guards.size; i++) {
            world.get(guards.get(i), Brain.class).state = "patrol";
        }
        player = prefabs.spawn(world, "prefab.player", start.x, start.y, start.z);
        world.setName(player, "player");
        physics.makeBodies();
    }

    final Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }

    /** For a script that plays: the guards walk their round, see nobody and are in nobody's way. */
    final void makePeace() {
        peace = true;
        for (int i = 0; i < guards.size; i++) {
            world.remove(guards.get(i), Senses.class);
            world.get(guards.get(i), CapsuleBody.class).mask = ~(1 << PLAYER_LAYER);
            physics.refresh(guards.get(i));   // which reads the mask
        }
        world.get(player, CapsuleBody.class).mask = ~(1 << GUARD_LAYER);
        physics.refresh(player);
    }

    /** Each frame, once loaded. */
    void update(float delta) {
        if (tiles() != null) {
            tiles().update(System.nanoTime());
        }
        if (streamer != null) {
            streamer.update(at(player).x, at(player).z);
        }
        Vector3 here = at(player);
        locks.update(here, delta);
        if (!won && here.dst2(goal) < GOAL * GOAL) {
            won = true;
            locks.told = goalTold;
        }
        for (int i = 0; !peace && i < guards.size; i++) {
            if (world.isAlive(guards.get(i)) && here.dst2(at(guards.get(i))) < CAUGHT * CAUGHT) {
                world.get(player, Transform.class).teleport(start);
                locks.told = "Caught! Back to the start";
                return;
            }
        }
    }

    protected final void show(int entity, boolean visible) {
        Model model = entity != World.NONE && world.isAlive(entity) ? world.get(entity, Model.class) : null;
        if (model != null) {
            model.visible = visible;
        }
    }

    @Override
    public void dispose() {
        builds.dispose();
        if (mesh != null) {
            mesh.dispose();
        }
    }
}
