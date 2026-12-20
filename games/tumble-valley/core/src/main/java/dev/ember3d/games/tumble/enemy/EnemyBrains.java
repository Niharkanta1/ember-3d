package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.physics.CapsuleBody;

/**
 * The enemies' states (F3-092), as {@code kit.ai} brains (F3-030). Every kind starts in {@code idle} and leaves it
 * when its senses are aware of the player:
 * <ul>
 *   <li>Scuttler: {@code chase} swarms to the player (F3-085) and bites it on contact;</li>
 *   <li>Lobber: {@code climb} to high ground and {@code lob} bombs ({@link LobberStates});</li>
 *   <li>Bruiser: {@code stalk} towards the player, {@code charge} when near and in sight, then {@code rest}
 *       ({@link BruiserCharge}).</li>
 * </ul>
 * {@code stunned} stands still for {@link Enemy#stunLeft} and goes back to {@link Enemy#afterStun}; {@link #stun} puts
 * an enemy into it. Contact is a distance check between the capsules: characters are kept apart, so their capsules
 * touch but never overlap.
 */
public final class EnemyBrains {

    static final String IDLE = "idle";
    static final String STUNNED = "stunned";
    static final String CHASE = "chase";

    private final EnemyData data;
    private final HealthSystem health;
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();

    public EnemyBrains(EnemyData data, HealthSystem health) {
        this.data = data;
        this.health = health;
    }

    /** Registers the shared states and the Scuttler's; the Lobber's and the Bruiser's register themselves. */
    public void register(BrainSystem brains) {
        brains.state(IDLE, (e, w, dt) -> w.get(e, Senses.class).aware ? first(w.get(e, Enemy.class).kind) : null);
        brains.state(STUNNED, new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = false;
                stop(w, e);
            }

            @Override
            public String update(int e, World w, float dt) {
                Enemy en = w.get(e, Enemy.class);
                en.stunLeft -= dt;
                stop(w, e);
                if (en.stunLeft > 0f) {
                    return null;
                }
                return en.afterStun.isEmpty() ? IDLE : en.afterStun;
            }
        });
        brains.state(CHASE, new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                Senses s = w.get(e, Senses.class);
                Enemy en = w.get(e, Enemy.class);
                EnemyKind.Bite bite = data.kind(en.kind).bite();
                en.cooldown -= dt;
                if (bite != null && en.cooldown <= 0f && s.target != World.NONE
                        && touching(w, e, s.target, bite.reach())) {
                    if (hit(w, e, s.target, bite.damage(), bite.knockback())) {
                        en.cooldown = bite.every();
                    }
                }
                return s.aware ? null : IDLE;
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
            }
        });
    }

    /** The state a kind goes to when it becomes aware of the player. */
    static String first(String kind) {
        return switch (kind) {
            case "lobber" -> LobberStates.CLIMB;
            case "bruiser" -> BruiserCharge.STALK;
            default -> CHASE;
        };
    }

    /**
     * Stuns an enemy for {@code seconds} (a longer stun left wins); it comes back to what it was doing, or to its
     * first state after a charge.
     */
    public static void stun(World w, int e, float seconds, Brain brain) {
        Enemy en = w.get(e, Enemy.class);
        if (en.stunLeft <= 0f) {
            String was = brain.state;
            en.afterStun = STUNNED.equals(was) || BruiserCharge.CHARGE.equals(was) || BruiserCharge.REST.equals(was)
                    ? first(en.kind) : was;
        }
        en.stunLeft = Math.max(en.stunLeft, seconds);
        brain.change(STUNNED);
    }

    static void stop(World w, int e) {
        Intent in = w.get(e, Intent.class);
        in.moveX = 0f;
        in.moveZ = 0f;
        in.jump = false;
        in.jumpHeld = false;
    }

    /** Whether the two characters' capsules are within {@code gap} metres of touching, seen from above. */
    boolean touching(World w, int a, int b, float gap) {
        if (!w.isAlive(b)) {
            return false;
        }
        w.transforms().getWorldPosition(a, from);
        w.transforms().getWorldPosition(b, to);
        float dx = to.x - from.x;
        float dz = to.z - from.z;
        float reach = radius(w, a) + radius(w, b) + gap;
        return dx * dx + dz * dz <= reach * reach && Math.abs(to.y - from.y) < 2.5f;
    }

    /** Hurts {@code target} and throws it {@code knockback} metres away from {@code e}; whether it counted. */
    boolean hit(World w, int e, int target, int damage, float knockback) {
        w.transforms().getWorldPosition(e, from);
        w.transforms().getWorldPosition(target, to);
        float dx = to.x - from.x;
        float dz = to.z - from.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        float kx = d > 1e-4f ? dx / d * knockback : 0f;
        float kz = d > 1e-4f ? dz / d * knockback : 0f;
        return health.damage(target, damage, e, kx, 0f, kz);
    }

    /** A capsule's radius in the world: its own times the larger of the entity's X and Z scale. */
    static float radius(World w, int e) {
        CapsuleBody c = w.get(e, CapsuleBody.class);
        Transform t = w.get(e, Transform.class);
        if (c == null) {
            return 0f;
        }
        return c.radius * (t == null ? 1f : Math.max(Math.abs(t.scale.x), Math.abs(t.scale.z)));
    }
}
