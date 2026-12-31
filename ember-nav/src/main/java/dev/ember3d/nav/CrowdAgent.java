package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Makes an entity walk in a {@link NavCrowd}: with a {@code Transform} and a {@link CrowdSystem} it finds its way to
 * {@link NavCrowd#setTarget} and keeps off the others and the walls. Plain data; may be changed at any time. For
 * entities without a parent.
 */
@PublicApi
public final class CrowdAgent {

    /** Who moves the entity. */
    public enum Mode {
        /** The crowd writes the {@code Transform}: position and turn. */
        MOVE_ENTITY,
        /** Something else does, by {@link CrowdAgent#desiredVelocity}; the crowd follows where it really gets. */
        DESIRED_VELOCITY
    }

    /** How carefully ways past the others are weighed; the higher, the longer a step takes. */
    public enum Avoidance { LOW, MEDIUM, HIGH }

    /** Metres; at most what the crowd was made for. From the walls the mesh keeps its own radius. */
    public float radius = 0.4f;
    public float height = 1.8f;
    /** Metres a second. */
    public float maxSpeed = 3.5f;
    /** Metres a second, each second. */
    public float maxAcceleration = 8f;
    /** How hard it keeps apart from the others; 0 is not at all. */
    public float separationWeight = 2f;
    /**
     * It has arrived, and stops, this near to its target, metres. Many agents sent to one point do not all fit in half
     * a metre: give them points of their own, or a larger distance.
     */
    public float arrivalDistance = 0.5f;
    /** Degrees a second it turns towards where it walks, in {@link Mode#MOVE_ENTITY}. */
    public float turnRate = 540f;
    public Avoidance avoidance = Avoidance.MEDIUM;
    /** Which of the crowd's filters says where it may go ({@link NavCrowd#filter}). */
    public int filter;
    public Mode mode = Mode.MOVE_ENTITY;
    /** Rounds corners instead of walking right up to them. */
    public boolean anticipateTurns = true;
    /**
     * Whenever it plans, looks whether it can walk straight to its next corner past polygons of its way: straighter
     * ways in open places, for a ray each time (F3-179).
     */
    public boolean optimiseBySight;
    /**
     * Looks about twice a second for a shorter way through the next polygons, as after a crowd has pushed it aside;
     * a short search each time, one agent of the crowd in a step (F3-179).
     */
    public boolean optimiseOverTime;
    /** Keeps apart from the others before they touch. */
    public boolean separate = true;

    /**
     * How it should move now, metres a second; written by the system in both modes. In {@code DESIRED_VELOCITY} mode the
     * push that parts agents standing in each other is in it, so it may be a little over the top speed.
     */
    public final Vector3 desiredVelocity = new Vector3();
}
