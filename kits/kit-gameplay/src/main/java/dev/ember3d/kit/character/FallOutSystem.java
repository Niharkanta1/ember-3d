package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Despawn;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.TriggerQueries;
import java.util.Objects;

/**
 * Brings back characters that fell out of the world or into a {@link Pit} (F3-084), by their {@link FallOut}.
 *
 * <pre>{@code
 * world().addSystem(new FallOutSystem(world(), health, characters, new PhysicsHits(physics)));
 * }</pre>
 *
 * <p>Four times a second it remembers where a character stands, if that is a safe place to come back to: ground that
 * does not move, with more of it on all sides. One that dies of the fall is left where it is.
 */
@PublicApi
public final class FallOutSystem extends EntitySystem {

    private static final Log LOG = Log.get("kit.character");
    /** Seconds between two looks for safe ground. */
    private static final float SAFE_EVERY = 0.25f;
    /** Ground must go on this far beyond the character's radius, in metres. */
    private static final float FROM_EDGE = 0.4f;
    /** Ground this close to the height of its feet counts, in metres: more than a slope or a step makes. */
    private static final float LEVEL = 0.9f;
    /** How far above the ground it comes back, in metres. */
    private static final float CLEARANCE = 0.05f;

    private final HealthSystem health;
    private final CharacterBackend backend;
    private final TriggerQueries triggers;
    private final Family pits;
    private final IntArray inPit = new IntArray();
    private final IntArray fallen = new IntArray();
    private final CharacterHit hit = new CharacterHit();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();

    /**
     * @param health takes the {@link FallOut#fallDamage}; null for a game without health
     * @param backend the one its characters walk with
     * @param triggers says who is in a {@link Pit}; null for a game without
     */
    public FallOutSystem(World world, HealthSystem health, CharacterBackend backend, TriggerQueries triggers) {
        super(Phase.UPDATE, world.family(Transform.class, CharacterController.class, FallOut.class));
        this.health = health;
        this.backend = Objects.requireNonNull(backend, "backend");
        this.triggers = triggers;
        pits = world.family(Pit.class);
    }

    @Override
    protected void begin() {
        fallen.clear();
        if (triggers == null) {
            return;
        }
        IntArray all = pits.entities();
        for (int i = 0; i < all.size; i++) {
            triggers.inside(all.get(i), inPit);
            fallen.addAll(inPit);
        }
    }

    @Override
    protected void process(int entity, float delta) {
        FallOut f = world().get(entity, FallOut.class);
        CharacterController c = world().get(entity, CharacterController.class);
        Vector3 feet = world().get(entity, Transform.class).position;
        if (!f.started) {
            f.started = true;
            f.safe.set(feet);
        }
        if (dead(entity)) {
            return;
        }
        if (f.out) {
            f.returnLeft -= delta;
            if (f.returnLeft <= 0f) {
                comeBack(entity, f, c);
            }
            return;
        }
        f.justBack &= !c.grounded;
        if (feet.y < f.killHeight || !f.justBack && fallen.contains(entity)) {
            fallOut(entity, f);
            return;
        }
        f.safeLeft -= delta;
        if (f.safeLeft <= 0f && c.grounded && safe(entity, c, feet)) {
            f.safeLeft = SAFE_EVERY;
            f.safe.set(feet);
            f.hasSafe = true;
        }
    }

    private void fallOut(int entity, FallOut f) {
        f.falls++;
        if (!f.returns) {
            Despawn.despawn(world(), entity);
            return;
        }
        f.out = true;
        f.returnLeft = f.returnDelay;
        if (health != null && f.fallDamage > 0) {
            health.damage(entity, f.fallDamage, World.NONE, 0f, 0f, 0f);
        }
    }

    private void comeBack(int entity, FallOut f, CharacterController c) {
        if (!f.hasSafe) {
            LOG.debug("entity " + entity + " fell out before it stood on safe ground; it comes back where it started, "
                    + f.safe);
        }
        world().get(entity, Transform.class).teleport(f.safe.x, f.safe.y + CLEARANCE, f.safe.z);
        c.velocity.setZero();
        c.platformVelocity.setZero();
        c.pushLeft = 0f;
        c.grounded = false;
        c.airTime = 0f;
        f.out = false;
        f.justBack = true;
        f.safeLeft = SAFE_EVERY;
    }

    private boolean dead(int entity) {
        Health h = world().get(entity, Health.class);
        return h != null && h.dead;
    }

    /** Whether the ground stays where it is and goes on to all sides. */
    private boolean safe(int entity, CharacterController c, Vector3 feet) {
        if (!c.platformVelocity.isZero(1e-3f)) {
            return false;
        }
        float away = backend.radius(entity) + FROM_EDGE;
        int mask = backend.mask(entity);
        for (int i = 0; i < 4; i++) {
            float x = feet.x + (i == 0 ? away : i == 1 ? -away : 0f);
            float z = feet.z + (i == 2 ? away : i == 3 ? -away : 0f);
            from.set(x, feet.y + LEVEL, z);
            to.set(x, feet.y - LEVEL, z);
            if (!backend.cast(entity, from, to, 0f, mask, hit)) {
                return false;
            }
        }
        return true;
    }
}
