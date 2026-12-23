package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Orders;
import dev.ember3d.kit.selection.Selectable;
import java.util.Objects;

/**
 * Makes every {@link UnitFighter} fight (F3-147), in fixed steps: the orders {@code attack} and {@code attack-move}, and
 * by their mood those without an order. Add it after {@link Orders} and before {@link GroupMoveSystem}, which walks for
 * it. Targets are whatever has {@code Health}, another {@code Team} that is not neutral, and is seen by the team's
 * {@link FogOfWar}, if it has one.
 */
@PublicApi
public final class UnitFightSystem extends EntitySystem {

    /** Each unit looks round once in so many steps. */
    static final int LOOK_EVERY = 15;
    private static final float BUCKET = 8f;

    private final EventBus events;
    private final Orders orders;
    private final GroupMoveSystem moving;
    private final HealthSystem health;
    private final DamageTable table;
    private final Family targets;
    private FogSystem fogs;
    private final Array<Hit> flying = new Array<>();
    private final Array<Hit> spare = new Array<>();
    private final IntIntMap crowd = new IntIntMap();
    private final Vector3 at = new Vector3();
    private final int across;
    private final int down;
    private final int[] head;
    private int[] next = new int[64];
    private int[] entity = new int[64];
    private int[] team = new int[64];
    private float[] x = new float[64];
    private float[] z = new float[64];
    private int count;
    private int step;
    private float delta;

    private static final class Hit {
        EntityRef target;
        int from;
        int damage;
        float left;
    }

    public UnitFightSystem(World world, EventBus events, Orders orders, GroupMoveSystem moving, HealthSystem health,
            DamageTable table) {
        super(Phase.FIXED, world.family(UnitFighter.class, Transform.class));
        this.events = Objects.requireNonNull(events, "events");
        this.orders = Objects.requireNonNull(orders, "orders");
        this.moving = Objects.requireNonNull(moving, "moving");
        this.health = Objects.requireNonNull(health, "health");
        this.table = Objects.requireNonNull(table, "table");
        targets = world.family(Health.class, Transform.class, Selectable.class);
        across = (int) (moving.grid().width() * moving.grid().cellSize() / BUCKET) + 1;
        down = (int) (moving.grid().depth() * moving.grid().cellSize() / BUCKET) + 1;
        head = new int[across * down];
        events.on(Damaged.class, this::hurt);
    }

    /** Teams that have a fog here fight only what it shows them. */
    public UnitFightSystem setFog(FogSystem fogs) {
        this.fogs = fogs;
        return this;
    }

    /** Whether a unit could hurt that target at all. */
    public boolean canHurt(int unit, int target) {
        UnitFighter f = world().get(unit, UnitFighter.class);
        return f != null && table.damage(f.weapon, armour(target), f.damage) > 0;
    }

    @Override
    protected void begin() {
        step++;
        gather();
    }

    @Override
    protected void process(int e, float seconds) {
        delta = seconds;
        UnitFighter f = world().get(e, UnitFighter.class);
        Health own = world().get(e, Health.class);
        if (own != null && own.dead) {
            return;
        }
        f.cooldown = Math.max(0f, f.cooldown - seconds);
        Transform t = world().get(e, Transform.class);
        float ex = t.position.x;
        float ez = t.position.z;
        int side = teamOf(e);
        boolean walks = world().has(e, Unit.class);
        OrderQueue q = world().get(e, OrderQueue.class);
        Order now = q == null ? null : q.now();
        if (q != null && q.serial() != f.serial) {
            f.serial = q.serial();
            f.hasPost = false;
            f.returning = false;
            if (f.strikeLeft < 0f || now != null) {
                forget(e, f);
            }
            if (now != null && now.is(Order.ATTACK) && now.target() != null) {
                f.lastX = now.x();
                f.lastZ = now.z();
            }
        }
        if (f.strikeLeft >= 0f) {   // a strike begun is carried through
            strike(e, f, ex, ez, side);
            return;
        }
        boolean ordered = now != null && now.is(Order.ATTACK) && now.target() != null;
        boolean stays = !walks || now != null && now.is(Order.HOLD) || now == null && f.mood == Mood.HOLD;
        if (ordered) {
            f.target = now.target();
        } else if (now != null && !now.is(Order.ATTACK_MOVE) && !now.is(Order.PATROL) && !now.is(Order.HOLD)) {
            return;   // walking or working: no time for it
        }
        if (now == null && !f.hasPost && !f.engaged) {
            f.hasPost = true;
            f.postX = ex;
            f.postZ = ez;
        }
        int target = f.target == null ? World.NONE : f.target.entity(world());
        if (!ordered && target != World.NONE && !fits(e, f, target, side, stays, ex, ez)) {
            target = World.NONE;
        }
        if (target == World.NONE || !ordered && (step + e) % LOOK_EVERY == 0 && (f.chased > 1.5f || !stays)) {
            if (target == World.NONE && !ordered && (f.engaged || (step + e) % LOOK_EVERY == 0)
                    || target != World.NONE && f.chased > 1.5f) {
                int other = look(e, f, side, stays, ex, ez, f.chased > 1.5f ? target : World.NONE);
                target = other != World.NONE ? other : target;
                f.chased = 0f;
            }
        }
        if (target == World.NONE) {
            idle(e, f, walks, now, ex, ez);
            return;
        }
        if (f.target == null || f.target.entity(world()) != target) {
            f.target = world().ref(target);
        }
        fight(e, f, target, side, walks && !stays, ordered, ex, ez);
    }

    /** Nobody to fight: on with the order, or back to its place. */
    private void idle(int e, UnitFighter f, boolean walks, Order now, float ex, float ez) {
        boolean was = f.engaged;
        f.target = null;
        f.engaged = false;
        if (!walks) {
            return;
        }
        if (was) {
            moving.release(e);
            if (now == null && f.hasPost && f.mood == Mood.DEFENSIVE) {
                f.returning = true;
            } else if (now == null) {
                f.postX = ex;
                f.postZ = ez;
            }
        }
        if (f.returning) {
            moving.walk(e, f.postX, f.postZ, 0.3f);
            if (moving.arrived(e) || moving.failed(e)) {
                f.returning = false;
                moving.release(e);
            }
        }
    }

    private void fight(int e, UnitFighter f, int target, int side, boolean goes, boolean ordered, float ex,
            float ez) {
        world().transforms().getWorldPosition(target, at);
        float tx = at.x;
        float tz = at.z;
        if (ordered && !sees(side, target, tx, tz)) {   // lost in the fog: to where it was last
            if (!goes) {
                return;
            }
            f.engaged = true;
            moving.walk(e, f.lastX, f.lastZ, 1f);
            if (moving.arrived(e) || moving.failed(e)) {
                forget(e, f);
                orders.failed(e);
            }
            return;
        }
        f.lastX = tx;
        f.lastZ = tz;
        float gap = gap(e, ex, ez, target, tx, tz);
        boolean walks = world().has(e, Unit.class);
        if (gap <= f.range + (f.engaged ? 0.15f : 0f)) {
            f.engaged = true;
            f.chased = 0f;
            if (walks) {
                moving.stand(e, tx, tz);
            }
            if (f.cooldown <= 0f && (!walks || moving.turnLeft(e) < 30f)) {
                f.cooldown = f.every;
                f.strikeLeft = f.strikeAfter;
                f.strikes++;
                events.publish(new UnitStrikes(e, target));
            }
        } else if (goes) {
            f.engaged = true;
            f.returning = false;
            f.chased += delta;
            // the edge of a building may be nearer than its circle, so it goes as near as it gets
            moving.walk(e, tx, tz, Math.max(0.1f, f.range * 0.9f + radius(e) + radius(target)));
            if (moving.failed(e)) {
                if (ordered) {
                    forget(e, f);
                    orders.failed(e);
                } else {
                    f.chased = 9f;
                }
            }
        }
    }

    private void strike(int e, UnitFighter f, float ex, float ez, int side) {
        f.strikeLeft -= delta;
        if (f.strikeLeft > 0f) {
            return;
        }
        f.strikeLeft = -1f;
        int target = f.target == null ? World.NONE : f.target.entity(world());
        if (target == World.NONE) {
            return;
        }
        world().transforms().getWorldPosition(target, at);
        float gap = gap(e, ex, ez, target, at.x, at.z);
        if (gap > f.range + 1.5f) {
            return;   // it got away
        }
        Hit h = spare.isEmpty() ? new Hit() : spare.pop();
        h.target = f.target;
        h.from = e;
        h.damage = table.damage(f.weapon, armour(target), f.damage);
        h.left = f.shotSpeed > 0f ? Math.max(0.05f, gap / f.shotSpeed) : 0f;
        flying.add(h);
        if (f.shotSpeed > 0f) {
            events.publish(new ShotFlies(e, target, f.weapon, h.left));
        }
    }

    @Override
    protected void end() {
        int kept = 0;
        for (int i = 0; i < flying.size; i++) {
            Hit h = flying.get(i);
            h.left -= delta;
            if (h.left > 0f) {
                flying.set(kept++, h);
                continue;
            }
            int target = h.target.entity(world());
            if (target != World.NONE) {
                Health hp = world().get(target, Health.class);
                if (hp != null && !hp.dead) {
                    hp.invulnerableLeft = 0f;   // many strike one at once
                    health.damage(target, h.damage, world().isAlive(h.from) ? h.from : World.NONE, 0f, 0f, 0f);
                }
            }
            h.target = null;
            spare.add(h);
        }
        flying.truncate(kept);
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {   // whose target fell in this step has done what it was told
            int e = all.get(i);
            OrderQueue q = world().get(e, OrderQueue.class);
            if (q != null && q.is(Order.ATTACK) && q.now().target() != null && dead(q.now().target())) {
                forget(e, world().get(e, UnitFighter.class));
                orders.done(e);
            }
        }
    }

    private boolean dead(EntityRef ref) {
        int e = ref.entity(world());
        Health h = e == World.NONE ? null : world().get(e, Health.class);
        return e == World.NONE || h != null && h.dead;
    }

    /** Ends what it does; its order or its group goes on. */
    private void forget(int e, UnitFighter f) {
        if (f.engaged || f.returning) {
            moving.release(e);
        }
        f.engaged = false;
        f.returning = false;
        f.target = null;
        f.strikeLeft = -1f;
        f.chased = 0f;
    }

    /** Whoever is hurt by one it did not see, and has nothing better to do, goes for them. */
    private void hurt(Damaged d) {
        if (d.source() == World.NONE || !world().isAlive(d.target()) || !world().isAlive(d.source())) {
            return;
        }
        UnitFighter f = world().get(d.target(), UnitFighter.class);
        if (f == null || f.target != null || f.mood == Mood.HOLD || !world().has(d.target(), Unit.class)) {
            return;
        }
        OrderQueue q = world().get(d.target(), OrderQueue.class);
        Order now = q == null ? null : q.now();
        if ((now == null || now.is(Order.ATTACK_MOVE) || now.is(Order.PATROL)) && canHurt(d.target(), d.source())) {
            f.target = world().ref(d.source());
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Targets
    // ------------------------------------------------------------------------------------------------

    private void gather() {
        IntArray all = targets.entities();
        if (all.size > next.length) {
            int size = Math.max(all.size, next.length * 2);
            next = new int[size];
            entity = new int[size];
            team = new int[size];
            x = new float[size];
            z = new float[size];
        }
        java.util.Arrays.fill(head, -1);
        count = 0;
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            int side = teamOf(e);
            if (side == Orders.NEUTRAL || world().get(e, Health.class).dead) {
                continue;
            }
            world().transforms().getWorldPosition(e, at);
            entity[count] = e;
            team[count] = side;
            x[count] = at.x;
            z[count] = at.z;
            int b = cell(at.z, moving.grid().originZ(), down) * across + cell(at.x, moving.grid().originX(), across);
            next[count] = head[b];
            head[b] = count++;
        }
        if (step % LOOK_EVERY == 0) {
            crowd.clear();
            IntArray fighters = family().entities();
            for (int i = 0; i < fighters.size; i++) {
                UnitFighter f = world().get(fighters.get(i), UnitFighter.class);
                int t = f.target == null ? World.NONE : f.target.entity(world());
                if (t != World.NONE) {
                    crowd.getAndIncrement(t, 0, 1);
                }
            }
        }
    }

    private static int cell(float v, float origin, int cells) {
        return MathUtils.clamp((int) ((v - origin) / BUCKET), 0, cells - 1);
    }

    /** The best enemy in sight: near, dangerous, weak, and not yet attacked by many. */
    private int look(int e, UnitFighter f, int side, boolean stays, float ex, float ez, int but) {
        float far = stays ? f.range + 4f : Math.max(f.look, f.range);
        int x0 = cell(ex - far - 4f, moving.grid().originX(), across);
        int x1 = cell(ex + far + 4f, moving.grid().originX(), across);
        int z0 = cell(ez - far - 4f, moving.grid().originZ(), down);
        int z1 = cell(ez + far + 4f, moving.grid().originZ(), down);
        int best = World.NONE;
        float least = Float.MAX_VALUE;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                for (int i = head[cz * across + cx]; i >= 0; i = next[i]) {
                    int o = entity[i];
                    if (team[i] == side || o == but) {
                        continue;
                    }
                    float gap = gap(e, ex, ez, o, x[i], z[i]);
                    if (gap > (stays ? f.range : far) || !world().isAlive(o)) {
                        continue;
                    }
                    if (f.mood == Mood.DEFENSIVE && f.hasPost && !stays
                            && dst(x[i], z[i], f.postX, f.postZ) > f.chase + f.range) {
                        continue;
                    }
                    if (!canHurt(e, o) || !sees(side, o, x[i], z[i])) {
                        continue;
                    }
                    Health h = world().get(o, Health.class);
                    float left = h.current < 0 || h.max <= 0 ? 1f : h.current / (float) h.max;
                    UnitFighter danger = world().get(o, UnitFighter.class);
                    float score = gap + left * 2f + (danger == null ? 6f : 0f);
                    if (f.range < 2f) {
                        score += Math.max(0, crowd.get(o, 0) - 3) * 1.2f;   // no room for many swords round one
                    }
                    if (score < least || score == least && o < best) {
                        least = score;
                        best = o;
                    }
                }
            }
        }
        return best;
    }

    /** Whether it goes on with the target it has. */
    private boolean fits(int e, UnitFighter f, int target, int side, boolean stays, float ex, float ez) {
        Health h = world().get(target, Health.class);
        if (h == null || h.dead || !world().has(target, Transform.class)) {
            return false;
        }
        world().transforms().getWorldPosition(target, at);
        if (!sees(side, target, at.x, at.z)) {
            return false;
        }
        float gap = gap(e, ex, ez, target, at.x, at.z);
        if (stays) {
            return gap <= f.range + 0.15f;
        }
        if (f.mood == Mood.DEFENSIVE && f.hasPost && dst(ex, ez, f.postX, f.postZ) > f.chase) {
            return false;
        }
        return gap <= f.look * 1.6f + f.range;
    }

    private boolean sees(int side, int target, float tx, float tz) {
        FogOfWar fog = fogs == null ? null : fogs.of(side);
        return fog == null || (world().has(target, Unit.class) ? fog.sees(tx, tz) : fog.knows(target));
    }

    private float gap(int e, float ex, float ez, int target, float tx, float tz) {
        return dst(ex, ez, tx, tz) - radius(e) - radius(target);
    }

    private float radius(int e) {
        Unit u = world().get(e, Unit.class);
        if (u != null) {
            return u.radius;
        }
        Selectable s = world().get(e, Selectable.class);
        return s == null ? 0.4f : s.radius;
    }

    private String armour(int e) {
        Armour a = world().get(e, Armour.class);
        return a == null ? "none" : a.kind;
    }

    private int teamOf(int e) {
        Team t = world().get(e, Team.class);
        return t == null ? 0 : t.id;
    }

    private static float dst(float ax, float az, float bx, float bz) {
        float dx = ax - bx;
        float dz = az - bz;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }
}
