package dev.ember3d.demo.ground;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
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
 * Hunters that die fall as ragdolls (F3-089), thrown the way the shot or blast that killed them pushed: their mind and
 * legs are taken off, and the ragdoll lies still where it comes to rest.
 */
final class HunterRagdolls {

    /** The hunters' skeleton (KayKit). */
    static final String DATA = "ragdoll.kaykit";
    /**
     * Newton-seconds of push for each metre of knockback: knockback is metres over about 0.4 s for a body of 70 kg
     * (F3-084, F3-088).
     */
    private static final float PUSH_PER_METRE = 70f / 0.4f;
    /** The share of the push turned up, so they leave the ground. */
    private static final float LIFT = 0.3f;

    private final World world;
    /** The last knockback each hunter took. */
    private final IntMap<Vector3> knockbacks = new IntMap<>();
    private int fallen;

    HunterRagdolls(World world, EventBus events) {
        this.world = world;
        events.on(Damaged.class, this::damaged);
        events.on(Died.class, this::died);
        events.on(RagdollEnded.class, e -> knockbacks.remove(e.entity()));
    }

    private void damaged(Damaged d) {
        if (world.isAlive(d.target()) && world.has(d.target(), Swarm.class)) {
            Vector3 k = knockbacks.get(d.target());
            if (k == null) {
                k = new Vector3();
                knockbacks.put(d.target(), k);
            }
            k.set(d.knockbackX(), d.knockbackY(), d.knockbackZ());
        }
    }

    private void died(Died d) {
        int hunter = d.entity();
        if (!world.isAlive(hunter) || !world.has(hunter, Swarm.class)) {
            return;
        }
        for (Class<?> part : new Class<?>[] {Swarm.class, Senses.class, Intent.class, CharacterController.class,
                Jump.class, Hurtbox.class, Health.class}) {
            world.remove(hunter, part);
        }
        Ragdoll r = world.add(hunter, new Ragdoll());
        r.data = DATA;
        Vector3 k = knockbacks.get(hunter);
        if (k != null) {
            r.push.set(k).scl(PUSH_PER_METRE);
            r.push.y += r.push.len() * LIFT;
            r.pushAt.set(world.get(hunter, Transform.class).position).add(0f, 1.2f, 0f);   // the chest
        }
        fallen++;
    }

    /** Hunters that fell as ragdolls, for the caption. */
    int fallen() {
        return fallen;
    }
}
