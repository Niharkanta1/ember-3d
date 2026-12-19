package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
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
import dev.ember3d.navgrid.NavGrid;
import java.util.Objects;

/**
 * Swarm steering at the fixed step (F3-030), after the brains and before the {@code CharacterSystem}. An active
 * {@link Swarm} whose {@link Senses} are aware of a target moves towards the target's current position along a
 * {@link FlowField} shared by every swarmer hunting that target, goes straight when closer than
 * {@link Swarm#directDistance} and in sight, stops within {@link Swarm#stopDistance} of a target it sees, and is pushed
 * away from other swarmers at its height within {@link Swarm#separation}. It writes the entity's {@link Intent} move,
 * and its face towards the target while seeing it; without a target, or when inactive, the move is zero.
 *
 * <p>Without a target it goes to the noise it {@link Senses#hears}, facing it, and forgets it when there (F3-085).
 *
 * <p>With a {@link GroundProbe} it minds heights (F3-085), for enemies moved by a {@code CharacterController}: it steps
 * off edges of at most {@link Swarm#maxDrop}, asks for a jump before edges of at most {@link Swarm#jumpHeight}, and
 * goes straight at a target only over ground it can walk. Block the grid's cells where an edge is higher than that.
 * Fields then follow their targets every half second only, as a world with heights has a larger grid.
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
    /** This close to a noise it has been there, metres. */
    private static final float ARRIVED = 1.5f;
    /** A field to a noise serves other noises this close to its goal, metres, so that running fire rebuilds few. */
    private static final float SAME_PLACE = 2f;
    /** With heights, fields follow their targets once in so many steps: half a second. */
    private static final int REBUILD_STEPS = 30;
    /** Fields to noises kept. */
    private static final int PLACES = 4;
    /** How many cells around a blocked cell a swarmer looks for a way back onto the grid. */
    private static final int BACK_SEARCH = 3;

    private static final Log LOG = Log.get("ai");

    private final SenseQueries queries;
    private final NavGrid grid;
    private final GroundProbe ground;
    private final Ledges ledges;
    private final Place[] places = new Place[PLACES];
    /** Swarmers looked at once for what moves them. */
    private final IntSet checked = new IntSet();
    private long steps;
    /** One flow field per hunted target, by target entity. */
    private final IntMap<FlowField> fields = new IntMap<>();
    /** Every swarmer at the start of the step, and its x, y and z. */
    private final IntArray swarmers = new IntArray();
    private final FloatArray at = new FloatArray();
    private final Vector2 way = new Vector2();
    private final Vector3 here = new Vector3();
    private final Vector3 there = new Vector3();

    /** A field to where a noise was. */
    private static final class Place {
        FlowField field;
        float x;
        float z;
        long used = -1;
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
    }

    /** Fields kept, one per target hunted so far and still alive. */
    public int fields() {
        return fields.size;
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
        boolean rebuild = ground == null || steps % REBUILD_STEPS == 0;
        // drop the fields of dead targets, then follow the living ones
        IntMap.Entries<FlowField> all = fields.entries();
        while (all.hasNext) {
            IntMap.Entry<FlowField> e = all.next();
            if (!alive(e.key)) {
                all.remove();
            } else if (rebuild) {
                follow(e.key, e.value);
            }
        }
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
                FlowField field = noise ? placeField(there.x, there.z) : targetField(target);
                if (field.direction(here.x, here.z, way) || ground != null && backOntoGrid(field, sw)) {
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
        if (Float.isNaN(h) || flies) {
            return;
        }
        float edge = ahead(in.moveX, in.moveZ);
        if (edge < -sw.maxDrop) {   // pushed there by the others, or the way itself goes there
            in.moveX = wayX;
            in.moveZ = wayZ;
            edge = ahead(wayX, wayZ);
            if (edge < -sw.maxDrop) {
                in.moveX = 0f;
                in.moveZ = 0f;
                return;
            }
        }
        if (edge > STEP && edge <= sw.jumpHeight) {
            in.jump = true;
            in.jumpHeld = true;
        }
    }

    private float ahead(float x, float z) {
        float length = (float) Math.sqrt(x * x + z * z);
        return length < 1e-3f ? 0f : ledges.ahead(here.x, here.z, x / length, z / length, LOOK_AHEAD);
    }

    /** Writes the way to the nearest cell with a way to the goal: edges and knockback leave a swarmer beside them. */
    private boolean backOntoGrid(FlowField field, Swarm sw) {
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
                    if (ledges.clear(here.x, here.z, ox / o, oz / o, o, sw.maxDrop, STEP)) {
                        best = o2;
                        way.set(ox / o, oz / o);
                    }
                }
            }
        }
        return best < Float.MAX_VALUE;
    }

    private FlowField targetField(int target) {
        FlowField field = fields.get(target);
        if (field == null) {
            field = new FlowField(grid);   // once per new target
            fields.put(target, field);
            follow(target, field);
        }
        return field;
    }

    /** The field to a noise: one that goes there already, or the one not used for longest. */
    private FlowField placeField(float x, float z) {
        Place oldest = null;
        for (int i = 0; i < PLACES; i++) {
            Place p = places[i];
            if (p == null) {
                p = new Place();
                p.field = new FlowField(grid);
                places[i] = p;
            }
            float ox = p.x - x;
            float oz = p.z - z;
            if (p.used >= 0 && ox * ox + oz * oz <= SAME_PLACE * SAME_PLACE) {
                p.used = steps;
                p.field.update();
                return p.field;
            }
            if (oldest == null || p.used < oldest.used) {
                oldest = p;
            }
        }
        oldest.x = x;
        oldest.z = z;
        oldest.used = steps;
        oldest.field.setGoal(x, z);
        oldest.field.update();
        return oldest.field;
    }

    private void follow(int target, FlowField field) {
        world().transforms().getWorldPosition(target, there);
        field.setGoal(there.x, there.z);
        field.update();
    }

    private boolean alive(int e) {
        if (!world().isAlive(e)) {
            return false;
        }
        Health h = world().get(e, Health.class);
        return h == null || !h.dead;
    }
}
