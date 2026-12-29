package dev.ember3d.games.shooter;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.audio.MockAudio;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.SpawnerSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.procgen.LevelRoomBuilder;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.RoomNav;
import dev.ember3d.kit.procgen.Rooms;
import dev.ember3d.kit.procgen.RoomsSettings;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.StreamSettings;
import dev.ember3d.kit.procgen.WorldMap;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.procgen.WorldStreamer;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.kit.stats.StatsSystem;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.RoomModules;
import java.lang.reflect.Proxy;

/**
 * Ember Shooter's procedural parts (demo-world's, F3-043) without rendering, input or sound (F3-043 tests): the real manifest, rooms exported
 * from Blender, rules and prefabs loaded headless; the streamer, rooms, map and world state as {@link RunScene}
 * wires them; spawners and health ticking at 1/60 s. Dead hostiles and broken props are destroyed at once (the scene
 * keeps corpses for 1.5 s, which only delays a room's clearing).
 */
final class HeadlessRun {

    static final float DT = 1f / 60f;
    private static GdxAssets assets;
    private static ComponentRegistry registry;

    /** Loads libGDX headless and the game's assets once for the test run. */
    static synchronized GdxAssets assets() {
        if (assets == null) {
            GdxNativesLoader.load();
            Gdx.files = new HeadlessFiles();
            Gdx.audio = new MockAudio();
            Gdx.graphics = new MockGraphics();
            GL20 gl = stub(GL20.class);
            Gdx.gl = gl;
            Gdx.gl20 = gl;
            Gdx.app = stub(Application.class);
            String manifest = Gdx.files.local("assets/manifest.json").readString("UTF-8");
            assets = new GdxAssets(AssetManifest.parse(manifest, "assets/manifest.json"),
                    path -> Gdx.files.local("assets/" + path));
            assets.loadGroup("global").finish();
            registry = new ComponentRegistry();
            new ShooterComponents().register(registry);
        }
        return assets;
    }

    static ProcgenRules rules() {
        return ProcgenRules.parse(assets().get("world.rules", JsonValue.class), "world.rules");
    }

    static SectorGenerator generator() {
        return new SectorGenerator(rules(), new RoomModules(assets(), ShooterGame.CELL));
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(true)   /* a failing handler fails the test */;
    final TimeState time = new TimeState(DT);
    final WorldFlags flags = new WorldFlags(events);
    final PrefabLibrary prefabs;
    final ShooterLoot loot;
    final ShooterWeapons weapons;
    final ShooterUpgrades upgrades;
    final Stations stations;
    final HealthSystem health;
    final SectorGenerator generator = generator();
    final WorldState state;
    final WorldStreamer streamer;
    final BrainSystem brains = new BrainSystem(world);
    final Warden warden;
    final RunRules rules;
    final RunTotals totals = new RunTotals();
    ProjectileSystem projectiles;
    final Rooms rooms;
    final RoomNav nav = new RoomNav(world, events, ShooterGame.CELL, FightSystems.NAV_SIZE, FightSystems.NAV_CELL);
    final WorldMap map;
    final int player;
    final IntArray died = new IntArray();
    final GameLoop loop;

    /** A new world from {@code seed}, or the world of a saved slot when {@code slot} is not null. */
    HeadlessRun(long seed, SaveData slot) {
        assets();
        prefabs = new PrefabLibrary(registry, assets, events);
        health = new HealthSystem(world, events);
        world.addSystem(ShooterStats.bind(new StatsSystem(world, events)));
        world.addSystem(new SpawnerSystem(world, prefabs, events));
        world.addSystem(health);
        state = new WorldState(world, events, flags);
        if (slot != null) {
            flags.load(slot);
            state.resume();
        } else {
            state.begin(seed);
        }
        loot = new ShooterLoot(world, events, prefabs, assets, health, state.seed());
        streamer = new WorldStreamer(world, events, generator, state.seed(),
                new LevelRoomBuilder(new LevelLoader(assets, prefabs), prefabs, rules()),
                StreamSettings.defaults(ShooterGame.CELL));
        EnemyStates states = new EnemyStates(health);
        states.register(brains);
        EnemyMix.parse(assets.get("world.enemies", JsonValue.class), "world.enemies").listen(world, events);
        warden = new Warden(world, events, prefabs, health, states, ShooterGame.CELL);
        warden.register(brains);
        rooms = new Rooms(world, events, streamer, state, prefabs, RoomsSettings.defaults("prefab.key"));
        map = new WorldMap(events, streamer, state, flags);
        events.on(Died.class, e -> died.add(e.entity()));
        Vector3 at = rooms.safeRoomPosition(0, 0, new Vector3());
        player = prefabs.spawn(world, "prefab.player", at.x, 0f, at.z);
        warden.target(player);
        if (slot != null) {   // as RunScene does
            world.get(player, Health.class).current = slot.getInt(RunSave.HEALTH, -1);
            totals.load(slot.child(RunSave.TOTALS));
        }
        rules = new RunRules(world, events, streamer, state, generator.generate(state.seed(), 0, 0), player,
                totals);
        weapons = ShooterWeapons.parse(assets.get("world.weapons", JsonValue.class), "world.weapons");
        upgrades = ShooterUpgrades.parse(assets.get("world.upgrades", JsonValue.class), "world.upgrades");
        weapons.equip(world, prefabs, player, slot != null ? slot.getString(RunSave.WEAPON, ShooterWeapons.START)
                : ShooterWeapons.START);
        stations = new Stations(world, events, prefabs, flags, weapons, upgrades, loot, player, state.seed(),
                ShooterGame.CELL).layouts(streamer::layout);
        if (slot != null) {
            stations.setPurchases(slot.getInt(RunSave.PURCHASES, 0));
        }
        streamer.prime(at.x, at.z);
        nav.updateAll(at.x, at.z);
        loop = new GameLoop(() -> 16_666_668L, time, phase -> {
            world.runPhase(phase, time);
            if (phase == Phase.FIXED || phase == Phase.UPDATE) {
                events.flush();
            }
        }, 5);
    }

    /** Adds brains, movement and weapons, which the streaming tests do without (F3-049). Enemies sense nothing. */
    void addCombat() {
        addCombat(new Collision(world, events));
    }

    private void addCombat(Collision collision) {
        projectiles = new ProjectileSystem(world, time, prefabs, events, collision, health, null);
        world.addSystem(brains);
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new WeaponSystem(world, projectiles));
        world.addSystem(projectiles);
        world.addSystem(new CollisionSystem(world, collision));
    }

    /** {@link #addCombat} with enemies that see and hunt the player, as in the run's scene (F3-053). */
    void addThinkingCombat() {
        Collision collision = new Collision(world, events);
        world.addSystem(new PerceptionSystem(world, collision));
        world.addSystem(new SwarmSystem(world, collision, nav.grid()).spreadFields());
        addCombat(collision);
    }

    /** One frame: streaming around the player, rooms, the systems; the dead other than the player destroyed. */
    void frame() {
        Vector3 p = world.get(player, Transform.class).position;
        streamer.update(p.x, p.z);
        rooms.update(player, DT);
        nav.update(p.x, p.z);
        warden.update();
        loop.frame();
        for (int i = 0; i < died.size; i++) {
            int e = died.get(i);
            if (e != player && world.isAlive(e)) {
                world.destroy(e);
            }
        }
        died.clear();
    }

    /** Walks {@code n} rooms with {@link WorldWalk}; returns the walk. */
    WorldWalk walk(int n, int maxFrames) {
        WorldWalk walk = new WorldWalk(generator, state.seed(), n, 0f);
        for (int f = 0; f < maxFrames && !walk.finished(); f++) {
            walk.update(world, health, state, rooms.inFight(), player, DT);
            frame();
        }
        return walk;
    }

    /** The slot as {@link RunSave} writes it (without a save store). */
    SaveData save() {
        state.capture();
        SaveData data = new SaveData();
        flags.save(data);
        return data;
    }

    /** What the run saves about the player. */
    RunSave.Carry carry() {
        return new RunSave.Carry(stats(), inventory(), weapons.held(), stations.purchases(),
                world.get(player, Health.class).dead ? 0 : world.get(player, Health.class).current, totals,
                rules.wardenDefeated());
    }

    /** The player's inventory (F3-046). */
    Inventory inventory() {
        return world.get(player, Inventory.class);
    }

    /** The player's stats (F3-045). */
    Stats stats() {
        return world.get(player, Stats.class);
    }

    int liveHostiles() {
        int n = 0;
        IntArray all = world.family(Health.class, Team.class).entities();
        for (int i = 0; i < all.size; i++) {
            Team t = world.get(all.get(i), Team.class);
            n += t.id == RunScene.TEAM_ENEMY && !world.get(all.get(i), Health.class).dead ? 1 : 0;
        }
        return n;
    }

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            if (r == boolean.class) {
                return false;
            } else if (r == int.class) {
                return 0;
            } else if (r == long.class) {
                return 0L;
            } else if (r == float.class) {
                return 0f;
            } else if (r == double.class) {
                return 0d;
            } else if (r == String.class) {
                return "";
            } else if (r == Application.ApplicationType.class) {
                return Application.ApplicationType.HeadlessDesktop;
            }
            return null;
        });
    }
}
