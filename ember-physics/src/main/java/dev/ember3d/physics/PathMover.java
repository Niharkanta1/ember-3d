package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Moves a {@code KINEMATIC} body (F3-063): a lift, a ferry, a wheel, a gate. The body carries what stands on it. It
 * starts where it stands, which is its first stop, and goes by a timetable, so it never drifts. {@link Physics}
 * moves it at the start of a step.
 *
 * <p>Only {@link #running} and {@link #time} are read every step; call {@link Physics#refresh} after changing anything
 * else. The way is in the world's space: a parent that moves does not take it along. Plain data.
 */
@PublicApi
public final class PathMover {

    /** What happens at the end of the way. */
    public enum Mode {
        /** Goes back over all points. */
        BACK_AND_FORTH,
        /** Goes straight to the start and round again. */
        LOOP,
        /** Stays there. */
        ONCE
    }

    public Mode mode = Mode.BACK_AND_FORTH;
    /** There and back by this many metres, in the directions of the entity's start pose; used without a path. */
    public final Vector3 by = new Vector3();
    /** Goes to the {@link PathPoint}s with this path name, in the same level. */
    public String path;
    /**
     * Whether it takes over the rotation of the points as well. Turning takes time as if it were a way 1 m from the
     * middle.
     */
    public boolean turn;
    /** Metres per second. */
    public float speed = 2f;
    /** m/s², where it starts and stops; above 8 things lift off. */
    public float acceleration = 5f;
    /** Seconds at each point, the start included. Not used with {@link #onCall}. */
    public float wait;
    /** Degrees per second around its own X, Y and Z, beside the way; alone for a wheel. */
    public final Vector3 spin = new Vector3();
    /** False: slows down and stands. The game may change it at any time. */
    public boolean running = true;
    /**
     * Stops at every point and sets {@link #running} to false, until the game sets it again: a lift with a button. Set
     * {@code running} to false in the prefab as well, or it leaves at once.
     */
    public boolean onCall;
    /**
     * Seconds into the round trip; moves on by itself. Set it to start part of the way, and keep it when saving. A
     * change by the game puts the body there at once.
     */
    public float time;

    /** What was made from it, for drawing; null without physics. */
    Movers.Route route;
}
