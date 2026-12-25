package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.audio.Audio;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.CoverFinder;
import dev.ember3d.kit.ai.CoverPoints;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.SquadMember;
import dev.ember3d.kit.ai.SquadSystem;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.combat.Ammo;
import dev.ember3d.kit.combat.ProjectileImpact;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Recoil;
import dev.ember3d.kit.combat.ReloadSteps;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.Effects;
import dev.ember3d.kit.physics.Explosion;
import dev.ember3d.kit.physics.Explosions;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.nav.MeshObstacleSystem;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.particles.Particles;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.Ragdolls;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import java.util.function.Consumer;

/**
 * A level with soldiers, without its window (F3-131). Its objects say what they are by properties: {@code squad} with
 * a number and {@code patrol} for soldiers, {@code switch}, {@code lock} and {@code goal}; the spawn point
 * {@code player} is the start, {@code round} the patrol's way, {@code cover} more places to look for cover. Call {@link #load} each frame until it is true, with the
 * world running, then {@link #update}.
 */
public final class LevelPlay implements Disposable {

    private static final String BAKE = "nav.bake";
    private static final float GOAL = 1.8f;
    private static final float REST = 1.5f;
    private static final float SEARCHES = 7f;
    /** Cover is looked for in circles of this size beside each other. */
    private static final float FINDER_RADIUS = 17f;
    private static final int LOADING_CASTS = 200;
    /** While it loads, so long a frame is spent on looking for cover. */
    private static final long LOADING_NANOS = 30_000_000L;
    private static final int PLAYING_CASTS = 24;
    /** Unhurt for so long the player's health comes back, so much a second. */
    private static final float HEALS_AFTER = 5f;
    private static final float HEALS = 18f;

    public final World world;
    public final Level level;
    public final Physics physics;
    public final Locks locks;
    public final Soldiers soldiers;
    private final Vector3 start = new Vector3();
    public final Vector3 goal = new Vector3(0f, -1000f, 0f);
    public String goalTold = "";
    /** The player's weapons, and which one is in hand. */
    public final Gun[] guns;
    public int gun;
    public int player = World.NONE;
    public boolean won;
    public boolean lost;
    /** The mesh came out of the assets. */
    public boolean baked;
    public NavMeshBackend nav;
    public CoverPoints cover;
    public SquadSystem squads;
    public WeaponSystem weapons;
    public ProjectileSystem projectiles;
    public HealthSystem health;
    public Explosions explosions;
    public Ragdolls ragdolls;
    public PhysicsCharacters characters;
    private final Cast cast;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final EventBus events;
    private final Time time;
    private final Particles particles;
    private final Audio audio;
    private final NavMeshSettings settings;
    private final NavLevelInput source;
    private final NavBuilds builds;
    private final BoundingBox bounds = new BoundingBox();
    private final IntArray patrols = new IntArray();
    /** They know where the player is, on every floor. */
    private final IntArray hunters = new IntArray();
    private CoverFinder[] finders;
    private NavMesh mesh;
    private NavStreamer streamer;
    private MeshObstacleSystem obstacles;
    private BrainSystem brains;
    private int waited;
    private boolean ready;
    private float unhurt;
    private float healed;
    private final Vector3 chest = new Vector3();
    private PhysicsSenses senses;

    /**
     * @param particles may be null
     * @param audio may be null
     */
    public LevelPlay(World world, Assets assets, PrefabLibrary prefabs, EventBus events, Time time, Particles particles,
            Audio audio, String map, Cast cast) {
        this.cast = cast;
        guns = cast.guns();
        gun = cast.gunInHand();
        this.world = world;
        this.assets = assets;
        this.prefabs = prefabs;
        this.events = events;
        this.time = time;
        this.particles = particles;
        this.audio = audio;
        settings = settings(assets, map);
        physics = new Physics(world, assets, events);
        locks = new Locks(world);
        soldiers = new Soldiers(world, prefabs, events, cast.soldierGun());
        source = new NavLevelInput(assets);
        builds = new NavBuilds(settings);
        level = new LevelLoader(assets, prefabs).load(world, map);
        IntArray some = level.spawnPoints("player", new IntArray());
        if (some.size == 0) {
            throw new IllegalArgumentException(map + " has no spawn point \"player\"");
        }
        start.set(at(some.first()));
        IntArray all = new IntArray(level.entities());
        for (int i = 0; i < all.size; i++) {
            read(all.get(i));
        }
        String id = "nav." + map.substring(map.indexOf('.') + 1);
        NavInput input = new NavInput();
        source.add(level, input);
        source.setTiling(settings, null);
        input.bounds(bounds);
        mesh = assets.contains(id) ? NavMeshBytes.readBaked(assets.get(id, byte[].class), settings, input) : null;
        baked = mesh != null;
        if (!baked) {   // it was changed in the editor and not baked again
            mesh = new NavMesh(settings, bounds);
            streamer = new NavStreamer(mesh, source, builds, events);
            streamer.keepRadius = Math.max(bounds.getWidth(), bounds.getDepth());
            streamer.dropRadius = streamer.keepRadius * 1.5f;
            streamer.tilesPerFrame = 4;
        }
        systems();
    }

    /** Those that the editor's Navigation panel baked with, so that the mesh fits. */
    private static NavMeshSettings settings(Assets assets, String map) {
        JsonValue meshes = assets.contains(BAKE) ? assets.get(BAKE, JsonValue.class).get("meshes") : null;
        for (JsonValue v = meshes == null ? null : meshes.child; v != null; v = v.next) {
            String level = v.getString("level", "");
            if (level.equals(map) || level.equals("maps/" + map.substring(map.indexOf('.') + 1) + ".map.json")) {
                return NavMeshSettings.read(v.get("settings"));
            }
        }
        NavMeshSettings out = new NavMeshSettings();
        out.cellSize = 0.2f;
        out.agentHeight = 1.7f;
        out.tileSize = 16f;
        out.cellHeight = 0.1f;
        out.agentClimb = 0.5f;
        return out;
    }

    /**
     * What differs between the games that play a level.
     *
     * @param guns the player's weapons
     * @param gunInHand the one that they start with
     * @param player the player's prefab
     * @param soldierGun the prefab put into the soldiers' hands; null when theirs already have one
     * @param beforeBodies adds systems that run before the characters are moved; may be null
     */
    public record Cast(Gun[] guns, int gunInHand, String player, String soldierGun,
            Consumer<LevelPlay> beforeBodies) {
    }

    private void read(int entity) {
        LevelNode node = world.get(entity, LevelNode.class);
        JsonValue words = node == null || node.properties == null ? null : new JsonReader().parse(node.properties);
        if (world.has(entity, Brain.class)) {
            world.get(entity, Brain.class).state = "wait";
            if (words != null && words.has("squad")) {
                world.add(entity, new SquadMember(words.getInt("squad")));
            }
            if (words != null && words.getBoolean("patrol", false)) {
                patrols.add(entity);
            }
            soldiers.add(entity);
            return;
        }
        if (words == null || !words.isObject()) {
            return;
        }
        if (words.has("lock")) {
            locks.addGate(entity, words.getString("lock"));
        } else if (words.has("switch")) {
            locks.addSwitch(entity, words.getString("switch"), words.getString("told", "It clicks"));
        } else if (words.has("goal")) {
            goal.set(at(entity));
            goalTold = words.getString("goal");
        }
    }

    private void systems() {
        senses = new PhysicsSenses(physics);
        nav = new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES);
        cover = new CoverPoints(world, senses, nav);
        cover.mask = 1;   // only the level hides, no soldier
        squads = new SquadSystem(world, cover);
        brains = new BrainSystem(world);
        states();
        health = new HealthSystem(world, events);
        projectiles = new ProjectileSystem(world, time, prefabs, events, new PhysicsShots(physics), health, null);
        if (particles != null) {
            projectiles.particles(particles);
        }
        if (audio != null) {
            projectiles.audio(audio);
        }
        weapons = new WeaponSystem(world, projectiles);
        explosions = new Explosions(world, physics, events, health, particles == null ? Effects.NONE
                : Effects.of(particles, audio, world), 2);
        explosions.defineAll(assets);
        events.on(ProjectileImpact.class, hit -> {   // only the launcher has projectiles
            Explosion blast = new Explosion().set(explosions.defined("explosion.rocket"));
            blast.centre.set(hit.x(), hit.y(), hit.z()).add(hit.normalX() * 0.15f, hit.normalY() * 0.15f,
                    hit.normalZ() * 0.15f);
            blast.owner = player;
            explosions.explode(blast);
        });
        events.on(Damaged.class, d -> unhurt = d.target() == player ? 0f : unhurt);
        obstacles = new MeshObstacleSystem(world, mesh, source, builds, events);
        obstacles.rebuildsPerSecond = 240;   // while it loads
        ragdolls = new Ragdolls(physics, assets, events);
        ragdolls.maxRagdolls = 3;
        world.addSystem(new PerceptionSystem(world, senses, events));
        world.addSystem(squads);
        world.addSystem(brains);
        world.addSystem(obstacles);
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(weapons);
        world.addSystem(projectiles);
        if (assets.contains("prefab.rocket")) {
            projectiles.warm("prefab.rocket", 2);
        }
        world.addSystem(health);
        characters = new PhysicsCharacters(physics);
        if (cast.beforeBodies() != null) {
            cast.beforeBodies().accept(this);
        }
        world.addSystem(new CharacterControllerSystem(world, events, characters));
        world.addSystem(new PhysicsSystem(world, physics));
        world.addSystem(explosions);
        world.addSystem(ragdolls);
    }

    private void states() {
        IntArray points = level.spawnPoints("round", new IntArray());
        Vector3[] round = new Vector3[Math.max(1, points.size)];
        round[0] = new Vector3(start);
        for (int i = 0; i < points.size; i++) {
            round[i] = new Vector3(at(points.get(i)));
        }
        brains.state("wait", (entity, w, delta) -> null);
        brains.state("guard", guard());
        brains.state("hunt", hunt());
        brains.state("patrol", Brains.patrol(REST, "cover", round));
        brains.state("cover", Brains.takeCover(cover, squads, "shoot", "search"));
        brains.state("flank", Brains.flank(cover, squads, "shoot", "search"));
        brains.state("shoot", Brains.peekAndShoot(cover, squads, "cover", "flank", "search"));
        brains.state("search", Brains.search(nav, squads, SEARCHES, 7L, "cover", "guard"));
    }

    /** Stands and looks to where it hears something. */
    private AiState guard() {
        return (entity, w, delta) -> {
            if (patrols.contains(entity)) {
                return "patrol";
            }
            if (hunters.contains(entity)) {
                return "hunt";
            }
            Senses s = w.get(entity, Senses.class);
            if (s.aware) {
                return "cover";
            }
            if (s.hears) {
                Vector3 here = at(entity);
                Intent in = w.get(entity, Intent.class);
                in.faceX = s.heardX - here.x;
                in.faceZ = s.heardZ - here.z;
            }
            return null;
        };
    }

    /** Whether it came as a reinforcement and knows where the player is. */
    public boolean hunts(int soldier) {
        return hunters.contains(soldier);
    }

    /** Goes to where the player is now. */
    private AiState hunt() {
        return new AiState() {
            @Override
            public String update(int entity, World w, float delta) {
                if (w.get(entity, Senses.class).aware) {
                    return "cover";
                }
                Walker walker = w.get(entity, Walker.class);
                if (!walker.active || walker.target.dst2(at(player)) > 4f) {
                    walker.goTo(at(player));
                }
                return null;
            }

            @Override
            public void exit(int entity, World w) {
                w.get(entity, Walker.class).stop();
            }
        };
    }

    /** Whether the level leaves the chest of a soldier free to see from an eye. */
    public boolean sees(Vector3 eye, int soldier) {
        return senses.clear(eye, chest.set(at(soldier)).add(0f, 1.05f, 0f), 1);
    }

    public <T> void eventsOn(Class<T> type, Consumer<T> listener) {
        events.on(type, listener::accept);
    }

    /** More states, for a script that plays; call before the brains that use them are there. */
    public BrainSystem brains() {
        return brains;
    }

    public boolean load() {
        if (ready) {
            return true;
        }
        if (player == World.NONE) {
            player = prefabs.spawn(world, cast.player(), start.x, start.y, start.z);
            world.setName(player, "player");
            take(gun);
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
        if (finders == null) {
            obstacles.rebuildsPerSecond = 8;
            find();
        }
        long until = System.nanoTime() + LOADING_NANOS;
        while (!look(LOADING_CASTS)) {
            if (System.nanoTime() > until) {
                return false;
            }
        }
        for (int i = 0; i < soldiers.alive(); i++) {
            world.get(soldiers.get(i), Brain.class).state = "guard";
        }
        ready = true;
        return true;
    }

    /** What {@link #load} still waits for, for messages. */
    public String waiting() {
        return streamer != null && !streamer.complete() ? "tiles of the navmesh" : obstacles.dirtyTiles() > 0
                ? obstacles.dirtyTiles() + " tiles with obstacles" : "cover";
    }

    /** A finder for each part of the level that has soldiers near. */
    private void find() {
        Array<CoverFinder> all = new Array<>();
        float step = FINDER_RADIUS * 1.4f;
        Vector3 middle = new Vector3();
        for (float z = bounds.min.z + step / 2f; z < bounds.max.z + step / 2f; z += step) {
            for (float x = bounds.min.x + step / 2f; x < bounds.max.x + step / 2f; x += step) {
                boolean near = false;
                for (int i = 0; i < soldiers.alive(); i++) {
                    Vector3 s = at(soldiers.get(i));
                    near |= Vector3.dst2(s.x, 0f, s.z, x, 0f, z) < 26f * 26f;
                }
                if (near) {
                    CoverFinder f = new CoverFinder(cover);
                    f.scan(middle.set(x, start.y, z), FINDER_RADIUS);
                    all.add(f);
                }
            }
        }
        IntArray more = level.spawnPoints("cover", new IntArray());   // places at another height than the start
        for (int i = 0; i < more.size; i++) {
            CoverFinder f = new CoverFinder(cover);
            f.scan(at(more.get(i)), FINDER_RADIUS / 2f);
            all.add(f);
        }
        finders = all.toArray(CoverFinder.class);
    }

    private boolean look(int casts) {
        for (CoverFinder f : finders) {
            if (!f.update(casts)) {
                return false;
            }
        }
        return true;
    }

    public Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }

    /** Puts a weapon into the player's hand. */
    public void take(int index) {
        gun = index;
        Gun g = guns[index];
        for (Class<?> part : new Class<?>[] {Weapon.class, Ammo.class, Recoil.class, ReloadSteps.class}) {
            world.remove(player, part);
        }
        g.ammo.reload = false;
        world.add(player, g.weapon);
        world.add(player, g.ammo);
        world.add(player, g.recoil);
        if (g.steps != null) {
            world.add(player, g.steps);
        }
    }

    /** One more soldier comes, who looks for the player until it has found them. */
    public int reinforce(String prefab, Vector3 where, float yaw, int squad) {
        int e = prefabs.spawn(world, prefab, where.x, where.y, where.z);
        world.get(e, Transform.class).setRotation(yaw, 0f, 0f);
        world.add(e, new SquadMember(squad));
        world.get(e, Brain.class).state = "hunt";
        hunters.add(e);
        soldiers.add(e);
        return e;
    }

    /** Takes the soldiers out, for walking through and for trying weapons. */
    public void makePeace() {
        while (soldiers.alive() > 0) {
            int e = soldiers.get(0);
            soldiers.leave(e);
            world.destroy(e);
        }
    }

    /** Each frame, once loaded. */
    public void update(float delta) {
        level.tileMaps().forEach(tiles -> tiles.update(System.nanoTime()));
        if (streamer != null) {
            streamer.update(at(player).x, at(player).z);
        }
        look(PLAYING_CASTS);
        soldiers.update(delta);
        Health h = world.get(player, Health.class);
        lost |= h.dead;
        if (lost || won) {
            return;
        }
        unhurt += delta;
        healed = unhurt > HEALS_AFTER && h.current < h.max ? healed + delta * HEALS : 0f;
        if (healed >= 1f) {
            health.heal(player, (int) healed);
            healed -= (int) healed;
        }
        Vector3 here = at(player);
        locks.update(here, delta);
        if (here.dst2(goal) < GOAL * GOAL) {
            won = true;
            locks.told = goalTold;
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
