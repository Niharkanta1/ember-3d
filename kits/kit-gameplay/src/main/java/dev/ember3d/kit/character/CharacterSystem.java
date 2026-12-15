package dev.ember3d.kit.character;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import java.util.Objects;

/**
 * Moves every {@link CharacterMotor} at the fixed step (F3-028): walking with acceleration, dodges, knockback pushes
 * and turning. Moves go through {@link Collision#move} when the entity has a {@link Mover} and a {@link Collider} (it
 * slides along walls), otherwise the {@link Transform} moves directly. Add it before the {@code CollisionSystem}.
 * {@code Damaged} events (kit.common) push their target by their knockback x and z, in metres. An entity with an
 * {@code Intent} (kit.common) is steered by it: its move, face and dodge are copied into the motor every step.
 */
@PublicApi
public final class CharacterSystem extends EntitySystem {

    /** Below this speed (m/s) a motor without a facing keeps its yaw. */
    private static final float TURN_MIN_SPEED = 0.1f;

    private final EventBus events;
    private final Collision collision;
    private final Vector3 forward = new Vector3();

    /** {@code collision} may be null: every motor then moves its Transform directly. */
    public CharacterSystem(World world, EventBus events, Collision collision) {
        super(Phase.FIXED, world.family(Transform.class, CharacterMotor.class));
        this.events = Objects.requireNonNull(events, "events");
        this.collision = collision;
        events.on(Damaged.class, this::damaged);
    }

    private void damaged(Damaged d) {
        if (!world().isAlive(d.target())) {
            return;
        }
        CharacterMotor m = world().get(d.target(), CharacterMotor.class);
        if (m != null && m.takesKnockback) {
            m.knockback(d.knockbackX() * m.knockbackScale, d.knockbackZ() * m.knockbackScale);
        }
    }

    @Override
    protected void process(int entity, float delta) {
        CharacterMotor m = world().get(entity, CharacterMotor.class);
        Transform t = world().get(entity, Transform.class);
        if (!m.started) {
            m.started = true;
            t.getForward(forward);
            if (forward.x != 0f || forward.z != 0f) {
                m.yaw = MathUtils.atan2(forward.x, forward.z) * MathUtils.radiansToDegrees;
            }
        }
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {   // AI or input hands its wishes over through kit.common (F3-030)
            m.moveX = intent.moveX;
            m.moveZ = intent.moveZ;
            m.faceX = intent.faceX;
            m.faceZ = intent.faceZ;
            if (intent.dodge) {
                intent.dodge = false;
                m.dodge();
            }
        }
        float mx = m.moveX;
        float mz = m.moveZ;
        float moveLength = (float) Math.sqrt(mx * mx + mz * mz);
        if (moveLength > 1f) {
            mx /= moveLength;
            mz /= moveLength;
        }
        if (m.cooldownLeft > 0f) {
            m.cooldownLeft = Math.max(0f, m.cooldownLeft - delta);
        }
        if (m.dodgeRequested) {
            m.dodgeRequested = false;
            startDodge(entity, m, mx, mz, moveLength);
        }

        float dx;
        float dz;
        if (m.dodging) {
            float dodgeSpeed = m.dodgeDistance / m.dodgeSeconds;
            float time = Math.min(delta, m.dodgeLeft);
            dx = m.dodgeX * dodgeSpeed * time;
            dz = m.dodgeZ * dodgeSpeed * time;
            m.velocityX = m.dodgeX * dodgeSpeed;
            m.velocityZ = m.dodgeZ * dodgeSpeed;
            m.dodgeLeft -= delta;
            if (m.dodgeLeft <= 1e-6f) {   // leave the dodge at walking speed at most, then ease as usual
                m.dodging = false;
                m.dodgeLeft = 0f;
                float exit = Math.min(dodgeSpeed, Math.max(0f, m.speed));
                m.velocityX = m.dodgeX * exit;
                m.velocityZ = m.dodgeZ * exit;
            }
        } else {
            walk(m, mx, mz, delta);
            dx = m.velocityX * delta;
            dz = m.velocityZ * delta;
        }

        for (int i = m.pushes - 1; i >= 0; i--) {
            float time = Math.min(delta, m.pushLeft[i]);
            dx += m.pushX[i] * time;
            dz += m.pushZ[i] * time;
            m.pushLeft[i] -= delta;
            if (m.pushLeft[i] <= 1e-6f) {
                int last = --m.pushes;
                m.pushX[i] = m.pushX[last];
                m.pushZ[i] = m.pushZ[last];
                m.pushLeft[i] = m.pushLeft[last];
            }
        }

        if (dx != 0f || dz != 0f) {
            if (collision != null && world().has(entity, Mover.class) && world().has(entity, Collider.class)) {
                collision.move(entity, dx, dz);
            } else {
                t.position.add(dx, 0f, dz);
            }
        }
        turn(m, t, delta);
    }

    private void startDodge(int entity, CharacterMotor m, float mx, float mz, float moveLength) {
        if (m.dodging || m.cooldownLeft > 0f || !(m.dodgeDistance > 0f) || !(m.dodgeSeconds > 0f)) {
            return;
        }
        if (moveLength > 1e-4f) {
            float length = (float) Math.sqrt(mx * mx + mz * mz);
            m.dodgeX = mx / length;
            m.dodgeZ = mz / length;
        } else {
            m.dodgeX = MathUtils.sinDeg(m.yaw);
            m.dodgeZ = MathUtils.cosDeg(m.yaw);
        }
        m.dodging = true;
        m.dodgeLeft = m.dodgeSeconds;
        m.cooldownLeft = Math.max(0f, m.dodgeCooldown);
        m.dodges++;
        Health h = world().get(entity, Health.class);
        if (h != null && !h.dead && m.dodgeInvulnerableSeconds > 0f) {
            h.invulnerableLeft = Math.max(h.invulnerableLeft, m.dodgeInvulnerableSeconds);
        }
        events.queue(new DodgeStarted(entity, m.dodgeX, m.dodgeZ));
    }

    private static void walk(CharacterMotor m, float mx, float mz, float delta) {
        float speed = Math.max(0f, m.speed);
        float tx = mx * speed;
        float tz = mz * speed;
        float ddx = tx - m.velocityX;
        float ddz = tz - m.velocityZ;
        float change = (float) Math.sqrt(ddx * ddx + ddz * ddz);
        float most = m.acceleration * delta;
        if (!(m.acceleration > 0f) || change <= most) {
            m.velocityX = tx;
            m.velocityZ = tz;
        } else {
            m.velocityX += ddx / change * most;
            m.velocityZ += ddz / change * most;
        }
    }

    private static void turn(CharacterMotor m, Transform t, float delta) {
        float fx;
        float fz;
        if (m.dodging) {
            fx = m.dodgeX;
            fz = m.dodgeZ;
        } else if (m.faceX != 0f || m.faceZ != 0f) {
            fx = m.faceX;
            fz = m.faceZ;
        } else if (m.velocityX * m.velocityX + m.velocityZ * m.velocityZ > TURN_MIN_SPEED * TURN_MIN_SPEED) {
            fx = m.velocityX;
            fz = m.velocityZ;
        } else {
            fx = 0f;
            fz = 0f;
        }
        if (fx != 0f || fz != 0f) {
            float target = MathUtils.atan2(fx, fz) * MathUtils.radiansToDegrees;
            float diff = wrap(target - m.yaw);
            float most = m.turnSpeed * delta;
            if (!(m.turnSpeed > 0f) || Math.abs(diff) <= most) {
                m.yaw = wrap(target);
            } else {
                m.yaw = wrap(m.yaw + Math.signum(diff) * most);
            }
        }
        t.setRotation(m.yaw, 0f, 0f);
    }

    /** An angle in degrees, wrapped into [-180, 180). */
    private static float wrap(float degrees) {
        float d = degrees % 360f;
        if (d >= 180f) {
            d -= 360f;
        } else if (d < -180f) {
            d += 360f;
        }
        return d;
    }
}
