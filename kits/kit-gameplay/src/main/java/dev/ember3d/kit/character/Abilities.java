package dev.ember3d.kit.character;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Intent;

/**
 * {@link Jump}, {@link WallMoves}, {@link LedgeGrab} and dropping through one-way bodies (F3-065), before the character
 * walks in a step. In this order: ledge, wall, jump; the first that uses the press of the button has it.
 */
final class Abilities {

    private static final Log LOG = Log.get("kit.character");
    /** Rounding of the times, in seconds. */
    private static final float EPS = 1e-4f;
    /** Without a {@link Jump} a press counts this long for walls. */
    private static final float BUFFER = 0.12f;
    /** A wall still counts this long after it was touched, so steering away before the jump does not spoil it. */
    private static final float WALL_SECONDS = 0.1f;
    /** A wall is looked for this far from the side of the character. */
    private static final float WALL_NEAR = 0.12f;
    /** Two walls are the same one when the product of their normals is above this. */
    private static final float SAME_WALL = 0.9f;
    private static final float PUSHES = 0.1f;
    /** The stick counts as held towards or away from a ledge, or down. */
    private static final float STICK = 0.5f;
    /** The hands' ball that looks for a ledge, and how far above the hands an edge is still caught, in metres. */
    private static final float HAND = 0.12f;
    private static final float ABOVE = 0.1f;
    /** The gap to the wall while it hangs. */
    private static final float GAP = 0.03f;
    /** Under an edge that stands back the wall comes forward: it hangs up to three of these farther out. */
    private static final float OUT = 0.15f;
    /** m/s from where it caught the ledge to its place. */
    private static final float PULL = 8f;
    private static final float LET_GO = 0.25f;
    /** Farther than this from its place it lost the ledge, in metres. */
    private static final float LOST = 0.4f;
    /** The share of a climb that goes up; the rest goes forward. */
    private static final float UP = 0.7f;

    private final World world;
    private final EventBus events;
    private final CharacterBackend backend;
    private final Family jumpers;
    private final Family climbers;
    private final Family hangers;
    private final CharacterHit hit = new CharacterHit();
    private final Vector3 at = new Vector3();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();
    private final Vector3 hangs = new Vector3();
    private final Vector3 stands = new Vector3();
    private final Vector3 out = new Vector3();

    Abilities(World world, EventBus events, CharacterBackend backend) {
        this.world = world;
        this.events = events;
        this.backend = backend;
        jumpers = world.family(Jump.class);
        climbers = world.family(WallMoves.class);
        hangers = world.family(LedgeGrab.class);
    }

    // ---- checks, once for each component ------------------------------------------------------------------------

    void check() {
        for (int i = 0; i < jumpers.entities().size; i++) {
            int entity = jumpers.entities().get(i);
            Jump j = world.get(entity, Jump.class);
            if (!j.checked) {
                j.checked = true;
                alone(entity, "Jump");
                wrong(entity, "Jump.height", j.height);
                wrong(entity, "Jump.minHeight", j.minHeight);
                wrong(entity, "Jump.airHeight", j.airHeight);
                wrong(entity, "Jump.coyote", j.coyote);
                wrong(entity, "Jump.buffer", j.buffer);
                wrong(entity, "Jump.fallGravity", j.fallGravity);
                wrong(entity, "Jump.airJumps", j.airJumps);
                if (j.minHeight > j.height) {
                    LOG.error(name(entity) + ": Jump.minHeight is " + j.minHeight + ", above its height of " + j.height
                            + "; letting go early changes nothing");
                }
            }
        }
        for (int i = 0; i < climbers.entities().size; i++) {
            int entity = climbers.entities().get(i);
            WallMoves w = world.get(entity, WallMoves.class);
            if (!w.checked) {
                w.checked = true;
                alone(entity, "WallMoves");
                wrong(entity, "WallMoves.slideSpeed", w.slideSpeed);
                wrong(entity, "WallMoves.jumpHeight", w.jumpHeight);
                wrong(entity, "WallMoves.jumpAway", w.jumpAway);
                wrong(entity, "WallMoves.lock", w.lock);
                wrong(entity, "WallMoves.maxTilt", w.maxTilt);
            }
        }
        for (int i = 0; i < hangers.entities().size; i++) {
            int entity = hangers.entities().get(i);
            LedgeGrab l = world.get(entity, LedgeGrab.class);
            if (!l.checked) {
                l.checked = true;
                alone(entity, "LedgeGrab");
                wrong(entity, "LedgeGrab.reach", l.reach);
                wrong(entity, "LedgeGrab.hang", l.hang);
                wrong(entity, "LedgeGrab.climbSeconds", l.climbSeconds);
                if (world.has(entity, CharacterController.class) && world.has(entity, backend.marker())
                        && l.hang > backend.height(entity)) {
                    LOG.error(name(entity) + ": LedgeGrab.hang is " + l.hang + ", above its height of "
                            + backend.height(entity) + ", which is used");
                }
            }
        }
    }

    private void alone(int entity, String component) {
        if (!world.has(entity, CharacterController.class)) {
            LOG.error(name(entity) + " has a " + component + " and no CharacterController: it does nothing");
        }
    }

    private void wrong(int entity, String field, float value) {
        if (!(value >= 0f)) {
            LOG.error(name(entity) + ": " + field + " is " + value + " and must be 0 or more; 0 is used");
        }
    }

    private String name(int entity) {
        String name = world.name(entity);
        return "entity " + entity + (name == null ? "" : " (" + name + ")");
    }

    private static float atLeast0(float value) {
        return value > 0f ? value : 0f;
    }

    // ---- a step -------------------------------------------------------------------------------------------------

    void step(int entity, CharacterController c, Intent intent, float delta) {
        boolean pressed = c.jumpAsked;
        boolean jumpHeld = c.jumpHeld;
        boolean drop = c.dropAsked;
        c.jumpAsked = false;
        c.dropAsked = false;
        if (intent != null) {
            pressed |= intent.jump;
            jumpHeld = intent.jumpHeld;
            drop |= intent.drop;
            intent.jump = false;
            intent.drop = false;
        }
        c.sincePress = pressed ? 0f : c.sincePress + delta;
        c.fallGravity = 1f;
        c.slowest = Float.MAX_VALUE;
        c.held = false;
        float length = (float) Math.sqrt(c.moveX * c.moveX + c.moveZ * c.moveZ);
        c.wantX = c.moveX / Math.max(1f, length);
        c.wantZ = c.moveZ / Math.max(1f, length);

        Jump jump = world.get(entity, Jump.class);
        WallMoves walls = world.get(entity, WallMoves.class);
        LedgeGrab ledge = world.get(entity, LedgeGrab.class);
        if (c.grounded) {
            c.coyote = true;
            c.leftLedge = false;
            if (jump != null) {
                jump.airLeft = jump.airJumps;
                jump.rising = false;
            }
            if (walls != null) {
                walls.locked = 0f;
                walls.since = Float.MAX_VALUE;
                walls.lastX = 0f;
                walls.lastZ = 0f;
            }
        }
        world.transforms().getWorldPosition(entity, at);
        if (walls != null) {
            lock(c, walls, delta);
        }
        if (ledge != null && ledge(entity, c, ledge, jump, drop, delta)) {
            if (walls != null) {
                walls.sliding = false;
            }
            return;
        }
        if (drop && c.grounded && backend.dropThrough(entity)) {
            c.grounded = false;
            c.velocity.y = Math.min(0f, c.platformVelocity.y);   // else a lift that goes down would catch it again
            c.platformVelocity.y = 0f;
            c.coyote = false;
        }
        if (jump != null && jump.launch > 0f) {
            jump(entity, c, jump, jump.launch, 0f, Jumped.Kind.LAUNCH, delta);
            jump.launch = 0f;
        } else if (!c.takes) {
            if (walls != null) {
                wall(entity, c, walls, jump, delta);
            }
            if (jump != null) {
                jump(entity, c, jump, delta);
            }
        }
        if (jump != null) {
            release(c, jump, jumpHeld, delta);
            c.fallGravity = atLeast0(jump.fallGravity);
        }
    }

    // ---- jumps --------------------------------------------------------------------------------------------------

    private void jump(int entity, CharacterController c, Jump jump, float delta) {
        if (c.sincePress > atLeast0(jump.buffer) + EPS) {
            return;
        }
        if (c.grounded) {
            jump(entity, c, jump, jump.height, jump.minHeight, Jumped.Kind.GROUND, delta);
        } else if (c.coyote && c.airTime <= atLeast0(jump.coyote) + EPS) {
            jump(entity, c, jump, jump.height, jump.minHeight, c.leftLedge ? Jumped.Kind.LEDGE : Jumped.Kind.COYOTE,
                    delta);
        } else if (jump.airLeft > 0) {
            jump.airLeft--;
            jump(entity, c, jump, jump.airHeight, jump.minHeight, Jumped.Kind.AIR, delta);
        }
    }

    private void jump(int entity, CharacterController c, Jump jump, float height, float least, Jumped.Kind kind,
            float delta) {
        c.velocity.y = speed(c, height, delta);
        // Leaving the ground adds a rising platform's speed to it.
        begin(jump, c.grounded && c.keepPlatformSpeed ? Math.max(0f, c.platformVelocity.y) : 0f, height, least);
        jump.rising = kind != Jumped.Kind.LAUNCH;
        done(entity, c, kind);
    }

    private void begin(Jump jump, float extra, float height, float least) {
        jump.extra = extra;
        jump.startY = at.y;
        jump.time = 0f;
        jump.least = Math.min(atLeast0(least), atLeast0(height));
        jump.rising = true;
    }

    private void done(int entity, CharacterController c, Jumped.Kind kind) {
        c.sincePress = Float.MAX_VALUE;
        c.coyote = false;
        c.leftLedge = false;
        events.queue(new Jumped(entity, kind));
    }

    /**
     * The speed that gets it so high. A step takes gravity off before it moves, which costs half a step's gravity; with
     * that added the way is exactly that of the formula, at any length of the step.
     */
    private static float speed(CharacterController c, float height, float delta) {
        float gravity = atLeast0(c.gravity);
        return gravity * delta / 2f + (float) Math.sqrt(2f * gravity * atLeast0(height));
    }

    /** Ends the jump at the height it has, or at the least height, when the button is let go. */
    private void release(CharacterController c, Jump jump, boolean held, float delta) {
        if (!jump.rising) {
            return;
        }
        if (c.velocity.y <= 0f) {
            jump.rising = false;
            return;
        }
        if (!held) {
            float risen = at.y - jump.startY - jump.extra * jump.time;
            float extra = jump.time == 0f ? 0f : jump.extra;   // not added yet in the step of the jump
            c.velocity.y = Math.min(c.velocity.y, extra + speed(c, jump.least - risen, delta));
            jump.rising = false;
        }
        jump.time += delta;
    }

    // ---- walls --------------------------------------------------------------------------------------------------

    /**
     * Takes the steering towards the wall it just jumped off, and keeps its speed away from it: slowed down at once it
     * would be back early enough to climb one wall alone.
     */
    private static void lock(CharacterController c, WallMoves walls, float delta) {
        if (walls.locked <= 0f) {
            return;
        }
        walls.locked -= delta;
        float along = c.wantX * walls.lastX + c.wantZ * walls.lastZ;
        float has = c.speed > 0f
                ? MathUtils.clamp((c.velocity.x * walls.lastX + c.velocity.z * walls.lastZ) / c.speed, 0f, 1f) : 0f;
        if (along < has) {
            c.wantX += (has - along) * walls.lastX;
            c.wantZ += (has - along) * walls.lastZ;
        }
    }

    private void wall(int entity, CharacterController c, WallMoves walls, Jump jump, float delta) {
        walls.sliding = false;
        if (c.grounded) {
            return;
        }
        walls.since += delta;
        boolean wants = walls.jump && c.sincePress <= (jump == null ? BUFFER : atLeast0(jump.buffer)) + EPS;
        if (c.wall != World.NONE && (wants || c.velocity.y <= 0f) && touches(entity, c, walls)) {
            walls.since = 0f;
        }
        if (wants && walls.since <= WALL_SECONDS + EPS) {
            boolean other = walls.lastX * walls.normalX + walls.lastZ * walls.normalZ < SAME_WALL;
            c.velocity.y = speed(c, walls.jumpHeight, delta);
            float more = atLeast0(walls.jumpAway)
                    - (c.velocity.x * walls.normalX + c.velocity.z * walls.normalZ);
            c.velocity.x += more * walls.normalX;
            c.velocity.z += more * walls.normalZ;
            walls.lastX = walls.normalX;
            walls.lastZ = walls.normalZ;
            walls.locked = atLeast0(walls.lock);
            walls.since = Float.MAX_VALUE;
            if (jump != null) {
                if (other) {   // else one wall alone could be climbed with jumps in the air
                    jump.airLeft = jump.airJumps;
                }
                begin(jump, 0f, walls.jumpHeight, jump.minHeight);
            }
            lock(c, walls, delta);
            done(entity, c, Jumped.Kind.WALL);
        } else if (walls.slide && walls.since == 0f && c.velocity.y <= 0f
                && c.wantX * walls.normalX + c.wantZ * walls.normalZ < -PUSHES) {
            walls.sliding = true;
            c.slowest = atLeast0(walls.slideSpeed);
        }
    }

    /** Whether the wall it touches is one for it, at half its height and not only at its feet. */
    private boolean touches(int entity, CharacterController c, WallMoves walls) {
        float flat = (float) Math.sqrt(c.wallNormal.x * c.wallNormal.x + c.wallNormal.z * c.wallNormal.z);
        if (flat < 0.5f) {
            return false;
        }
        float x = c.wallNormal.x / flat;
        float z = c.wallNormal.z / flat;
        float far = backend.radius(entity) + WALL_NEAR;
        from.set(at.x, at.y + backend.height(entity) / 2f, at.z);
        to.set(from.x - x * far, from.y, from.z - z * far);
        if (!backend.cast(entity, from, to, 0f, walls.mask, hit)
                || Math.abs(hit.normal.y) > MathUtils.sinDeg(MathUtils.clamp(walls.maxTilt, 0f, 89f)) + 1e-3f) {
            return false;
        }
        walls.normalX = x;
        walls.normalZ = z;
        return true;
    }

    // ---- ledges -------------------------------------------------------------------------------------------------

    /** Hangs, climbs, or catches a ledge; true when that is all it does in this step. */
    private boolean ledge(int entity, CharacterController c, LedgeGrab ledge, Jump jump, boolean drop, float delta) {
        ledge.wait -= delta;
        if (!ledge.hanging && !ledge.climbing) {
            return ledge.wait <= 0f && !c.grounded && c.started && !c.takes && c.velocity.y < 0f
                    && catches(entity, c, ledge, jump, delta) && hang(c, ledge, delta);
        }
        if (c.grounded || !world.isAlive(ledge.ledge) || !backend.follow(ledge.ledge, ledge.hangs, delta, hangs)
                || !backend.follow(ledge.ledge, ledge.stands, delta, stands)) {
            end(ledge);
            return false;
        }
        if (ledge.climbing) {
            climb(c, ledge, delta);
            return true;
        }
        out.set(stands.x - hangs.x, 0f, stands.z - hangs.z).nor();
        float towards = c.wantX * out.x + c.wantZ * out.z;
        ledge.released |= towards < STICK / 2f && c.stickY < STICK / 2f;
        boolean back = towards < -STICK || c.stickY < -STICK;
        if (drop || back) {
            c.velocity.set(hangs).sub(ledge.place).scl(1f / delta);   // the ledge's
            c.velocity.y = 0f;
            end(ledge);
            ledge.wait = LET_GO;
            c.airTime = 0f;
            c.coyote = !drop;
            c.leftLedge = true;
            return false;   // a jump in this step, or in a moment, is one off the ledge
        }
        boolean jumps = c.sincePress <= EPS;
        if (jumps || ledge.released && (towards > STICK || c.stickY > STICK)) {
            c.sincePress = Float.MAX_VALUE;
            // Where the ledge is now, as it is moved after this step only.
            if (backend.fits(entity, from.set(stands).sub(hangs).add(ledge.place))) {
                ledge.hanging = false;
                ledge.climbing = true;
                climb(c, ledge, delta);
                return true;
            }
        }
        return hang(c, ledge, delta);
    }

    private static void end(LedgeGrab ledge) {
        ledge.hanging = false;
        ledge.climbing = false;
        ledge.progress = 0f;
        ledge.ledge = World.NONE;
    }

    /** Looks for an edge between where the hands are and where they will be after this step, in front of it. */
    private boolean catches(int entity, CharacterController c, LedgeGrab ledge, Jump jump, float delta) {
        float length = (float) Math.sqrt(c.wantX * c.wantX + c.wantZ * c.wantZ);
        if (length < STICK) {
            return false;
        }
        float x = c.wantX / length;
        float z = c.wantZ / length;
        float radius = backend.radius(entity);
        float hang = Math.min(atLeast0(ledge.hang), backend.height(entity));
        float fall = -c.velocity.y * delta;
        float hands = at.y + hang - fall;
        float far = radius + atLeast0(ledge.reach) - HAND;
        from.set(at.x, hands - HAND, at.z);
        to.set(from.x + x * far, from.y, from.z + z * far);
        if (!backend.cast(entity, from, to, HAND, ledge.mask, hit) || hit.distance <= 0f
                || Math.abs(hit.normal.y) > 0.5f) {
            return false;
        }
        float flat = (float) Math.sqrt(hit.normal.x * hit.normal.x + hit.normal.z * hit.normal.z);
        float nx = hit.normal.x / flat;
        float nz = hit.normal.z / flat;
        if (-(nx * x + nz * z) < STICK) {
            return false;
        }
        float wallX = hit.point.x;
        float wallZ = hit.point.z;
        from.set(wallX - nx * HAND, hands + fall + 2f * ABOVE, wallZ - nz * HAND);
        to.set(from.x, hands - ABOVE / 2f, from.z);
        if (!backend.cast(entity, from, to, 0f, ledge.mask, hit) || hit.distance <= EPS
                || hit.normal.y < MathUtils.cosDeg(backend.maxSlope(entity)) || hit.point.y > hands + fall + ABOVE) {
            return false;
        }
        float in = 0.7f * radius;
        float rises = (hit.normal.x * nx + hit.normal.z * nz) / hit.normal.y * (in - HAND);
        hangs.set(wallX + nx * (radius + GAP), hit.point.y - hang, wallZ + nz * (radius + GAP));
        // On a top that leans, the round underside touches uphill first.
        stands.set(wallX - nx * in, hit.point.y + rises + radius * (1f / hit.normal.y - 1f) + 0.02f, wallZ - nz * in);
        boolean room = backend.fits(entity, stands);
        for (int i = 0; i < 3 && room && !backend.fits(entity, hangs); i++) {
            hangs.add(nx * OUT, 0f, nz * OUT);
        }
        if (!room || !backend.fits(entity, hangs) || !backend.hold(hit.entity, hangs, ledge.hangs)
                || !backend.hold(hit.entity, stands, ledge.stands)) {
            return false;
        }
        ledge.away.set(at).sub(hangs);
        if (!backend.follow(hit.entity, ledge.hangs, delta, hangs)
                || !backend.follow(hit.entity, ledge.stands, delta, stands)) {
            return false;
        }
        ledge.ledge = hit.entity;
        ledge.hanging = true;
        ledge.progress = 0f;
        ledge.released = false;
        ledge.place.set(at);
        c.velocity.setZero();
        c.platformVelocity.setZero();
        c.coyote = false;
        c.sincePress = Float.MAX_VALUE;
        if (jump != null) {
            jump.airLeft = jump.airJumps;
            jump.rising = false;
        }
        events.queue(new LedgeGrabbed(entity, hit.entity));
        return true;
    }

    /** Goes to its place under the edge and stays there; {@link #hangs} and {@link #stands} are set. */
    private boolean hang(CharacterController c, LedgeGrab ledge, float delta) {
        float away = ledge.away.len();
        if (away < EPS && at.dst(ledge.place) > LOST) {   // something pushed it off
            end(ledge);
            ledge.wait = LET_GO;
            return false;
        }
        ledge.away.scl(Math.max(0f, away - PULL * delta) / Math.max(away, EPS));
        ledge.place.set(hangs);
        hold(c, ledge, hangs.x + ledge.away.x, hangs.y + ledge.away.y, hangs.z + ledge.away.z);
        return true;
    }

    private void climb(CharacterController c, LedgeGrab ledge, float delta) {
        ledge.progress = ledge.climbSeconds > 0f ? Math.min(1f, ledge.progress + delta / ledge.climbSeconds) : 1f;
        float up = Math.min(1f, ledge.progress / UP);
        float forward = Math.max(0f, ledge.progress - UP) / (1f - UP);
        hold(c, ledge, MathUtils.lerp(hangs.x, stands.x, forward), MathUtils.lerp(hangs.y, stands.y, up),
                MathUtils.lerp(hangs.z, stands.z, forward));
        if (ledge.progress >= 1f) {
            c.climbed = true;   // it stands from here on, without a fall
            ledge.climbing = false;
            ledge.ledge = World.NONE;
        }
    }

    /** Goes to a place in this step, looking at the wall. */
    private void hold(CharacterController c, LedgeGrab ledge, float x, float y, float z) {
        c.held = true;
        c.heldBy = ledge.ledge;
        c.heldMotion.set(x, y, z).sub(at);
        c.heldYaw = MathUtils.atan2(stands.x - hangs.x, stands.z - hangs.z) * MathUtils.radiansToDegrees;
    }
}
