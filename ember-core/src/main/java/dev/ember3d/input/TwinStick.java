package dev.ember3d.input;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * Twin-stick controls on the ground plane (F3-027): a world-space move direction, an aim direction from whichever
 * aiming device was used last (the mouse on the ground, a pad stick, the touch aim stick) and a fire flag, under a
 * rotated camera.
 *
 * <p>Create one with the game's {@link Input} and the names of a 2D move axis, a 2D aim axis and a fire action from
 * {@code input.json}, set {@link #viewYaw} to the camera's yaw and call {@link #update} once per frame in
 * {@code UPDATE} (pointer queries are frame-only). Fixed-step gameplay reads the results. Directions are (x, z) in a
 * {@code Vector2}. Nothing here allocates per frame.
 */
@PublicApi
public final class TwinStick {

    /** Where the aim comes from: nothing yet, the mouse on the ground, or a stick (pad, touch, keys). */
    public enum AimSource { NONE, MOUSE, STICK }

    /** The camera's yaw in degrees ({@code TopDownCamera.yaw}; 0 looks along +Z, screen right is -X). */
    public float viewYaw;
    /** Without aim input, turn the aim to the move direction (never with the mouse source). Default true. */
    public boolean aimFollowsMove = true;
    /** Mouse ground points closer than this to the player (metres) keep the last aim. Default 0.25. */
    public float minMouseDistance = 0.25f;
    /** How far ahead of the player {@link #aimPoint} lies when a stick aims (metres). Default 4. */
    public float stickReach = 4f;

    private final Input input;
    private final String moveAxis;
    private final String aimAxis;
    private final String fireAction;

    private final Vector2 raw = new Vector2();
    private final Vector2 pointer = new Vector2();
    private final Vector3 ground = new Vector3();
    private final Vector2 move = new Vector2();
    private final Vector2 aim = new Vector2();
    private final Vector3 point = new Vector3();
    private float lastPointerX = Float.NaN;
    private float lastPointerY = Float.NaN;
    private float playerX;
    private float playerZ;
    private AimSource source = AimSource.NONE;
    private boolean stickAiming;
    private boolean firing;
    private boolean updated;

    /** Input names are checked by {@link Input} on the first {@link #update}. */
    public TwinStick(Input input, String moveAxis, String aimAxis, String fireAction) {
        this.input = Objects.requireNonNull(input, "input");
        this.moveAxis = Objects.requireNonNull(moveAxis, "moveAxis");
        this.aimAxis = Objects.requireNonNull(aimAxis, "aimAxis");
        this.fireAction = Objects.requireNonNull(fireAction, "fireAction");
    }

    /**
     * Reads this frame's input; call once per frame in {@code UPDATE} with the player's position and the height of
     * the ground plane the mouse aims on.
     *
     * @throws IllegalArgumentException if a name is not bound, as {@link Input} reports it
     */
    public void update(float playerX, float planeY, float playerZ) {
        if (!updated) {
            updated = true;
            toWorld(0f, 1f, aim);   // before any input: the view's forward
        }
        this.playerX = playerX;
        this.playerZ = playerZ;
        float sin = MathUtils.sinDeg(viewYaw);
        float cos = MathUtils.cosDeg(viewYaw);

        input.axis2(moveAxis, raw);
        move.set(-cos * raw.x + sin * raw.y, sin * raw.x + cos * raw.y);

        input.axis2(aimAxis, raw);
        stickAiming = !raw.isZero();
        input.pointerScreen(pointer);
        boolean pointerMoved = !Float.isNaN(lastPointerX) && (pointer.x != lastPointerX || pointer.y != lastPointerY);
        lastPointerX = pointer.x;
        lastPointerY = pointer.y;
        if (stickAiming) {
            source = AimSource.STICK;
            aim.set(-cos * raw.x + sin * raw.y, sin * raw.x + cos * raw.y).nor();
        } else if (pointerMoved && !input.touchControlsActive()) {
            source = AimSource.MOUSE;
        }

        if (source == AimSource.MOUSE) {
            if (input.pointerOnPlane(planeY, ground)) {
                point.set(ground);
                float dx = ground.x - playerX;
                float dz = ground.z - playerZ;
                if (dx * dx + dz * dz >= minMouseDistance * minMouseDistance && dx * dx + dz * dz > 0f) {
                    aim.set(dx, dz).nor();
                }
            }
        } else {
            if (!stickAiming && aimFollowsMove && !move.isZero()) {
                aim.set(move).nor();
            }
            point.set(playerX + aim.x * stickReach, planeY, playerZ + aim.y * stickReach);
        }
        firing = input.pressed(fireAction);
    }

    /** The move direction on the ground (x, z), length 0-1 (analog sticks keep their length). Returns {@code out}. */
    public Vector2 move(Vector2 out) {
        return out.set(move);
    }

    /** The aim direction on the ground (x, z), length 1 (after the first update). Returns {@code out}. */
    public Vector2 aim(Vector2 out) {
        return out.set(aim);
    }

    /**
     * The point aimed at: the mouse's ground point with the mouse source, otherwise the player plus
     * {@code aim × stickReach} on the plane. For {@code TopDownCamera.aim}. Returns {@code out}.
     */
    public Vector3 aimPoint(Vector3 out) {
        return out.set(point);
    }

    /** True while a stick is pushed or the mouse aims. */
    public boolean aiming() {
        return stickAiming || source == AimSource.MOUSE;
    }

    /** True while the fire action is held (mouse button, trigger, aim stick past its threshold). */
    public boolean firing() {
        return firing;
    }

    /** The device the aim came from last. */
    public AimSource aimSource() {
        return source;
    }

    /**
     * Pulls a stick aim towards the nearest target within {@code maxDistance} of the player and within half of
     * {@code coneDegrees} of the aim, by {@code strength} (0 nothing, 1 straight at it). Does nothing unless a stick
     * aims this frame; call it after {@link #update}.
     *
     * @param targetsXZ target positions as x, z pairs
     * @return the index of the target pulled towards, or -1
     * @throws IllegalArgumentException if {@code count} is negative or over the array's pairs
     */
    public int snapAim(float[] targetsXZ, int count, float coneDegrees, float maxDistance, float strength) {
        if (count < 0 || count * 2 > targetsXZ.length) {
            throw new IllegalArgumentException("snapAim: count " + count + " needs " + count * 2
                    + " floats; the array has " + targetsXZ.length);
        }
        if (!stickAiming || strength <= 0f) {
            return -1;
        }
        float cosHalf = MathUtils.cosDeg(Math.min(coneDegrees, 360f) * 0.5f);
        float best = maxDistance * maxDistance;
        int found = -1;
        for (int i = 0; i < count; i++) {
            float dx = targetsXZ[i * 2] - playerX;
            float dz = targetsXZ[i * 2 + 1] - playerZ;
            float d2 = dx * dx + dz * dz;
            if (d2 > best || d2 == 0f) {
                continue;
            }
            float d = (float) Math.sqrt(d2);
            if ((dx * aim.x + dz * aim.y) / d >= cosHalf) {
                best = d2;
                found = i;
            }
        }
        if (found >= 0) {
            float dx = targetsXZ[found * 2] - playerX;
            float dz = targetsXZ[found * 2 + 1] - playerZ;
            float from = MathUtils.atan2(aim.x, aim.y);
            float delta = MathUtils.atan2(dx, dz) - from;
            if (delta > MathUtils.PI) {
                delta -= MathUtils.PI2;
            } else if (delta < -MathUtils.PI) {
                delta += MathUtils.PI2;
            }
            float angle = from + delta * Math.min(strength, 1f);
            aim.set(MathUtils.sin(angle), MathUtils.cos(angle));
            point.set(playerX + aim.x * stickReach, point.y, playerZ + aim.y * stickReach);
        }
        return found;
    }

    private void toWorld(float sx, float sy, Vector2 out) {
        float sin = MathUtils.sinDeg(viewYaw);
        float cos = MathUtils.cosDeg(viewYaw);
        out.set(-cos * sx + sin * sy, sin * sx + cos * sy);
    }
}
