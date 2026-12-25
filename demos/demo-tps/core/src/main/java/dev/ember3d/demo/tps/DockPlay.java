package dev.ember3d.demo.tps;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.audio.Audio;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.demo.shooter.Grenades;
import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.ShieldBearers;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.combat.Ammo;
import dev.ember3d.kit.combat.Recoil;
import dev.ember3d.kit.combat.ReloadSteps;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.cover.CoverEdges;
import dev.ember3d.kit.cover.CoverMoverSystem;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.nav.MeshObstacle;
import dev.ember3d.particles.Particles;
import dev.ember3d.scene3d.LevelNode;
import java.util.function.Consumer;

/**
 * The rules of the Dry Dock, without its window (F3-164): four stages, the squads of each, the attack while the gate
 * opens, three saved points. Call {@link #load} each frame until it is true, with the world running, then
 * {@link #update}.
 */
public final class DockPlay implements Disposable {

    /** The gate needs so long, seconds. */
    static final float HOLDS = 75f;
    static final int GRENADES = 4;
    private static final float[] WAVES = {3f, 27f, 50f};
    private static final float GATE_TRAVEL = 7.6f;
    /** The hall begins here. */
    private static final float HALL_Z = 62f;
    private static final int WAVE_SQUAD = 10;

    public final LevelPlay level;
    public final Grenades grenades;
    public final ShieldBearers shields;
    public CoverEdges edges;
    public int grenadesLeft = GRENADES;
    /** Told when a point is saved; null: nothing is saved. */
    public Consumer<SavedGame> saved;
    private final World world;
    private final Audio audio;
    private final SavedGame from;
    private final int gate;
    private final Vector3 gateShut = new Vector3();
    private final Vector3 to = new Vector3();
    private final Array<String> zones = new Array<>();
    private final IntArray zoned = new IntArray();
    private Stage stage = Stage.HALL;
    private float held;
    private int wave;
    private long gateSound = -1L;
    private boolean ready;

    /**
     * @param particles may be null
     * @param audio may be null
     * @param from where it goes on; null: at the start
     */
    public DockPlay(World world, Assets assets, PrefabLibrary prefabs, EventBus events, Time time, Particles particles,
            Audio audio, String map, SavedGame from) {
        this.world = world;
        this.audio = audio;
        this.from = from;
        Gun[] guns = {gun(world, prefabs, "rifle", 38f), gun(world, prefabs, "pistol", 46f),
            gun(world, prefabs, "marksman", 14f)};
        level = new LevelPlay(world, assets, prefabs, events, time, particles, audio, map,
                new LevelPlay.Cast(guns, from == null ? 0 : MathUtils.clamp(from.gun(), 0, 2), "prefab.hero", null,
                        this::beforeBodies));
        grenades = new Grenades(level, prefabs, audio);
        shields = new ShieldBearers(level, prefabs);
        world.addSystem(shields);
        gate = world.findByName("way-out");
        if (gate != World.NONE) {
            gateShut.set(level.at(gate));
        }
        for (int i = 0; i < level.soldiers.alive(); i++) {
            int e = level.soldiers.get(i);
            zoned.add(e);
            zones.add(word(e, "zone", ""));
        }
    }

    private void beforeBodies(LevelPlay play) {
        edges = new CoverEdges(world, play.cover, new PhysicsShots(play.physics));
        edges.mask = 1;   // the level only, nobody hides behind a soldier
        world.addSystem(new CoverMoverSystem(world, edges, play.characters));
    }

    private static Gun gun(World world, PrefabLibrary prefabs, String name, float zoom) {
        String sights = "rifle".equals(name) ? "dot" : "pistol".equals(name) ? "iron" : "scope";
        int e = prefabs.spawn(world, "prefab.gun-" + name + "-" + sights, 0f, -60f, 0f);
        Gun g = new Gun(name, world.get(e, Weapon.class), world.get(e, Ammo.class), world.get(e, Recoil.class),
                world.get(e, ReloadSteps.class));
        for (Class<?> part : new Class<?>[] {Weapon.class, Ammo.class, Recoil.class, ReloadSteps.class}) {
            world.remove(e, part);   // they go into the player's hands
        }
        world.destroy(e);
        g.zoom = zoom;
        return g;
    }

    private String word(int entity, String name, String otherwise) {
        LevelNode node = world.get(entity, LevelNode.class);
        if (node == null || node.properties == null) {
            return otherwise;
        }
        JsonValue words = new JsonReader().parse(node.properties);
        return words != null && words.isObject() ? words.getString(name, otherwise) : otherwise;
    }

    public Stage stage() {
        return stage;
    }

    /** Seconds until the gate is open. */
    public float holdLeft() {
        return Math.max(0f, HOLDS - held);
    }

    public boolean load() {
        if (ready) {
            return true;
        }
        if (!level.load()) {
            return false;
        }
        ready = true;
        if (from != null) {
            goOn(from);
        }
        for (int i = 0; i < level.soldiers.alive(); i++) {
            int e = level.soldiers.get(i);
            if (isHeavy(e)) {
                shields.add(e);
            }
        }
        return true;
    }

    /** The heavies are those who seek no cover. */
    private boolean isHeavy(int soldier) {
        return !world.has(soldier, dev.ember3d.kit.ai.CoverUser.class);
    }

    private void goOn(SavedGame g) {
        for (int i = 0; i < zoned.size; i++) {
            int e = zoned.get(i);
            if (g.point() > 1 || "yard".equals(zones.get(i))) {
                level.soldiers.leave(e);
                world.destroy(e);
            }
        }
        g.giveTo(level.guns);
        grenadesLeft = g.grenades();
        IntArray place = level.level.spawnPoints("saved-" + g.point(), new IntArray());
        if (place.size > 0) {
            Vector3 at = level.at(place.first());
            world.get(level.player, Transform.class).teleport(at.x, at.y, at.z);
        }
        stage = g.point() == 3 ? Stage.OUT : Stage.SWITCH;
        if (g.point() == 3) {
            level.locks.held.add("switch.gate");
            open(1f);
        }
    }

    /** Each frame, once loaded. */
    public void update(float delta) {
        edges.update(0.4f);
        level.update(delta);
        grenades.update(delta);
        if (level.lost || level.won) {
            return;
        }
        switch (stage) {
            case HALL -> {
                if (level.at(level.player).z > HALL_Z) {
                    stage = Stage.SWITCH;
                    save(1);
                } else if (level.locks.held.contains("switch.gate")) {
                    hold();
                }
            }
            case SWITCH -> {
                if (level.locks.held.contains("switch.gate")) {
                    hold();
                }
            }
            case HOLD -> {
                held += delta;
                open(held / HOLDS);
                while (wave < WAVES.length && held > WAVES[wave]) {
                    attack(++wave);
                }
                if (held >= HOLDS) {
                    stage = Stage.OUT;
                    if (audio != null) {
                        audio.stop(gateSound);
                    }
                    save(3);
                }
            }
            default -> { }
        }
    }

    private void hold() {
        save(2);
        stage = Stage.HOLD;
        if (audio != null && gate != World.NONE) {
            gateSound = audio.loopAt("sfx.gate", gateShut.x, 2f, gateShut.z, 1f, 1f);
        }
    }

    private void save(int point) {
        grenadesLeft = Math.max(grenadesLeft, 3);
        level.health.heal(level.player, 1000);
        if (saved != null) {
            saved.accept(SavedGame.of(point, level.guns, level.gun, grenadesLeft));
        }
    }

    private void open(float share) {
        if (gate == World.NONE) {
            return;
        }
        Transform t = world.get(gate, Transform.class);
        t.position.set(gateShut).add(0f, 0f, GATE_TRAVEL * MathUtils.clamp(share, 0f, 1f));
        if (share >= 1f) {
            world.remove(gate, MeshObstacle.class);   // the way is free, for soldiers too
        }
    }

    private void attack(int number) {
        IntArray places = level.level.spawnPoints("wave", new IntArray());
        for (int i = 0; i < places.size; i++) {
            int p = places.get(i);
            if (number != Integer.parseInt(word(p, "wave", "0"))) {
                continue;
            }
            float yaw = world.get(p, Transform.class).rotation.getYaw();
            int e = level.reinforce(word(p, "brings", "prefab.guard"), level.at(p), yaw, WAVE_SQUAD + number);
            if (isHeavy(e)) {
                shields.add(e);
            }
        }
    }

    /** Where a script goes now. */
    public Vector3 way() {
        return switch (stage) {
            case HALL -> to.set(18f, 0f, HALL_Z + 1.5f);
            case HOLD -> to.set(50.4f, 4.2f, 64.4f);   // behind the crates, away from the door
            case SWITCH -> {
                int opener = level.locks.openers.size > 0 ? level.locks.openers.first() : World.NONE;
                yield opener == World.NONE ? to.set(level.goal) : to.set(level.at(opener)).add(0f, 0f, 1f);
            }
            case OUT -> to.set(level.goal);
        };
    }

    @Override
    public void dispose() {
        level.dispose();
    }
}
