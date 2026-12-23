package dev.ember3d.ecs;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Position, rotation and scale of an entity, relative to its parent, or to the world if it has none (F3-001).
 *
 * <p>Conventions: Y up, right-handed (as libGDX and glTF), metres, angles in degrees. In local space forward is
 * {@code (0, 0, 1)}, up is {@code (0, 1, 0)} and right is {@code (-1, 0, 0)}; a glTF model's front faces forward.
 *
 * <p>Everything on this class is <b>local</b>. World-space queries and the parent/child hierarchy are on
 * {@link Transforms} ({@code world.transforms()}).
 *
 * <p>Move an entity by writing the public fields ({@code t.position.add(0, 0, 2)}). The {@link World} stores the
 * previous position, rotation and scale before every fixed step and blends them with {@code time.alpha()} for
 * rendering; use {@link #teleport(float, float, float)} or {@link #skipInterpolation()} after a jump. Registered in
 * every World. Not thread-safe; use from the game thread.
 */
@PublicApi
public final class Transform {

    private static final Vector3 FORWARD = new Vector3(0f, 0f, 1f);
    private static final Vector3 UP = new Vector3(0f, 1f, 0f);
    private static final Vector3 RIGHT = new Vector3(-1f, 0f, 0f);

    /** Position in the parent's space, in metres. */
    public final Vector3 position = new Vector3();
    /** Rotation in the parent's space; identity faces +Z. Keep it normalised (the helpers do). */
    public final Quaternion rotation = new Quaternion();
    /** Scale along the local axes; 1 is the model's own size. */
    public final Vector3 scale = new Vector3(1f, 1f, 1f);

    final Vector3 previousPosition = new Vector3();
    final Quaternion previousRotation = new Quaternion();
    final Vector3 previousScale = new Vector3(1f, 1f, 1f);
    private final Matrix4 renderMatrix = new Matrix4();

    /** The entity this instance is attached to, or {@link World#NONE}. */
    int owner = World.NONE;
    int parent = World.NONE;
    int firstChild = World.NONE;
    int lastChild = World.NONE;
    int nextSibling = World.NONE;
    int prevSibling = World.NONE;
    int childCount;
    private int jumps;

    // ------------------------------------------------------------------------------------------------
    // Rotation helpers (local space)
    // ------------------------------------------------------------------------------------------------

    /**
     * Sets the rotation from Euler angles in degrees, as libGDX does: yaw around Y, pitch around X, roll around Z.
     * Yaw 90 turns forward from +Z to +X.
     */
    public Transform setRotation(float yaw, float pitch, float roll) {
        rotation.setEulerAngles(yaw, pitch, roll);
        return this;
    }

    /** Rotates by {@code degrees} around {@code axis}, given in this transform's local space. */
    public Transform rotate(Vector3 axis, float degrees) {
        float x = axis.x;
        float y = axis.y;
        float z = axis.z;
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length == 0f) {
            return this;
        }
        float half = degrees * 0.5f * (float) (Math.PI / 180.0);
        float s = (float) Math.sin(half) / length;
        // rotation = rotation * delta: the axis is in local space.
        rotation.mul(x * s, y * s, z * s, (float) Math.cos(half)).nor();
        return this;
    }

    /**
     * Turns so forward (+Z) points at a point in the parent's space, with +Y as up. No change if the point equals
     * the position; uses +Z as the up hint when looking straight up or down.
     */
    public Transform lookAt(float x, float y, float z) {
        lookRotation(x - position.x, y - position.y, z - position.z, rotation);
        return this;
    }

    /**
     * Writes into {@code out} the rotation whose forward (+Z) points along the direction, with +Y as up. Leaves
     * {@code out} unchanged for a zero direction.
     */
    static void lookRotation(float dx, float dy, float dz, Quaternion out) {
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-6f) {
            return;
        }
        // Forward axis f.
        float fx = dx / length;
        float fy = dy / length;
        float fz = dz / length;
        // Up hint: +Y, or +Z when looking (almost) straight up or down.
        float ux = 0f;
        float uy = 1f;
        float uz = 0f;
        if (Math.abs(fy) > 0.9999f) {
            uy = 0f;
            uz = 1f;
        }
        // Local +X axis (the left side in this frame) = up x f; then the true up = f x x.
        float xx = uy * fz - uz * fy;
        float xy = uz * fx - ux * fz;
        float xz = ux * fy - uy * fx;
        float xl = (float) Math.sqrt(xx * xx + xy * xy + xz * xz);
        xx /= xl;
        xy /= xl;
        xz /= xl;
        float yx = fy * xz - fz * xy;
        float yy = fz * xx - fx * xz;
        float yz = fx * xy - fy * xx;
        // Columns: X = (xx, xy, xz), Y = (yx, yy, yz), Z = (fx, fy, fz).
        out.setFromAxes(true, xx, yx, fx, xy, yy, fy, xz, yz, fz);
    }

    // ------------------------------------------------------------------------------------------------
    // Directions (local space)
    // ------------------------------------------------------------------------------------------------

    /** Unit forward direction in the parent's space: the rotation applied to (0, 0, 1). */
    public Vector3 getForward(Vector3 out) {
        return rotation.transform(out.set(FORWARD));
    }

    /** Unit up direction in the parent's space: the rotation applied to (0, 1, 0). */
    public Vector3 getUp(Vector3 out) {
        return rotation.transform(out.set(UP));
    }

    /** Unit right direction in the parent's space: the rotation applied to (-1, 0, 0). */
    public Vector3 getRight(Vector3 out) {
        return rotation.transform(out.set(RIGHT));
    }

    // ------------------------------------------------------------------------------------------------
    // Interpolation
    // ------------------------------------------------------------------------------------------------

    /** Moves to a position without interpolating across the jump (spawn, respawn, room change). */
    public Transform teleport(float x, float y, float z) {
        position.set(x, y, z);
        previousPosition.set(x, y, z);
        jumps++;
        return this;
    }

    /** Moves to a position without interpolating across the jump. */
    public Transform teleport(Vector3 position) {
        return teleport(position.x, position.y, position.z);
    }

    /** Copies position, rotation and scale to the previous state, so nothing blends until the next fixed step. */
    public Transform skipInterpolation() {
        previousPosition.set(position);
        previousRotation.set(rotation);
        previousScale.set(scale);
        jumps++;
        return this;
    }

    /**
     * As {@link #skipInterpolation}, but counted as a movement and no jump: for code that places the entity anew each
     * frame (F3-135), so that a trail behind it does not break.
     */
    public Transform settle() {
        storePrevious();
        return this;
    }

    /**
     * How often {@link #teleport} and {@link #skipInterpolation} were called. Code that follows an entity (a physics
     * body, F3-060) compares it to tell a jump from a movement.
     */
    public int jumps() {
        return jumps;
    }

    /** {@code previous + (position - previous) * alpha}, written into {@code out}. */
    public Vector3 getInterpolatedPosition(float alpha, Vector3 out) {
        return out.set(previousPosition).lerp(position, alpha);
    }

    /** The previous rotation slerped towards the current one by {@code alpha}, written into {@code out}. */
    public Quaternion getInterpolatedRotation(float alpha, Quaternion out) {
        return out.set(previousRotation).slerp(rotation, alpha);
    }

    /** {@code previousScale + (scale - previousScale) * alpha}, written into {@code out}. */
    public Vector3 getInterpolatedScale(float alpha, Vector3 out) {
        return out.set(previousScale).lerp(scale, alpha);
    }

    void storePrevious() {
        previousPosition.set(position);
        previousRotation.set(rotation);
        previousScale.set(scale);
    }

    // ------------------------------------------------------------------------------------------------
    // Links and render matrix
    // ------------------------------------------------------------------------------------------------

    /** The parent entity, or {@link World#NONE}. Change it with {@code world.transforms().setParent(...)}. */
    public int getParent() {
        return parent;
    }

    /**
     * The interpolated world matrix, computed at the start of {@code RENDER} each frame, parents before children.
     * Read-only: do not modify it. Outside {@code RENDER} it holds the last frame's value; gameplay code uses the
     * world-space getters on {@link Transforms} instead.
     */
    public Matrix4 renderMatrix() {
        return renderMatrix;
    }

    void clearLinks() {
        owner = World.NONE;
        parent = World.NONE;
        firstChild = World.NONE;
        lastChild = World.NONE;
        nextSibling = World.NONE;
        prevSibling = World.NONE;
        childCount = 0;
    }

    void copyLinksFrom(Transform other) {
        parent = other.parent;
        firstChild = other.firstChild;
        lastChild = other.lastChild;
        nextSibling = other.nextSibling;
        prevSibling = other.prevSibling;
        childCount = other.childCount;
    }
}
