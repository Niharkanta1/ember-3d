package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collision;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Noise;
import dev.ember3d.kit.common.Team;
import java.util.Objects;

/**
 * Sight and hearing for {@link Senses} (F3-030, F3-085), at the fixed step. Every {@link Senses#interval} each looker
 * picks the nearest
 * living entity of another {@link Team} (with {@link Health}) within range and field of view that its
 * {@link SenseQueries} say it sees; other actors do not block sight. The range is measured over the ground, so a
 * difference in height does not shorten it. Between looks, and after sight is lost, the target is remembered for
 * {@link Senses#memorySeconds}. A {@link Noise} of another team, or of nobody, is heard through walls and remembered as
 * long.
 *
 * <pre>{@code
 * SenseQueries senses = new PhysicsSenses(physics);
 * world().addSystem(new PerceptionSystem(world(), senses, context.events()));
 * world().addSystem(new SwarmSystem(world(), senses, grid, ground::heightAt));
 * world().addSystem(new CharacterControllerSystem(world(), context.events(), new PhysicsCharacters(physics)));
 * }</pre>
 */
@PublicApi
public final class PerceptionSystem extends EntitySystem {

    /** Spreads lookers' first looks over the interval (the golden ratio's fraction). */
    private static final float STAGGER = 0.618034f;

    private final SenseQueries queries;
    private final Family candidates;
    private final Vector3 eye = new Vector3();
    private final Vector3 other = new Vector3();
    private final Vector3 forward = new Vector3();

    /** Sight on the plane of {@code ember.collision}, without hearing. */
    public PerceptionSystem(World world, Collision collision) {
        this(world, new CollisionSenses(world, collision), null);
    }

    /** @param events where {@link Noise} comes from; null for enemies that do not hear */
    public PerceptionSystem(World world, SenseQueries queries, EventBus events) {
        super(Phase.FIXED, world.family(Senses.class, Transform.class));
        this.queries = Objects.requireNonNull(queries, "queries");
        this.candidates = world.family(Team.class, Health.class, Transform.class);
        if (events != null) {
            events.on(Noise.class, this::heard);
        }
    }

    private void heard(Noise noise) {
        int from = world().isAlive(noise.source()) ? noise.source() : World.NONE;
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Senses s = world().get(e, Senses.class);
            float reach = noise.loudness() * s.hearing;
            if (!(reach > 0f) || e == from || from != World.NONE && teamOf(from) == teamOf(e) || !alive(e)) {
                continue;
            }
            world().transforms().getWorldPosition(e, other);
            if (other.dst2(noise.x(), noise.y(), noise.z()) <= reach * reach) {
                s.hears = true;
                s.sinceHeard = 0f;
                s.heardX = noise.x();
                s.heardY = noise.y();
                s.heardZ = noise.z();
            }
        }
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
        if (s.hears) {
            s.sinceHeard += delta;
            s.hears = s.sinceHeard <= s.memorySeconds;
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
        eye.y += s.eyeHeight;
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
        boolean kept = false;   // the present target is in sight
        float keptX = 0f;
        float keptZ = 0f;
        float kept2 = 0f;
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
            boolean present = c == s.target && s.steady > 0f && d2 <= s.range * s.range;
            if (d2 > best && !present) {
                continue;
            }
            if (cosHalf > -2f && d2 > 0f) {
                float d = (float) Math.sqrt(d2);
                if ((dx * forward.x + dz * forward.z) / d < cosHalf) {
                    continue;
                }
            }
            if (!queries.sees(entity, eye, c, s.mask)) {
                continue;
            }
            if (present) {
                kept = true;
                keptX = other.x;
                keptZ = other.z;
                kept2 = d2;
                if (d2 > best) {
                    continue;
                }
            }
            best = d2;
            found = c;
            s.lastX = other.x;
            s.lastZ = other.z;
        }
        if (kept && found != s.target && Math.sqrt(kept2) <= Math.sqrt(best) + s.steady) {
            found = s.target;
            s.lastX = keptX;
            s.lastZ = keptZ;
        }
        if (found != World.NONE) {
            s.target = found;
            s.seeing = true;
            s.sinceSeen = 0f;
        } else {
            s.seeing = false;
        }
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
