package dev.ember3d.demo.rpg;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.Schedules;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.nav.MeshObstacleSystem;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.tiles.TileMap;

/** A map of the game with what moves in it, without a window: ground, walls, ways, the hour and the people. */
final class Place implements Disposable {

    static final int PLAYER_LAYER = 1;
    static final int PEOPLE_LAYER = 2;
    private static final String BAKE = "nav.bake";
    /** Minutes of the day in a second. */
    private static final float MINUTES = 1f;

    final Level level;
    final Physics physics;
    final WorldClock clock;
    final Schedules schedules;
    final BrainSystem brains;
    final Vector3 start = new Vector3();
    final boolean baked;
    int player = World.NONE;
    NavMesh mesh;
    final NavMeshBackend nav;
    private final World world;
    private final PrefabLibrary prefabs;
    private final NavBuilds builds;
    private final MeshObstacleSystem obstacles;
    private NavStreamer streamer;
    private int waited;
    private boolean ready;

    Place(World world, Assets assets, PrefabLibrary prefabs, EventBus events, Time time, WorldFlags flags,
            String map) {
        this.world = world;
        this.prefabs = prefabs;
        NavMeshSettings settings = settings(assets, map);
        physics = new Physics(world, assets, events);
        level = new LevelLoader(assets, prefabs).load(world, map);
        IntArray some = level.spawnPoints("player", new IntArray());
        if (some.size == 0) {
            throw new IllegalArgumentException(map + " has no spawn point \"player\"");
        }
        start.set(at(some.first()));
        NavLevelInput source = new NavLevelInput(assets);
        NavInput input = new NavInput();
        source.add(level, input);
        source.setTiling(settings, null);
        BoundingBox bounds = new BoundingBox();
        input.bounds(bounds);
        builds = new NavBuilds(settings);
        String id = "nav." + map.substring(map.indexOf('.') + 1);
        mesh = assets.contains(id) ? NavMeshBytes.readBaked(assets.get(id, byte[].class), settings, input) : null;
        baked = mesh != null;
        if (!baked) {   // it was changed in the editor and not baked again
            mesh = new NavMesh(settings, bounds);
            streamer = new NavStreamer(mesh, source, builds, events);
            streamer.keepRadius = Math.max(bounds.getWidth(), bounds.getDepth());
            streamer.dropRadius = streamer.keepRadius * 1.5f;
            streamer.tilesPerFrame = 4;
        }
        nav = new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES);
        clock = new WorldClock(world, time, events);
        clock.minutesPerSecond = MINUTES;
        schedules = new Schedules(world, assets, clock, flags).nav(nav);
        brains = new BrainSystem(world).state("day", Brains.schedule(schedules, null));
        obstacles = new MeshObstacleSystem(world, mesh, source, builds, events);
        obstacles.rebuildsPerSecond = 240;   // while it loads
        world.addSystem(clock);
        world.addSystem(schedules);
        world.addSystem(brains);
        world.addSystem(obstacles);
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
    }

    /** Those that the navmesh was baked with, so that it fits. */
    private static NavMeshSettings settings(Assets assets, String map) {
        JsonValue meshes = assets.contains(BAKE) ? assets.get(BAKE, JsonValue.class).get("meshes") : null;
        String file = "maps/" + map.substring(map.indexOf('.') + 1) + ".map.json";
        NavMeshSettings first = null;
        for (JsonValue v = meshes == null ? null : meshes.child; v != null; v = v.next) {
            NavMeshSettings read = NavMeshSettings.read(v.get("settings"));
            if (v.getString("level", "").equals(file)) {
                return read;
            }
            first = first == null ? read : first;
        }
        return first == null ? new NavMeshSettings() : first;   // a new map: as the others
    }

    /** Works on what is still to do before one can play, a little in each frame; true when it is done. */
    boolean load(int day, float hour) {
        if (ready) {
            return true;
        }
        if (player == World.NONE) {
            player = prefabs.spawn(world, "prefab.player", start.x, start.y, start.z);
            world.setName(player, "player");
            physics.makeBodies();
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
        clock.set(day, hour);
        schedules.settle();
        ready = true;
        return true;
    }

    /** Each frame, once loaded. */
    void update() {
        for (TileMap tiles : level.tileMaps()) {
            tiles.update(System.nanoTime());
        }
        if (streamer != null) {
            streamer.update(at(player).x, at(player).z);
        }
    }

    /** Jumps to an hour, the next day's when it has passed; everybody is where they are then. */
    void waitUntil(float hour) {
        clock.set(hour > clock.hour() ? clock.day() : clock.day() + 1, hour);
        schedules.settle();
    }

    Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }

    @Override
    public void dispose() {
        builds.dispose();
        mesh.dispose();
    }
}
