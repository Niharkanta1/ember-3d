package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.collision.Collision;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import java.util.Objects;

/**
 * Swarm steering at the fixed step (F3-030), after the brains and before the {@code CharacterSystem}. An active
 * {@link Swarm} whose {@link Senses} are aware of a target moves towards the target's current position along a
 * {@link FlowField} shared by every swarmer hunting that target, goes straight when closer than
 * {@link Swarm#directDistance} and in sight, stops within {@link Swarm#stopDistance} of a target it sees, and is
 * pushed away from other swarmers at its height within {@link Swarm#separation}. It writes the entity's {@link Intent}
 * move, and its face towards the target while seeing it; without a target, or when inactive, the move is zero.
 *
 * <p>Without a target it goes to the noise it {@link Senses#hears}, facing it, and forgets it when there (F3-085).
 *
 * <p>With a {@link GroundProbe} it minds heights (F3-085), for enemies moved by a {@code CharacterController}: it
 * steps off edges of at most {@link Swarm#maxDrop}, asks for a jump before edges of at most {@link Swarm#jumpHeight},
 * and goes straight at a target only over ground it can walk. On a grid with heights its ways go over the same edges
 * (F3-086), each kind of swarmer, by those two numbers, with fields of its own: have few kinds. On one without, block
 * the cells where an edge is higher than that. Fields then follow their targets and the grid every half second only,
 * and are made over several steps, as a world with heights has a larger grid: a new target's way takes a moment.
 * {@link #spreadFields()} does the same for a large flat grid (F3-177).
 *
 * <p>One that stands on a closed cell, pushed there or knocked back, goes to the nearest open one with a way.
 */
@PublicApi
public final class SwarmSystem extends EntitySystem {

    /** Swarmers with more than this between their heights do not push each other, metres. */
    private static final float SAME_HEIGHT = 1f;
    /** Feet higher than this above the ground are in the air, metres. */
    private static final float AIRBORNE = 0.3f;
    /** A rise of up to this is a step, which a character walks up without a jump, metres. */
    private static final float STEP = 0.35f;
    /** How far ahead edges are looked for, metres: it can still stop. */
    private static final float LOOK_AHEAD = 0.75f;
    /** A high edge this close beside it is kept off, metres, and how strongly, as a part of its speed. */
    private static final float BESIDE = 0.4f;
    private static final float KEEP_OFF = 0.5f;
    /** This close to a noise it has been there, metres. */
    private static final float ARRIVED = 1.5f;
    /** A field to a noise serves other noises this close to its goal, metres, so that running fire rebuilds few. */
    private static final float SAME_PLACE = 2f;
    /** With heights, a field is made anew once in so many steps at most: half a second. */
    private static final int REBUILD_STEPS = 30;
    /** With heights, cells gone over in a step, for all fields together. */
    static final int CELLS_PER_STEP = 1024;
    /** The same on a flat grid, whose cells all lie open, so more of them are gone over. */
    static final int FLAT_CELLS_PER_STEP = 512;
    /** With heights, a field nobody asked for in so many steps is left as it is. */
    private static final int IDLE_STEPS = 60;
    /** Fields to noises kept for one kind of swarmer. */
    private static final int PLACES = 4;
    /** Edges may be a little higher than the numbers say: the ground is looked at in strides, metres. */
    private static final float EDGE_SLACK = 0.1f;
    /** How many cells around a blocked cell a swarmer looks for a way back onto the grid. */
    private static final int BACK_SEARCH = 3;
    /** Steps a swarmer goes on before it looks again, as it looks at the ground towards many cells. */
    private static final int BACK_STEPS = 8;

    private static final Log LOG = Log.get("ai");

    private final SenseQueries queries;
    private final NavGrid grid;
    private final GroundProbe ground;
    private final Ledges ledges;
    /** Swarmers looked at once for what moves them. */
    private final IntSet checked = new IntSet();
    private long steps;
    /** Fields are made over several steps, one at a time. */
    private boolean spread;
    /** The kinds of swarmers met so far; none on a plane. */
    private final Array<NavAgent> kinds = new Array<>();
    /** The ways to targets, one for each target and kind. */
    private final Array<Route> targets = new Array<>(false, 8);
    /** The ways to noises. */
    private final Array<Route> places = new Array<>(false, 8);
    /** The one being made; null for none. */
    private Route making;
    /** Every swarmer at the start of the step, and its x, y and z. */
    private final IntArray swarmers = new IntArray();
    private final FloatArray at = new FloatArray();
    private final Vector2 way = new Vector2();
    private final Vector3 here = new Vector3();
    private final Vector3 there = new Vector3();

    /** A field to a target or to where a noise was, for one kind of swarmer. */
    private static final class Route {
        final FlowField field;
        final NavAgent kind;
        int target = World.NONE;
        float x;
        float z;
        long used;
        /** The first step in which it may be made anew. */
        long due;
        /** Leads where it should; before, nobody may follow it. */
        boolean ready;

        Route(FlowField field, NavAgent kind) {
            this.field = field;
            this.kind = kind;
        }
    }

    /** Steering on the plane of {@code ember.collision}. */
    public SwarmSystem(World world, Collision collision, NavGrid grid) {
        this(world, new CollisionSenses(world, collision), grid, null);
    }

    /** @param ground the ground's heights; null on a flat plane */
    public SwarmSystem(World world, SenseQueries queries, NavGrid grid, GroundProbe ground) {
        super(Phase.FIXED, world.family(Swarm.class, Senses.class, Transform.class));
        this.queries = Objects.requireNonNull(queries, "queries");
        this.grid = Objects.requireNonNull(grid, "grid");
        this.ground = ground;
        ledges = ground == null ? null : new Ledges(ground);
        spread = ground != null;
    }

    /**
     * Makes the fields over several steps, as with a {@link GroundProbe}, for a large flat grid that changes often:
     * they follow their targets and the grid every half second only. Call it before the first step.
     */
    public SwarmSystem spreadFields() {
        spread = true;
        return this;
    }

    /** Fields kept, one for each kind of swarmer and target hunted so far and still alive. */
    public int fields() {
        return targets.size;
    }

    @Override
    protected void begin() {
        steps++;
        swarmers.clear();
        at.clear();
        IntArray family = family().entities();
        for (int i = 0; i < family.size; i++) {
            world().transforms().getWorldPosition(family.get(i), here);
            swarmers.add(family.get(i));
            at.add(here.x, here.y, here.z);
        }
        // drop the fields of dead targets, then follow the living ones
        for (int i = targets.size - 1; i >= 0; i--) {
            Route route = targets.get(i);
            if (!alive(route.target)) {
                targets.removeIndex(i);
                making = making == route ? null : making;
            } else if (!spread) {
                follow(route);
            }
        }
        if (spread) {
            make();
        }
    }

    /** Goes on with the field being made, or starts with the one that waits longest. */
    private void make() {
        if (making == null) {
            making = next(places, next(targets, null));
            if (making == null) {
                return;
            }
            making.due = steps + REBUILD_STEPS;
            if (making.target != World.NONE) {
                world().transforms().getWorldPosition(making.target, there);
                making.x = there.x;
                making.z = there.z;
            }
            making.field.setGoal(making.x, making.z);
        }
        if (making.field.update(ground == null ? FLAT_CELLS_PER_STEP : CELLS_PER_STEP) || !making.field.isPending()) {
            making.ready = true;
            making = null;
        }
    }

    private Route next(Array<Route> ways, Route best) {
        for (int i = 0; i < ways.size; i++) {
            Route route = ways.get(i);
            if (route.due <= steps && steps - route.used <= IDLE_STEPS && (best == null || route.due < best.due)) {
                best = route;
            }
        }
        return best;
    }

    @Override
    protected void process(int entity, float delta) {
        Swarm sw = world().get(entity, Swarm.class);
        Senses s = world().get(entity, Senses.class);
        Intent in = world().get(entity, Intent.class);
        if (checked.add(entity) && (in == null || !queries.canMove(entity))) {
            LOG.error("Entity " + entity + " \"" + world().name(entity) + "\" has a Swarm but "
                    + (in == null ? "no Intent" : "nothing that moves it, such as a CharacterController")
                    + ", so it stands still; add it to its prefab");
        }
        if (in == null) {
            return;
        }
        in.moveX = 0f;
        in.moveZ = 0f;
        if (!sw.active) {
            return;
        }
        in.faceX = 0f;
        in.faceZ = 0f;
        int target = s.target;
        boolean noise = !s.aware || target == World.NONE || !alive(target);
        if (noise && !s.hears) {
            return;
        }
        world().transforms().getWorldPosition(entity, here);
        if (noise) {
            there.set(s.heardX, s.heardY, s.heardZ);
        } else {
            world().transforms().getWorldPosition(target, there);
        }
        float dx = there.x - here.x;
        float dz = there.z - here.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        boolean seeing = s.seeing && !noise;
        if ((seeing || noise) && d > 1e-4f) {
            in.faceX = dx / d;
            in.faceZ = dz / d;
        }
        if (noise && d <= ARRIVED) {
            s.hears = false;
            return;
        }

        float mx = 0f;
        float mz = 0f;
        float dy = there.y - here.y;
        float away = ground == null ? d : (float) Math.sqrt(d * d + dy * dy);
        boolean stopped = seeing && away <= Math.max(0f, sw.stopDistance);
        if (!stopped && d > 1e-4f) {
            if (seeing && d < sw.directDistance && (ground == null || ledges.clear(here.x, here.z, dx / d, dz / d, d,
                    sw.maxDrop, Math.max(STEP, sw.jumpHeight)))) {
                mx = dx / d;
                mz = dz / d;
            } else {
                NavAgent kind = ground == null ? null : kindOf(sw);
                FlowField field = noise ? placeField(there.x, there.z, kind) : targetField(target, kind);
                if (field != null && (field.direction(here.x, here.z, way)
                        || backOntoGrid(entity, field, sw))) {
                    if (way.x == 0f && way.y == 0f) {   // in the target's cell
                        mx = dx / d;
                        mz = dz / d;
                    } else {
                        mx = way.x;
                        mz = way.y;
                    }
                }
            }
        }

        float wayX = mx;
        float wayZ = mz;
        float push = Math.max(0f, sw.separation);
        if (push > 0f && sw.separationWeight > 0f) {
            float px = 0f;
            float pz = 0f;
            for (int i = 0; i < swarmers.size; i++) {
                int other = swarmers.get(i);
                float ox = here.x - at.get(3 * i);
                float oz = here.z - at.get(3 * i + 2);
                if (other == entity || Math.abs(ox) >= push || Math.abs(oz) >= push
                        || Math.abs(here.y - at.get(3 * i + 1)) > SAME_HEIGHT) {
                    continue;
                }
                float od = (float) Math.sqrt(ox * ox + oz * oz);
                if (od >= push) {
                    continue;
                }
                float weight = 1f - od / push;
                if (od < 1e-4f) {   // on top of each other: split them along x by id
                    px += entity < other ? -weight : weight;
                } else {
                    px += ox / od * weight;
                    pz += oz / od * weight;
                }
            }
            mx += px * sw.separationWeight;
            mz += pz * sw.separationWeight;
        }

        float length = (float) Math.sqrt(mx * mx + mz * mz);
        if (length > 1f) {
            mx /= length;
            mz /= length;
        }
        in.moveX = mx;
        in.moveZ = mz;
        if (ground != null) {
            mindEdges(sw, in, wayX, wayZ);
        }
    }

    /** Keeps the move from going off a high edge, and jumps before one it can jump onto. */
    private void mindEdges(Swarm sw, Intent in, float wayX, float wayZ) {
        float h = ground.heightAt(here.x, here.z);
        boolean flies = here.y - h > AIRBORNE;   // false for NaN
        in.jumpHeld = flies;
        if (Float.isNaN(h)) {
            return;
        }
        keepOff(sw, in);   // in the air too: so does one look that stands on an edge with its middle beyond it
        if (flies) {
            return;
        }
        float edge = ahead(in.moveX, in.moveZ);
        if (edge < -sw.maxDrop - EDGE_SLACK) {   // pushed there by the others, or the way itself goes there
            in.moveX = wayX;
            in.moveZ = wayZ;
            edge = ahead(wayX, wayZ);
            if (edge < -sw.maxDrop - EDGE_SLACK) {
                in.moveX = 0f;
                in.moveZ = 0f;
                return;
            }
        }
        if (edge > STEP && sw.jumpHeight > 0f && edge <= sw.jumpHeight + EDGE_SLACK) {
            in.jump = true;
            in.jumpHeld = true;
        }
    }

    /** Turns the move away from a high edge beside it, where others would push it off. */
    private void keepOff(Swarm sw, Intent in) {
        boolean right = deep(sw, BESIDE, 0f);
        boolean left = deep(sw, -BESIDE, 0f);
        boolean front = deep(sw, 0f, BESIDE);
        boolean back = deep(sw, 0f, -BESIDE);
        if (right != left) {
            in.moveX = right ? Math.min(in.moveX, -KEEP_OFF) : Math.max(in.moveX, KEEP_OFF);
        }
        if (front != back) {
            in.moveZ = front ? Math.min(in.moveZ, -KEEP_OFF) : Math.max(in.moveZ, KEEP_OFF);
        }
    }

    /** Whether the ground beside it is further down than it drops, or unknown. */
    private boolean deep(Swarm sw, float x, float z) {
        return !(ground.heightAt(here.x + x, here.z + z) >= here.y - sw.maxDrop - EDGE_SLACK);
    }

    private float ahead(float x, float z) {
        float length = (float) Math.sqrt(x * x + z * z);
        return length < 1e-3f ? 0f : ledges.ahead(here.x, here.z, x / length, z / length, LOOK_AHEAD);
    }

    /** Writes the way to the nearest cell with a way to the goal: edges and knockback leave a swarmer beside them. */
    private boolean backOntoGrid(int entity, FlowField field, Swarm sw) {
        if ((steps + entity) % BACK_STEPS == 0) {   // not all in one step
            sw.backStep = steps;
            boolean found = lookBack(field, sw);
            sw.backX = found ? way.x : 0f;
            sw.backZ = found ? way.y : 0f;
        }
        way.set(sw.backX, sw.backZ);
        return steps - sw.backStep < BACK_STEPS && (sw.backX != 0f || sw.backZ != 0f);
    }

    private boolean lookBack(FlowField field, Swarm sw) {
        int cx = grid.cellX(here.x);
        int cz = grid.cellZ(here.z);
        float best = Float.MAX_VALUE;
        for (int z = cz - BACK_SEARCH; z <= cz + BACK_SEARCH; z++) {
            for (int x = cx - BACK_SEARCH; x <= cx + BACK_SEARCH; x++) {
                float ox = grid.centerX(x) - here.x;
                float oz = grid.centerZ(z) - here.z;
                float o2 = ox * ox + oz * oz;
                if (o2 < best && field.reachable(grid.centerX(x), grid.centerZ(z))) {
                    float o = (float) Math.sqrt(o2);
                    if (o > 1e-4f && (ledges == null
                            || ledges.clear(here.x, here.z, ox / o, oz / o, o, sw.maxDrop, STEP))) {
                        best = o2;
                        way.set(ox / o, oz / o);
                    }
                }
            }
        }
        return best < Float.MAX_VALUE;
    }

    /** What a swarmer can do on the grid's links. */
    private NavAgent kindOf(Swarm sw) {
        for (int i = 0; i < kinds.size; i++) {
            NavAgent kind = kinds.get(i);
            if (kind.maxDrop == sw.maxDrop && kind.jumpHeight == sw.jumpHeight) {
                return kind;
            }
        }
        NavAgent kind = new NavAgent();   // once per kind
        kind.maxDrop = sw.maxDrop;
        kind.jumpHeight = sw.jumpHeight;
        kinds.add(kind);
        return kind;
    }

    /** The field to a target; null while its first one is made. */
    private FlowField targetField(int target, NavAgent kind) {
        for (int i = 0; i < targets.size; i++) {
            Route route = targets.get(i);
            if (route.target == target && route.kind == kind) {
                route.used = steps;
                return route.ready ? route.field : null;
            }
        }
        Route route = new Route(new FlowField(grid, kind), kind);   // once per new target and kind
        route.target = target;
        route.used = steps;
        targets.add(route);
        if (!spread) {
            follow(route);
        }
        return route.ready ? route.field : null;
    }

    /** The field to a noise: one that goes there already, or the one not used for longest. */
    private FlowField placeField(float x, float z, NavAgent kind) {
        Route oldest = null;
        int count = 0;
        for (int i = 0; i < places.size; i++) {
            Route route = places.get(i);
            if (route.kind != kind) {
                continue;
            }
            float ox = route.x - x;
            float oz = route.z - z;
            if (ox * ox + oz * oz <= SAME_PLACE * SAME_PLACE) {
                route.used = steps;
                if (!spread) {
                    route.field.update();
                }
                return route.ready ? route.field : null;
            }
            count++;
            if (oldest == null || route.used < oldest.used) {
                oldest = route;
            }
        }
        if (count < PLACES) {
            oldest = new Route(new FlowField(grid, kind), kind);
            places.add(oldest);
        } else if (spread && (steps - oldest.used <= 1 || making == oldest)) {
            return null;   // others are on their way along all of them
        }
        oldest.x = x;
        oldest.z = z;
        oldest.used = steps;
        oldest.due = 0;
        oldest.ready = !spread;
        if (!spread) {
            oldest.field.setGoal(x, z);
            oldest.field.update();
        }
        return oldest.ready ? oldest.field : null;
    }

    private void follow(Route route) {
        world().transforms().getWorldPosition(route.target, there);
        route.field.setGoal(there.x, there.z);
        route.field.update();
        route.ready = true;
    }

    private boolean alive(int e) {
        if (!world().isAlive(e)) {
            return false;
        }
        Health h = world().get(e, Health.class);
        return h == null || !h.dead;
    }
}
