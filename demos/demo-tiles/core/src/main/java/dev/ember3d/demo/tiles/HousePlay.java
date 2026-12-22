package dev.ember3d.demo.tiles;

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
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.combat.ShotHit;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.tiles.TileMap;
import dev.ember3d.tiles.TileSide;

/**
 * All that lives in the house (F3-109), without its window: the map with its tiles, physics, a navmesh that follows the
 * tiles, the player, and a guard that walks between the two floors and comes after the player when it sees it.
 */
final class HousePlay implements Disposable {

    /** The guard's round: the hall, then upstairs. */
    private static final Vector3[] ROUND = {new Vector3(15f, 0f, 17f), new Vector3(15f, 3f, 17f)};
    private static final float REST = 1.5f;
    private static final float REACH = 60f;
    private static final float CHEST = 1.1f;

    final Level level;
    /** Null if the map has no tiles. */
    final TileMap tiles;
    final Physics physics;
    final NavMesh mesh;
    final Gates gates;
    final int player;
    final int guard;
    final ShotHit hit = new ShotHit();
    final CastHit ray = new CastHit();
    private final World world;
    private final NavBuilds builds;
    private final NavStreamer streamer;
    private final PhysicsShots shots;
    private final IntArray shooter = new IntArray();
    private final Vector3 from = new Vector3();

    /** The systems that read the player's input go into the world before this. */
    HousePlay(World world, Assets assets, PrefabLibrary prefabs, EventBus events, String map) {
        this.world = world;
        physics = new Physics(world, assets, events);
        level = new LevelLoader(assets, prefabs).load(world, map);
        tiles = level.tileMaps().isEmpty() ? null : level.tileMaps().iterator().next();
        gates = new Gates(world, level);
        IntArray starts = level.spawnPoints("player", new IntArray());
        if (level.find("player") == World.NONE && starts.size > 0) {   // a map made from a dungeon (F3-112)
            Vector3 at = world.get(starts.first(), Transform.class).position;
            player = prefabs.spawn(world, "prefab.player", at.x, at.y, at.z);
        } else {
            player = level.find("player");
        }
        guard = level.find("guard");

        NavMeshSettings settings = new NavMeshSettings();
        settings.cellSize = 0.2f;
        settings.agentHeight = 1.7f;
        settings.tileSize = 16f;
        NavLevelInput source = new NavLevelInput(assets);
        source.add(level, new NavInput());
        source.setTiling(settings, null);
        BoundingBox all = new BoundingBox(new Vector3(-64f, -4f, -64f), new Vector3(64f, 12f, 64f));
        if (level.terrain() != null) {
            float x = level.terrain().sizeX() / 2f;
            float z = level.terrain().sizeZ() / 2f;
            all.ext(new Vector3(-x, level.terrain().data().low(), -z)).ext(new Vector3(x,
                    level.terrain().data().high(), z));
        }
        for (int i = 0; i < level.entities().size; i++) {   // a large map
            Transform t = world.get(level.entities().get(i), Transform.class);
            if (t != null) {
                all.ext(new Vector3(t.position).add(16f, 4f, 16f));
            }
        }
        mesh = new NavMesh(settings, all);
        builds = new NavBuilds(settings);
        streamer = new NavStreamer(mesh, source, builds, events);
        NavMeshBackend backend = new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES);

        BrainSystem brains = new BrainSystem(world);
        brains.state("patrol", Brains.patrol(REST, "hunt", round()));
        brains.state("hunt", Brains.hunt("patrol"));
        world.addSystem(new PerceptionSystem(world, new PhysicsSenses(physics), events));
        world.addSystem(brains);
        NavKitBridge.addSystems(world, events, backend);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        if (guard != World.NONE) {
            world.get(guard, Brain.class).state = "patrol";
        }
        shots = new PhysicsShots(physics);
        shooter.add(player);
        physics.makeBodies();
    }

    /** The map's own spawn points "round", or that of the house. */
    private Vector3[] round() {
        IntArray points = level.spawnPoints("round", new IntArray());
        Vector3[] out = new Vector3[points.size];
        for (int i = 0; i < out.length; i++) {
            out[i] = new Vector3(world.get(points.get(i), Transform.class).position);
        }
        return out.length == 0 ? ROUND : out;
    }

    /** Each frame: the tiles that changed, and the navmesh around the player. */
    void update(long untilNanos, float delta) {
        if (tiles != null) {
            tiles.update(untilNanos);
        }
        Vector3 at = player == World.NONE ? Vector3.Zero : world.get(player, Transform.class).position;
        streamer.update(at.x, at.z);
        gates.update(at, delta);
    }

    /** Whether the navmesh is as the tiles are. */
    boolean settled() {
        return streamer.complete();
    }

    /** Shoots from the player's chest along the floor; what it met is in {@link #hit}. */
    boolean shoot(float wayX, float wayZ) {
        from.set(world.get(player, Transform.class).position).add(0f, CHEST, 0f);
        return shots.raycast(from, new Vector3(wayX, 0f, wayZ).nor(), REACH, ~0, shooter, hit);
    }

    /** Takes away the wall or rock that a shot met; false if it met neither. */
    boolean breakHit() {
        if (tiles == null) {
            return false;
        }
        float x = hit.point.x + hit.normal.x * 0.3f;
        float z = hit.point.z + hit.normal.z * 0.3f;
        int cellX = tiles.cellX(x, z);
        int cellZ = tiles.cellZ(x, z);
        int storey = tiles.storey(hit.point.y);
        boolean alongX = Math.abs(hit.normal.x) > Math.abs(hit.normal.z);
        TileSide side = alongX ? hit.normal.x > 0f ? TileSide.MINUS_X : TileSide.PLUS_X
                : hit.normal.z > 0f ? TileSide.MINUS_Z : TileSide.PLUS_Z;
        if (tiles.wall(cellX, cellZ, side, storey) != 0) {
            tiles.setWall(cellX, cellZ, side, storey, 0);
            return true;
        }
        int rock = tiles.floor(cellX + side.x, cellZ + side.z, storey);
        if (rock != 0 && rock == tiles.group("rock")) {
            tiles.setFloor(cellX + side.x, cellZ + side.z, storey, tiles.group("grass"));
            return true;
        }
        return false;
    }

    @Override
    public void dispose() {
        builds.dispose();
        mesh.dispose();
    }
}
