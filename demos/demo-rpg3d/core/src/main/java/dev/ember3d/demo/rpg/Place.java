package dev.ember3d.demo.rpg;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Schedules;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.HitSystem;
import dev.ember3d.kit.common.LifetimeSystem;
import dev.ember3d.kit.common.TriggerZoneSystem;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsHits;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.kit.travel.MapExit;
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
import dev.ember3d.save.SaveData;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.tiles.TileMap;

/** A map of the game with what moves in it, without a window: ground, walls, ways, the hour and the people. */
final class Place implements Disposable {

    static final int PLAYER_LAYER = 1;
    static final int PEOPLE_LAYER = 2;
    static final int BLOW_LAYER = 3;
    private static final String BAKE = "nav.bake";
    /** Minutes of the day in a second. */
    private static final float MINUTES = 1f;
    private static final float MORNING = 7.6f;

    final Level level;
    final Physics physics;
    final WorldClock clock;
    final Schedules schedules;
    final BrainSystem brains;
    final HealthSystem health;
    final ProjectileSystem projectiles;
    final FightSystem fights;
    final Foes foes;
    final Vector3 start = new Vector3();
    final boolean baked;
    int player = World.NONE;
    NavMesh mesh;
    final NavMeshBackend nav;
    final Story story;
    final String map;
    private final World world;
    private final PrefabLibrary prefabs;
    private final NavBuilds builds;
    private final MeshObstacleSystem obstacles;
    private final Family exits;
    private final IntArray spots = new IntArray();
    private NavStreamer streamer;
    private int waited;
    private boolean ready;

    Place(Engine engine, String map) {
        world = engine.world();
        prefabs = engine.prefabs();
        this.map = map;
        exits = world.family(MapExit.class);
        Assets assets = engine.assets();
        EventBus events = engine.events();
        NavMeshSettings settings = settings(assets, map);
        physics = new Physics(world, assets, events);
        level = new LevelLoader(assets, prefabs).load(world, map);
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
        clock = new WorldClock(world, engine.time(), events);
        clock.minutesPerSecond = MINUTES;
        schedules = new Schedules(world, assets, clock, engine.flags()).nav(nav);
        health = new HealthSystem(world, events);
        projectiles = new ProjectileSystem(world, engine.time(), prefabs, events, new PhysicsShots(physics), health,
                null);
        fights = new FightSystem(world, events, projectiles);
        foes = new Foes(world, events, fights);
        brains = new BrainSystem(world).state("day", Brains.schedule(schedules, null))
                .state("guard", foes.guard()).state("fight", foes.fight());
        obstacles = new MeshObstacleSystem(world, mesh, source, builds, events);
        obstacles.rebuildsPerSecond = 240;   // while it loads
        world.addSystem(clock);
        world.addSystem(schedules);
        world.addSystem(new PerceptionSystem(world, new PhysicsSenses(physics), events));
        world.addSystem(brains);
        world.addSystem(obstacles);
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(fights);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        world.addSystem(new TriggerZoneSystem(world, events));
        world.addSystem(projectiles);
        world.addSystem(new HitSystem(world, health, new PhysicsHits(physics)));
        world.addSystem(health);
        world.addSystem(new LifetimeSystem(world));
        story = new Story(engine, this);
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

    /**
     * Works on what is still to do before one can play, a little in each frame; true when it is done.
     *
     * @param data what was saved, or null for a new game; with a position in it, the player is there
     * @param arrival the tag of the spawn point otherwise
     */
    boolean load(SaveData data, String arrival) {
        if (ready) {
            return true;
        }
        if (player == World.NONE) {
            start(data, arrival);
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
        if (data == null) {
            clock.set(1, MORNING);
            story.begin();
        } else {
            clock.load(data.child("clock"));
            story.load(data);
        }
        story.look(level.entities());
        schedules.settle();
        ready = true;
        return true;
    }

    private void start(SaveData data, String arrival) {
        if (data != null && data.has("x")) {
            start.set(data.getFloat("x", 0f), data.getFloat("y", 0f), data.getFloat("z", 0f));
            return;
        }
        IntArray some = level.spawnPoints(arrival, new IntArray());
        if (some.size == 0) {
            level.spawnPoints("player", some);
        }
        if (some.size == 0) {
            throw new IllegalArgumentException(map + " has no spawn point \"player\"");
        }
        start.set(at(some.first()));
    }

    /** All that is to be found again, here and in another map. */
    SaveData save() {
        SaveData out = new SaveData();
        out.set("map", map);
        out.set("x", at(player).x).set("y", at(player).y).set("z", at(player).z);
        clock.save(out.child("clock"));
        story.save(out);
        return out;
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

    /** The nearest spot with this tag, or else the way out of the map. */
    boolean towards(String tag, Vector3 out) {
        if (tag.isEmpty()) {
            return false;
        }
        spots.clear();
        level.spawnPoints(tag, spots);
        if (spots.size == 0) {
            spots.addAll(exits.entities());
        }
        float best = Float.MAX_VALUE;
        for (int i = 0; i < spots.size; i++) {
            float far = at(spots.get(i)).dst2(at(player));
            if (far < best) {
                best = far;
                out.set(at(spots.get(i)));
            }
        }
        return best < Float.MAX_VALUE;
    }

    /** Whether the player has fallen. */
    boolean fell() {
        return world.get(player, Health.class).dead;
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
