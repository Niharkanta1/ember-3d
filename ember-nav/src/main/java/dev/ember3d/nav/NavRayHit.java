package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/** How far one gets walking straight ahead ({@link NavQuery#raycast}). */
@PublicApi
public final class NavRayHit {

    /** A wall, a ledge or ground that is not allowed stopped it. */
    public boolean blocked;
    /** Where it ended, on the mesh. */
    public final Vector3 point = new Vector3();
    /** Flat, of length 1, from what stopped it towards where it came from; zero if nothing did. */
    public final Vector3 normal = new Vector3();
    /** Part of the way that is free, 0 to 1. */
    public float fraction;
}
