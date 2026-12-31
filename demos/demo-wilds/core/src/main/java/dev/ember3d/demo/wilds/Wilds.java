package dev.ember3d.demo.wilds;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.HitSystem;
import dev.ember3d.kit.common.LifetimeSystem;
import dev.ember3d.kit.interaction.Interactable;
import dev.ember3d.kit.interaction.Interacted;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsHits;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.physics.VehicleSystem;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.kit.vehicle.VehicleControl;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandSettings;
import dev.ember3d.land.LandStreamer;
import dev.ember3d.land.PieceLoaded;
import dev.ember3d.land.PieceUnloading;
import dev.ember3d.nav.LandNavSource;
import dev.ember3d.nav.MeshObstacleSystem;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.function.BiConsumer;

/** The land with everybody in it, without a window: what comes and goes with its pieces, the car, and what is kept. */
final class Wilds implements Disposable {

    static final int PLAYER_LAYER = 1;
    static final int CAR_LAYER = 4;
    /** Slower than this one can get out. */
    private static final float SLOW = 3f;
    /** The car goes with its ground, and comes back with it. */
    private static final float CAR_GOES = 115f;
    private static final float CAR_COMES = 95f;
    /** Metres that navmesh tiles are kept inside of the loaded pieces. */
    private static final float INSIDE = 36f;
    private static final float WALL = 20f;
    private static final float DEEP = 1.4f;
    private static final String CHEST = "chest-";
    private static final String BEACON = "beacon-";

    final Land land;
    final LandStreamer pieces;
    final LandSettings settings;
    final Places places;
    final Physics physics;
    final HealthSystem health;
    final Foes foes;
    final NavMeshBackend nav;
    final NavStreamer ways;
    final WorldFlags flags;
    /** The figure, or {@link World#NONE} while they drive. */
    int player = World.NONE;
    /** The car, or {@link World#NONE} while it is far away. */
    int car = World.NONE;
    boolean driving;
    /** Where the land is loaded round while nobody is there: for a run. */
    Vector3 watcher;
    /** How often somebody was where no ground was loaded. */
    int gaps;
    /** Milliseconds that the last frame took for the pieces, and for the navmesh and the car. */
    float loading;
    float finding;
    /** What happens: a word of the strings and what to put into it. */
    BiConsumer<String, Object> says = (word, more) -> { };
    private final World world;
    private final PrefabLibrary prefabs;
    private final NavBuilds builds;
    private final NavMesh mesh;
    private final Vector3 parked = new Vector3();
    private float parkedYaw;
    private int life = -1;
    private final Vector3 at = new Vector3();
    private final IntArray found = new IntArray();
    private final IntMap<String> names = new IntMap<>();

    Wilds(Engine engine, LandSettings settings) {
        world = engine.world();
        prefabs = engine.prefabs();
        flags = engine.flags();
        this.settings = settings;
        Assets assets = engine.assets();
        EventBus events = engine.events();
        places = new Places(assets.get("wilds.places", JsonValue.class));
        land = Land.read(assets, WildsDemo.LAND);
        physics = new Physics(world, assets, events);
        events.on(PieceLoaded.class, this::came);
        events.on(PieceUnloading.class, this::goes);
        events.on(Interacted.class, i -> use(i.target()));
        pieces = new LandStreamer(world, events, land, new LevelLoader(assets, prefabs), settings);
        NavMeshSettings walks = new NavMeshSettings();
        walks.agentClimb = 0.5f;
        walks.agentHeight = 1.7f;
        mesh = new NavMesh(walks, LandNavSource.bounds(land));
        builds = new NavBuilds(walks);
        LandNavSource source = new LandNavSource(assets, land, walks);
        ways = new NavStreamer(mesh, source, builds, events);
        nav = new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES);
        health = new HealthSystem(world, events);
        FightSystem fights = new FightSystem(world, events);
        foes = new Foes(world, events, fights);
        foes.fell = foe -> flags.set("fell." + names.get(foe, "?"), true);
        VehicleSystem wheels = new VehicleSystem(world, physics);
        wheels.mask = 1;
        world.addSystem(new PerceptionSystem(world, new PhysicsSenses(physics), events));
        world.addSystem(new BrainSystem(world).state("round", round()).state("guard", foes.guard())
                .state("fight", foes.fight()));
        world.addSystem(new MeshObstacleSystem(world, mesh, source, builds, events));
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(fights);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(wheels);
        world.addSystem(new PhysicsSystem(world, physics));
        world.addSystem(new HitSystem(world, health, new PhysicsHits(physics)));
        world.addSystem(health);
        world.addSystem(new LifetimeSystem(world));
        walls();
        int tower = prefabs.spawn(world, "prefab.tower", places.tower.x, places.tower.y, places.tower.z);
        world.setName(tower, "tower");
    }

    /** Nobody leaves the land. */
    private void walls() {
        float half = -land.minX() - 6f;
        for (int i = 0; i < 4; i++) {
            int wall = world.create();
            Transform t = world.add(wall, new Transform());
            t.teleport(i == 0 ? -half - WALL : i == 1 ? half + WALL : 0f, 60f, i == 2 ? -half - WALL
                    : i == 3 ? half + WALL : 0f);
            RigidBody body = world.add(wall, new RigidBody());
            body.halfExtents.set(i < 2 ? WALL : half + 2f * WALL, 200f, i < 2 ? half + 2f * WALL : WALL);
        }
    }

    // ---- Beginning and keeping -----------------------------------------------------------------------------------

    /**
     * Loads what is near, all at once.
     *
     * @param data what was saved, or null for a new game
     * @param map a piece to begin in, or null
     */
    void begin(SaveData data, String map) {
        Vector3 start = new Vector3(places.start);
        parked.set(places.car);
        parkedYaw = places.yawOfRoad(places.nearestOnRoad(parked));
        if (data == null) {
            flags.clear();
        } else {
            flags.load(data.child("flags"));
            start.set(data.getFloat("x", start.x), data.getFloat("y", start.y), data.getFloat("z", start.z));
            life = data.getInt("health", -1);
            SaveData its = data.child("car");
            parked.set(its.getFloat("x", parked.x), its.getFloat("y", parked.y), its.getFloat("z", parked.z));
            parkedYaw = its.getFloat("yaw", parkedYaw);
        }
        int piece = map == null ? -1 : piece(map);
        if (piece >= 0) {
            start.set(land.middleX(piece % land.across()), 0f, land.middleZ(piece / land.across()));
        }
        pieces.prime(start.x, start.z);
        Level level = piece < 0 ? null : land.level(piece % land.across(), piece / land.across());
        if (level != null) {
            found.clear();
            level.spawnPoints("player", found);
            if (found.size > 0) {
                start.set(at(found.first()));
            }
        }
        for (Places.Beacon b : places.beacons) {
            if (isLit(b.id())) {
                burn(b);
            }
        }
        car(start);
        if (data != null && data.getBool("driving", false) && car != World.NONE) {
            driving = true;
        } else {
            stand(start.x, Math.max(start.y, land.heightAt(start.x, start.z)), start.z);
        }
        physics.makeBodies();
    }

    private int piece(String map) {
        for (int i = 0; i < land.across() * land.down(); i++) {
            if (map.equals(land.map(i % land.across(), i / land.across()))) {
                return i;
            }
        }
        return -1;
    }

    private void stand(float x, float y, float z) {
        player = prefabs.spawn(world, "prefab.player", x, y + 0.05f, z);
        world.setName(player, "player");
        if (life > 0) {
            world.get(player, Health.class).current = life;
        }
    }

    SaveData save() {
        SaveData out = new SaveData();
        Vector3 me = here();
        out.set("x", me.x).set("y", me.y).set("z", me.z).set("driving", driving);
        out.set("health", player == World.NONE ? life : world.get(player, Health.class).current);
        note();
        out.child("car").set("x", parked.x).set("y", parked.y).set("z", parked.z).set("yaw", parkedYaw);
        flags.save(out.child("flags"));
        return out;
    }

    /** Back at the start with all that was done: for somebody who fell. The land is loaded at once there. */
    void wake() {
        if (player != World.NONE) {
            world.destroy(player);
            life = -1;
        }
        driving = false;
        pieces.prime(places.start.x, places.start.z);
        stand(places.start.x, land.heightAt(places.start.x, places.start.z), places.start.z);
        physics.makeBodies();
    }

    // ---- Each frame ----------------------------------------------------------------------------------------------

    /** Loads round the player. Before the world's systems, once a frame. */
    void update() {
        long begun = System.nanoTime();
        Vector3 me = watcher != null ? watcher : here();
        pieces.update(me.x, me.z);
        if (!pieces.isReady(me.x, me.z)) {   // they were put somewhere, or drove faster than the files come
            gaps++;
            pieces.prime(me.x, me.z);
            physics.makeBodies();
        }
        long loaded = System.nanoTime();
        ways.keepRadius = Math.min(100f, settings.reach - INSIDE);
        ways.dropRadius = ways.keepRadius + 40f;
        ways.update(me.x, me.z);
        car(me);
        loading = (loaded - begun) / 1e6f;
        finding = (System.nanoTime() - loaded) / 1e6f;
    }

    /** Where the player is, on foot or in the car. */
    Vector3 here() {
        return driving ? at(car) : player == World.NONE ? places.start : at(player);
    }

    Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }

    /** Takes the car away when its ground goes, and brings it back. */
    private void car(Vector3 me) {
        if (driving) {
            return;
        }
        if (car != World.NONE && Places.flat2(at(car), me) > CAR_GOES * CAR_GOES) {
            note();
            world.destroy(car);
            car = World.NONE;
        } else if (car == World.NONE && Places.flat2(parked, me) < CAR_COMES * CAR_COMES
                && pieces.isReady(parked.x, parked.z)) {
            car = prefabs.spawn(world, "prefab.car", parked.x,
                    Math.max(parked.y, land.heightAt(parked.x, parked.z)) + 0.05f, parked.z);
            world.get(car, Transform.class).setRotation(parkedYaw, 0f, 0f).skipInterpolation();
            world.get(car, VehicleControl.class).held = true;
            world.setName(car, "car");
        }
    }

    private void note() {
        if (car != World.NONE) {
            parked.set(at(car));
            parkedYaw = yaw(car);
        }
    }

    float yaw(int entity) {
        Vector3 ahead = world.get(entity, Transform.class).getForward(at);
        return MathUtils.atan2(ahead.x, ahead.z) * MathUtils.radiansToDegrees;
    }

    // ---- The car -------------------------------------------------------------------------------------------------

    void getIn() {
        life = world.get(player, Health.class).current;
        world.destroy(player);
        player = World.NONE;
        driving = true;
        world.get(car, VehicleControl.class).held = false;
        world.get(car, Interactable.class).enabled = false;
    }

    /** Whether they got out: only when it is slow, and beside or behind it is room. */
    boolean getOut() {
        if (Math.abs(world.get(car, Vehicle.class).speed) > SLOW) {
            return false;
        }
        float yaw = yaw(car);
        Vector3 its = at(car);
        for (int i = 0; i < 4; i++) {
            float turn = (yaw + new float[] {90f, -90f, 180f, 0f}[i]) * MathUtils.degreesToRadians;
            float far = i < 2 ? 1.7f : 3f;
            float x = its.x + MathUtils.sin(turn) * far;
            float z = its.z + MathUtils.cos(turn) * far;
            float y = land.heightAt(x, z);
            found.clear();
            // above the ground: a capsule that touches it would find it
            if (Math.abs(y - its.y) < 2f && physics.overlapCapsule(at.set(x, y + 1.25f, z), 0.4f, 1.6f, null, ~0,
                    found) == 0) {
                driving = false;
                world.get(car, VehicleControl.class).held = true;
                world.get(car, Interactable.class).enabled = true;
                stand(x, y, z);
                physics.makeBodies();
                return true;
            }
        }
        return false;
    }

    /** Puts the car back on the road, or on its wheels. */
    void right() {
        Vector3 its = at(car);
        int near = places.nearestOnRoad(its);
        boolean wet = land.waterAt(its.x, its.z) > land.heightAt(its.x, its.z) + DEEP;
        Vector3 to = wet ? places.road.get(near) : its;
        float yaw = wet ? places.yawOfRoad(near) : yaw(car);
        if (!pieces.isReady(to.x, to.z)) {
            return;
        }
        Transform t = world.get(car, Transform.class);
        t.setRotation(yaw, 0f, 0f);
        t.teleport(to.x, land.heightAt(to.x, to.z) + 0.4f, to.z);
        physics.setVelocity(car, 0f, 0f, 0f);
        physics.setSpin(car, 0f, 0f, 0f);
    }

    // ---- Beacons and chests --------------------------------------------------------------------------------------

    boolean isLit(String beacon) {
        return flags.getBool(BEACON + beacon, false);
    }

    int lit() {
        int out = 0;
        for (Places.Beacon b : places.beacons) {
            out += isLit(b.id()) ? 1 : 0;
        }
        return out;
    }

    int chests() {
        return flags.getInt("chests", 0);
    }

    /** What the player does with a thing. */
    void use(int thing) {
        String name = world.name(thing);
        if (thing == car) {
            getIn();
        } else if (name != null && name.startsWith(BEACON)) {
            light(name.substring(BEACON.length()));
        } else if (name != null && name.startsWith(CHEST) && !flags.getBool(name, false)) {
            flags.set(name, true);
            flags.add("chests", 1);
            opened(thing);
            Health h = world.get(player, Health.class);
            health.heal(player, h.max);
            says.accept("chest", chests());
        }
    }

    void light(String beacon) {
        for (Places.Beacon b : places.beacons) {
            if (b.id().equals(beacon) && !isLit(beacon)) {
                flags.set(BEACON + beacon, true);
                burn(b);
                int thing = find(BEACON + beacon);
                if (thing != World.NONE) {
                    world.get(thing, Interactable.class).enabled = false;
                }
                says.accept(lit() == places.beacons.size() ? "all" : "lit", beacon);
            }
        }
    }

    /** Fire and a light that is seen from everywhere; they stay when the piece goes. */
    private void burn(Places.Beacon b) {
        prefabs.spawn(world, "prefab.flame", b.at().x, b.at().y + 1.9f, b.at().z);
        prefabs.spawn(world, "prefab.beam", b.at().x, b.at().y + 2f, b.at().z);
    }

    private void opened(int chest) {
        world.get(chest, Interactable.class).enabled = false;
        world.get(chest, Model.class).asset = "model.chest-open";
    }

    /** Something in the loaded pieces, by its name. */
    int find(String name) {
        for (int z = 0; z < land.down(); z++) {
            for (int x = 0; x < land.across(); x++) {
                Level level = land.level(x, z);
                int out = level == null ? World.NONE : level.find(name);
                if (out != World.NONE) {
                    return out;
                }
            }
        }
        return World.NONE;
    }

    // ---- Pieces that come and go ---------------------------------------------------------------------------------

    private void came(PieceLoaded e) {
        IntArray all = e.level().entities();
        for (int i = all.size - 1; i >= 0; i--) {
            int each = all.get(i);
            String name = world.name(each);
            if (name == null) {
                continue;
            }
            Round round = world.get(each, Round.class);
            if (round != null) {
                found.clear();
                e.level().spawnPoints(name, found);
                for (int k = 0; k < found.size; k++) {
                    round.spots.add(new Vector3(at(found.get(k))));
                }
            } else if (world.has(each, Fighter.class)) {
                String its = e.name() + "." + name;
                if (flags.getBool("fell." + its, false)) {
                    world.destroy(each);
                } else {
                    names.put(each, its);
                    foes.add(each);
                }
            } else if (name.startsWith(CHEST) && flags.getBool(name, false)) {
                opened(each);
            } else if (name.startsWith(BEACON) && flags.getBool(name, false)) {
                world.get(each, Interactable.class).enabled = false;
            }
        }
    }

    private void goes(PieceUnloading e) {
        IntArray all = e.level().entities();
        for (int i = 0; i < all.size; i++) {
            foes.remove(all.get(i));
            names.remove(all.get(i));
        }
    }

    private static AiState round() {
        return new AiState() {
            @Override
            public String update(int entity, World w, float delta) {
                Round r = w.get(entity, Round.class);
                if (r.spots.size == 0) {
                    return null;
                }
                Walker walker = w.get(entity, Walker.class);
                if (walker.state == Walker.State.ARRIVED || walker.state == Walker.State.NO_WAY) {
                    r.waited += delta;
                }
                if (r.waited > r.rest || !walker.active) {
                    r.waited = 0f;
                    r.next = (r.next + 1) % r.spots.size;
                }
                Brains.goTo(w, entity, r.spots.get(r.next));
                return null;
            }
        };
    }

    /** Whether the player lies on the ground. */
    boolean fell() {
        return player != World.NONE && world.get(player, Health.class).dead;
    }

    @Override
    public void dispose() {
        pieces.dispose();
        builds.dispose();
        mesh.dispose();
    }
}
