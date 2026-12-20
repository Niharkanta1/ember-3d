package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.physics.Ragdoll;
import dev.ember3d.physics.RagdollEnded;

/**
 * Enemies that die fall as ragdolls (F3-089), thrown the way the hit that killed them pushed, as demo-ground's
 * hunters: the mind, senses and legs are taken off and the ragdoll lies where it comes to rest until the physics ends
 * it (its life, or the oldest past {@code PhysicsConfig.maxRagdolls}), and then the entity goes.
 */
public final class EnemyRagdolls {

    /** The enemies' skeleton (KayKit). */
    static final String DATA = "ragdoll.kaykit";
    /** Newton-seconds of push for each metre of knockback (F3-084, F3-088): metres over about 0.4 s for 70 kg. */
    private static final float PUSH_PER_METRE = 70f / 0.4f;
    /** The share of the push turned up, so they leave the ground. */
    private static final float LIFT = 0.3f;
    /** Where the push is put, as a share of the capsule's height: the chest. */
    private static final float CHEST = 0.55f;

    /** What a living enemy has and a ragdoll does not. */
    private static final Class<?>[] LIVING = {Brain.class, Swarm.class, Senses.class, Intent.class,
        CharacterController.class, Jump.class, Hurtbox.class, Health.class};

    private final World world;
    private final IntMap<Vector3> knockbacks = new IntMap<>();
    private int fallen;
    private DiedListener listener;

    /** Told of every enemy that died, after it became a ragdoll (the fights count them). */
    @FunctionalInterface
    public interface DiedListener {
        void died(int enemy);
    }

    public EnemyRagdolls(World world, EventBus events) {
        this.world = world;
        events.on(Damaged.class, this::damaged);
        events.on(Died.class, this::died);
        events.on(RagdollEnded.class, this::ended);
    }

    public void setListener(DiedListener listener) {
        this.listener = listener;
    }

    private void damaged(Damaged d) {
        if (world.isAlive(d.target()) && world.has(d.target(), Enemy.class)) {
            Vector3 k = knockbacks.get(d.target());
            if (k == null) {
                k = new Vector3();   // once for each enemy hit
                knockbacks.put(d.target(), k);
            }
            k.set(d.knockbackX(), d.knockbackY(), d.knockbackZ());
        }
    }

    private void died(Died d) {
        int e = d.entity();
        if (!world.isAlive(e) || !world.has(e, Enemy.class) || world.has(e, Ragdoll.class)) {
            return;
        }
        for (Class<?> part : LIVING) {
            world.remove(e, part);
        }
        Ragdoll r = world.add(e, new Ragdoll());
        r.data = DATA;
        Vector3 k = knockbacks.get(e);
        if (k != null) {
            r.push.set(k).scl(PUSH_PER_METRE);
            r.push.y += r.push.len() * LIFT;
            Transform t = world.get(e, Transform.class);
            r.pushAt.set(t.position).add(0f, CHEST * 2.2667f * t.scale.y, 0f);
        }
        fallen++;
        if (listener != null) {
            listener.died(e);
        }
    }

    private void ended(RagdollEnded e) {
        knockbacks.remove(e.entity());
        if (world.isAlive(e.entity()) && world.has(e.entity(), Enemy.class)) {
            world.destroy(e.entity());
        }
    }

    /** Enemies that fell as ragdolls. */
    public int fallen() {
        return fallen;
    }
}
