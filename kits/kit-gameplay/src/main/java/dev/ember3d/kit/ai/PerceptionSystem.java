package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.collision.RayHit;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import java.util.Objects;

/**
 * Sight for {@link Senses} (F3-030), at the fixed step. Every {@link Senses#interval} each looker picks the nearest
 * living entity of another {@link Team} (with {@link Health}) within range and field of view whose centre is in line
 * of sight: a ray at eye height that meets no wall first. Walls are colliders without {@link Mover} or {@link Health}
 * (not triggers); other actors do not block sight. Between looks, and after sight is lost, the target is remembered
 * for {@link Senses#memorySeconds}.
 */
@PublicApi
public final class PerceptionSystem extends EntitySystem {

    /** Actors in the way are stepped past at most this many times per sight ray. */
    private static final int MAX_SKIPS = 8;
    /** Spreads lookers' first looks over the interval (the golden ratio's fraction). */
    private static final float STAGGER = 0.618034f;

    private final Collision collision;
    private final Family candidates;
    private final RayHit hit = new RayHit();
    private final Vector3 eye = new Vector3();
    private final Vector3 other = new Vector3();
    private final Vector3 forward = new Vector3();

    public PerceptionSystem(World world, Collision collision) {
        super(Phase.FIXED, world.family(Senses.class, Transform.class));
        this.collision = Objects.requireNonNull(collision, "collision");
        this.candidates = world.family(Team.class, Health.class, Transform.class);
    }

    @Override
    protected void process(int entity, float delta) {
        Senses s = world().get(entity, Senses.class);
        if (s.target != World.NONE) {
            s.sinceSeen += delta;
            if (!alive(s.target)) {
                forget(s);
            }
        }
        float interval = Math.max(0f, s.interval);
        if (s.lookLeft < 0f) {   // a new looker: its looks are spread over the interval by its id
            s.lookLeft = interval * ((entity * STAGGER) % 1f);
        } else {
            s.lookLeft -= delta;
        }
        if (s.lookLeft <= 1e-6f) {
            s.lookLeft = Math.max(0f, s.lookLeft + interval);
            look(entity, s);
        }
        if (s.target != World.NONE && !s.seeing && s.sinceSeen > s.memorySeconds) {
            forget(s);
        }
        s.aware = s.target != World.NONE && (s.seeing || s.sinceSeen <= s.memorySeconds);
    }

    private void look(int entity, Senses s) {
        world().transforms().getWorldPosition(entity, eye);
        float y = eye.y + s.eyeHeight;
        float cosHalf = s.fieldOfView >= 360f ? -2f : MathUtils.cosDeg(Math.max(0f, s.fieldOfView) * 0.5f);
        if (cosHalf > -2f) {
            world().get(entity, Transform.class).getForward(forward);
            float len = (float) Math.sqrt(forward.x * forward.x + forward.z * forward.z);
            if (len > 0f) {
                forward.x /= len;
                forward.z /= len;
            } else {
                forward.set(0f, 0f, 1f);
            }
        }
        int own = teamOf(entity);
        float best = s.range * s.range;
        int found = World.NONE;
        IntArray all = candidates.entities();
        for (int i = 0; i < all.size; i++) {
            int c = all.get(i);
            if (c == entity || teamOf(c) == own || world().get(c, Health.class).dead) {
                continue;
            }
            world().transforms().getWorldPosition(c, other);
            float dx = other.x - eye.x;
            float dz = other.z - eye.z;
            float d2 = dx * dx + dz * dz;
            if (d2 > best) {
                continue;
            }
            if (cosHalf > -2f && d2 > 0f) {
                float d = (float) Math.sqrt(d2);
                if ((dx * forward.x + dz * forward.z) / d < cosHalf) {
                    continue;
                }
            }
            if (!lineOfSight(c, eye.x, eye.z, other.x, other.z, y, s.mask)) {
                continue;
            }
            best = d2;
            found = c;
            s.lastX = other.x;
            s.lastZ = other.z;
        }
        if (found != World.NONE) {
            s.target = found;
            s.seeing = true;
            s.sinceSeen = 0f;
        } else {
            s.seeing = false;
        }
    }

    /** Whether a ray at height y from (x0, z0) to (x1, z1) meets no wall; actors (and the two ends) are stepped past. */
    private boolean lineOfSight(int to, float x0, float z0, float x1, float z1, float y, int mask) {
        float dx = x1 - x0;
        float dz = z1 - z0;
        float length = (float) Math.sqrt(dx * dx + dz * dz);
        if (length <= 1e-4f) {
            return true;
        }
        float ux = dx / length;
        float uz = dz / length;
        float start = 0f;
        for (int skip = 0; skip <= MAX_SKIPS; skip++) {
            float remaining = length - start;
            if (remaining <= 0f || !collision.raycast(x0 + ux * start, z0 + uz * start, ux, uz, remaining, y, mask,
                    hit)) {
                return true;
            }
            int e = hit.entity;
            if (e == to) {
                return true;
            }
            if (isWall(e)) {
                return false;
            }
            start += hit.distance + 2f * radiusOf(e) + 0.01f;   // past the actor in the way (or the looker itself)
        }
        return false;
    }

    private boolean isWall(int e) {
        if (world().has(e, Mover.class) || world().has(e, Health.class)) {
            return false;
        }
        Collider c = world().get(e, Collider.class);
        return c == null || !c.trigger;
    }

    private float radiusOf(int e) {
        Collider c = world().get(e, Collider.class);
        if (c == null) {
            return 0.5f;
        }
        return c.shape == Collider.Shape.CIRCLE ? c.radius : Math.max(c.halfX, c.halfZ) * 1.4143f;
    }

    private boolean alive(int e) {
        if (!world().isAlive(e)) {
            return false;
        }
        Health h = world().get(e, Health.class);
        return h == null || !h.dead;
    }

    private int teamOf(int e) {
        Team t = world().get(e, Team.class);
        return t == null ? 0 : t.id;
    }

    private static void forget(Senses s) {
        s.target = World.NONE;
        s.seeing = false;
        s.aware = false;
    }
}
