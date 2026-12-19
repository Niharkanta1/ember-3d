package dev.ember3d.kit.common;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Hit boxes against hurt boxes (F3-029; Ember2D F-021), in {@code FIXED} after the {@code CollisionSystem} or the
 * {@code PhysicsSystem}. An active {@link Hitbox} that overlaps a {@link Hurtbox} of another team
 * ({@link HitQueries#overlaps}; on {@link Collision} shapes and heights) damages it through {@link HealthSystem#damage},
 * once per target per activation, with knockback pointing from the hitbox's centre to the target's. A plain loop over
 * pairs: fine for contact damage and melee; projectiles use {@code kit.combat}.
 */
@PublicApi
public final class HitSystem extends EntitySystem {

    /** What this system remembers about one hitbox entity. */
    private static final class State {
        final IntArray targets = new IntArray();
        int activation;
        boolean active;
        float activeFor;
        int lastStep = Integer.MIN_VALUE;
    }

    private final HealthSystem health;
    private final HitQueries queries;
    private final Family hurtboxes;
    private final IntMap<State> states = new IntMap<>();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();
    private int step;

    /** For games on {@code ember.collision}: both boxes are {@link Collider}s. */
    public HitSystem(World world, HealthSystem health, Collision collision) {
        super(Phase.FIXED, world.family(Hitbox.class, Collider.class, Transform.class));
        this.health = Objects.requireNonNull(health, "health");
        this.queries = new CollisionHits(collision);
        this.hurtboxes = world.family(Hurtbox.class, Collider.class, Transform.class, Health.class);
    }

    /** For others, such as {@code PhysicsHits} (kit-physics): the boxes are whatever it knows (F3-084). */
    public HitSystem(World world, HealthSystem health, HitQueries queries) {
        super(Phase.FIXED, world.family(Hitbox.class, Transform.class));
        this.health = Objects.requireNonNull(health, "health");
        this.queries = Objects.requireNonNull(queries, "queries");
        this.hurtboxes = world.family(Hurtbox.class, Transform.class, Health.class);
    }

    @Override
    protected void begin() {
        step++;
    }

    @Override
    protected void process(int entity, float delta) {
        World world = world();
        Hitbox hb = world.get(entity, Hitbox.class);
        State s = states.get(entity);
        if (s == null) {
            s = new State();
            states.put(entity, s);
        }
        // A new activation: the hitbox just turned on, restart() was called, or the entity was away (new, or pooled).
        boolean continuing = s.lastStep == step - 1 && s.active && s.activation == hb.activation;
        if (hb.active && !continuing) {
            s.targets.clear();
            s.activeFor = 0f;
        }
        s.lastStep = step;
        s.activation = hb.activation;
        s.active = hb.active;
        if (!hb.active) {
            return;
        }
        if (hb.activeSeconds > 0f) {
            s.activeFor += delta;
            if (s.activeFor > hb.activeSeconds) {
                hb.active = false;
                s.active = false;
                return;
            }
        }
        int team = Team.of(world, entity);
        IntArray hurt = hurtboxes.entities();
        for (int i = 0; i < hurt.size; i++) {
            int target = hurt.get(i);
            if (target == entity || s.targets.contains(target) || Team.of(world, target) == team
                    || !queries.overlaps(entity, target)) {
                continue;
            }
            s.targets.add(target);
            world.transforms().getWorldPosition(entity, from);
            world.transforms().getWorldPosition(target, to);
            float dx = to.x - from.x;
            float dz = to.z - from.z;
            float length = (float) Math.sqrt(dx * dx + dz * dz);
            float kx = length > 0f ? dx / length * hb.knockback : 0f;
            float kz = length > 0f ? dz / length * hb.knockback : 0f;
            if (health.damage(target, hb.damage, entity, kx, 0f, kz) && hb.destroyOnHit) {
                Despawn.despawn(world, entity);
                return;
            }
        }
    }

    @Override
    protected void end() {
        // Forget hitboxes that are gone, so a reused entity ID starts fresh.
        if (states.size > family().size()) {
            for (IntMap.Keys keys = states.keys(); keys.hasNext; ) {
                int e = keys.next();
                if (!world().isAlive(e) || !world().has(e, Hitbox.class)) {
                    keys.remove();
                }
            }
        }
    }
}
