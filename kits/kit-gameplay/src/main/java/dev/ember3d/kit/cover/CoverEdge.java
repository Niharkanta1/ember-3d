package dev.ember3d.kit.cover;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.CoverKind;

/**
 * A line on the ground behind something, along which one can move and stay hidden (F3-162). {@link CoverEdges} finds
 * them. Looking at the cover, {@link #from} is the left end and {@link #to} the right one; they are where the middle of
 * the character stands.
 */
@PublicApi
public final class CoverEdge {

    public final Vector3 from = new Vector3();
    public final Vector3 to = new Vector3();
    /** Out of the cover, level, of length 1. */
    public final Vector3 normal = new Vector3();
    public CoverKind kind = CoverKind.LOW;
    /** One can lean out past that end and shoot. */
    public boolean openFrom;
    public boolean openTo;
    /** How far the cover itself goes on past the end, in metres. */
    public float overFrom;
    public float overTo;
    /** The entity that hides, as far as it was found, or {@link World#NONE}. */
    public int body = World.NONE;

    /** Round the corner, or null. */
    CoverEdge nextFrom;
    CoverEdge nextTo;
    /** From the edge to the cover itself, in metres. */
    float gap;
    /** The cover is no more. */
    boolean gone;

    /** Metres from end to end. */
    public float length() {
        return from.dst(to);
    }

    /** The place so many metres from {@link #from}, held between the ends. */
    public Vector3 at(float metres, Vector3 out) {
        float whole = length();
        return out.set(from).lerp(to, whole < 1e-4f ? 0f : Math.max(0f, Math.min(1f, metres / whole)));
    }

    /** Along the edge to its right end, of length 1. */
    public Vector3 along(Vector3 out) {
        return out.set(normal.z, 0f, -normal.x);
    }

    /** How far from {@link #from} the place nearest to a point is, in metres. */
    public float nearest(Vector3 point) {
        float d = (point.x - from.x) * normal.z - (point.z - from.z) * normal.x;
        return Math.max(0f, Math.min(length(), d));
    }

    /** Whether a place is on the cover itself, on the side of the edge, and not on the ground. */
    boolean isOn(Vector3 place) {
        float dx = place.x - from.x;
        float dz = place.z - from.z;
        float before = dx * normal.x + dz * normal.z;
        float side = dx * normal.z - dz * normal.x;
        return before < 0.1f - gap && place.y > Math.min(from.y, to.y) + 0.05f && side > -overFrom - 0.1f
                && side < length() + overTo + 0.1f;
    }

    /** The edge that goes on round the right end, or the left one; null if none does. */
    public CoverEdge next(boolean right) {
        CoverEdge e = right ? nextTo : nextFrom;
        return e == null || e.gone ? null : e;
    }
}
