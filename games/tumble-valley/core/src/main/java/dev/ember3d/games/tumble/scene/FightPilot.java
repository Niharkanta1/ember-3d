package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.enemy.AreaFights;
import dev.ember3d.games.tumble.enemy.EnemyData;
import dev.ember3d.games.tumble.enemy.ValleyEnemies;
import dev.ember3d.games.tumble.weapon.Arsenal;
import dev.ember3d.games.tumble.weapon.TumbleWeapons;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.SectorLayout;
import java.util.Locale;

/**
 * F3-094's fights: in three areas of different themes in turn (or round and round for the run's minutes), the
 * salvager, who takes no damage, stands at the area's middle while the enemy limit comes at once from 8 to 13 m around
 * of the theme's mix, and shoots the nearest with every weapon in turn, three seconds each, so there are pellets,
 * grenades, rail shots, broken props, exploding barrels and ragdolls. A fight ends when all are down or after 40 s.
 * The time to reach an area and make it does not count.
 */
final class FightPilot implements RunPilot {

    /** Areas fought in. */
    private static final int AREAS = 3;
    /** Seconds the salvager is held in a new area before the fight: it is made around them meanwhile. */
    private static final float REACH_SECONDS = 3f;
    private static final float FIGHT_SECONDS = 40f;
    private static final float WEAPON_SECONDS = 3f;
    private static final float NEAREST = 8f;
    private static final float FARTHEST = 13f;
    /** Tries at a free spot for each enemy. */
    private static final int TRIES = 12;

    private final World world;
    private final ValleyWorld valley;
    private final AreaFights fights;
    private final EnemyData data;
    private final Arsenal arsenal;
    private final int player;
    private final float seconds;
    private final IntArray areas = new IntArray();
    private final RandomXS128 random;
    private final Vector3 at = new Vector3();
    private final Vector3 gun = new Vector3();
    private final Vector3 aim = new Vector3();
    private int area = -1;
    private boolean fighting;
    private float clock;
    private float weaponClock;
    private float elapsed;
    private int fought;
    private int spawned;
    private boolean done;

    /** @param minutes how long the fights go on, round the areas; 0 for once through them */
    FightPilot(World world, ValleyWorld valley, ValleyEnemies enemies, Arsenal arsenal, int player, float minutes) {
        this.world = world;
        this.valley = valley;
        this.fights = enemies.fights();
        this.data = enemies.data();
        this.arsenal = arsenal;
        this.player = player;
        this.seconds = minutes * 60f;
        random = new RandomXS128(valley.seed());
        fights.setEnabled(false);   // no area's own fight and gates: the run brings its enemies itself
        pickAreas();
        for (String id : TumbleWeapons.ORDER) {
            arsenal.give(id);
        }
        next();
    }

    /** The areas with most enemies first, one of each theme while there are, neither the safe one nor the boss's. */
    private void pickAreas() {
        SectorLayout layout = valley.layout();
        IntArray order = new IntArray();
        for (int r = 0; r < layout.roomCount(); r++) {
            if (r != layout.safeRoom() && r != valley.bossRoom()) {
                order.add(r);
            }
        }
        for (int i = 0; i < order.size; i++) {   // deepest first: the biggest budgets
            for (int j = i + 1; j < order.size; j++) {
                if (layout.room(order.get(j)).depth() > layout.room(order.get(i)).depth()) {
                    order.swap(i, j);
                }
            }
        }
        for (int pass = 0; pass < 2 && areas.size < AREAS; pass++) {
            for (int i = 0; i < order.size && areas.size < AREAS; i++) {
                int r = order.get(i);
                if (!areas.contains(r) && (pass == 1 || !themeTaken(theme(r)))) {
                    areas.add(r);
                }
            }
        }
    }

    private boolean themeTaken(String theme) {
        for (int i = 0; i < areas.size; i++) {
            if (theme(areas.get(i)).equals(theme)) {
                return true;
            }
        }
        return false;
    }

    private String theme(int room) {
        return valley.rule().plan(valley.layout(), room).theme().id();
    }

    private void next() {
        area = areas.get(fought % areas.size);
        fighting = false;
        clock = 0f;
        RunMoves.hub(valley, area, at);
    }

    @Override
    public boolean update(float delta) {
        if (done) {
            return false;
        }
        RunMoves.invulnerable(world, player);
        clock += delta;
        if (!fighting) {
            RunMoves.hold(world, player, at);
            if (clock >= REACH_SECONDS && !Float.isNaN(valley.ground().heightAt(at.x, at.z))) {
                begin();
            }
            return false;
        }
        elapsed += delta;
        shoot(delta);
        if (fights.alive() == 0 || clock >= FIGHT_SECONDS) {
            fights.abandon();   // what is left goes
            fought++;
            if (fought >= areas.size && elapsed >= seconds) {
                done = true;
                RunMoves.LOG.info(outcome());
                return true;
            }
            next();
        }
        return false;
    }

    /** The enemy limit at once, around the salvager. */
    private void begin() {
        fighting = true;
        clock = 0f;
        weaponClock = 0f;
        AreaPlan plan = valley.rule().plan(valley.layout(), area);
        String theme = plan.theme().id();
        int want = data.maxAlive() - fights.alive();
        for (int n = 0; n < want; n++) {
            String kind = data.pick(theme, random.nextFloat());
            if (kind == null) {
                continue;
            }
            for (int t = 0; t < TRIES; t++) {
                float angle = random.nextFloat() * MathUtils.PI2;
                float r = NEAREST + random.nextFloat() * (FARTHEST - NEAREST);
                float x = at.x + MathUtils.cos(angle) * r;
                float z = at.z + MathUtils.sin(angle) * r;
                float y = valley.ground().heightAt(x, z);
                if (!Float.isNaN(y) && Math.abs(y - at.y) < 3f) {
                    fights.bring(data.kind(kind), x, z, -1);
                    spawned++;
                    break;
                }
            }
        }
    }

    /** Every weapon in turn at the nearest enemy, filled up each turn. */
    private void shoot(float delta) {
        weaponClock += delta;
        if (weaponClock >= WEAPON_SECONDS) {
            weaponClock = 0f;
            arsenal.next();
            arsenal.give(arsenal.held().id());   // full again
        }
        int target = RunMoves.nearest(world, fights.members(), world.transforms().getWorldPosition(player, gun));
        if (target == World.NONE) {
            return;
        }
        gun.y += RunMoves.GUN_HEIGHT;
        world.transforms().getWorldPosition(target, aim);
        aim.y += RunMoves.MIDDLE;
        arsenal.fire(player, gun, aim);
    }

    @Override
    public boolean measuring() {
        return fighting && !done;
    }

    @Override
    public String outcome() {
        return String.format(Locale.ROOT, "%d fights in areas %s, %d enemies brought, %d left, %d grenades thrown",
                fought, areas, spawned, fights.alive(), arsenal.thrown());
    }
}
