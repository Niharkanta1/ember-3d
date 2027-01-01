package dev.ember3d.nav.internal;

import dev.ember3d.core.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshParams;
import org.recast4j.detour.Poly;
import org.recast4j.detour.io.MeshDataReader;
import org.recast4j.detour.io.MeshDataWriter;

/** Detour's mesh and its tiles, and what was switched in it. */
public final class DetourMesh {

    /** The polygons whose middles lie in a box have this area ({@code area} 0 or more), or are on or off. */
    private record Switch(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, int area,
            boolean on) {

        boolean isArea() {
            return area >= 0;
        }

        boolean holds(float x, float y, float z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        boolean covers(Switch other) {
            return isArea() == other.isArea() && holds(other.minX, other.minY, other.minZ)
                    && holds(other.maxX, other.maxY, other.maxZ);
        }

        boolean reaches(MeshData data) {
            return data.header.bmin[0] <= maxX && data.header.bmax[0] >= minX && data.header.bmin[2] <= maxZ
                    && data.header.bmax[2] >= minZ;
        }
    }

    private static final Log LOG = Log.get("nav");

    private final NavMesh mesh;
    /** What was switched, in order, for tiles that are built anew. */
    private final List<Switch> switches = new ArrayList<>();
    private int tiles;
    private int polygons;
    private int changes;

    private DetourMesh(NavMesh mesh) {
        this.mesh = mesh;
    }

    /** An empty mesh for at most {@code capacity} tiles at a time; tile (0, 0) starts at the world's origin. */
    public static DetourMesh tiled(float tileSize, int capacity) {
        NavMeshParams params = new NavMeshParams();
        params.tileWidth = tileSize;
        params.tileHeight = tileSize;
        params.maxTiles = capacity;
        params.maxPolys = 0x8000;
        return new DetourMesh(new NavMesh(params, TileBuild.VERTS_PER_POLY));
    }

    /** One solo mesh; empty when there is nothing to walk on ({@code built} null). */
    public static DetourMesh solo(BuiltTile built) {
        NavMeshParams params = new NavMeshParams();
        params.tileWidth = 1f;
        params.tileHeight = 1f;
        params.maxTiles = 1;
        params.maxPolys = 0x8000;
        if (built != null) {
            MeshData data = built.data;
            System.arraycopy(data.header.bmin, 0, params.orig, 0, 3);
            params.tileWidth = data.header.bmax[0] - data.header.bmin[0];
            params.tileHeight = data.header.bmax[2] - data.header.bmin[2];
        }
        DetourMesh solo = new DetourMesh(new NavMesh(params, TileBuild.VERTS_PER_POLY));
        if (built != null) {
            solo.add(built);
        }
        return solo;
    }

    /** For this package and its tests. */
    NavMesh mesh() {
        return mesh;
    }

    /** Adds a tile where none is. */
    public void add(BuiltTile built) {
        for (int i = 0; i < switches.size(); i++) {
            apply(switches.get(i), built.data);
        }
        if (built.linksLeftOut > 0) {
            LOG.warn("Tile " + built.data.header.x + ", " + built.data.header.y + " has " + built.linksLeftOut
                    + " found links more than the " + LinkFinder.MOST + " it keeps; the longest are left out");
        }
        mesh.addTile(built.data, 0, 0L);
        changes++;
        tiles++;
        polygons += built.data.header.offMeshBase;
    }

    public boolean remove(int tileX, int tileZ) {
        MeshTile tile = tileAt(tileX, tileZ);
        if (tile == null) {
            return false;
        }
        int gone = tile.data.header.offMeshBase;
        mesh.removeTile(mesh.getTileRef(tile));
        changes++;
        tiles--;
        polygons -= gone;
        return true;
    }

    public boolean has(int tileX, int tileZ) {
        return tileAt(tileX, tileZ) != null;
    }

    /** Grows whenever ways may have changed: tiles came or went, or something was switched. */
    public int changes() {
        return changes;
    }

    // ---- Switches ------------------------------------------------------------------------------------------

    /** Gives the ground whose polygons have their middles in a box an area; returns how many it changed. */
    public int setArea(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, int area) {
        return change(new Switch(minX, minY, minZ, maxX, maxY, maxZ, area, true));
    }

    /** Switches the polygons and links with their middles in a box on or off; returns how many it changed. */
    public int setEnabled(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, boolean on) {
        return change(new Switch(minX, minY, minZ, maxX, maxY, maxZ, -1, on));
    }

    private int change(Switch s) {
        for (int i = switches.size() - 1; i >= 0; i--) {   // a door has one entry, however often it moves
            if (s.covers(switches.get(i))) {
                switches.remove(i);
            }
        }
        switches.add(s);
        int changed = 0;
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            MeshData data = mesh.getTile(i).data;
            if (data != null) {
                changed += apply(s, data);
            }
        }
        if (changed > 0) {
            changes++;
        }
        return changed;
    }

    private static int apply(Switch s, MeshData data) {
        if (!s.reaches(data)) {
            return 0;
        }
        int changed = 0;
        int count = s.isArea() ? data.header.offMeshBase : data.header.polyCount;
        for (int i = 0; i < count; i++) {
            Poly poly = data.polys[i];
            if (!middleIn(s, data.verts, poly)) {
                continue;
            }
            if (s.isArea()) {
                changed += poly.getArea() == s.area ? 0 : 1;
                poly.setArea(s.area);
            } else {
                int flags = s.on ? poly.flags & ~TileBuild.OFF_FLAG : poly.flags | TileBuild.OFF_FLAG;
                changed += poly.flags == flags ? 0 : 1;
                poly.flags = flags;
            }
        }
        return changed;
    }

    private static boolean middleIn(Switch s, float[] v, Poly poly) {
        float x = 0f;
        float y = 0f;
        float z = 0f;
        for (int k = 0; k < poly.vertCount; k++) {
            int at = poly.verts[k] * 3;
            x += v[at];
            y += v[at + 1];
            z += v[at + 2];
        }
        float part = 1f / poly.vertCount;
        return s.holds(x * part, y * part, z * part);
    }

    private MeshTile tileAt(int tileX, int tileZ) {
        List<MeshTile> found = mesh.getTilesAt(tileX, tileZ);
        return found.isEmpty() ? null : found.get(0);
    }

    public int tileCount() {
        return tiles;
    }

    /** Ground polygons; links are not counted. */
    public int polygonCount() {
        return polygons;
    }

    /** Places for tiles, some of them empty. */
    public int slots() {
        return mesh.getMaxTiles();
    }

    /** A tile's bytes, or null for an empty slot. */
    public byte[] write(int slot) {
        MeshTile tile = mesh.getTile(slot);
        if (tile.data == null) {
            return null;
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new MeshDataWriter().write(out, tile.data, ByteOrder.LITTLE_ENDIAN, false);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Writing a tile to memory failed", e);
        }
    }

    /** A tile from the bytes at the buffer's position, which moves past them. */
    public static BuiltTile read(ByteBuffer littleEndian) throws IOException {
        return new BuiltTile(new MeshDataReader().read(littleEndian, TileBuild.VERTS_PER_POLY));
    }

    public static int tileX(BuiltTile tile) {
        return tile.data.header.x;
    }

    public static int tileZ(BuiltTile tile) {
        return tile.data.header.y;
    }
}
