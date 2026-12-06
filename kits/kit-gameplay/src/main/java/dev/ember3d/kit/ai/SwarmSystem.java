package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.collision.Collision;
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
 * away from other swarmers (with colliders) within {@link Swarm#separation}. It writes the entity's {@link Intent} move,
 * and its face towards the target while seeing it; without a target, or when inactive, the move is zero.
 */
@PublicApi
public final class SwarmSystem extends EntitySystem {

    /** Height above a swarmer's feet at which neighbours are looked for, metres. */
    private static final float NEIGHBOUR_HEIGHT = 1f;

    private final Collision collision;
    private final NavGrid grid;
    /** One flow field per hunted target, by target entity. */
    private final IntMap<FlowField> fields = new IntMap<>();
    private final IntArray neighbours = new IntArray();
    private final Vector2 way = new Vector2();
    private final Vector3 here = new Vector3();
    private final Vector3 there = new Vector3();

    public SwarmSystem(World world, Collision collision, NavGrid grid) {
        super(Phase.FIXED, world.family(Swarm.class, Senses.class, Intent.class, Transform.class));
        this.collision = Objects.requireNonNull(collision, "collision");
        this.grid = Objects.requireNonNull(grid, "grid");
    }

    /** Fields kept, one per target hunted so far and still alive. */
    public int fields() {
        return fields.size;
    }

    @Override
    protected void begin() {   // drop the fields of dead targets, then follow the living ones
        IntMap.Entries<FlowField> all = fields.entries();
        while (all.hasNext) {
            IntMap.Entry<FlowField> e = all.next();
            if (!alive(e.key)) {
                all.remove();
            } else {
                follow(e.key, e.value);
            }
        }
    }

    @Override
    protected void process(int entity, float delta) {
        Swarm sw = world().get(entity, Swarm.class);
        Senses s = world().get(entity, Senses.class);
        Intent in = world().get(entity, Intent.class);
        in.moveX = 0f;
        in.moveZ = 0f;
        if (!sw.active) {
            return;
        }
        in.faceX = 0f;
        in.faceZ = 0f;
        int target = s.target;
        if (!s.aware || target == World.NONE || !alive(target)) {
            return;
        }
        world().transforms().getWorldPosition(entity, here);
        world().transforms().getWorldPosition(target, there);
        float dx = there.x - here.x;
        float dz = there.z - here.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        if (s.seeing && d > 1e-4f) {
            in.faceX = dx / d;
            in.faceZ = dz / d;
        }

        float mx = 0f;
        float mz = 0f;
        boolean stopped = s.seeing && d <= Math.max(0f, sw.stopDistance);
        if (!stopped && d > 1e-4f) {
            if (s.seeing && d < sw.directDistance) {
                mx = dx / d;
                mz = dz / d;
            } else {
                FlowField field = fields.get(target);
                if (field == null) {
                    field = new FlowField(grid);   // once per new target
                    fields.put(target, field);
                    follow(target, field);
                }
                if (field.direction(here.x, here.z, way)) {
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

        float push = Math.max(0f, sw.separation);
        if (push > 0f && sw.separationWeight > 0f) {
            float px = 0f;
            float pz = 0f;
            int n = collision.overlapCircle(here.x, here.z, push, here.y + NEIGHBOUR_HEIGHT, ~0, neighbours);
            for (int i = 0; i < n; i++) {
                int other = neighbours.get(i);
                if (other == entity || !world().has(other, Swarm.class)) {
                    continue;
                }
                world().transforms().getWorldPosition(other, there);
                float ox = here.x - there.x;
                float oz = here.z - there.z;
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
