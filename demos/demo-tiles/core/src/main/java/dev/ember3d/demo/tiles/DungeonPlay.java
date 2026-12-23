package dev.ember3d.demo.tiles;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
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
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.procgen.DungeonBuild;
import dev.ember3d.kit.procgen.DungeonBuilder;
import dev.ember3d.kit.procgen.DungeonFile;
import dev.ember3d.kit.procgen.DungeonGenerator;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.kit.procgen.DungeonRules;
import dev.ember3d.nav.MeshObstacle;
import dev.ember3d.nav.MeshObstacleSystem;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.RoomModules;
import java.util.ArrayList;
import java.util.List;

/**
 * A dungeon thrown from a seed and all that lives in it (F3-111), without its window: call {@link #load} until it is
 * true, then {@link #update} each frame. The player finds the key that opens the gates of the boss's room.
 */
final class DungeonPlay implements Disposable {

    static final String RULES = "dungeon.crypt";
    private static final float REST = 1.5f;

    final DungeonLayout layout;
    final DungeonBuild build;
    final Physics physics;
    final NavMesh mesh;
    final IntArray guards = new IntArray();
    /** The tags of the keys the player has. */
    final List<String> held = new ArrayList<>();
    int player = World.NONE;
    /** What the player was told last. */
    String told = "";
    boolean won;
    private final World world;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final EventBus events;
    private final NavMeshSettings settings = new NavMeshSettings();
    private final NavBuilds builds;
    private final Vector3 at = new Vector3();
    private NavLevelInput source;
    private NavStreamer streamer;
    private boolean ready;

    static DungeonGenerator generator(Assets assets) {
        return generator(assets, RULES);
    }

    private static DungeonGenerator generator(Assets assets, String id) {
        return new DungeonGenerator(DungeonRules.parse(assets.get(id, JsonValue.class), id),
                new RoomModules(assets, 2f));
    }

    /** The dungeon of a seed; without one what the editor shows: the drawn layout, or that of its seed. */
    static DungeonLayout layout(Assets assets, String id, Long seed) {
        DungeonGenerator generator = generator(assets, id);
        JsonValue file = assets.get(id, JsonValue.class);
        if (seed != null) {
            return generator.generate(seed);
        }
        return file.has("layout") ? DungeonFile.read(generator, file.get("layout"))
                : generator.generate(file.has("editor") ? file.get("editor").getLong("seed", 1L) : 1L);
    }

    /** The systems that read the player's input go into the world before this. */
    DungeonPlay(World world, Assets assets, PrefabLibrary prefabs, EventBus events, DungeonLayout layout) {
        this.world = world;
        this.assets = assets;
        this.prefabs = prefabs;
        this.events = events;
        this.layout = layout;
        physics = new Physics(world, assets, events);
        build = new DungeonBuilder(assets, prefabs).begin(world, layout, null);
        settings.cellSize = 0.2f;
        settings.agentHeight = 1.7f;
        settings.tileSize = 16f;
        settings.cellHeight = 0.1f;   // stairs of 0.25 m a step, whichever way they turn (F3-117)
        settings.agentClimb = 0.5f;
        float cell = build.tiles().cellSize();
        mesh = new NavMesh(settings, new BoundingBox(new Vector3(-1f, -2f, -1f), new Vector3(
                layout.width() * cell + 1f, layout.storeys() * build.tiles().storeyHeight() + 1f,
                layout.depth() * cell + 1f)));
        builds = new NavBuilds(settings);
    }

    /** Whether all is there but the navmesh. */
    boolean built() {
        return source != null;
    }

    /** Builds a part each frame, then the navmesh; true when the game can begin. */
    boolean load(long deadline) {
        if (ready) {
            return true;
        }
        if (source == null) {
            if (!build.step(deadline)) {
                return false;
            }
            source = new NavLevelInput(assets);
            NavInput all = new NavInput();
            source.add(build.tiles(), all);
            for (Level level : build.levels()) {
                source.add(level, all);
            }
            source.setTiling(settings, null);
            streamer = new NavStreamer(mesh, source, builds, events);
            streamer.keepRadius = layout.width() * 4f;   // all of it
            streamer.dropRadius = streamer.keepRadius * 2f;
            streamer.tilesPerFrame = 4;
        }
        streamer.update(layout.width(), layout.depth());
        if (!streamer.complete()) {
            return false;
        }
        begin();
        ready = true;
        return true;
    }

    private void begin() {
        BrainSystem brains = new BrainSystem(world);
        brains.state("patrol", Brains.patrol(REST, "hunt", round()));
        brains.state("hunt", Brains.hunt("patrol"));
        world.addSystem(new PerceptionSystem(world, new PhysicsSenses(physics), events));
        world.addSystem(brains);
        world.addSystem(new MeshObstacleSystem(world, mesh, source, builds, events));
        NavKitBridge.addSystems(world, events, new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES));
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        for (int i = 0; i < layout.contents().size(); i++) {
            int entity = build.contentEntity(i);
            Brain brain = world.get(entity, Brain.class);
            if (brain != null) {
                brain.state = "patrol";
                guards.add(entity);
            }
        }
        build.middle(layout.start(), at);
        player = prefabs.spawn(world, "prefab.player", at.x, at.y + 0.05f, at.z);
        world.setName(player, "player");
        physics.makeBodies();
    }

    /** The guards walk through every ordinary room. */
    private Vector3[] round() {
        List<Vector3> out = new ArrayList<>();
        for (DungeonLayout.Room room : layout.rooms()) {
            if (room.role().equals(layout.rules().fill())) {
                out.add(build.middle(room.index(), new Vector3()));
            }
        }
        return out.toArray(new Vector3[0]);
    }

    /** Each frame: takes keys, opens gates, and sees whether the boss's room is reached. */
    void update(float delta) {
        build.tiles().update(System.nanoTime());
        Vector3 here = world.get(player, Transform.class).position;
        for (int i = 0; i < layout.keys().size(); i++) {
            int key = build.keyEntity(i);
            if (world.isAlive(key) && Gates.near(here, world.get(key, Transform.class).position)) {
                held.add(layout.keys().get(i).tag());
                told = "You have " + held.get(held.size() - 1);
                world.destroy(key);
            }
        }
        for (DungeonLayout.Door each : layout.doors()) {
            int leaf = build.door(each);
            if (world.isAlive(leaf)) {
                String said = Gates.move(world, leaf, held, here, delta);
                told = said == null ? told : said;
            }
        }
        int storey = build.tiles().storey(here.y + 0.5f);
        int room = layout.roomAt(build.tiles().cellX(here.x, here.z), build.tiles().cellZ(here.x, here.z), storey);
        if (!won && room == build.room("boss")) {
            won = true;
            told = "You have found the boss's room";
        }
    }

    @Override
    public void dispose() {
        builds.dispose();
        mesh.dispose();
    }
}
