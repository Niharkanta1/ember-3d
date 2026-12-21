package dev.ember3d.nav;

import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.BuiltTile;
import dev.ember3d.nav.internal.DetourMesh;

/**
 * Where agents can walk: convex polygons joined at their edges, in one piece or in square tiles that come and go. Made
 * by {@link NavMeshBuilder#build} or {@link NavMeshBytes#read}, or empty for tiles to be added. Belongs to whoever made
 * it. For the main thread only.
 */
@PublicApi
public final class NavMesh implements Disposable {

    /** The most tiles held at a time, however large the world. */
    public static final int MAX_TILES = 4096;

    private final NavMeshSettings settings;
    private final long hash;
    private final BoundingBox bounds = new BoundingBox();
    private DetourMesh mesh;

    /**
     * An empty mesh for tiles.
     *
     * @param worldBounds where tiles may be; only its X and Z count
     */
    public NavMesh(NavMeshSettings settings, BoundingBox worldBounds) {
        this(settings.checked(), worldBounds, null);
        if (!this.settings.tiled()) {
            throw new IllegalArgumentException("tileSize is 0: a solo mesh comes from NavMeshBuilder.build");
        }
        mesh = DetourMesh.tiled(this.settings.tileSize, capacity());
    }

    NavMesh(NavMeshSettings checked, BoundingBox bounds, DetourMesh mesh) {
        settings = checked;
        hash = checked.hash();
        copy(bounds, this.bounds);
        this.mesh = mesh;
    }

    /** Not {@link BoundingBox#set}, which turns an empty box into an endless one. */
    private static BoundingBox copy(BoundingBox from, BoundingBox to) {
        to.min.set(from.min);
        to.max.set(from.max);
        to.update();
        return to;
    }

    private int capacity() {
        if (!bounds.isValid()) {
            return 1;
        }
        long x = (long) tileX(bounds.max.x) - tileX(bounds.min.x) + 1;
        long z = (long) tileZ(bounds.max.z) - tileZ(bounds.min.z) + 1;
        return (int) Math.min(MAX_TILES, x * z);
    }

    /**
     * Puts a tile in its place, instead of the one there, and joins it with its neighbours. An empty one only clears
     * the place.
     */
    public void addTile(NavTileData data) {
        DetourMesh m = tiled();
        data.check(hash);
        int x = data.tileX();
        int z = data.tileZ();
        if (!bounds.isValid() || x < tileX(bounds.min.x) || x > tileX(bounds.max.x) || z < tileZ(bounds.min.z)
                || z > tileZ(bounds.max.z)) {
            throw new IllegalArgumentException("Tile " + x + ", " + z + " is outside the mesh's bounds " + bounds);
        }
        if (!data.isEmpty() && m.tileCount() == m.slots() && !m.has(x, z)) {
            throw new IllegalStateException("The mesh is full with " + m.slots() + " tiles; remove some first");
        }
        m.remove(x, z);
        BuiltTile tile = data.take();
        if (tile != null) {
            m.add(tile);
        }
    }

    /** Takes a tile away; false if there was none. */
    public boolean removeTile(int tileX, int tileZ) {
        return tiled().remove(tileX, tileZ);
    }

    /** Whether there is a tile with something to walk on. */
    public boolean hasTile(int tileX, int tileZ) {
        return detour().has(tileX, tileZ);
    }

    /** The tile an X lies in; 0 for a solo mesh. */
    public int tileX(float x) {
        return tile(x);
    }

    /** The tile a Z lies in; 0 for a solo mesh. */
    public int tileZ(float z) {
        return tile(z);
    }

    private int tile(float at) {
        return settings.tiled() ? (int) Math.floor(at / settings.tileSize) : 0;
    }

    /** Tiles with something to walk on; 1 for a solo mesh, 0 if it is empty. */
    public int tileCount() {
        return detour().tileCount();
    }

    /** Polygons to walk on; links are not counted. */
    public int polygonCount() {
        return detour().polygonCount();
    }

    /** A copy of the settings it was built with. */
    public NavMeshSettings settings() {
        return settings.copy();
    }

    /** Where tiles may be, or the box around a solo mesh's input. Not valid when the input was empty. */
    public BoundingBox bounds(BoundingBox out) {
        return copy(bounds, out);
    }

    /** Lets go of the mesh; anything but a second dispose is refused from now on. */
    @Override
    public void dispose() {
        mesh = null;
    }

    long settingsHash() {
        return hash;
    }

    DetourMesh detour() {
        if (mesh == null) {
            throw new IllegalStateException("The navmesh is disposed");
        }
        return mesh;
    }

    private DetourMesh tiled() {
        DetourMesh m = detour();
        if (!settings.tiled()) {
            throw new IllegalStateException("A solo mesh has no tiles to change; set tileSize");
        }
        return m;
    }
}
