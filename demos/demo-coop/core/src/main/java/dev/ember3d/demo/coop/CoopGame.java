package dev.ember3d.demo.coop;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Log;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.combat.Ammo;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Downed;
import dev.ember3d.kit.common.DownedSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.StoodUp;
import dev.ember3d.render.Decals;
import dev.ember3d.render.Outline;
import java.util.Arrays;

/**
 * The rules and the world of a game for one to four (F3-182), without picture, sound or input, so that the tests play
 * the same game: people by seat, waves, what lies on the floor, going down, and how it ends.
 */
final class CoopGame {

    private static final Log LOG = Log.get("coop");

    /** People at once: one for each seat. */
    static final int MOST = 4;
    static final Color[] COLORS = {new Color(0x2f7fffff), new Color(0x30d060ff), new Color(0xffc820ff),
        new Color(0xff70d0ff)};
    static final String[] NAMES = {"Blue", "Green", "Yellow", "Pink"};

    /** How it stands. */
    enum State {
        PLAYING, WON, LOST
    }

    /** What lies on the floor. */
    enum Pack {
        HEALTH("prefab.pack-health"), AMMO("prefab.pack-ammo");

        final String prefab;

        Pack(String prefab) {
            this.prefab = prefab;
        }
    }

    private static final float CORPSE_SECONDS = 1.5f;
    private static final float PACK_REACH = 0.9f;
    private static final int PACK_HEALTH = 3;
    private static final int PACK_AMMO = 60;
    private static final int MOST_PACKS = 14;
    static final int MEASURED = 30;
    /** Of the enemies so many leave something. */
    private static final float HEALTH_CHANCE = 0.09f;
    private static final float AMMO_CHANCE = 0.22f;
    private static final float WAVE_HEALTH = 0.5f;

    final World world;
    final Yard yard;
    final Collision collision;
    final HealthSystem health;
    final DownedSystem downs;
    final CoopWaves waves;
    final int[] heroes = new int[MOST];
    /** Comes in with the next wave. */
    private final boolean[] waiting = new boolean[MOST];
    final IntArray packs = new IntArray();
    final IntArray enemies = new IntArray();
    /** What the {@link #packs} are. */
    private final Array<Pack> packKinds = new Array<>();
    private final IntArray dying = new IntArray();
    private final FloatArray dyingLeft = new FloatArray();
    private final IntArray justDied = new IntArray();
    private final PrefabLibrary prefabs;
    private final EnemyStates states;
    private final BrainSystem brains;
    private final RandomXS128 random;
    private final Vector3 at = new Vector3();
    private final Vector3 place = new Vector3();
    private final float[] dryFor = new float[MOST];
    ProjectileSystem projectiles;
    private State state = State.PLAYING;
    int kills;
    int helpedUp;
    int most;
    float seconds;
    /** The boss, or NONE. */
    int boss = World.NONE;
    /**
     * For measuring: {@link #MEASURED} enemies for two people and as many as there may be for more, that cannot be
     * beaten, against people who cannot be hurt.
     */
    boolean measured;
    int wanted;

    CoopGame(World world, EventBus events, Assets assets, PrefabLibrary prefabs, long seed) {
        this.world = world;
        this.prefabs = prefabs;
        random = new RandomXS128(seed);
        Arrays.fill(heroes, World.NONE);
        collision = new Collision(world, events);
        yard = new Yard(world, assets, prefabs, collision);
        waves = new CoopWaves(assets.get("data.waves", JsonValue.class), yard.gates.length);
        health = new HealthSystem(world, events);
        downs = new DownedSystem(world, events);
        states = new EnemyStates(health);
        brains = new BrainSystem(world);
        states.register(brains);
        events.on(Died.class, e -> justDied.add(e.entity()));
        events.on(StoodUp.class, e -> helpedUp += e.helper() == World.NONE ? 0 : 1);
    }

    /** Adds the systems, after those that write what people want to do. */
    void addSystems(EventBus events, Time time, Decals decals) {
        projectiles = new ProjectileSystem(world, time, prefabs, events, collision, health, decals);
        world.addSystem(new PerceptionSystem(world, collision));
        world.addSystem(brains);
        world.addSystem(new SwarmSystem(world, collision, yard.grid));
        world.addSystem(downs);
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new WeaponSystem(world, projectiles));
        world.addSystem(projectiles);
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(health);
    }

    State state() {
        return state;
    }

    // ---- People ----

    /** Somebody has the seat: they come in now, or with the next wave while others play one. */
    void join(int seat) {
        if (isIn(seat) || waiting[seat] || state != State.PLAYING) {
            return;
        }
        if (waves.on() && !nobodyIsIn()) {
            waiting[seat] = true;
        } else {
            enter(seat);
        }
    }

    /** Somebody has left: their figure goes. */
    void leave(int seat) {
        waiting[seat] = false;
        if (isIn(seat)) {
            world.destroy(heroes[seat]);
        }
        heroes[seat] = World.NONE;
        checkLost();
    }

    boolean isIn(int seat) {
        return heroes[seat] != World.NONE && world.isAlive(heroes[seat]);
    }

    boolean isWaiting(int seat) {
        return waiting[seat];
    }

    boolean stands(int seat) {
        return isIn(seat) && !world.get(heroes[seat], Downed.class).down;
    }

    /** Whether they lie and can still be helped. */
    boolean canBeHelped(int seat) {
        return isIn(seat) && world.get(heroes[seat], Downed.class).left > 0f;
    }

    boolean isHelping(int entity) {
        for (int seat = 0; seat < MOST; seat++) {
            if (isIn(seat) && world.get(heroes[seat], Downed.class).helper == entity) {
                return true;
            }
        }
        return false;
    }

    /** People in the game, standing or not, with those who come in soon. */
    int people() {
        int n = 0;
        for (int seat = 0; seat < MOST; seat++) {
            n += isIn(seat) || waiting[seat] ? 1 : 0;
        }
        return n;
    }

    int standing() {
        int n = 0;
        for (int seat = 0; seat < MOST; seat++) {
            n += stands(seat) ? 1 : 0;
        }
        return n;
    }

    /** Beside one who stands, or at the seat's own place at the start. */
    private void enter(int seat) {
        waiting[seat] = false;
        place.set(yard.starts[seat]);
        for (int other = 0; other < MOST; other++) {
            if (stands(other)) {
                world.transforms().getWorldPosition(heroes[other], at);
                yard.free(at.x + 1.4f * MathUtils.sinDeg(90f * seat), at.z + 1.4f * MathUtils.cosDeg(90f * seat),
                        place);
                break;
            }
        }
        int e = prefabs.spawn(world, "prefab.hero", place.x, 0f, place.z);
        world.setName(e, NAMES[seat]);
        world.get(e, Outline.class).color.set(COLORS[seat]);
        heroes[seat] = e;
    }

    private void checkLost() {
        if (state != State.PLAYING || people() == 0) {
            return;
        }
        if (standing() == 0 && !nobodyIsIn()) {
            state = State.LOST;
            LOG.info("Lost in wave " + waves.wave() + " after " + kills + " enemies");
        }
    }

    private boolean nobodyIsIn() {
        for (int seat = 0; seat < MOST; seat++) {
            if (isIn(seat)) {
                return false;
            }
        }
        return true;
    }

    // ---- The game's own step ----

    /** Once a frame, after the events of the frame. */
    void update(float delta) {
        handleDeaths();
        updateCorpses(delta);
        if (state != State.PLAYING || people() == 0) {
            return;
        }
        seconds += delta;
        if (measured) {
            fill();
            return;
        }
        if (waves.update(delta, enemies.size, people(), this::spawn)) {
            waveBegins();
        }
        if (waves.over()) {
            state = State.WON;
            LOG.info("Won after " + Math.round(seconds) + " s and " + kills + " enemies");
            return;
        }
        if (!waves.on() || nobodyIsIn()) {   // between two waves nobody has to wait
            for (int seat = 0; seat < MOST; seat++) {
                if (waiting[seat]) {
                    enter(seat);
                }
            }
        }
        takePacks();
        refill(delta);
        checkLost();
    }

    private void fill() {
        for (int seat = 0; seat < MOST; seat++) {
            if (isIn(seat)) {
                Health h = world.get(heroes[seat], Health.class);
                h.invulnerableLeft = 10f;
                world.get(heroes[seat], Ammo.class).reserve = 150;
            }
        }
        int most = wanted > 0 ? wanted : people() <= 2 ? MEASURED : CoopWaves.MOST_ALIVE;
        for (int i = 0; enemies.size < most && i < 2; i++) {
            int n = enemies.size;
            spawn(n % 5 == 4 ? 2 : n % 5 == 2 ? 1 : 0, n % yard.gates.length, n % 4);
            Health h = world.get(enemies.peek(), Health.class);
            h.max = 1_000_000;
            h.current = h.max;
        }
    }

    private void waveBegins() {
        for (int seat = 0; seat < MOST; seat++) {
            if (waiting[seat]) {
                enter(seat);
            } else if (isIn(seat)) {   // also who could not be helped
                downs.standUp(heroes[seat], WAVE_HEALTH);
            }
        }
        LOG.info("Wave " + waves.wave() + " for " + people() + ": " + waves.left(0) + " enemies");
    }

    private void spawn(int kind, int gate, int slot) {
        Vector3 g = kind == CoopWaves.BOSS ? yard.boss : yard.gates[gate];
        yard.free(g.x + (slot - 1.5f) * 1.1f * (Math.abs(g.z) > 12f ? 1f : 0f),
                g.z + (slot - 1.5f) * 1.1f * (Math.abs(g.z) > 12f ? 0f : 1f), place);
        int e = prefabs.spawn(world, CoopWaves.KINDS[kind], place.x, 0f, place.z);
        world.get(e, Transform.class).setRotation(MathUtils.atan2(-place.x, -place.z) * MathUtils.radiansToDegrees, 0f,
                0f);
        enemies.add(e);
        most = Math.max(most, enemies.size);
        if (kind == CoopWaves.BOSS) {
            boss = e;
        }
        int near = nearest(place);
        if (near != World.NONE) {
            EnemyStates.alert(world, e, near);
        }
    }

    private int nearest(Vector3 from) {
        int found = World.NONE;
        float best = Float.MAX_VALUE;
        for (int seat = 0; seat < MOST; seat++) {
            if (stands(seat)) {
                float d = world.transforms().getWorldPosition(heroes[seat], at).dst2(from);
                if (d < best) {
                    best = d;
                    found = heroes[seat];
                }
            }
        }
        return found;
    }

    /** Dead enemies stop thinking, moving, firing and colliding, fall, and are removed later. */
    private void handleDeaths() {
        for (int i = 0; i < justDied.size; i++) {
            int e = justDied.get(i);
            if (!world.isAlive(e) || !enemies.removeValue(e)) {
                continue;
            }
            kills++;
            states.forget(e);
            for (Class<?> type : new Class<?>[] {Brain.class, Senses.class, Swarm.class, Weapon.class, Hurtbox.class,
                Collider.class, Mover.class}) {
                world.remove(e, type);
            }
            Intent in = world.get(e, Intent.class);
            in.moveX = 0f;
            in.moveZ = 0f;
            in.firing = false;
            world.get(e, CharacterMotor.class).takesKnockback = false;
            dying.add(e);
            dyingLeft.add(CORPSE_SECONDS);
            world.transforms().getWorldPosition(e, at);
            float luck = random.nextFloat();
            if (e == boss) {
                boss = World.NONE;
                drop(Pack.HEALTH, at.x, at.z);
            } else if (luck < HEALTH_CHANCE) {
                drop(Pack.HEALTH, at.x, at.z);
            } else if (luck < HEALTH_CHANCE + AMMO_CHANCE) {
                drop(Pack.AMMO, at.x, at.z);
            }
        }
        justDied.clear();
    }

    private void updateCorpses(float delta) {
        for (int i = dying.size - 1; i >= 0; i--) {
            float left = dyingLeft.get(i) - delta;
            dyingLeft.set(i, left);
            if (left <= 0f) {
                world.destroy(dying.removeIndex(i));
                dyingLeft.removeIndex(i);
            }
        }
    }

    // ---- What lies on the floor ----

    private void drop(Pack kind, float x, float z) {
        if (packs.size >= MOST_PACKS) {
            world.destroy(packs.removeIndex(0));
            packKinds.removeIndex(0);
        }
        yard.free(x, z, place);
        packs.add(prefabs.spawn(world, kind.prefab, place.x, kind == Pack.HEALTH ? 0.25f : 0f, place.z));
        packKinds.add(kind);
    }

    Pack packKind(int index) {
        return packKinds.get(index);
    }

    /** Whether somebody has a use for a pack. */
    boolean wants(int seat, Pack kind) {
        Health h = world.get(heroes[seat], Health.class);
        return kind == Pack.AMMO ? world.get(heroes[seat], Ammo.class).reserve < 300 : h.current < h.max;
    }

    private void takePacks() {
        for (int i = packs.size - 1; i >= 0; i--) {
            world.transforms().getWorldPosition(packs.get(i), place);
            for (int seat = 0; seat < MOST; seat++) {
                if (!stands(seat) || !wants(seat, packKinds.get(i))) {
                    continue;
                }
                world.transforms().getWorldPosition(heroes[seat], at);
                float dx = at.x - place.x;
                float dz = at.z - place.z;
                if (dx * dx + dz * dz > PACK_REACH * PACK_REACH) {
                    continue;
                }
                if (packKinds.get(i) == Pack.HEALTH) {
                    health.heal(heroes[seat], PACK_HEALTH);
                } else {
                    world.get(heroes[seat], Ammo.class).reserve += PACK_AMMO;
                }
                world.destroy(packs.removeIndex(i));
                packKinds.removeIndex(i);
                break;
            }
        }
    }

    /** Nobody is left without any rounds: a few come back by themselves. */
    private void refill(float delta) {
        for (int seat = 0; seat < MOST; seat++) {
            if (!stands(seat)) {
                continue;
            }
            Ammo ammo = world.get(heroes[seat], Ammo.class);
            dryFor[seat] = ammo.loaded + ammo.reserve == 0 ? dryFor[seat] + delta : 0f;
            if (dryFor[seat] > 2f) {
                ammo.reserve += 10;
                ammo.reload = true;
                dryFor[seat] = 0f;
            }
        }
    }
}
