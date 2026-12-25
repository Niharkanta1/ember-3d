package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.Queue;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.RoomEntered;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;

/**
 * The areas' fights (F3-092, as F3-041's room fights): when the player comes into an area that is not cleared, its
 * gates close and its enemies come, as many as its theme's budget at its depth allows (the safe place and the boss's
 * arena have none). They come from ground the player can be reached from, off the way between the gates and out of
 * the player's sight, and know where the player is. When the last is down, the gates open and the area is cleared
 * for good ({@code WorldState}, {@link RoomCleared}).
 *
 * <p>Enemies come one a frame: making 24 in one took 60 ms on the phone (F3-094).
 *
 * <p>An area's enemies are rolled from the seed and the area, so a valley's fights are the same every time.
 */
public final class AreaFights {

    /** Whether the player would see something at (x, y, z): the camera in the game, a distance in tests. */
    @FunctionalInterface
    public interface Sight {
        boolean sees(float x, float y, float z);
    }

    /** Candidate cells: every this many cells of the walking grid each way. */
    private static final int STRIDE = 2;
    /** Keep spawns this far inside the area's edge, metres. */
    private static final float INSIDE = 1.5f;
    /** A swarm's members stand around its place on a circle this wide, metres. */
    private static final float SWARM_RING = 1.3f;

    private final World world;
    private final EventBus events;
    private final ValleyWorld valley;
    private final EnemyData data;
    private final PrefabLibrary prefabs;
    private final NavGrid grid;
    private final FlowField ways;
    private final GateBarriers barriers;
    private final Sight sight;
    /** Enemies still to come, first in, first out. */
    private final Queue<Coming> coming = new Queue<>();
    private final IntArray members = new IntArray();
    private final FloatArray spots = new FloatArray();
    private final FloatArray high = new FloatArray();
    private final Vector3 at = new Vector3();
    private int player = World.NONE;
    private int fighting = -1;
    private boolean enabled = true;
    private int fights;

    public AreaFights(World world, EventBus events, ValleyWorld valley, EnemyData data, PrefabLibrary prefabs,
            NavGrid grid, EnemyRagdolls ragdolls, Sight sight) {
        this.world = world;
        this.events = events;
        this.valley = valley;
        this.data = data;
        this.prefabs = prefabs;
        this.grid = grid;
        this.sight = sight;
        ways = new FlowField(grid, new NavAgent());
        barriers = new GateBarriers(world, valley.ground()::heightAt, data.barrierHeight);
        events.on(RoomEntered.class, this::entered);
        ragdolls.setListener(this::died);
    }

    /** Whether entering an area brings its fight; off for the dev launcher's scripted walk (F3-091). */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setPlayer(int player) {
        this.player = player;
    }

    private void entered(RoomEntered e) {
        SectorLayout layout = valley.layout();
        if (!enabled || !valley.isHome(e.layout()) || fighting >= 0 || player == World.NONE
                || !world.isAlive(player)) {
            return;
        }
        int room = e.room();
        if (room == layout.safeRoom() || room == valley.bossRoom() || valley.state().isCleared(layout, room)) {
            return;
        }
        AreaPlan plan = valley.rule().plan(layout, room);
        int budget = data.budget(plan.theme().id(), layout.room(room).depth());
        if (budget <= 0 || start(plan, budget) == 0) {
            clear(room);
        }
    }

    /** Closes the gates and brings the area's enemies; returns how many came. */
    private int start(AreaPlan plan, int budget) {
        world.transforms().getWorldPosition(player, at);
        findSpots(plan, at.x, at.z);
        if (spots.size == 0) {
            return 0;
        }
        RandomXS128 roll = new RandomXS128(valley.seed() * 31L + plan.room() * 1_000_003L);
        int made = 0;
        int guard = 0;
        while (budget > 0 && alive() < data.maxAlive() && guard++ < 64) {
            String id = data.pick(plan.theme().id(), roll.nextFloat());
            EnemyKind kind = id == null ? null : data.kind(id);
            if (kind == null || kind.cost() > budget) {
                if (budget < cheapest()) {
                    break;
                }
                continue;
            }
            int count = kind.swarmMin() + roll.nextInt(kind.swarmMax() - kind.swarmMin() + 1);
            count = Math.min(count, budget / kind.cost());
            FloatArray from = kind.lob() != null && high.size > 0 ? high : spots;
            int spot = roll.nextInt(from.size / 3);
            float x = from.get(spot * 3);
            float z = from.get(spot * 3 + 2);
            for (int i = 0; i < count && alive() < data.maxAlive(); i++) {
                float angle = i * MathUtils.PI2 / Math.max(1, count);
                float sx = count == 1 ? x : x + SWARM_RING * MathUtils.cos(angle);
                float sz = count == 1 ? z : z + SWARM_RING * MathUtils.sin(angle);
                if (count > 1 && !grid.isWalkable(grid.cellX(sx), grid.cellZ(sz))) {
                    sx = x;
                    sz = z;
                }
                bring(kind, sx, sz, plan.room());
                made++;
            }
            budget -= count * kind.cost();
        }
        if (made > 0) {
            fighting = plan.room();
            fights++;
            barriers.close(plan);
        }
        return made;
    }

    private int cheapest() {
        int least = Integer.MAX_VALUE;
        for (String id : EnemyData.KINDS) {
            EnemyKind k = data.kind(id);
            if (k != null) {
                least = Math.min(least, k.cost());
            }
        }
        return least;
    }

    /**
     * Brings one enemy of {@code kind} to (x, z) on the ground, knowing where the player is; it counts for the fight
     * of {@code area} (-1 for none, as the boss's helpers). It comes in one of the next {@linkplain #update() updates},
     * after those asked for before it, and counts as {@linkplain #alive() alive} from now on.
     */
    public void bring(EnemyKind kind, float x, float z, int area) {
        coming.addLast(new Coming(kind, x, z, area));
    }

    /** As {@link #bring}, at once; outside the world's systems. Returns the entity. */
    int spawn(EnemyKind kind, float x, float z, int area) {
        float y = valley.ground().heightAt(x, z);
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        if (grid.inside(cx, cz)) {
            y = Math.max(y, grid.height(cx, cz));
        }
        int e = prefabs.spawn(world, kind.prefab(), x, y + 0.05f, z);
        Enemy en = world.get(e, Enemy.class);
        en.area = area;
        alert(e);
        members.add(e);
        return e;
    }

    /** A new enemy was sent for the player: it remembers the player as seen where the player stands now. */
    private void alert(int e) {
        Senses s = world.get(e, Senses.class);
        if (s == null || player == World.NONE || !world.isAlive(player)) {
            return;
        }
        world.transforms().getWorldPosition(player, at);
        s.target = player;
        s.lastX = at.x;
        s.lastZ = at.z;
        s.sinceSeen = 0f;
        s.aware = true;
    }

    /**
     * The ground of the area where enemies may come: walkable, reachable from the player, at least
     * {@code spawn.fromPlayer} from it, off the way between the gates and the middle and out of sight; the rules are
     * let go in that order from the last when no ground keeps them all.
     */
    private void findSpots(AreaPlan plan, float px, float pz) {
        ways.setGoal(px, pz);
        ways.update();
        float playerY = at.y;
        for (int rules = 3; rules >= 0; rules--) {
            spots.clear();
            high.clear();
            float minX = plan.minX() + INSIDE;
            float minZ = plan.minZ() + INSIDE;
            float maxX = plan.minX() + (plan.samplesX() - 1) * GroundRule.SAMPLE_SPACING - INSIDE;
            float maxZ = plan.minZ() + (plan.samplesZ() - 1) * GroundRule.SAMPLE_SPACING - INSIDE;
            for (int cz = grid.cellZ(minZ); cz <= grid.cellZ(maxZ); cz += STRIDE) {
                for (int cx = grid.cellX(minX); cx <= grid.cellX(maxX); cx += STRIDE) {
                    if (!grid.inside(cx, cz) || !grid.isWalkable(cx, cz)) {
                        continue;
                    }
                    float x = grid.centerX(cx);
                    float z = grid.centerZ(cz);
                    float y = grid.height(cx, cz);
                    float dx = x - px;
                    float dz = z - pz;
                    if (dx * dx + dz * dz < data.fromPlayer * data.fromPlayer || !ways.reachable(x, z)) {
                        continue;
                    }
                    if (rules >= 2 && offPath(plan, x, z) < data.offPath) {
                        continue;
                    }
                    if (rules >= 3 && sight.sees(x, y + 1f, z)) {
                        continue;
                    }
                    spots.add(x, y, z);
                    if (y >= playerY + 1.2f) {
                        high.add(x, y, z);
                    }
                }
            }
            if (spots.size > 0) {
                return;
            }
        }
    }

    /** The distance from (x, z) to the nearest of the lines from each gate to the area's middle, metres. */
    static float offPath(AreaPlan plan, float x, float z) {
        float hx = plan.hubXMm() / 1000f;
        float hz = plan.hubZMm() / 1000f;
        float least = Float.MAX_VALUE;
        for (AreaPlan.Gate g : plan.gates()) {
            float gx = g.xMm() / 1000f;
            float gz = g.zMm() / 1000f;
            float vx = hx - gx;
            float vz = hz - gz;
            float len2 = vx * vx + vz * vz;
            float t = len2 < 1e-6f ? 0f : MathUtils.clamp(((x - gx) * vx + (z - gz) * vz) / len2, 0f, 1f);
            float dx = gx + vx * t - x;
            float dz = gz + vz * t - z;
            least = Math.min(least, (float) Math.sqrt(dx * dx + dz * dz));
        }
        return least;
    }

    private void died(int enemy) {
        members.removeValue(enemy);
    }

    /**
     * Each frame, outside the world's systems: brings the next enemy, forgets those that are gone (fell out of the
     * world) and ends a fight whose enemies are down.
     */
    public void update() {
        if (coming.notEmpty()) {
            Coming next = coming.removeFirst();
            spawn(next.kind, next.x, next.z, next.area);
        }
        for (int i = members.size - 1; i >= 0; i--) {
            int e = members.get(i);
            if (!world.isAlive(e) || !world.has(e, Senses.class)) {
                members.removeIndex(i);
            }
        }
        if (fighting >= 0 && alive(fighting) == 0) {
            int room = fighting;
            fighting = -1;
            barriers.open();
            clear(room);
        }
    }

    private int alive(int area) {
        int n = 0;
        for (int i = 0; i < members.size; i++) {
            Enemy en = world.get(members.get(i), Enemy.class);
            n += en != null && en.area == area ? 1 : 0;
        }
        for (Coming c : coming) {
            n += c.area == area ? 1 : 0;
        }
        return n;
    }

    private void clear(int room) {
        SectorLayout layout = valley.layout();
        valley.state().setCleared(layout, room);
        events.publish(new RoomCleared(layout, room));
    }

    /** The area being fought in, or -1. */
    public int fighting() {
        return fighting;
    }

    /** Enemies alive or about to come, the boss's helpers included. */
    public int alive() {
        return members.size + coming.size;
    }

    /** The enemies in the world; read only. */
    public IntArray members() {
        return members;
    }

    /** Fights begun. */
    public int fights() {
        return fights;
    }

    /** The gate barriers standing. */
    public int barriers() {
        return barriers.count();
    }

    /**
     * Gives up the fight under way (the player died): its enemies and the boss's helpers go, the gates open and the
     * area is fought again from the start when the player comes back.
     */
    public void abandon() {
        for (int i = 0; i < members.size; i++) {
            if (world.isAlive(members.get(i))) {
                world.destroy(members.get(i));
            }
        }
        members.clear();
        coming.clear();
        barriers.open();
        fighting = -1;
    }

    /** An enemy still to come. */
    private record Coming(EnemyKind kind, float x, float z, int area) {
    }
}
