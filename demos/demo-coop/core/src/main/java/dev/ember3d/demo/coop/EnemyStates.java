package dev.ember3d.demo.coop;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntFloatMap;
import dev.ember3d.collision.Collider;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Intent;

/**
 * What the enemies do (F3-182), as in {@code demo-arena}: chasers run at whom they are after and hurt by touch,
 * shooters and spreaders keep their distance and fire, and the boss does both. Whom they are after is
 * {@code Senses.target}: the nearest who stands, and another only when that one is clearly nearer.
 */
final class EnemyStates {

    static final int CONTACT_DAMAGE = 1;
    static final float CONTACT_SECONDS = 0.8f;
    static final float CONTACT_GAP = 0.15f;
    static final float CONTACT_KNOCKBACK = 1.2f;

    private final HealthSystem health;
    private final IntFloatMap cooldown = new IntFloatMap();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();

    EnemyStates(HealthSystem health) {
        this.health = health;
    }

    /** Registers the states, an idle one and an attack for each kind. */
    void register(BrainSystem brains) {
        brains.state("idle chaser", (e, w, dt) -> aware(e, w) ? "chase" : null);
        brains.state("idle shooter", (e, w, dt) -> aware(e, w) ? "shoot" : null);
        brains.state("idle spreader", (e, w, dt) -> aware(e, w) ? "spread" : null);
        brains.state("chase", new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                contact(e, w, dt);
                return aware(e, w) ? null : "idle chaser";
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
                cooldown.remove(e, 0f);
            }
        });
        brains.state("shoot", new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                Senses s = w.get(e, Senses.class);
                aim(e, w, s);
                w.get(e, Intent.class).firing = s.seeing;
                return s.aware ? null : "idle shooter";
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
                w.get(e, Intent.class).firing = false;
            }
        });
        brains.state("spread", new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                boolean aware = aware(e, w);
                w.get(e, Intent.class).firing = aware;
                return aware ? null : "idle spreader";
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
                w.get(e, Intent.class).firing = false;
            }
        });
        brains.state("idle boss", (e, w, dt) -> aware(e, w) ? "boss" : null);
        brains.state("boss", new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                contact(e, w, dt);
                boolean aware = aware(e, w);
                w.get(e, Intent.class).firing = aware;
                return aware ? null : "idle boss";
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
                w.get(e, Intent.class).firing = false;
                cooldown.remove(e, 0f);
            }
        });
    }

    private static boolean aware(int e, World w) {
        return w.get(e, Senses.class).aware;
    }

    private void aim(int e, World w, Senses s) {
        if (s.target == World.NONE || !w.isAlive(s.target)) {
            return;
        }
        w.transforms().getWorldPosition(e, from);
        w.transforms().getWorldPosition(s.target, to);
        Intent in = w.get(e, Intent.class);
        in.aimX = to.x - from.x;
        in.aimZ = to.z - from.z;
    }

    /** A chaser touching its target hurts it, once every {@link #CONTACT_SECONDS}. */
    private void contact(int e, World w, float dt) {
        float left = cooldown.get(e, 0f) - dt;
        cooldown.put(e, Math.max(0f, left));
        Senses s = w.get(e, Senses.class);
        if (left > 0f || !s.seeing || s.target == World.NONE || !w.isAlive(s.target)) {
            return;
        }
        w.transforms().getWorldPosition(e, from);
        w.transforms().getWorldPosition(s.target, to);
        float dx = to.x - from.x;
        float dz = to.z - from.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        if (d > radius(e, w) + radius(s.target, w) + CONTACT_GAP) {
            return;
        }
        float kx = d > 1e-4f ? dx / d * CONTACT_KNOCKBACK : 0f;
        float kz = d > 1e-4f ? dz / d * CONTACT_KNOCKBACK : 0f;
        if (health.damage(s.target, CONTACT_DAMAGE, e, kx, 0f, kz)) {
            cooldown.put(e, CONTACT_SECONDS);
        }
    }

    /** A circle collider's world radius (scaled by the larger of X and Z scale, as the collision does). */
    static float radius(int e, World w) {
        Collider c = w.get(e, Collider.class);
        Transform t = w.get(e, Transform.class);
        if (c == null) {
            return 0f;
        }
        return c.radius * (t == null ? 1f : Math.max(Math.abs(t.scale.x), Math.abs(t.scale.z)));
    }

    /**
     * A new enemy knows where the target is (it was sent for it): the target is remembered as last seen where it stands
     * now, so the enemy is aware and swarms towards it even when cover hides it from the gate.
     */
    static void alert(World w, int enemy, int target) {
        Senses s = w.get(enemy, Senses.class);
        if (s == null || !w.isAlive(target)) {
            return;
        }
        Vector3 at = w.transforms().getWorldPosition(target, new Vector3());
        s.target = target;
        s.lastX = at.x;
        s.lastZ = at.z;
        s.sinceSeen = 0f;
        s.aware = true;
    }

    /** Forgets an entity's contact cooldown (it died). */
    void forget(int e) {
        cooldown.remove(e, 0f);
    }
}
