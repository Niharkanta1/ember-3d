package dev.ember3d.kit.character;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.RootMotion;
import dev.ember3d.camera.FirstPersonCamera;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Intent;
import java.util.Objects;

/**
 * Moves every {@link CharacterController} at the fixed step through a {@link CharacterBackend} (F3-064).
 *
 * <pre>{@code
 * world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
 * world().addSystem(new CharacterControllerSystem(world(), context.events(), new PhysicsCharacters(physics)));
 * world().addSystem(new PhysicsSystem(world(), physics));   // after it
 * }</pre>
 *
 * <p>An {@code Intent} (kit.common) on the entity steers it, so AI works with it as with {@link CharacterMotor}, and
 * {@code Damaged} events push it by their knockback (F3-084). Sends
 * {@link Landed} and {@link Crushed}. It also runs {@link Jump}, {@link WallMoves} and {@link LedgeGrab} (F3-065),
 * which send {@link Jumped} and {@link LedgeGrabbed}.
 */
@PublicApi
public final class CharacterControllerSystem extends EntitySystem {

    private static final Log LOG = Log.get("kit.character");
    /** Below this speed (m/s) it keeps its facing. */
    private static final float TURN_MIN_SPEED = 0.1f;
    /** An upward speed (m/s) from which it leaves the ground. */
    private static final float LEAVES = 0.01f;

    /** Metres of water from which {@link CharacterController#wadeSlowdown} counts in full. */
    private static final float WADE_DEPTH = 0.6f;
    /** Beside deep water it goes on along the shore: degrees from its way that are tried. */
    private static final int[] ASIDE = {30, 60};

    private final EventBus events;
    private final CharacterBackend backend;
    private final CharacterMove out = new CharacterMove();
    private final Vector3 ask = new Vector3();
    private final Vector3 there = new Vector3();
    private final Vector3 forward = new Vector3();
    private final Abilities abilities;
    private final Family sides;
    private final Family follows;
    private final Family eyes;

    public CharacterControllerSystem(World world, EventBus events, CharacterBackend backend) {
        super(Phase.FIXED, world.family(Transform.class, CharacterController.class));
        this.events = Objects.requireNonNull(events, "events");
        this.backend = Objects.requireNonNull(backend, "backend");
        abilities = new Abilities(world, events, backend);
        sides = world.family(SideCamera.class);
        follows = world.family(FollowCamera.class);
        eyes = world.family(FirstPersonCamera.class);
        events.on(Damaged.class, this::damaged);
    }

    private void damaged(Damaged d) {
        CharacterController c = world().isAlive(d.target()) ? world().get(d.target(), CharacterController.class) : null;
        if (c != null && c.takesKnockback) {
            c.knockback(d.knockbackX() * c.knockbackScale, d.knockbackZ() * c.knockbackScale);
        }
    }

    @Override
    protected void begin() {
        abilities.check();
    }

    @Override
    protected void process(int entity, float delta) {
        CharacterController c = world().get(entity, CharacterController.class);
        Transform t = world().get(entity, Transform.class);
        if (!c.started) {
            if (c.refused || !ready(entity, c)) {
                return;
            }
            t.getForward(forward);
            if (forward.x != 0f || forward.z != 0f) {
                c.yaw = MathUtils.atan2(forward.x, forward.z) * MathUtils.radiansToDegrees;
            }
        }
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {
            c.moveX = intent.moveX;
            c.moveZ = intent.moveZ;
            c.faceX = intent.faceX;
            c.faceZ = intent.faceZ;
        }
        abilities.step(entity, c, intent, delta);
        Crouch crouch = world().get(entity, Crouch.class);
        if (crouch != null) {
            crouch(entity, crouch, crouch.keepDown || (intent != null ? intent.crouch : crouch.asked), delta);
        }
        RootMotion motion = world().get(entity, RootMotion.class);
        boolean clip = motion != null && motion.active && !c.takes && !c.held;
        if (clip && motion.vertical) {
            c.takeMotion(motion.step.x, motion.step.y, motion.step.z, motion.turn);
            clip = false;
        }
        boolean takes = c.takes || c.held;
        // At its first step it looks for the ground under it, so it does not land where it was placed.
        boolean stick = (c.grounded || !c.started) && !(c.velocity.y > LEAVES && !takes);
        if (c.grounded && !stick) {
            leave(c);
        }
        if (c.held) {
            float change = wrap(c.heldYaw - c.yaw);
            float most = c.turnSpeed * delta;
            c.yaw = wrap(c.yaw + (c.turnSpeed > 0f ? MathUtils.clamp(change, -most, most) : change));
            ask.set(c.heldMotion).scl(1f / delta);
            stick = false;
        } else if (takes) {
            c.yaw = wrap(c.yaw + c.takenTurn);
            float sin = MathUtils.sinDeg(c.yaw);
            float cos = MathUtils.cosDeg(c.yaw);
            ask.set(cos * c.taken.x + sin * c.taken.z, c.taken.y, cos * c.taken.z - sin * c.taken.x).scl(1f / delta);
            stick &= !(ask.y > LEAVES);
        } else {
            if (clip) {
                follow(c, motion, delta);
            } else {
                float share = stick ? wading(entity, c) : 1f;
                steer(c, stick, crouch != null && crouch.crouched && stick
                        ? share * MathUtils.clamp(crouch.speedShare, 0f, 1f) : share, delta);
            }
            if (stick) {
                keepOutOfDeepWater(entity, c, t.position, delta);
            }
            fall(c, stick, delta);
            ask.set(c.velocity);
            if (stick) {
                alongGround(c, ask);
            }
        }
        if (c.pushLeft > 0f) {
            float part = Math.min(delta, c.pushLeft);
            c.added.add(c.pushX * part, 0f, c.pushZ * part);
            c.pushLeft = c.pushLeft - delta > 1e-6f ? c.pushLeft - delta : 0f;
        }
        ask.add(c.added.x / delta, c.added.y / delta, c.added.z / delta);
        stick &= !(c.added.y > LEAVES * delta);
        if (c.grounded && !stick && (takes || c.added.y > 0f)) {
            leave(c);
        }
        if (!stick) {
            ask.add(c.platformVelocity);
        }
        c.added.setZero();
        c.taken.setZero();
        c.takenTurn = 0f;
        c.takes = false;
        int through = c.held ? c.heldBy : World.NONE;
        c.held = false;

        if (!backend.move(entity, ask, stick, delta, through, out)) {
            c.refused = !c.started;
            return;
        }
        arrive(entity, c, stick, takes, delta);
        if (!takes) {
            turn(c, !clip, delta);
        }
        if (c.climbed) {
            c.climbed = false;
            c.velocity.setZero();
            c.grounded = true;
            c.ground = through;
        }
        c.yaw = wrap(c.yaw + out.turned);
        t.setRotation(c.yaw, 0f, 0f);
        c.started = true;
        tellCameras(entity, c, crouch, through != World.NONE);
    }

    /** Goes down or up as it wants to and has room (F3-127). */
    private void crouch(int entity, Crouch crouch, boolean wants, float delta) {
        if (crouch.refused || !world().has(entity, backend.marker())) {
            return;
        }
        if (wants && !crouch.crouched) {
            float now = backend.height(entity);
            float height = Math.max(crouch.height, 2f * backend.radius(entity));
            if (height >= now) {
                return;
            }
            if (!backend.resize(entity, height)) {
                crouch.refused = true;
                LOG.error(name(entity) + " cannot crouch: its " + backend.getClass().getSimpleName()
                        + " cannot change its height");
                return;
            }
            crouch.stands = now;
            crouch.crouched = true;
        } else if (!wants && crouch.crouched && backend.resize(entity, crouch.stands)) {
            crouch.crouched = false;
        }
        float goal = crouch.crouched ? crouch.stands - backend.height(entity) : 0f;
        float whole = crouch.stands - Math.max(crouch.height, 2f * backend.radius(entity));
        float most = crouch.seconds > 0f ? Math.max(0f, whole) * delta / crouch.seconds : Float.MAX_VALUE;
        crouch.lowered += MathUtils.clamp(goal - crouch.lowered, -most, most);
    }

    /** What a camera cannot know by itself: whether its target stands, and what carries it (F3-066). */
    private void tellCameras(int entity, CharacterController c, Crouch crouch, boolean holds) {
        for (int i = 0; i < eyes.entities().size; i++) {
            FirstPersonCamera rig = world().get(eyes.entities().get(i), FirstPersonCamera.class);
            if (rig != null && rig.target != null && rig.target.entity(world()) == entity) {
                rig.targetGrounded = c.grounded;
                rig.targetCarried.set(c.platformVelocity);
                if (crouch != null) {
                    rig.lowered = crouch.lowered;
                }
            }
        }
        for (int i = 0; i < sides.entities().size; i++) {
            SideCamera rig = world().get(sides.entities().get(i), SideCamera.class);
            if (rig != null && rig.target != null && rig.target.entity(world()) == entity) {
                rig.targetGrounded = c.grounded || holds;
            }
        }
        for (int i = 0; i < follows.entities().size; i++) {
            FollowCamera rig = world().get(follows.entities().get(i), FollowCamera.class);
            if (rig != null && rig.target != null && rig.target.entity(world()) == entity) {
                rig.targetCarried.set(c.platformVelocity);
            }
        }
    }

    private boolean ready(int entity, CharacterController c) {
        if (!world().has(entity, backend.marker())) {
            c.refused = true;
            LOG.error(name(entity) + " has a CharacterController and does not move: it needs a "
                    + backend.marker().getSimpleName() + " too");
            return false;
        }
        if (world().has(entity, CharacterMotor.class)) {
            c.refused = true;
            LOG.error(name(entity) + " has a CharacterController and a CharacterMotor, which would both move it: "
                    + "remove one; the motor is for a flat plane without physics");
            return false;
        }
        return true;
    }

    /** The way over the ground comes from a clip (F3-068); its height stays the ground's and gravity's. */
    private static void follow(CharacterController c, RootMotion motion, float delta) {
        c.yaw = wrap(c.yaw + motion.turn);
        float sin = MathUtils.sinDeg(c.yaw);
        float cos = MathUtils.cosDeg(c.yaw);
        c.velocity.x = (cos * motion.step.x + sin * motion.step.z) / delta;
        c.velocity.z = (cos * motion.step.z - sin * motion.step.x) / delta;
    }

    /** The part of its speed that water at its feet leaves it. */
    private float wading(int entity, CharacterController c) {
        float depth = backend.waterDepth(entity);
        return depth <= 0f ? 1f : MathUtils.lerp(1f, MathUtils.clamp(c.wadeSlowdown, 0f, 1f),
                Math.min(1f, depth / WADE_DEPTH));
    }

    /** Turns its way along the shore of deep water, or stops it there. It looks one radius and this step ahead. */
    private void keepOutOfDeepWater(int entity, CharacterController c, Vector3 feet, float delta) {
        float x = c.velocity.x;
        float z = c.velocity.z;
        float speed = (float) Math.sqrt(x * x + z * z);
        if (speed == 0f) {
            return;
        }
        float ahead = (backend.radius(entity) + speed * delta) / speed;
        if (!deep(entity, feet, x * ahead, z * ahead)) {
            return;
        }
        c.velocity.x = 0f;
        c.velocity.z = 0f;
        for (int angle : ASIDE) {
            float sin = MathUtils.sinDeg(angle);
            float cos = MathUtils.cosDeg(angle);
            boolean left = !deep(entity, feet, (cos * x + sin * z) * ahead, (cos * z - sin * x) * ahead);
            boolean right = !deep(entity, feet, (cos * x - sin * z) * ahead, (cos * z + sin * x) * ahead);
            if (left && right) {
                return;   // straight at it
            }
            if (left || right) {
                float side = left ? sin : -sin;
                c.velocity.x = (cos * x + side * z) * cos;
                c.velocity.z = (cos * z - side * x) * cos;
                return;
            }
        }
    }

    private boolean deep(int entity, Vector3 feet, float x, float z) {
        return backend.tooDeep(entity, there.set(feet.x + x, feet.y, feet.z + z));
    }

    /** Changes the velocity towards what it wants. */
    private static void steer(CharacterController c, boolean stick, float wading, float delta) {
        float speed = Math.max(0f, c.speed) * wading;
        float x = c.wantX * speed;
        float z = c.wantZ * speed;
        float changeX = x - c.velocity.x;
        float changeZ = z - c.velocity.z;
        float change = (float) Math.sqrt(changeX * changeX + changeZ * changeZ);
        boolean slower = x * x + z * z < c.velocity.x * c.velocity.x + c.velocity.z * c.velocity.z;
        float rate = !stick ? c.airAcceleration : slower ? c.deceleration : c.acceleration;
        float most = rate * delta;
        if (stick && !(rate > 0f) || change <= most) {
            c.velocity.x = x;
            c.velocity.z = z;
        } else {
            c.velocity.x += changeX / change * Math.max(0f, most);
            c.velocity.z += changeZ / change * Math.max(0f, most);
        }
    }

    private static void fall(CharacterController c, boolean stick, float delta) {
        float gravity = c.velocity.y > 0f ? c.gravity : c.gravity * c.fallGravity;
        c.velocity.y = stick ? 0f : Math.max(c.velocity.y - gravity * delta,
                -Math.min(c.slowest, Math.max(0f, c.maxFall)));
    }

    /** Turns a speed over the plane into the same speed along the ground. */
    private static void alongGround(CharacterController c, Vector3 v) {
        Vector3 n = c.groundNormal;
        float flat = v.x * v.x + v.z * v.z;
        if (n.y < 0.1f || flat == 0f) {
            return;
        }
        float y = -(n.x * v.x + n.z * v.z) / n.y;
        float scale = (float) Math.sqrt(flat / (flat + y * y));
        v.set(v.x * scale, y * scale, v.z * scale);
    }

    /** It is in the air from now on and keeps a platform's speed; its rise or fall becomes its own. */
    private static void leave(CharacterController c) {
        c.grounded = false;
        if (c.keepPlatformSpeed) {
            c.velocity.y += Math.max(0f, c.platformVelocity.y);
            c.platformVelocity.y = 0f;
        } else {
            c.platformVelocity.setZero();
        }
    }

    /** Takes over what the backend found. */
    private void arrive(int entity, CharacterController c, boolean stick, boolean takes, float delta) {
        if (takes) {   // walking goes on from there
            c.velocity.set(stick || out.grounded ? ask.x : ask.x - c.platformVelocity.x, 0f,
                    stick || out.grounded ? ask.z : ask.z - c.platformVelocity.z);
        } else if (out.sliding) {
            c.velocity.x = out.moved.x / delta - (stick ? 0f : c.platformVelocity.x);
            c.velocity.z = out.moved.z / delta - (stick ? 0f : c.platformVelocity.z);
            c.velocity.y = Math.max(c.velocity.y, Math.min(0f, out.moved.y / delta));
        } else {
            blocked(c, delta);
        }
        // Running up a steep hill, the ground comes as fast as a jump rises: touching it then is no landing.
        boolean rises = !stick && !takes && c.velocity.y > Math.max(0f, out.groundVelocity.y);
        if (out.grounded && !rises) {
            if (!stick) {
                if (!takes) {
                    events.queue(new Landed(entity, Math.max(0f, out.groundVelocity.y - c.velocity.y)));
                }
                c.velocity.x += c.platformVelocity.x - out.groundVelocity.x;
                c.velocity.z += c.platformVelocity.z - out.groundVelocity.z;
            }
            c.velocity.y = 0f;
            c.grounded = true;
            c.airTime = 0f;
            c.platformVelocity.set(out.groundVelocity);
        } else {
            if (stick) {
                c.velocity.y = 0f;
                leave(c);
            }
            if (out.ceiling && c.velocity.y > 0f) {
                c.velocity.y = 0f;
            }
            c.airTime += delta;
        }
        c.ground = out.ground;
        c.groundNormal.set(out.groundNormal);
        c.wall = out.wall;
        c.wallNormal.set(out.wallNormal);
        if (out.crushedBy != World.NONE && !c.crushed) {
            events.queue(new Crushed(entity, out.crushedBy));
        }
        c.crushed = out.crushedBy != World.NONE;
    }

    /** Loses the speed that something in the way took, so it does not shoot off at the wall's end. */
    private void blocked(CharacterController c, float delta) {
        float lostX = ask.x - out.moved.x / delta;
        float lostZ = ask.z - out.moved.z / delta;
        float before = (float) Math.sqrt(c.velocity.x * c.velocity.x + c.velocity.z * c.velocity.z);
        if (before == 0f) {
            return;
        }
        float x = c.velocity.x - lostX;
        float z = c.velocity.z - lostZ;
        float after = (float) Math.sqrt(x * x + z * z);
        if (x * c.velocity.x + z * c.velocity.z <= 0f) {
            x = 0f;
            z = 0f;
        } else if (after > before) {
            x *= before / after;
            z *= before / after;
        }
        c.velocity.x = x;
        c.velocity.z = z;
    }

    private void turn(CharacterController c, boolean faces, float delta) {
        if (out.turned != 0f) {   // on a turning platform its way turns too
            float sin = MathUtils.sinDeg(out.turned);
            float cos = MathUtils.cosDeg(out.turned);
            c.velocity.set(cos * c.velocity.x + sin * c.velocity.z, c.velocity.y,
                    cos * c.velocity.z - sin * c.velocity.x);
        }
        if (!faces) {
            return;
        }
        float x = c.faceX;
        float z = c.faceZ;
        if (x == 0f && z == 0f) {
            if (c.wantX == 0f && c.wantZ == 0f || c.velocity.x * c.velocity.x + c.velocity.z * c.velocity.z
                    < TURN_MIN_SPEED * TURN_MIN_SPEED) {
                return;
            }
            x = c.velocity.x;
            z = c.velocity.z;
        }
        float target = MathUtils.atan2(x, z) * MathUtils.radiansToDegrees;
        float change = wrap(target - c.yaw);
        float most = c.turnSpeed * delta;
        c.yaw = !(c.turnSpeed > 0f) || Math.abs(change) <= most ? wrap(target)
                : wrap(c.yaw + Math.signum(change) * most);
    }

    private static float wrap(float degrees) {
        float d = degrees % 360f;
        return d >= 180f ? d - 360f : d < -180f ? d + 360f : d;
    }

    private String name(int entity) {
        String name = world().name(entity);
        return "entity " + entity + (name == null ? "" : " (" + name + ")");
    }
}
