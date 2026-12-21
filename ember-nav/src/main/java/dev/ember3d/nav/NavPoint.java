package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.MeshSearch;

/** A point on a navmesh, as a {@link NavQuery} finds it. */
@PublicApi
public final class NavPoint {

    /** On the mesh, which lies up to 0.4 m over the real ground. */
    public final Vector3 position = new Vector3();
    /** The polygon it lies on, a number that means nothing outside its mesh; 0 for no point. */
    public long polygon;

    /** Whether a query has put a point here. Its tile may have been taken away since. */
    public boolean valid() {
        return polygon != 0L;
    }

    public NavPoint set(NavPoint other) {
        position.set(other.position);
        polygon = other.polygon;
        return this;
    }

    /** Takes over what a search found. */
    boolean set(boolean found, MeshSearch from) {
        if (found) {
            position.set(from.x, from.y, from.z);
            polygon = from.polygon;
        } else {
            polygon = 0L;
        }
        return found;
    }
}
