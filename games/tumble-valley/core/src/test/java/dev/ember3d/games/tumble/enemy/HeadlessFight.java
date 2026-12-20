package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.boss.ForemanData;
import dev.ember3d.games.tumble.boss.ForemanFight;
import dev.ember3d.games.tumble.player.ValleyPlayer;
import dev.ember3d.games.tumble.weapon.ValleyCombat;
import dev.ember3d.games.tumble.world.HeadlessValley;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.FallOutSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;
import dev.ember3d.save.WorldFlags;

/**
 * A valley with the game's fighting systems, in the playing scene's order, and the player at the safe place, without a
 * window (F3-092's tests): the combat, the enemies and the boss, characters, physics and explosions. The player sees
 * what is within {@link #SIGHT} metres. Steps are 1/60 s.
 */
public final class HeadlessFight implements AutoCloseable {

    public static final float STEP = 1f / 60f;
    /** What the player "sees" in the tests, metres. */
    public static final float SIGHT = 12f;

    public final HeadlessValley h;
    public final ValleyWorld valley;
    public final ValleyCombat combat;
    public final ValleyEnemies enemies;
    public final ForemanFight boss;
    public final int player;
    private final Vector3 at = new Vector3();
    private final Vector3 gun = new Vector3();
    private final Vector3 aim = new Vector3();

    public HeadlessFight(long seed) throws Exception {
        this(new HeadlessValley(), seed, null, null);
    }

    /**
     * The fight in the valley of {@code seed} with the game's flags (null for new ones) and the items {@code loot}
     * places on detours and drops from broken props; with no loot, the earlier tests' valley, where every loot table
     * gives a supply box.
     */
    public HeadlessFight(HeadlessValley h, long seed, WorldFlags flags, LootRoller loot) throws Exception {
        this.h = h;
        valley = loot == null ? h.valley(seed) : h.valley(seed, flags != null ? flags : new WorldFlags(h.events), loot);
        combat = new ValleyCombat(h.world, h.events, h.time, h.assets, h.prefabs, h.physics, null, null,
                loot != null ? loot : (table, s) -> "prefab.supply");
        int[] who = {World.NONE};
        enemies = new ValleyEnemies(h.world, h.events, h.physics, h.prefabs, EnemyData.read(h.assets), valley,
                combat.health(), (x, y, z) -> who[0] != World.NONE
                        && h.world.get(who[0], Transform.class).position.dst(x, y, z) < SIGHT);
        boss = new ForemanFight(h.world, h.events, valley,
                ForemanData.read(h.assets.get("boss.foreman", JsonValue.class)), enemies.data(), h.prefabs,
                combat.explosions(), enemies.fights());
        h.world.addSystem(boss.system());
        PhysicsCharacters characters = new PhysicsCharacters(h.physics);
        h.world.addSystem(new CharacterControllerSystem(h.world, h.events, characters));
        h.addPhysics();
        h.world.addSystem(combat.explosions());
        h.world.addSystem(new FallOutSystem(h.world, combat.health(), characters, null));
        valley.start(at);
        valley.prime(at.x, at.z);
        valley.start(at);
        player = ValleyPlayer.spawn(h.world, h.prefabs, at.x, at.y, at.z);
        who[0] = player;
        enemies.setPlayer(player);
        boss.setPlayer(player);
        enemies.prime(at.x, at.z);
        step();
    }

    /** One frame: the valley and the fights, then a fixed step. */
    public void step() {
        Vector3 p = h.world.get(player, Transform.class).position;
        valley.update(p.x, p.z);
        enemies.update(p.x, p.z);
        boss.update(STEP);
        h.step();
    }

    public void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds / STEP); i++) {
            step();
        }
    }

    /** A point of the safe place's map (metres from its footprint's corner, above its floor) in the world. */
    public Vector3 start(float x, float y, float z) {
        return place(valley.layout().safeRoom(), x, y, z);
    }

    /** A point of an area's place's map in the world. */
    public Vector3 place(int room, float x, float y, float z) {
        AreaPlan plan = valley.rule().plan(valley.layout(), room);
        return plan.place().toWorld(x, y, z, new Vector3());
    }

    /** Puts the player at (x, y, z), feet there. */
    public void putPlayer(Vector3 p) {
        h.world.get(player, Transform.class).teleport(p.x, p.y, p.z);
    }

    /** Brings an enemy of {@code kind} to a point, belonging to no area's fight. */
    public int spawn(String kind, Vector3 p) {
        int e = enemies.fights().spawn(enemies.data().kind(kind), p.x, p.z, -1);
        h.world.get(e, Transform.class).teleport(p.x, p.y + 0.05f, p.z);
        return e;
    }

    /** A static box of the given size standing on (x, y, z). */
    public int block(Vector3 foot, float sx, float sy, float sz) {
        int e = h.world.create();
        Transform t = h.world.add(e, new Transform());
        t.position.set(foot.x, foot.y + sy / 2f, foot.z);
        t.scale.set(sx, sy, sz);
        h.world.add(e, new Model("model.box"));
        h.world.add(e, new RigidBody());
        return e;
    }

    /** The player fires at (x, y, z) this frame (held: once its weapon is ready). */
    public void fireAt(float x, float y, float z) {
        Vector3 p = h.world.get(player, Transform.class).position;
        gun.set(p.x, p.y + 1.2f, p.z);
        aim.set(x, y, z);
        if (gun.dst2(aim) > 0.01f) {
            combat.weapons().fireAt(player, gun, aim);
        }
    }

    /** The player fires at an entity's middle, {@code up} metres above its feet. */
    public void fireAt(int target, float up) {
        Vector3 p = h.world.get(target, Transform.class).position;
        fireAt(p.x, p.y + up, p.z);
    }

    public Health health(int e) {
        return h.world.isAlive(e) ? h.world.get(e, Health.class) : null;
    }

    public Vector3 position(int e) {
        return h.world.get(e, Transform.class).position;
    }

    @Override
    public void close() {
        valley.dispose();
        h.close();
    }
}
